# tools/lsp Review-Fix Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Fix protocol correctness bugs (progress lifecycle, range conversion, semantic tokens, diagnostics), clean workspace/dependency handling, and make tests reliable and lifecycle-clean.

**Architecture:** Keep the server/service/repository structure. Move all verification progress setup into a try/finally guarded async chain with capability check and cancellation tracking; convert end-exclusive LSP ranges correctly; split multi-line semantic tokens; make diagnostics versioned/content-checked with cache publication under one lock; fix capability negotiation and workspace folder source of truth; exclude KeY's duplicate JavaParser and unused dependencies.

**Tech Stack:** Kotlin, LSP4J 1.0.0, Ktor-free LSP server entry, JavaParser/JML/KeY ANTLR, JUnit 5.

**Spec:** `doc/design/tools-review.md` (section `lsp`).

## Global Constraints

- JDK 21; `./gradlew` only.
- LSP positions are 0-based and end-exclusive; JavaParser positions are 1-based inclusive.
- Do not break Eglot/Neovim smoke scripts; update them only for option/response contract changes.
- Every task ends green on `:tools:lsp:test` + `spotlessCheck`, one commit (`fix(lsp): …`).

## Review Focus

1. Client whose `createProgress` future completes after verification — exactly one Begin/End pair, no stuck indicator; synchronous throw still cleans `runningVerifications` (Task 1).
2. Non-empty selection `textDocument/codeAction` over a token and over a method — correct node, actions found (Task 2).
3. Semantic tokens for `workspace/test.key` with multi-line comment — each token stays inside its line; relative positions decode correctly (Task 2).
4. Parse started before `didChange` completing after edit — stale diagnostics not published; fixed buffer clears diagnostics (Task 3).
5. Client with `snippetSupport=false` requesting quick fix — plain `TextEdit` applied (Task 4).

---

### Task 1: Fix verification progress/cancellation lifecycle

Covers LSP-H1.

**Files:**
- Modify: `tools/lsp/src/main/kotlin/io/github/jmltoolkit/lsp/actions/VerifyMethod.kt`
- Modify: `tools/lsp/src/main/kotlin/io/github/jmltoolkit/lsp/JmlLanguageServer.kt`
- Test: `tools/lsp/src/test/kotlin/io/github/jmltoolkit/lsp/VerifyMethodProgressTest.kt`

**Interfaces:**
- Check `server.clientCapabilities.window?.workDoneProgress == true` before `createProgress`.
- Verification chain runs after `createProgress` completes (or skipped when unsupported); track
  `beginSent`; `finally` sends `End` iff `beginSent` and calls `endVerification(handle)` on every path
  including setup failure.
- `shutdown()` cancels/clears remaining `runningVerifications`.

- [ ] **Step 1: Write failing tests** with a client whose `createProgress` returns an incomplete
  `CompletableFuture` completed after verification starts/finishes, a synchronous-throwing client, and
  a client without progress capability; assert Begin/End ordering/counts, handle map empty after failure,
  shutdown cancels handles.
- [ ] **Step 2: Run `./gradlew :tools:lsp:test --tests "*VerifyMethodProgressTest*"` → FAIL.**
- [ ] **Step 3: Implement** try/finally + chained async setup + capability check + shutdown cleanup.
- [ ] **Step 4: Run tests → PASS.**
- [ ] **Step 5: Commit** `fix(lsp): harden verification progress and cancellation lifecycle`.

---

### Task 2: Fix range conversion and semantic-token line splitting

Covers LSP-H2, LSP-H3, part of LSP-M3.

**Files:**
- Modify: `tools/lsp/src/main/kotlin/io/github/jmltoolkit/lsp/conversion.kt`
- Modify: `highlighting/DocumentHighlighter.kt`, `KeyDocumentHighlighter.kt`,
  `JmlDocumentHighlighter.kt`
- Test: `tools/lsp/src/test/kotlin/io/github/jmltoolkit/lsp/LspRangeConversionTest.kt` (new),
  `HighlighterTest.kt`, `EglotIntegrationTest.kt`

**Interfaces:**
- `LspRange.asJavaParserRange()` decrements end offset/line appropriately for end-exclusive ranges,
  handles zero-width ranges; `Optional<Range>.asRange()` fallback uses valid `Range(Position(0,0),
  Position(0,0))`; `JmlCatchSymbols` skips rangeless nodes or uses zero-width range.
- `DocumentHighlighter.SemanticTokensBuilder` emits one line-bounded token per line segment for
  multi-line tokens; `KeyDocumentHighlighter` uses same splitting; literal mapping distinguishes
  string/char/number/boolean.
- `semanticTokensFull` catches missing/unreadable file errors and returns empty tokens; extension
  classification shared; `.jml` handled or filter removed (depends on decision: remove `.jml` from
  advertised filter until supported, or parse as JML; document in KDoc).

- [ ] **Step 1: Write failing tests** for non-empty selection code action on a token/multi-line method,
  range conversion edge cases, semantic token decoding for multiline `.key` comment (every token length
  fits line), unopened missing file request returns empty tokens not error.
- [ ] **Step 2: Run to confirm failures.**
- [ ] **Step 3: Implement** conversion/token splitting/request robustness/filter alignment.
- [ ] **Step 4: Run tests → PASS.**
- [ ] **Step 5: Commit** `fix(lsp): correct range conversion and multi-line semantic tokens`.

---

### Task 3: Versioned push diagnostics and race-free parse cache

Covers LSP-H4, LSP-M2, part of LSP-M3.

**Files:**
- Modify: `JmlTextDocumentService.kt`
- Modify: `JmlLintingFacade` usage in text service (severity/null-location mapping belongs to lint plan
  if API changes; here map `LintProblem.level` to `DiagnosticSeverity` and skip null location safely)
- Test: `tools/lsp/src/test/kotlin/io/github/jmltoolkit/lsp/AstRepositoryContentTest.kt` (new),
  `FileDiagnosticTests.kt`, `LspRequestRobustnessTest.kt`

**Interfaces:**
- Store `(hash, ParseResult)` in one cache map entry protected by one coherent lock; `announceResult`
  publishes only if current document content hash still matches parsed hash; `invalidate`/`rebuildSolver`
  share lock.
- Diagnostics: track document version from `didOpen`/`didChange`; publish `PublishDiagnosticsParams`
  with version; publish empty diagnostics on successful parse and `didClose`; move publishing after
  cache insertion and guard notification exceptions. `didChange` triggers parse/diagnostics or rely on
  pull diagnostics consistently (choose pull-first for open docs; document).
- Parse problems with missing location use valid `Range(Position(0,0), Position(0,0))`.

- [ ] **Step 1: Write failing tests** with a parser hook/delayed future: start parse for old content,
  change document, complete old parse last → cache/diagnostics reflect new content; fix syntax error →
  diagnostics list cleared; close doc → diagnostics cleared; version field present.
- [ ] **Step 2: Run to confirm failures.**
- [ ] **Step 3: Implement** cache entry/locking/versioned diagnostic lifecycle/severity mapping.
- [ ] **Step 4: Run tests → PASS.**
- [ ] **Step 5: Commit** `fix(lsp): publish versioned diagnostics and guard cache publication`.

---

### Task 4: Documentation index, declaration URIs, snippets, code-action range

Covers LSP-M1, LSP-M9, LSP-M4, LSP-M5.

**Files:**
- Modify: `hover/JmlDocumentationIndex.kt`, `JmlTextDocumentService.kt`, `actions/AddNameToClauseOrContract.kt`,
  `actions/AddBehaviorKeyword.kt`, `actions/AddQuantification.kt`, `CodeActionCollector.kt`
- Test: `HoverTest.kt`, `CodeActionsUnitTest.kt`, `DeclarationTests.kt`, new tests

**Interfaces:**
- `JmlDocumentationIndex` flushes last entry at EOF and resets keys per section.
- `declaration` builds URI via `path.toUri().toString()` or keeps original document URI; checks
  `capabilities.textDocument.declaration.linkSupport`, returns `Location` otherwise.
- Quick fixes consult client `snippetSupport`; emit plain `TextEdit` with placeholder default text when
  unsupported; remove double space after keyword.
- Code actions filter candidate nodes to those intersecting requested range before collecting.

- [ ] **Step 1: Write failing tests** hover `\real` final doc entry; declaration for path with spaces
  and client without link support; quick fix with snippetSupport=false returns plain TextEdit; selection
  spanning sibling expressions returns only overlapping actions.
- [ ] **Step 2: Run to confirm failures.**
- [ ] **Step 3: Implement** fixes.
- [ ] **Step 4: Run tests → PASS.**
- [ ] **Step 5: Commit** `fix(lsp): fix hover docs, declaration links, snippets, and action scoping`.

---

### Task 5: Workspace folders, command I/O, project API, logging/server lifecycle

Covers LSP-M6, LSP-M8, LSP-M11, LSP-M12, LSP-L2, LSP-L3, LSP-L4, LSP-L5, LSP-L6.

**Files:**
- Modify: `JmlLanguageServer.kt`, `JmlWorkspaceService.kt`, `ProjectDefinitionService.kt`,
  `project/Project.kt`, `actions/CreateKeyProjectFile.kt`, `actions/AddBoundary.kt`,
  `actions/AddQuantification.kt`, `actions/WellDefinednessCheck.kt`, `actions/AddStubs.kt`,
  `symbols/JmlCatchSymbols.kt`, `symbols/KeyCatchSymbols.kt`, `main.kt`, `tinylog.properties`
- Test: `ProjectDefinitionServiceTest.kt`, `ProjectConfigWiringTest.kt`, command/symbol tests
- Create: `WorkspaceFoldersTest.kt`, `ServerModeTest.kt` (main invocation helpers)

**Interfaces:**
- Root derived from `workspaceFolders` when `rootUri` absent; implement
  `didChangeWorkspaceFolders` updating config/folders; `CreateKeyProjectFile` writes within selected
  workspace/doc directory, I/O errors return failed future.
- `Project.find` uses `while`/null-safe parent; `save` catches IO/serialization and logs via tinylog.
- Logging: single writer configured by `--log-file` (remove duplicate classpath `tinylog.properties`
  rolling `/tmp` writer or align defaults); no-mode invocation prints usage and exits nonzero; TCP
  server closes client server/executor on disconnect; shutdown returns `null` result.
- Command arg validation (arity/types) returns failed futures/messages; `AddBoundary` handles nested
  quantifiers/shadowing and multiple arrays; `AddQuantification` avoids resolving every name/errors.
- Semantics: `JmlCatchSymbols` includes module declarations, meaningful unnamed contract/field detail,
  name-range selection; `KeyCatchSymbols` guards null stop/visitor results; capability-aware
  `DocumentSymbol`/hover markup; folding unadvertised returns empty immediately; `resolveCodeLens`
  returns input; dead `SmtRunner`/`LinterHelper`/notebook/workspace empty services removed.

- [ ] **Step 1: Write failing tests** for workspaceFolders-only initialization path, `Project.find`
  filesystem-root termination, `Project.save` on read-only dir reports failure/log, no-mode CLI helper
  returns usage, symbol traversal module/unresolved ANTLR, command argument errors.
- [ ] **Step 2: Run to confirm failures.**
- [ ] **Step 3: Implement** in groups, running tests after each group; remove dead code/resources
  (`sol.md`, unused helpers) and add KDoc to touched public APIs.
- [ ] **Step 4: Run tests → PASS.**
- [ ] **Step 5: Commit** `fix(lsp): align workspace, commands, capabilities, and server lifecycle`.

---

### Task 6: Dependency hygiene and version alignment

Covers LSP-M7.

**Files:**
- Modify: `tools/lsp/build.gradle.kts`
- Test: dependency verification test or Gradle config check; run full module tests

**Interfaces:**
- `exclude(group = "org.key-project.proofjava")` on `key.core`; remove `key.ui` and unused tool deps
  (`smt`, `wd`, `stat`, `redux`, `jml2java`) unless a source import appears after grep; remove
  hardcoded `version = "1.0-SNAPSHOT"`; declare needed parser/symbol-solver deps directly.

- [ ] **Step 1: Verify no source imports** of removed deps; write a Gradle/dependency assertion or
  test that `runtimeClasspath` contains no `org.key-project.proofjava:javaparser-core` and version
  matches root.
- [ ] **Step 2: Change build script; run `./gradlew :tools:lsp:test` ensuring parser still JML-enabled
  and KeY tests pass.**
- [ ] **Step 3: Commit** `build(lsp): exclude duplicate JavaParser and drop unused dependencies`.

---

### Task 7: Test lifecycle, relative paths, stronger assertions

Covers LSP-M10, LSP-L1, LSP-L7.

**Files:**
- Modify: `TestUtilities.kt`, `tests.kt`, `EglotIntegrationTest.kt`, `ProjectDefinitionServiceTest.kt`,
  `ProjectConfigWiringTest.kt`, `CodeActionsUnitTest.kt`, `HoverTest.kt`, `DeclarationTests.kt`,
  `FileDiagnosticTests.kt`, `HighlighterTest.kt`
- Test files themselves.

**Interfaces:** test utilities shut down server/close watcher services via `@AfterEach`;
workspace path resolved from Gradle-provided system property/module path; print-only/disabled tests
converted or removed; `EglotIntegrationTest` resets document state and asserts real hover/declaration
content; no duplicated capability JSON blocks unless used.

- [ ] **Step 1: Update fixture lifecycle** and add `@AfterEach` cleanup; switch to temp workspace where
  possible.
- [ ] **Step 2: Replace print-only tests** with assertions; remove `@Disabled`/commented duplicates;
  split/shrink `EglotIntegrationTest`.
- [ ] **Step 3: Run** `./gradlew :tools:lsp:test spotlessCheck` → PASS.
- [ ] **Step 4: Commit** `test(lsp): clean up watcher lifecycle and assert real protocol results`.

## Parallel-review addenda

- Task 1: verification cancellation must stop the underlying async work (not just set a flag); test with
  a cancellable/long-running task.
- Task 2: range conversion must handle UTF-16 code units (positions are UTF-16 columns), including
  non-BMP characters.
- Task 3: cache key must not rely solely on CRC32 (collisions can reuse stale AST); verify full content
  equality or use a collision-resistant hash.
- Task 5: creating `jmlproject.json` during initialize must be opt-in/configurable (do not unexpectedly
  write into workspaces); logging must not dump document contents to predictable temp files (redact/
  secure permissions or disable by default).
