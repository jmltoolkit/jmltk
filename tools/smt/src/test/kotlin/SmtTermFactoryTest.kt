/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
import com.github.javaparser.resolution.types.ResolvedPrimitiveType
import io.github.jmltoolkit.smt.SmtTermFactory
import io.github.jmltoolkit.smt.model.SmtType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.math.BigInteger

class SmtTermFactoryTest {
    @Test
    fun negativeIntegerLiteralsUseStandardSmtLibSyntax() {
        val negative = SmtTermFactory.makeInt("-7")
        assertEquals("(- 7)", negative.toString())
        assertEquals(SmtType.INT, negative.smtType)
        assertEquals("(- 7)", SmtTermFactory.intValue(-7L).toString())
        assertEquals("((_ int2bv 32) (- 7))", SmtTermFactory.makeBitvector(32, -7L).toString())
        assertEquals(
            "(- 2147483648)",
            SmtTermFactory.intValue(BigInteger.valueOf(-2147483648L)).toString()
        )
    }

    @Test
    fun invalidIntegerStringsAreRejected() {
        assertThrows(IllegalArgumentException::class.java) { SmtTermFactory.makeInt("not-a-number") }
        assertThrows(IllegalArgumentException::class.java) { SmtTermFactory.makeInt("1.5") }
        assertThrows(IllegalArgumentException::class.java) { SmtTermFactory.makeInt("-") }
    }

    @Test
    fun divisionAndRemainderTruncateTowardZero() {
        val left = SmtTermFactory.makeInt("7")
        val right = SmtTermFactory.makeInt("2")
        assertEquals(
            "(ite (>= 7 0) (div 7 2) (- 0 (div (- 0 7) 2)))",
            SmtTermFactory.jdivide(left, right).toString()
        )
        assertEquals(
            "(ite (>= 7 0) (mod 7 2) (- 0 (mod (- 0 7) 2)))",
            SmtTermFactory.jremainder(left, right).toString()
        )
    }

    @Test
    fun floatingPointOperationsUseSmtLibSorts() {
        val one = SmtTermFactory.fpDoubleLiteral(1.0)
        val two = SmtTermFactory.fpDoubleLiteral(2.0)
        val sum = SmtTermFactory.add(one, two)
        assertEquals(SmtType.FP64, sum.smtType)
        assertTrue(sum.toString().startsWith("(fp.add RNE "), sum.toString())
        val equality = SmtTermFactory.fpEquals(one, one)
        assertEquals(SmtType.BOOL, equality.smtType)
        assertTrue(equality.toString().startsWith("(fp.eq "), equality.toString())
        val remainder = SmtTermFactory.fpRemainder(one, two)
        assertEquals(SmtType.FP64, remainder.smtType)
        assertTrue(remainder.toString().contains("fp.rem"), remainder.toString())
    }

    @Test
    fun rawSymbolAndUnsupportedSortsAreRejectedByTypeRendering() {
        assertThrows(RuntimeException::class.java) { SmtTermFactory.type(SmtType.SYMBOL) }
        assertEquals("Int", SmtTermFactory.type(SmtType.INT).toString())
    }

    @Test
    fun retypeCopiesInsteadOfMutatingSharedAtoms() {
        val atom = SmtTermFactory.intValue(7)
        val typed = SmtTermFactory.retype(atom, ResolvedPrimitiveType.LONG, SmtType.INT)
        assertTrue(typed !== atom)
        assertEquals(ResolvedPrimitiveType.INT, atom.javaType)
        assertEquals(ResolvedPrimitiveType.LONG, typed.javaType)
        assertEquals("7", typed.toString())
    }
}
