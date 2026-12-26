# CI execution time

One opportunity in the sole workflow, ci.yml. The test job installs Java
21 and Clojure CLI 1.12.0.1530, then runs clojure -M:test without restoring
the Maven repository. Enable Maven caching on the existing setup-java
step with cache set to maven and cache-dependency-path set to deps.edn.
The explicit path matters because this project has no pom.xml. Check that
a second run restores ~/.m2/repository. No new action reference is needed.

## Measurement

VM proxy for a cache hit, excluding queue time. The 35 jars on the test
classpath and their POMs were selected from deps-lock.json. Fetching those
70 files into an empty directory took 7.8933 s with 12 parallel curl workers,
Maven Central via repo.maven.apache.org and Clojars, including SHA-256
verification. Extracting a local 7,114,590-byte gzip tar of the same files
into a fresh directory took 0.043 s. Gross difference was **7.8503 seconds**
for that sample. Subtract cache service transfer and lookup overhead on a
hit. A miss also incurs save time. This single sample measures dependency
transfer and extraction only. Actual Actions savings depend on network
conditions, compression and Maven resolution and were not measured.

The job already cancels superseded runs by ref and has a 15-minute timeout.
There is one suite invocation, no repeated build and no max-jobs restriction.
No workflow or actions.lock edits in Stage 1.
