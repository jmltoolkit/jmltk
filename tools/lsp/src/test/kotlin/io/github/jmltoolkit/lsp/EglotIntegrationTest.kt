/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lsp

import com.google.common.truth.Truth.assertThat
import org.eclipse.lsp4j.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import java.io.File

/**
 * Integration tests simulating an Eglot (Emacs LSP client) session against the workspace
 * fixtures: real hover content, declaration links, document-symbol updates after edits,
 * and semantic tokens. Each test gets a fresh server whose watcher is closed by
 * [TestUtilities].
 */
class EglotIntegrationTest : TestUtilities() {

    private fun open(file: File, text: String = file.readText()): String {
        val uri = file.toUri
        docService.didOpen(DidOpenTextDocumentParams(TextDocumentItem(uri, "java", 1, text)))
        return uri
    }

    private fun close(uri: String) {
        docService.didClose(DidCloseTextDocumentParams(TextDocumentIdentifier(uri)))
    }

    @ParameterizedTest
    @CsvSource(
        """
        16,39
        6,19
        18,14
        16,13
        47,18
        91,23
        90,10"""
    )
    fun testHover(line: Int, column: Int) {
        val stackFile = File(workspace, "Stack.java")
        val uri = open(stackFile)
        try {
            val hover = docService.hover(
                HoverParams(TextDocumentIdentifier(uri), Position(line, column))
            ).get()
            assertThat(hover).isNotNull()
            val text = hover!!.contents.right.value
            assertThat(text).isNotEmpty()
        } finally {
            close(uri)
        }
    }

    @Test
    fun testEglotDocumentChange() {
        val stackFile = File(workspace, "Stack.java")
        val originalText = stackFile.readText()
        val uri = open(stackFile, originalText)
        try {
            val modifiedText = originalText
                .replace("class Stack", "class ChangedStack")
                .replace("public Stack(", "public ChangedStack(")
            docService.didChange(
                DidChangeTextDocumentParams(
                    VersionedTextDocumentIdentifier(uri, 2),
                    listOf(TextDocumentContentChangeEvent().apply { text = modifiedText })
                )
            )
            val names = docService.documentSymbol(DocumentSymbolParams(TextDocumentIdentifier(uri))).get()
                .mapNotNull { it.right }
                .flatMap { flatten(it) }
            assertThat(names).contains("ChangedStack")
            assertThat(names).doesNotContain("Stack")
        } finally {
            close(uri)
        }
    }

    @Test
    fun testEglotDeclaration() {
        val stackFile = File(workspace, "Stack.java")
        val text = stackFile.readText()
        val uri = open(stackFile, text)
        try {
            val lineIndex = text.lines().indexOfFirst { it.contains("elements = new int") }
            val column = text.lines()[lineIndex].indexOf("elements")
            val result = docService.declaration(
                DeclarationParams(TextDocumentIdentifier(uri), Position(lineIndex, column))
            ).get()
            assertThat(result.isRight).isTrue()
            val links = result.right
            assertThat(links).isNotEmpty()
            assertThat(links.first().targetUri).isEqualTo(uri)
            assertThat(links.first().targetRange.start.line).isAtLeast(0)
        } finally {
            close(uri)
        }
    }

    private fun flatten(symbol: DocumentSymbol): List<String> =
        listOf(symbol.name) + symbol.children.orEmpty().flatMap { flatten(it) }

    @Test
    fun testFullSemanticTokens() {
        val stackFile = File(workspace, "Stack.java")
        val keyFile = File(workspace, "test.key")
        val stackUri = open(stackFile)
        val keyUri = open(keyFile, keyFile.readText())
        try {
            val tokensJml = docService.semanticTokensFull(
                SemanticTokensParams(TextDocumentIdentifier(stackUri))
            ).get()
            assertThat(tokensJml.data).isNotEmpty()
            assertThat(tokensJml.data.size % 5).isEqualTo(0)

            val tokensKey = docService.semanticTokensFull(
                SemanticTokensParams(TextDocumentIdentifier(keyUri))
            ).get()
            assertThat(tokensKey.data).isNotEmpty()
            assertThat(tokensKey.data.size % 5).isEqualTo(0)
        } finally {
            close(stackUri)
            close(keyUri)
        }
    }
}
