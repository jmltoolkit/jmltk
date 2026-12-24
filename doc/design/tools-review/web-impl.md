# tools/web Review-Fix Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Stop the parse playground crashing/broken on parse failure and key handling, migrate to Ktor 3 APIs, and make the local server safe and testable.

**Architecture:** Extract pure helpers for `ParserConfiguration` construction and result rendering so they are unit-testable without the server. Keep the single-module Ktor app but bind localhost by default, run parsing off the event loop, and remove dead lint/asset code.

**Tech Stack:** Kotlin, Ktor 3.6.2 server + server HTML builder, Kotlinx HTML, JUnit 5.

**Spec:** `doc/design/tools-review.md` (section `web`).

## Global Constraints

- JDK 21; `./gradlew` only.
- No new server framework; keep module a local dev tool.
- Every task ends green on `:tools:web:test` + `spotlessCheck`, one commit (`fix(web): …`).

## Review Focus

1. Source that yields a `ParseResult` with empty `Optional<CompilationUnit>` — response renders a clear error, never HTTP 500 (Task 1).
2. One selected JML key — configuration contains exactly `[[key]]`, not `[[], [key]]` (Task 1).
3. `ESC`/`RAC` selected with `+ESC`/`+RAC` comments — comments activate (Task 1).
4. Large/deeply nested source — bounded request size/depth and parsing on `Dispatchers.Default` (Task 2).
5. App started with no args from non-local host — binds `127.0.0.1` only (Task 2).

---

### Task 1: Fix parser configuration and parse-failure rendering; add tests

Covers WEB-H1, WEB-H2, WEB-M1, WEB-M6.

**Files:**
- Modify: `tools/web/src/main/kotlin/main.kt`
- Create: `tools/web/src/test/kotlin/io/github/jmltoolkit/web/ParserConfigTest.kt` (and rendering test)
- Modify: `tools/web/build.gradle.kts` (remove redundant `kotlin-test` if unused)

**Interfaces:**
- `internal fun buildParserConfiguration(params: Parameters): ParserConfiguration` clears default
  `jmlKeys`, adds a single list of lowercased selected keys (`key`, `openjml`, `esc`, `rac`), honors
  `disableJml` by leaving JML processing off, and builds the parser from it.
- `internal fun renderResult(result: ParseResult<CompilationUnit>, ...)` handles
  `result.result.ifPresent` for AST + pretty-print and shows problems when absent.

- [ ] **Step 1: Write failing tests:**
  ```kotlin
  @Test fun `single key produces one key list`() {
      val config = buildParserConfiguration(parametersOf("key" to "on"))
      assertThat(config.jmlKeys).containsExactly(listOf("key"))
  }
  @Test fun `esc key is lowercased`() {
      val config = buildParserConfiguration(parametersOf("ESC" to "on"))
      assertThat(config.jmlKeys).containsExactly(listOf("esc"))
  }
  @Test fun `parse failure without AST renders problems not exception`() {
      val html = renderResult(parseBroken(), ...)
      assertThat(html).contains("Problems")
  }
  ```
- [ ] **Step 2: Run `./gradlew :tools:web:test` → FAIL.**
- [ ] **Step 3: Implement** helpers and wire `main.kt` routes to them; replace `result.result.get()`
  with `ifPresent`/error panel; register a `StatusPages` exception handler.
- [ ] **Step 4: Run tests → PASS.**
- [ ] **Step 5: Commit** `fix(web): handle parse failures and JML key configuration correctly`.

---

### Task 2: Migrate Ktor HTML builder and harden server execution

Covers WEB-M2, WEB-M3, WEB-L2.

**Files:**
- Modify: `tools/web/build.gradle.kts`, `gradle/libs.versions.toml`, `main.kt`
- Test: rendering/unit tests

**Interfaces:**
- Depend only on `libs.ktor.severhtml` (rename alias to `ktor-serverhtml`), import
  `io.ktor.server.html.*` and `io.ktor.server.html.Placeholder`; remove `ktor-html-builder:1.6.8`.
- `embeddedServer(Netty, host = System.getenv("JMLTK_WEB_HOST") ?: "127.0.0.1", port = ...)`.
- Parse/render runs inside `withContext(Dispatchers.Default)`; reject request bodies over a configured
  limit (e.g. 1 MB) and cap AST traversal depth.

- [ ] **Step 1: Add a failing dependency test/assertion** (or verify build file) that Ktor html artifact
  version matches server 3.6.2; add a unit test for the size/depth guard helper.
- [ ] **Step 2: Run to confirm failure.**
- [ ] **Step 3: Implement** migration, host binding, dispatcher offload, size/depth limit; remove unused
  `api(":jmlparser-symbol-solver-core")` and dead StatusPages install if not used.
- [ ] **Step 4: Run tests → PASS.**
- [ ] **Step 5: Commit** `fix(web): migrate Ktor HTML builder and restrict server to localhost`.

---

### Task 3: Preserve form state, remove misleading lint panel, add package/KDoc

Covers WEB-M4, WEB-M5, WEB-L1, WEB-L3, WEB-L4, WEB-L5.

**Files:**
- Modify: `main.kt` (or split into `io.github.jmltoolkit.web` package files)
- Modify assets under `tools/web/src/main/resources/assets/`
- Test: form rendering tests

**Interfaces:**
- `spectreCheckBox(..., checked: Boolean, label: String)` renders label text in the `<label>` and
  preserves submitted state.
- Remove the lint panel/dead commented linter code until `:tools:lint` is wired.
- Pin CodeMirror assets to one version with SRI or vendor under assets; remove unused `spectre-exp.min.css`.
- Move source to package `io.github.jmltoolkit.web`; add KDoc with usage.

- [ ] **Step 1: Write failing test** asserting checked key/disableJml boxes remain checked after
  submission and label text renders once.
- [ ] **Step 2: Run to confirm failure.**
- [ ] **Step 3: Implement** form helper/state, delete/replace dead lint panel, pin assets, move package,
  tidy problems display (`onClick = "select(...)"`, separate lines).
- [ ] **Step 4: Run tests + `./gradlew :tools:web:spotlessCheck` → PASS.**
- [ ] **Step 5: Commit** `fix(web): preserve form state and remove misleading lint placeholder`.
