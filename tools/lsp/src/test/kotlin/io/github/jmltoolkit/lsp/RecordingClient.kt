/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lsp

import org.eclipse.lsp4j.MessageActionItem
import org.eclipse.lsp4j.MessageParams
import org.eclipse.lsp4j.ProgressParams
import org.eclipse.lsp4j.PublishDiagnosticsParams
import org.eclipse.lsp4j.ShowMessageRequestParams
import org.eclipse.lsp4j.WorkDoneProgressCreateParams
import org.eclipse.lsp4j.services.LanguageClient
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Records the notifications and requests the server sends to the client, so tests can
 * assert on published diagnostics, shown messages, and accepted work-done progress tokens.
 */
class RecordingClient : LanguageClient {
    val diagnostics = CopyOnWriteArrayList<PublishDiagnosticsParams>()
    val messages = CopyOnWriteArrayList<MessageParams>()
    val tokens = CopyOnWriteArrayList<String>()
    val progress = CopyOnWriteArrayList<ProgressParams>()

    override fun publishDiagnostics(params: PublishDiagnosticsParams?) {
        params?.let { diagnostics.add(it) }
    }

    override fun showMessage(params: MessageParams?) {
        params?.let { messages.add(it) }
    }

    override fun showMessageRequest(params: ShowMessageRequestParams?) =
        CompletableFuture.completedFuture(MessageActionItem("ok"))

    override fun createProgress(params: WorkDoneProgressCreateParams?): CompletableFuture<Void> {
        params?.token?.takeIf { it.isLeft }?.left?.let { tokens.add(it) }
        return CompletableFuture.completedFuture(null)
    }

    override fun notifyProgress(params: ProgressParams?) {
        params?.let { progress.add(it) }
    }

    override fun logMessage(params: MessageParams?) {}

    override fun telemetryEvent(any: Any?) {}
}
