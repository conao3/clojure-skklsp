(ns skklsp.kana
  (:refer-clojure :exclude [compile]))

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
   {"shi" "し" "chi" "ち" "tsu" "つ" "fu" "ふ" "ji" "じ" "nn" "ん" "n'" "ん"}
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

(def ^:private prefixes
  (into #{} (mapcat (fn [rule] (map #(subs rule 0 %) (range 1 (count rule)))))
        (keys kana-rule)))

(defn- insert-text [value]
  {:command "insert" :arguments [value]})

(defn- replace-tail [length value]
  (cond-> []
    (pos? length) (conj {:command "delete-backward" :arguments [length]})
    true (conj (insert-text value))))

(def empty-pending {:text "" :visible 0})

(defn input-key
  "Return [pending edits] for one key. Track how much romaji is visible in the client."
  [{:keys [text visible]} key]
  (cond
    (and (= text "n") (zero? visible) (not (re-matches #"[aiueoy]" key)))
    (input-key empty-pending key)

    (and (= text key) (re-matches #"[bcdfghjkmprstz]" key) (prefixes key))
    [{:text key :visible 1} (replace-tail 1 (str "っ" key))]

    :else
    (let [input (str text key)]
      (loop [start 0]
        (if (> start (count text))
          [empty-pending [(insert-text key)]]
          (let [suffix (subs input start)
                tail-length (min visible (- (count text) start))]
            (cond
              (= "nn" suffix)
              ;; A following vowel may still use the second n, as in konnichiha.
              [{:text "n" :visible 0} (replace-tail tail-length "ん")]

              (contains? kana-rule suffix)
              [empty-pending (replace-tail tail-length (kana-rule suffix))]

              (prefixes suffix)
              [{:text suffix :visible (inc tail-length)} [(insert-text key)]]

              :else (recur (inc start)))))))))
