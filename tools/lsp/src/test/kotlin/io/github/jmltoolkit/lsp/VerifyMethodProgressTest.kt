/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lsp

import com.github.javaparser.ast.body.MethodDeclaration
import com.google.common.truth.Truth.assertThat
import io.github.jmltoolkit.smt.SmtQuery
import io.github.jmltoolkit.smt.Z3
import io.github.jmltoolkit.vcg.VcgResult
import io.github.jmltoolkit.lsp.actions.VerifyMethod
import org.eclipse.lsp4j.ClientCapabilities
import org.eclipse.lsp4j.MessageActionItem
import org.eclipse.lsp4j.MessageParams
import org.eclipse.lsp4j.ProgressParams
import org.eclipse.lsp4j.PublishDiagnosticsParams
import org.eclipse.lsp4j.WindowClientCapabilities
import org.eclipse.lsp4j.WorkDoneProgressBegin
import org.eclipse.lsp4j.WorkDoneProgressCancelParams
import org.eclipse.lsp4j.WorkDoneProgressCreateParams
import org.eclipse.lsp4j.WorkDoneProgressEnd
import org.eclipse.lsp4j.WorkDoneProgressNotification
import org.eclipse.lsp4j.WorkDoneProgressReport
import org.eclipse.lsp4j.jsonrpc.messages.Either
import org.eclipse.lsp4j.services.LanguageClient
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.Timeout.ThreadMode
import java.io.File
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Exercises the `window/workDoneProgress`-based progress and cancellation support of
 * the VCG verification action: the server must announce begin/report/end notifications,
 * stop the work when cancelled, and clean up the handle on every path.
 */
@Timeout(value = 180, threadMode = ThreadMode.SEPARATE_THREAD)
class VerifyMethodProgressTest : TestUtilities() {

    /** Records server-initiated progress traffic; always accepts the progress token. */
    class RecordingClient : LanguageClient {
        val createProgressTokens = CopyOnWriteArrayList<String>()
        val createProgressCalls = AtomicInteger()
        val progressNotifications = CopyOnWriteArrayList<ProgressParams>()
        val progressCreated = CompletableFuture<Void>()

        override fun createProgress(params: WorkDoneProgressCreateParams?): CompletableFuture<Void> {
            createProgressCalls.incrementAndGet()
            if (params != null && params.token.isLeft) {
                createProgressTokens.add(params.token.left)
            }
            return progressCreated
        }

        override fun notifyProgress(params: ProgressParams?) {
            if (params != null) progressNotifications.add(params)
        }

        override fun telemetryEvent(`object`: Any?) {}
        override fun publishDiagnostics(diagnostics: PublishDiagnosticsParams?) {}
        override fun showMessage(messageParams: MessageParams?) {}
        override fun showMessageRequest(requestParams: org.eclipse.lsp4j.ShowMessageRequestParams?): CompletableFuture<MessageActionItem> =
            CompletableFuture.completedFuture(MessageActionItem("Test!"))

        override fun logMessage(messageParams: MessageParams?) {}
    }

    private fun jmlMethod(name: String): MethodDeclaration {
        val cu = languageServer.jmlTextDocumentService.repo
            .getParseResult(Uri(File(workspace, "Stack.java").toUri)).get().result
            .orElseThrow { IllegalStateException("workspace/Stack.java does not parse") }
        return cu.findAll(MethodDeclaration::class.java).first { it.nameAsString == name }
    }

    private fun lensArguments(action: VerifyMethod): List<Any> =
        action.createCodeLens(File(workspace, "Stack.java").toUri, jmlMethod("push"))!!.command.arguments

    private fun notifications(client: RecordingClient): List<WorkDoneProgressNotification> =
        client.progressNotifications.mapNotNull {
            (it.value as? Either<WorkDoneProgressNotification, Any>)?.left
        }

    private fun enableWorkDoneProgress() {
        languageServer.capabilities = ClientCapabilities(
            null,
            null,
            WindowClientCapabilities().apply { workDoneProgress = true },
            null
        )
    }

    @Test
    fun verificationReportsWorkDoneProgress() {
        enableWorkDoneProgress()
        val client = RecordingClient()
        client.progressCreated.complete(null)
        languageServer.client = client

        val action = VerifyMethod()
        action.verifyAction = { _, _ -> VcgResult(SmtQuery(), emptyList()) }
        action.execute(languageServer, lensArguments(action)).get()

        assertEquals(1, client.createProgressTokens.size, "exactly one progress session is created")
        val token = client.createProgressTokens.single()
        val values = client.progressNotifications
        assertTrue(values.isNotEmpty(), "progress notifications must be sent")
        assertTrue(values.all { it.token.isLeft && it.token.left == token }, "all notifications share the session token")
        val kinds = notifications(client)
        assertEquals(1, kinds.count { it is WorkDoneProgressBegin })
        assertEquals(1, kinds.count { it is WorkDoneProgressEnd })
        // begin and end book-end any intermediate reports
        assertTrue(kinds.first() is WorkDoneProgressBegin)
        assertTrue(kinds.last() is WorkDoneProgressEnd)
        val reports = kinds.filterIsInstance<WorkDoneProgressReport>()
        assertTrue(reports.all { it.percentage != null && it.percentage!! >= 0 && it.percentage <= 100 })
    }

    @Test
    fun `progress begin waits for the client to confirm the token`() {
        enableWorkDoneProgress()
        val client = RecordingClient()
        // The client confirms the token only after the verification would have finished
        // in the old implementation.
        languageServer.client = client
        val action = VerifyMethod()
        val verifications = AtomicInteger()
        action.verifyAction = { _, _ ->
            verifications.incrementAndGet()
            VcgResult(SmtQuery(), emptyList())
        }
        val future = action.execute(languageServer, lensArguments(action))

        waitUntil { client.createProgressCalls.get() == 1 }
        assertThat(future.isDone).isFalse()
        assertThat(verifications.get()).isEqualTo(0)
        assertThat(notifications(client)).isEmpty()

        client.progressCreated.complete(null)
        future.get(10, TimeUnit.SECONDS)
        assertThat(verifications.get()).isEqualTo(1)
        val kinds = notifications(client)
        assertEquals(1, kinds.count { it is WorkDoneProgressBegin })
        assertEquals(1, kinds.count { it is WorkDoneProgressEnd })
        assertTrue(kinds.first() is WorkDoneProgressBegin)
        assertTrue(kinds.last() is WorkDoneProgressEnd)
        assertThat(languageServer.runningVerifications).isEmpty()
    }

    @Test
    fun `client without progress capability is not asked to create progress`() {
        val client = RecordingClient()
        client.progressCreated.complete(null)
        languageServer.client = client
        languageServer.capabilities = ClientCapabilities(
            null,
            null,
            WindowClientCapabilities().apply { workDoneProgress = false },
            null
        )
        val action = VerifyMethod()
        action.verifyAction = { _, _ -> VcgResult(SmtQuery(), emptyList()) }

        action.execute(languageServer, lensArguments(action)).get(10, TimeUnit.SECONDS)

        assertThat(client.createProgressCalls.get()).isEqualTo(0)
        assertThat(notifications(client)).isEmpty()
        assertThat(languageServer.runningVerifications).isEmpty()
    }

    @Test
    fun `cancelling while createProgress is pending completes the command and cleans the handle`() {
        enableWorkDoneProgress()
        val client = RecordingClient()
        languageServer.client = client
        val action = VerifyMethod()
        var verifications = 0
        action.verifyAction = { _, _ ->
            verifications++
            VcgResult(SmtQuery(), emptyList())
        }
        val future = action.execute(languageServer, lensArguments(action))

        waitUntil { client.createProgressCalls.get() == 1 }
        val token = client.createProgressTokens.single()
        languageServer.cancelProgress(WorkDoneProgressCancelParams(Either.forLeft(token)))

        future.get(10, TimeUnit.SECONDS)
        assertThat(verifications).isEqualTo(0)
        assertThat(notifications(client)).isEmpty()
        assertThat(languageServer.runningVerifications).isEmpty()
    }

    @Test
    fun `synchronous createProgress failure still cleans the handle`() {
        val client = object : LanguageClient by RecordingClient() {
            override fun createProgress(params: WorkDoneProgressCreateParams?): CompletableFuture<Void> =
                throw IllegalStateException("progress not supported")
        }
        languageServer.client = client
        val action = VerifyMethod()
        action.verifyAction = { _, _ -> VcgResult(SmtQuery(), emptyList()) }

        action.execute(languageServer, lensArguments(action)).get(10, TimeUnit.SECONDS)

        assertThat(languageServer.runningVerifications).isEmpty()
    }

    @Test
    fun `cancelling progress interrupts the running verification`() {
        enableWorkDoneProgress()
        val client = RecordingClient()
        client.progressCreated.complete(null)
        languageServer.client = client
        val action = VerifyMethod()
        val started = CountDownLatch(1)
        val interrupted = CountDownLatch(1)
        action.verifyAction = { _, _ ->
            started.countDown()
            try {
                Thread.sleep(30_000)
            } catch (e: InterruptedException) {
                interrupted.countDown()
                throw e
            }
            VcgResult(SmtQuery(), emptyList())
        }
        val future = action.execute(languageServer, lensArguments(action))

        assertTrue(started.await(10, TimeUnit.SECONDS), "verification should start")
        val token = client.createProgressTokens.single()
        languageServer.cancelProgress(WorkDoneProgressCancelParams(Either.forLeft(token)))

        assertTrue(interrupted.await(10, TimeUnit.SECONDS), "cancellation must stop the running work")
        future.get(10, TimeUnit.SECONDS)
        assertThat(languageServer.runningVerifications).isEmpty()
        val kinds = notifications(client)
        assertEquals(1, kinds.count { it is WorkDoneProgressBegin })
        assertEquals(1, kinds.count { it is WorkDoneProgressEnd })
    }

    @Test
    fun `shutdown cancels remaining verification handles`() {
        enableWorkDoneProgress()
        val client = RecordingClient()
        client.progressCreated.complete(null)
        languageServer.client = client
        val action = VerifyMethod()
        val started = CountDownLatch(1)
        val interrupted = CountDownLatch(1)
        action.verifyAction = { _, _ ->
            started.countDown()
            try {
                Thread.sleep(30_000)
            } catch (e: InterruptedException) {
                interrupted.countDown()
                throw e
            }
            VcgResult(SmtQuery(), emptyList())
        }
        val future = action.execute(languageServer, lensArguments(action))
        assertTrue(started.await(10, TimeUnit.SECONDS))

        languageServer.shutdown().get(10, TimeUnit.SECONDS)

        assertTrue(interrupted.await(10, TimeUnit.SECONDS))
        assertThat(languageServer.runningVerifications).isEmpty()
        future.get(10, TimeUnit.SECONDS)
    }

    @Test
    fun `verification progress test still covers real VCG when z3 is installed`() {
        org.junit.jupiter.api.Assumptions.assumeTrue(Z3.z3Installed(), "z3 required for the VCG")
        enableWorkDoneProgress()
        val client = RecordingClient()
        client.progressCreated.complete(null)
        languageServer.client = client
        val action = VerifyMethod()
        action.execute(languageServer, lensArguments(action)).get(10, TimeUnit.SECONDS)
        assertThat(notifications(client).count { it is WorkDoneProgressEnd }).isEqualTo(1)
    }

    @Test
    fun cancelProgressFlagsTheMatchingHandle() {
        val handle = languageServer.beginVerification()
        try {
            languageServer.cancelProgress(WorkDoneProgressCancelParams(Either.forLeft(handle.token)))
            assertTrue(handle.isCancelled(), "the verification handle must be flagged as cancelled")
        } finally {
            languageServer.endVerification(handle)
        }
        // cancelling unknown progress is a no-op and must not throw
        languageServer.cancelProgress(WorkDoneProgressCancelParams(Either.forLeft("unknown-token")))
        languageServer.cancelProgress(WorkDoneProgressCancelParams(Either.forRight(42)))
    }

    private fun waitUntil(timeoutMillis: Long = 10_000, condition: () -> Boolean) {
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMillis)
        while (!condition()) {
            if (System.nanoTime() > deadline) error("condition not met within ${timeoutMillis}ms")
            Thread.sleep(10)
        }
    }
}
