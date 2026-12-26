(ns skklsp.core-test
  (:require
   [clojure.string :as str]
   [clojure.test :refer [deftest is testing]]
   [skklsp.core :as core]
   [skklsp.subr :as subr])
  (:import
   [java.io ByteArrayInputStream ByteArrayOutputStream EOFException InputStream StringWriter]
   [java.nio.charset CharacterCodingException]))

(defn- request
  ([id method] (request id method nil))
  ([id method params]
   (cond-> {:jsonrpc "2.0" :id id :method method}
     params (assoc :params params))))

(defn- notification [method]
  {:jsonrpc "2.0" :method method})

(defn- command [id command-name & args]
  (request id "workspace/executeCommand" {:command command-name :arguments (vec args)}))

(defn- input-stream ^ByteArrayInputStream [source]
  (ByteArrayInputStream. (subr/str->bytes source)))

(defn- fragmented-stream [source]
  (let [in (input-stream source)]
    (proxy [InputStream] []
      (read
        ([] (.read in))
        ([buffer] (.read in buffer 0 (min 1 (alength ^bytes buffer))))
        ([buffer offset length] (.read in buffer offset (min 1 length)))))))

(defn- responses [^ByteArrayOutputStream out]
  (let [in (ByteArrayInputStream. (.toByteArray out))]
    (loop [result []]
      (if-let [body (subr/read-frame in)]
        (recur (conj result (subr/read-json body)))
        result))))

(deftest byte-accurate-framing
  (let [payload {:reading "日本語🙂"}
        wire (subr/serialize-json payload)
        [header body] (str/split wire #"\r\n\r\n" 2)]
    (is (str/includes? body "日本語"))
    (is (= (str "Content-Length: " (alength (subr/str->bytes body))) header))
    (is (< (count body) (alength (subr/str->bytes body))))
    (is (= payload (subr/read-json
                    (subr/read-frame
                     (fragmented-stream
                      (str (str/replace header "Content-Length" "content-length")
                           "\r\nContent-Type: application/vscode-jsonrpc; charset=utf-8"
                           "\r\n\r\n" body))))))))

(deftest malformed-or-incomplete-frames
  (testing "EOF is normal only between messages"
    (is (nil? (subr/read-frame (input-stream ""))))
    (doseq [source ["Content-Length: 7" "Content-Length: 7\r\n" "Content-Length: 7\r\n\r\n{}"]]
      (is (thrown? EOFException (subr/read-frame (input-stream source))))))
  (testing "missing, repeated, or invalid lengths are not framing boundaries"
    (doseq [source ["\r\n" "Content-Length: 2\r\ncontent-length: 2\r\n\r\n{}"
                    "Content-Length: -1\r\n\r\n" "Content-Length: 16777217\r\n\r\n"
                    "Content-Length: abc\r\n\r\n" "Content-Length: 2\n\n{}"]]
      (is (thrown? clojure.lang.ExceptionInfo (subr/read-frame (input-stream source))))))
  (is (thrown? CharacterCodingException
               (subr/read-json (byte-array [(unchecked-byte 255)])))))

(deftest pipelined-session
  (let [wire (str (apply str (map subr/serialize-json [(request 0 "initialize")
                                                       (notification "initialized")]))
                  "Content-Length: 1\r\n\r\n{"
                  "Content-Length: 5\r\n\r\n{} {}"
                  (apply str (map subr/serialize-json
                                  [(command 2 "inputKey" "k")
                                   (command 3 "inputKey" "a")
                                   (command 4 "lookupCandidates" "かな")
                                   (command 5 "lookupCandidates" "みつからない")
                                   (command 6 "inputKey" "🙂")
                                   (request 7 "shutdown")
                                   (command 8 "inputKey" "x")
                                   (notification "exit")
                                   (request 9 "initialize")])))
        out (ByteArrayOutputStream.)]
    (is (= 0 (core/serve (fragmented-stream wire) out {"かな" ["仮名" "かな"]})))
    (let [messages (responses out)]
      (is (= [0 nil nil 2 3 4 5 6 7 8] (mapv :id messages)))
      (is (every? #(= "2.0" (:jsonrpc %)) messages))
      (is (= ["inputKey" "lookupCandidates"]
             (get-in (first messages) [:result :capabilities :executeCommandProvider :commands])))
      (is (= [-32700 -32700] (mapv #(get-in % [:error :code]) (subvec messages 1 3))))
      (is (= [{:command "delete-backward" :arguments [1]} {:command "insert" :arguments ["か"]}]
             (:result (nth messages 4))))
      (is (= ["仮名" "かな"] (:result (nth messages 5))))
      (is (= [] (:result (nth messages 6))))
      (is (= [{:command "insert" :arguments ["🙂"]}] (:result (nth messages 7))))
      (is (and (contains? (nth messages 8) :result) (nil? (:result (nth messages 8)))))
      (is (= -32600 (get-in (nth messages 9) [:error :code]))))))

(deftest command-notifications-leave-input-unchanged
  (let [wire (apply str (map subr/serialize-json
                             [(request 0 "initialize")
                              (dissoc (command 1 "inputKey" "k") :id)
                              (command nil "inputKey" "a")]))
        out (ByteArrayOutputStream.)]
    (is (zero? (core/serve (input-stream wire) out)))
    (is (= [{:jsonrpc "2.0" :id nil :result [{:command "insert" :arguments ["あ"]}]}]
           (rest (responses out))))))

(deftest rpc-validation-and-independent-sessions
  (let [out (ByteArrayOutputStream.)
        wire (apply str (map subr/serialize-json
                             [(request "before-init" "example/unknown")
                              {:jsonrpc "1.0" :id "bad" :method "initialize"}
                              (request "init" "initialize")
                              (request "repeat-init" "initialize")
                              (notification "example/unknown")
                              (request nil "example/unknown")
                              (command 1 "undefined")
                              (command 2 "inputKey")
                              (command 3 "inputKey" "ab")
                              (command 4 "lookupCandidates" "")
                              (command 5 "inputKey" "n")]))]
    (is (zero? (core/serve (input-stream wire) out)))
    (let [messages (responses out)]
      (is (= ["before-init" "bad" "init" "repeat-init" nil 1 2 3 4 5] (mapv :id messages)))
      (is (= [-32002 -32600 nil -32600 -32601 -32602 -32602 -32602 -32602 nil]
             (mapv #(get-in % [:error :code]) messages)))))
  (let [out (ByteArrayOutputStream.)
        wire (apply str (map subr/serialize-json [(request 1 "initialize")
                                                  (command 2 "inputKey" "n")
                                                  (notification "exit")]))]
    (is (= 1 (core/serve (input-stream wire) out)))
    (is (= [{:command "insert" :arguments ["n"]}] (:result (second (responses out)))))))

(deftest unanswerable-requests-keep-the-session-alive
  (let [out (ByteArrayOutputStream.)
        large-id (bigint (apply str (repeat 400 "9")))
        frame (fn [body] (str "Content-Length: " (count body) "\r\n\r\n" body))
        wire (str (frame (apply str (repeat 200000 "[")))
                  (frame "{\"jsonrpc\":\"2.0\",\"id\":1e400,\"method\":\"initialize\"}")
                  (subr/serialize-json (request large-id "initialize")))]
    (is (zero? (core/serve (input-stream wire) out)))
    (let [messages (responses out)]
      (is (= [nil nil large-id] (mapv :id messages)))
      (is (= [-32700 -32600 nil] (mapv #(get-in % [:error :code]) messages))))))

(deftest cli-options-and-error-channel
  (is (= {:paths ["one" "two"] :encoding "euc-jp" :transport :tcp :port 0}
         (core/parse-options ["--dictionary" "one" "--dictionary" "two"
                              "--dictionary-encoding" "euc-jp" "--tcp" "0"])))
  (doseq [args [["--dictionary"] ["--tcp" "65536"] ["--stdio" "--tcp" "1"]
                ["--dictionary-encoding" "GBK"] ["--unknown"]]]
    (is (thrown? clojure.lang.ExceptionInfo (core/parse-options args))))
  (let [err (StringWriter.) out (ByteArrayOutputStream.)]
    (binding [*err* err]
      (is (= 1 (core/run [] (input-stream "Content-Length: -1\r\n\r\n") out))))
    (is (zero? (.size out)))
    (is (str/includes? (str err) "LSP framing error"))))

(deftest conversion-over-lsp
  (let [out (ByteArrayOutputStream.)
        requests [(request 0 "initialize" {:initializationOptions {:profile "other"}})
                  (request 1 "initialize" {:initializationOptions {:profile "azik"}})
                  (command 2 "inputKey" "K")
                  (command 3 "inputKey" "z")
                  (command 4 "lookupCandidates" "かん")
                  (command 5 "inputKey" " ")
                  (command 6 "inputKey" "\r")]
        wire (apply str (map subr/serialize-json requests))]
    (is (zero? (core/serve (fragmented-stream wire) out {"かん" ["缶"]})))
    (let [messages (responses out)]
      (is (= -32602 (get-in messages [0 :error :code])))
      (is (= ["▽k"] (get-in messages [2 :result 0 :arguments])))
      (is (= ["缶"] (get-in messages [4 :result])))
      (is (= [{:command "delete-backward" :arguments [3]}
              {:command "insert" :arguments ["▼缶"]}]
             (get-in messages [5 :result])))
      (is (= [{:command "delete-backward" :arguments [2]}
              {:command "insert" :arguments ["缶"]}]
             (get-in messages [6 :result]))))))
