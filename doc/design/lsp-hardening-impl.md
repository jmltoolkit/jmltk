# LSP hardening Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Make `tools/lsp` analyse the editor buffer, survive parse failures, share one action registry, decode file URIs, and emit valid KeY symbol positions.

**Architecture:** Each fix stays inside `tools/lsp`: the request pipeline (`AstRepository` + `JmlTextDocumentService`) becomes buffer-backed with a content-hash cache and transient in-flight parses; the type solver is rebuilt from registered source folders; code-action/code-lens commands carry `(uri, Range)` instead of node hashes so the single ServiceLoader action list can serve both collection and execution; `KeyCatchSymbols` maps ANTLR tokens to 0-based, end-exclusive LSP ranges.

**Tech Stack:** Kotlin, JDK 21 toolchain, LSP4J 1.0.0, Gson, Guava, JUnit 5 + Truth/AssertJ, JavaParser AST in-process.

**Spec:** `doc/design/lsp-hardening.md`

## Global Constraints

- JDK 21 via the Gradle toolchain; always the wrapper: `./gradlew …`.
- No new dependencies, no generator run, no grammar/AST/metamodel change (D10 in the spec).
- LSP positions are 0-based and range ends are exclusive. JavaParser positions are 1-based.
- Actions must be stateless across `createCodeAction`/`createCodeLens` and `execute` (D5).
- Only tests under `tools/lsp/src/test/**` and files listed in a task may change.
- Tests are JUnit 5; use `@TempDir` for fixtures, Truth (`assertThat`) as in `CodeActionCollectorTest`.
- Every task ends with a green `./gradlew :tools:lsp:test`, a green `./gradlew spotlessCheck`, and one commit.
- Commit subject prefix: `fix(lsp): `. One commit per task.
- Changelog is touched only in Task 12.

## Review Focus

These are the inputs most likely to break a real user; each has a test in the owning task.

1. A document whose file is not on disk yet (new unsaved buffer) — every request must answer without throwing (Task 1, Task 2).
2. A file whose `package` does not match its directory — parsing must not wedge the URI (Task 2).
3. A file path containing `%20`/UTF-8 escapes — the file must load (Task 4).
4. An unresolved identifier under the cursor — hover returns the unresolved markdown, declaration returns an empty result, no JSON-RPC error (Task 6).
5. `.key` documents — `didOpen` must not parse them as Java, and their symbols must have valid, 0-based ranges (Task 1, Task 7).

---

### Task 1: Analyse the open buffer and cache parses by content

Covers F4, F5, F6.

**Files:**
- Modify: `tools/lsp/src/main/kotlin/io/github/jmltoolkit/lsp/JmlTextDocumentService.kt`
- Create: `tools/lsp/src/test/kotlin/io/github/jmltoolkit/lsp/AstRepositoryContentTest.kt`

**Interfaces:**
- Produces on `AstRepository`:
  - `fun setContent(uri: Uri, text: String)`
  - `fun removeContent(uri: Uri)`
  - `fun contentOf(uri: Uri): String?`
  - `fun content(uri: Uri): String` — buffer if present, else `uri.path.readText()`
- Consumes the shared test client `RecordingClient` committed in the integration setup
  (`tools/lsp/src/test/kotlin/io/github/jmltoolkit/lsp/RecordingClient.kt`) with `diagnostics`,
  `messages` and `tokens` lists.
- `announceResult(uri: Uri, content: String, result: ParseResult<CompilationUnit>)` writes `cached[uri]` and `version[uri] = crc32(content)`.

- [ ] **Step 1: Write the failing tests**
Create `AstRepositoryContentTest.kt`:

```kotlin
package io.github.jmltoolkit.lsp

import com.google.common.truth.Truth.assertThat
import org.eclipse.lsp4j.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path

class AstRepositoryContentTest : TestUtilities() {
    private fun names(uri: String): List<String> =
        docService.documentSymbol(DocumentSymbolParams(TextDocumentIdentifier(uri))).get()
            .mapNotNull { it.right?.name }

    @Test
    fun `didOpen analyses a buffer whose file is not on disk`(@TempDir dir: Path) {
        val uri = dir.resolve("New.java").toUri().toString()
        docService.didOpen(
            DidOpenTextDocumentParams(TextDocumentItem(uri, "java", 1, "class New { int size; }"))
        )
        assertThat(names(uri)).contains("New")
    }

    @Test
    fun `didChange replaces the analysed text`(@TempDir dir: Path) {
        val uri = dir.resolve("A.java").toUri().toString()
        docService.didOpen(
            DidOpenTextDocumentParams(TextDocumentItem(uri, "java", 1, "class Before { int a; }"))
        )
        docService.didChange(
            DidChangeTextDocumentParams(
                VersionedTextDocumentIdentifier(uri, 2),
                listOf(TextDocumentContentChangeEvent().apply { text = "class After { int b; }" })
            )
        )
        assertThat(names(uri)).contains("After")
        assertThat(names(uri)).doesNotContain("Before")
    }

    @Test
    fun `didOpen of a key file is not parsed as Java`(@TempDir dir: Path) {
        val file = dir.resolve("project.key").also { it.toFile().writeText("\\sorts { Nat; }") }
        val client = RecordingClient()
        languageServer.client = client
        docService.didOpen(
            DidOpenTextDocumentParams(TextDocumentItem(file.toUri().toString(), "key", 1, file.readText()))
        )
        assertThat(client.diagnostics).isEmpty()
    }
}
```

- [ ] **Step 2: Run the tests and confirm they fail**

Run: `./gradlew :tools:lsp:test --tests "io.github.jmltoolkit.lsp.AstRepositoryContentTest"`
Expected: FAIL — test 1 throws on the missing file, test 2 still reports `Before`, test 3 records Java parse diagnostics.

- [ ] **Step 3: Implement the buffer and cache**

In `JmlTextDocumentService.kt`:
- Add `private val contents = Collections.synchronizedMap(mutableMapOf<Uri, String>())` and the four methods. `setContent` stores the text; `removeContent` removes it; `content(uri)` falls back to `uri.path.readText()`.
- `parseSync` reads `content(path)`; replace the `cached` lookup with `cached[path]?.takeIf { version[path] == crc32(content) }?.let { return it }`.
- `announceResult(path, content, result)` sets `cached` and `version`; replace the `server.client.showMessage(MessageType.Log, "$path parsed")` call with `Logger.debug`.
- `didOpen`: return early for `uri.isKeyFile`; for `languageId` `"java"` or `"text/java"` call `repo.setContent(uri, params.textDocument.text)` and `repo.getParseResult(uri)` (do not `.get()`).
- `didChange`: take `params.contentChanges.lastOrNull() ?: return` and call `repo.setContent(uri, it.text)`.
- `didSave` and `didClose`: call `repo.removeContent(uri)` then `repo.invalidate(uri)`.
- `semanticTokensFull`: `val text = repo.contentOf(doc) ?: doc.path.readText()`.

- [ ] **Step 4: Run the tests and confirm they pass**

Run: `./gradlew :tools:lsp:test --tests "io.github.jmltoolkit.lsp.AstRepositoryContentTest"`
Expected: PASS (3 tests).

- [ ] **Step 5: Run the module suite and formatting**

Run: `./gradlew :tools:lsp:test spotlessCheck`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 6: Commit**

```bash
git add tools/lsp/src/main/kotlin/io/github/jmltoolkit/lsp/JmlTextDocumentService.kt \
        tools/lsp/src/test/kotlin/io/github/jmltoolkit/lsp/AstRepositoryContentTest.kt
git commit -m "fix(lsp): analyse the open buffer and cache parses by content"
```

---

### Task 2: Make in-flight parses transient and source-root registration safe

Covers F2.

**Files:**
- Modify: `tools/lsp/src/main/kotlin/io/github/jmltoolkit/lsp/JmlTextDocumentService.kt`
- Create: `tools/lsp/src/test/kotlin/io/github/jmltoolkit/lsp/AstRepositoryRecoveryTest.kt`

**Interfaces:**
- `fun getParseResult(uri: Uri): CompletableFuture<ParseResult<CompilationUnit>>` — unchanged signature; the entry in `inParsing` is removed on any completion.
- `fun invalidate(uri: Uri)` — cancels and removes the in-flight future plus `cached`/`version`.

- [ ] **Step 1: Write the failing tests**

Create `AstRepositoryRecoveryTest.kt`:

```kotlin
package io.github.jmltoolkit.lsp

import com.google.common.truth.Truth.assertThat
import org.eclipse.lsp4j.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path

class AstRepositoryRecoveryTest : TestUtilities() {
    private fun names(uri: String): List<String> =
        docService.documentSymbol(DocumentSymbolParams(TextDocumentIdentifier(uri))).get()
            .mapNotNull { it.right?.name }

    @Test
    fun `a failed read for an unopened file does not poison later requests`(@TempDir dir: Path) {
        val target = dir.resolve("Later.java")
        val uri = target.toUri().toString()
        // no didOpen: the parse reads a missing file and must fail without pinning the URI
        docService.hover(HoverParams(TextDocumentIdentifier(uri), Position(0, 0))).get()
        target.toFile().writeText("class Later { int a; }")
        assertThat(names(uri)).contains("Later")
    }

    @Test
    fun `a package that does not match its directory still yields symbols`(@TempDir dir: Path) {
        val target = dir.resolve("Flat.java")
            .also { it.toFile().writeText("package a.b;\nclass Flat { int x; }\n") }
        assertThat(names(target.toUri().toString())).contains("Flat")
    }
}
```

- [ ] **Step 2: Run the tests and confirm they fail**

Run: `./gradlew :tools:lsp:test --tests "io.github.jmltoolkit.lsp.AstRepositoryRecoveryTest"`
Expected: both FAIL — the second request reuses the failed future (`names` comes back empty).

- [ ] **Step 3: Implement the lifecycle**

- Collapse `parse` into `getParseResult`: under `synchronized(inParsing)` return an existing future, otherwise create it, double-check the map before storing, and attach `future.whenComplete { _, _ -> synchronized(inParsing) { inParsing.remove(path, future) } }`.
- Remove the `inParsing.remove(path)` from `announceResult` (the `whenComplete` owns it).
- `setContent` cancels the in-flight parse for the URI (`inParsing[uri]?.cancel(true)` plus removal) so a parse of the old text is never reused.
- `invalidate`: inside `synchronized(inParsing)`, `inParsing.remove(uri)?.cancel(true)`, `cached.remove(uri)`, `version.remove(uri)`.
- In `parseSync`, wrap the source-root registration:
  `runCatching { cu.storage.get().sourceRoot }.onSuccess { addSourceFolder(it) }.onFailure { Logger.warn(it) { "cannot derive source root for $path" } }`.

- [ ] **Step 4: Run the tests and confirm they pass**

Run: `./gradlew :tools:lsp:test --tests "io.github.jmltoolkit.lsp.AstRepositoryRecoveryTest"`
Expected: PASS.

- [ ] **Step 5: Run the module suite and formatting**

Run: `./gradlew :tools:lsp:test spotlessCheck`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 6: Commit**

```bash
git add tools/lsp/src/main/kotlin/io/github/jmltoolkit/lsp/JmlTextDocumentService.kt \
        tools/lsp/src/test/kotlin/io/github/jmltoolkit/lsp/AstRepositoryRecoveryTest.kt
git commit -m "fix(lsp): clean up failed and cancelled parses"
```

---

### Task 3: Rebuild the type solver from the registered source folders

Covers F7.

**Files:**
- Modify: `tools/lsp/src/main/kotlin/io/github/jmltoolkit/lsp/JmlTextDocumentService.kt`
- Create: `tools/lsp/src/test/kotlin/io/github/jmltoolkit/lsp/AstRepositoryTypeSolverTest.kt`

**Interfaces:**
- `AstRepository.createJavaParser(): JavaParser` and `AstRepository.addSourceFolder(folder: Path)` keep their signatures.
- Removed: `AstRepository.updateTypeSolver()`, the `config` field, the `typeSolver`/`symbolSolver` getters.

- [ ] **Step 1: Write the failing test**

Create `AstRepositoryTypeSolverTest.kt`:

```kotlin
package io.github.jmltoolkit.lsp

import com.github.javaparser.ast.body.ClassOrInterfaceDeclaration
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

class AstRepositoryTypeSolverTest : TestUtilities() {
    @Test
    fun `resolves a project class from a sibling source file`(@TempDir dir: Path) {
        val pkg = dir.resolve("src/demo")
        Files.createDirectories(pkg)
        val helper = pkg.resolve("Helper.java")
            .also { it.toFile().writeText("package demo; public class Helper { }") }
        val main = pkg.resolve("Main.java")
            .also { it.toFile().writeText("package demo; class Main extends Helper { }") }

        val repo = languageServer.jmlTextDocumentService.repo
        repo.getParseResult(Uri(helper.toUri().toString())).get()
        val cu = repo.getParseResult(Uri(main.toUri().toString())).get().result.get()

        val extended = cu.findFirst(ClassOrInterfaceDeclaration::class.java).get().extendedTypes.first()
        assertThat(extended.resolve().describe()).isEqualTo("demo.Helper")
    }
}
```

- [ ] **Step 2: Run the test and confirm it fails**

Run: `./gradlew :tools:lsp:test --tests "io.github.jmltoolkit.lsp.AstRepositoryTypeSolverTest"`
Expected: FAIL with `UnsolvedSymbolException` for `Helper`.

- [ ] **Step 3: Implement the solver rebuild**

- Replace the shared `config` with `private val sourceFolders` (keep) and `@Volatile private var solver: JavaSymbolSolver = JavaSymbolSolver(CombinedTypeSolver(ClassLoaderTypeSolver(ClassLoader.getSystemClassLoader())))`.
- `createJavaParser()` builds a fresh `ParserConfiguration` each call: `isProcessJml = true`, `setSymbolResolver(solver)`.
- `addSourceFolder`: when the folder is new, append it and call `rebuildSolver()`; `rebuildSolver()` builds `CombinedTypeSolver` with the classloader solver first and `sourceFolders.map { JavaParserTypeSolver(it) }`, assigns it to `solver`, then clears `cached`/`version`/`inParsing` (cancel in-flight) so the next request parses with the new solver.
- Delete `updateTypeSolver` and its `setData` patching.

- [ ] **Step 4: Run the test and confirm it passes**

Run: `./gradlew :tools:lsp:test --tests "io.github.jmltoolkit.lsp.AstRepositoryTypeSolverTest"`
Expected: PASS.

- [ ] **Step 5: Run the module suite and formatting**

Run: `./gradlew :tools:lsp:test spotlessCheck`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 6: Commit**

```bash
git add tools/lsp/src/main/kotlin/io/github/jmltoolkit/lsp/JmlTextDocumentService.kt \
        tools/lsp/src/test/kotlin/io/github/jmltoolkit/lsp/AstRepositoryTypeSolverTest.kt
git commit -m "fix(lsp): configure the symbol solver with the project source folders"
```

---

### Task 4: Decode file URIs with `java.net.URI`

Covers F9.

**Files:**
- Modify: `tools/lsp/src/main/kotlin/io/github/jmltoolkit/lsp/JmlTextDocumentService.kt` (`Uri`)
- Create: `tools/lsp/src/test/kotlin/io/github/jmltoolkit/lsp/UriTest.kt`

**Interfaces:**
- `Uri.path: Path`, `Uri.file: File` keep their names; `Uri.localFilePath` is deleted (no external users — verify with `grep -rn "localFilePath" tools/lsp`).

- [ ] **Step 1: Write the failing tests**

Create `UriTest.kt`:

```kotlin
package io.github.jmltoolkit.lsp

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Assumptions
import org.junit.jupiter.api.Test
import java.io.File
import java.nio.file.Paths

class UriTest {
    @Test
    fun `decodes percent-encoded paths`() {
        assertThat(Uri("file:///tmp/a%20b/Foo.java").path)
            .isEqualTo(Paths.get("/tmp/a b/Foo.java"))
    }

    @Test
    fun `decodes non-ASCII names`() {
        assertThat(Uri("file:///tmp/%C3%A4/Foo.java").path)
            .isEqualTo(Paths.get("/tmp/ä/Foo.java"))
    }

    @Test
    fun `keeps the Windows drive form`() {
        Assumptions.assumeTrue(File.separatorChar == '\\')
        assertThat(Uri("file:///D:/a/b/Foo.java").path).isEqualTo(Paths.get("D:/a/b/Foo.java"))
    }
}
```

- [ ] **Step 2: Run the tests and confirm they fail**

Run: `./gradlew :tools:lsp:test --tests "io.github.jmltoolkit.lsp.UriTest"`
Expected: FAIL on the `%20` and UTF-8 cases.

- [ ] **Step 3: Implement the decoding**

```kotlin
val path: Path
    get() = runCatching { Paths.get(java.net.URI(value)) }
        .getOrElse { Paths.get(value.removePrefix("file://")) }
val file: File get() = path.toFile()
```

Delete `localFilePath` and update the KDoc to state that `file://` URIs are decoded and non-file-scheme values fall back to the prefix strip.

- [ ] **Step 4: Run the tests and confirm they pass**

Run: `./gradlew :tools:lsp:test --tests "io.github.jmltoolkit.lsp.UriTest"`
Expected: PASS (the Windows test is skipped elsewhere).

- [ ] **Step 5: Run the module suite and formatting**

Run: `./gradlew :tools:lsp:test spotlessCheck`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 6: Commit**

```bash
git add tools/lsp/src/main/kotlin/io/github/jmltoolkit/lsp/JmlTextDocumentService.kt \
        tools/lsp/src/test/kotlin/io/github/jmltoolkit/lsp/UriTest.kt
git commit -m "fix(lsp): decode percent-encoded file URIs"
```

---

### Task 5: One action registry and `(uri, range)` command arguments

Covers F1, F19.

**Files:**
- Modify: `tools/lsp/src/main/kotlin/io/github/jmltoolkit/lsp/JmlTextDocumentService.kt`
- Modify: `tools/lsp/src/main/kotlin/io/github/jmltoolkit/lsp/CodeActionCollector.kt`
- Modify: `tools/lsp/src/main/kotlin/io/github/jmltoolkit/lsp/CodeLensCollector.kt`
- Modify: `tools/lsp/src/main/kotlin/io/github/jmltoolkit/lsp/actions/VerifyMethod.kt`
- Modify: `tools/lsp/src/main/kotlin/io/github/jmltoolkit/lsp/actions/VerifyAgainstParent.kt`
- Modify: `tools/lsp/src/test/kotlin/io/github/jmltoolkit/lsp/CodeActionCollectorTest.kt`
- Modify: `tools/lsp/src/test/kotlin/io/github/jmltoolkit/lsp/ElementQuantifierCodeActionTest.kt`
- Modify: `tools/lsp/src/test/kotlin/io/github/jmltoolkit/lsp/VerifyMethodProgressTest.kt`
- Modify: `tools/lsp/src/test/kotlin/io/github/jmltoolkit/lsp/actions/CodeActionsUnitTest.kt`
- Create: `tools/lsp/src/test/kotlin/io/github/jmltoolkit/lsp/VerificationCommandTest.kt`
- Create: `tools/lsp/src/test/kotlin/io/github/jmltoolkit/lsp/TestActions.kt`

**Interfaces:**
- `class CodeActionCollector(private val actions: List<LspAction>, private val disabled: Set<String> = emptySet())` with `fun collect(uri: String, node: Node?): List<Either<Command, CodeAction>>` and `fun createCodeAction(uri: String, node: Node): List<Either<Command, CodeAction>>`; `disabled` holds `LspAction.id` values that must not be offered.
- `class CodeLensCollector(private val uri: String, private val actions: List<LspAction>) : ResultingVisitor<MutableList<out CodeLens>>()`.
- Both `VerifyMethod` and `VerifyAgainstParent` produce `command(listOf(uri, node.asRange))` and decode with `value[0] as? String` + `GsonHelper.unwrap<Range>(value[1])`; neither keeps a `cache` field.
- `JmlTextDocumentService` passes `server.actions` to both collectors.

- [ ] **Step 1: Add the test helper and write the failing tests**

`TestActions.kt`:

```kotlin
package io.github.jmltoolkit.lsp

import io.github.jmltoolkit.lsp.actions.LspAction
import java.util.ServiceLoader

internal val testActions: List<LspAction> by lazy {
    ServiceLoader.load(LspAction::class.java).toList()
}
```

`VerificationCommandTest.kt`:

```kotlin
package io.github.jmltoolkit.lsp

import com.github.javaparser.ast.jml.clauses.JmlContract
import com.google.common.truth.Truth.assertThat
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import io.github.jmltoolkit.lsp.actions.VerifyAgainstParent
import io.github.jmltoolkit.smt.Z3
import org.eclipse.lsp4j.*
import org.junit.jupiter.api.Assumptions
import org.junit.jupiter.api.Test
import java.io.File

class VerificationCommandTest : TestUtilities() {
    private fun roundTripped(arguments: List<Any>?): List<Any> =
        Gson().fromJson(Gson().toJson(arguments), object : TypeToken<List<Any>>() {}.type)

    @Test
    fun `liskov command survives the JSON round trip`() {
        val stack = File(workspace, "Stack.java")
        val cu = languageServer.jmlTextDocumentService.repo
            .getParseResult(Uri(stack.toUri())).get().result.get()
        val contract = cu.findAll(JmlContract::class.java).first()
        val command = VerifyAgainstParent().createCodeAction(stack.toUri(), contract)!!.left!!

        val client = RecordingClient()
        languageServer.client = client
        languageServer.jmlWorkspaceService
            .executeCommand(ExecuteCommandParams(command.command, roundTripped(command.arguments))).get()

        assertThat(client.messages.map { it.message }).contains("Prove is not implemented yet.")
    }

    @Test
    fun `verify lens starts a VCG run after the JSON round trip`() {
        Assumptions.assumeTrue(Z3.z3Installed(), "z3 required for the VCG")
        val file = TextDocumentIdentifier(File(workspace, "Stack.java").toUri)
        val lens = docService.codeLens(CodeLensParams(file)).get()
            .first { it.command.command == "jml.verify.vcg" }

        val client = RecordingClient()
        languageServer.client = client
        languageServer.jmlWorkspaceService
            .executeCommand(ExecuteCommandParams(lens.command.command, roundTripped(lens.command.arguments))).get()

        assertThat(client.tokens).hasSize(1)
    }
}
```

Import `io.github.jmltoolkit.lsp.actions.VerifyAgainstParent` in the test. Update every existing
`CodeActionCollector.collect(...)` / `createCodeAction(...)` call in `CodeActionCollectorTest.kt` and
`ElementQuantifierCodeActionTest.kt` to `CodeActionCollector(testActions).collect(...)` /
`.createCodeAction(...)`.

Then update the two tests the new command format invalidates:
- `VerifyMethodProgressTest.verificationReportsWorkDoneProgress` currently parses `Stack.java` with a
  private parser and passes `"file:///Test.java"`. Replace the method lookup with
  `languageServer.jmlTextDocumentService.repo.getParseResult(Uri(File(workspace, "Stack.java").toUri))`
  and build/execute the lens with that real URI, so `execute` re-resolves the same method by range.
- `CodeActionsUnitTest.VerifyAgainstParentTest` asserts
  `arguments containsExactly(contract.hashCode())`; assert
  `arguments containsExactly("file:///A.java", contract.asRange)` instead. Its
  `execute(server, listOf(42))` case must return `""` without a message, and `execute(server, null)`
  must still return `null` — malformed arguments are ignored.

- [ ] **Step 2: Run the tests and confirm they fail**

Run: `./gradlew :tools:lsp:test --tests "io.github.jmltoolkit.lsp.VerificationCommandTest"`
Expected: FAIL for both — the liskov message is missing (hash lookup with a `Double`), and the lens run never starts.

- [ ] **Step 3: Implement the registry and argument-based commands**

- Convert `CodeActionCollector` from `object` to the class above (move the `actions` list to the constructor, keep `actionTable` per instance, filter `actions.filterNot { it.id in disabled }` before filling the table, and add a KDoc stating the stateless-action invariant).
- `CodeLensCollector`: replace the hardcoded `VerifyMethod()` with `for (action in actions) action.createCodeLens(uri, n)?.let { result.add(it) }`.
- `JmlTextDocumentService.codeAction` → `CodeActionCollector(server.actions).collect(...)`; `codeLens` → `CodeLensCollector(params.textDocument.uri, server.actions)`.
- `VerifyMethod.createCodeLens` → `CodeLens(method.asRange, command(listOf(uri, method.asRange)), null)`; remove the `cache` field. `execute` validates `(uri, range)`, then inside the existing `supplyAsync` re-resolves the method:
  `val parsed = server.jmlTextDocumentService.repo.getParseResult(Uri(uri)).get()` and
  `parsed.result.orElse(null)?.findAll(MethodDeclaration::class.java)?.firstOrNull { it.asRange == range }`.
  If absent, `showMessage(Error, "Method not available for verification (document changed).")` and return null. Keep the existing progress/reporting/cancellation block unchanged.
- `VerifyAgainstParent.createCodeAction` → `command(listOf(uri, node.asRange)).asLeft()`; `execute` decodes `(uri, Range)`, resolves the `JmlContract` with `asRange == range` from the repository, shows the existing "Prove is not implemented yet." warning when found, and returns `""`. A `null` argument list keeps returning `null`; malformed non-null arguments return `""` without a message and without throwing. Remove the `cache` field.

- [ ] **Step 4: Run the tests and confirm they pass**

Run: `./gradlew :tools:lsp:test --tests "io.github.jmltoolkit.lsp.VerificationCommandTest"`
Expected: PASS (the VCG test runs when z3 is installed, is skipped otherwise).

- [ ] **Step 5: Run the module suite and formatting**

Run: `./gradlew :tools:lsp:test spotlessCheck`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 6: Commit**

```bash
git add tools/lsp/src/main tools/lsp/src/test
git commit -m "fix(lsp): share one action registry and pass ranges to commands"
```

---

### Task 6: Treat unresolved symbols as normal results

Covers F10.

**Files:**
- Modify: `tools/lsp/src/main/kotlin/io/github/jmltoolkit/lsp/JmlTextDocumentService.kt`
- Create: `tools/lsp/src/test/kotlin/io/github/jmltoolkit/lsp/ResolutionTest.kt`

**Interfaces:**
- No signature changes; `hover` and `declaration` stop throwing on `UnsolvedSymbolException`.

- [ ] **Step 1: Write the failing tests**

Create `ResolutionTest.kt`:

```kotlin
package io.github.jmltoolkit.lsp

import com.google.common.truth.Truth.assertThat
import org.eclipse.lsp4j.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path

class ResolutionTest : TestUtilities() {
    private fun file(dir: Path): TextDocumentIdentifier {
        val target = dir.resolve("A.java")
            .also { it.toFile().writeText("class A { void m() { missing.call(); } }") }
        return TextDocumentIdentifier(target.toUri().toString())
    }

    @Test
    fun `hover on an unresolved name returns the unresolved markdown`(@TempDir dir: Path) {
        val hover = docService.hover(HoverParams(file(dir), Position(0, 23))).get()
        assertThat(hover).isNotNull()
        assertThat(hover.contents.right.value).contains("unresolved")
    }

    @Test
    fun `declaration on an unresolved name returns no locations`(@TempDir dir: Path) {
        val result = docService.declaration(DeclarationParams(file(dir), Position(0, 23))).get()
        assertThat(result.left).isEmpty()
    }
}
```

- [ ] **Step 2: Run the tests and confirm they fail**

Run: `./gradlew :tools:lsp:test --tests "io.github.jmltoolkit.lsp.ResolutionTest"`
Expected: FAIL — hover is null, declaration throws `ExecutionException`.

- [ ] **Step 3: Implement the guards**

- `hover`: replace the `try/catch (UnresolvedReferenceException)` block with
  `runCatching { getHoverMessage(symbol.resolve()) }.recoverCatching { getHoverMessage(symbol.calculateResolvedType()) }.getOrElse { "---\nType and name unresolved" }`
  and delete the `jdk.jshell` import.
- `resolveSymbolInDocument`: `val r = runCatching { nameExpr.resolve() }.getOrElse { Logger.debug(it); return Either.forLeft(arrayListOf()) }`.

- [ ] **Step 4: Run the tests and confirm they pass**

Run: `./gradlew :tools:lsp:test --tests "io.github.jmltoolkit.lsp.ResolutionTest"`
Expected: PASS.

- [ ] **Step 5: Run the module suite and formatting**

Run: `./gradlew :tools:lsp:test spotlessCheck`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 6: Commit**

```bash
git add tools/lsp/src/main/kotlin/io/github/jmltoolkit/lsp/JmlTextDocumentService.kt \
        tools/lsp/src/test/kotlin/io/github/jmltoolkit/lsp/ResolutionTest.kt
git commit -m "fix(lsp): answer unresolved symbols without JSON-RPC errors"
```

---

### Task 7: Valid, 0-based KeY document-symbol ranges

Covers F8.

**Files:**
- Modify: `tools/lsp/src/main/kotlin/io/github/jmltoolkit/lsp/symbols/KeyCatchSymbols.kt`
- Create: `tools/lsp/src/test/kotlin/io/github/jmltoolkit/lsp/symbols/KeyCatchSymbolsRangeTest.kt`

**Interfaces:**
- No public signature change; `Token.asStartPosition`, `Token.asStopPosition`, `ParserRuleContext.asRange` are corrected.

- [ ] **Step 1: Write the failing test**

Create `KeyCatchSymbolsRangeTest.kt` with the same fixture text as `KeyCatchSymbolsTest` (extract it into a `private const val KEY_FILE` in the new test file):

```kotlin
package io.github.jmltoolkit.lsp.symbols

import com.google.common.truth.Truth.assertThat
import io.github.jmltoolkit.lsp.Uri
import org.eclipse.lsp4j.DocumentSymbol
import org.eclipse.lsp4j.Position
import org.eclipse.lsp4j.Range
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path

class KeyCatchSymbolsRangeTest {
    @Test
    fun `symbol ranges are 0-based and end after the start`(@TempDir dir: Path) {
        val keyFile = dir.resolve("sorts.key").also {
            it.toFile().writeText(
                """
                \settings {
                    "keyVisibility=visible"
                }

                \sorts {
                    Nat;
                }
                """.trimIndent()
            )
        }
        val symbols = KeyCatchSymbols(Uri(keyFile.toUri().toString())).run().mapNotNull { it.right }

        val nat = symbols.flatMap { it.children.orEmpty() }.first { it.name == "Nat" }
        assertThat(nat.range).isEqualTo(Range(Position(5, 4), Position(5, 7)))

        val sorts = symbols.first { it.name == "Sorts" }
        assertThat(sorts.range.start).isEqualTo(Position(4, 0))

        symbols.forEach(::assertValidRanges)
    }

    private fun assertValidRanges(symbol: DocumentSymbol) {
        val r = symbol.range
        assertThat(r.end.line).isAtLeast(r.start.line)
        if (r.end.line == r.start.line) assertThat(r.end.character).isAtLeast(r.start.character)
        assertThat(symbol.selectionRange.start.line).isAtLeast(r.start.line)
        assertThat(symbol.selectionRange.end.line).isAtMost(r.end.line)
        symbol.children.orEmpty().forEach(::assertValidRanges)
    }
}
```

- [ ] **Step 2: Run the test and confirm it fails**

Run: `./gradlew :tools:lsp:test --tests "io.github.jmltoolkit.lsp.symbols.KeyCatchSymbolsRangeTest"`
Expected: FAIL — `Nat` maps to line 6 and an end column below its start; `Sorts` starts on line 5.

- [ ] **Step 3: Implement the range math**

```kotlin
private val Token.asStartPosition: Position get() = Position(line - 1, charPositionInLine)
private val Token.asStopPosition: Position
    get() = Position(line - 1, charPositionInLine + (stopIndex - startIndex) + 1)
```

Then make every selection range a subrange of its symbol range: pass `ctx.asRange` as both range and
selection in `visitSort_decls`, `visitFunc_decls`, `visitPred_decls`, `visitFunc_decl`, `visitPred_decl`
and `visitTaclet`; in `visitPreferences` swap the arguments so the range is `ctx.asRange` and the
selection is `ctx.KEYSETTINGS().symbol.asRange`.

- [ ] **Step 4: Run the test and confirm it passes**

Run: `./gradlew :tools:lsp:test --tests "io.github.jmltoolkit.lsp.symbols.KeyCatchSymbolsRangeTest"`
Expected: PASS (the full-suite `KeyCatchSymbolsTest` keeps passing).

- [ ] **Step 5: Run the module suite and formatting**

Run: `./gradlew :tools:lsp:test spotlessCheck`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 6: Commit**

```bash
git add tools/lsp/src/main/kotlin/io/github/jmltoolkit/lsp/symbols/KeyCatchSymbols.kt \
        tools/lsp/src/test/kotlin/io/github/jmltoolkit/lsp/symbols/KeyCatchSymbolsRangeTest.kt
git commit -m "fix(lsp): map KeY tokens to valid 0-based LSP ranges"
```

---

### Task 8a: Finish the project-config service

Covers F3, F11 (service half).

**Files:**
- Modify: `tools/lsp/src/main/kotlin/io/github/jmltoolkit/lsp/ProjectDefinitionService.kt`
- Modify: `tools/lsp/src/main/kotlin/io/github/jmltoolkit/lsp/project/Project.kt`
- Modify: `tools/lsp/src/main/kotlin/io/github/jmltoolkit/lsp/project/ProjectDefinition.kt`
- Modify: `tools/lint/src/main/kotlin/io/github/jmltoolkit/lint/JmlLintingConfig.kt`
- Create: `tools/lsp/src/test/kotlin/io/github/jmltoolkit/lsp/ProjectDefinitionServiceTest.kt`
- Create: `tools/lint/src/test/kotlin/io/github/jmltoolkit/lint/JmlLintingConfigTest.kt`

**Interfaces:**
- `ProjectDefinitionService.get(document: Path): ProjectDefinition?` returns the definition of the nearest
  enclosing `jmlproject.json`, or `null` outside every workspace.
- `ProjectDefinition.disabledLinter: Set<String>` holds fully qualified `LintRule` class names (the SARIF `ruleId`).
- `JmlLintingConfig(..., disabledRules: Set<String> = emptySet())` with
  `fun isDisabled(lintRule: LintRule): Boolean = lintRule.javaClass.name in disabledRules`.
- `Project.read(path: Path): ProjectDefinition` returns a default definition and logs when the JSON is malformed.
- `ProjectDefinition.disabledCodeActions` defaults to the string ids `setOf("jml.verify.liskov", "jml.welldefinedness-check")`
  (no action instantiation in the data class).
- The watcher is a daemon thread that polls with a timeout and resolves event paths against the watched directory.

- [ ] **Step 1: Write the failing tests**

Create `ProjectDefinitionServiceTest.kt`:

```kotlin
package io.github.jmltoolkit.lsp

import com.google.common.truth.Truth.assertThat
import io.github.jmltoolkit.lsp.project.ProjectDefinition
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit

class ProjectDefinitionServiceTest {
    @Test
    fun `resolves a document to its enclosing workspace config`(@TempDir dir: Path) {
        val doc = dir.resolve("src/demo/A.java")
        Files.createDirectories(doc.parent)
        doc.toFile().writeText("class A {}")
        val service = ProjectDefinitionService()
        service.update(listOf(Uri(dir.toUri().toString())))
        assertThat(service.get(doc)).isNotNull()
    }

    @Test
    fun `reloads the config after it changes`(@TempDir dir: Path) {
        val service = ProjectDefinitionService()
        service.update(listOf(Uri(dir.toUri().toString())))
        dir.resolve("jmlproject.json").toFile()
            .writeText("""{"sourcePaths":[{"path":"src"}]}""")

        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        var definition: ProjectDefinition? = null
        while (System.nanoTime() < deadline) {
            definition = service.get(dir.resolve("src/A.java"))
            if (definition?.sourcePaths?.isNotEmpty() == true) break
            Thread.sleep(100)
        }
        assertThat(definition?.sourcePaths ?: emptyList()).isNotEmpty()
    }
}
```

Create `JmlLintingConfigTest.kt` (`tools/lint` tests use JUnit assertions, not Truth):

```kotlin
package io.github.jmltoolkit.lint

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.ServiceLoader

class JmlLintingConfigTest {
    @Test
    fun `disabled rules are skipped by the facade`() {
        val rule = ServiceLoader.load(LintRule::class.java).first()
        val config = JmlLintingConfig(disabledRules = setOf(rule.javaClass.name))
        assertTrue(config.isDisabled(rule))
        assertFalse(JmlLintingFacade(config).linters.any { it.javaClass.name == rule.javaClass.name })
    }
}
```

- [ ] **Step 2: Run the tests and confirm they fail**

Run: `./gradlew :tools:lsp:test --tests "io.github.jmltoolkit.lsp.ProjectDefinitionServiceTest" :tools:lint:test --tests "io.github.jmltoolkit.lint.JmlLintingConfigTest"`
Expected: FAIL — `get` returns `null`, the config is not reloaded, and `isDisabled` is always false.

- [ ] **Step 3: Implement the service**

- `get`: normalize the document path, walk its ancestors, and return `synchronized(lock) { config[ancestor] }` when the
  ancestor is in `configFiles`. Do not index the map by the document path.
- Keep `rootFolders`, `configFiles` (as a `Set<Path>`) and `config` under one `private val lock = Any()`; read them from
  request and watcher threads only under that lock.
- `Watcher.run`: `ws.poll(1, TimeUnit.SECONDS)`; `null` → `continue`; `key.watchable() as? Path` is the watched
  directory, so resolve each `event.context()` against it before `updateConfig`; `key.reset() == false` → `break`;
  return on `InterruptedException`/`ClosedWatchServiceException`. Start it as a daemon thread.
- `removeWatchers`: interrupt, close the stored `WatchService`, and clear the field.
- `Project.read`: `runCatching { json.decodeFromString<ProjectDefinition>(path.readText()) }` with a logged
  `ProjectDefinition()` fallback; `Project.create` keeps creating the default file.
- `ProjectDefinition`: replace the default `disabledCodeActions` expression with the two string literals.
- `JmlLintingConfig`: add `disabledRules` and implement `isDisabled` with the class name; `JmlLintingFacade` already
  filters through it.

- [ ] **Step 4: Run the tests and confirm they pass**

Run: `./gradlew :tools:lsp:test --tests "io.github.jmltoolkit.lsp.ProjectDefinitionServiceTest" :tools:lint:test --tests "io.github.jmltoolkit.lint.JmlLintingConfigTest"`
Expected: PASS.

- [ ] **Step 5: Run both module suites and formatting**

Run: `./gradlew :tools:lsp:test :tools:lint:test spotlessCheck`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 6: Commit**

```bash
git add tools/lsp/src/main/kotlin/io/github/jmltoolkit/lsp/ProjectDefinitionService.kt \
        tools/lsp/src/main/kotlin/io/github/jmltoolkit/lsp/project \
        tools/lsp/src/test/kotlin/io/github/jmltoolkit/lsp/ProjectDefinitionServiceTest.kt \
        tools/lint/src/main/kotlin/io/github/jmltoolkit/lint/JmlLintingConfig.kt \
        tools/lint/src/test/kotlin/io/github/jmltoolkit/lint/JmlLintingConfigTest.kt
git commit -m "fix(lsp): finish the project-config service and watcher"
```

---

### Task 8b: Honor the config in diagnostics and code actions

Covers F11 (wiring half). Do this after Tasks 1 and 5 are merged.

**Files:**
- Modify: `tools/lsp/src/main/kotlin/io/github/jmltoolkit/lsp/JmlTextDocumentService.kt` (`getDiagnostics`, `codeAction`)
- Modify: `tools/lsp/src/main/kotlin/io/github/jmltoolkit/lsp/CodeActionCollector.kt` (only if the `disabled` filter is missing)
- Create: `tools/lsp/src/test/kotlin/io/github/jmltoolkit/lsp/ProjectConfigWiringTest.kt`

**Interfaces:**
- `CodeActionCollector(actions: List<LspAction>, disabled: Set<String> = emptySet())` filters actions by `LspAction.id`.
- `getDiagnostics` builds `JmlLintingConfig(disabledRules = server.config.get(uri.path)?.disabledLinter ?: emptySet())`.
- `codeAction` passes `server.config.get(uri.path)?.disabledCodeActions ?: emptySet()` to the collector.

- [ ] **Step 1: Write the failing tests**

```kotlin
package io.github.jmltoolkit.lsp

import com.github.javaparser.ast.jml.clauses.JmlContract
import com.google.common.truth.Truth.assertThat
import io.github.jmltoolkit.lint.JmlLintingConfig
import io.github.jmltoolkit.lint.JmlLintingFacade
import io.github.jmltoolkit.lint.LintRule
import org.eclipse.lsp4j.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.util.ServiceLoader

class ProjectConfigWiringTest : TestUtilities() {
    @Test
    fun `all lint rules can be disabled through the project config`(@TempDir dir: Path) {
        val source = File(workspace, "Errors.java")
        Files.copy(source.toPath(), dir.resolve("Errors.java"))
        val ids = ServiceLoader.load(LintRule::class.java)
            .joinToString(",") { "\"${it.javaClass.name}\"" }
        dir.resolve("jmlproject.json").toFile().writeText("""{"disabledLinter":[$ids]}""")

        val server = JmlLanguageServer()
        server.connect(RecordingClient())
        server.initialize(
            InitializeParams().apply {
                rootUri = dir.toUri().toString()
                workspaceFolders = listOf(WorkspaceFolder(dir.toUri().toString(), "test"))
                capabilities = ClientCapabilities()
            }
        ).get()

        val uri = dir.resolve("Errors.java").toUri().toString()
        val cu = server.jmlTextDocumentService.repo.getParseResult(Uri(uri)).get().result.get()
        assertThat(JmlLintingFacade(JmlLintingConfig()).lint(listOf(cu))).isNotEmpty()

        val report = server.jmlTextDocumentService
            .diagnostic(DocumentDiagnosticParams(TextDocumentIdentifier(uri))).get()
        assertThat(report.left.items).isEmpty()
    }

    @Test
    fun `disabled code actions are filtered`() {
        val cu = JmlTestSupport.parse("class A { /*@ requires true; @*/ void m() {} }")
        val contract = cu.findAll(JmlContract::class.java).first()
        val actions = CodeActionCollector(testActions, disabled = setOf("jml.verify.liskov"))
            .collect("file:///A.java", contract)
        assertThat(actions.mapNotNull { it.left?.command }).doesNotContain("jml.verify.liskov")
    }
}
```

- [ ] **Step 2: Run the tests and confirm they fail**

Run: `./gradlew :tools:lsp:test --tests "io.github.jmltoolkit.lsp.ProjectConfigWiringTest"`
Expected: FAIL — the config is ignored, so the diagnostics are not empty and the liskov command survives.

- [ ] **Step 3: Implement the wiring**

- `getDiagnostics`: look up `server.config.get(path.path)` once and pass `disabledRules = project?.disabledLinter ?: emptySet()` to `JmlLintingConfig`.
- `codeAction`: look up the project for `Uri(params.textDocument.uri).path` and pass its `disabledCodeActions` to `CodeActionCollector`.
- If `CodeActionCollector` does not yet accept `disabled`, add `private val disabled: Set<String> = emptySet()` and filter in `computeIfAbsent` (`actions.filterNot { it.id in disabled }`).

- [ ] **Step 4: Run the tests and confirm they pass**

Run: `./gradlew :tools:lsp:test --tests "io.github.jmltoolkit.lsp.ProjectConfigWiringTest"`
Expected: PASS.

- [ ] **Step 5: Run the module suite and formatting**

Run: `./gradlew :tools:lsp:test spotlessCheck`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 6: Commit**

```bash
git add tools/lsp/src/main/kotlin/io/github/jmltoolkit/lsp/JmlTextDocumentService.kt \
        tools/lsp/src/main/kotlin/io/github/jmltoolkit/lsp/CodeActionCollector.kt \
        tools/lsp/src/test/kotlin/io/github/jmltoolkit/lsp/ProjectConfigWiringTest.kt
git commit -m "fix(lsp): honor jmlproject.json in diagnostics and code actions"
```

---

### Task 9: Correct cursor mapping and always answer selection ranges

Covers F14, F15.

**Files:**
- Modify: `tools/lsp/src/main/kotlin/io/github/jmltoolkit/lsp/JmlTextDocumentService.kt`
- Create: `tools/lsp/src/test/kotlin/io/github/jmltoolkit/lsp/CursorMappingTest.kt`

**Interfaces:**
- `fun Position.toJavaParser(): JPosition` adds 1 to the column; `fun JPosition.toLsp(): Position` subtracts 1.
- `JmlTextDocumentService` gains `internal fun selectionRanges(cu: CompilationUnit, positions: List<Position>): List<SelectionRange>`.

- [ ] **Step 1: Write the failing tests**

```kotlin
package io.github.jmltoolkit.lsp

import com.google.common.truth.Truth.assertThat
import org.eclipse.lsp4j.*
import org.junit.jupiter.api.Test
import java.io.File

class CursorMappingTest : TestUtilities() {
    @Test
    fun `hover works on the first character of a JML keyword`() {
        val file = TextDocumentIdentifier(File(workspace, "Example.java").toUri)
        // line 12 (0-based 11) is `    requires req1 : true;`
        val hover = docService.hover(HoverParams(file, Position(11, 4))).get()
        assertThat(hover).isNotNull()
    }

    @Test
    fun `selection ranges cover every requested position`() {
        val cu = JmlTestSupport.parse("class A { }\n")
        val ranges = languageServer.jmlTextDocumentService.selectionRanges(cu, listOf(Position(100, 0)))
        assertThat(ranges).hasSize(1)
        assertThat(ranges[0].range.start).isEqualTo(Position(100, 0))
        assertThat(ranges[0].range.end).isEqualTo(Position(100, 0))
    }
}
```

- [ ] **Step 2: Run the tests and confirm they fail**

Run: `./gradlew :tools:lsp:test --tests "io.github.jmltoolkit.lsp.CursorMappingTest"`
Expected: FAIL — hover is null; `selectionRanges` does not exist yet.

- [ ] **Step 3: Implement the mapping**

Change the conversions to `JPosition(line + 1, character + 1)` and `Position(line - 1, column - 1)`.
Add `selectionRanges` that maps each position with `findNode(p, cu)?.parentalSelectionRange ?: SelectionRange(Range(p, p), null)`
and use it from `selectionRange`, keeping the existing `exceptionally` logger.

- [ ] **Step 4: Run the tests and confirm they pass**

Run: `./gradlew :tools:lsp:test --tests "io.github.jmltoolkit.lsp.CursorMappingTest"`
Expected: PASS.

- [ ] **Step 5: Run the module suite and formatting**

Run: `./gradlew :tools:lsp:test spotlessCheck`
Expected: BUILD SUCCESSFUL (watch for hover positions in `EglotIntegrationTest` that depended on the old off-by-one).

- [ ] **Step 6: Commit**

```bash
git add tools/lsp/src/main/kotlin/io/github/jmltoolkit/lsp/JmlTextDocumentService.kt \
        tools/lsp/src/test/kotlin/io/github/jmltoolkit/lsp/CursorMappingTest.kt
git commit -m "fix(lsp): align cursor positions with LSP 0-based coordinates"
```

---

### Task 10a: Advertise only implemented capabilities

Covers F17, F18.

**Files:**
- Modify: `tools/lsp/src/main/kotlin/io/github/jmltoolkit/lsp/JmlLanguageServer.kt`
- Modify: `tools/lsp/src/main/kotlin/io/github/jmltoolkit/lsp/JmlTextDocumentService.kt` (`universalCommands`)
- Create: `tools/lsp/src/test/kotlin/io/github/jmltoolkit/lsp/ServerCapabilitiesTest.kt`

**Interfaces:**
- `JmlTextDocumentService.universalCommands(uri: Uri)` replaces the no-argument overload.

- [ ] **Step 1: Write the failing tests**

```kotlin
package io.github.jmltoolkit.lsp

import com.google.common.truth.Truth.assertThat
import org.eclipse.lsp4j.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path

class ServerCapabilitiesTest {
    @Test
    fun `advertises only implemented capabilities`(@TempDir dir: Path) {
        val server = JmlLanguageServer()
        server.connect(TestUtilities.EmptyLanguageClient())
        val capabilities = server.initialize(
            InitializeParams().apply {
                rootUri = dir.toUri().toString()
                capabilities = ClientCapabilities()
            }
        ).get().capabilities

        assertThat(capabilities.foldingRangeProvider).isNull()
        assertThat(capabilities.workspaceSymbolProvider).isNull()
    }

    @Test
    fun `the KeY command is offered for java documents only`() {
        val service = JmlLanguageServer().jmlTextDocumentService
        assertThat(service.universalCommands(Uri("file:///A.java"))).hasSize(1)
        assertThat(service.universalCommands(Uri("file:///project.key"))).isEmpty()
    }
}
```

- [ ] **Step 2: Run the tests and confirm they fail**

Run: `./gradlew :tools:lsp:test --tests "io.github.jmltoolkit.lsp.ServerCapabilitiesTest"`
Expected: FAIL — the workspace symbol capability is advertised, folding ranges are `null`, and the command is
offered for `.key` files.

- [ ] **Step 3: Implement**

- Keep `foldingRangeProvider` unset (the `foldingRange` request is an empty stub); delete `capabilities.setWorkspaceSymbolProvider(true)`.
- `universalCommands(uri: Uri)` returns the `CreateKeyProjectFile` command only when `!uri.isKeyFile`; update
  `codeAction` to pass `Uri(params.textDocument.uri)`.

- [ ] **Step 4: Run the tests and confirm they pass**

Run: `./gradlew :tools:lsp:test --tests "io.github.jmltoolkit.lsp.ServerCapabilitiesTest"`
Expected: PASS.

- [ ] **Step 5: Run the module suite and formatting**

Run: `./gradlew :tools:lsp:test spotlessCheck`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 6: Commit**

```bash
git add tools/lsp/src/main/kotlin/io/github/jmltoolkit/lsp/JmlLanguageServer.kt \
        tools/lsp/src/main/kotlin/io/github/jmltoolkit/lsp/JmlTextDocumentService.kt \
        tools/lsp/src/test/kotlin/io/github/jmltoolkit/lsp/ServerCapabilitiesTest.kt
git commit -m "fix(lsp): advertise only implemented capabilities"
```

---

### Task 10b: Working quick fixes for quantifiers

Covers F16.

**Files:**
- Modify: `tools/lsp/src/main/kotlin/io/github/jmltoolkit/lsp/actions/ExpandQuantifierDomain.kt`
- Modify: `tools/lsp/src/main/kotlin/io/github/jmltoolkit/lsp/actions/AddBoundary.kt`
- Modify: `tools/lsp/src/test/kotlin/io/github/jmltoolkit/lsp/ElementQuantifierCodeActionTest.kt`
- Create: `tools/lsp/src/test/kotlin/io/github/jmltoolkit/lsp/AddBoundaryTest.kt`

**Interfaces:**
- `ExpandQuantifierDomain.createCodeAction` returns an action whose `edit` replaces `node.asRange` with the desugared text.
- `AddBoundary.createCodeAction` returns an action whose edit inserts `"0 <= <v> && <v> < <array>.length; "` at the
  start of the body expression, for a classic `\forall`/`\exists` quantifier that has one variable, one expression,
  no element domain, and an array access `<array>[<v>]` in the body. Otherwise it returns `null`.
- `AddBoundary.execute` returns `CompletableFuture.completedFuture("")` (the edit is applied by the client).
- `isCallableForNode` stays class-only (`node is JmlQuantifiedExpr`) because `CodeActionCollector` caches it per class;
  all per-node filtering happens in `createCodeAction`.

- [ ] **Step 1: Write the failing tests**

Add to `ElementQuantifierCodeActionTest.kt`:

```kotlin
@Test
fun `expand action rewrites the quantifier`() {
    val cu = JmlTestSupport.parse("class Tst { int[] a; //@ invariant (\\forall int e : a; e > 0); }")
    val quantifier = cu.findAll(JmlQuantifiedExpr::class.java).single()
    val action = ExpandQuantifierDomain().createCodeAction("file:///A.java", quantifier)!!.right!!
    val edit = action.edit.documentChanges.single().left.edits.single().right
    assertThat(edit.range).isEqualTo(quantifier.asRange)
    assertThat(edit.newText)
        .isEqualTo("(\\forall int _i; 0 <= _i && _i < a.length; a[_i] > 0)")
}
```

Replace the `contains("Add boundary")` assertion in `classicAndIterableDomainsOfferNoExpand` with
`assertThat(actions.mapNotNull { it.right?.title }).doesNotContain("Add boundary")` (that fixture already has a guard
and an element domain, so neither offers a boundary).

Create `AddBoundaryTest.kt`:

```kotlin
package io.github.jmltoolkit.lsp

import com.github.javaparser.ast.expr.Expression
import com.github.javaparser.ast.jml.expr.JmlQuantifiedExpr
import com.google.common.truth.Truth.assertThat
import io.github.jmltoolkit.lsp.actions.AddBoundary
import org.eclipse.lsp4j.CodeAction
import org.eclipse.lsp4j.Command
import org.eclipse.lsp4j.Range
import org.eclipse.lsp4j.jsonrpc.messages.Either
import org.junit.jupiter.api.Test

class AddBoundaryTest {
    private fun quantifier(code: String): JmlQuantifiedExpr =
        JmlTestSupport.parse(code).findAll(JmlQuantifiedExpr::class.java).single()

    private fun boundary(code: String): Either<Command, CodeAction>? =
        AddBoundary().createCodeAction("file:///A.java", quantifier(code))

    @Test
    fun `inserts the array length guard`() {
        val action = boundary("class T { int[] a; //@ invariant (\\forall int i; a[i] > 0); }")!!.right!!
        val edit = action.edit.documentChanges.single().left.edits.single().right
        assertThat(edit.newText).isEqualTo("0 <= i && i < a.length; ")
        val start = quantifier("class T { int[] a; //@ invariant (\\forall int i; a[i] > 0); }")
            .expressions.first().begin.get().asPosition
        assertThat(edit.range).isEqualTo(Range(start, start))
    }

    @Test
    fun `offers nothing without an array access`() {
        assertThat(boundary("class T { //@ invariant (\\forall int i; i > 0); }")).isNull()
    }

    @Test
    fun `offers nothing when a guard is already present`() {
        assertThat(boundary("class T { int[] a; int n; //@ invariant (\\exists int i; 0 <= i && i < n; a[i] > 0); }"))
            .isNull()
    }
}
```

- [ ] **Step 2: Run the tests and confirm they fail**

Run: `./gradlew :tools:lsp:test --tests "io.github.jmltoolkit.lsp.AddBoundaryTest" --tests "io.github.jmltoolkit.lsp.ElementQuantifierCodeActionTest"`
Expected: FAIL — `ExpandQuantifierDomain` has no edit, `AddBoundary` has no edit, and the collector test sees the old action.

- [ ] **Step 3: Implement**

- `ExpandQuantifierDomain`: set `edit = WorkspaceEdit(listOf(TextDocumentEdit(VersionedTextDocumentIdentifier(uri, -1), listOf(TextEdit(quantified.asRange, desugared).asRight())).asLeft()))`; update the KDoc that claimed no edit was performed.
- `AddBoundary`: implement as in the Interfaces block. Derive the array text with `access.name.toString()`; only accept `NameExpr`/`FieldAccessExpr` array expressions. Guard `variables.size == 1`, `expressions.size == 1`, binder `FORALL`/`EXISTS`, and `variables[0] !is JmlQuantifiedVariable` inside `createCodeAction`. Update the KDoc.

- [ ] **Step 4: Run the tests and confirm they pass**

Run: `./gradlew :tools:lsp:test --tests "io.github.jmltoolkit.lsp.AddBoundaryTest" --tests "io.github.jmltoolkit.lsp.ElementQuantifierCodeActionTest"`
Expected: PASS.

- [ ] **Step 5: Run the module suite and formatting**

Run: `./gradlew :tools:lsp:test spotlessCheck`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 6: Commit**

```bash
git add tools/lsp/src/main/kotlin/io/github/jmltoolkit/lsp/actions/ExpandQuantifierDomain.kt \
        tools/lsp/src/main/kotlin/io/github/jmltoolkit/lsp/actions/AddBoundary.kt \
        tools/lsp/src/test/kotlin/io/github/jmltoolkit/lsp/AddBoundaryTest.kt \
        tools/lsp/src/test/kotlin/io/github/jmltoolkit/lsp/ElementQuantifierCodeActionTest.kt
git commit -m "fix(lsp): make the quantifier quick fixes produce edits"
```

---

### Task 11: Prompt shutdown and portable process options

Covers F12, F13.

**Files:**
- Modify: `tools/lsp/src/main/kotlin/io/github/jmltoolkit/lsp/JmlLanguageServer.kt`
- Modify: `tools/lsp/src/main/kotlin/io/github/jmltoolkit/lsp/main.kt`
- Create: `tools/lsp/src/test/kotlin/io/github/jmltoolkit/lsp/ServerLifecycleTest.kt`

**Interfaces:**
- `JmlLanguageServer.shutdown()` returns immediately; no owned executor remains.
- `JmlLspCommand` gains `--log-file` (default `${java.io.tmpdir}/jmltk-lsp.log`).

- [ ] **Step 1: Write the failing test**

```kotlin
package io.github.jmltoolkit.lsp

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test
import java.util.concurrent.TimeUnit

class ServerLifecycleTest {
    @Test
    fun `shutdown completes promptly`() {
        val start = System.nanoTime()
        JmlLanguageServer().shutdown().get(1, TimeUnit.SECONDS)
        assertThat(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start)).isLessThan(1000)
    }
}
```

- [ ] **Step 2: Run the test and confirm it fails**

Run: `./gradlew :tools:lsp:test --tests "io.github.jmltoolkit.lsp.ServerLifecycleTest"`
Expected: FAIL with `TimeoutException` after ~5 s.

- [ ] **Step 3: Implement**

- Remove `executorService`, `ForkJoinPool`, `TimeUnit` and the `shutdown()` body; return `CompletableFuture.completedFuture("ok")`. Keep `exit()` as `exitProcess(0)`.
- `main.kt`: add `private val logFile by option("--log-file")` and set `writer2.file` to it, defaulting to `Paths.get(System.getProperty("java.io.tmpdir"), "jmltk-lsp.log").toString()`; in `runAsServer`, bind the `ServerSocket` once outside the loop, accept inside it, and on exception `Logger.error(e); Thread.sleep(1_000)` instead of re-binding immediately.

- [ ] **Step 4: Run the test and confirm it passes**

Run: `./gradlew :tools:lsp:test --tests "io.github.jmltoolkit.lsp.ServerLifecycleTest"`
Expected: PASS.

- [ ] **Step 5: Run the module suite, formatting and an install check**

Run: `./gradlew :tools:lsp:test spotlessCheck :tools:cli:installDist`
Expected: BUILD SUCCESSFUL (the CLI distribution still assembles with the LSP entry point).

- [ ] **Step 6: Commit**

```bash
git add tools/lsp/src/main/kotlin/io/github/jmltoolkit/lsp/JmlLanguageServer.kt \
        tools/lsp/src/main/kotlin/io/github/jmltoolkit/lsp/main.kt \
        tools/lsp/src/test/kotlin/io/github/jmltoolkit/lsp/ServerLifecycleTest.kt
git commit -m "fix(lsp): answer shutdown immediately and use a portable log path"
```

---

### Task 12: Changelog, docs and whole-branch verification

**Files:**
- Modify: `doc/jmltk-changelog.md`
- Optionally modify: `/home/weigl/work/jmltoolkit.github.io/content/**` when the LSP page documents changed behaviour (skip if the checkout is absent).

- [ ] **Step 1: Add the changelog bullet**

In the `Unreleased — 1.2.1-SNAPSHOT` section, at the top of the `* Area tools/lsp` sub-list, add one physical line:

```markdown
  * [Fixed] tools/lsp: the language server analyses the open editor buffer, cleans up failed parses, resolves project classes, decodes file URIs, honors `jmlproject.json`, makes the quantifier quick fixes produce edits, and reports valid KeY symbol ranges (pre-merge `<hash>`, PR #<n>).
```

Use the short hash of the Task 8b commit for `<hash>` and the PR number once the PR exists.

- [ ] **Step 2: Check the docs site**

If `/home/weigl/work/jmltoolkit.github.io/content` exists, search for the LSP page and update only statements that changed (buffer analysis, `jmlproject.json`, quantifier quick fixes, KeY ranges); otherwise record "no docs-site update needed".

- [ ] **Step 3: Run the final verification**

Run: `./gradlew :tools:lsp:test :tools:lint:test spotlessCheck :tools:cli:installDist`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 4: Commit**

```bash
git add doc/jmltk-changelog.md
git commit -m "docs(changelog): record the LSP hardening fixes"
```

- [ ] **Step 5: Whole-branch review**

Request a code review of the branch against the spec (`doc/design/lsp-hardening.md`), addressing every F-id in the acceptance criteria before opening the PR. Do not push until the review is clean.

---

## Execution workstreams

The tasks overlap in two files, so run them as five concurrent workstreams, each in its own git worktree branched
from the integration branch `fix/lsp-hardening` (which already carries the spec, this plan, and the shared test
client `RecordingClient.kt`):

| Stream | Tasks | Owns |
|--------|-------|------|
| W1 pipeline | 1, 2, 3, 4, 6, 9 | `JmlTextDocumentService.kt` (AstRepository, `Uri`, hover, declaration, selection) + its tests |
| W2 key | 7 | `symbols/KeyCatchSymbols.kt` + test |
| W3 server | 10a, 11 | `JmlLanguageServer.kt` (capabilities, shutdown), `main.kt` + tests |
| W4 config | 8a | `ProjectDefinitionService`, `project/*`, `tools/lint/JmlLintingConfig` + tests |
| W5 actions | 5, 10b | `CodeActionCollector`, `CodeLensCollector`, `actions/*`, `JmlTextDocumentService.codeAction`/`codeLens` + tests |

After merging W1–W5:

1. Run Task 8b. It is the only task that edits both W1's `getDiagnostics` and W5's `codeAction`, so it cannot run in
   parallel with either.
2. Run Task 12 (changelog, docs, final verification, whole-branch review).

Merge notes: W1 and W5 both edit `JmlTextDocumentService.kt`; W3 and W4 both edit `JmlLanguageServer.kt`. The hunks
are in distinct functions. Resolve import-block conflicts by taking the union, then run `spotlessApply` and the full
module suite before continuing.

## Review follow-ups (commits `025c30f93`, `9141e69ea`, `cde4bd178`, `1d8c5e47b`)

The whole-branch review of the merged streams found no critical defects, only edges; they and the cheap
minors were fixed in the follow-up commits and pinned by tests:

- Request guards: `codeAction`/`declaration`/`diagnostic`/`selectionRange` answer for unparseable or cancelled
  buffers; `setContent` drops the in-flight entry instead of cancelling it (`LspRequestRobustnessTest`).
- `.key` entry points: `declaration`/`diagnostic`/`codeAction`/`codeLens`/`selectionRange`/`foldingRange` do not
  parse key documents as Java; symbols come from the buffer (`KeyCatchSymbols(uri, text)`), failures return an
  empty list, and a settings-only file yields `Preferences` (`LspRequestRobustnessTest`, `KeyCatchSymbolsTest`).
- Folding stays unadvertised (`ServerCapabilitiesTest`), the D4 re-analysis is tested
  (`AstRepositoryTypeSolverTest`), and UNC URIs map to authority paths (`UriTest`).
- Config lifecycle: atomic solver rebuild, `shutdown()` closes the watcher, create/modify/delete events, `rootUri`
  fallback, and `disabledCodeActions` filtering for lenses and direct `executeCommand` dispatch
  (`ProjectDefinitionServiceTest`, `ProjectConfigWiringTest`, `ServerLifecycleTest`).
- URI classification (`isKeyFile`, semantic tokens) is string-based, so `untitled:` documents no longer construct a
  `Path`; edit-only actions return `""` from `execute` instead of `TODO()`.
- The stdio launcher no longer uses `ForkJoinPool.commonPool()` (daemon threads), which made the process exit after
  `initialize`; `tools/cli/shell-tests/lsp/stdio-server.txt` starts the installed binary and requires it to answer
  `initialize`/`shutdown` and stay up.

## Notes for the implementer

- Run the focused test immediately before the focused implementation; if it fails for an unrelated
  reason, fix the test setup, not the expected value.
- Do not reorder the existing `Unreleased` changelog bullets.
- `tools/lsp/workspace/*.symbols` and `workspace/*.java` are fixtures; do not regenerate them.
- If `EglotIntegrationTest` hover positions break after Task 9, the positions were compensating for the
  off-by-one; adjust the test positions to the true first characters and say so in the commit.
