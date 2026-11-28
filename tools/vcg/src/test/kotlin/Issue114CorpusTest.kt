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
import io.github.jmltoolkit.smt.solver.Solver
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import java.nio.file.Path
import java.util.stream.Stream

/**
 * Corpus from jmltoolkit/jmltk#114 (KeY stack #4055). Each fixture is classified as
 * either a passing VCG case, a parse-only coverage fixture, or an explicitly
 * unsupported construct whose diagnostic must name the gap.
 */
class Issue114CorpusTest {
    private val resourceDir = Path.of("src/test/resources/issue114")
    private val parser =
        JavaParser(
            ParserConfiguration()
                .setProcessJml(true)
                .setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_21)
                .setSymbolResolver(
                    JavaSymbolSolver(
                        CombinedTypeSolver(
                            JavaParserTypeSolver(resourceDir),
                            ReflectionTypeSolver()
                        )
                    )
                )
        )

    @Test
    fun `IfAssert is proven`() {
        prove("IfAssert.java", "m")
    }

    @Test
    fun `switch expression with arrow arms is proven`() {
        prove("SwitchExprArrow.java", "f")
    }

    @Test
    fun `switch expression with null arm is proven`() {
        prove("SwitchExprNull.java", "f")
    }

    @Test
    fun `text blocks are supported`() {
        prove("TextBlockSimple.java", "m")
    }

    private fun prove(file: String, methodName: String) {
        Assumptions.assumeTrue(Z3.z3Installed(), "z3 not installed")
        val result = vcg(file, methodName)
        assertTrue(result.conditions.isNotEmpty(), "no VCs generated for $file#$methodName")
        val answer = Solver().run(result.query)
        for (vc in result.conditions) {
            answer.consumeErrors()
            assertTrue(answer.isSymbol("unsat"), "VC ${vc.id} (${vc.description}) not proven\n${result.query}")
            answer.consume()
        }
    }

    @Test
    fun `plain coverage fixtures parse`() {
        for (file in listOf("InstPattern.java", "RecordPattern.java")) {
            val cu = parse(file)
            assertTrue(cu.findAll(MethodDeclaration::class.java).isNotEmpty(), "$file has no methods")
        }
    }

    @ParameterizedTest(name = "[{index}] {0}#{1} -> unsupported: {2}")
    @MethodSource("unsupported")
    fun `unsupported fixtures are rejected with structured diagnostics`(
        file: String,
        methodName: String,
        fragment: String,
    ) {
        val declaration = method(file, methodName)
        val ex =
            assertThrows(UnsupportedFeatureException::class.java) {
                Vcg(VcgContext.of(declaration), VcgOptions(mode = VerificationMode.UNBOUNDED)).verify()
            }
        assertTrue(ex.message!!.contains(fragment), "unexpected message: ${ex.message}")
        assertNotNull(ex.range, "diagnostic must carry the source range: ${ex.message}")
        assertTrue(ex.range!!.begin.line > 0, ex.message)
    }

    private fun vcg(file: String, methodName: String): VcgResult {
        val declaration = method(file, methodName)
        return Vcg(VcgContext.of(declaration), VcgOptions(mode = VerificationMode.UNBOUNDED)).verify()
    }

    private fun method(file: String, methodName: String): MethodDeclaration =
        parse(file).findAll(MethodDeclaration::class.java).first { it.nameAsString == methodName }

    private fun parse(file: String): CompilationUnit {
        val result = parser.parse(resourceDir.resolve(file))
        assertTrue(result.isSuccessful, "$file: ${result.problems}")
        return result.result.orElseThrow()
    }

    private companion object {
        @JvmStatic
        fun unsupported(): Stream<Arguments> =
            Stream.of(
                Arguments.of("InstanceOfPattern.java", "getStringLength", "type patterns"),
                Arguments.of("RecordPatternExample.java", "sum", "record patterns"),
                Arguments.of("SwitchPatternType.java", "f", "type patterns"),
                Arguments.of("SwitchPatternGuard.java", "f", "type patterns"),
                Arguments.of("SwitchPatternRecord.java", "f", "record patterns"),
                Arguments.of("SwitchPatternStatement.java", "f", "type patterns"),
                Arguments.of("TextBlockLiterals.java", "m", "Java assert statements"),
            )
    }
}
