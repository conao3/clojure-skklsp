<p align="center"><img src="docs/assets/banner.png" alt="skklsp: A Language Server that adds SKK Japanese input to any editor" width="880"></p>

<p align="center"><strong>A Language Server that adds SKK Japanese input to any editor</strong></p>

<p align="center"><a href="LICENSE"><img src="https://img.shields.io/github/license/conao3/clojure-skklsp" alt="License"></a> <a href="https://github.com/conao3/clojure-skklsp/stargazers"><img src="https://img.shields.io/github/stars/conao3/clojure-skklsp?style=flat" alt="GitHub stars"></a></p>

<p align="center"><a href="#installation">Installation</a> | <a href="#usage">Usage</a> | <a href="#development">Development</a> | <a href="#license">License</a></p>

<h1>skklsp</h1>

An LSP (Language Server Protocol) server for SKK Japanese input method, written in Clojure.

## Overview

clojure-skklsp converts standard romaji or AZIK input to hiragana, katakana
and dictionary candidates. Each connection owns one composition.
An editor integration needs to call the commands below and apply the returned
edits. The server does not modify documents on its own.

## Requirements

- Java 11 or later
- The Clojure CLI (the project pins the Clojure version in `deps.edn`)

## Installation

```bash
git clone https://github.com/conao3/clojure-skklsp.git
cd clojure-skklsp
```

## Usage

Launch the server as an editor child process over stdin/stdout:

```bash
clojure -M -m skklsp.core
```

Standard output is reserved for LSP messages. Diagnostics go to standard error.
To use a TCP client instead, start the server with `--tcp PORT` and connect to
the loopback address reported on standard error:

```bash
clojure -M -m skklsp.core --tcp 8765
```

Each connection has its own input state. Send `initialize` before executing
commands, and `shutdown` followed by an `exit` notification to close the session.

### Editor integration

Use `workspace/executeCommand` with one of these commands:

- `inputKey` takes a single character, for example `{"command":"inputKey","arguments":["k"]}`.
  Pending romaji is inserted visibly. When a rule completes, the response
  contains ordered `delete-backward` and `insert` edits to replace that romaji
  with kana. For example, `k` inserts `k`, then `a` returns
  `[{"command":"delete-backward","arguments":[1]},{"command":"insert","arguments":["か"]}]`.
- `lookupCandidates` takes one reading, for example
  `{"command":"lookupCandidates","arguments":["かな"]}`. It returns a list such
  as `["仮名","かな"]`, or `[]` if there is no match or no dictionary is loaded.
  The editor decides whether and where to display or insert a candidate.

Apply the edits in order at the cursor. Deletion counts Unicode code points.
Keep the cursor after the visible composition until commit or cancellation.
An empty list means that the key produced no visible change.

### Input modes and conversion

Start in hiragana. Use these single characters as the argument to `inputKey`.

| Key | Action |
| --- | --- |
| `q` (standard) or `@` (both profiles) | Toggle hiragana and katakana between syllables. During conversion, commit the reading in the other script. |
| `l` | Enter direct input between syllables. Ctrl-J (`\n`) returns to hiragana. |
| Uppercase letter | Begin a reading marked with ▽. A second uppercase letter starts okuri, separated by `*`. |
| `/` | Start an exact, case-sensitive abbreviation such as `/SKK`. |
| Space | Look up the reading or advance to the next candidate marked with ▼. A miss leaves the reading editable. |
| `x` | Select the previous candidate. |
| Tab or Ctrl-B | Jump to the start of the next or previous page of seven candidates, wrapping at either end. |
| Return (`\r`) or Ctrl-J | Commit the reading or candidate. Typing another ordinary key also commits a candidate and processes the key. |
| Escape or Ctrl-G | Return from selection to the reading, or discard the composition. |
| Backspace or DEL | Leave selection, erase pending input or remove the suffix or last reading character. |

With `かな /仮名/佳奈/`, typing `Kana` displays `▽かな`. Space selects
`▼仮名`, another Space selects `▼佳奈`, and Return leaves `佳奈`.
With `おくr /送/`, typing `OkuR` displays `▽おく*r`. The next `u`
completes the suffix and immediately selects `▼送る`. Lookup uses the
hiragana stem and the lowercase initial of the suffix.

### Romaji profiles

Set `params.initializationOptions.profile` to `"standard"` (default) or
`"azik"` in the LSP `initialize` request. Standard input recognizes `si` and
`shi`, contracted sounds such as `kya`, doubled consonants such as `kka`,
and `nn`, `n'` or a single `n` before a consonant as `ん`.

AZIK shortcuts take precedence over standard rules. For example, `kn` and
`kz` give `かん`, `kk` gives `きん`, `kp` gives `こう`, and `kyp` or `kgp`
gives `きょう`. Use `q` for `ん`, `;` for `っ`, `xa` for `しゃ`, `ca` for
`ちゃ`, `ds` for `です`, and `ms` for `ます`.

### Dictionaries

Load one or more local SKK dictionaries at startup:

```bash
clojure -M -m skklsp.core --dictionary ./SKK-JISYO.user --dictionary ./SKK-JISYO.L
```

Files are UTF-8 by default. Use `--dictionary-encoding EUC-JP` when all supplied
files are EUC-JP. A basic entry looks like `かな /仮名;annotation/かな/`. Lookup
uses the exact dictionary key, preserves candidate order (earlier files first),
and removes duplicates and annotations. The lookup command returns top-level
literals. During conversion, matching suffix blocks take priority. For example,
`おくr /送/贈/[る/贈/]/` prefers `贈る` for `OkuRu` and `送り` for `OkuRi`.
Expression candidates are ignored. Dictionary
files are read-only and are never downloaded or modified.

## Development

Run the Kaocha test suite or start a development REPL:

```bash
clojure -M:test
clojure -M:dev
```

- `skklsp.core` runs the stdio and TCP transports.
- `skklsp.subr` handles UTF-8 JSON and byte-counted LSP framing.
- `skklsp.handler` handles JSON-RPC and the session lifecycle.
- `skklsp.engine` manages composition, conversion and candidate selection.
- `skklsp.kana` compiles romaji profiles and produces input edits.
- `skklsp.dictionary` loads dictionaries and does exact candidate lookup.

### GraalVM native executable

With GraalVM JDK 21 and `native-image` on PATH, compile the server and build
a standalone executable from the project root.

```bash
classes=$(mktemp -d)
clojure -M -e "(binding [*compile-path* \"$classes\"] (compile 'skklsp.core))"
native-image -cp "$classes:$(clojure -Spath)" skklsp.core "$classes/skklsp"
"$classes/skklsp" --help
```

The classpath includes `resources/META-INF/native-image` for reflection,
resource inclusion, build-time initialization and EUC-JP support.

## License

MIT
