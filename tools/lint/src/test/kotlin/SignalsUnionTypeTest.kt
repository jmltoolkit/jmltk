/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
import com.github.javaparser.ast.expr.FieldAccessExpr
import com.github.javaparser.ast.jml.clauses.JmlSignalsClause
import com.github.javaparser.ast.type.UnionType
import io.github.jmltoolkit.lint.JmlLintingConfig
import io.github.jmltoolkit.lint.JmlLintingFacade
import io.github.jmltoolkit.lint.LintProblem
import io.github.jmltoolkit.utils.TestWithJavaParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

internal class SignalsUnionTypeTest : TestWithJavaParser() {
    @Test
    fun `union of exception types is accepted`() {
        val problems = signalsProblems(
            """
            class BaseException extends Exception { String message; }
            class AException extends BaseException {}
            class BException extends BaseException {}
            class C {
                /*@ signals (AException | BException e) e.message != null; @*/
                void m() throws Exception {}
            }
            """.trimIndent()
        )
        assertTrue(problems.isEmpty(), "Expected no signals findings, got: $problems")
    }

    @Test
    fun `non exception union member is reported`() {
        val problems = signalsProblems(
            """
            class AException extends Exception {}
            class C {
                /*@ signals (AException | String e) true; @*/
                void m() throws Exception {}
            }
            """.trimIndent()
        )
        assertTrue(
            problems.any { it.ruleId == "JML-SIGNALS-1" },
            "Expected a non-exception finding, got: $problems"
        )
    }

    @Test
    fun `single non exception parameter is reported`() {
        val problems = signalsProblems(
            """
            class C {
                /*@ signals (String e) true; @*/
                void m() {}
            }
            """.trimIndent()
        )
        assertTrue(
            problems.any { it.ruleId == "JML-SIGNALS-1" },
            "Expected a non-exception finding, got: $problems"
        )
    }

    @Test
    fun `unresolved union member is reported`() {
        val problems = signalsProblems(
            """
            class AException extends Exception {}
            class C {
                /*@ signals (AException | MissingException e) true; @*/
                void m() throws Exception {}
            }
            """.trimIndent()
        )
        assertTrue(
            problems.any { it.ruleId == "JML-SIGNALS-2" },
            "Expected an unresolved-type finding, got: $problems"
        )
    }

    @Test
    fun `union exception member resolves through the common ancestor`() {
        val result = parser.parse(
            """
            class BaseException extends Exception { String message; }
            class AException extends BaseException {}
            class BException extends BaseException {}
            class C {
                /*@ signals (AException | BException e) e.message != null; @*/
                void m() throws Exception {}
            }
            """.trimIndent()
        )
        assertTrue(result.isSuccessful)
        val cu = result.result.get()
        val clause = cu.findFirst(JmlSignalsClause::class.java).get()
        assertTrue(clause.parameter.type is UnionType)
        val field = cu.findAll(FieldAccessExpr::class.java).first { it.nameAsString == "message" }
        assertEquals("java.lang.String", field.resolve().type.describe())
    }

    @Test
    fun `throwable and error subtypes are accepted`() {
        val problems = signalsProblems(
            """
            class MyThrowable extends Throwable {}
            class C {
                /*@ signals (Throwable t) true; @*/
                void a() throws Throwable {}

                /*@ signals (AssertionError e) true; @*/
                void b() {}

                /*@ signals (MyThrowable e) true; @*/
                void c() throws MyThrowable {}
            }
            """.trimIndent()
        )
        assertTrue(problems.isEmpty(), "Throwable subtypes must be accepted, got: $problems")
    }

    private fun signalsProblems(code: String): List<LintProblem> {
        val result = parser.parse(code)
        assertTrue(result.isSuccessful, result.problems.toString())
        return JmlLintingFacade(JmlLintingConfig())
            .lint(listOf(result.result.get()))
            .filter { it.ruleId.startsWith("JML-SIGNALS") }
    }
}
