/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
import com.github.javaparser.JavaParser
import com.github.javaparser.ParserConfiguration
import com.github.javaparser.ast.Node
import com.github.javaparser.ast.expr.BinaryExpr
import com.github.javaparser.ast.expr.Expression
import com.github.javaparser.ast.expr.UnaryExpr
import com.github.javaparser.resolution.types.ResolvedPrimitiveType
import com.github.javaparser.symbolsolver.JavaSymbolSolver
import com.github.javaparser.symbolsolver.resolution.typesolvers.ClassLoaderTypeSolver
import io.github.jmltoolkit.smt.BitVectorArithmeticTranslator
import io.github.jmltoolkit.smt.IntArithmeticTranslator
import io.github.jmltoolkit.smt.SMTFacade
import io.github.jmltoolkit.smt.SmtQuery
import io.github.jmltoolkit.smt.SmtTermFactory
import io.github.jmltoolkit.smt.model.SExpr
import io.github.jmltoolkit.smt.model.SmtType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.math.BigInteger

class ArithmeticTranslatorTest {
    private val parser: JavaParser
    private val parent: Node

    init {
        val config = ParserConfiguration()
        config.setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_21)
        config.setSymbolResolver(JavaSymbolSolver(ClassLoaderTypeSolver(ClassLoader.getSystemClassLoader())))
        parser = JavaParser(config)
        val result = parser.parse(javaClass.getResourceAsStream("Test.java"))
        assertTrue(result.isSuccessful, "Error during parsing: ${result.problems}")
        parent = result.result.get().getType(0)
    }

    private fun translate(input: String, useInt: Boolean): SExpr {
        val result = parser.parseJmlExpression<Expression>(input)
        assertTrue(result.isSuccessful, "Error during parsing: $input: ${result.problems}")
        val expr = result.result.get()
        expr.setParentNode(parent)
        return SMTFacade.toSmt(expr, SmtQuery(), useInt)
    }

    @Test
    fun unboundedIntegerCastsWrapToTargetWidth() {
        val translator = IntArithmeticTranslator(SmtQuery())
        val byteCast = translator.cast(translator.makeInt(300L), ResolvedPrimitiveType.BYTE)
        assertEquals(ResolvedPrimitiveType.BYTE, byteCast.javaType)
        assertEquals(SmtType.INT, byteCast.smtType)
        assertEquals(
            "(ite (>= (mod 300 256) 128) (- (mod 300 256) 256) (mod 300 256))",
            byteCast.toString()
        )

        val charCast = translator.cast(translator.makeInt(200L), ResolvedPrimitiveType.CHAR)
        assertEquals(ResolvedPrimitiveType.CHAR, charCast.javaType)
        assertEquals("(mod 200 65536)", charCast.toString())

        val shortCast = translator.cast(translator.makeInt(70000L), ResolvedPrimitiveType.SHORT)
        assertEquals(ResolvedPrimitiveType.SHORT, shortCast.javaType)
        assertEquals(
            "(ite (>= (mod 70000 65536) 32768) (- (mod 70000 65536) 65536) (mod 70000 65536))",
            shortCast.toString()
        )
    }

    @Test
    fun boundedCastPreservesCharTypeSoWideningZeroExtends() {
        val translator = BitVectorArithmeticTranslator(SmtQuery())
        val charCast = translator.cast(translator.makeInt(200L), ResolvedPrimitiveType.CHAR)
        assertEquals(ResolvedPrimitiveType.CHAR, charCast.javaType)
        assertEquals(SmtType.getBitVec(16), charCast.smtType)
        val sum = translator.binary(BinaryExpr.Operator.PLUS, charCast, translator.makeInt(1L))
        assertEquals(SmtType.getBitVec(32), sum.smtType)
        assertTrue(sum.toString().contains("zero_extend 16"), sum.toString())
    }

    @Test
    fun realAndStringSortsRender() {
        assertEquals("Real", SmtTermFactory.type(SmtType.REAL).toString())
        assertEquals("String", SmtTermFactory.type(SmtType.STRING).toString())
    }

    @Test
    fun makeIntVarDeclaresMatchingSortAndReturnsTypedVariable() {
        val boundedQuery = SmtQuery()
        val bounded = BitVectorArithmeticTranslator(boundedQuery).makeIntVar()
        assertEquals(SmtType.getBitVec(32), bounded.smtType)
        assertEquals(ResolvedPrimitiveType.INT, bounded.javaType)
        assertTrue(
            boundedQuery.toString().contains("(declare-const __RAND_1 (_ BitVec 32))"),
            boundedQuery.toString()
        )

        val unboundedQuery = SmtQuery()
        val unbounded = IntArithmeticTranslator(unboundedQuery).makeIntVar()
        assertEquals(SmtType.INT, unbounded.smtType)
        assertEquals(ResolvedPrimitiveType.INT, unbounded.javaType)
        assertTrue(
            unboundedQuery.toString().contains("(declare-const __RAND_1 Int)"),
            unboundedQuery.toString()
        )
    }

    @Test
    fun shiftPromotionHandlesMixedIntLongWidths() {
        val translator = BitVectorArithmeticTranslator(SmtQuery())
        val intLeftLongRight =
            translator.binary(BinaryExpr.Operator.LEFT_SHIFT, translator.makeInt(1L), translator.makeLong(BigInteger.valueOf(2)))
        assertEquals(SmtType.getBitVec(32), intLeftLongRight.smtType)
        val mixedText = intLeftLongRight.toString()
        assertTrue(mixedText.startsWith("(bvshl"), mixedText)
        assertTrue(mixedText.contains("extract 31 0"), mixedText)

        val longLeftIntRight =
            translator.binary(BinaryExpr.Operator.LEFT_SHIFT, translator.makeLong(BigInteger.valueOf(1)), translator.makeInt(2L))
        assertEquals(SmtType.getBitVec(64), longLeftIntRight.smtType)
        val longText = longLeftIntRight.toString()
        assertTrue(longText.startsWith("(bvshl"), longText)
        assertTrue(longText.contains("sign_extend 32"), longText)
    }

    @Test
    fun conditionalPromotesMixedNumericAndFloatingPointBranches() {
        val longConditional = translate("true ? 1 : 2L", false)
        assertEquals(SmtType.getBitVec(64), longConditional.smtType)
        assertEquals(
            "(ite true ((_ sign_extend 32) ((_ int2bv 32) 1)) ((_ int2bv 64) 2))",
            longConditional.toString()
        )

        val boundedFp = translate("true ? 1 : 0.5", false)
        assertEquals(SmtType.FP64, boundedFp.smtType)
        assertTrue(boundedFp.toString().contains("to_fp 11 53"), boundedFp.toString())

        val unboundedFp = translate("true ? 1 : 0.5", true)
        assertEquals(SmtType.FP64, unboundedFp.smtType)
        assertTrue(
            unboundedFp.toString().startsWith("(ite true ((_ to_fp 11 53) RNE (to_real 1)) "),
            unboundedFp.toString()
        )
    }

    @Test
    fun unaryPlusAndPrefixIncrementKeepJavaWidthsAndTypes() {
        val boundedTranslator = BitVectorArithmeticTranslator(SmtQuery())
        val byteVar = SmtTermFactory.variable(SmtType.BV8, ResolvedPrimitiveType.BYTE, "byteVar")

        val plus = boundedTranslator.unary(UnaryExpr.Operator.PLUS, byteVar)
        assertEquals(SmtType.getBitVec(32), plus.smtType)
        assertEquals(ResolvedPrimitiveType.INT, plus.javaType)
        assertEquals("((_ sign_extend 24) byteVar)", plus.toString())

        val increment = boundedTranslator.unary(UnaryExpr.Operator.PREFIX_INCREMENT, byteVar)
        assertEquals(SmtType.getBitVec(8), increment.smtType)
        assertEquals(ResolvedPrimitiveType.BYTE, increment.javaType)
        assertTrue(increment.toString().contains("extract 7 0"), increment.toString())

        val unboundedTranslator = IntArithmeticTranslator(SmtQuery())
        val intByteVar = SmtTermFactory.variable(SmtType.INT, ResolvedPrimitiveType.BYTE, "byteVar")
        val intIncrement = unboundedTranslator.unary(UnaryExpr.Operator.PREFIX_INCREMENT, intByteVar)
        assertEquals(SmtType.INT, intIncrement.smtType)
        assertEquals(ResolvedPrimitiveType.BYTE, intIncrement.javaType)
        assertTrue(intIncrement.toString().contains("mod"), intIncrement.toString())
    }

    @Test
    fun nullThisAndSuperCarryTheObjectSort() {
        assertEquals(SmtType.JAVA_OBJECT, SmtTermFactory.makeNull().smtType)
        assertEquals(SmtType.JAVA_OBJECT, SmtTermFactory.makeThis().smtType)
        assertEquals(SmtType.JAVA_OBJECT, SmtTermFactory.makeSuper().smtType)
    }

    @Test
    fun unboundedNegativeLiteralsUseStandardSmtLibSyntax() {
        val translator = IntArithmeticTranslator(SmtQuery())
        val negativeInt = translator.makeInt(-1L)
        assertEquals("(- 1)", negativeInt.toString())
        assertEquals(SmtType.INT, negativeInt.smtType)
        assertEquals(ResolvedPrimitiveType.INT, negativeInt.javaType)

        val negativeLong = translator.makeLong(BigInteger.valueOf(-1))
        assertEquals("(- 1)", negativeLong.toString())
        assertEquals(SmtType.INT, negativeLong.smtType)
        assertEquals(ResolvedPrimitiveType.LONG, negativeLong.javaType)

        val minInt = translator.makeInt(BigInteger.valueOf(Int.MIN_VALUE.toLong()))
        assertEquals("(- 2147483648)", minInt.toString())
    }

    @Test
    fun unboundedUnaryOperatorsPreserveLongTypeMetadata() {
        val translator = IntArithmeticTranslator(SmtQuery())
        val longVar = SmtTermFactory.variable(SmtType.INT, ResolvedPrimitiveType.LONG, "longVar")
        for (operator in listOf(
            UnaryExpr.Operator.PLUS,
            UnaryExpr.Operator.MINUS,
            UnaryExpr.Operator.BITWISE_COMPLEMENT
        )) {
            val term = translator.unary(operator, longVar)
            assertEquals(ResolvedPrimitiveType.LONG, term.javaType, "operator $operator")
            assertEquals(SmtType.INT, term.smtType, "operator $operator")
            val cast = translator.cast(term, ResolvedPrimitiveType.INT)
            assertTrue(cast.toString().contains("mod"), "$operator cast to int must wrap: $cast")
        }
    }

    @Test
    fun quantifierBinderShadowsFieldWithADifferentType() {
        // Test.java declares a field `Object a`; the binder `int a` must shadow it.
        val result = parser.parseJmlExpression<Expression>("(\\forall int a; a > 0)")
        assertTrue(result.isSuccessful, "Error during parsing: ${result.problems}")
        val expr = result.result.get()
        expr.setParentNode(parent)
        val query = SmtQuery()
        val shadowed = SMTFacade.toSmt(expr, query, true)
        assertEquals("(forall ((a Int)) (> a 0))", shadowed.toString())
        assertEquals("", query.toString())
    }
}
