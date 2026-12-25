(ns skklsp.dictionary
  (:require
   [clojure.java.io :as io]
   [clojure.string :as str])
  (:import
   [java.io BufferedReader IOException InputStreamReader]
   [java.nio.charset Charset]))

(defn- okuri-ari?
  "Only a kana stem followed by the okurigana's initial letter can own okuri blocks."
  [reading]
  (re-matches #"[^\x00-\x7F].*[a-z]" reading))

(defn- expression?
  "Lisp expressions start with ASCII after the parenthesis, unlike text such as (笑)."
  [word]
  (re-matches #"\([\x00-\x7F].+" word))

(defn- candidates [reading body]
  (loop [[item & more] (str/split body #"/")
         okuri-block? false
         result []]
    (cond
      (nil? item)
      (if okuri-block?
        (throw (ex-info "Unclosed okuri block" {}))
        result)

      okuri-block?
      (recur more (not= "]" item) result)

      (and (okuri-ari? reading) (str/starts-with? item "[") (not (str/ends-with? item "]")))
      (recur more true result)

      :else
      (let [[word] (str/split item #";" 2)]
        (recur more false
               (if (or (str/blank? word) (expression? word))
                 result
                 (conj result word)))))))

(defn- add-line [dictionary number line]
  (if (or (str/blank? line) (str/starts-with? line ";"))
    dictionary
    (let [[_ reading body] (re-matches #"(\S+)[ \t]+/(.*)/[ \t]*" line)]
      (when-not reading
        (throw (ex-info "Expected an SKK entry (reading /candidate/)" {:line number})))
      (try
        (update dictionary reading (fnil into []) (candidates reading body))
        (catch clojure.lang.ExceptionInfo e
          (throw (ex-info (ex-message e) {:line number} e)))))))

(defn- read-dictionary [path encoding dictionary]
  (try
    (with-open [reader (BufferedReader.
                        (InputStreamReader. (io/input-stream (io/file path))
                                            (.newDecoder (Charset/forName encoding))))]
      (reduce (fn [result [number line]]
                (add-line result number (if (= 1 number)
                                          (str/replace-first line #"^\uFEFF" "")
                                          line)))
              dictionary
              (map vector (iterate inc 1) (line-seq reader))))
    (catch clojure.lang.ExceptionInfo e
      (let [line (:line (ex-data e))]
        (throw (ex-info (str "Dictionary " path ":" line ": " (ex-message e))
                        {:path path :line line} e))))
    (catch IOException e
      (throw (ex-info (str "Cannot read dictionary " path ": " (ex-message e))
                      {:path path} e)))))

(defn load-dictionaries
  "Load ordered literal candidate lists from SKK dictionaries."
  [paths encoding]
  (let [dictionary (reduce (fn [entries path] (read-dictionary path encoding entries))
                           {} paths)]
    (update-vals dictionary #(into [] (distinct) %))))

(defn lookup [dictionary reading]
  (get dictionary reading []))
