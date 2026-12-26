# Stage 1 audit

At b1b58f0, all ten full JVM suites passed. Median wall time was 2.646 s.
The five findings below await independent review. No application or test changes.

| ID | Impact | Reproduction and review |
| --- | --- | --- |
| F2 | Possible deletion of unrelated editor text | A command notification changes the pending key without returning its edit. Reproduce with the two messages below. |
| F1 | Extra character in standard input | Type `nny!`. The hidden second n reappears as literal text. Compare with `nnya`, where it must participate in the syllable. |
| F3 | Literal abbreviation changes on commit | Type `q/かな` then Return. Confirm whether exact abbreviation input should stay literal through commit. |
| F4 | Duplicate rule data | Compare compiled basic rules for `fu` and `wo` with the later identical literals. |
| F5 | Three unused direct jars | The full suite passed with those jars omitted. Dependency resolution and native packaging still need separate checks. |

After initialize, send each JSON body in its own frame.

```json
{"jsonrpc":"2.0","method":"workspace/executeCommand","params":{"command":"inputKey","arguments":["k"]}}
{"jsonrpc":"2.0","id":1,"method":"workspace/executeCommand","params":{"command":"inputKey","arguments":["a"]}}
```

The second response asks for delete-backward 1 then insert か. The first
message returned no edits, so the client has no pending k to delete.

## Test review

Reviewed all four test namespaces. No purge recommended. Kana tests check
incremental pending state and edits, engine tests apply edits across modes,
and core tests exercise framed messages and session boundaries. Similar
inputs at these layers check different contracts. The dictionary tests
distinguish literal syntax, ordering, decoding and error paths. No sleeps
were present. No victim process sleeps were flagged.

See audit.json for locations, observed outputs and verification limits.
