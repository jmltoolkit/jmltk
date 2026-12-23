/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lsp.symbols

import de.uka.ilkd.key.nparser.JavaKeYParser
import de.uka.ilkd.key.nparser.JavaKeYParserBaseVisitor
import de.uka.ilkd.key.nparser.ParsingFacade
import io.github.jmltoolkit.lsp.Uri
import io.github.jmltoolkit.lsp.utf16Column
import org.antlr.v4.runtime.CharStreams
import org.antlr.v4.runtime.ParserRuleContext
import org.antlr.v4.runtime.Token
import org.antlr.v4.runtime.tree.ParseTree
import org.eclipse.lsp4j.*
import org.eclipse.lsp4j.jsonrpc.messages.Either
import org.tinylog.kotlin.Logger
import kotlin.io.path.readText

/**
 * Collects document symbols from a KeY `.key` file with ANTLR.
 *
 * ANTLR's `charPositionInLine` counts Unicode code points, while LSP positions use UTF-16
 * code units, so token columns are converted against the source lines. Incomplete files
 * and parser error recovery can produce tokens/contexts without a stop token or visitor
 * results that are `null`; those are handled defensively with zero-width valid ranges.
 */
class KeyCatchSymbols(private val uri: Uri, private val text: String? = null) {
    fun run(): MutableList<Either<SymbolInformation, DocumentSymbol>> {
        val source = text ?: runCatching { uri.path.readText() }.getOrNull() ?: return mutableListOf()
        return try {
            val file = ParsingFacade.parseFile(CharStreams.fromString(source))
            val ctx = ParsingFacade.getParseRuleContext(file)
            val v = Visitor(Ranges(source.split("\n")))
            val l: List<DocumentSymbol>? = ctx?.accept(v)
            l.orEmpty().map { Either.forRight<SymbolInformation, DocumentSymbol>(it) }.toMutableList()
        } catch (e: Exception) {
            Logger.debug(e) { "cannot collect document symbols for $uri" }
            mutableListOf()
        }
    }

    private class Ranges(private val lines: List<String>) {
        private fun tokenStart(token: Token?): Position? {
            if (token == null) return null
            val line = token.line - 1
            val column = lines.getOrNull(line)?.let { utf16Column(it, token.charPositionInLine) }
                ?: token.charPositionInLine
            return Position(line.coerceAtLeast(0), column.coerceAtLeast(0))
        }

        private fun tokenRange(token: Token?): Range? {
            val token = token ?: return null
            val start = tokenStart(token) ?: return null
            val tokenText = token.text ?: return Range(start, start)
            val segments = tokenText.split("\n")
            val end = if (segments.size == 1) {
                Position(start.line, start.character + tokenText.length)
            } else {
                Position(start.line + segments.size - 1, segments.last().removeSuffix("\r").length)
            }
            return Range(start, end)
        }

        fun tokenRangeOrZero(token: Token?): Range =
            tokenRange(token) ?: Range(Position(0, 0), Position(0, 0))

        fun contextRange(ctx: ParserRuleContext?): Range {
            ctx ?: return Range(Position(0, 0), Position(0, 0))
            val start = tokenStart(ctx.start) ?: Position(0, 0)
            val end = tokenRange(ctx.stop)?.end ?: start
            return Range(start, end)
        }
    }

    private class Visitor(private val ranges: Ranges) : JavaKeYParserBaseVisitor<List<DocumentSymbol>>() {
        override fun visitFile(ctx: JavaKeYParser.FileContext): List<DocumentSymbol> =
            acceptAll(ctx.children.orEmpty())

        @JvmName("acceptAllPt")
        private fun acceptAll(children: List<ParseTree>): List<DocumentSymbol> =
            children.filterIsInstance<ParserRuleContext>()
                .flatMap { child -> child.accept(this) ?: emptyList() }

        private fun acceptAll(children: List<ParserRuleContext>): MutableList<DocumentSymbol> =
            children.flatMap { child -> child.accept(this) ?: emptyList() }.toMutableList()

        override fun visitDecls(ctx: JavaKeYParser.DeclsContext): List<DocumentSymbol> =
            acceptAll(ctx.children.orEmpty())

        override fun visitSort_decls(ctx: JavaKeYParser.Sort_declsContext) = listOf(
            DocumentSymbol(
                "Sorts", SymbolKind.Namespace, ranges.contextRange(ctx),
                ranges.contextRange(ctx),
                null,
                acceptAll(ctx.one_sort_decl().orEmpty())
            )
        )

        override fun visitOne_sort_decl(ctx: JavaKeYParser.One_sort_declContext): List<DocumentSymbol> =
            ctx.sortIds?.simple_ident_dots_with_docs().orEmpty().flatMap {
                val range = ranges.contextRange(it)
                symbol(it.text ?: "", SymbolKind.Class, range, range, ctx.doc?.text)
            }

        private fun symbol(
            name: String,
            kind: SymbolKind,
            range: Range,
            selectionRange: Range,
            detail: String? = null,
            children: MutableList<DocumentSymbol>? = null
        ): List<DocumentSymbol> = listOf(
            DocumentSymbol(name, kind, range, selectionRange, detail, children)
        )

        override fun visitPreferences(ctx: JavaKeYParser.PreferencesContext): List<DocumentSymbol> {
            val range = ranges.contextRange(ctx)
            val keyword = ctx.KEYSETTINGS()?.symbol?.let { ranges.tokenRangeOrZero(it) } ?: range
            return symbol("Preferences", SymbolKind.String, range, keyword, ctx.text)
        }

        override fun visitFunc_decls(ctx: JavaKeYParser.Func_declsContext) = symbol(
            "Functions", SymbolKind.Function,
            ranges.contextRange(ctx), ranges.contextRange(ctx), null,
            acceptAll(ctx.func_decl().orEmpty())
        )

        override fun visitFunc_decl(ctx: JavaKeYParser.Func_declContext): List<DocumentSymbol> =
            symbol(
                ctx.func_name?.text ?: "",
                SymbolKind.Function,
                ranges.contextRange(ctx),
                ranges.contextRange(ctx.func_name),
                ctx.retSort?.text
            )

        override fun visitPred_decls(ctx: JavaKeYParser.Pred_declsContext) = symbol(
            "Predicates", SymbolKind.Namespace,
            ranges.contextRange(ctx), ranges.contextRange(ctx), null,
            acceptAll(ctx.pred_decl().orEmpty())
        )

        override fun visitPred_decl(ctx: JavaKeYParser.Pred_declContext): List<DocumentSymbol> =
            symbol(
                ctx.pred_name?.text ?: "",
                SymbolKind.Function,
                ranges.contextRange(ctx),
                ranges.contextRange(ctx.pred_name)
            )

        override fun visitSchema_var_decls(ctx: JavaKeYParser.Schema_var_declsContext): List<DocumentSymbol> =
            emptyList()

        override fun visitRulesOrAxioms(ctx: JavaKeYParser.RulesOrAxiomsContext) = symbol(
            (if (ctx.RULES() != null) "Rules" else "Axioms") + " ${ctx.choices?.text ?: ""}",
            SymbolKind.Namespace, ranges.contextRange(ctx), ranges.contextRange(ctx), ctx.doc?.text,
            acceptAll(ctx.taclet().orEmpty())
        )

        override fun visitTaclet(ctx: JavaKeYParser.TacletContext): List<DocumentSymbol> =
            symbol(
                ctx.name?.text ?: "",
                SymbolKind.Method,
                ranges.contextRange(ctx),
                ranges.tokenRangeOrZero(ctx.name)
            )
    }
}
