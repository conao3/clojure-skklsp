(ns skklsp.handler
  (:require
   [clojure.string :as str]
   [skklsp.dictionary :as dictionary]
   [skklsp.engine :as engine]
   [skklsp.kana :as kana]
   [skklsp.subr :as subr]))

(set! *warn-on-reflection* true)

(def PARSE_ERROR -32700)
(def INVALID_REQUEST -32600)
(def METHOD_NOT_FOUND -32601)
(def INVALID_PARAMS -32602)
(def SERVER_NOT_INITIALIZED -32002)

(def ^:private commands ["inputKey" "lookupCandidates"])

(defn error-response [id code message]
  (subr/json-rpc-obj {:id id :error {:code code :message message}}))

(defn- result-response [id result]
  (subr/json-rpc-obj {:id id :result result}))

(defn new-session []
  {:phase :new :engine (engine/initial "standard")})

(defn- one-key? [^String key]
  (and (string? key)
       (case (count key)
         1 (not (Character/isSurrogate (.charAt key 0)))
         2 (Character/isSurrogatePair (.charAt key 0) (.charAt key 1))
         false)))

(defn- execute-command [session dictionary id {:keys [command arguments]}]
  (case command
    "inputKey"
    (if (and (vector? arguments) (= 1 (count arguments)) (one-key? (first arguments)))
      (let [[next-engine edits] (engine/input-key (:engine session) dictionary (first arguments))]
        [(assoc session :engine next-engine) (result-response id edits)])
      [session (error-response id INVALID_PARAMS "inputKey requires one character")])

    "lookupCandidates"
    (if (and (vector? arguments) (= 1 (count arguments))
             (string? (first arguments)) (not (str/blank? (first arguments))))
      [session (result-response id (dictionary/lookup dictionary (first arguments)))]
      [session (error-response id INVALID_PARAMS "lookupCandidates requires one non-blank reading")])

    [session (error-response id INVALID_PARAMS "Unknown executeCommand command")]))

(defn- request-id? [id]
  (or (nil? id) (string? id)
      ;; JSON has no representation for the infinity read from an overflowing number.
      (and (number? id) (not (and (double? id) (infinite? id))))))

(defn invoke
  "Handle one JSON-RPC message and return [next-session response exit-code].
  Responses to valid notifications are suppressed."
  [{:keys [phase] :as session} dictionary {:keys [id jsonrpc method params] :as request}]
  (if-not (and (map? request) (= "2.0" jsonrpc) (string? method) (request-id? id))
    [session (error-response (when (request-id? id) id) INVALID_REQUEST "Invalid Request")]
    (let [request? (contains? request :id)
          profile (get-in params [:initializationOptions :profile] "standard")
          [next-session response exit-code]
          (cond
            (= "exit" method)
            (if request?
              [session (error-response id INVALID_REQUEST "exit must be a notification")]
              [session nil (if (= :shutdown phase) 0 1)])

            (= :shutdown phase)
            [session (error-response id INVALID_REQUEST "Server has shut down")]

            (= "initialize" method)
            (cond
              (not request?) [session]
              (not= :new phase)
              [session (error-response id INVALID_REQUEST "Already initialized")]
              (not (or (nil? params) (map? params)))
              [session (error-response id INVALID_PARAMS "initialize requires an object")]
              (not (contains? kana/profiles profile))
              [session (error-response id INVALID_PARAMS "profile must be standard or azik")]
              :else
              [(assoc session :phase :running :engine (engine/initial profile))
               (result-response id {:capabilities {:executeCommandProvider {:commands commands}}})])

            (= :new phase)
            [session (error-response id SERVER_NOT_INITIALIZED "Server not initialized")]

            (= "shutdown" method)
            (if request?
              [(assoc session :phase :shutdown) (result-response id nil)]
              [session])

            (and request? (= "workspace/executeCommand" method))
            (if (map? params)
              (execute-command session dictionary id params)
              [session (error-response id INVALID_PARAMS "executeCommand requires an object")])

            :else
            [session (error-response id METHOD_NOT_FOUND "Method not found")])]
      [next-session (when request? response) exit-code])))
