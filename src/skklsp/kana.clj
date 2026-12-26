(ns skklsp.kana
  (:refer-clojure :exclude [compile]))

(set! *warn-on-reflection* true)

(defn compile [{:keys [compiler] :as rule}]
  (when-not (fn? compiler)
    (throw (ex-info "Kana rule is missing a compiler" {})))
  (compiler rule))

(defn table-compiler [{:keys [first branch table]}]
  (when (= (some? first) (some? branch))
    (throw (ex-info "Kana tables require exactly one of :first or :branch" {})))
  (let [columns (or first branch)]
    (into {}
          (mapcat (fn [[row values]]
                    (when-not (= (count columns) (count values))
                      (throw (ex-info "Kana row length does not match its columns" {:row row})))
                    (for [[column value] (map vector columns values)
                          :when (some? value)]
                      [(if first (str column row) (str row column)) value])))
          table)))

(def basic-rule
  {:compiler table-compiler
   :first ["" "k" "s" "t" "n" "h" "f" "m" "y" "r" "w"]
   :table {"a" ["あ" "か" "さ" "た" "な" "は" "ふぁ" "ま" "や" "ら" "わ"]
           "i" ["い" "き" "し" "ち" "に" "ひ" "ふぃ" "み" nil "り" nil]
           "u" ["う" "く" "す" "つ" "ぬ" "ふ" "ふ" "む" "ゆ" "る" nil]
           "e" ["え" "け" "せ" "て" "ね" "へ" "ふぇ" "め" nil "れ" nil]
           "o" ["お" "こ" "そ" "と" "の" "ほ" "ふぉ" "も" "よ" "ろ" "を"]}})

(def rule-b
  {:compiler table-compiler
   :branch ["z" "n" "k" "j" "d" "l"]
   :table {"k" ["かん" "かん" "きん" "くん" "けん" "こん"]
           "s" ["さん" "さん" "しん" "すん" "せん" "そん"]
           "t" ["たん" "たん" "ちん" "つん" "てん" "とん"]
           "n" ["なん" "ん" "にん" "ぬん" "ねん" "のん"]
           "h" ["はん" "はん" "ひん" "ふん" "へん" "ほん"]
           "f" ["ふぁん" "ふぁん" "ふぃん" "ふん" "ふぇん" "ふぉん"]
           "m" ["まん" nil "みん" "むん" "めん" "もん"]
           "y" ["やん" "やん" nil "ゆん" nil "よん"]
           "r" ["らん" "らん" "りん" "るん" "れん" "ろん"]
           "w" ["わん" "わん" "うぃん" nil "うぇん" "うぉん"]}})

(def ^:private extended-rules
  (merge
   {"shi" "し" "chi" "ち" "tsu" "つ" "ji" "じ" "nn" "ん" "n'" "ん"}
   (into {}
         (for [[prefix values] [["g" ["が" "ぎ" "ぐ" "げ" "ご"]]
                                ["z" ["ざ" "じ" "ず" "ぜ" "ぞ"]]
                                ["d" ["だ" "ぢ" "づ" "で" "ど"]]
                                ["b" ["ば" "び" "ぶ" "べ" "ぼ"]]
                                ["p" ["ぱ" "ぴ" "ぷ" "ぺ" "ぽ"]]]
               [vowel value] (map vector "aiueo" values)]
           [(str prefix vowel) value]))
   (into {}
         (for [[prefix kana] [["ky" "き"] ["sy" "し"] ["sh" "し"] ["ty" "ち"]
                              ["ch" "ち"] ["ny" "に"] ["hy" "ひ"] ["my" "み"]
                              ["ry" "り"] ["gy" "ぎ"] ["zy" "じ"] ["j" "じ"]
                              ["by" "び"] ["py" "ぴ"]]
               [vowel small] [[\a "ゃ"] [\u "ゅ"] [\o "ょ"]]]
           [(str prefix vowel) (str kana small)]))))

(def kana-rule (merge (compile basic-rule) extended-rules))

(def ^:private azik-rule
  (let [alternate (into {}
                        (for [stem ["k" "h" "m" "n" "p"]
                              vowel ["a" "u" "o"]]
                          [(str stem "g" vowel) (kana-rule (str stem "y" vowel))]))
        syllables (merge kana-rule alternate
                         {"xa" "しゃ" "xi" "し" "xu" "しゅ" "xe" "しぇ" "xo" "しょ"
                          "ca" "ちゃ" "ci" "ち" "cu" "ちゅ" "ce" "ちぇ" "co" "ちょ"
                          "je" "じぇ" "wi" "うぃ" "we" "うぇ"})]
    (merge
     syllables
     (into {}
           (for [stem ["k" "s" "t" "n" "h" "f" "m" "y" "r" "w" "g" "z" "d" "b" "p"
                       "kg" "hg" "mg" "ng" "pg"
                       "ky" "sy" "ty" "ny" "hy" "my" "ry" "gy" "zy" "by" "py" "x" "c" "j"]
                 [key vowel ending] [["z" "a" "ん"] ["n" "a" "ん"] ["k" "i" "ん"]
                                     ["j" "u" "ん"] ["d" "e" "ん"] ["l" "o" "ん"]
                                     ["q" "a" "い"] ["h" "u" "う"] ["w" "e" "い"] ["p" "o" "う"]]
                 :let [base (syllables (str stem vowel))]
                 :when base]
             [(str stem key) (str base ending)]))
     (compile rule-b)
     {"q" "ん" ";" "っ" ":" "ー" "nn" "ん" "mn" "もの"
      "kt" "こと" "kr" "から" "km" "かも" "sr" "する" "st" "した"
      "ss" "せい" "tt" "たち" "tr" "たら" "tm" "ため" "nt" "にち"
      "ms" "ます" "mt" "また" "ds" "です" "dm" "でも" "dr" "である"
      "fm" "ふむ" "fr" "ふる" "fp" "ふぉー" "wp" "うぉー" "yr" "よる"
      "gr" "がら" "gt" "ごと" "ht" "ひと" "rr" "られ" "wr" "われ" "wt" "わた"
      "sm" "しも" "tb" "たび" "dg" "だが" "mr" "まる" "zr" "ざる"
      "nr" "なる" "nb" "ねば" "br" "ばら" "bt" "びと" "xt" "しゅつ"})))

(defn- profile [rules]
  {:rules rules
   :prefixes (into #{} (mapcat (fn [rule] (map #(subs rule 0 %) (range 1 (count rule)))))
                   (keys rules))})

(def profiles {"standard" (profile kana-rule) "azik" (profile azik-rule)})

(def empty-pending {:text "" :visible 0})

(defn visible-text [{:keys [text visible]}]
  (subs text (- (count text) visible)))

(defn finish [pending]
  (let [s (visible-text pending)]
    (if (= "n" s) "ん" s)))

(defn step
  "Return [remaining-pending completed-text]. A hidden second n can start the next syllable."
  [{:keys [rules prefixes] :as profile} {:keys [text visible] :as pending} key]
  (let [input (str text key)]
    (cond
      (and (= text "n") (zero? visible) (not (re-matches #"[aiueoy]" key)))
      (step profile empty-pending key)

      (= "nn" input) [{:text "n" :visible 0} "ん"]
      (rules input) [empty-pending (rules input)]
      (prefixes input) [{:text input :visible (inc visible)} ""]

      (and (= text key) (re-matches #"[bcdfghjkmprstz]" key))
      [pending "っ"]

      (empty? text) [empty-pending key]

      :else
      ;; Emit only a visible first character and reconsider the suffix.
      (let [rest-text (subs text 1)
            [next-pending result] (step profile {:text rest-text :visible (count rest-text)} key)]
        [next-pending (str (when (= visible (count text))
                             (if (= text "n") "ん" (subs text 0 1)))
                           result)]))))

(defn edits
  "Replace the client's previous preedit, measuring deletion in Unicode code points."
  [^String before ^String after]
  (let [append? (.startsWith after before)
        added (if append? (subs after (count before)) after)]
    (cond-> []
      (not append?) (conj {:command "delete-backward" :arguments [(.codePointCount before 0 (count before))]})
      (seq added) (conj {:command "insert" :arguments [added]}))))

(defn input-key [pending key]
  (let [[next-pending result] (step (profiles "standard") pending key)]
    [next-pending (edits (visible-text pending) (str result (visible-text next-pending)))]))
