(ns skklsp.kana-test
  (:require
   [clojure.test :refer [deftest is]]
   [skklsp.kana :as kana]))

(defn- type-keys [input]
  (second
   (reduce (fn [[pending visible] key]
             (let [[next-pending edits] (kana/input-key pending (str key))]
               [next-pending
                (reduce (fn [text {:keys [command arguments]}]
                          (case command
                            "insert" (str text (first arguments))
                            "delete-backward" (subs text 0 (- (count text) (first arguments)))))
                        visible edits)]))
           [kana/empty-pending ""] input)))

(deftest compile-kana-tables
  (is (= "あ" (get (kana/compile kana/basic-rule) "a")))
  (is (= "き" (get (kana/compile kana/basic-rule) "ki")))
  (is (not (contains? (kana/compile kana/basic-rule) "yi")))
  (is (= "きん" (get (kana/compile kana/rule-b) "kk")))
  (is (not (contains? (kana/compile kana/rule-b) "mn")))
  (is (thrown? clojure.lang.ExceptionInfo (kana/compile {})))
  (is (thrown? clojure.lang.ExceptionInfo (kana/table-compiler {:first [""] :table {"a" []}}))))

(deftest incremental-conversion
  (is (= [{:text "ny" :visible 2} [{:command "insert" :arguments ["y"]}]]
         (kana/input-key {:text "n" :visible 1} "y")))
  (is (= [kana/empty-pending [{:command "delete-backward" :arguments [2]}
                              {:command "insert" :arguments ["にゃ"]}]]
         (kana/input-key {:text "ny" :visible 2} "a")))
  (doseq [[input expected] {"kana" "かな"
                            "sikaku" "しかく"
                            "shichitsu" "しちつ"
                            "gakkou" "がっこう"
                            "chotto" "ちょっと"
                            "kan'ji" "かんじ"
                            "konnichiha" "こんにちは"
                            "konnnichiha" "こんにちは"
                            "nn" "ん"
                            "nnya" "んにゃ"
                            "nny!" "んy!"
                            "nnyk" "んyk"
                            "ny!" "ny!"
                            "ny" "ny"
                            "k!a" "k!あ"
                            "kyka" "kyか"
                            "kwa" "kわ"
                            "日本語" "日本語"}]
    (is (= expected (type-keys input)) input)))
