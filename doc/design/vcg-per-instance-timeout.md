# Per-instance VCG timeout

## Why

The Windows job of the `Tests` workflow (`gradle_test_on_merge`) hung inside `:tools:vcg:test` for
over 30 minutes and was cancelled by the 35-minute job timeout; a healthy Windows run spends about
12 minutes in that step, and a cancelled job's log is discarded, so the hanging instance is not
known. The VCG test classes carry `@Timeout(120..300)`, but JUnit's `@Timeout` defaults to
`ThreadMode.INFERRED` → `SAME_THREAD` for a sequential test class, which cannot abort a blocked
test (it only interrupts and checks after the method returns). One stuck instance therefore stalls
the Gradle test task and the whole CI job.

`tools/smt`'s `Solver` already has a per-query watchdog (default 60 s) that kills the solver
process. Two gaps remain:

- The deadline kills the process while the calling thread still writes the query and parses the
  solver's stdout synchronously, so it is not a hard wall-clock bound on the call.
- No per-instance timeout is exposed on `VcgResult`, `VcgFacade` or the CLI: `VcgResult.check`
  hard-codes `timeoutMillis = 0` (solver default) and only the LSP passes 60 s through
  `checkProgressive`.

## Goals

- Every individual VCG instance (one generated query, i.e. one callable's verification) is bounded
  by a wall-clock timeout on every platform and in every test: a hung or slow instance ends as
  `UNKNOWN` or as a named test failure, and the rest of the suite continues.
- Callers can set the per-instance budget: `VcgResult.check`, `VcgFacade`, and
  `jmltk vcg --vcg-timeout <seconds>`.
- The VCG test suite fails a hung instance alone, naming the fixture and the budget, instead of
  stalling the Gradle task.

## Non-goals and anti-goals

- Not changing the CI job/step timeouts (`gradle_tests.yml`).
- Not adding a Z3 per-`check-sat` timeout (`set-option :timeout`); one timeout per instance query.
- Not changing the cache: a timed-out run's `UNKNOWN` statuses are cached like any other `UNKNOWN`
  (the 60 s solver default already produces them today).
- Not changing generated query text; the golden snapshots stay byte-identical.
- Anti-goal: lowering the default budget so far that correct queries time out on slow CI runners.

## Constraints

- Tests run on Linux, macOS and Windows; Z3 is absent on the development machine and present on
  CI. New tests must pass without Z3, and solver-level ones must use a cross-platform process stub
  (`SolverTest` already has a "never finishes" helper).
- Existing constructors and methods keep source compatibility (default parameters).
- Spotless/ktlint and the changelog rules apply (`tools`, `tools/vcg`, `cli` areas).

## Approaches considered

- **A — tests only:** switch the VCG test classes to `@Timeout(..., threadMode = SEPARATE_THREAD)`
  and pass an explicit solver budget per fixture. Smallest diff, but a CLI or LSP run can still
  block on the synchronous solver stream read.
- **B — hard bound: Solver + VCG API + tests** (chosen): as A, plus make `Solver.run` return
  within the deadline unconditionally and thread `timeoutMillis` through `VcgResult.check`,
  `VcgFacade` and `--vcg-timeout`.
- **C — B + per-condition Z3 timeout:** also prepend `(set-option :timeout N)` per `check-sat` so
  one hard obligation returns `unknown` while the remaining conditions of the same instance still
  get verdicts. More precise reporting, but Z3's soft timeout can overshoot and it is a second,
  independent timeout to explain; deferred.

## Design

### 1. `Solver.run` enforces a wall-clock bound (`tools/smt`)

- The blocking part of a run — writing the query to the solver's stdin and parsing its stdout into
  answers — moves onto a dedicated daemon reader thread. The calling thread waits for the reader at
  most until the deadline (`timeoutMillis` when positive, otherwise the solver's
  `defaultTimeoutMillis`), then has the watchdog kill the process tree and returns the answers
  collected so far. An abandoned reader is a daemon thread and does not block the caller.
- Answers are collected thread-safely and copied into the returned `SolverAnswer`; `onForm` is still
  invoked once per top-level answer as it arrives, now from the reader thread (documented).
- Cancellation (`isCancelled`) keeps its current latency: the watchdog re-checks it on progress and
  at the deadline.
- `SolverTest`: a fake `Process` (returned by an overridden `startSmtSolver`) that prints one
  answer and then never closes stdout nor dies on `destroyForcibly` must make `run` return by the
  deadline with that partial answer. The test is annotated with
  `@Timeout(..., threadMode = SEPARATE_THREAD)` so a regression fails instead of hanging.

### 2. Per-instance timeout in the VCG API

- `VcgResult.check(solver = Solver(), timeoutMillis = 0)` (`0` = the solver's configured default)
  passes the value to `runCheck`/`solver.run`; `failedConditions` gains the same optional
  parameter. `checkProgressive` already takes it.
- `VcgFacade(..., timeoutMillis: Long = 0)`: `check(result)` passes it on; every batch helper calls
  `check`, so no other signature changes.
- CLI: `jmltk vcg --vcg-timeout <seconds>` (default: solver default, 60 s), handed to `VcgFacade`
  and documented in the option help.
- Conditions not reached by a truncated run stay `UNKNOWN` (the existing `runCheck` mapping).

### 3. Per-instance enforcement in the test suite

- The VCG test classes (`VcgTest`, `VcgSemanticsTest`, `VcgResultTest`, `VcgFacadeTest`,
  `ExprTranslatorTest`, `NormalizerTest`, `Issue114CorpusTest`) and the CLI `VcgCommandE2eTest`
  switch their `@Timeout` to `threadMode = ThreadMode.SEPARATE_THREAD`: JUnit preempts a hung
  instance, fails it with the thread's stack trace and continues with the following tests.
- The shared solver helpers (`expectAllProven`, `expectSomeFalsifiable` and the direct runs in
  `VcgResultTest`/`VcgFacadeTest`/`Issue114CorpusTest`) pass an explicit per-instance budget
  (default 60 s, overridable with `-Dvcg.solverTimeoutMillis=…`) and, when the answer list is
  shorter than the condition list, fail with a message naming the fixture, the budget and how many
  conditions were answered, instead of an `IndexOutOfBoundsException` from `SolverAnswer`.
- Stub-solver unit tests assert that `VcgResult.check(timeoutMillis = N)` and
  `VcgFacade(timeoutMillis = N)` forward `N` to `Solver.run`.

## Left to the builder

The placement of the shared test budget helper, exact failure messages, the split of commits and
the changelog bullets.
