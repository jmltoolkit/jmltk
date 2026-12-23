/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.jml2java

import com.github.javaparser.JavaParser
import com.github.javaparser.ParserConfiguration
import com.github.javaparser.StaticJavaParser
import com.github.javaparser.ast.CompilationUnit
import com.github.javaparser.ast.expr.Expression
import com.github.javaparser.symbolsolver.JavaSymbolSolver
import com.github.javaparser.symbolsolver.resolution.typesolvers.ReflectionTypeSolver
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class Jml2JavaContractFacadeTest {
    private fun parseJml(code: String): CompilationUnit {
        val config = ParserConfiguration().apply {
            setProcessJml(true)
            setJmlKeys(listOf(listOf("jjbmc")))
            setSymbolResolver(JavaSymbolSolver(ReflectionTypeSolver(true)))
        }
        return JavaParser(config).parse(code).result.get()
    }

    private fun translate(cu: CompilationUnit): String =
        normalize(
            Jml2JavaContractFacade.pprint(
                Jml2JavaContractFacade.translate(cu, Jml2JavaTranslationOptions())
            )
        )

    private fun normalize(text: String): String = text.replace("\\s+".toRegex(), " ")

    private fun translateExpression(expr: String, mode: TranslationMode): Expression =
        Jml2JavaContractFacade.translate(
            StaticJavaParser.parseJmlExpression<Expression>(expr),
            mode
        ).value

    @Test
    fun `translates a method contract into assume, assert and a rewritten return`() {
        val text = translate(
            parseJml(
                """
                class A {
                    /*@ requires x > 0; ensures \result > 0; assignable \nothing; @*/
                    int foo(int x) { return x; }
                }
                """.trimIndent()
            )
        )
        assertThat(text).contains("import org.cprover.CProver;")
        assertThat(text).contains("class ReturnException extends Exception")
        assertThat(text).contains("CProver.assume(x > 0)")
        assertThat(text).contains("assert __RESULT__ > 0")
        assertThat(text).contains("__RESULT__ = x")
        assertThat(text).contains("throw new ReturnException()")
        assertThat(text).contains("catch (ReturnException")
        assertThat(text).contains("CProver.nondetInt()")
        assertThat(text).contains("fooContract")
        assertThat(text).contains("assert x > 0")
        assertThat(text).contains("@javax.annotation.processing.Generated(\"JJBMC\")")

        val verification = text.substringAfter("fooVerification")
        assertThat(verification.indexOf("CProver.assume(x > 0)"))
            .isLessThan(verification.indexOf("assert __RESULT__ > 0"))
    }

    @Test
    fun `result is translated to the result variable`() {
        assertThat(translateExpression("\\result > 0", TranslationMode.ASSERT).toString())
            .isEqualTo("__RESULT__ > 0")
    }

    @Test
    fun `old expressions are replaced by their snapshot variable`() {
        assertThat(translateExpression("\\old(x) == x", TranslationMode.ASSERT).toString())
            .matches("old_\\d+ == x")
    }

    @Test
    fun `loop contract is embedded with invariant checks and decreases`() {
        val text = translate(
            parseJml(
                """
                class A {
                    void m(int n) {
                        int i = 0;
                        /*@ loop_invariant i >= 0; decreases n - i; assignable \nothing; @*/
                        while (i < n) { i++; }
                    }
                }
                """.trimIndent()
            )
        )
        assertThat(text).contains("oldD")
        assertThat(text).contains("= n - i")
        assertThat(text).contains("assert i >= 0;")
        assertThat(text).contains("CProver.assume(i >= 0)")
        assertThat(text).contains("if (i < n)")
        assertThat(text).contains("CProver.assume(false)")

        val beforeCut = text.substringAfterLast("assert i >= 0;").substringBefore("CProver.assume(false)")
        assertThat(beforeCut).contains("oldD")
        assertThat(beforeCut).contains("<")
    }

    @Test
    fun `unsupported method clause fails loudly`() {
        val cu = parseJml(
            """
            class A {
                /*@ requires x > 0; diverges true; @*/
                void foo(int x) {}
            }
            """.trimIndent()
        )
        assertThrows<IllegalStateException> {
            Jml2JavaContractFacade.translate(cu, Jml2JavaTranslationOptions())
        }
    }
}
