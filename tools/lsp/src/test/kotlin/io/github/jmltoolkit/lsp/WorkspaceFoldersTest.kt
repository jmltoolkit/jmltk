/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lsp

import com.google.common.truth.Truth.assertThat
import org.eclipse.lsp4j.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

class WorkspaceFoldersTest {
    private fun server(
        vararg folders: Path,
        options: Any? = null,
        rootUri: Path? = null,
    ): JmlLanguageServer {
        val server = JmlLanguageServer()
        server.connect(RecordingClient())
        val initialize = InitializeParams().apply {
            if (folders.isNotEmpty()) {
                workspaceFolders = folders.map { WorkspaceFolder(it.toUri().toString(), it.fileName.toString()) }
            }
            rootUri?.let { this.rootUri = it.toUri().toString() }
            capabilities = ClientCapabilities()
            initializationOptions = options
        }
        server.initialize(initialize).get()
        return server
    }

    @Test
    fun `initialization with workspace folders only derives the root`(@TempDir dir: Path) {
        val server = server(dir)
        try {
            assertThat(server.rootFolder).isEqualTo(dir.toAbsolutePath().normalize())
            assertThat(server.config.get(dir.resolve("A.java"))).isNotNull()
            // declared workspace folders get a default config (PR #198)
            assertThat(Files.exists(dir.resolve("jmlproject.json"))).isTrue()
        } finally {
            server.shutdown().get()
        }
    }

    @Test
    fun `creating jmlproject json during initialize is opt-in`(@TempDir dir: Path) {
        val server = server(options = mapOf("createProjectFile" to true), rootUri = dir)
        try {
            assertThat(Files.exists(dir.resolve("jmlproject.json"))).isTrue()
        } finally {
            server.shutdown().get()
        }
    }

    @Test
    fun `didChangeWorkspaceFolders updates workspace folders and config`(@TempDir first: Path, @TempDir second: Path) {
        val server = server(first)
        try {
            val firstFolder = WorkspaceFolder(first.toUri().toString(), "first")
            val secondFolder = WorkspaceFolder(second.toUri().toString(), "second")
            server.jmlWorkspaceService.didChangeWorkspaceFolders(
                DidChangeWorkspaceFoldersParams(
                    WorkspaceFoldersChangeEvent(listOf(secondFolder), listOf(firstFolder))
                )
            )
            assertThat(server.workspaceFolders.map { it.uri }).contains(secondFolder.uri)
            assertThat(server.config.get(second.resolve("B.java"))).isNotNull()
            assertThat(server.config.get(first.resolve("A.java"))).isNull()
        } finally {
            server.shutdown().get()
        }
    }
}
