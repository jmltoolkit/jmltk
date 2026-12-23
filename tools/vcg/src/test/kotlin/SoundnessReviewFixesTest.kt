/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.vcg

import com.github.javaparser.JavaParser
import com.github.javaparser.ParserConfiguration
import com.github.javaparser.ast.CompilationUnit
import com.github.javaparser.ast.body.MethodDeclaration
import com.github.javaparser.symbolsolver.JavaSymbolSolver
import com.github.javaparser.symbolsolver.resolution.typesolvers.CombinedTypeSolver
import com.github.javaparser.symbolsolver.resolution.typesolvers.JavaParserTypeSolver
import com.github.javaparser.symbolsolver.resolution.typesolvers.ReflectionTypeSolver
import io.github.jmltoolkit.smt.Z3
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.Timeout.ThreadMode
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.nio.file.Files

/**
 * Regression tests for the soundness defects of the `tools/vcg` review: each fixture
 * comes as a pair, `<name>Right` (a contract that holds in Java) and `<name>Wrong`
 * (one that does not). Before the fixes the engine reported PROVEN for every
 * `Wrong` method; a `Right`/`Wrong` pair that is *both* proven is a vacuous proof.
 */
@Timeout(value = 300, threadMode = ThreadMode.SEPARATE_THREAD)
class SoundnessReviewFixesTest {
    private val source = """
        class Probe {
            static class A { int v; }
            static class Integer { static final int MAX_VALUE = 5; }
            static int cnt;

            // `continue` in a for loop still runs the update (Java: 2)
            //@ ensures \result == 2;
            static int forContinueRight() { int s = 0; for (int i = 0; i < 3; i++) { if (i == 1) continue; s = s + i; } return s; }

            //@ ensures \result == 99;
            static int forContinueWrong() { int s = 0; for (int i = 0; i < 3; i++) { if (i == 1) continue; s = s + i; } return s; }

            // ... and in a foreach loop (Java: 4)
            //@ requires a != null && a.length == 3 && a[0] == 1 && a[1] == 2 && a[2] == 3;
            //@ ensures \result == 4;
            static int foreachContinueRight(int[] a) { int s = 0; for (int x : a) { if (x == 2) continue; s = s + x; } return s; }

            //@ requires a != null && a.length == 3 && a[0] == 1 && a[1] == 2 && a[2] == 3;
            //@ ensures \result == 6;
            static int foreachContinueWrong(int[] a) { int s = 0; for (int x : a) { if (x == 2) continue; s = s + x; } return s; }

            // `break` in a do-while's first iteration (Java: x > 0 gives 0)
            //@ ensures x > 0 ==> \result == 0;
            static int doBreakRight(int x) { int y = 0; do { if (x > 0) break; y = 1; } while (false); return y; }

            //@ ensures x > 0 ==> \result == 1;
            static int doBreakWrong(int x) { int y = 0; do { if (x > 0) break; y = 1; } while (false); return y; }

            // `continue` in a do-while's first iteration (Java: 1)
            //@ ensures \result == 1;
            static int doContRight() { int n = 0; int k = 0; do { k = k + 1; if (k == 1) continue; n = n + 1; } while (k < 2); return n; }

            //@ ensures \result == 2;
            static int doContWrong() { int n = 0; int k = 0; do { k = k + 1; if (k == 1) continue; n = n + 1; } while (k < 2); return n; }

            // an inner loop left by `break` runs again in the next outer iteration (Java: 2)
            //@ ensures \result == 2;
            static int nestedBreakRight() { int c = 0; for (int i = 0; i < 2; i++) { while (true) { break; } c = c + 1; } return c; }

            //@ ensures \result == 99;
            static int nestedBreakWrong() { int c = 0; for (int i = 0; i < 2; i++) { while (true) { break; } c = c + 1; } return c; }

            // a nested `break` in a pattern switch leaves the switch, not the loop (Java: 3)
            //@ ensures \result == 3;
            static int patSwitchBreakRight(A a) {
                int c = 0;
                for (int i = 0; i < 3; i++) {
                    switch (a) { case A x -> { if (true) break; c = c + 10; } }
                    c = c + 1;
                }
                return c;
            }

            //@ ensures \result == 0;
            static int patSwitchBreakWrong(A a) {
                int c = 0;
                for (int i = 0; i < 3; i++) {
                    switch (a) { case A x -> { if (true) break; c = c + 10; } }
                    c = c + 1;
                }
                return c;
            }

            // `finally` runs after `return`
            //@ ensures cnt == \old(cnt) + 1;
            static int finallyAfterReturnRight() { try { return 1; } finally { cnt = cnt + 1; } }

            //@ ensures cnt == \old(cnt);
            static int finallyAfterReturnWrong() { try { return 1; } finally { cnt = cnt + 1; } }

            // `finally` runs when no catch clause handles the exception
            //@ signals (RuntimeException e) cnt == \old(cnt) + 1;
            static void finallyUnhandledRight() { try { throw new RuntimeException(); } finally { cnt = cnt + 1; } }

            //@ signals (RuntimeException e) cnt == \old(cnt);
            static void finallyUnhandledWrong() { try { throw new RuntimeException(); } finally { cnt = cnt + 1; } }

            // a `return` in `finally` overrides the pending exception
            //@ ensures \result == 7;
            //@ signals (RuntimeException e) false;
            static int finallyReturnOverridesRight() { try { throw new RuntimeException(); } finally { return 7; } }

            //@ ensures \result == 8;
            static int finallyReturnOverridesWrong() { try { throw new RuntimeException(); } finally { return 7; } }

            // foreach iterates the array the operand denoted on entry (Java: 1)
            //@ requires a != null && b != null && a.length == 1 && b.length == 3;
            //@ ensures \result == 1;
            static int foreachReassignRight(int[] a, int[] b) { int n = 0; for (int x : a) { n = n + 1; a = b; } return n; }

            //@ requires a != null && b != null && a.length == 1 && b.length == 3;
            //@ ensures \result == 3;
            static int foreachReassignWrong(int[] a, int[] b) { int n = 0; for (int x : a) { n = n + 1; a = b; } return n; }

            // a nested class named `Integer` shadows java.lang.Integer (Java: 5)
            //@ ensures \result == 2147483647;
            static int shadowedIntegerWrong() { return Integer.MAX_VALUE; }

            // the pattern variable of a negated instanceof is bound after an early exit
            //@ requires o instanceof A && ((A) o).v == 7;
            //@ ensures \result == 7;
            static int negatedPatternRight(Object o) { if (!(o instanceof A a)) return 0; return a.v; }

            //@ requires o instanceof A && ((A) o).v == 7;
            //@ ensures \result == 8;
            static int negatedPatternWrong(Object o) { if (!(o instanceof A a)) return 0; return a.v; }

            // the index of a compound element update is evaluated once
            static int k;

            //@ assignable k;
            //@ ensures k == \old(k) + 1 && \result == k;
            static int next() { k = k + 1; return k; }

            //@ requires a != null && a.length == 3 && a[1] == 0 && a[2] == 0 && k == 0;
            //@ ensures a[1] == 1 && a[2] == 0;
            static void indexOnceRight(int[] a) { a[next()] += 1; }

            //@ requires a != null && a.length == 3 && a[1] == 0 && a[2] == 0 && k == 0;
            //@ ensures a[2] == 1;
            static void indexOnceWrong(int[] a) { a[next()] += 1; }

            // Java truncates integer division toward zero (also UNBOUNDED)
            //@ requires x == -7;
            //@ ensures \result == -3 * 10 + -1;
            static int truncDivRight(int x) { return (x / 2) * 10 + x % 2; }

            //@ requires x == -7;
            //@ ensures \result == -4 * 10 + 1;
            static int truncDivWrong(int x) { return (x / 2) * 10 + x % 2; }

            // a loop longer than the unrolling depth is reported, not dropped
            //@ ensures \result == 99;
            static int longLoopWrong() { int s = 0; for (int i = 0; i < 20; i++) { s = s + 1; } return s; }
        }
    """.trimIndent()

    private val cu: CompilationUnit by lazy {
        val dir = Files.createTempDirectory("vcg-soundness")
        val file = dir.resolve("Probe.java")
        Files.writeString(file, source)
        val parser = JavaParser(
            ParserConfiguration()
                .setProcessJml(true)
                .setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_21)
                .setSymbolResolver(
                    JavaSymbolSolver(CombinedTypeSolver(JavaParserTypeSolver(dir), ReflectionTypeSolver()))
                )
        )
        val result = parser.parse(file)
        assertTrue(result.isSuccessful, result.problems.toString())
        result.result.orElseThrow()
    }

    private val modes = listOf(VcgOptions(mode = VerificationMode.UNBOUNDED), VcgOptions())

    private fun statuses(name: String, options: VcgOptions): Map<VerificationCondition, VcgResult.Status> {
        val method = cu.findAll(MethodDeclaration::class.java).single { it.nameAsString == name }
        val result = Vcg(VcgContext.of(method), options).verify()
        assertTrue(result.conditions.isNotEmpty(), "no VCs for $name")
        val st = SolverTimeouts.checkedStatuses(result)
        return result.conditions.associateWith { st[it.id]!! }
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "forContinue", "foreachContinue", "doBreak", "doCont", "nestedBreak", "patSwitchBreak",
            "finallyAfterReturn", "finallyUnhandled", "finallyReturnOverrides", "foreachReassign",
            "negatedPattern", "indexOnce", "truncDiv",
        ]
    )
    fun rightIsProvenAndWrongIsNot(fixture: String) {
        Assumptions.assumeTrue(Z3.z3Installed(), "z3 not installed")
        for (options in modes) {
            val right = statuses("${fixture}Right", options)
            assertTrue(
                right.values.all { it == VcgResult.Status.PROVEN },
                "${fixture}Right (${options.mode}): ${right.map { "${it.key.kind}=${it.value}" }}"
            )
            val wrong = statuses("${fixture}Wrong", options)
            assertTrue(
                wrong.values.any { it == VcgResult.Status.FAILED },
                "${fixture}Wrong (${options.mode}) must not verify: ${wrong.map { "${it.key.kind}=${it.value}" }}"
            )
        }
    }

    @Test
    fun shadowedWrapperConstantIsNotReplaced() {
        // the user's `Integer.MAX_VALUE` is an (untracked) static field of another
        // class, so the correct value 5 is not provable either — but the
        // java.lang constant must not be substituted
        Assumptions.assumeTrue(Z3.z3Installed(), "z3 not installed")
        for (options in modes) {
            val st = statuses("shadowedIntegerWrong", options)
            assertTrue(
                st.values.any { it == VcgResult.Status.FAILED },
                "${options.mode}: shadowed wrapper constant must be refuted: $st"
            )
            assertTrue(
                st.values.none { it == VcgResult.Status.UNKNOWN },
                "${options.mode}: query must be well-sorted: $st"
            )
        }
    }

    @Test
    fun loopBeyondUnrollingDepthFailsTheUnwindingCheck() {
        Assumptions.assumeTrue(Z3.z3Installed(), "z3 not installed")
        for (options in modes) {
            val st = statuses("longLoopWrong", options)
            val unwinding = st.entries.single { it.key.kind == "loop-unwinding" }
            assertEquals(VcgResult.Status.FAILED, unwinding.value, "${options.mode}")
        }
    }

    @Test
    fun unwindingCheckCanBeDisabled() {
        val method = cu.findAll(MethodDeclaration::class.java).single { it.nameAsString == "longLoopWrong" }
        val result = Vcg(VcgContext.of(method), VcgOptions(checkUnwinding = false)).verify()
        assertFalse(result.conditions.any { it.kind == "loop-unwinding" })
    }

    @Test
    fun cacheKeyKeepsSemicolonsInsideLiterals() {
        val a = VcgFacade.normalize("(assert (= s \"a;b\")) ; comment\n(assert |x;1|)")
        val b = VcgFacade.normalize("(assert (= s \"a;c\")) ; other comment\n(assert |x;1|)")
        assertNotEquals(a, b, "string literal content after `;` must stay part of the key")
        assertEquals("(assert (= s \"a;b\")) (assert |x;1|)", a)
    }

    @Test
    fun unknownVerdictsAreNotCached() {
        val method = cu.findAll(MethodDeclaration::class.java).single { it.nameAsString == "forContinueRight" }
        val cache = InMemoryVcgCache()
        // a "solver" process that answers nothing: every verdict is UNKNOWN
        val unknown = object : io.github.jmltoolkit.smt.solver.Solver() {
            override fun startSmtSolver(): Process =
                ProcessBuilder(ProcessHandle.current().info().command().orElse("java"), "-version").start()
        }
        val facade = VcgFacade(solver = { unknown }, cache = cache)
        val statuses = facade.check(facade.verify(method))
        assertTrue(statuses.values.all { it == VcgResult.Status.UNKNOWN })
        assertEquals(0, cache.size, "an UNKNOWN outcome must not be cached")
    }
}
