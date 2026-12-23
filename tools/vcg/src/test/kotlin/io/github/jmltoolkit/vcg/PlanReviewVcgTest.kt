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
}
