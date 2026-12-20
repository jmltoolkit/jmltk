# CI robustness against SMT problems

## Why

The `Tests` workflow serializes the solver-heavy `:tools:vcg:test` run and the remaining test suite in one job per OS. On hosted Windows/macOS runners the combined work approaches the job timeout; when a solver-backed test or CLI subprocess stalls, the job is cancelled and its log is discarded, hiding which test hung.

Three concrete gaps remain after the earlier timeout work:

- `ModelRangeVcgTest` still uses JUnit's default `SAME_THREAD` timeout and a hard-coded 30 s per-callable solver budget, so a blocked solver call cannot be preempted.
- `scripts/shelltester.py` waits for each shell command without a timeout, so a hung CLI/solver process can stall the shell-test step until the job is cancelled.
- The merge-queue test job uploads no test reports or shell `.actual` diffs, making solver failures hard to diagnose.

## Goals

- Split VCG tests and the remaining tests into separate CI jobs that run in parallel, each with an independent timeout and retained diagnostics.
- Make every Z3-backed test method preemptible and route the remaining hard-coded solver budget through the shared test timeout helper.
- Bound every shell-test command with a timeout that kills the whole process tree and reports which fixture timed out.
- Upload test XML reports and shell diffs even when a job fails or is cancelled.

## Non-goals

- No change to the pinned Z3 version or installation action.
- No change to the solver implementation or default per-callable timeout.
- No change to the disabled `gradle_test_on_branch` job beyond reusing the existing setup anchors.

## Approaches considered

- **Keep one job, only harden tests/scripts** — smallest diff, but the VCG and remaining steps stay serialized and share one job timeout, so a slow SMT run still eats the budget of the rest of the suite.
- **Matrix axis inside one job** — fewer top-level jobs, but conditional steps for each suite make the workflow harder to read and still changes check names.
- **Separate `gradle_test_vcg` and `gradle_test_rest` jobs (chosen)** — both jobs share the same OS/JDK matrix and setup anchors, run in parallel, and get independent step/job timeouts and artifacts. Check names change from `gradle_test_on_merge (...)` to `gradle_test_vcg (...)` / `gradle_test_rest (...)`, so required checks must be updated if configured.

## Design

- `gradle_test_vcg` runs `./gradlew --continue :tools:vcg:test` with a 25-minute step timeout under a 30-minute job timeout.
- `gradle_test_rest` runs `./gradlew --continue --parallel test -x :tools:vcg:test` (15-minute step), assembles the CLI (5-minute step), and runs the shell tests (10-minute step), with a 35-minute job timeout; every job timeout leaves at least three minutes beyond setup plus the sum of all step timeouts, so a hung step fails normally and the upload still runs.
- Both jobs upload their Gradle test XML/HTML reports (`**/build/test-results/test/*.xml`, `**/build/reports/tests/test/`); the rest job also uploads `tools/cli/shell-tests/**/*.actual`. Uploads use `if: always()` and `if-no-files-found: ignore`.
- `ModelRangeVcgTest` uses `@Timeout(value = 600, threadMode = ThreadMode.SEPARATE_THREAD)`, `SolverTimeouts.perInstanceMillis` for must-verify callables, and 5 s for must-not-verify callables.
- `scripts/shelltester.py` supports optional `timeout: <seconds>` frontmatter (default 300 s), runs commands in a new process group/session, kills the process tree on timeout, writes partial output to `.actual`, and reports `FAILED (timeout after Ns)`.
