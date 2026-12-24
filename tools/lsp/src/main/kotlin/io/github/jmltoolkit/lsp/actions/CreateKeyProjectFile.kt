/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lsp.actions

import com.github.javaparser.ast.Node
import io.github.jmltoolkit.lsp.JmlLanguageServer
import io.github.jmltoolkit.lsp.Uri
import org.tinylog.kotlin.Logger
import java.util.concurrent.CompletableFuture
import kotlin.io.path.exists
import kotlin.io.path.writeText

/**
 * Creates a KeY `project.key` in the selected document's directory (when the command carries
 * a document URI) or in the server root folder. The target is constrained to a registered
 * workspace folder; IO failures are reported through a failed future instead of escaping
 * synchronously.
 */
class CreateKeyProjectFile : LspAction {
    override val title: String = "Create KeY project file"
    override fun execute(server: JmlLanguageServer, value: List<Any>?): CompletableFuture<Any> {
        val uriArg = value?.firstOrNull()
        if (value != null && value.isNotEmpty() && GsonHelper.stringArg(uriArg) == null) {
            return CompletableFuture.failedFuture(IllegalArgumentException("Expected a document URI argument"))
        }
        val roots = (
            server.workspaceFolders.map { Uri(it.uri).path.toAbsolutePath().normalize() } +
            server.rootFolder.toAbsolutePath().normalize()
        ).distinct()
        val documentDir = GsonHelper.stringArg(uriArg)
            ?.let { runCatching { Uri(it).path.toAbsolutePath().normalize().parent }.getOrNull() }
        val root = server.rootFolder.toAbsolutePath().normalize()
        val directory = when {
            documentDir == null -> root
            roots.any { documentDir.startsWith(it) } -> documentDir
            else -> root
        }
        val keyFile = directory.resolve("project.key")
        return CompletableFuture.supplyAsync {
            if (keyFile.exists()) {
                return@supplyAsync "Project key already exists"
            }
            try {
                keyFile.writeText(
                    """
                    \javaSrc "./src";
                    \chooseContract
                    """.trimIndent()
                )
                ""
            } catch (e: Exception) {
                Logger.warn(e) { "cannot create KeY project file at $keyFile" }
                throw java.io.IOException("Cannot create $keyFile: ${e.message}", e)
            }
        }
    }

    override fun createCodeAction(uri: String, node: Node) = null
}
