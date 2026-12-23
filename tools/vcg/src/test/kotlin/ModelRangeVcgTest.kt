/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.vcg

import com.github.javaparser.JavaParser
import com.github.javaparser.ParserConfiguration
import com.github.javaparser.ast.CompilationUnit
import com.github.javaparser.ast.body.CallableDeclaration
import com.github.javaparser.symbolsolver.JavaSymbolSolver
import com.github.javaparser.symbolsolver.resolution.typesolvers.CombinedTypeSolver
import com.github.javaparser.symbolsolver.resolution.typesolvers.JavaParserTypeSolver
import com.github.javaparser.symbolsolver.resolution.typesolvers.ReflectionTypeSolver
import io.github.jmltoolkit.smt.Z3
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.Timeout.ThreadMode
import java.nio.file.Files

/**
 * JML model methods in specifications and `a[lo .. hi]` frames (method, call-site
 * and loop frames) on `model/ModelRange.java`: the methods whose name ends in
 * `Wrong` have a false contract or a write outside their frame and must not
 * verify; the others must.
 */
@Timeout(value = 600, threadMode = ThreadMode.SEPARATE_THREAD)
class ModelRangeVcgTest {
    private fun parse(source: String, name: String): CompilationUnit {
        val dir = Files.createTempDirectory("vcg-model")
        val file = dir.resolve("$name.java")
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
        return result.result.orElseThrow()
    }

    /** The fixture's methods with a contract (the model methods have none). */
    private fun callables(): List<CallableDeclaration<*>> =
        parse(javaClass.getResourceAsStream("/model/ModelRange.java")!!.readAllBytes().decodeToString(), "ModelRange")
            .findAll(CallableDeclaration::class.java)
            .filter { it.contracts.isNotEmpty() }

    private fun statuses(
        c: CallableDeclaration<*>,
        timeoutMillis: Long = SolverTimeouts.perInstanceMillis,
    ) = Vcg(VcgContext.of(c), VcgOptions(mode = VerificationMode.UNBOUNDED, defaultLoopStrategy = LoopStrategy.INVARIANT))
        .verify()
        .let { SolverTimeouts.checkedStatuses(it, timeoutMillis) }

    @Test
    fun correctContractsVerify() {
        Assumptions.assumeTrue(Z3.z3Installed(), "z3 not installed")
        val open = callables().filterNot { it.nameAsString.endsWith("Wrong") }.flatMap { c ->
            statuses(c).filterValues { it != VcgResult.Status.PROVEN }.map { (id, st) -> "$id=$st" }
        }
        assertTrue(open.isEmpty(), "not proven: $open")
    }

    @Test
    fun falseContractsDoNotVerify() {
        Assumptions.assumeTrue(Z3.z3Installed(), "z3 not installed")
        val wrong = callables().filter { it.nameAsString.endsWith("Wrong") }
        assertEquals(8, wrong.size, wrong.map { it.nameAsString }.toString())
        val unfailed = wrong.filter { c ->
            statuses(c, timeoutMillis = 5_000).values.none { it == VcgResult.Status.FAILED }
        }
        assertTrue(unfailed.isEmpty(), "false contracts without a real counterexample: ${unfailed.map { it.nameAsString }}")
    }

    @Test
    fun recursiveModelMethodIsRejected() {
        val cu = parse(
            """
            class Rec {
                int n;
                /*@ private model boolean even(int k) { return k == 0 || !even(k - 1); } @*/
                /*@ requires even(n);
                  @ ensures true;
                  @*/
                void m() {
                }
            }
            """.trimIndent(),
            "Rec"
        )
        val m = cu.findAll(CallableDeclaration::class.java).single { it.nameAsString == "m" }
        val e = assertThrows(UnsupportedFeatureException::class.java) {
            Vcg(VcgContext.of(m), VcgOptions(mode = VerificationMode.UNBOUNDED)).verify()
        }
        assertTrue(e.message!!.contains("recursive"), e.message)
    }
}
