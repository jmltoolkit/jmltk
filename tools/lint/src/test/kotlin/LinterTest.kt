/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import com.github.javaparser.ParserConfiguration
import com.github.javaparser.StaticJavaParser
import com.github.javaparser.ast.CompilationUnit
import com.github.javaparser.ast.expr.Expression
import com.github.javaparser.ast.expr.NameExpr
import io.github.jmltoolkit.lint.JmlLintingConfig
import io.github.jmltoolkit.lint.JmlLintingFacade
import io.github.jmltoolkit.lint.LintProblem
import io.github.jmltoolkit.lint.rules.BoolAbsValue
import io.github.jmltoolkit.lint.rules.FormulaEvaluator
import io.github.jmltoolkit.lint.rules.locset.AbsLoc
import io.github.jmltoolkit.lint.rules.locset.Emptiness
import io.github.jmltoolkit.lint.rules.locset.LocsetEvaluator
import io.github.jmltoolkit.lint.rules.locset.Universality
import io.github.jmltoolkit.utils.TestWithJavaParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.slf4j.LoggerFactory

/**
 * Tests for the locset abstract domain, the lint facade and the core rule fixtures.
 *
 * @author Alexander Weigl
 * @version 1 (21.09.26)
 */
internal class LinterTest : TestWithJavaParser() {
    @Test
    fun everythingWrong() {
        val cu = parseResource("EverythingWrong.java")
        val actual = assertNoFacadeErrorLogs {
            JmlLintingFacade(JmlLintingConfig()).lint(listOf(cu))
        }
        val expected = setOf(
            Pair("ERROR", "Variable x already declared in Java."),
            Pair("ERROR", "Cannot use \\result here, as this method / constructor does not return anything"),
            Pair("ERROR", "Use of \\result in non-post-conditional clause."),
            Pair("ERROR", "Expression in JML clause must be pure.Postfix de-/increment operator found."),
            Pair(
                "ERROR",
                "Expression in JML clause must be pure.JML expressions should be pure and assignments are not pure",
            ),
            Pair("HINT", "The formula of the 'ensures' clause is trivially true; the clause is vacuous."),
            Pair("HINT", "The formula of the 'requires' clause is trivially true; the clause is vacuous."),
            Pair("ERROR", "This variable is final, so cannot be assigned"),
        )
        assertEquals(expected, actual.map { it.level to it.message }.toSet())
        assertEquals(expected.size, actual.size)
        assertTrue(actual.none { it.message.contains("fresh") }, "Fresh ghost locals must not be reported")
    }

    @Test
    fun freshGhostLocalsAreNotReported() {
        val cu = parseCode(
            """
            class A {
                void m(int p) {
                    //@ ghost int q = 0;
                    //@ ghost int r = q + p;
                }
            }
            """.trimIndent()
        )
        val actual = JmlLintingFacade(JmlLintingConfig()).lint(listOf(cu))
        assertTrue(actual.none { it.ruleId == "JML-GHOST-1" }, "Fresh ghost locals were reported: $actual")
    }

    @Test
    fun noFacadeErrorLogsOnFixtures() {
        val fixtures = listOf(
            "AllowedJmlClauses.java",
            "DuplicateNames.java",
            "Locsets.java",
            "NullityDefaults.java",
            "SignalsOnly.java",
            "SpecVisibility.java",
            "TrivialFormulas.java",
        )
        assertNoFacadeErrorLogs {
            for (fixture in fixtures) {
                JmlLintingFacade(JmlLintingConfig()).lint(listOf(parseResource(fixture)))
            }
        }
    }

    @Test
    fun nullityDefaults() {
        val actual = JmlLintingFacade(JmlLintingConfig()).lint(listOf(parseResource("NullityDefaults.java")))
        val messages = actual.map { it.message }

        assertTrue(
            messages.any { it.contains("both non_null_by_default and nullable_by_default") },
            "Expected conflict error, got: $messages"
        )
        assertTrue(
            messages.any { it.contains("only allowed on class declarations") },
            "Expected misplaced modifier error, got: $messages"
        )
        assertTrue(
            messages.any { it.contains("not inherited by derived classes") },
            "Expected non-inheritance hint, got: $messages"
        )
    }

    @Test
    fun jspecifyNullnessDisabledByDefault() {
        val actual = JmlLintingFacade(JmlLintingConfig()).lint(listOf(parseResource("JspecifyNullness.java")))
        val messages = actual.map { it.message }
        assertTrue(
            messages.none { it.contains("conflicting default nullity") },
            "Expected no JSpecify findings when disabled, got: $messages"
        )
    }

    @Test
    fun jspecifyNullness() {
        val cu = parseResource("JspecifyNullness.java")
        val actual =
            JmlLintingFacade(JmlLintingConfig(checkJspecifyNullness = true))
                .lint(listOf(cu))
        val messages = actual.map { it.message }

        assertTrue(
            messages.count { it.contains("conflicting default nullity") } >= 2,
            "Expected @NullMarked/@NullUnmarked and mixed JML/JSpecify conflicts, got: $messages"
        )
        assertTrue(
            messages.any { it.contains("not inherited by derived classes") },
            "Expected non-inheritance hint, got: $messages"
        )
    }

    @Test
    fun specVisibility() {
        val cu = parseResource("SpecVisibility.java")
        val actual = JmlLintingFacade(JmlLintingConfig()).lint(listOf(cu))
        val messages = actual.map { it.message }

        assertTrue(
            messages.any { it.contains("less visible than the spec_public") },
            "Expected private names in public specs to be reported, got: $messages"
        )
        assertTrue(
            messages.any { it.contains("'privateHolder'") },
            "Expected private field in a chain to be reported, got: $messages"
        )
        assertTrue(
            messages.any { it.contains("'hiddenScope'") },
            "Expected private method call in a chain to be reported, got: $messages"
        )
        assertTrue(
            !messages.any { it.contains("'widened'") || it.contains("'hidden'") },
            "spec_public widened names must not be reported, got: $messages"
        )
    }

    @Test
    fun signalsOnly() {
        val actual = JmlLintingFacade(JmlLintingConfig()).lint(listOf(parseResource("SignalsOnly.java")))
        val warnings = actual.filter { it.message.contains("single signals_only") }

        val lines = warnings.map { warning ->
            warning.location?.toRange()?.orElse(null)?.begin?.line ?: -1
        }.filter { it >= 0 }.sorted()
        assertEquals(
            listOf(7, 12, 13),
            lines,
            "Expected one warning on the second clause only for the two-clause contract " +
                "and one per extra clause for the three-clause contract, got: $warnings"
        )
    }

    @Test
    fun allowedJmlClauses() {
        val actual = JmlLintingFacade(JmlLintingConfig()).lint(listOf(parseResource("AllowedJmlClauses.java")))
        val messages = actual.map { it.message }.filter { it.contains("not allowed in a") }

        assertTrue(
            messages.any { it.contains("requires clause") && it.contains("loop_invariant contract") },
            "Expected misplaced requires on loop_invariant contract to be reported, got: $messages"
        )
        assertTrue(
            messages.none {
                it.contains("assignable_free clause") || it.contains("determines clause") ||
                    it.contains("decreasing_redundantly clause") || it.contains("loop_determines clause") ||
                    it.contains("loop_separates clause")
            },
            "Valid assignable_free, determines and decreasing_redundantly clauses must be accepted, got: $messages"
        )
        assertTrue(
            messages.none { it.contains("method contract") || it.contains("constructor contract") },
            "Valid method and constructor contracts must be accepted, got: $messages"
        )
    }

    @Test
    fun longPrecisionFormulas() {
        val actual = JmlLintingFacade(JmlLintingConfig()).lint(listOf(parseResource("LongPrecision.java")))
        val findings = actual.filter { it.ruleId == "trivial-formula" }

        assertEquals(2, findings.size, "Expected two formula findings, got: $findings")
        assertTrue(
            findings[0].message.contains("trivially true"),
            "Expected max long comparison to be trivially true, got: ${findings[0]}"
        )
        assertTrue(
            findings[1].message.contains("trivially false"),
            "Expected unequal max long comparison to be trivially false, got: ${findings[1]}"
        )
    }

    @Test
    fun nanFormula() {
        val actual = JmlLintingFacade(JmlLintingConfig()).lint(listOf(parseResource("NaNFormula.java")))
        val findings = actual.filter { it.ruleId == "trivial-formula" }

        assertEquals(
            listOf(8),
            findings.map { finding ->
                finding.location?.toRange()?.orElse(null)?.begin?.line ?: -1
            },
            "Only the integral reflexive equality should be reported, got: $findings"
        )
        assertTrue(
            findings.single().message.contains("trivially true"),
            "Integral reflexive equality should be reported as trivially true, got: $findings"
        )

        val unresolved = FormulaEvaluator().eval(
            StaticJavaParser.parseExpression<Expression>("x == x")
        )
        assertEquals(
            BoolAbsValue.UNKNOWN,
            unresolved,
            "Unresolved reflexive equality must not be assumed true"
        )
    }

    @Test
    fun duplicateNames() {
        val actual = JmlLintingFacade(JmlLintingConfig()).lint(listOf(parseResource("DuplicateNames.java")))
        val messages = actual.map { it.message }

        assertTrue(
            messages.any { it.contains("'count' is already used") },
            "Expected ghost field duplicating a Java field to be reported, got: $messages"
        )
        assertTrue(
            messages.count { it.contains("'f' is already used") } >= 1,
            "Expected model method duplicating a Java method to be reported, got: $messages"
        )
        assertTrue(
            messages.any { it.contains("'q' is already used") },
            "Expected Java local duplicating a ghost variable to be reported, got: $messages"
        )
        assertTrue(
            !messages.any { it.contains("'other'") || it.contains("'r'") },
            "Non-clashing names must not be reported, got: $messages"
        )
        assertTrue(
            actual.none { it.ruleId == "JML-GHOST-1" },
            "Fresh ghost locals must not be reported as duplicate Java names, got: $actual"
        )
    }

    @Test
    fun trivialFormulaValues() {
        val cases = listOf(
            "true" to BoolAbsValue.VALID,
            "false" to BoolAbsValue.INVALID,
            "true && true" to BoolAbsValue.VALID,
            "true && false" to BoolAbsValue.INVALID,
            "true || false" to BoolAbsValue.VALID,
            "1 == 2" to BoolAbsValue.INVALID,
            "1 <= 2 && true" to BoolAbsValue.VALID,
            "1 < 2" to BoolAbsValue.VALID,
            "5 == 5 || false" to BoolAbsValue.VALID,
            "a || !a" to BoolAbsValue.VALID,
            "a && !a" to BoolAbsValue.INVALID,
            "(1 == 1) && (2 == 2)" to BoolAbsValue.VALID,
            "null instanceof String" to BoolAbsValue.INVALID,
            "true ? 1 == 1 : 1 == 2" to BoolAbsValue.VALID,
            "false ? true : false" to BoolAbsValue.INVALID,
            "a ? true : true" to BoolAbsValue.VALID,
            "1==1" to BoolAbsValue.VALID,
            "1==2" to BoolAbsValue.INVALID,
        )
        val evaluator = FormulaEvaluator()
        for ((expr, expected) in cases) {
            val parsed = StaticJavaParser.parseExpression<Expression>(expr)
            assertEquals(expected, evaluator.eval(parsed), "Formula: $expr")
        }
    }

    @Test
    fun trivialFormulasInFile() {
        val actual = JmlLintingFacade(JmlLintingConfig()).lint(listOf(parseResource("TrivialFormulas.java")))
        val messages = actual.filter { it.ruleId == "trivial-formula" }.map { it.message }

        assertEquals(
            9,
            messages.count { it.contains("trivially true") },
            "Expected all trivially-true formulas to be reported, got: $messages"
        )
        assertEquals(
            6,
            messages.count { it.contains("trivially false") },
            "Expected all trivially-false formulas to be reported, got: $messages"
        )
        assertTrue(
            !messages.any {
                it.contains("'x > 3'") || it.contains("'a > 3'") ||
                    it.contains("a > 0 ? true : 1 == 2")
            },
            "Unknown formulas must not be reported, got: $messages"
        )
    }

    @Test
    fun locsetDomain() {
        assertEquals(AbsLoc.NOTHING, AbsLoc.NOTHING union AbsLoc.NOTHING)
        assertEquals(AbsLoc.SINGLE_LOCATION, AbsLoc.NOTHING union AbsLoc.SINGLE_LOCATION)
        assertEquals(AbsLoc.EVERYTHING, AbsLoc.SINGLE_LOCATION union AbsLoc.EVERYTHING)
        assertEquals(AbsLoc.EVERYTHING, AbsLoc.EVERYTHING intersect AbsLoc.EVERYTHING)
        assertEquals(AbsLoc.NOTHING, AbsLoc.NOTHING intersect AbsLoc.EVERYTHING)
        assertEquals(AbsLoc.BOTTOM, AbsLoc(Emptiness.DEF_EMPTY, Universality.DEF_UNIV))

        assertEquals(AbsLoc.EVERYTHING, AbsLoc.EVERYTHING minus AbsLoc.NOTHING)
        assertEquals(AbsLoc.NOTHING, AbsLoc.SINGLE_LOCATION minus AbsLoc.EVERYTHING)
        assertEquals(
            AbsLoc(Emptiness.DEF_NONEMPTY, Universality.DEF_NOT_UNIV),
            AbsLoc.ALL_ARRAY_ELEMENTS union AbsLoc.SINGLE_LOCATION,
        )

        val ev = LocsetEvaluator(mapOf("g" to AbsLoc.EVERYTHING))
        assertEquals(AbsLoc.NOTHING, ev.eval(NameExpr("\\nothing")))
        assertEquals(AbsLoc.NOTHING, ev.eval(NameExpr("\\strictly_nothing")))
        assertEquals(AbsLoc.EVERYTHING, ev.eval(NameExpr("\\everything")))
        assertEquals(AbsLoc.SINGLE_LOCATION, ev.eval(NameExpr("x")))
        assertEquals(AbsLoc.EVERYTHING, ev.eval(NameExpr("g")))
        assertEquals(AbsLoc.EVERYTHING, ev.frame(listOf(NameExpr("x"), NameExpr("g"))))
        assertEquals(AbsLoc.NOTHING, ev.frame(listOf(NameExpr("\\nothing"))))
        assertEquals(AbsLoc.EVERYTHING, ev.frame(emptyList()))
    }

    @Test
    fun assignableValidator() {
        val actual = JmlLintingFacade(JmlLintingConfig()).lint(listOf(parseResource("Locsets.java")))
        val messages = actual.map { it.message }

        assertTrue(
            messages.any { it.contains("Array access to non-array") && it.contains("int") },
            "Expected non-array indexed assignable to be reported, got: $messages"
        )
        assertTrue(
            messages.any { it.contains("This reference is not re-assignable") },
            "Expected assignable this to be reported, got: $messages"
        )
        assertTrue(
            !messages.any { it.contains("this.x") || it.contains("box.value") },
            "this field and qualified field frames must not be reported, got: $messages"
        )
        assertTrue(
            messages.none { it.contains("could not be resolved") || it.contains("Strange expression") },
            "Special frame literals must be accepted, got: $messages"
        )
    }

    @Test
    fun locsetClauses() {
        val actual = JmlLintingFacade(JmlLintingConfig()).lint(listOf(parseResource("Locsets.java")))
        val messages = actual.map { it.message }

        assertEquals(
            2,
            messages.count { it.contains("provably empty") },
            "Expected \\nothing and \\strictly_nothing frames to be empty, got: $messages"
        )
        assertEquals(
            2,
            messages.count { it.contains("vacuous") },
            "Expected vacuous frames to be reported, got: $messages"
        )
        assertEquals(
            2,
            messages.count { it.contains("provably empty (\\nothing)") },
            "Expected single-backslash \\nothing message text, got: $messages"
        )
        assertTrue(
            messages.none { it.contains("\\\\nothing") || it.contains("\\\\everything") },
            "Messages must not contain double-escaped backslashes, got: $messages"
        )
        assertTrue(
            !messages.any { it.contains("assignable") && it.contains("a[*]") },
            "Precise frames must not be reported, got: $messages"
        )
    }

    private fun parseResource(name: String): CompilationUnit {
        val stream = javaClass.getResourceAsStream(name)
            ?: throw IllegalStateException("Missing test resource $name")
        return parseStream(stream)
    }

    private fun parseCode(code: String): CompilationUnit {
        parser.getParserConfiguration().setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_17)
        val result = parser.parse(code)
        assertTrue(result.isSuccessful, "Parse failed: ${result.problems}")
        return result.result.get()
    }

    private fun parseStream(stream: java.io.InputStream): CompilationUnit {
        parser.getParserConfiguration().setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_17)
        val result = stream.use { parser.parse(it) }
        assertTrue(result.isSuccessful, "Parse failed: ${result.problems}")
        return result.result.get()
    }

    private fun <T> assertNoFacadeErrorLogs(block: () -> T): T {
        val logger = LoggerFactory.getLogger(JmlLintingFacade::class.java) as Logger
        val appender = ListAppender<ILoggingEvent>().apply { start() }
        logger.addAppender(appender)
        try {
            val result = block()
            val errors = appender.list.filter { it.level == Level.ERROR || it.level == Level.WARN }
            assertTrue(
                errors.isEmpty(),
                "Unexpected facade logs: ${errors.map { it.formattedMessage }}",
            )
            return result
        } finally {
            logger.detachAppender(appender)
            appender.stop()
        }
    }
}
