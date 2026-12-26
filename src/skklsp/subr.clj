(ns skklsp.subr
  (:require
   [clojure.data.json :as json]
   [clojure.string :as str])
  (:import
   [java.io ByteArrayOutputStream EOFException InputStream OutputStream]
   [java.nio ByteBuffer]
   [java.nio.charset StandardCharsets]))

(set! *warn-on-reflection* true)

(def ^:private max-header-size (* 8 1024))
(def ^:private max-body-size (* 16 1024 1024))

(defn- read-header-line [^InputStream in remaining]
  (let [line (ByteArrayOutputStream.)]
    (loop [used 0]
      (when (> (+ used 2) remaining)
        (throw (ex-info "LSP headers exceed 8 KiB" {})))
      (let [b (.read in)]
        (cond
          (= -1 b)
          (if (zero? used) nil (throw (EOFException. "Incomplete LSP header")))

          (= 13 b)
          (if (= 10 (.read in))
            [(.toString line StandardCharsets/US_ASCII) (+ used 2)]
            (throw (ex-info "LSP headers must end in CRLF" {})))

          (or (= 9 b) (<= 32 b 126))
          (do (.write line b) (recur (inc used)))

          :else
          (throw (ex-info "Invalid byte in LSP header" {})))))))

(defn read-frame
  "Read one LSP frame's raw body. Return nil only for EOF between frames."
  ^bytes [^InputStream in]
  (loop [remaining max-header-size
         content-length nil]
    (if-let [[line used] (read-header-line in remaining)]
      (if (empty? line)
        (if (some? content-length)
          (let [body (.readNBytes in (int content-length))]
            (when-not (= content-length (alength body))
              (throw (EOFException. "Incomplete LSP body")))
            body)
          (throw (ex-info "Missing Content-Length header" {})))
        (let [[_ field value] (re-matches #"([A-Za-z0-9-]+):[ \t]*(.*)" line)]
          (when-not field
            (throw (ex-info "Invalid LSP header" {})))
          (if (re-matches #"(?i)content-length" field)
            (let [value (str/trim value)
                  length (when (re-matches #"[0-9]+" value) (parse-long value))]
              (when (some? content-length)
                (throw (ex-info "Duplicate Content-Length header" {})))
              (when-not (and length (<= length max-body-size))
                (throw (ex-info "Invalid Content-Length (expected 0 to 16 MiB)" {})))
              (recur (- remaining used) length))
            (recur (- remaining used) content-length))))
      (when (< remaining max-header-size)
        (throw (EOFException. "Incomplete LSP headers"))))))

(defn read-json [^bytes body]
  (let [decoder (.newDecoder StandardCharsets/UTF_8)
        source (str (.decode decoder (ByteBuffer/wrap body)))]
    (json/read-str source :key-fn keyword
                   :extra-data-fn (fn [_ _] (throw (ex-info "Extra JSON data" {}))))))

(defn str->bytes ^bytes [^String s]
  (.getBytes s StandardCharsets/UTF_8))

(defn serialize-json [message]
  (let [body (json/write-str message :escape-unicode false)]
    (str "Content-Length: " (alength (str->bytes body)) "\r\n\r\n" body)))

(defn write-json [^OutputStream out message]
  (.write out (str->bytes (serialize-json message)))
  (.flush out))

(defn json-rpc-obj [message]
  (assoc message :jsonrpc "2.0"))
