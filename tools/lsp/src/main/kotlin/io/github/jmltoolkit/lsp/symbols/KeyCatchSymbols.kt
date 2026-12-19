/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lsp.symbols

import de.uka.ilkd.key.nparser.JavaKeYParser
import de.uka.ilkd.key.nparser.JavaKeYParserBaseVisitor
import de.uka.ilkd.key.nparser.ParsingFacade
import io.github.jmltoolkit.lsp.Uri
import org.antlr.v4.runtime.CharStreams
import org.antlr.v4.runtime.ParserRuleContext
import org.antlr.v4.runtime.Token
import org.antlr.v4.runtime.tree.ParseTree
import org.eclipse.lsp4j.*
import org.eclipse.lsp4j.jsonrpc.messages.Either

private val Token.asRange: Range
    get() = Range(asStartPosition, asStopPosition)
private val Token.asStopPosition: Position
    get() = Position(line - 1, charPositionInLine + (stopIndex - startIndex) + 1)
private val Token.asStartPosition: Position
    get() = Position(line - 1, charPositionInLine)
private val ParserRuleContext.asRange: Range
    get() = Range(start.asStartPosition, stop.asStopPosition)

/**
 *
 * @author Alexander Weigl
 * @version 1 (04.02.24)
 */
class KeyCatchSymbols(private val uri: Uri, private val text: String? = null) {
    fun run(): MutableList<Either<SymbolInformation, DocumentSymbol>> {
        val file = text?.let { ParsingFacade.parseFile(CharStreams.fromString(it)) }
            ?: ParsingFacade.parseFile(uri.path)
        val ctx = ParsingFacade.getParseRuleContext(file)
        val v = Visitor()
        val l = ctx.accept(v)
        return l.map { Either.forRight<SymbolInformation, DocumentSymbol>(it) }.toMutableList()
    }

    private class Visitor : JavaKeYParserBaseVisitor<List<DocumentSymbol>>() {
        override fun visitFile(ctx: JavaKeYParser.FileContext): List<DocumentSymbol> = acceptAll(ctx.children.orEmpty())

        @JvmName("acceptAllPt")
        private fun acceptAll(children: List<ParseTree>): List<DocumentSymbol> =
            children.filterIsInstance<ParserRuleContext>()
                .flatMap { it.accept(this) }.toMutableList()

        private fun acceptAll(children: List<ParserRuleContext>): MutableList<DocumentSymbol> =
            children.flatMap { it.accept(this) }.toMutableList()

        override fun visitDecls(ctx: JavaKeYParser.DeclsContext): List<DocumentSymbol> = acceptAll(ctx.children.orEmpty())

        override fun visitSort_decls(ctx: JavaKeYParser.Sort_declsContext) = listOf(
            DocumentSymbol(
                "Sorts", SymbolKind.Namespace, ctx.asRange,
                ctx.asRange,
                null,
                acceptAll(ctx.one_sort_decl())
            )
        )

        override fun visitOne_sort_decl(ctx: JavaKeYParser.One_sort_declContext): List<DocumentSymbol> =
            ctx.sortIds.simple_ident_dots_with_docs().flatMap {
                symbol(it.text, SymbolKind.Class, it.asRange, it.asRange, ctx.doc?.text)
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

        override fun visitPreferences(ctx: JavaKeYParser.PreferencesContext): List<DocumentSymbol> =
            symbol("Preferences", SymbolKind.String, ctx.asRange, ctx.KEYSETTINGS().symbol.asRange, ctx.text)

        override fun visitFunc_decls(ctx: JavaKeYParser.Func_declsContext) = symbol(
            "Functions", SymbolKind.Function,
            ctx.asRange, ctx.asRange, null,
            acceptAll(ctx.func_decl())
        )

        override fun visitFunc_decl(ctx: JavaKeYParser.Func_declContext): List<DocumentSymbol> =
            symbol(ctx.func_name.text, SymbolKind.Function, ctx.asRange, ctx.asRange, ctx.retSort.text)

        override fun visitPred_decls(ctx: JavaKeYParser.Pred_declsContext) = symbol(
            "Predicates", SymbolKind.Namespace,
            ctx.asRange, ctx.asRange, null,
            acceptAll(ctx.pred_decl())
        )

        override fun visitPred_decl(ctx: JavaKeYParser.Pred_declContext): List<DocumentSymbol> =
            symbol(ctx.pred_name.text, SymbolKind.Function, ctx.asRange, ctx.asRange)

        override fun visitSchema_var_decls(ctx: JavaKeYParser.Schema_var_declsContext): List<DocumentSymbol> =
            emptyList()

        override fun visitRulesOrAxioms(ctx: JavaKeYParser.RulesOrAxiomsContext) = symbol(
            (if (ctx.RULES() != null) "Rules" else "Axioms") + " ${ctx.choices.text}",
            SymbolKind.Namespace, ctx.asRange, ctx.asRange, ctx.doc?.text,
            acceptAll(ctx.taclet())
        )

        override fun visitTaclet(ctx: JavaKeYParser.TacletContext): List<DocumentSymbol> =
            symbol(ctx.name.text, SymbolKind.Method, ctx.asRange, ctx.asRange)
    }
}
