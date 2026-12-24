/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lsp.highlighting

import com.github.javaparser.*
import com.github.javaparser.GeneratedJavaParserConstants.CHARACTER_LITERAL
import com.github.javaparser.GeneratedJavaParserConstants.EOF
import com.github.javaparser.GeneratedJavaParserConstants.FALSE
import com.github.javaparser.GeneratedJavaParserConstants.STRING_LITERAL
import com.github.javaparser.GeneratedJavaParserConstants.TEXT_BLOCK_LITERAL
import com.github.javaparser.GeneratedJavaParserConstants.TRUE
import com.github.javaparser.jml.JmlDocSanitizer
import org.eclipse.lsp4j.SemanticTokens

/**
 *
 * @author Alexander Weigl
 * @version 1 (13.01.24)
 */
class JmlDocumentHighlighter : DocumentHighlighter {
    private fun analyzeJmlToken(result: SemanticTokensBuilder, tokens: List<Token>) {
        val sanitizer = JmlDocSanitizer(setOf())
        val text = sanitizer.asString(tokens, true)
        val lexer = GeneratedJavaParserTokenManager(
            SimpleCharStream(Providers.provider(text)),
            GeneratedJavaParserConstants.JML_MULTI_CONTRACT
        )

        do {
            val token = lexer.nextToken
            val tokenType = tokenType(token)
            if (tokenType != null) {
                result.add(token, tokenType, tokenModifier(token))
            }
        } while (token.kind != EOF)
    }

    private fun tokenType(token: Token): Int? {
        val cat = TokenTypes.getCategory(token.kind)
        return when (cat) {
            JavaToken.Category.COMMENT -> SupportedTokenTypes.COMMENT.ordinal

            JavaToken.Category.IDENTIFIER -> SupportedTokenTypes.VARIABLE.ordinal

            JavaToken.Category.KEYWORD -> SupportedTokenTypes.KEYWORD.ordinal

            JavaToken.Category.LITERAL -> when (token.kind) {
                STRING_LITERAL, TEXT_BLOCK_LITERAL, CHARACTER_LITERAL -> SupportedTokenTypes.STRING.ordinal
                TRUE, FALSE -> SupportedTokenTypes.KEYWORD.ordinal
                else -> SupportedTokenTypes.NUMBER.ordinal
            }

            else -> null
        }
    }

    private fun tokenModifier(token: Token): Int = when (token.kind) {
        else -> 0
    }

    override fun analyzeToken(text: String): SemanticTokens {
        val provider = Providers.provider(text)
        val lexer = GeneratedJavaParserTokenManager(SimpleCharStream(provider))
        val result = SemanticTokensBuilder()
        var token = lexer.nextToken
        val bag = mutableListOf<Token>()
        while (token != null && token.kind != EOF) {
            when (token.kind) {
                GeneratedJavaParserConstants.JML_LINE_COMMENT,
                GeneratedJavaParserConstants.JML_BLOCK_COMMENT -> {
                    bag.add(token)
                }
            }
            token = lexer.nextToken
        }
        analyzeJmlToken(result, bag)
        return SemanticTokens(result.data)
    }
}
