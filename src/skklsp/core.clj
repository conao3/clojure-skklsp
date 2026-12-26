(ns skklsp.core
  (:require
   [clojure.string :as str]
   [skklsp.dictionary :as dictionary]
   [skklsp.handler :as handler]
   [skklsp.subr :as subr])
  (:import
   [java.io BufferedInputStream IOException InputStream OutputStream]
   [java.net InetAddress InetSocketAddress ServerSocket Socket SocketException])
  (:gen-class))

(set! *warn-on-reflection* true)

(defn- diagnostic [message]
  (binding [*out* *err*]
    (println message)))

(defn- process-frame [session entries body]
  (let [request (try
                  (subr/read-json body)
                  (catch Exception _ ::parse-error)
                  ;; The JSON reader recurses once per nesting level.
                  (catch StackOverflowError _ ::parse-error))]
    (if (= ::parse-error request)
      [session (handler/error-response nil handler/PARSE_ERROR "Parse error")]
      (handler/invoke session entries request))))

(defn serve
  "Run one LSP connection. Does not close streams it was given."
  ([in out] (serve in out {}))
  ([^InputStream in ^OutputStream out entries]
   (let [in (BufferedInputStream. in)]
     (try
       (loop [session (handler/new-session)]
         (if-let [body (subr/read-frame in)]
           (let [[next-session response exit-code] (process-frame session entries body)]
             (when response
               (subr/write-json out response))
             (if (some? exit-code)
               exit-code
               (recur next-session)))
           0))
       (catch IOException e
         (diagnostic (str "LSP stream closed: " (ex-message e)))
         1)
       (catch clojure.lang.ExceptionInfo e
         (diagnostic (str "LSP framing error: " (ex-message e)))
         1)))))

(defn start-server
  "Bind a TCP listener on the loopback interface. Use port 0 for an ephemeral port."
  [port]
  (let [listener (ServerSocket.)]
    (try
      (.bind listener (InetSocketAddress. (InetAddress/getLoopbackAddress) (int port)))
      {:server-socket listener :clients (atom #{})}
      (catch Exception e
        (.close listener)
        (throw e)))))

(defn connection-open? [{:keys [^ServerSocket server-socket]}]
  (not (.isClosed server-socket)))

(defn connection-close [{:keys [^ServerSocket server-socket clients]}]
  (locking clients
    (.close server-socket)
    (doseq [^Socket client @clients]
      (.close client))
    (reset! clients #{})))

(defn- start-client [{:keys [^ServerSocket server-socket clients]} ^Socket client entries]
  (locking clients
    (if (.isClosed server-socket)
      (.close client)
      (let [thread (Thread.
                    ^Runnable (fn []
                                (try
                                  (with-open [socket client]
                                    (serve (.getInputStream socket) (.getOutputStream socket) entries))
                                  (catch IOException e
                                    (when-not (.isClosed server-socket)
                                      (diagnostic (str "LSP connection closed: " (ex-message e)))))
                                  (finally (swap! clients disj client))))
                    "skklsp-client")]
        (swap! clients conj client)
        (.setDaemon thread true)
        (.start thread)))))

(defn accept-input
  "Accept TCP clients until the listener is closed. Each connection owns its LSP state."
  ([server] (accept-input server {}))
  ([{:keys [^ServerSocket server-socket] :as server} entries]
   (try
     (while (connection-open? server)
       (start-client server (.accept server-socket) entries))
     (catch SocketException e
       (when (connection-open? server)
         (throw e))))))

(def ^:private usage
  (str "Usage: skklsp [--stdio | --tcp PORT] [--dictionary PATH]..."
       " [--dictionary-encoding UTF-8|EUC-JP]\n"
       "Defaults: stdio transport and UTF-8 dictionary encoding."))

(defn- option-error [message]
  (throw (ex-info (str message "\n" usage) {})))

(defn- option-value [option value]
  (if (or (str/blank? value) (str/starts-with? value "--"))
    (option-error (str "Missing value for " option))
    value))

(defn parse-options [args]
  (loop [[option value & more] args
         options {:paths [] :encoding "UTF-8"}]
    (case option
      nil options
      ("-h" "--help") {:help true}
      "--stdio" (if (:transport options)
                  (option-error "Choose one transport")
                  (recur (cons value more) (assoc options :transport :stdio)))
      "--tcp" (let [port (parse-long (option-value option value))]
                (when (:transport options) (option-error "Choose one transport"))
                (when-not (and port (<= 0 port 65535))
                  (option-error "TCP port must be between 0 and 65535"))
                (recur more (assoc options :transport :tcp :port port)))
      "--dictionary" (recur more (update options :paths conj (option-value option value)))
      "--dictionary-encoding"
      (let [encoding (option-value option value)]
        (when-not (re-matches #"(?i)UTF-8|EUC-JP" encoding)
          (option-error "Dictionary encoding must be UTF-8 or EUC-JP"))
        (recur more (assoc options :encoding encoding)))
      (option-error (str "Unknown option: " option)))))

(defn run [args in out]
  (try
    (let [{:keys [paths encoding port transport help]} (parse-options args)]
      (if help
        (do (diagnostic usage) 0)
        (let [entries (dictionary/load-dictionaries paths encoding)]
          (if (= :tcp transport)
            (let [{:keys [^ServerSocket server-socket] :as server} (start-server port)]
              (try
                (let [host (.getHostAddress (.getInetAddress server-socket))
                      address (if (str/includes? host ":") (str "[" host "]") host)]
                  (diagnostic (str "Listening at " address ":" (.getLocalPort server-socket))))
                (accept-input server entries)
                0
                (finally (connection-close server))))
            (serve in out entries)))))
    (catch clojure.lang.ExceptionInfo e
      (diagnostic (ex-message e))
      1)
    (catch IOException e
      (diagnostic (ex-message e))
      1)))

(defn -main [& args]
  (let [status (run args System/in System/out)]
    (when-not (zero? status)
      (System/exit status))))
