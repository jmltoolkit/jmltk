/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lsp.actions

import com.github.javaparser.ast.Node
import com.github.javaparser.ast.body.MethodDeclaration
import io.github.jmltoolkit.lsp.JmlLanguageServer
import io.github.jmltoolkit.lsp.Uri
import io.github.jmltoolkit.lsp.asRange
import io.github.jmltoolkit.vcg.CallStrategy
import io.github.jmltoolkit.vcg.Vcg
import io.github.jmltoolkit.vcg.VcgContext
import io.github.jmltoolkit.vcg.VcgOptions
import io.github.jmltoolkit.vcg.VcgResult
import io.github.jmltoolkit.vcg.VerificationMode
import org.eclipse.lsp4j.CodeLens
import org.eclipse.lsp4j.MessageParams
import org.eclipse.lsp4j.MessageType
import org.eclipse.lsp4j.ProgressParams
import org.eclipse.lsp4j.Range
import org.eclipse.lsp4j.WorkDoneProgressBegin
import org.eclipse.lsp4j.WorkDoneProgressCreateParams
import org.eclipse.lsp4j.WorkDoneProgressEnd
import org.eclipse.lsp4j.WorkDoneProgressNotification
import org.eclipse.lsp4j.WorkDoneProgressReport
import org.eclipse.lsp4j.jsonrpc.messages.Either
import java.util.concurrent.CompletableFuture
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Runs the verification condition generator over a JML-annotated method and reports
 * the per-condition results (PROVEN / FAILED / UNKNOWN) to the client.
 *
 * The run is surfaced as a server-initiated `window/workDoneProgress` session: the
 * client receives begin/report/end notifications while the SMT solver is running and
 * can cancel the verification (via `window/workDoneProgress/cancel`), which tears down
 * the solver process via the server's [io.github.jmltoolkit.lsp.VerificationHandle] registry.
 *
 * The action is stateless: the lens carries the document uri and the method range, and
 * [execute] re-resolves the method from the document so a command dispatched by
 * `workspace/executeCommand` (a different action instance) finds it again.
 *
 * @author Alexander Weigl
 * @version 1 (26.09.26)
 */
class VerifyMethod : LspAction {
    override val id: String = "jml.verify.vcg"
    override val title: String = "Verify method (VCG)"

    /** Hard deadline for one solver run; a stuck solver can never pin the LSP forever. */
    private val solverTimeoutMillis = 60_000L

    override fun execute(server: JmlLanguageServer, value: List<Any>?): CompletableFuture<Any> {
        val uri = GsonHelper.stringArg(value?.getOrNull(0))
        val range = value?.getOrNull(1)?.let { runCatching { GsonHelper.unwrap<Range>(it) }.getOrNull() }
        if (uri == null || range == null) {
            server.client.showMessage(
                MessageParams(MessageType.Error, "Method not available for verification (already collected).")
            )
            return CompletableFuture.completedFuture(null)
        }
        return CompletableFuture.supplyAsync {
            val callable = runCatching {
                server.jmlTextDocumentService.repo.getParseResult(Uri(uri)).get().result.orElse(null)
                    ?.findAll(MethodDeclaration::class.java)
                    ?.firstOrNull { it.asRange == range }
            }.getOrNull()
            if (callable == null) {
                server.client.showMessage(
                    MessageParams(MessageType.Error, "Method not available for verification (document changed).")
                )
                return@supplyAsync null
            }
            val handle = server.beginVerification()
            // Progress notifications are only sent once the client confirmed the token.
            val progress = AtomicBoolean(false)
            val report: (WorkDoneProgressNotification) -> Unit = { value ->
                // A client may accept the progress token and still not implement the
                // window/workDoneProgress notifications (LSP4J's default throws). A
                // failed report must degrade to "run without progress", never abort
                // the verification.
                val supported = runCatching {
                    server.client.notifyProgress(
                        ProgressParams(
                            Either.forLeft(handle.token),
                            Either.forLeft<WorkDoneProgressNotification, Any>(value)
                        )
                    )
                }.isSuccess
                if (!supported) {
                    progress.set(false)
                }
            }
            server.client.createProgress(WorkDoneProgressCreateParams(Either.forLeft(handle.token)))
                .thenAccept {
                    progress.set(true)
                    report(
                        WorkDoneProgressBegin().apply {
                            title = "Verifying ${callable.nameAsString}"
                            message = "Generating verification conditions"
                            cancellable = true
                            percentage = 0
                        }
                    )
                }
                .exceptionally { null } // client has no progress support: run without it
            try {
                val result = verify(callable, server)
                val status = result.checkProgressive(
                    onCondition = { index, total, _ ->
                        if (progress.get()) {
                            report(
                                WorkDoneProgressReport().apply {
                                    percentage = if (total == 0) 100 else (index * 100) / total
                                    message = "Checking condition $index of $total"
                                }
                            )
                        }
                    },
                    isCancelled = { handle.isCancelled() },
                    timeoutMillis = solverTimeoutMillis,
                )
                val proven = status.values.count { it == VcgResult.Status.PROVEN }
                val failed = status.values.count { it == VcgResult.Status.FAILED }
                val unknown = status.values.count { it == VcgResult.Status.UNKNOWN }
                val msg = if (handle.isCancelled()) {
                    "Verification cancelled: ${callable.nameAsString}."
                } else {
                    String.format(
                        "Verification: %d proven, %d failed, %d unknown (%s).",
                        proven, failed, unknown, callable.nameAsString
                    )
                }
                val failedDesc = result.conditions.filter { status[it.id] == VcgResult.Status.FAILED }
                    .joinToString("; ") { "${it.id} ${it.description}" }
                server.client.showMessage(
                    MessageParams(
                        if (failed == 0) MessageType.Info else MessageType.Warning,
                        msg + if (failedDesc.isNotEmpty()) " -> $failedDesc" else ""
                    )
                )
            } catch (e: Exception) {
                server.client.showMessage(
                    MessageParams(MessageType.Error, "Verification failed: ${e.javaClass.simpleName}: ${e.message}")
                )
            } finally {
                if (progress.get()) {
                    report(
                        WorkDoneProgressEnd().apply {
                            message = if (handle.isCancelled()) "Verification cancelled." else "Verification finished."
                        }
                    )
                }
                server.endVerification(handle)
            }
            null
        }
    }

    private fun verify(callable: MethodDeclaration, server: JmlLanguageServer): VcgResult {
        // The LSP follows the VcgOptions default policy (P3.3): the six runtime-
        // exception checks are on, overflow stays opt-in, `--checks` selects a set.
        val options = VcgOptions(
            mode = VerificationMode.UNBOUNDED,
            defaultCallStrategy = CallStrategy.CONTRACT,
        )
        return Vcg(VcgContext.of(callable), options).verify()
    }

    override fun createCodeLens(uri: String, node: Node): CodeLens? {
        val method = node as? MethodDeclaration ?: return null
        if (method.contracts.isEmpty()) return null
        return CodeLens(method.asRange, command(listOf(uri, method.asRange)), null)
    }
}
