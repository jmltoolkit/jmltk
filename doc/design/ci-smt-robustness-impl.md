# CI SMT Robustness Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Make the CI test workflow resilient to hung or slow SMT solver runs and preserve diagnostics when they fail.

**Architecture:** Split the existing `gradle_test_on_merge` job into parallel `gradle_test_vcg` and `gradle_test_rest` jobs sharing setup anchors, add artifact uploads, make the remaining solver-backed VCG class preemptible, and add process-tree timeouts to the shell test runner.

**Tech Stack:** GitHub Actions YAML, Gradle/JUnit 5 (Kotlin), Python 3 (`subprocess`).

**Spec:** `doc/design/ci-smt-robustness.md`

## Global Constraints

- Workflow matrix: `os: [ ubuntu-latest , macos-latest, windows-latest ]`, `jdk: [ 21 ]`.
- Keep the Z3 pin `4.15.4` and the existing `KeYProject/setup-smt` action.
- Keep shell tester frontmatter backward compatible; default command timeout is `300` seconds.
- Upload artifacts with `if: always()` and `if-no-files-found: ignore`.

## Review Focus

- A shell command whose child processes keep stdout/stderr pipes open after the parent shell dies — the timeout must still return promptly and leave no solver process running.
- A shell test with non-zero/missing/invalid `timeout:` frontmatter — parsing should fail loudly with the fixture path rather than silently using a different budget.
- Windows process-tree killing (`cmd.exe` -> `java` -> `z3`) — use `taskkill /F /T /PID` on Windows and `os.killpg` on POSIX.
- CI failure before test reports exist — artifact upload uses `if-no-files-found: ignore`.
- Check name changes — split jobs are `gradle_test_vcg` and `gradle_test_rest`.

---

### Task 1: Make `ModelRangeVcgTest` preemptible and use the shared solver budget

**Files:**
- Modify: `tools/vcg/src/test/kotlin/ModelRangeVcgTest.kt`

**Interfaces:**
- Consumes: `SolverTimeouts.perInstanceMillis` from `tools/vcg/src/test/kotlin/SolverTimeouts.kt`.
- Produces: `statuses(c: CallableDeclaration<*>, timeoutMillis: Long = SolverTimeouts.perInstanceMillis)`.

- [ ] **Step 1: Update `ModelRangeVcgTest.kt`**

Import `org.junit.jupiter.api.Timeout.ThreadMode`, change the class annotation to `@Timeout(value = 600, threadMode = ThreadMode.SEPARATE_THREAD)`, add the `timeoutMillis` parameter to `statuses` defaulting to `SolverTimeouts.perInstanceMillis`, pass it to `checkProgressive`, and call `statuses(c, timeoutMillis = 5_000)` from `falseContractsDoNotVerify`.

- [ ] **Step 2: Verify compilation and formatting**

Run: `./gradlew :tools:vcg:compileTestKotlin spotlessCheck`
Expected: BUILD SUCCESSFUL.

---

### Task 2: Add bounded process-tree timeout to `scripts/shelltester.py`

**Files:**
- Modify: `scripts/shelltester.py`
- Create: `scripts/test_shelltester.py`

**Interfaces:**
- Produces: `DEFAULT_TIMEOUT_SECONDS = 300`, `CommandTimeoutError(timeout_seconds, output)`, `parse_test_file(...) -> (command_lines, expected_output, ignore_stderr, sort_output, timeout_seconds)`, `run_command(command_lines, ignore_stderr=False, timeout_seconds=DEFAULT_TIMEOUT_SECONDS)`.

- [ ] **Step 1: Write failing tests in `scripts/test_shelltester.py`**

Test that `parse_test_file` returns default 300 and parses `timeout: 7`; test that `run_command(["<python> -c \"import time; time.sleep(30)\""], timeout_seconds=1)` raises `CommandTimeoutError` in under 10 s; test that `run_single_test` on a temp fixture with `timeout: 1` and a sleeping command returns `(False, "FAILED (timeout after 1s...)")` and leaves no sleeper process; test a normal command returns output.

- [ ] **Step 2: Run tests and verify failure**

Run: `python3 -m unittest scripts/test_shelltester.py -v`
Expected: FAIL because timeout support/`CommandTimeoutError` does not exist.

- [ ] **Step 3: Implement timeout support**

Parse optional `timeout:` (positive int seconds) in frontmatter; default 300. Start commands with `subprocess.Popen` using `start_new_session=True` on POSIX and `CREATE_NEW_PROCESS_GROUP` on Windows; call `communicate(timeout=...)`; on `TimeoutExpired`, kill the process tree (`os.killpg(..., SIGKILL)` or `taskkill /F /T /PID`), collect partial output, raise `CommandTimeoutError`. `run_single_test` catches it, writes partial output to `.actual`, and returns failure describing the timeout. Update usage help.

- [ ] **Step 4: Run tests to verify pass**

Run: `python3 -m unittest scripts/test_shelltester.py -v`
Expected: all tests PASS.

---

### Task 3: Split CI test job and upload diagnostics

**Files:**
- Modify: `.github/workflows/gradle_tests.yml`

**Interfaces:**
- Consumes: existing YAML setup anchors and `scripts/shelltester.py`.
- Produces: jobs `gradle_test_vcg` and `gradle_test_rest`.

- [ ] **Step 1: Replace the combined test job**

Create `gradle_test_vcg` with the OS/JDK matrix, 30-minute job timeout, checkout/JDK/Z3 setup anchors, `./gradlew --continue :tools:vcg:test` step with `timeout-minutes: 25`, and an `if: always()` upload of `tools/vcg/build/test-results/test/*.xml` and `tools/vcg/build/reports/tests/test/` named `vcg-test-reports-${{ matrix.os }}-${{ matrix.jdk }}`.

Create `gradle_test_rest` with the same matrix/setup, 35-minute job timeout, `./gradlew --continue --parallel test -x :tools:vcg:test` (15-minute step), CLI `installDist` (5-minute step), shell script run (10-minute step), and an `if: always()` upload of `**/build/test-results/test/*.xml`, `**/build/reports/tests/test/`, and `tools/cli/shell-tests/**/*.actual` named `test-reports-${{ matrix.os }}-${{ matrix.jdk }}`.

Update/remove the old serialization comment and keep the disabled `gradle_test_on_branch` anchors working.

- [ ] **Step 2: Validate YAML**

Run: `python3 -c "import yaml; yaml.safe_load(open('.github/workflows/gradle_tests.yml'))"`
Expected: exit 0 (install-free parse; if PyYAML is unavailable, use another YAML parser available in the environment).

---

### Task 4: Final verification

- [ ] **Step 1: Run targeted checks**

Run: `python3 -m unittest scripts/test_shelltester.py -v`, `./gradlew :tools:vcg:compileTestKotlin spotlessCheck`, and the YAML parse.
Expected: all pass.

- [ ] **Step 2: Review diff and commit**

Run: `git diff --check && git status --short` and commit the CI/test/script changes with a conventional `ci:` message.
