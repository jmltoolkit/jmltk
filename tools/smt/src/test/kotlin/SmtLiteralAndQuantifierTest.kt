/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
import com.github.javaparser.JavaParser
import com.github.javaparser.ParserConfiguration
import com.github.javaparser.ast.Node
import com.github.javaparser.ast.expr.Expression
import com.github.javaparser.symbolsolver.JavaSymbolSolver
import com.github.javaparser.symbolsolver.resolution.typesolvers.ClassLoaderTypeSolver
import com.google.common.truth.Truth
import io.github.jmltoolkit.smt.SMTFacade
import io.github.jmltoolkit.smt.SmtQuery
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test
import java.io.PrintWriter
import java.io.StringWriter

class SmtLiteralAndQuantifierTest {
    private val parser: JavaParser
    private val parent: Node

    init {
        val config = ParserConfiguration()
        config.setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_21)
        config.setSymbolResolver(JavaSymbolSolver(ClassLoaderTypeSolver(ClassLoader.getSystemClassLoader())))
        parser = JavaParser(config)
        val r = parser.parse(javaClass.getResourceAsStream("Test.java"))
        Assertions.assertTrue(r.isSuccessful, "Error during parsing")
        parent = r.result.get().getType(0)
    }

    private fun smtExpr(expr: Expression, useInt: Boolean = true): String {
        val smtLog = SmtQuery()
        val actualExpr = SMTFacade.toSmt(expr, smtLog, useInt)
        val sw = StringWriter()
        val pw = PrintWriter(sw)
        smtLog.appendTo(pw)
        actualExpr.appendTo(pw)
        return sw.toString().replace("\r\n", "\n").trim()
    }

    private fun smt(input: String, useInt: Boolean = true): String {
        val result = parser.parseJmlExpression<Expression>(input)
        Assertions.assertTrue(result.isSuccessful, "Error during parsing: $input: ${result.problems}")
        val expr = result.result.get()
        expr.setParentNode(parent)
        return smtExpr(expr, useInt)
    }

    @Test
    fun existsQuantifierEmitsExistsAndDiffersFromForall() {
        val exists = smt("(\\exists int i; i > 0)")
        val forall = smt("(\\forall int i; i > 0)")
        Truth.assertThat(exists).isEqualTo("(exists ((i Int)) (> i 0))")
        Truth.assertThat(forall).isEqualTo("(forall ((i Int)) (> i 0))")
        Truth.assertThat(exists).isNotEqualTo(forall)
    }

    @Test
    fun integerLiteralsEmitDecimalTextInUnboundedMode() {
        Truth.assertThat(smt("0x10")).isEqualTo("16")
        Truth.assertThat(smt("010")).isEqualTo("8")
        Truth.assertThat(smt("0b1010")).isEqualTo("10")
        Truth.assertThat(smt("1_000_000")).isEqualTo("1000000")
        Truth.assertThat(smt("2147483648")).isEqualTo("2147483648")
    }

    @Test
    fun stringLiteralsAreEscapedForSmtLib() {
        Truth.assertThat(smt("\"a\\\"b\"")).isEqualTo("\"a\"\"b\"")
        Truth.assertThat(smt("\"a\\\\b\"")).isEqualTo("\"a\\u{5c}b\"")
        Truth.assertThat(smt("\"a\\nb\\tc\"")).isEqualTo("\"a\\u{a}b\\u{9}c\"")
    }

    @Test
    fun textBlockLiteralsAreEscapedForSmtLib() {
        val input = "\"\"\"\nhello \"world\" \\\\ path\n\"\"\""
        val result = parser.parseExpression<Expression>(input)
        Assertions.assertTrue(result.isSuccessful, "Error during parsing: $input: ${result.problems}")
        val expr = result.result.get()
        expr.setParentNode(parent)
        Truth.assertThat(smtExpr(expr))
            .isEqualTo("\"hello \"\"world\"\" \\u{5c} path\\u{a}\"")
    }
}
