(ns user
  (:require
   [skklsp.core :as skklsp]))

(alter-var-root #'*warn-on-reflection* (constantly true))

(def server (atom nil))

(defn stop []
  (when-let [{:keys [listener worker]} @server]
    (skklsp/connection-close listener)
    @worker
    (reset! server nil)))

(defn go
  ([] (go 8765))
  ([port]
   (stop)
   (let [listener (skklsp/start-server port)]
     (reset! server {:listener listener
                     :worker (future (skklsp/accept-input listener))}))))
