(ns skklsp.dictionary-test
  (:require
   [clojure.java.io :as io]
   [clojure.test :refer [deftest is]]
   [skklsp.dictionary :as dictionary])
  (:import
   [java.nio.file Files]
   [java.nio.file.attribute FileAttribute]))

(defn- with-dictionaries [entries test-fn]
  (let [directory (.toFile (Files/createTempDirectory "skklsp-dictionaries" (make-array FileAttribute 0)))]
    (try
      (let [paths (mapv (fn [number [content encoding]]
                          (let [file (io/file directory (str number ".jisyo"))]
                            (spit file content :encoding encoding)
                            (.getPath file)))
                        (range) entries)]
        (test-fn paths))
      (finally
        (doseq [file (reverse (file-seq directory))]
          (io/delete-file file))))))

(deftest dictionary-ordering-and-annotations
  (with-dictionaries
    [["\uFEFF;; first\nかな /仮名;annotation/かな/仮名/\nおくr /送/[る/贈;note/送/]/贈/\nかな /カナ/\n" "UTF-8"]
     [";; second\nかな /仮名/佳奈/(concat \"ignored\")/\n" "UTF-8"]]
    (fn [paths]
      (let [entries (dictionary/load-dictionaries paths "UTF-8")]
        (is (= ["仮名" "かな" "カナ" "佳奈"] (dictionary/lookup entries "かな")))
        (is (= ["送" "贈"] (dictionary/lookup entries "おくr")))
        (is (= ["贈" "送"] (dictionary/lookup entries "おくr" "る")))
        (is (= [] (dictionary/lookup entries "unknown")))))))

(deftest literal-parentheses-and-brackets
  (with-dictionaries
    [["わらい /笑い/(笑)/(concat \"a\\057b\")/(concat \"a;b\")/\nかっこ /(/)/()/[/「/[;half/]/\nおくr /送/[る/送/]/\n" "UTF-8"]]
    (fn [paths]
      (let [entries (dictionary/load-dictionaries paths "UTF-8")]
        (is (= ["笑い" "(笑)"] (dictionary/lookup entries "わらい")))
        (is (= ["(" ")" "()" "[" "「" "]"] (dictionary/lookup entries "かっこ")))
        (is (= ["送"] (dictionary/lookup entries "おくr"))))))
  (with-dictionaries [["おくr /送/[る/送/\n" "UTF-8"]]
    (fn [paths]
      (is (thrown-with-msg? clojure.lang.ExceptionInfo #":1: Unclosed okuri block"
                            (dictionary/load-dictionaries paths "UTF-8"))))))

(deftest dictionary-paths-are-never-urls
  (with-dictionaries [["かな /仮名/\n" "UTF-8"]]
    (fn [[path]]
      (is (thrown-with-msg? clojure.lang.ExceptionInfo #"Cannot read dictionary"
                            (dictionary/load-dictionaries [(str (.toURL (.toURI (io/file path))))]
                                                          "UTF-8"))))))

(deftest euc-jp-dictionary
  (with-dictionaries [["かな /仮名/\n" "EUC-JP"]]
    (fn [paths]
      (is (= ["仮名"] (dictionary/lookup (dictionary/load-dictionaries paths "EUC-JP") "かな")))
      (is (thrown-with-msg? clojure.lang.ExceptionInfo #"Cannot read dictionary"
                            (dictionary/load-dictionaries paths "UTF-8"))))))

(deftest invalid-dictionary-entries
  (with-dictionaries [[";; comment\nかな 仮名\n" "UTF-8"]]
    (fn [paths]
      (is (thrown-with-msg? clojure.lang.ExceptionInfo #":2: Expected an SKK entry"
                            (dictionary/load-dictionaries paths "UTF-8")))))
  (is (= {} (dictionary/load-dictionaries [] "UTF-8"))))
