/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.vcg

import com.github.javaparser.JavaParser
import com.github.javaparser.ParserConfiguration
import com.github.javaparser.ast.CompilationUnit
import com.github.javaparser.ast.body.MethodDeclaration
import com.github.javaparser.ast.jml.stmt.JmlExpressionStmt
import com.github.javaparser.symbolsolver.JavaSymbolSolver
import com.github.javaparser.symbolsolver.resolution.typesolvers.CombinedTypeSolver
import com.github.javaparser.symbolsolver.resolution.typesolvers.JavaParserTypeSolver
import com.github.javaparser.symbolsolver.resolution.typesolvers.ReflectionTypeSolver
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import java.nio.file.Path

/**
 * Review fixes in [Normalizer] for constructs that were lowered wrongly or dropped
 * silently:
 *
 *  * JML `set`/`hence_by` statements used to normalize to an empty statement list,
 *    so `//@ set a = 5;` vanished and the following assertions were proved about the
 *    pre-`set` state. They are rejected with their source range instead.
 *
 * The assertions inspect the generated query (`VcgResult.query`) and the normal-form
 * IR, never a solver verdict: Z3 is not required to run these tests.
 */
@Timeout(120)
class ReviewFixesNormalizerTest {
    private val parser =
        JavaParser(
            ParserConfiguration()
                .setProcessJml(true)
                .setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_21)
                .setSymbolResolver(
                    JavaSymbolSolver(
                        CombinedTypeSolver(
                            JavaParserTypeSolver(Path.of("src/test/resources")),
                            ReflectionTypeSolver()
                        )
                    )
                )
        )

    //region helpers
    private fun parse(source: String): CompilationUnit {
        val result = parser.parse(source)
        assertTrue(result.isSuccessful, result.problems.toString())
        return result.result.get()
    }

    /** Parses [source] and returns its method [name]. */
    private fun methodFrom(source: String, name: String = "m"): MethodDeclaration =
        parse(source).findAll(MethodDeclaration::class.java).first { it.nameAsString == name }

    private fun verify(method: MethodDeclaration): VcgResult =
        Vcg(VcgContext.of(method), VcgOptions(mode = VerificationMode.UNBOUNDED)).verify()

    //endregion

    //region item 3: JML `set`/`hence_by` are rejected instead of dropped
    @Test
    fun testJmlSetStatementIsRejected() {
        val method = methodFrom(
            """
            class SetStatementProbe {
                int a;
                /*@ requires true;
                  @*/
                void m() {
                    a = 0;
                    //@ set a = 5;
                    //@ assert a == 0;
                }
            }
            """.trimIndent()
        )
        val set = method.findAll(JmlExpressionStmt::class.java)
            .single { it.kind == JmlExpressionStmt.JmlStmtKind.SET }
        val e = assertThrows(UnsupportedFeatureException::class.java) { verify(method) }
        assertTrue(e.message!!.contains("set"), "unexpected message: ${e.message}")
        assertTrue(e.message!!.contains("not modeled"), "unexpected message: ${e.message}")
        assertEquals(set.range.orElse(null), e.range, "diagnostic must point at the `set` statement")
    }

    @Test
    fun testJmlHenceByStatementIsRejected() {
        val method = methodFrom(
            """
            class HenceByProbe {
                /*@ requires true;
                  @*/
                void m(int x) {
                    //@ hence_by x > 0;
                }
            }
            """.trimIndent()
        )
        val henceBy = method.findAll(JmlExpressionStmt::class.java)
            .single { it.kind == JmlExpressionStmt.JmlStmtKind.HENCE_BY }
        val e = assertThrows(UnsupportedFeatureException::class.java) { verify(method) }
        assertTrue(e.message!!.contains("hence_by"), "unexpected message: ${e.message}")
        assertEquals(henceBy.range.orElse(null), e.range, "diagnostic must point at the `hence_by` statement")
    }
    //endregion
}
