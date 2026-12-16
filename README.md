<p align="center"><img src="docs/assets/banner.png" alt="clojure-skklsp: A Language Server that adds SKK Japanese input to any editor" width="880"></p>

<p align="center"><strong>A Language Server that adds SKK Japanese input to any editor</strong></p>

<p align="center"><a href="LICENSE"><img src="https://img.shields.io/github/license/conao3/clojure-skklsp" alt="License"></a> <a href="https://github.com/conao3/clojure-skklsp/stargazers"><img src="https://img.shields.io/github/stars/conao3/clojure-skklsp?style=flat" alt="GitHub stars"></a></p>

<p align="center"><a href="#installation">Installation</a> | <a href="#usage">Usage</a> | <a href="#development">Development</a> | <a href="#license">License</a></p>

<h1>clojure-skklsp</h1>

An LSP (Language Server Protocol) server for SKK Japanese input method, written in Clojure.

## Overview

clojure-skklsp is a small LSP server for SKK-style Japanese input. It converts
romaji to hiragana and can look up literal candidates in local SKK dictionaries.
An editor integration needs to call the commands below and apply the returned
edits; the server does not modify documents on its own.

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
  with hiragana. For example, `k` inserts `k`, then `a` returns
  `[{"command":"delete-backward","arguments":[1]},{"command":"insert","arguments":["か"]}]`.
- `lookupCandidates` takes one reading, for example
  `{"command":"lookupCandidates","arguments":["かな"]}`. It returns a list such
  as `["仮名","かな"]`, or `[]` if there is no match or no dictionary is loaded.
  The editor decides whether and where to display or insert a candidate.

Both traditional spellings such as `si` and alternatives such as `shi` work.
The server also recognizes contracted sounds such as `kya`, doubled consonants
such as `kka`, and `nn` or `n'` for `ん`. Literal text outside a romaji rule is
left unchanged.

### Dictionaries

Load one or more local SKK dictionaries at startup:

```bash
clojure -M -m skklsp.core --dictionary ./SKK-JISYO.user --dictionary ./SKK-JISYO.L
```

Files are UTF-8 by default. Use `--dictionary-encoding EUC-JP` when all supplied
files are EUC-JP. A basic entry looks like `かな /仮名;annotation/かな/`. Lookup
uses the exact dictionary key, preserves candidate order (earlier files first),
and removes duplicates and annotations. It uses top-level literal candidates
only; okuri-specific blocks and expression candidates are ignored. Dictionary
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
- `skklsp.kana` compiles romaji rules and produces input edits.
- `skklsp.dictionary` loads dictionaries and does exact candidate lookup.

## License

MIT
