/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.smt.solver

import io.github.jmltoolkit.smt.model.SAtom
import io.github.jmltoolkit.smt.model.SList
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.PushbackReader
import java.io.StringReader

class SExprParserTest {
    private fun parse(input: String) = SExprParser.parse(input)

    @Test
    fun unaryMinusIsAListNotANegativeNumber() {
        val expr = parse("(- 7)")
        assertInstanceOf(SList::class.java, expr)
        assertEquals("(- 7)", expr.toString())
        val list = expr as SList
        assertEquals("-", (list.get(0) as SAtom).value)
        assertEquals("7", (list.get(1) as SAtom).value)

        val application = parse("(- x)")
        assertEquals("(- x)", application.toString())
        assertInstanceOf(SList::class.java, application)
    }

    @Test
    fun largeNumeralsAreNotTruncatedToInt() {
        assertEquals("2147483649", parse("2147483649").toString())
        assertEquals("123456789012345678901234567890", parse("123456789012345678901234567890").toString())
        assertEquals("(- 2147483648)", parse("(- 2147483648)").toString())
    }

    @Test
    fun bitVectorAndDecimalLiteralsAreLexedCompletely() {
        assertEquals("#x1f", parse("#x1f").toString())
        assertEquals("#b101", parse("#b101").toString())
        assertEquals("1.5", parse("1.5").toString())
        assertEquals("0.000001", parse("0.000001").toString())
        assertEquals(
            "(bvadd #x1f #b101)",
            parse("(bvadd #x1f #b101)").toString()
        )
    }

    @Test
    fun symbolsIncludeSimpleCharsAndQuotedSymbols() {
        assertEquals("_i", parse("_i").toString())
        assertEquals("__RAND_1", parse("__RAND_1").toString())
        assertEquals("|my sym|", parse("|my sym|").toString())
        assertEquals("<=?", parse("<=?").toString())
        assertEquals("\$field.name", parse("\$field.name").toString())
        assertEquals(
            "(declare-const |a b| Int)",
            parse("(declare-const |a b| Int)").toString()
        )
    }

    @Test
    fun stringsEscapeQuotesByDoubling() {
        assertEquals("\"a\"\"b\"", parse("\"a\"\"b\"").toString())
        assertEquals("\"hello world\"", parse("(\"hello world\")").toString().removePrefix("(").removeSuffix(")"))
    }

    @Test
    fun nestedListsAndCommentsParse() {
        val expr = parse("; leading comment\n(assert (and (= a\n  1) (> b 2))) ; trailing")
        assertEquals("(assert (and (= a 1) (> b 2)))", expr.toString())
    }

    @Test
    fun parseAllReadsEveryForm() {
        val forms = SExprParser.parseAll(StringReader("sat\n(unsat)\n\n42"))
        assertEquals(listOf("sat", "(unsat)", "42"), forms.map { it.toString() })
    }

    @Test
    fun incrementalParsingUsesTheSamePushbackReader() {
        val reader = PushbackReader(StringReader("unsat\nsat\n"), 2)
        assertEquals("unsat", SExprParser.parse(reader).toString())
        assertEquals("sat", SExprParser.parse(reader).toString())
        assertNull(SExprParser.parse(reader))
    }

    @Test
    fun emptyInputReturnsNull() {
        assertNull(parse(""))
        assertNull(parse("  ; only a comment\n"))
        assertTrue(SExprParser.parseAll(StringReader("   ")).isEmpty())
    }

    @Test
    fun malformedInputIsRejected() {
        assertThrows(IllegalArgumentException::class.java) { parse("(a") }
        assertThrows(IllegalArgumentException::class.java) { parse(")") }
        assertThrows(IllegalArgumentException::class.java) { parse("\"unterminated") }
        assertThrows(IllegalArgumentException::class.java) { parse("|unterminated") }
        assertThrows(IllegalArgumentException::class.java) { parse("12x") }
        assertThrows(IllegalArgumentException::class.java) { parse("#xzz") }
        assertThrows(IllegalArgumentException::class.java) { parse("#q1") }
        assertThrows(IllegalArgumentException::class.java) { parse("1.") }
        assertThrows(IllegalArgumentException::class.java) { parse("]") }
    }
}
