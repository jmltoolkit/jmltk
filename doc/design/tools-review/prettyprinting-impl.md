# tools/prettyprinting Review-Fix Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Preserve source text exactly in the CLI pipeline, make JML-aware formatting/highlighting correct, and remove stray/dead code.

**Architecture:** Keep the parser → formatter → highlighter → renderer pipeline. Fix trailing-newline handling centrally in `PrettyPrintingFacade`, tighten JML comment/lexer classification, validate CLI options, and move the experimental `mlpp/FeatureExtractor` out of the module along with its `:tools:utils` dependency. Consolidate duplicated google-java-format `--add-exports` configuration in build logic.

**Tech Stack:** Kotlin, google-java-format bridge, JML/Java lexers, Clikt, JUnit 5.

**Spec:** `doc/design/tools-review.md` (section `prettyprinting`).

## Global Constraints

- JDK 21; `./gradlew` only.
- No grammar/AST/metamodel changes.
- Keep `tools/prettyprinting/src/main/java/com/google/googlejavaformat/java/JmltkFormatterBridge.java` package placement.
- Every task ends green on `:tools:prettyprinting:test` + `:tools:cli` shell tests where CLI options change, `spotlessCheck`, one commit (`fix(prettyprinting): …` / `fix(cli): …` for CLI files).

## Review Focus

1. Input ending in multiple blank lines — text/ANSI/LaTeX output preserves them, with exactly one trailing newline contract (Task 1).
2. Ordinary block comment containing `@` (e.g. `/*user@example*/`) — formatted normally, not treated as JML (Task 2).
3. Identifier in `x > 0 ? y : z` or `case FOO:` — styled as name, not label (Task 3).
4. Identifier `result`/`max` in Java code — styled as name; `\result`/`\max` styled keyword (Task 3).
5. `--snippet stmt -p` and post-format parse failure — same snippet kind used and warning emitted (Task 4).

---

### Task 1: Preserve trailing newlines in `renderAll`

Covers PP-H1.

**Files:**
- Modify: `tools/prettyprinting/src/main/kotlin/io/github/jmltoolkit/prettyprinting/PrettyPrintingFacade.kt`
- Test: `tools/prettyprinting/src/test/kotlin/io/github/jmltoolkit/prettyprinting/PrettyPrintingFacadeTest.kt`

**Interfaces:** `renderAll` joins chunks by removing at most one terminating newline via
`removeSuffix("\n")`, preserving internal/trailing blank lines.

- [ ] **Step 1: Write failing tests:**
  ```kotlin
  @Test fun `renderAll preserves trailing blank lines`() {
      assertThat(PrettyPrintingFacade.renderAll(listOf("a\n\n"), RenderOptions()))
          .isEqualTo("a\n\n")
  }
  ```
  Add ANSI and LaTeX counterpart assertions.
- [ ] **Step 2: Run `./gradlew :tools:prettyprinting:test --tests "*PrettyPrintingFacadeTest*"` → FAIL.**
- [ ] **Step 3: Implement** `removeSuffix("\n")`; update KDoc if needed.
- [ ] **Step 4: Run tests → PASS.**
- [ ] **Step 5: Commit** `fix(prettyprinting): preserve trailing blank lines in renderAll`.

---

### Task 2: Fix JML comment detection and multiline re-indentation

Covers PP-M2, PP-M3, PP-L14, PP-L17.

**Files:**
- Modify: `tools/prettyprinting/src/main/kotlin/io/github/jmltoolkit/prettyprinting/JmlFmt.kt`
- Modify: `tools/prettyprinting/src/main/kotlin/io/github/jmltoolkit/prettyprinting/Highlighter.kt`
- Test: `JmlFmtTest.kt`

**Interfaces:** `isJmlComment(text): Boolean` accepts `//`/`/*` followed immediately by optional `+`/`-`
then `@`; `JmlCommentsHelper.rewrite` re-indents multiline JML lines by delta between original and
formatted token column while preserving relative indentation.

- [ ] **Step 1: Write failing tests:** `/*user@example*/` is not JML and gets reformatted; multiline
  JML block moved to deeper indentation has continuation lines shifted; `/*+@ invariant x > 0; @*/`
  recognized consistently in `JmlFmt` and `Highlighter`.
- [ ] **Step 2: Run to confirm failure.**
- [ ] **Step 3: Implement** prefix check, multiline re-indent using existing `preserveIndentation`
  helper (or delete dead copied code if not used), align Highlighter's `jmlSpans` prefixes.
- [ ] **Step 4: Run tests → PASS.**
- [ ] **Step 5: Commit** `fix(prettyprinting): correct JML comment detection and indentation`.

---

### Task 3: Fix label/keyword/float highlighting and lexing

Covers PP-M4, PP-M5, PP-M6, PP-L19.

**Files:**
- Modify: `Highlighter.kt`, `JmlLexer.kt`
- Test: `HighlighterTest.kt`, `JmlLexerTest.kt`

**Interfaces:**
- Highlighter classifies label only at statement start (after `{`/`}`/`;`/start, not after `?`, not
  switch case).
- `JmlLexer` applies `logicalKeywords` only after `\`; bare `result`/`max`/`sum` stay `NAME`.
- Numbers accept `.5` and `1.` as `NUMBER_FLOAT`.
- Extend longest-first operator table for JML/Java multi-char operators (`<==`, `|->`, `>>`, `>>>`, `::`, `++`, `--`, ...).

- [ ] **Step 1: Write failing lexer/highlighter tests** for ternary `y : z`, `case FOO:`, bare
  `max(a,b)` vs `\max`, `.5`, `1.`, and each added operator.
- [ ] **Step 2: Run to confirm failure.**
- [ ] **Step 3: Implement** the classification/lexer rules.
- [ ] **Step 4: Run tests → PASS.**
- [ ] **Step 5: Commit** `fix(prettyprinting): correct label, keyword, float, and operator lexing`.

---

### Task 4: Fix facade reparse semantics, multi-input style prefix, and CLI option validation

Covers PP-M7, PP-M10, PP-M11, PP-M12, PP-L20.

**Files:**
- Modify: `PrettyPrintingFacade.kt`, `PpCommand.kt`, `InputReader.kt`, `LatexRenderer.kt` (style prefix)
- Test: `PrettyPrintingFacadeTest.kt`, new `PpCommandTest.kt`, `InputReaderTest.kt`

**Interfaces:**
- `prettyPrint` reparses with `options.snippet` (preserve JML behavior) and warns if post-format
  result is `PLAIN`.
- `renderAll` emits `\usemintedstyle{...}` once.
- `PpCommand` validates incompatible options (`--css` requires `--html-full`, `--width > 0`, format-
  specific flags), wires or removes `--minted`; `InputReader` accepts injectable console/TTY probe and
  has a non-blocking redirected-stdout path.
- Remove unreachable TEXT branch in facade warning path.

- [ ] **Step 1: Write failing tests** for explicit `SnippetKind.STMT` formatting, fallback warning,
  two-input LaTeX single style line, rejected invalid option combinations/width, and injectable
  non-TTY behavior.
- [ ] **Step 2: Run to confirm failure.**
- [ ] **Step 3: Implement** facade/CLI changes; update `tools/cli/shell-tests/prettyprinting/help.txt`
  fixture if help text changes.
- [ ] **Step 4: Run tests + `python3 scripts/shelltester.py tools/cli/shell-tests` → PASS.**
- [ ] **Step 5: Commit** `fix(prettyprinting): validate CLI options and fix reparse/style handling`.

---

### Task 5: Remove stray `FeatureExtractor`, fix minted escaping, share JJF exports

Covers PP-M8, PP-M9, PP-L15.

**Files:**
- Modify/Delete: `tools/prettyprinting/src/main/kotlin/mlpp/FeatureExtractor.kt` (move to
  `tools/utils` research location only if used; otherwise delete)
- Modify: `LatexRenderer.kt`, `tools/prettyprinting/build.gradle.kts`, `tools/cli/build.gradle.kts`,
  `build-logic/src/main/kotlin/...`
- Test: `LatexRendererTest.kt`

**Interfaces:**
- Minted mode escapes all spans (including `TEXT`) with `escapePygments`; raw mode uses `escapeLatex`.
- Remove `implementation(project(":tools:utils"))` from prettyprinting after moving/deleting extractor.
- Extract shared `googleJavaFormatExports` list into build logic used by cli and prettyprinting.

- [ ] **Step 1: Write failing test** with special characters (`\`, `{`, `'`, `&`, `_`) in a TEXT span in
  minted mode; assert `escapePygments` output. 
- [ ] **Step 2: Move/delete `FeatureExtractor`; grep repo for references first; update build scripts.**
- [ ] **Step 3: Implement** escaping and shared export helper; verify `./gradlew :tools:prettyprinting:test
  :tools:cli:test` → PASS; `./gradlew :tools:prettyprinting:dependencies` no longer lists utils.
- [ ] **Step 4: Commit** `refactor(prettyprinting): remove stray extractor and fix minted escaping`.

---

### Task 6: Complete tests, docs, and cleanup

Covers PP-M13, PP-L16, PP-L18, PP-L21.

**Files:**
- Modify: `RenderOptions.kt`, `SnippetParser.kt`, `JmlFmt.kt`, `StyleClass.kt`, `InputReader.kt`,
  `AnsiRenderer.kt`, `README.md` (KDoc/README)
- Test: module test suite additions

**Interfaces:** `LatexRenderer.preamble()` documents/validates `raw`; `--style` value validated/escaped.

- [ ] **Step 1: Add coverage tests** for idempotence of `JmlFmt`, multiline comments, ternary labels,
  lexer floats/keywords, minted escaping, `renderAll` newlines, CLI failure paths/exit codes.
- [ ] **Step 2: Implement** remaining KDoc/README corrections (remove `--minted` from docs if removed,
  clarify `--no-color`, fix duplicate H1, mention `textcomp`); validate `--style`.
- [ ] **Step 3: Run** `./gradlew :tools:prettyprinting:test spotlessCheck` → PASS.
- [ ] **Step 4: Commit** `docs(prettyprinting): correct option docs and expand regression tests`.

## Parallel-review addenda

- Task 1: `renderAll` must preserve trailing whitespace and must not mix CRLF/LF; add tests.
- Task 2: recognize tagged JML comments such as `//+KEY@` (and `/*+KEY@ ... @*/`) without corrupting
  them via ordinary comment formatting; add semantic tests.
- Task 4: snippet formatting must not drop comments (`PrettyPrintingFacade.kt:77-81`); fix
  `$COMPACT_CLASS` declaration classification in `SnippetParser.kt:79-88` and test both.
