(ns skklsp.engine-test
  (:require
   [clojure.test :refer [deftest is]]
   [skklsp.engine :as engine]))

(def entries
  {"かな" ["仮名" "佳奈"]
   "かんじ" ["漢字" "感じ"]
   "ほん" ["本"]
   "おくr" ["送" "贈"]
   ["おくr" "る"] ["贈" "送"]
   "たb" ["食"]
   "SKK" ["Simple Kana to Kanji"]
   "あ" (mapv str (range 10))})

(defn- edit [^String text {:keys [command arguments]}]
  (case command
    "insert" (str text (first arguments))
    "delete-backward" (subs text 0 (.offsetByCodePoints text (count text) (- (first arguments))))))

(defn- type-keys
  ([keys] (type-keys "standard" keys))
  ([profile keys]
   (second
    (reduce (fn [[state text] key]
              (let [[next-state edits] (engine/input-key state entries (str key))]
                [next-state (reduce edit text edits)]))
            [(engine/initial profile) ""] keys))))

(deftest modes
  (doseq [[keys expected] {"kanji" "かんじ" "n!" "ん!" "nnka" "んか"
                           "nnyka" "んyか" "nnya" "んにゃ"
                           "nyan\r" "にゃん" "qgakkouqkana" "ガッコウかな"
                           "lKaNa q/\nkana" "KaNa q/かな" "Kanaq" "カナ"
                           "qKana " "▼仮名" "qKana \rka" "仮名カ"
                           "k\ba" "あ" "ky\ba" "か" "nKana" "ん▽かな"}]
    (is (= expected (type-keys keys)) keys)))

(deftest conversion
  (doseq [[keys expected] {"K" "▽k" "Kana" "▽かな" "Kana " "▼仮名"
                           "Kana  " "▼佳奈" "Kana   " "▼仮名" "Kana x" "▼佳奈"
                           "Kana \r" "仮名" "Kana ka" "仮名か" "Kana Hon " "仮名▼本"
                           "Kana \u0007" "▽かな" "Kana \u001b\u001b" ""
                           "Kana \b\b" "▽か" "Kana\r" "かな" "Hon " "▼本"
                           "Kanji " "▼漢字" "Nasi " "▽なし" "Nasi \r" "なし"
                           "A \t" "▼7" "A  \t\t" "▼0" "A \u0002" "▼7" "A \t\u0002" "▼0"}]
    (is (= expected (type-keys keys)) keys)))

(deftest okuri
  (doseq [[keys expected] {"OkuR" "▽おく*r" "OkuRu" "▼贈る" "OkuRu " "▼送る"
                           "OkuRi" "▼送り" "OkuRu\u0007" "▽おく*る"
                           "OkuRu\u0007 " "▼贈る" "OkuRu\u0007\b" "▽おく"
                           "TaBeru" "食べる" "TaBe\r" "食べ" "MiRu" "▽み*る"
                           "MiRu\r" "みる"}]
    (is (= expected (type-keys keys)) keys)))

(deftest abbrev
  (is (= "▽SKK" (type-keys "/SKK")))
  (is (= "Simple Kana to Kanjiかな" (type-keys "/SKK \rkana")))
  (is (= "▽SKK" (type-keys "/SKK \u0007")))
  (is (= "SKK" (type-keys "/SKK\r")))
  (is (= "▽a" (type-keys ["/" "a" "🙂" "\b"]))))

(deftest azik
  (doseq [[keys expected] {"kz" "かん" "kn" "かん" "kk" "きん" "kl" "こん"
                           "kp" "こう" "kq" "かい" "kw" "けい" "q" "ん"
                           "nk" "にん" "npa" "のうあ" "nsu" "んす" "kga" "きゃ" "ngp" "にょう"
                           "kyp" "きょう" "kyn" "きゃん" "xj" "しゅん"
                           "ca" "ちゃ" "xa" "しゃ" "ds" "です" "ms" "ます"
                           "kt" "こと" "srg" "するg" "ga;kp" "がっこう"
                           "@kyp@" "キョウ" "Kzji " "▼漢字" "TaBeru" "食べる"}]
    (is (= expected (type-keys "azik" keys)) keys)))
