# LSP hardening — findings and decisions

Status: implementation-ready
Scope: `tools/lsp` on `main` at `b394ded1c`
Implementation plan: [`lsp-hardening-impl.md`](lsp-hardening-impl.md)

## Problem

A full review of `tools/lsp` found the module builds and its test suite passes, but several
paths break in a real client. The most costly are: the VCG code lens never executes, a file
whose first parse fails stays permanently unusable, and opening a workspace folder starts a
thread that busy-spins a CPU core. A second group makes the server analyse the file on disk
instead of the editor buffer, resolves symbols with a type solver that never learns the
project sources, and emits invalid ranges for KeY `.key` symbols.

Nothing in this document changes the wire protocol or the public Kotlin API of the other
tools. All work is inside `tools/lsp`, its tests, and its changelog bullet.

## Findings

Severity: C = broken core behaviour, I = user-visible defect, M = polish.

| ID | Sev | Location | Symptom and trigger |
|----|-----|----------|---------------------|
| F1 | C | `CodeLensCollector.kt:27`, `actions/VerifyMethod.kt:52,55,154` | `workspace/executeCommand` runs on the ServiceLoader instance while the lens was built by a throwaway `VerifyMethod()` whose cache dies with it; additionally the JSON argument arrives as `Double` and `as? Int` yields null. Result: the "Verify method (VCG)" lens always answers "Method not available for verification". |
| F2 | C | `JmlTextDocumentService.kt:92,99,108-110,162-190` | Only the success path removes the entry from `inParsing`; a `readText` failure, a `Storage#getSourceRoot` exception (package does not match the directory), or a cancelled-before-start parse leaves a failed/cancelled future there forever, so every later request for that URI fails. Trigger: `didOpen` of a file that is not on disk yet (new unsaved buffer), or a package/path mismatch. Survives save and `didChange`. |
| F3 | C | `ProjectDefinitionService.kt:63-79` | `newWatchers` starts a thread whose loop calls the non-blocking `ws.poll()`, spinning at 100% CPU for the whole session whenever `initialize` carries a workspace folder. |
| F4 | I | `JmlTextDocumentService.kt:236` | `languageId != "text/java" \|\| languageId != "java"` is a tautology; every open document is parsed as Java. Opening a `.key` file publishes Java parse diagnostics and throws inside the notification. |
| F5 | I | `JmlTextDocumentService.kt:233-254`, `parseSync:90-103`, `semanticTokensFull:499-508` | `didOpen` ignores `textDocument.text` and `didChange` ignores `contentChanges`; the file is re-read from disk. Unsaved edits are invisible; a new unsaved file cannot be analysed at all. |
| F6 | I | `JmlTextDocumentService.kt:62,85-88,124` | `version` is never written, so `isUpToDate` is always false: every hover/code-lens/code-action/diagnostic re-reads and re-parses, and each success sends a `window/showMessage` log line. |
| F7 | I | `JmlTextDocumentService.kt:64-83,134-147`, `Node#getSymbolResolver` | `config.setSymbolResolver(...)` happens once in `init` with no source folders; `updateTypeSolver` only patches already-cached CUs. Every freshly parsed CU gets a classloader-only resolver, so project classes do not resolve. |
| F8 | I | `symbols/KeyCatchSymbols.kt:17-24,53-59,78-97` | `asStartPosition` treats ANTLR's 1-based line as a 0-based LSP line; `asStopPosition` computes `charPositionInLine + startIndex - stopIndex`, which is before the start for every non-empty token. `Range()` is used as a selection range. Clients may reject or misplace `.key` symbols. |
| F9 | I | `JmlTextDocumentService.kt:197-224` | `localFilePath` only strips `file://`; percent-encoded paths (`%20`, UTF-8 names) and UNC authorities are not decoded, so the file cannot be read (feeds F2). |
| F10 | I | `JmlTextDocumentService.kt:256-288,340-358` | `hover` catches `jdk.jshell.UnresolvedReferenceException`, but JavaParser throws `UnsolvedSymbolException`; `declaration` has no guard, so "go to declaration" on an unresolved name returns a JSON-RPC error instead of an empty result. |
| F11 | I | `ProjectDefinitionService.kt:21-40`, `project/Project.kt:49-53` | `initialize` writes `jmlproject.json` into every workspace root, starts the F3 watcher, and then nothing reads the config (`get` has no callers and is keyed by document path instead of the discovered config path). |
| F12 | M | `JmlLanguageServer.kt:41,127-132` | `shutdown()` shuts down `ForkJoinPool.commonPool()`, which is a no-op, then awaits termination for 5 s: every shutdown request blocks 5 s. |
| F13 | M | `main.kt:48-64,81-97` | Log file hardcoded to `/tmp/lsp.log`; `--server` re-binds in a tight loop with no backoff, so a busy port spins and floods the log. |
| F14 | M | `JmlTextDocumentService.kt:550-551` | LSP `character` is mapped to JavaParser `column` without `+1`; hover/declaration at a token's first character miss. |
| F15 | M | `JmlTextDocumentService.kt:480-497` | Positions outside every node (e.g. after the last character) are dropped by `mapNotNull`, returning fewer ranges than requested. |
| F16 | M | `actions/AddBoundary.kt`, `actions/ExpandQuantifierDomain.kt` | Both advertise code actions with no `edit`/`command` and a `TODO` `execute`: visible in the IDE, doing nothing. |
| F17 | M | `JmlLanguageServer.kt:93,101` | `workspaceSymbolProvider` is advertised while `symbol` delegates to the no-op default; `foldingRange` is an empty stub, so it must not be advertised either. |
| F18 | M | `JmlTextDocumentService.kt:430-432` | The `CreateKeyProjectFile` command is added to every code-action response, including non-Java files. |
| F19 | M | tests | No test drives `workspace/executeCommand` through JSON, opens a buffer that is not on disk, opens a `.key` file, or checks `.key` ranges; `VerifyMethodProgressTest` passes a Kotlin `Int` straight to `execute`. |

## Decisions

**D1 — The open buffer is the source of truth.** `AstRepository` keeps `contents: Map<Uri, String>`
filled by `didOpen` (`textDocument.text`) and `didChange` (last full-sync change), cleared by
`didSave`/`didClose`. Parsing uses the buffer first, disk second. Empty content is not a parse
failure; it is parsed like any other text. This is the minimal change that makes an LSP
behave like an LSP without introducing incremental sync (the server keeps `TextDocumentSyncKind.Full`).

**D2 — Cache by content hash.** `cached[uri]` is valid only when `version[uri] == crc32(content)`.
`invalidate` drops the cache entry but no longer needs to run on every `didChange`; the hash
comparison does the work. This makes F6's `version`/`cached` real instead of dead code.

**D3 — In-flight parses are transient.** `inParsing` never keeps an entry after completion, success
or failure (`whenComplete` with `remove(key, future)`). `invalidate` cancels and removes. A parse
failure is reported through the returned `ParseResult`/exception, not by pinning the URI.

**D4 — One parser per request, configured from the current source folders.** `AstRepository` holds
a `@Volatile JavaSymbolSolver` rebuilt from `sourceFolders`; `createJavaParser()` builds a fresh
`ParserConfiguration` with that solver. Folders added later invalidate the AST cache so the next
request parses with the new solver. The old `updateTypeSolver()` node-data patching is removed.

**D5 — One action registry, stateless actions.** `JmlLanguageServer.actions` (ServiceLoader) is the
only registry; collectors receive it. Actions may not keep per-instance state across
`createCodeAction`/`createCodeLens` and `execute`. State that must survive the client round trip
travels in the command arguments: `(uri: String, range: Range)`. `execute` resolves the node from
`AstRepository` again. Arguments are decoded with `GsonHelper.unwrap`, never with `as? Int`.
`CodeActionCollector`'s per-node-class table is safe only under this invariant; the KDoc states it.

**D6 — LSP positions are 0-based, ranges end-exclusive.** `Position.toJavaParser` adds 1 to the
column; `JPosition.toLsp` subtracts 1 from it. KeY symbol ranges are computed as
`start = (line - 1, charPositionInLine)` and `end = (line - 1, charPositionInLine + length)`,
where `length = stopIndex - startIndex + 1`. A selection range is always inside its symbol range.

**D7 — File URIs are decoded with `java.net.URI`.** `Uri.path` uses `Paths.get(URI(value))`, falling
back to the old prefix strip only for non-`file` schemes. `localFilePath` is deleted.

**D8 — Unresolved symbols are normal.** Hover and declaration wrap resolution in `runCatching`:
hover returns the "unresolved" markdown, declaration returns an empty `Either.forLeft`. No
`jdk.jshell` exception types remain in the LSP code.

**D9 — Finish the project-config service.** Keep `jmlproject.json`: fix `get` to return the definition of the
nearest enclosing config (it currently indexes the map by document path and always returns `null`), resolve watcher
event paths against the watched directory, poll with a timeout instead of spinning, start the watcher as a daemon,
close it on update, and fall back to the default definition when the JSON is malformed. Honor the two settled
switches: `disabledLinter` (fully qualified `LintRule` names, via a new `JmlLintingConfig.disabledRules` that
implements the existing `isDisabled` hook) and `disabledCodeActions` (`LspAction.id` values, filtered by
`CodeActionCollector`). `enabledKeys`, `usedKeys` and `sourcePaths` stay serialized but unwired; they need the JML
key selection and the parser source-path policy, which are separate features. Rejected alternative: delete the
service (smaller diff, but drops a feature the maintainer wants).

**D10 — No new dependencies.** The fixes use the JDK, existing LSP4J/Gson/Guava APIs, and the existing test stack.
No generator, grammar, or symbol-solver change is needed.

**D11 — Advertise only implemented features, and implement the stubbed ones.** `foldingRangeProvider` stays
unadvertised because `foldingRange` still returns no ranges (advertising it would make clients drop their own
indentation folding); the workspace symbol capability is removed; `ExpandQuantifierDomain` produces a real
replacement edit;
`AddBoundary` is implemented as the classic guard insertion it always implied: for `(\forall|\exists T v; body)` with
one variable and one expression and an `array[v]` access in the body, insert
`0 <= v && v < array.length; ` before the body (the same guard `JmlQuantifierDesugarer` builds for range and array
domains). No array access, an element domain, or an existing guard means no action. The universal KeY command is
offered for non-`.key` Java documents only.

## Review follow-ups (commits `025c30f93`, `9141e69ea`, `cde4bd178`, `1d8c5e47b`)

The whole-branch review found no critical defects, only edges; all are fixed and pinned by tests:

- **Broken buffers answer requests.** `codeAction`, `declaration`, `diagnostic` and `selectionRange` no longer turn a
  failed parse (or a cancelled in-flight parse) into a JSON-RPC error; `codeAction` still returns the universal
  commands, and `selectionRange` returns one zero-width range per requested position. `setContent` drops the
  in-flight entry without cancelling it, so joined requests cannot fail with `CancellationException`. Test:
  `LspRequestRobustnessTest`.
- **`.key` entry points do not parse as Java.** `declaration`, `diagnostic`, `codeAction`, `codeLens`,
  `selectionRange`, `foldingRange` and `documentSymbol` treat `.key` documents as key documents; symbols come from
  the buffer via `KeyCatchSymbols(uri, text)` (text-based `ParsingFacade.parseFile(CharStream)`), a parse failure
  returns an empty symbol list, and a settings-only file still yields `Preferences`. Test:
  `LspRequestRobustnessTest`, `KeyCatchSymbolsTest`.
- **Folding is not advertised.** The capability is gone again; advertising an always-empty provider makes clients
  disable their own folding. Test: `ServerCapabilitiesTest`.
- **UNC file URIs.** `file://server/share/a` maps to `//server/share/a` instead of falling back to the relative
  `server/share/a`. Test: `UriTest`.
- **The discovering parse is re-analysed.** The D4 guarantee is now tested: a parse that registers a source folder
  is not cached, and the next request resolves the project class (`AstRepositoryTypeSolverTest`).
- **Config lifecycle.** The solver rebuild is atomic under one lock; `shutdown()` closes the watcher; the watcher
  sees create/modify/delete, resolves event paths, survives registration failures, and the config is also loaded
  from `rootUri`/`rootPath` when no workspace folders are sent. Code lenses and direct `executeCommand` dispatch
  honor `disabledCodeActions`. Tests: `ProjectDefinitionServiceTest`, `ProjectConfigWiringTest`,
  `ServerLifecycleTest`.
- **URI classification is string-based.** `isKeyFile` and the semantic-token selection no longer construct a `Path`,
  so `untitled:` documents and non-default providers cannot throw there; `Uri.path` handles percent-encoding and
  UNC authorities.
- **The stdio server stays alive.** The launcher no longer reads the protocol on the daemon threads of
  `ForkJoinPool.commonPool()`, which made the process exit immediately after `initialize`; the new
  `tools/cli/shell-tests/lsp/stdio-server.txt` starts the installed binary, performs `initialize`/`shutdown`, and
  requires it to answer and stay up.
- **Edit-only actions are harmless commands.** Their `execute` returns `""` instead of `TODO()`, so an
  `executeCommand` for an advertised id cannot throw.

## Non-goals

- Incremental text synchronization, formatting, completion, rename, references.
- Completion of the VCG/well-definedness/liskov features themselves (only their plumbing).
- Wiring `enabledKeys`/`usedKeys`/`sourcePaths` from `jmlproject.json` (see D9).
- Caching parsed ASTs across content changes beyond the content-hash check.
- Performance work on the `tool`-wide JML linting facade beyond not re-parsing.

## Acceptance criteria

1. `./gradlew :tools:lsp:test` and `./gradlew :tools:lint:test` are green, including the new regression tests named
   in the plan.
2. A document that is not on disk, a document whose package does not match its directory, a buffer that does not
   parse, and a `.key` document (saved or unsaved) all produce working requests or an empty, non-error answer.
3. A code lens built for a method survives a JSON round trip of its command arguments and starts
   a VCG run (asserted behind the existing `Z3.z3Installed()` assumption), and the liskov action
   reports its stub message without Z3.
4. `initialize` loads/creates `jmlproject.json` without spinning, `get` resolves documents to it, a changed config
   is reloaded, and `disabledLinter`/`disabledCodeActions` take effect.
5. `AddBoundary` produces a guard edit and `ExpandQuantifierDomain` a replacement edit; both disappear when they do
   not apply.
6. `shutdown()` completes in well under one second.
7. `./gradlew spotlessCheck` is green.
