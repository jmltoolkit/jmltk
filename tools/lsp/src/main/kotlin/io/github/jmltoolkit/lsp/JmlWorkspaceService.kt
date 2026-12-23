/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lsp

import io.github.jmltoolkit.lsp.actions.GsonHelper
import org.eclipse.lsp4j.*
import org.eclipse.lsp4j.services.WorkspaceService
import org.tinylog.kotlin.Logger
import java.util.concurrent.CompletableFuture

class JmlWorkspaceService(val jmlLanguageServer: JmlLanguageServer) : WorkspaceService {
    override fun didChangeConfiguration(params: DidChangeConfigurationParams) {
        Logger.info("didChangeConfiguration {}", params)
    }

    override fun didChangeWatchedFiles(params: DidChangeWatchedFilesParams) {
        Logger.info("didChangeWatchedFiles {}", params)
    }

    override fun executeCommand(params: ExecuteCommandParams): CompletableFuture<Any> {
        Logger.info("executeCommand {}", params.command)
        val action = jmlLanguageServer.actions.find { it.id == params.command }
            ?: return CompletableFuture.failedFuture(
                IllegalArgumentException("Command ${params.command} not found")
            )
        val documentUri = GsonHelper.stringArg(params.arguments?.firstOrNull())
        if (documentUri != null) {
            val project = runCatching { jmlLanguageServer.config.get(Uri(documentUri).path) }.getOrNull()
            if (action.id in (project?.disabledCodeActions ?: emptySet())) {
                return CompletableFuture.completedFuture(
                    "Action ${action.id} is disabled by jmlproject.json"
                )
            }
        }
        return try {
            action.execute(jmlLanguageServer, params.arguments)
                ?: CompletableFuture.failedFuture(IllegalArgumentException("Command ${params.command} returned no result"))
        } catch (e: Exception) {
            CompletableFuture.failedFuture(
                IllegalArgumentException("Invalid arguments for command ${params.command}: ${e.message}", e)
            )
        }
    }

    override fun didChangeWorkspaceFolders(params: DidChangeWorkspaceFoldersParams?) {
        val event = params?.event ?: return
        val removed = event.removed?.map { it.uri }?.toSet().orEmpty()
        val added = event.added.orEmpty().filterNot { it.uri in removed }
        val current = jmlLanguageServer.workspaceFolders.ifInitialized()
        val updated = (current.filterNot { it.uri in removed } + added)
            .distinctBy { it.uri }
        jmlLanguageServer.workspaceFolders = updated
        updated.firstOrNull()?.let { jmlLanguageServer.rootFolder = Uri(it.uri).path }
        val options = jmlLanguageServer.config
        options.update(updated.map { Uri(it.uri) }, jmlLanguageServer.createProjectFileOptIn)
    }
}

private fun List<WorkspaceFolder>.ifInitialized(): List<WorkspaceFolder> = this
