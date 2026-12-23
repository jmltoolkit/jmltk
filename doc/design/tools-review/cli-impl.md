# tools/cli Review-Fix Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Fix duplicate JML processing, make `stubby` and error/exit-code behavior correct, harden the updater, and clean up dead/placeholder commands.

**Architecture:** Centralize parser configuration in `FileBasedCommand` (clear default `jmlKeys`, normalize keys, honor `--disable-jml`). Fix command-specific bugs in place; keep Clikt structure. Make failures observable via diagnostics to stderr and nonzero exit codes. Move updater logic into testable functions and install atomically from verified release assets.

**Tech Stack:** Kotlin, Clikt, JavaParser/JML, Python 3 updater, shell fixtures, JUnit 5.

**Spec:** `doc/design/tools-review.md` (section `cli`).

## Global Constraints

- JDK 21; `./gradlew` only.
- Coordinate with `tools/jmlstub` Task 1/2 changes and `tools/vcg` golden queries when parser key
  behavior changes.
- No new external runtime dependencies.
- Every task ends green on `:tools:cli:test`, relevant module tests, shell tests
  `python3 scripts/shelltester.py tools/cli/shell-tests`, `spotlessCheck`, one commit (`fix(cli): …`).

## Review Focus

1. One `normal_behavior` contract parsed by `vcg` — one spec case/two obligations, not duplicated passes (Task 1).
2. `stubby` on `package com.example;` class — creates `com/example/Foo.java`, honors `--merge` (Task 2).
3. Malformed JML/Java file — problems printed, nonzero exit, no stack trace (Task 3).
4. Updating an installed older version — old versioned jars removed, date parsed in UTC, no source-zipball install (Task 6).
5. `jmltk --help` — no copy-pasted `"customer and subscription"` text (Task 4).

---

### Task 1: Centralize JML parser configuration (fix duplicate passes)

Covers CLI-H1, part of CLI-M2.

**Files:**
- Modify: `tools/cli/src/main/kotlin/io/github/jmltoolkit/cli/Main.kt` (shared helper)
- Modify: `VcgCommand.kt`, `StatCommand.kt`
- Test: new `ParserConfigurationTest.kt`; update `VcgCommandE2eTest.kt` expectations and
  `tools/cli/src/test/resources` goldens where duplicate VCs came from double passes; coordinate with
  vcg golden snapshots if `VcgTest` uses CLI? (only CLI E2E fixtures)

**Interfaces:**
- `fun createParserConfiguration(disableJml: Boolean, jmlKeys: List<String>, ...): ParserConfiguration`
  in `FileBasedCommand`/top-level helper: calls `config.jmlKeys.clear()`; if JML active, adds one list
  containing normalized `jmlKeys` (split comma-separated, trim, default `listOf("key")`); sets
  `processJml = !disableJml`, `keepJmlDocs` where needed by stat.
- All commands use it; `StatCommand` no longer constructs its own config and honors `disableJml`.

- [ ] **Step 1: Write failing tests:** config with `--jml-key key` has `jmlKeys == [["key"]]`; empty
  user keys uses documented default once; comma list `key,openjml` becomes `[["key","openjml"]]`;
  `disableJml=true` sets `processJml=false`.
- [ ] **Step 2: Run `./gradlew :tools:cli:test --tests "*ParserConfigurationTest*"` → FAIL.**
- [ ] **Step 3: Implement** helper and wire commands; update CLI E2E fixture assertions that encoded
  duplicated contracts (`SITA3.java` now one spec case/two obligations).
- [ ] **Step 4: Run** `./gradlew :tools:cli:test :tools:cli:e2eTest?` (use module's test task) and
  shell tests → PASS.
- [ ] **Step 5: Commit** `fix(cli): avoid duplicate JML key processing`.

---

### Task 2: Fix `stubby` package paths and `--merge` wiring

Covers CLI-H2.

**Files:**
- Modify: `tools/cli/src/main/kotlin/io/github/jmltoolkit/cli/JmlStubCommand.kt`
- Test: new `JmlStubCommandTest.kt` (or shell fixture under `shell-tests/jmlstub/`)

**Interfaces:** Output path converts package `a.b.c` to nested directories, creates parent dirs, passes
`mergeClasses = merge` to `StubConfig`, handles empty/multiple top-level types deterministically.

- [ ] **Step 1: Write failing test** (or shell e2e) running `stubby` on packaged source, asserting file
  exists at `<out>/com/example/Foo.java`, and `--merge` produces merged methods per jmlstub policy.
- [ ] **Step 2: Run to confirm failure.**
- [ ] **Step 3: Implement** path split/create parents/merge config; guard empty CU with clear error.
- [ ] **Step 4: Run tests + shell tests → PASS.**
- [ ] **Step 5: Commit** `fix(cli): write stubby output to package directories and honor merge`.

---

### Task 3: Report parse problems and propagate exit codes

Covers CLI-M1, CLI-M5, top-level error handling.

**Files:**
- Modify: `Main.kt`, `VcgCommand.kt`, `StatCommand.kt`, `JmlStubCommand.kt`, `PrettyPrintCommand.kt`
- Test: `FileBasedCommandTest.kt`, `VcgCommandE2eTest.kt` / new error tests; shell test harness exit
  code support where needed.

**Interfaces:**
- `FileBasedCommand.parse` reports every `ParseResult.problem` to stderr even when a partial AST exists
  and records a failure flag; commands exit nonzero (`CliktError`/`ProgramResult`) when parse failed.
- `vcg` exits nonzero when parse failed or any included condition `FAILED` (document `UNKNOWN` policy,
  optional `--fail-on-unknown`).
- Top-level `main` catches unexpected exceptions and prints clean error + nonzero exit.
- All diagnostics use `echo(... err = true)`/stderr.

- [ ] **Step 1: Write failing tests** for malformed JML fixture: problems appear on stderr, exit code
  nonzero, partial AST not silently processed as success; `vcg` failing condition exit nonzero.
- [ ] **Step 2: Run to confirm failures.**
- [ ] **Step 3: Implement** reporting/exit code changes; update shell tester to assert declared exit
  codes (default 0 unless fixture specifies).
- [ ] **Step 4: Run tests/shell tests → PASS.**
- [ ] **Step 5: Commit** `fix(cli): surface parse failures and verification exit codes`.

---

### Task 4: Remove dead `StatMain`, align XML paths, clean placeholder commands

Covers CLI-M2 (remaining), CLI-M3, CLI-M4, CLI-L2, CLI-L3.

**Files:**
- Delete: `tools/cli/src/main/kotlin/io/github/jmltoolkit/cli/StatMain.kt`
- Modify: `StatCommand.kt`, `J2JCommand.kt`, `LintCommand.kt`, `WdCommand.kt`, `XPathCommand.kt`,
  `Main.kt`, `PrettyPrintCommand.kt`, `tools/cli/build.gradle.kts`
- Test: `StatCommandTest.kt` (new) for TEXT/JSON/CSV/XML/`--column`/`--disable-jml`

**Interfaces:** `StatCommand` XML path uses shared stats/output abstraction and honors `--column`;
placeholder commands either delegate to available modules (`wd`, `xpath` once wired) or have accurate
"not implemented" help with dead options removed; remove dead `verbose`/lint helpers or implement
them; validate positive numeric options (`--loop-unroll`, `--vcg-timeout`); remove dead classpath
assignment/avoid Groovy-expanding all distribution files.

- [ ] **Step 1: Write failing tests** for `stat -t xml --column ...` column filtering, `stat
  --disable-jml`, numeric option validation errors, and help text no longer containing copy-pasted
  Clikt sample.
- [ ] **Step 2: Run to confirm failures.**
- [ ] **Step 3: Implement** cleanup/validation; delete `StatMain`; update help fixtures.
- [ ] **Step 4: Run `:tools:cli:test` + shell tests → PASS.**
- [ ] **Step 5: Commit** `fix(cli): remove dead stat path and fix command help/validation`.

---

### Task 5: Fix VCG symbol-solver roots and deterministic file walking

Covers CLI-M6, CLI-L1.

**Files:**
- Modify: `Main.kt` (file expansion), `VcgCommand.kt` (`combinedTypeSolvers`), `VcgOptions` mapping if needed
- Test: new `FileExpansionTest.kt`, `VcgCommandTest.kt`

**Interfaces:**
- Directory expansion uses sorted `Files.walk` without following symlinks, reports unreadable dirs.
- VCG source roots derived from expanded input files/packages or explicit `--source-root` (and optional
  `--class-path`) option; directories passed as `FILES` become solver roots themselves.

- [ ] **Step 1: Write failing tests** for deterministic sorted expansion, symlink cycle termination, a
  packaged source file resolving its sibling type in VCG, and `--source-root` option accepted.
- [ ] **Step 2: Run to confirm failures.**
- [ ] **Step 3: Implement** expansion/source-root derivation; update help.
- [ ] **Step 4: Run tests + shell tests → PASS.**
- [ ] **Step 5: Commit** `fix(cli): make input expansion deterministic and solver roots correct`.

---

### Task 6: Harden the updater

Covers CLI-M7, CLI-M8, CLI-M9, CLI-M10.

**Files:**
- Modify: `tools/cli/distribution/bin/updater.py` (make executable + distribution permissions),
  `tools/cli/build.gradle.kts`
- Create: `tools/cli/distribution/tests/test_updater.py` (stdlib `unittest`)

**Interfaces:**
- Gradle writes UTC `Instant.now().truncatedTo(SECONDS).toString()` (or `ISO_INSTANT`) into
  `.jmltk-release-date`; updater parses naive dates as UTC.
- Updater requires a release asset matching distribution pattern (`bin/jmltk`, `lib/`); removes/replaces
  managed `bin/`+`lib/` contents (no stale versioned jars), staging then atomic-ish swap with cleanup on
  failure; path-traversal safe extraction retained.
- Ship `updater.py` executable (`filePermissions`) and document usage in README.

- [ ] **Step 1: Write failing Python tests** for date parsing (naive UTC/offset/3-9 digits), stale jar
  removal, rejecting source zipball, successful update from fake zip, path traversal rejection.
- [ ] **Step 2: Run `python3 -m unittest tools/cli/distribution/tests/test_updater.py` → FAIL.**
- [ ] **Step 3: Implement** date/install/asset selection/permissions/build-timestamp input (consider
  configuration-cache-safe provider or accept build-time value documented).
- [ ] **Step 4: Run Python tests + `./gradlew :tools:cli:assemble` → PASS.**
- [ ] **Step 5: Commit** `fix(cli): make updater atomic, UTC-safe, and executable`.

---

### Task 7: Test infrastructure and docs cleanup

Covers CLI-M11, CLI-L4, CLI-L5, CLI-L6, CLI-L3.

**Files:**
- Modify: `scripts/shelltester.py`, `tools/cli/shell-tests/**`, `tools/cli/src/test/kotlin/...`,
  `tools/cli/shell-tests/lsp/stdio_server_probe.py`, `Main.kt`/`PrettyPrintCommand.kt` KDoc,
  `tools/cli/build.gradle.kts`
- Test: shell fixtures + unit tests

**Interfaces:** shell tester supports expected exit-code assertion; `runCli` passes
`googleJavaFormatExports` JVM args and watchdog-inner timeout alignment; stdio probe drains/ignores
stderr and validates `Content-Length`; shell fixtures avoid dependency on `src/test/resources` paths;
add tests for `jmlstub`/`stat`/`vcg` option mapping.

- [ ] **Step 1: Update fixtures** (indent normalization fix without stripping all leading whitespace
  important to format checks) and shell tester exit-code checks; add missing unit tests.
- [ ] **Step 2: Implement** probe/build/test harness fixes and KDoc/README cleanup.
- [ ] **Step 3: Run** `./gradlew :tools:cli:test spotlessCheck` and
  `python3 scripts/shelltester.py tools/cli/shell-tests` → PASS.
- [ ] **Step 4: Commit** `test(cli): assert exit codes and strengthen command coverage`.

## Parallel-review addenda

- Task 4: add regression test that negative/zero `--loop-unroll` (and `--vcg-timeout`) is rejected and
  cannot produce a vacuous verification result (`VcgCommand.kt:54-56,177-184`).
- Task 6: updater must avoid leaking credentials on cross-origin redirects and must not write through
  attacker-controlled symlinks in the install directory; cover both in `test_updater.py`.
