# Per-instance VCG timeout — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Bound every individual VCG instance (one generated query) by a wall-clock timeout on every platform, expose the per-instance budget on `VcgResult`/`VcgFacade`/the CLI, and enforce it per test instance in the VCG test suite.

**Architecture:** `Solver.run` moves the blocking write/parse of a solver run onto a daemon reader thread and makes the caller wait at most until the deadline, so a process that does not die or close its streams cannot block the call. `timeoutMillis` is threaded through `VcgResult.check`/`failedConditions` and `VcgFacade` (0 = solver default 60 s) and exposed as `jmltk vcg --vcg-timeout`. VCG test classes switch `@Timeout` to `ThreadMode.SEPARATE_THREAD` and use one shared helper that passes a per-instance budget and reports truncated answer streams with the fixture name, budget and answered count.

**Tech Stack:** Kotlin/JVM 21, Gradle, JUnit 5 (Jupiter), Z3 4.15.4 (present on CI, optional locally).

**Spec:** `doc/design/vcg-per-instance-timeout.md` (on this branch).

## Global Constraints

- Goldens (`tools/vcg/src/test/resources/golden/*.smt2`) must stay byte-identical: no generated query text changes.
- CI timeouts (`gradle_tests.yml`) are not changed.
- New tests must pass on Linux, macOS and Windows, with and without Z3 on `PATH`.
- Existing public constructors/methods stay source-compatible (new parameters get defaults).
- Spotless/ktlint: `./gradlew spotlessApply` / `spotlessCheck`. Changelog bullets: one physical line each, in `doc/jmltk-changelog.md` `Unreleased`, under the `* Area tools` / `* Area tools/vcg` / `* Area cli` sub-lists, `(feature branch weigl/vcg-timeouts, pre-merge <hash>)`.
- Never push until the local suite is green; branch `weigl/vcg-timeouts` is based on `origin/main`.

## Review Focus

- A solver process that ignores `destroyForcibly` and keeps stdout open: `Solver.run` must still return at the deadline (Task 1 test).
- A timed-out stream cut mid-form: the partial parse must not surface as a failure; unreached conditions map to `UNKNOWN` (Task 2 test).
- `timeoutMillis = 0` must keep meaning "the solver's configured default", not "no timeout" (Task 2 test forwards 0; `Solver.run` resolves 0 to `defaultTimeoutMillis`).
- A memoized `VcgResult` ignores a later different timeout (existing memoization test; KDoc must say so).
- Cancellation (`isCancelled = true`) must still return promptly even when the reader is blocked (existing `SolverTest.cancellationDestroysTheSolverProcess` re-run under the new reader thread).

---

### Task 1: `Solver.run` is a hard wall-clock bound (`tools/smt`)

**Files:**
- Modify: `tools/smt/src/main/kotlin/io/github/jmltoolkit/smt/solver/Solver.kt`
- Test: `tools/smt/src/test/kotlin/SolverTest.kt`

**Interfaces:**
- Consumes: existing `SolverWatchdog` (`Watchdog`), `killTree(process)`, `SolverAnswer(answers)`.
- Produces: unchanged public signatures — `open fun run(query: AppendableTo, onForm: ((SExpr) -> Unit)?, isCancelled: () -> Boolean, timeoutMillis: Long): SolverAnswer`. New contract: `run` returns no later than the deadline (`timeoutMillis` when positive, else `defaultTimeoutMillis`) unless that value is 0; `onForm` is invoked on the daemon reader thread.

- [ ] **Step 1: Write the failing test** in `SolverTest.kt`

A private `StubProcess : java.lang.Process()` whose `getInputStream()` is an `InputStream` whose `read()` blocks forever ignoring interrupts (`try { Thread.sleep(60_000) } catch (e: InterruptedException) {}` in a loop returning 0), `getOutputStream()` a fresh `ByteArrayOutputStream()`, `getErrorStream()` an empty `InputStream`, `exitValue()` throwing `IllegalThreadStateException`, `waitFor()` blocking (`Thread.sleep(60_000)`), `destroy()`/`destroyForcibly()` returning `this` without effect, `isAlive()` returning `true`.

```kotlin
@Test
fun deadlineBoundsRunEvenWhenTheStreamNeverCloses() {
    val solver = object : Solver() {
        override fun startSmtSolver(): Process = StubProcess()
    }
    var answer: SolverAnswer? = null
    val started = System.nanoTime()
    val worker = Thread {
        answer = solver.run(
            { writer: java.io.PrintWriter -> writer.println("(check-sat)") },
            onForm = null,
            isCancelled = { false },
            timeoutMillis = 300L,
        )
    }
    worker.isDaemon = true
    worker.start()
    worker.join(5_000)
    val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)
    assertFalse(worker.isAlive, "run() did not return by its deadline (${elapsedMs}ms)")
    assertTrue(elapsedMs >= 200, "timed out run must not return before the deadline (${elapsedMs}ms)")
    assertTrue(answer!!.toString().isBlank(), "no answer should be read from a timed-out run")
}
```

Also add a second test `zeroTimeoutUsesTheConfiguredDefault`: `Solver(300L)` (default 300 ms) on the same `StubProcess` with `timeoutMillis = 0L` returns within 5 s on a daemon worker thread and not before ~200 ms, pinning that `0` means "use the solver default", not "no deadline".

- [ ] **Step 2: Run the tests to verify they fail**

Run: `./gradlew :tools:smt:test --tests "SolverTest"`
Expected: FAIL — `worker.isAlive` is true after the 5 s join in `deadlineBoundsRunEvenWhenTheStreamNeverCloses` (the current implementation reads on the calling thread and blocks forever in `read()`).

- [ ] **Step 3: Implement the daemon reader in `Solver.run`**

Replace the body of `run(query, onForm, isCancelled, timeoutMillis)` with:
- `val deadlineMillis = if (timeoutMillis > 0) timeoutMillis else defaultTimeoutMillis`; start `Watchdog(p, isCancelled, deadlineMillis)` as today.
- `val answers = ArrayList<SExpr>(1024)`, `val lock = Any()`, `val failure = AtomicReference<Throwable?>(null)`.
- `val reader = Thread({ ... }, "smt-solver-reader")` with `isDaemon = true`: inside, `val out = PrintWriter(p.outputStream); query.appendTo(out); out.close()`, then the existing parse loop (`SExprParser.parse(PushbackReader(InputStreamReader(p.inputStream)))`), adding each parsed form under `synchronized(lock) { answers.add(sexpr) }`, calling `onForm?.invoke(sexpr)` and `watchdog.onProgress()`; the loop's error handling stays (`if (watchdog.triggered.get() || isCancelled()) null else throw e`); the outer `catch (t: Throwable)` stores into `failure` unless `watchdog.triggered.get() || isCancelled()`.
- Caller: start the reader; in `try`: `if (deadlineMillis > 0) reader.join(deadlineMillis) else reader.join()`; record `val timedOut = reader.isAlive`; if `timedOut` call `killTree(p)` and `reader.join(200)`; `finally { watchdog.shutdown(); killTree(p) }`.
- After the join: if `!timedOut && !watchdog.triggered.get() && !isCancelled()`, rethrow `failure.get()` (an `IOException` as is, any other `Throwable` wrapped in `RuntimeException`).
- Return `SolverAnswer(synchronized(lock) { answers.toList() })`.
- Update the KDoc: `run` is bounded by a wall-clock deadline on the calling thread; `onForm` is invoked on the reader thread; a timed-out run returns the answers parsed so far.

- [ ] **Step 4: Run the Solver tests**

Run: `./gradlew :tools:smt:test --tests "SolverTest"`
Expected: PASS (the new test plus `startZ3Mini`, `cancellationDestroysTheSolverProcess`, `timeoutKillsExactlyAtTheDeadline` when Z3 is on `PATH`).

- [ ] **Step 5: Commit**

```bash
git add tools/smt/src/main/kotlin/io/github/jmltoolkit/smt/solver/Solver.kt tools/smt/src/test/kotlin/SolverTest.kt
git commit -m "fix(smt): enforce the solver deadline as a wall-clock bound"
```

### Task 2: Per-instance timeout on `VcgResult` and `VcgFacade` (`tools/vcg`)

**Files:**
- Modify: `tools/vcg/src/main/kotlin/io/github/jmltoolkit/vcg/VcgResult.kt`
- Modify: `tools/vcg/src/main/kotlin/io/github/jmltoolkit/vcg/VcgFacade.kt`
- Test: new `tools/vcg/src/test/kotlin/PerInstanceTimeoutTest.kt`

**Interfaces:**
- Consumes: `Solver.run(query, onForm, isCancelled, timeoutMillis)` (Task 1 contract), `VcgResult.runCheck`.
- Produces:
  - `VcgResult.check(solver: Solver = Solver(), timeoutMillis: Long = 0): Map<String, Status>`
  - `VcgResult.failedConditions(solver: Solver = Solver(), timeoutMillis: Long = 0): List<VerificationCondition>`
  - `VcgFacade(options, pool, solver, cache, val timeoutMillis: Long = 0)`; `VcgFacade.check(result)` forwards `timeoutMillis`.

- [ ] **Step 1: Write the failing test** in `tools/vcg/src/test/kotlin/PerInstanceTimeoutTest.kt`

A `CapturingSolver(private val answers: List<SExpr>) : Solver()` overriding `run(query, onForm, isCancelled, timeoutMillis)` to append `timeoutMillis` to `captured: MutableList<Long>`, invoke `onForm` for each answer and return `SolverAnswer(answers)`. A helper `result(kinds: List<String>) = VcgResult(SmtQuery(), kinds.mapIndexed { i, k -> VerificationCondition("t#m()#$k-$i@1:1", k, SmtTermFactory.makeTrue(), null, k) })` (package `io.github.jmltoolkit.vcg`, imports `io.github.jmltoolkit.smt.SmtQuery`, `io.github.jmltoolkit.smt.model.SExpr`, `io.github.jmltoolkit.smt.solver.Solver`, `SolverAnswer`, `AppendableTo`, and `com.github.javaparser.ast.expr` is not needed).

- `check forwards the per-instance timeout`: `val solver = CapturingSolver(listOf(SExprParser.parse("unsat")!!))`; `result(listOf("assert")).check(solver, timeoutMillis = 1234L)`; `assertEquals(listOf(1234L), solver.captured)`; a fresh solver with `check(solver2)` (no timeout argument) yields `listOf(0L)`.
- `failedConditions forwards the per-instance timeout`: `result(listOf("assert")).failedConditions(solver, timeoutMillis = 99L)`; `assertEquals(listOf(99L), solver.captured)`.
- `VcgFacade forwards its per-instance timeout`: `val facade = VcgFacade(solver = { solver }, timeoutMillis = 4321L)`; `facade.check(result(listOf("assert")))`; `assertEquals(listOf(4321L), solver.captured)`. A default `VcgFacade(solver = { solver2 })` forwards `0L`.
- `a truncated answer stream maps unreached conditions to UNKNOWN`: `CapturingSolver(listOf(SExprParser.parse("unsat")!!))` on `result(listOf("a", "b", "c"))`; `val statuses = res.check(solver, 1000L)`; assert `statuses[res.conditions[0].id] == PROVEN` and `statuses[res.conditions[1].id] == UNKNOWN` and same for `[2]`.
- `a memoized result ignores a later timeout`: after the `check(solver, 1234L)` call above, call `res.check(otherSolver, 999L)` on the same `VcgResult`; assert `otherSolver.captured` is empty (memoized result returned) and the map equals the first one.

- [ ] **Step 2: Run the test to verify it fails**

Run: `./gradlew :tools:vcg:test --tests "io.github.jmltoolkit.vcg.PerInstanceTimeoutTest"`
Expected: FAIL to compile — `check`/`failedConditions` have no `timeoutMillis` parameter and `VcgFacade` has no `timeoutMillis`.

- [ ] **Step 3: Implement**

- `VcgResult.kt`: `fun check(solver: Solver = Solver(), timeoutMillis: Long = 0): Map<String, Status>` — memoized path unchanged; on a miss call `runCheck(solver, onCondition = null, isCancelled = { false }, timeoutMillis = timeoutMillis).also { checked = it }`. KDoc: `timeoutMillis` is the per-instance solver budget in milliseconds (`0` = the solver's `defaultTimeoutMillis`, 60 s); a memoized result is returned without re-running the solver regardless of `timeoutMillis`.
- `VcgResult.failedConditions(solver: Solver = Solver(), timeoutMillis: Long = 0)` calls `check(solver, timeoutMillis)`.
- `VcgFacade.kt`: add `val timeoutMillis: Long = 0` as the last constructor parameter with KDoc (`per-instance solver budget in milliseconds applied to every callable query; 0 = the solver's default`); in `check(result)` call `result.check(solver(), timeoutMillis)`.

- [ ] **Step 4: Run the new test and the existing VcgResult/VcgFacade tests**

Run: `./gradlew :tools:vcg:test --tests "io.github.jmltoolkit.vcg.PerInstanceTimeoutTest" --tests "io.github.jmltoolkit.vcg.VcgResultTest" --tests "io.github.jmltoolkit.vcg.VcgFacadeTest"`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add tools/vcg/src/main/kotlin/io/github/jmltoolkit/vcg/VcgResult.kt tools/vcg/src/main/kotlin/io/github/jmltoolkit/vcg/VcgFacade.kt tools/vcg/src/test/kotlin/PerInstanceTimeoutTest.kt
git commit -m "feat(vcg): per-instance solver timeout on VcgResult and VcgFacade"
```

### Task 3: CLI `jmltk vcg --vcg-timeout <seconds>` (`tools/cli`)

**Files:**
- Modify: `tools/cli/src/main/kotlin/io/github/jmltoolkit/cli/VcgCommand.kt`
- Test: `tools/cli/src/test/kotlin/io/github/jmltoolkit/cli/VcgCommandE2eTest.kt`

**Interfaces:**
- Consumes: `VcgFacade(..., timeoutMillis = ...)` (Task 2).
- Produces: CLI option `--vcg-timeout` (integer seconds, default 60), wired as `timeoutMillis = vcgTimeout * 1000L`.

- [ ] **Step 1: Write the failing test** in `VcgCommandE2eTest.kt`

```kotlin
@Test
fun vcgTimeoutOptionIsAcceptedAndKeepsTheResult() {
    assumeTrue(Z3.z3Installed(), "z3 not installed")
    val res = runCli(
        fixture("06-BinarySearch", "BinarySearch.java").toString(),
        "--vcg-timeout", "60",
    )
    assertEquals(0, res.exitCode, res.output)
    assertEquals("20 conditions, 0 failing", res.summary())
}
```

- [ ] **Step 2: Run the test to verify it fails**

Run: `./gradlew :tools:cli:test --tests "io.github.jmltoolkit.cli.VcgCommandE2eTest.vcgTimeoutOptionIsAcceptedAndKeepsTheResult"`
Expected: FAIL — unknown option `--vcg-timeout` (non-zero exit code, no summary).

- [ ] **Step 3: Implement the option**

In `VcgCommand.kt`, next to the other `by option(...)` properties:

```kotlin
private val vcgTimeout by option(
    "--vcg-timeout",
    help = "per-callable solver timeout in seconds (default: 60)",
).int().default(60)
```

Pass it when constructing the facade: `VcgFacade(options = vcgOptions(), pool = ForkJoinPool.commonPool(), cache = cache, timeoutMillis = vcgTimeout * 1000L)`.

- [ ] **Step 4: Run the test**

Run: `./gradlew :tools:cli:test --tests "io.github.jmltoolkit.cli.VcgCommandE2eTest"`
Expected: PASS (with Z3 on `PATH`; without Z3 the new test is skipped).

- [ ] **Step 5: Commit**

```bash
git add tools/cli/src/main/kotlin/io/github/jmltoolkit/cli/VcgCommand.kt tools/cli/src/test/kotlin/io/github/jmltoolkit/cli/VcgCommandE2eTest.kt
git commit -m "feat(cli): jmltk vcg --vcg-timeout"
```

### Task 4: Per-instance enforcement in the test suite

**Files:**
- Create: `tools/vcg/src/test/kotlin/SolverTimeouts.kt`
- Modify: `tools/vcg/src/test/kotlin/VcgTest.kt`, `VcgSemanticsTest.kt`, `VcgResultTest.kt`, `VcgFacadeTest.kt`, `ExprTranslatorTest.kt`, `NormalizerTest.kt`, `Issue114CorpusTest.kt`
- Modify: `tools/cli/src/test/kotlin/io/github/jmltoolkit/cli/VcgCommandE2eTest.kt`

**Interfaces:**
- Produces (test sources, package `io.github.jmltoolkit.vcg`):
  - `internal object SolverTimeouts { const val PROPERTY = "vcg.solverTimeoutMillis"; const val DEFAULT_MILLIS = 60_000L; val perInstanceMillis: Long; fun solver(): Solver; fun runQuery(result: VcgResult, solver: Solver = solver()): SolverAnswer }`
- Consumes (in `PerInstanceTimeoutTest`): `result(kinds)` helper and `CapturingSolver` from Task 2.

- [ ] **Step 1: Add `SolverTimeouts` and switch the `@Timeout` annotations**

Create `SolverTimeouts.kt`:

```kotlin
internal object SolverTimeouts {
    const val PROPERTY = "vcg.solverTimeoutMillis"
    const val DEFAULT_MILLIS = 60_000L
    val perInstanceMillis: Long
        get() = System.getProperty(PROPERTY)?.toLongOrNull()?.takeIf { it > 0 } ?: DEFAULT_MILLIS

    fun solver(): Solver = Solver(perInstanceMillis)

    /** Runs [result.query] with the per-instance budget; fails naming the fixture,
     *  the budget and the answered/condition counts when the stream is truncated.
     *  [solver] is injectable so the truncation failure can be tested with a stub. */
    fun runQuery(result: VcgResult, solver: Solver = solver()): SolverAnswer {
        val timeout = perInstanceMillis
        val answered = java.util.concurrent.atomic.AtomicInteger()
        val started = System.nanoTime()
        val answer = solver.run(
            result.query, onForm = { answered.incrementAndGet() }, isCancelled = { false }, timeoutMillis = timeout
        )
        val elapsed = (System.nanoTime() - started) / 1_000_000
        if (answered.get() < result.conditions.size) {
            val label = result.conditions.firstOrNull()?.id?.substringBeforeLast('#') ?: "?"
            throw AssertionError(
                "VCG instance `$label`: solver returned ${answered.get()} of ${result.conditions.size} answers " +
                    "within $timeout ms (elapsed $elapsed ms); raise -D$PROPERTY=... if it needs more time"
            )
        }
        return answer
    }
}
```

Add to `PerInstanceTimeoutTest` a deterministic test `truncated stream names the fixture, budget and counts`: `SolverTimeouts.runQuery(result(listOf("a", "b", "c")), CapturingSolver(listOf(SExprParser.parse("unsat")!!)))` throws `AssertionError` whose message contains `"VCG instance \`t#m()\`"`, `"1 of 3"`, and `"vcg.solverTimeoutMillis"`.

Change every class-level `@Timeout` to `threadMode = ThreadMode.SEPARATE_THREAD` (import `org.junit.jupiter.api.Timeout.ThreadMode`):
`VcgTest` 120, `VcgSemanticsTest` 180, `VcgResultTest` 180, `VcgFacadeTest` 180, `ExprTranslatorTest` 120, `NormalizerTest` 120, `Issue114CorpusTest` 300, `VcgCommandE2eTest` 300.

- [ ] **Step 2: Route the shared solver runs through `SolverTimeouts`**

- `VcgTest.expectAllProven` / `expectSomeFalsifiable` and `VcgSemanticsTest.expectAllProven` / `expectSomeFalsifiable`: replace `Solver().run(result.query)` with `SolverTimeouts.runQuery(result)`.
- `Issue114CorpusTest`: replace both `Solver().run(result.query)` with `SolverTimeouts.runQuery(result)`.
- Direct `check()` / `failedConditions()` calls in `VcgResultTest`, `VcgFacadeTest`, `VcgSemanticsTest`, `VcgTest` that run against Z3: pass `timeoutMillis = SolverTimeouts.perInstanceMillis` (keep stub-solver calls unchanged).

- [ ] **Step 3: Verify without Z3 and with Z3**

Run: `./gradlew :tools:vcg:test --tests "io.github.jmltoolkit.vcg.PerInstanceTimeoutTest" --tests "io.github.jmltoolkit.vcg.VcgGoldenQueriesTest"` (generation-only and stub tests, no Z3 needed) — PASS, no golden drift.
Run with Z3 4.15.4 on `PATH`: `./gradlew :tools:smt:test :tools:vcg:test :tools:cli:test` — PASS.

- [ ] **Step 4: Commit**

```bash
git add tools/vcg/src/test/kotlin/SolverTimeouts.kt tools/vcg/src/test/kotlin/VcgTest.kt tools/vcg/src/test/kotlin/VcgSemanticsTest.kt tools/vcg/src/test/kotlin/VcgResultTest.kt tools/vcg/src/test/kotlin/VcgFacadeTest.kt tools/vcg/src/test/kotlin/ExprTranslatorTest.kt tools/vcg/src/test/kotlin/NormalizerTest.kt tools/vcg/src/test/kotlin/Issue114CorpusTest.kt tools/cli/src/test/kotlin/io/github/jmltoolkit/cli/VcgCommandE2eTest.kt
git commit -m "test(vcg): enforce per-instance solver timeouts in the test suite"
```

### Task 5: Changelog and full verification

**Files:**
- Modify: `doc/jmltk-changelog.md`

- [ ] **Step 1: Add changelog bullets** (single physical lines; prepend to the matching `Unreleased` sub-lists; cite the Task 1-4 commits as pre-merge hashes of `weigl/vcg-timeouts`)
  - `* Area tools`: `[Fixed] tools/smt: Solver.run enforces its deadline as a wall-clock bound — the query write and answer parse run on a daemon reader thread and the caller returns the answers collected so far when the deadline (or cancellation) fires, even if a solver process neither exits nor closes its streams (feature branch weigl/vcg-timeouts, pre-merge <hash>).`
  - `* Area tools/vcg`: `[Added] tools/vcg: per-instance solver timeout — VcgResult.check/failedConditions take timeoutMillis (0 = the solver's 60 s default) and VcgFacade forwards a per-facade budget to every callable's query; the VCG test classes run each test instance in a preemptively timed thread (JUnit ThreadMode.SEPARATE_THREAD) with a per-fixture solver budget (60 s, overridable with -Dvcg.solverTimeoutMillis=…) that fails naming the fixture, budget and answered/condition counts when the solver stream is truncated (feature branch weigl/vcg-timeouts, pre-merge <hash>).`
  - `* Area cli`: `[Added] cli: jmltk vcg --vcg-timeout <seconds> sets the per-callable solver timeout (default 60) (feature branch weigl/vcg-timeouts, pre-merge <hash>).`

- [ ] **Step 2: Full verification**

Run: `./gradlew :tools:smt:test :tools:vcg:test :tools:cli:test spotlessCheck` with Z3 4.15.4 on `PATH`
Expected: BUILD SUCCESSFUL, goldens unchanged (`git diff --stat origin/main -- tools/vcg/src/test/resources/golden` empty).

- [ ] **Step 3: Commit**

```bash
git add doc/jmltk-changelog.md
git commit -m "docs(changelog): record the per-instance VCG timeout"
```
