/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lsp

import io.github.jmltoolkit.lsp.actions.LspAction
import io.github.jmltoolkit.lsp.highlighting.LEGEND
import org.eclipse.lsp4j.*
import org.eclipse.lsp4j.jsonrpc.messages.Either
import org.eclipse.lsp4j.services.*
import java.nio.file.Path
import java.nio.file.Paths
import java.util.*
import java.util.concurrent.CancellationException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.system.exitProcess

/**
 * Cancellation token for an in-flight server-initiated task (e.g. a VCG verification).
 *
 * The client references it through the `window/workDoneProgress` token; when the client
 * sends `window/workDoneProgress/cancel` the LSP server flips the flag, invokes the
 * registered cancellation listeners (which interrupt the verification thread/cancel its
 * future) and tears down the running solver process.
 */
internal class VerificationHandle(val token: String) {
    private val flag = AtomicBoolean(false)
    private val cancellationListeners = CopyOnWriteArrayList<() -> Unit>()

    /** Marks this handle cancelled and runs every registered listener exactly once. */
    fun cancel() {
        if (flag.compareAndSet(false, true)) {
            cancellationListeners.forEach { listener -> runCatching { listener() } }
        }
    }

    /** Whether [cancel] has been called. */
    fun isCancelled(): Boolean = flag.get()

    /**
     * Registers [action] to run when this handle is cancelled. When the handle is already
     * cancelled the action runs immediately, so the flag and the work are never out of sync.
     */
    fun onCancel(action: () -> Unit) {
        cancellationListeners.add(action)
        if (flag.get()) runCatching { action() }
    }

    /**
     * Runs [task] on a daemon thread controlled by this handle. Cancelling the handle
     * interrupts that thread (stopping the underlying blocking/async work) and cancels
     * the returned future. A task that completes after cancellation is reported as a
     * [CancellationException], and the thread is a daemon so shutdown can never leak it.
     */
    fun <T> startAsync(taskName: String, task: () -> T): CompletableFuture<T> {
        val future = CompletableFuture<T>()
        val thread = Thread({
            try {
                if (isCancelled()) throw CancellationException("verification cancelled")
                future.complete(task())
            } catch (t: Throwable) {
                if (future.isCancelled) return@Thread
                if (isCancelled() && t !is CancellationException) {
                    future.completeExceptionally(CancellationException("verification cancelled").apply { initCause(t) })
                } else if (t is CancellationException) {
                    future.completeExceptionally(t)
                } else {
                    future.completeExceptionally(t)
                }
            }
        }, "jml-$taskName-$token").apply { isDaemon = true }
        onCancel {
            thread.interrupt()
            future.cancel(true)
        }
        if (isCancelled()) {
            future.cancel(true)
        } else {
            thread.start()
        }
        return future
    }
}

class JmlLanguageServer(
    /** Opt-in: create a default `jmlproject.json` in each workspace folder during [initialize]. */
    private val createProjectFile: Boolean = false
) : LanguageServer,
    LanguageClientAware {
    internal val jmlTextDocumentService by lazy { JmlTextDocumentService(this) }
    internal val jmlWorkspaceService by lazy { JmlWorkspaceService(this) }

    internal lateinit var client: LanguageClient
    internal lateinit var rootFolder: Path
    internal lateinit var workspaceFolders: List<WorkspaceFolder>
    internal lateinit var capabilities: ClientCapabilities

    /** Workspace folders collected so far (`emptyList()` before initialization). */
    internal val initializedWorkspaceFolders: List<WorkspaceFolder>
        get() = if (::workspaceFolders.isInitialized) workspaceFolders else emptyList()

    internal val config = ProjectDefinitionService()

    /** Whether this server was configured to create missing `jmlproject.json` files. */
    internal val createProjectFileOptIn: Boolean
        get() = createProjectFile || initializationCreateProjectFile

    private var initializationCreateProjectFile: Boolean = false

    internal val actions by lazy {
        ServiceLoader.load(LspAction::class.java).toList()
    }

    /** Cancellation handles of in-flight verifications, keyed by progress token. */
    internal val runningVerifications = ConcurrentHashMap<String, VerificationHandle>()

    /** Starts a new cancellable verification session; call [endVerification] when done. */
    internal fun beginVerification(): VerificationHandle {
        val handle = VerificationHandle("jml-vcg-" + UUID.randomUUID())
        runningVerifications[handle.token] = handle
        return handle
    }

    internal fun endVerification(handle: VerificationHandle) {
        runningVerifications.remove(handle.token)
    }

    /** Client-initiated cancellation of a `window/workDoneProgress` token (LSP spec). */
    override fun cancelProgress(params: WorkDoneProgressCancelParams) {
        val token = params.token
        val key = if (token.isLeft) token.left else token.right?.toString() ?: return
        runningVerifications[key]?.cancel()
    }

    override fun initialize(params: InitializeParams): CompletableFuture<InitializeResult> {
        val declared = params.workspaceFolders?.takeIf { it.isNotEmpty() }
        val folders = declared
            ?: params.rootUri?.let { listOf(WorkspaceFolder(it, "root")) }
            ?: params.rootPath?.let { listOf(WorkspaceFolder(Paths.get(it).toUri().toString(), "root")) }
            ?: emptyList()
        workspaceFolders = folders
        rootFolder = params.rootUri?.let { Uri(it).path }
            ?: folders.firstOrNull()?.let { Uri(it.uri).path }
            ?: params.rootPath?.let { Paths.get(it) }
            ?: Paths.get(".").toAbsolutePath() // no better clue what to-do
        capabilities = params.capabilities ?: ClientCapabilities()

        val options = params.initializationOptions as? Map<*, *>
        initializationCreateProjectFile = options?.get("createProjectFile") == true
        // a bare rootUri/rootPath supplies an existing config, but gets no default file written
        config.update(folders.map { Uri(it.uri) }, createMissing = declared != null || createProjectFileOptIn)

        return CompletableFuture.supplyAsync {
            val capabilities = ServerCapabilities()
            capabilities.setTextDocumentSync(TextDocumentSyncKind.Full)
            capabilities.diagnosticProvider = DiagnosticRegistrationOptions(true, false)
            capabilities.setDocumentSymbolProvider(true)

            capabilities.setDeclarationProvider(DeclarationRegistrationOptions("JML"))

            // capabilities.signatureHelpProvider = SignatureHelpOptions()
            capabilities.setHoverProvider(true)

            // capabilities.setDocumentFormattingProvider(true)
            // Folding ranges are implemented as an empty list; do not advertise a provider that
            // never folds a document, or clients stop applying their own indentation folding.

            // Code lenses ("Verify method (VCG)", ...); resolveProvider=false since
            // resolveCodeLens is not implemented.
            capabilities.codeLensProvider = CodeLensOptions(false)
            capabilities.setSelectionRangeProvider(true)

            // capabilities.setDefinitionProvider(true)
            // capabilities.setDocumentHighlightProvider(true)
            // capabilities.completionProvider = CompletionOptions(true, null)

            capabilities.semanticTokensProvider = SemanticTokensWithRegistrationOptions(
                LEGEND, SemanticTokensServerFull(false), false,
                listOf(
                    // `.jml` is intentionally not advertised until the `.jml` document type is
                    // parsed/highlighted; currently only Java/JML comments are supported.
                    DocumentFilter("java", "file", Either.forLeft("**/*.java")),
                    DocumentFilter("key", "file", Either.forLeft("**/*.key")),
                )
            )

            capabilities.setCodeActionProvider(CodeActionOptions(listOf("validity", "key")))
            capabilities.executeCommandProvider = ExecuteCommandOptions(actions.map { it.id })

            return@supplyAsync InitializeResult(capabilities)
        }
    }

    override fun shutdown(): CompletableFuture<Any> {
        val handles = runningVerifications.values.toList()
        runningVerifications.clear()
        handles.forEach { it.cancel() }
        config.close()
        return CompletableFuture.completedFuture(null)
    }

    override fun exit() {
        exitProcess(0)
    }

    override fun getTextDocumentService(): TextDocumentService = jmlTextDocumentService

    override fun getWorkspaceService(): WorkspaceService = jmlWorkspaceService

    override fun connect(client: LanguageClient) {
        this.client = client
    }
}
