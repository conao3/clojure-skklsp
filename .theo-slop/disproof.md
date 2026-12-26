# Stage 2 independent review

Reviewed 71e394d8d2e946ee1404b0aed362048da72a0603 against source b1b58f0e15f295497a5ac62549a79b795332fe71.

Five survived, two were disproved and none were vetoed. The audit alone accounts for four survivors and one rejection. CI1 and P1 cover the two companion proposals. A disproved proposal failed the evidence threshold even where the reported observation was reproducible.

## F1 (survived) Hidden n leaks into unmatched input

kana.clj:112-136, engine.clj:57-65

Both kana-test/type-keys and engine-test/type-keys produced んny! and んnyk for nny! and nnyk. The second n is available to complete nnya (んにゃ), but after y only y is visible. Return commits んy. Fallback copies the first character of ny regardless of visibility. Preserve ordinary ny! and successful nnya while dropping only the hidden character on failure.

## F2 (survived) A silent key can delete unrelated text

handler.clj:95-102, core.clj:28-43

Sent framed initialize and inputKey requests through core/serve. An a alone inserts あ. A preceding k request inserts k before a replaces it with か. Without an id, k returns nothing yet a still deletes one code point and inserts か. The loop retains next-session even without a response. This violates the editor ownership rule in README.md. Guard command dispatch by id presence, preserving explicit null ids and exit notifications.

## F3 (disproved) Literal commit semantics are unproven

engine.clj:22-28,112-117, dictionary.clj:80-87, README.md:75-83

Reproduced q/かな displaying ▽かな, Space selecting ▼仮名 and either Return or Ctrl-J committing カナ without selection. Exact, case-sensitive matching holds. The active script also governs ordinary reading commits. The abbrev test covers ASCII commit and emoji erasure, neither of which distinguishes script policies. The documentation does not settle raw hiragana commit in katakana mode. Reject the proposed behavior change without a stronger contract.

## F4 (survived) Two private overrides are redundant

kana.clj:24-31,49,66-78,100-105

Compiled basic-rule gives fu = ふ and wo = を. Reloaded the source in memory after deleting only those two later pairs. Full equality held for kana-rule and profiles, including both prefix sets and generated AZIK rules. Keep both public keys, all compiler inputs and every public var.

## F5 (survived) Three direct dependencies are unused by project code

deps.edn:5-8, Makefile, flake.nix, resources/META-INF/native-image

No references to tools.logging, core.match or byte-streams in source, tests, dev, build hooks or native metadata. All tests passed without those jars or their extra transitive libraries. This verifies local JVM nonuse only. Before shipping removal, check downstream classpaths, regenerate deps-lock.json, run Kaocha and verify the Nix jar and native build. No downstream or packaging guarantee follows from the minimal run.

## CI1 (disproved) Maven cache savings remain unverified

.github/workflows/ci.yml, ci-wins.md

The sole job runs the suite once. setup-java has no cache and deps.edn is a possible key. The 7.8503 s difference compares a network fetch with local extraction. It omits remote restoration, misses and save time. No repeated Actions hit or job timing supports a verified win. Leave workflow and lock unchanged.

## P1 (survived) Long katakana composition exceeds the threshold

engine.clj:14-17,22-28, input-key and 10wh.md

The private script helper runs on both reading displays. Repeated the harness with alternating AB and BA order. All UTF-16 units and every final state matched. Paired geometric speedup was 22.98x with a 95% interval lower endpoint of 18.21x. Limit the claim to the measured long reading. Preserve the identity path for other modes and the exact inclusive range. No short-input, transport or suite speedup established.

## Verification scope

OpenJDK 21.0.13 ran all four namespaces via clojure.main and clojure.test with src, resources, test and four lockfile hash-checked jars (Clojure 1.12.8, spec.alpha 0.5.238, core.specs.alpha 0.4.74 and data.json 2.5.2). The 19 tests and 161 assertions passed, matching baseline counts. The recorded 2.646 s Kaocha median uses a different runner and was excluded from comparisons.

The kana tests check incremental edits, engine tests apply them, core tests exercise frames and session state, and dictionary tests cover literal parsing and decoding. No sleep calls or proposed victim wait reductions were found. Retain all tests and waits. Public names across six namespaces matched api-surface.before.txt. Preserve signatures, data, CLI and wire contracts. External consumers were unavailable for testing.

For P1 use the 10wh.md harness with a 256 MiB fixed heap, 2,048 starting kana and 256 vowel keys. Alternate which implementation runs first on every pair. Discard six warmup pairs and retain twelve. disproof.json records original and candidate nanoseconds in that column order. Apply the same paired log-ratio t interval with 11 degrees of freedom. This remains a single JVM stress test.
