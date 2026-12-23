/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.smt.solver

import io.github.jmltoolkit.smt.model.SAtom
import io.github.jmltoolkit.smt.model.SExpr
import io.github.jmltoolkit.smt.model.SList
import java.io.IOException
import java.io.PushbackReader
import java.io.Reader
import java.io.StringReader
import java.math.BigDecimal
import java.math.BigInteger

/**
 * Incremental parser for the SMT-LIB 2 s-expression syntax used in solver
 * responses, e.g. `unsat`, `(error "boom")` or `(get-value ((x (- 7))))`.
 *
 * The parser follows SMT-LIB lexical rules:
 *  * simple symbols (`_i`, `__RAND_1`, `<=?`, `$field.name`, `(- ...)` operators)
 *    and quoted symbols (`|my sym|`),
 *  * numerals (arbitrary precision; never truncated to `Int`), decimals (`1.5`),
 *    and bit-vector literals (`#x1f`, `#b101`),
 *  * string literals with `""` escaping a quote,
 *  * `;` line comments and arbitrary whitespace between tokens.
 *
 * A negative numeral is the SMT-LIB list `(- 7)` and is parsed as a list, not as
 * a single atom. End of input is signalled internally with `-1` (never a
 * character sentinel).
 */
object SExprParser {
    /**
     * Parses a single s-expression from [input].
     *
     * This is a one-shot convenience overload: trailing forms are ignored. Use
     * [parseAll] or [parse] on a persistent [PushbackReader] to read several forms.
     *
     * @return the parsed expression, or `null` when [input] contains only whitespace/comments
     */
    @Throws(IOException::class)
    fun parse(input: String): SExpr? = parse(PushbackReader(StringReader(input), 2))

    /**
     * Parses a single s-expression from [reader]. The reader is wrapped in a
     * fresh [PushbackReader], so characters after the first form are not
     * preserved for later calls on the same stream (this overload is one-shot).
     * For incremental parsing pass a persistent [PushbackReader] directly.
     *
     * @return the parsed expression, or `null` at end of input
     */
    @Throws(IOException::class)
    fun parse(reader: Reader): SExpr? = parse(PushbackReader(reader, 2))

    /**
     * Parses the next s-expression from the persistent [reader], leaving the
     * remaining input buffered for subsequent calls.
     *
     * @return the parsed expression, or `null` at end of input
     * @throws IllegalArgumentException on malformed input
     */
    @Throws(IOException::class)
    fun parse(reader: PushbackReader): SExpr? = parseExpr(reader)

    /**
     * Parses all s-expressions in [input], e.g. the multiple answers of a solver
     * session.
     */
    @Throws(IOException::class)
    fun parseAll(input: Reader): List<SExpr> {
        val reader = PushbackReader(input, 2)
        val expressions = ArrayList<SExpr>()
        while (true) {
            val expression = parse(reader) ?: break
            expressions.add(expression)
        }
        return expressions
    }

    private sealed interface Token
    private object LeftParen : Token
    private object RightParen : Token
    private data class AtomToken(val text: String) : Token

    @Throws(IOException::class)
    private fun parseExpr(reader: PushbackReader): SExpr? =
        when (val token = nextToken(reader)) {
            null -> null
            LeftParen -> parseList(reader)
            RightParen -> throw IllegalArgumentException("Unexpected ')'")
            is AtomToken -> SAtom(null, null, token.text)
        }

    @Throws(IOException::class)
    private fun parseList(reader: PushbackReader): SList {
        val elements = ArrayList<SExpr>()
        while (true) {
            when (val token = nextToken(reader)) {
                null -> throw IllegalArgumentException("Unterminated list: expected ')'")
                RightParen -> return SList(null, null, elements)
                LeftParen -> elements.add(parseList(reader))
                is AtomToken -> elements.add(SAtom(null, null, token.text))
            }
        }
    }

    @Throws(IOException::class)
    private fun nextToken(reader: PushbackReader): Token? {
        while (true) {
            val c = reader.read()
            if (c == -1) return null
            if (Character.isWhitespace(c)) continue
            if (c == ';'.code) {
                skipLineComment(reader)
                continue
            }
            return when (c) {
                '('.code -> LeftParen
                ')'.code -> RightParen
                '"'.code -> AtomToken(readString(reader))
                '|'.code -> AtomToken(readQuotedSymbol(reader))
                else -> AtomToken(readAtom(reader, c))
            }
        }
    }

    @Throws(IOException::class)
    private fun skipLineComment(reader: PushbackReader) {
        while (true) {
            val c = reader.read()
            if (c == -1 || c == '\n'.code) return
        }
    }

    @Throws(IOException::class)
    private fun readString(reader: PushbackReader): String {
        val sb = StringBuilder("\"")
        while (true) {
            val c = reader.read()
            if (c == -1) throw IllegalArgumentException("Unterminated string literal")
            val ch = c.toChar()
            sb.append(ch)
            if (ch == '"') {
                val next = reader.read()
                if (next == '"'.code) {
                    // `""` is an escaped quote inside an SMT-LIB string literal.
                    sb.append('"')
                    continue
                }
                expectDelimiterOrPushBack(reader, next, "string literal")
                return sb.toString()
            }
        }
    }

    @Throws(IOException::class)
    private fun readQuotedSymbol(reader: PushbackReader): String {
        val sb = StringBuilder("|")
        while (true) {
            val c = reader.read()
            if (c == -1) throw IllegalArgumentException("Unterminated quoted symbol")
            val ch = c.toChar()
            if (ch == '|') {
                sb.append(ch)
                expectDelimiterOrPushBack(reader, reader.read(), "quoted symbol")
                return sb.toString()
            }
            sb.append(ch)
        }
    }

    @Throws(IOException::class)
    private fun expectDelimiterOrPushBack(reader: PushbackReader, next: Int, what: String) {
        if (next == -1) return
        if (!isDelimiter(next)) {
            throw IllegalArgumentException(
                "Unexpected character '${next.toChar()}' after $what"
            )
        }
        reader.unread(next)
    }

    @Throws(IOException::class)
    private fun readAtom(reader: PushbackReader, first: Int): String {
        val sb = StringBuilder()
        sb.append(first.toChar())
        while (true) {
            val c = reader.read()
            if (c == -1) break
            if (isDelimiter(c)) {
                reader.unread(c)
                break
            }
            sb.append(c.toChar())
        }
        val token = sb.toString()
        validateAtom(token)
        return token
    }

    private fun validateAtom(token: String) {
        val first = token[0]
        when {
            first.isDigit() -> {
                if (NUMERAL.matches(token)) {
                    // Validate arbitrary-precision numerals (never overflow Int).
                    BigInteger(token)
                } else if (DECIMAL.matches(token)) {
                    BigDecimal(token)
                } else {
                    throw IllegalArgumentException("Invalid numeral or decimal literal: $token")
                }
            }

            first == '#' -> {
                if (!HEX_LITERAL.matches(token) && !BIN_LITERAL.matches(token)) {
                    throw IllegalArgumentException("Invalid bit-vector literal: $token")
                }
            }

            first == ':' -> {
                if (token.length == 1 || !token.substring(1).all { isSimpleSymbolChar(it) }) {
                    throw IllegalArgumentException("Invalid keyword: $token")
                }
            }

            isSimpleSymbolChar(first) -> {
                if (!token.all { isSimpleSymbolChar(it) }) {
                    throw IllegalArgumentException("Invalid symbol: $token")
                }
            }

            else -> throw IllegalArgumentException("Unexpected character: $first ($token)")
        }
    }

    private fun isDelimiter(c: Int): Boolean =
        c == '('.code || c == ')'.code || c == ';'.code || Character.isWhitespace(c)

    private fun isSimpleSymbolChar(ch: Char): Boolean =
        ch.isLetterOrDigit() || ch in SIMPLE_SYMBOL_CHARS

    private const val SIMPLE_SYMBOL_CHARS = "~!@$%^&*_-+=<>.?/"

    private val NUMERAL = Regex("[0-9]+")
    private val DECIMAL = Regex("[0-9]+\\.[0-9]+")
    private val HEX_LITERAL = Regex("#x[0-9a-fA-F]+")
    private val BIN_LITERAL = Regex("#b[01]+")
}
