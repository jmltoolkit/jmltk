/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lsp

import com.google.common.truth.Truth.assertThat
import org.eclipse.lsp4j.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path

class ServerCapabilitiesTest {
    @Test
    fun `advertises only implemented capabilities`(@TempDir dir: Path) {
        val server = JmlLanguageServer()
        server.connect(TestUtilities.EmptyLanguageClient())
        val capabilities = server.initialize(
            InitializeParams().apply {
                rootUri = dir.toUri().toString()
                capabilities = ClientCapabilities()
            }
        ).get().capabilities

        assertThat(capabilities.foldingRangeProvider).isNotNull()
        assertThat(capabilities.workspaceSymbolProvider).isNull()
    }

    @Test
    fun `the KeY command is offered for java documents only`() {
        val service = JmlLanguageServer().jmlTextDocumentService
        assertThat(service.universalCommands(Uri("file:///A.java"))).hasSize(1)
        assertThat(service.universalCommands(Uri("file:///project.key"))).isEmpty()
    }
}
