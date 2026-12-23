/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.vcg

import com.github.javaparser.JavaParser
import com.github.javaparser.ParserConfiguration
import com.github.javaparser.ast.CompilationUnit
import com.github.javaparser.ast.body.CallableDeclaration
import com.github.javaparser.ast.body.ConstructorDeclaration
import com.github.javaparser.ast.body.MethodDeclaration
import com.github.javaparser.symbolsolver.JavaSymbolSolver
import com.github.javaparser.symbolsolver.resolution.typesolvers.CombinedTypeSolver
import com.github.javaparser.symbolsolver.resolution.typesolvers.JavaParserTypeSolver
import com.github.javaparser.symbolsolver.resolution.typesolvers.ReflectionTypeSolver
import io.github.jmltoolkit.smt.Z3
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import java.nio.file.Files
import java.nio.file.Path

/**
 * Regression tests for the `doc/design/tools-review/vcg-impl.md` plan. Every
 * falsifiable fixture asserts a real `FAILED` verdict (never merely `!= PROVEN`),
 * and solver-backed helpers fail on leaked `(error …)` responses.
 */
@Timeout(240)
class PlanReviewVcgTest {
    private val u = VcgOptions(mode = VerificationMode.UNBOUNDED)
    private val b = VcgOptions(mode = VerificationMode.BOUNDED)

    private fun parseSource(source: String, fileName: String = "PlanFixtures.java"): CompilationUnit {
        val dir = Files.createTempDirectory("vcg-plan")
        val file = dir.resolve(fileName)
        Files.writeString(file, source)
        val parser = JavaParser(
            ParserConfiguration()
                .setProcessJml(true)
                .setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_21)
                .setSymbolResolver(
                    JavaSymbolSolver(
                        CombinedTypeSolver(JavaParserTypeSolver(dir), ReflectionTypeSolver())
                    )
                )
        )
        val result = parser.parse(file)
        assertTrue(result.isSuccessful, "$fileName: ${result.problems}")
        return result.result.orElseThrow()
    }

    private fun callable(cu: CompilationUnit, name: String): CallableDeclaration<*> {
        val methods = cu.findAll(MethodDeclaration::class.java).filter { it.nameAsString == name }
        val ctors = cu.findAll(ConstructorDeclaration::class.java).filter { it.nameAsString == name }
        val found = methods + ctors
        assertEquals(1, found.size, "expected exactly one callable $name")
        return found.single()
    }

    private fun verify(cu: CompilationUnit, name: String, options: VcgOptions = u): VcgResult {
        val res = Vcg(VcgContext.of(callable(cu, name)), options).verify()
        assertTrue(res.conditions.isNotEmpty(), "no VCs generated for $name")
        return res
    }

    private fun statuses(result: VcgResult, options: VcgOptions = u): Map<String, VcgResult.Status> {
        Assumptions.assumeTrue(Z3.z3Installed(), "z3 not installed")
        val timeout = SolverTimeouts.perInstanceMillis
        val map = result.check(timeoutMillis = timeout)
        val label = result.conditions.firstOrNull()?.id ?: "?"
        assertTrue(
            map.size == result.conditions.size,
            "missing verdicts for $label: $map"
        )
        return map
    }

    private fun assertAllProven(result: VcgResult, label: String, options: VcgOptions = u) {
        val st = statuses(result, options)
        assertEquals(
            emptySet<VcgResult.Status>(),
            st.values.filter { it != VcgResult.Status.PROVEN }.toSet(),
            "$label must be PROVEN: ${describeVerdicts(result, st)}"
        )
    }

    private fun assertHasFailed(result: VcgResult, label: String, options: VcgOptions = u) {
        val st = statuses(result, options)
        assertTrue(
            st.values.any { it == VcgResult.Status.FAILED },
            "$label must contain a FAILED condition: ${describeVerdicts(result, st)}"
        )
    }

    private fun describeVerdicts(result: VcgResult, st: Map<String, VcgResult.Status>): String =
        result.conditions.joinToString(", ") { "${it.kind}:${it.description}=${st[it.id]}" }

    //region Task 1: empty-requires spec cases and default frames

    private val task1Source = """
        class SpecAndFrame {
            int f;
            int g;

            //@ requires x > 100;
            //@ ensures true;
            //@ also
            //@ ensures true;
            void emptyRequiresRight(int x) { }

            //@ requires x > 100;
            //@ ensures true;
            //@ also
            //@ ensures x > 100;
            void emptyRequiresWrong(int x) { }

            //@ requires x == 1;
            //@ assignable this.f;
            //@ ensures true;
            //@ also
            //@ requires x == 2;
            //@ assignable this.f;
            //@ ensures true;
            void explicitFrames(int x) { this.f = 1; }

            //@ requires x == 1;
            //@ ensures g == \old(g);
            void callExplicitFramesRight(int x) { explicitFrames(x); }

            //@ requires x == 1;
            //@ assignable this.f;
            //@ ensures true;
            //@ also
            //@ requires x == 2;
            //@ ensures true;
            void mixedFrames(int x) { this.f = 1; }

            //@ requires x == 1;
            //@ ensures g == \old(g);
            void callMixedFramesWrong(int x) { mixedFrames(x); }
        }
    """.trimIndent()

    private val task1Cu: CompilationUnit by lazy { parseSource(task1Source, "SpecAndFrame.java") }

    @Test
    fun `task1 empty requires case does not assume other cases requires`() {
        assertAllProven(verify(task1Cu, "emptyRequiresRight"), "emptyRequiresRight")
        assertHasFailed(verify(task1Cu, "emptyRequiresWrong"), "emptyRequiresWrong")
    }

    @Test
    fun `task1 frame default of one spec case widens call site havoc`() {
        assertAllProven(verify(task1Cu, "callExplicitFramesRight"), "callExplicitFramesRight")
        assertHasFailed(verify(task1Cu, "callMixedFramesWrong"), "callMixedFramesWrong")
    }

    //endregion

    //endregion

    //region Task 2: loop exit paths, guards and modified locations

    private val task2Source = """
        class LoopExits {
            static int k;

            //@ assignable k;
            //@ ensures k == \old(k) + 1 && \result == k;
            static int step() { k = k + 1; return k; }

            //@ requires n > 0;
            //@ ensures \result == 0 || \result == 5;
            int invReturnRight(int n) {
                int i = 0;
                //@ maintaining 0 <= i && i <= n;
                //@ decreasing n - i;
                while (i < n) {
                    return 5;
                }
                return 0;
            }

            //@ requires n > 0;
            //@ ensures \result == 0;
            int invReturnWrong(int n) {
                int i = 0;
                //@ maintaining 0 <= i && i <= n;
                //@ decreasing n - i;
                while (i < n) {
                    return 5;
                }
                return 0;
            }

            //@ requires n >= 1;
            //@ ensures \result == 0 || \result == 1;
            int contractBreakRight(int n) {
                int i = 0;
                int r = 0;
                //@ maintaining 0 <= i && i <= n && r == 0;
                //@ decreasing n - i;
                //@ breaks () r == 1;
                while (i < n) {
                    if (i == n - 1) {
                        r = 1;
                        break;
                    }
                    i = i + 1;
                }
                return r;
            }

            //@ requires n >= 1;
            //@ ensures \result == 0;
            int contractBreakWrong(int n) {
                int i = 0;
                int r = 0;
                //@ maintaining 0 <= i && i <= n && r == 0;
                //@ decreasing n - i;
                //@ breaks () r == 1;
                while (i < n) {
                    if (i == n - 1) {
                        r = 1;
                        break;
                    }
                    i = i + 1;
                }
                return r;
            }

            //@ ensures \result == 1;
            int deadLoopRight(boolean b) {
                return 1;
                while (b) {
                    b = false;
                }
            }

            //@ ensures \result == 2;
            int deadLoopWrong(boolean b) {
                return 1;
                while (b) {
                    b = false;
                }
            }

            //@ requires k == 0;
            //@ assignable k;
            //@ ensures k == 1;
            void throwLoopCondRight() {
                try {
                    while (step() < 10) {
                        throw new RuntimeException();
                    }
                } catch (RuntimeException e) {
                }
            }

            //@ requires k == 0;
            //@ assignable k;
            //@ ensures k == 2;
            void throwLoopCondWrong() {
                try {
                    while (step() < 10) {
                        throw new RuntimeException();
                    }
                } catch (RuntimeException e) {
                }
            }

            //@ ensures \result == 0;
            int unreachableLoopRight(boolean b) {
                return 0;
                int i = 0;
                //@ maintaining false;
                //@ decreasing 0;
                while (b) {
                    i = i + 1;
                }
            }

            //@ requires k == 0;
            //@ assignable k;
            //@ ensures k == 0;
            void condCallWrong() {
                int i = 0;
                //@ maintaining i >= 0;
                while (step() < 100) {
                    i = i + 1;
                }
            }

            //@ requires k == 0;
            //@ assignable k;
            //@ ensures k >= 0;
            void condCallRight() {
                int i = 0;
                //@ maintaining i >= 0 && k >= 0;
                while (step() < 100) {
                    i = i + 1;
                }
            }
        }
    """.trimIndent()

    private val task2Cu: CompilationUnit by lazy { parseSource(task2Source, "LoopExits.java") }

    @Test
    fun `task2 invariant loop preserves failing early return`() {
        assertAllProven(verify(task2Cu, "invReturnRight"), "invReturnRight")
        assertHasFailed(verify(task2Cu, "invReturnWrong"), "invReturnWrong")
    }

    @Test
    fun `task2 contract loop preserves break exit state`() {
        assertAllProven(verify(task2Cu, "contractBreakRight"), "contractBreakRight")
        assertHasFailed(verify(task2Cu, "contractBreakWrong"), "contractBreakWrong")
    }

    @Test
    fun `task2 dead unrolled loop keeps pre-loop state`() {
        assertAllProven(verify(task2Cu, "deadLoopRight"), "deadLoopRight")
        assertHasFailed(verify(task2Cu, "deadLoopWrong"), "deadLoopWrong")
    }

    @Test
    fun `task2 exceptional loop exit stops side-effecting condition`() {
        assertAllProven(verify(task2Cu, "throwLoopCondRight"), "throwLoopCondRight")
        assertHasFailed(verify(task2Cu, "throwLoopCondWrong"), "throwLoopCondWrong")
    }

    @Test
    fun `task2 unreachable loop has no spurious preservation obligation`() {
        assertAllProven(verify(task2Cu, "unreachableLoopRight"), "unreachableLoopRight")
    }

    @Test
    fun `task2 invariant loop havocs condition call effects`() {
        assertAllProven(verify(task2Cu, "condCallRight"), "condCallRight")
        assertHasFailed(verify(task2Cu, "condCallWrong"), "condCallWrong")
    }

    //endregion

    //endregion

    //region Task 3: local/field scoping and callee view hygiene

    private val task3Source = """
        class Scoping {
            int n;
            int x;
            int y;
            int f;

            //@ requires this.n == 7 && n == 3;
            //@ ensures this.n == 7 && \result == 4 && n == 4;
            int paramShadowsField(int n) {
                n = n + 1;
                return n;
            }

            //@ requires this.n == 7 && x == 3;
            //@ ensures this.n == 7 && \result == 4;
            int localShadowsField(int x) {
                int n = x + 1;
                return n;
            }

            //@ requires this.x == 0;
            //@ ensures this.x == 1 && \result == 1;
            int branchLocalRight(boolean b) {
                if (b) {
                    int x = 5;
                }
                x = x + 1;
                return x;
            }

            //@ requires this.x == 0;
            //@ ensures this.x == 0;
            int branchLocalWrong(boolean b) {
                if (b) {
                    int x = 5;
                }
                x = x + 1;
                return x;
            }

            //@ requires this.x == 0;
            //@ ensures this.x == 1;
            void catchParamRight() {
                try {
                    throw new RuntimeException();
                } catch (RuntimeException x) {
                }
                x = x + 1;
            }

            //@ requires this.x == 0;
            //@ ensures this.x == 0;
            void catchParamWrong() {
                try {
                    throw new RuntimeException();
                } catch (RuntimeException x) {
                }
                x = x + 1;
            }

            //@ requires this.y == 0;
            //@ ensures this.y == 1;
            void catchLocalRight() {
                try {
                    throw new RuntimeException();
                } catch (RuntimeException e) {
                    int y = 5;
                }
                y = y + 1;
            }

            //@ requires this.y == 0;
            //@ ensures this.y == 0;
            void catchLocalWrong() {
                try {
                    throw new RuntimeException();
                } catch (RuntimeException e) {
                    int y = 5;
                }
                y = y + 1;
            }

            //@ assignable this.f;
            //@ ensures f == 5;
            void setF() {
                this.f = 5;
            }

            //@ ensures this.f == 5;
            void callFieldFromLocalShadowRight() {
                int f = 10;
                setF();
            }

            //@ ensures this.f == 10;
            void callFieldFromLocalShadowWrong() {
                int f = 10;
                setF();
            }
        }
    """.trimIndent()

    private val task3Cu: CompilationUnit by lazy { parseSource(task3Source, "Scoping.java") }

    @Test
    fun `task3 parameter shadows field`() {
        assertAllProven(verify(task3Cu, "paramShadowsField"), "paramShadowsField")
    }

    @Test
    fun `task3 local declaration shadows field`() {
        assertAllProven(verify(task3Cu, "localShadowsField"), "localShadowsField")
    }

    @Test
    fun `task3 branch local does not leak after the if`() {
        assertAllProven(verify(task3Cu, "branchLocalRight"), "branchLocalRight")
        assertHasFailed(verify(task3Cu, "branchLocalWrong"), "branchLocalWrong")
    }

    @Test
    fun `task3 catch parameter does not leak after the catch`() {
        assertAllProven(verify(task3Cu, "catchParamRight"), "catchParamRight")
        assertHasFailed(verify(task3Cu, "catchParamWrong"), "catchParamWrong")
    }

    @Test
    fun `task3 catch body local does not leak after the catch`() {
        assertAllProven(verify(task3Cu, "catchLocalRight"), "catchLocalRight")
        assertHasFailed(verify(task3Cu, "catchLocalWrong"), "catchLocalWrong")
    }

    @Test
    fun `task3 callee contract field is not shadowed by caller local`() {
        assertAllProven(verify(task3Cu, "callFieldFromLocalShadowRight"), "callFieldFromLocalShadowRight")
        assertHasFailed(verify(task3Cu, "callFieldFromLocalShadowWrong"), "callFieldFromLocalShadowWrong")
    }

    //endregion
}
