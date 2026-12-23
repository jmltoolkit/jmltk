/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lsp.highlighting

import com.github.javaparser.Token
import org.eclipse.lsp4j.*

/**
 *
 * @author Alexander Weigl
 * @version 1 (04.02.24)
 */

interface DocumentHighlighter {
    fun analyzeToken(text: String): SemanticTokens
}

enum class SupportedTokenTypes(val kind: String) {
    COMMENT(SemanticTokenTypes.Comment),
    VARIABLE(SemanticTokenTypes.Variable),
    KEYWORD(SemanticTokenTypes.Keyword),
    STRING(SemanticTokenTypes.String),
    NUMBER(SemanticTokenTypes.Number),
    OPERATOR(SemanticTokenTypes.Operator),
    MODIFIER(SemanticTokenTypes.Modifier),
}

enum class SupportedTokenModifier(val kind: String) {
    DECLARATION(SemanticTokenModifiers.Declaration),
    DOCUMENTATION(SemanticTokenModifiers.Documentation),
    DEPRECATED(SemanticTokenModifiers.Deprecated),
    STATIC(SemanticTokenModifiers.Static),
}

private val Token.asRange: Range
    get() = Range(Position(beginLine, beginColumn), Position(endLine, endColumn))

val tokenTypes = SupportedTokenTypes.entries.map { it.kind }
val tokenModifiers = SupportedTokenModifier.entries.map { it.kind }
val LEGEND: SemanticTokensLegend = SemanticTokensLegend(tokenTypes, tokenModifiers)

/*
    There are different ways how the position of a token can be expressed in a file.
    Absolute positions or relative positions. The protocol for the token format relative uses
    relative positions, because most tokens remain stable relative to each other when edits
    are made in a file. This simplifies the computation of a delta if a server supports it.
    So each token is represented using 5 integers. A specific token i in the file consists
    of the following array indices:

    at index 5*i - deltaLine: token line number, relative to the previous token
    at index 5*i+1 - deltaStart: token start character, relative to the previous token (relative to 0 or the previous
    token’s start if they are on the same line)
    at index 5*i+2 - length: the length of the token.
    at index 5*i+3 - tokenType: will be looked up in SemanticTokensLegend.tokenTypes. We currently ask that tokenType < 65536.
    at index 5*i+4 - tokenModifiers: each set bit will be looked up in SemanticTokensLegend.tokenModifiers

    LSP semantic token positions are UTF-16 code units (Kotlin `String.length`), and every
    token must be contained in one line: a multi-line block comment is split into one token
    per line segment.
 */
data class SemanticTokensBuilder(val data: ArrayList<Int> = ArrayList(4096)) {
    private var lastLineStart = 0
    private var lastColumnStart = 0

    fun add(tok: Token, tokenType: Int, modifiers: Int) {
        // Conversion from jmltk to lsp:
        //   line - 1
        //   column - 1
        addToken(tok.beginLine - 1, tok.beginColumn - 1, tok.image, tokenType, modifiers)
    }

    /**
     * Adds a token whose text may span several lines. Emits one line-bounded token per
     * non-empty line segment (the first segment starts at [beginColumn], continuation
     * segments at column 0); the length is the UTF-16 length of that segment.
     */
    fun addToken(beginLine: Int, beginColumn: Int, text: String, tokenType: Int, modifiers: Int) {
        val segments = text.split("\n")
        segments.forEachIndexed { index, raw ->
            val segment = raw.removeSuffix("\r")
            if (segment.isNotEmpty()) {
                add(
                    beginLine + index,
                    if (index == 0) beginColumn else 0,
                    segment.length,
                    tokenType,
                    modifiers
                )
            }
        }
    }

    fun add(beginLine: Int, beginColumn: Int, length: Int, tokenType: Int, modifiers: Int) {
        data.ensureCapacity(data.size + 5)
        if (beginLine != lastLineStart) {
            lastColumnStart = 0
        }

        data.add(beginLine - lastLineStart)
        data.add(beginColumn - lastColumnStart)
        data.add(length)
        data.add(tokenType)
        data.add(modifiers)

        lastLineStart = beginLine
        lastColumnStart = beginColumn
    }
}
