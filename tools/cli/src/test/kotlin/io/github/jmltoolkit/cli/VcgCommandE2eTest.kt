/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.cli

import io.github.jmltoolkit.smt.Z3
import io.github.jmltoolkit.utils.terminateProcessTree
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.Timeout.ThreadMode
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * End-to-end tests for the `jmltk vcg` command: they spawn the *real* CLI as a
 * subprocess (a separate JVM running [MainKt] on the test classpath) and run it
 * against the KeY firstTouch example files shipped under
 * `src/test/resources/key/firstTouch`.
 *
 * The fixtures are the VCG-adapted KeY teaching material (05-ReverseArray,
 * 06-BinarySearch, 08-Java5, 10-SITA) that is also verified in-process in
 * `tools/vcg`; the deviations required by the harness (explicit non-null
 * `requires`, dropped `main`/Iterable machinery) are documented in the header
 * of `VcgExamples.java`. The CLI plumbing is what is asserted here: parse, VC
 * generation, parallel solving and the report format. Condition lines arrive in
 * completion order, so the assertions never depend on line order.
 */
@Timeout(value = 480, threadMode = ThreadMode.SEPARATE_THREAD)
class VcgCommandE2eTest {
    @TempDir
    lateinit var tempDir: Path

    private val isWindows: Boolean =
        System.getProperty("os.name", "").lowercase(Locale.ROOT).contains("win")

    /** Points at a KeY firstTouch fixture shipped as a test resource. */
    private fun fixture(example: String, file: String): Path {
        val rel = "key/firstTouch/$example/$file"
        val url = checkNotNull(javaClass.classLoader.getResource(rel)) { "missing test resource $rel" }
        return Path.of(url.toURI())
    }

    /** Output of one `vcg` subprocess run. */
    private class CliResult(val exitCode: Int, val output: String) {
        val lines: List<String> = output.lines()

        /** The `N conditions, M failing` summary line. */
        fun summary(): String =
            lines.lastOrNull { it.matches(Regex("\\d+ conditions, \\d+ failing")) }
                ?: throw AssertionError("no condition summary in output:\n$output")

        /** Condition lines that carry a verdict other than `ok`. */
        fun nonOkConditions(): List<String> =
            lines.filter { it.startsWith("  ") && !it.startsWith("  ok   ") }
    }

    /**
     * Runs `jmltk vcg` in a fresh JVM with the given arguments and returns its
     * exit code and the merged stdout/stderr. A watchdog [timeoutMillis] hard-
     * kills the subprocess so a hung solver cannot hang the test suite.
     */
    private fun runCli(vararg args: String, timeoutMillis: Long = 6 * 60_000L): CliResult {
        val javaHome = System.getProperty("java.home") ?: throw AssertionError("java.home not set")
        val java = Path.of(javaHome, "bin", if (isWindows) "java.exe" else "java").toString()
        val classpath = System.getProperty("java.class.path")
            ?: throw AssertionError("java.class.path not set")
        val command = listOf(
            java,
            "-cp", classpath,
            "--enable-native-access=ALL-UNNAMED",
        ) + testJvmExports + listOf(
            "io.github.jmltoolkit.cli.MainKt",
            "vcg",
        ) + args
        val process = ProcessBuilder(command)
            .redirectErrorStream(true)
            .start()
        val output = StringBuilder()
        val reader = Thread {
            process.inputStream.bufferedReader().useLines { lines ->
                lines.forEach { output.append(it).append('\n') }
            }
        }.apply {
            isDaemon = true
            start()
        }
        try {
            val finished = process.waitFor(timeoutMillis, TimeUnit.MILLISECONDS)
            if (!finished) terminateProcessTree(process)
            joinQuietly(reader)
            if (!finished) {
                throw AssertionError(
                    "vcg subprocess did not finish within ${timeoutMillis / 1000}s; " +
                    "partial output:\n$output"
                )
            }
            return CliResult(process.exitValue(), output.toString())
        } finally {
            // never leave a solver subprocess behind, even if the test thread is
            // interrupted (e.g. by the JUnit timeout)
            terminateProcessTree(process)
            joinQuietly(reader, 100)
        }
    }

    @Test
    fun binarySearchIsVerifiedThroughItsLoopInvariant() {
        assumeTrue(Z3.z3Installed(), "z3 not installed")
        // KeY firstTouch 06-BinarySearch: every generated condition (null-checks,
        // array bounds, loop-invariant init/preservation, variant, postcondition)
        // solves to `ok` in unbounded invariant mode (mirroring the shell fixture);
        // the CLI exits 0 and reports 19 conditions.
        val res = runCli(
            fixture("06-BinarySearch", "BinarySearch.java").toString(),
            "--unbounded", "--loop-invariant",
        )
        assertEquals(0, res.exitCode, res.output)
        assertEquals("19 conditions, 0 failing", res.summary(), res.output)
        assertTrue(res.nonOkConditions().isEmpty(), "unexpected verdicts:\n${res.output}")
    }

    @Test
    fun sita3CommonEntryAndSwapAreVerified() {
        assumeTrue(Z3.z3Installed(), "z3 not installed")
        // KeY firstTouch 10-SITA: commonEntry (break loop) and swap prove through
        // their invariants. The rearranging driver is generated and checked too,
        // but its contract (`a1.length == a2.length`) is too weak for the default
        // runtime-check policy, so its conditions legitimately fail — the
        // in-process suite likewise only asserts commonEntry/swap. Exclude it from
        // the report to keep this e2e focused on the verified part.
        val res = runCli(
            fixture("10-SITA", "SITA3.java").toString(),
            "--unbounded", "--vcg-exclude", "KeySITA3#rearrange()*",
        )
        assertEquals(0, res.exitCode, res.output)
        // 19 = 8 commonEntry conditions + 11 swap conditions (the two direct
        // array stores are additionally covered by swap's assignable frame; one
        // spec case yields two assignable obligations)
        assertEquals("19 conditions, 0 failing", res.summary(), res.output)
        assertTrue(res.nonOkConditions().isEmpty(), "unexpected verdicts:\n${res.output}")
    }

    @Test
    fun java5SumIsVerifiedInUnboundedMode() {
        assumeTrue(Z3.z3Installed(), "z3 not installed")
        // KeY firstTouch 08-Java5: the JML `\sum` quantifier is modeled as a
        // recursive SMT summation (`jmlSum`); in UNBOUNDED mode every generated
        // condition solves to `ok` — runtime checks, loop-invariant
        // init/preservation and variant, and the `\sum` postcondition. The CLI
        // exits 0 and reports 9 conditions.
        val res = runCli(
            fixture("08-Java5", "For.java").toString(),
            "--unbounded", "--loop-invariant",
        )
        assertEquals(0, res.exitCode, res.output)
        assertEquals("9 conditions, 0 failing", res.summary(), res.output)
        assertTrue(res.nonOkConditions().isEmpty(), "unexpected verdicts:\n${res.output}")
    }

    @Test
    fun java5SumIsNotVacuouslyProvenInBoundedMode() {
        assumeTrue(Z3.z3Installed(), "z3 not installed")
        // The same example in BOUNDED mode. The `jmlSum` step axiom is guarded
        // (`lo <= hi`), so the query is *not* inconsistent any more and the
        // symbolic-prefix unfolding of the recursive sum is a documented solver
        // limitation: the preserved/variant and `\sum` postcondition conditions
        // come back UNKNOWN (`????`). Pre-fix the unguarded step axiom forced every
        // array element to zero, made each query unsat, and reported all of them
        // vacuously `ok`. Pin the honest verdicts: all 9 conditions are generated,
        // none is *falsified* (FAIL), and the sum conditions are not PROVEN.
        val res = runCli(
            fixture("08-Java5", "For.java").toString(),
            "--loop-invariant",
        )
        assertEquals(0, res.exitCode, res.output)
        assertEquals("9 conditions, 0 failing", res.summary(), res.output)
        assertTrue(
            res.nonOkConditions().none { it.trimStart().startsWith("FAIL") },
            "the BOUNDED limitation must not turn into a falsified condition:\n${res.output}"
        )
        assertTrue(
            res.nonOkConditions().any { it.contains("#postcondition-") },
            "the \\sum postconditions must not be reported proven in BOUNDED mode:\n${res.output}"
        )
    }

    @Test
    fun boundedUnknownFailsOnlyWithFailOnUnknown() {
        assumeTrue(Z3.z3Installed(), "z3 not installed")
        // BOUNDED 08-Java5 has UNKNOWN conditions: by default the run stays
        // successful, while --fail-on-unknown turns them into a nonzero exit.
        val default = runCli(
            fixture("08-Java5", "For.java").toString(),
            "--loop-invariant",
        )
        assertEquals(0, default.exitCode, default.output)
        assertTrue(default.nonOkConditions().isNotEmpty(), default.output)

        val strict = runCli(
            fixture("08-Java5", "For.java").toString(),
            "--loop-invariant", "--fail-on-unknown",
        )
        assertTrue(strict.exitCode != 0, "expected nonzero exit with --fail-on-unknown:\n${strict.output}")
        assertEquals("9 conditions, 0 failing", strict.summary(), strict.output)
        assertTrue(strict.output.contains("unknown condition"), strict.output)
    }

    @Test
    fun reverseArrayGeneratesAndReportsBothMethods() {
        assumeTrue(Z3.z3Installed(), "z3 not installed")
        // KeY firstTouch 05-ReverseArray: both methods verify (the shell fixture
        // vcg/reverse.txt pins every verdict). The e2e asserts the CLI plumbing:
        // the KeY example is parsed, conditions for *both* methods are generated
        // and reported, and the run exits 0. A slow solver may leave a verdict
        // UNKNOWN, so this test only rules out counterexamples.
        val res = runCli(
            fixture("05-ReverseArray", "ReverseArray.java").toString(),
            "--unbounded", "--loop-invariant",
        )
        assertEquals(0, res.exitCode, res.output)
        // 30 = all conditions of both contracts (generation-pinned by the goldens):
        // reverse's two direct stores add two assignable obligations (one spec case)
        assertEquals(30, res.summary().substringBefore(" conditions").toInt(), res.output)
        // both VCG-adapted methods are targeted and reported
        assertTrue(res.lines.any { it.contains("KeyReverseArray#reverse(") }, res.output)
        assertTrue(res.lines.any { it.contains("KeyReverseArray#reverse2(") }, res.output)
        // the contracts are correct (KeY proves them): no condition has a
        // counterexample. reverse2's store index is in bounds because an
        // `assignable b[*]` loop keeps `b.length`.
        assertTrue(res.lines.none { it.trimStart().startsWith("FAIL") }, res.output)
    }

    @Test
    fun nonPositiveNumericOptionsAreRejectedBeforeVerification() {
        val fixture = fixture("10-SITA", "SITA3.java").toString()
        for ((option, value) in listOf(
            "--loop-unroll" to "0",
            "--loop-unroll" to "-1",
            "--vcg-timeout" to "0",
            "--vcg-timeout" to "-3",
        )) {
            val res = runCli(fixture, option, value, timeoutMillis = 60_000L)
            assertTrue(res.exitCode != 0, "$option $value was accepted:\n${res.output}")
            assertTrue(res.output.contains(option), "missing diagnostic for $option $value:\n${res.output}")
            assertTrue(
                !res.output.contains("conditions,") && !res.output.contains("  ok   "),
                "$option $value produced a verification result:\n${res.output}"
            )
        }
    }

    @Test
    fun failingConditionExitsNonzero() {
        assumeTrue(Z3.z3Installed(), "z3 not installed")
        val file = tempDir.resolve("FailingContract.java")
        java.nio.file.Files.writeString(
            file,
            """
            class FailingContract {
                /*@ requires true; @*/
                /*@ ensures \result > 0; @*/
                int value() { return -1; }
            }
            """.trimIndent()
        )
        val res = runCli(file.toString())
        assertTrue(res.exitCode != 0, "expected nonzero exit code, output:\n${res.output}")
        assertTrue(res.lines.any { it.trimStart().startsWith("FAIL") }, res.output)
        assertTrue(res.lines.any { it.contains("failing") }, res.output)
    }

    @Test
    fun vcgTimeoutOptionIsAcceptedAndKeepsTheResult() {
        assumeTrue(Z3.z3Installed(), "z3 not installed")
        // the explicit per-callable budget (60 s, the default) is accepted and does
        // not change the verdicts of a fixture that solves well within it
        val res = runCli(
            fixture("06-BinarySearch", "BinarySearch.java").toString(),
            "--unbounded", "--loop-invariant",
            "--vcg-timeout", "60",
        )
        assertEquals(0, res.exitCode, res.output)
        assertEquals("19 conditions, 0 failing", res.summary(), res.output)
        assertTrue(res.nonOkConditions().isEmpty(), "unexpected verdicts:\n${res.output}")
    }
}
