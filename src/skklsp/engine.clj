(ns skklsp.engine
  (:require
   [skklsp.dictionary :as dictionary]
   [skklsp.kana :as kana]))

(set! *warn-on-reflection* true)

(defn initial [profile]
  {:profile profile :mode :hiragana :stage :idle :pending kana/empty-pending})

(defn- reset-input [{:keys [profile mode]}]
  (assoc (initial profile) :mode mode))

(defn- script [mode ^String text]
  (if (= mode :katakana)
    (let [buf (.toCharArray text)]
      (dotimes [i (alength buf)]
        (let [c (int (aget buf i))]
          (when (<= 0x3041 c 0x3096)
            (aset buf i (char (+ 96 c))))))
      (String. buf))
    text))

(defn- selected [{:keys [candidates index suffix]}]
  (str (nth candidates index) suffix))

(defn- display [{:keys [stage mode reading suffix pending] :as state}]
  (case stage
    :idle (kana/visible-text pending)
    :select (str "▼" (selected state))
    :abbrev (str "▽" reading)
    :reading (str "▽" (script mode (str reading (when suffix "*") suffix))
                  (kana/visible-text pending))))

(defn- flush-pending [{:keys [pending suffix] :as state}]
  (-> state
      (update (if suffix :suffix :reading) str (kana/finish pending))
      (assoc :pending kana/empty-pending)))

(defn- convert [state entries]
  (let [{:keys [reading initial suffix stage] :as ready} (flush-pending state)
        candidates (dictionary/lookup entries (str reading initial) suffix)]
    (if (and (seq reading) (not= "" suffix) (seq candidates))
      (assoc ready :stage :select :return-stage stage :candidates candidates :index 0)
      ready)))

(defn- unselect [state]
  (-> state (assoc :stage (:return-stage state)) (dissoc :return-stage :candidates :index)))

(defn- pop-char [^String text]
  (subs text 0 (.offsetByCodePoints text (count text) -1)))

(defn- erase [{:keys [pending suffix reading] :as state}]
  (cond
    (pos? (:visible pending))
    (assoc state :pending {:text (pop-char (:text pending)) :visible (dec (:visible pending))})

    suffix (-> state (dissoc :initial :suffix) (assoc :pending kana/empty-pending))
    (seq reading) (assoc state :reading (pop-char reading) :pending kana/empty-pending)
    :else (reset-input state)))

(defn- syllable [{:keys [profile pending stage mode suffix] :as state} entries key]
  (let [[next-pending result] (kana/step (kana/profiles profile) pending key)
        next-state (assoc state :pending next-pending)]
    (if (= stage :idle)
      [next-state (script mode result)]
      (let [updated (update next-state (if suffix :suffix :reading) str result)]
        [(if (and suffix (seq result) (zero? (:visible next-pending)))
           (convert updated entries)
           updated)]))))

(defn- uppercase [{:keys [stage pending reading suffix] :as state} entries key]
  (let [letter (str (Character/toLowerCase ^char (first key)))]
    (cond
      (= :idle stage)
      (let [start (assoc (reset-input state) :stage :reading :reading "")]
        [(first (syllable start entries letter)) (script (:mode state) (kana/finish pending))])

      (and (nil? suffix) (or (seq reading) (= "n" (kana/visible-text pending))))
      (syllable (assoc (flush-pending state) :initial letter :suffix "") entries letter)

      :else (syllable state entries letter))))

(def ^:private page-size 7)

(defn- move-candidate [{:keys [index candidates] :as state} offset]
  (assoc state :index (mod (+ index offset) (count candidates))))

(defn- move-page [{:keys [index candidates] :as state} direction]
  (let [page (quot index page-size)
        pages (inc (quot (dec (count candidates)) page-size))]
    (assoc state :index (* page-size (mod (+ page direction) pages)))))

(declare advance)

(defn- selection [state entries key]
  (case key
    " " [(move-candidate state 1)]
    "x" [(move-candidate state -1)]
    "\t" [(move-page state 1)]
    "\u0002" [(move-page state -1)]
    ("\u0007" "\u001b" "\b" "\u007f") [(unselect state)]
    ("\r" "\n") [(reset-input state) (selected state)]
    (let [[next-state committed] (advance (reset-input state) entries key)]
      [next-state (str (selected state) committed)])))

(defn- advance
  "Return [new-state committed-text]. Only the preedit remains owned by the engine."
  [{:keys [profile stage mode pending] :as state} entries key]
  (let [idle? (= :idle stage)
        toggle? (or (= key "@") (and (= profile "standard") (= key "q")))]
    (cond
      (= :select stage) (selection state entries key)
      (= :direct mode) (if (= key "\n") [(assoc state :mode :hiragana)] [state key])
      (#{"\u0007" "\u001b"} key) [(reset-input state)]
      (#{"\b" "\u007f"} key) [(erase state)]
      (#{"\r" "\n"} key)
      (let [{:keys [reading suffix]} (flush-pending state)]
        [(reset-input state) (script mode (str reading suffix))])

      (and (not idle?) (= key " ")) [(convert state entries)]
      (= :abbrev stage) [(update state :reading str key)]

      (and toggle? (empty? (kana/visible-text pending)))
      (let [other (if (= :hiragana mode) :katakana :hiragana)]
        (if idle?
          [(assoc (reset-input state) :mode other)]
          [(reset-input state) (script other (str (:reading state) (:suffix state)))]))

      (and idle? (= key "l") (empty? (kana/visible-text pending)))
      [(assoc (reset-input state) :mode :direct)]

      (and idle? (= key "/"))
      [(assoc (reset-input state) :stage :abbrev :reading "") (script mode (kana/finish pending))]

      (re-matches #"[A-Z]" key) (uppercase state entries key)
      :else (syllable state entries key))))

(defn input-key [state entries key]
  (let [[next-state committed] (advance state entries key)]
    [next-state (kana/edits (display state) (str committed (display next-state)))]))
