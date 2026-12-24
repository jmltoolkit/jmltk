/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lsp

import com.github.javaparser.JavaParser
import com.github.javaparser.ParseResult
import com.github.javaparser.ParserConfiguration
import com.github.javaparser.ast.CompilationUnit
import com.github.javaparser.ast.Jmlish
import com.github.javaparser.ast.Modifier
import com.github.javaparser.ast.Node
import com.github.javaparser.ast.expr.NameExpr
import com.github.javaparser.resolution.TypeSolver
import com.github.javaparser.resolution.declarations.AssociableToAST
import com.github.javaparser.resolution.declarations.ResolvedDeclaration
import com.github.javaparser.resolution.types.ResolvedType
import com.github.javaparser.symbolsolver.JavaSymbolSolver
import com.github.javaparser.symbolsolver.resolution.typesolvers.ClassLoaderTypeSolver
import com.github.javaparser.symbolsolver.resolution.typesolvers.CombinedTypeSolver
import com.github.javaparser.symbolsolver.resolution.typesolvers.JavaParserTypeSolver
import com.google.common.hash.Hashing.sha256
import io.github.jmltoolkit.lint.JmlLintingConfig
import io.github.jmltoolkit.lint.JmlLintingFacade
import io.github.jmltoolkit.lint.LintProblem
import io.github.jmltoolkit.lint.LintProblemReporter
import io.github.jmltoolkit.lsp.actions.CreateKeyProjectFile
import io.github.jmltoolkit.lsp.highlighting.JmlDocumentHighlighter
import io.github.jmltoolkit.lsp.highlighting.KeyDocumentHighlighter
import io.github.jmltoolkit.lsp.hover.JmlDocumentationIndex
import io.github.jmltoolkit.lsp.symbols.JmlCatchSymbols
import io.github.jmltoolkit.lsp.symbols.KeyCatchSymbols
import org.eclipse.lsp4j.*
import org.eclipse.lsp4j.jsonrpc.messages.Either
import org.eclipse.lsp4j.services.TextDocumentService
import org.tinylog.kotlin.Logger
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.util.*
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import kotlin.io.path.readText
import kotlin.jvm.optionals.getOrNull
import com.github.javaparser.Position as JPosition

private val Node?.parentalSelectionRange: SelectionRange?
    get() = when {
        this == null -> null
        !this.parentNode.isPresent -> SelectionRange(asRange, null)
        else -> SelectionRange(asRange, parentNode.get().parentalSelectionRange)
    }

class AstRepository(val server: JmlLanguageServer) {
    /** A cached parse together with the hash of the exact text it was produced from. */
    data class CacheEntry(val hash: String, val result: ParseResult<CompilationUnit>)

    val inParsing: MutableMap<Uri, CompletableFuture<ParseResult<CompilationUnit>>> =
        Collections.synchronizedMap(mutableMapOf<Uri, CompletableFuture<ParseResult<CompilationUnit>>>())

    /** Parse cache; entries are published only while the document revision/content still match. */
    val cached: MutableMap<Uri, CacheEntry> = mutableMapOf()

    /** Monotonic per-URI content revision; any open/change/close/invalidate bumps it. */
    private val revisions: MutableMap<Uri, Long> = mutableMapOf()
    private var revisionCounter: Long = 0

    /** Client-reported document versions used for versioned `publishDiagnostics`. */
    private val documentVersions: MutableMap<Uri, Int> = mutableMapOf()

    /**
     * The text of the documents the client currently has open. The open buffer is the source of
     * truth: the file on disk may not exist yet (a new unsaved document) or be stale.
     */
    private val contents = ConcurrentHashMap<Uri, String>()

    /**
     * The solver attached to every parser this repository creates. It is rebuilt whenever a new
     * source folder is registered, so a document parsed later can resolve the project classes.
     */
    @Volatile
    private var solver: JavaSymbolSolver = JavaSymbolSolver(
        CombinedTypeSolver(ClassLoaderTypeSolver(ClassLoader.getSystemClassLoader()))
    )

    /** Incremented on every solver rebuild; parses started before a rebuild must not be cached. */
    @Volatile
    private var solverGeneration: Int = 0

    /**
     * One coherent lock guarding [solver], [solverGeneration], [sourceFolders], [cached],
     * [revisions] and the generation/revision checks on cache publication.
     */
    private val lock = Any()
    private val sourceFolders = mutableListOf<Path>()

    /** Test seam invoked before a cache-miss parse starts; production leaves it `null`. */
    @Volatile
    internal var onBeforeParse: ((Uri) -> Unit)? = null

    fun createJavaParser(): JavaParser = createJavaParser(solver)

    private fun createJavaParser(symbolSolver: JavaSymbolSolver): JavaParser {
        val configuration = ParserConfiguration()
        configuration.isProcessJml = true
        configuration.setSymbolResolver(symbolSolver)
        return JavaParser(configuration)
    }

    private fun nextRevision(uri: Uri): Long {
        revisionCounter++
        revisions[uri] = revisionCounter
        return revisionCounter
    }

    /**
     * Records the current text (and optionally the client document version) of an open
     * document. Content, revision and version change atomically under [lock] so a parse
     * completing for the old text cannot publish using the new version.
     */
    fun setContent(uri: Uri, text: String, version: Int? = null) {
        synchronized(lock) {
            contents[uri] = text
            // A parse of the previous text must not be cached or publish diagnostics for the new
            // text. Do not cancel it: requests that joined the future would fail with a
            // CancellationException.
            nextRevision(uri)
            if (version != null) {
                documentVersions[uri] = version
            }
        }
        synchronized(inParsing) {
            inParsing.remove(uri)
        }
    }

    /** Forgets the buffer of a document that was saved or closed. */
    fun removeContent(uri: Uri) {
        contents.remove(uri)
        synchronized(lock) {
            nextRevision(uri)
        }
    }

    /** The buffered text of an open document, or `null` when the document is not open. */
    fun contentOf(uri: Uri): String? = contents[uri]

    /** The text to analyse: the open buffer if present, else the file on disk. */
    fun content(uri: Uri): String = contents[uri] ?: uri.path.readText()

    /** Collision-resistant content hash used as the parse-cache key. */
    fun contentHash(content: String): String =
        sha256().hashString(content, StandardCharsets.UTF_8).toString()

    /** Records the LSP document version of an open document for versioned diagnostics. */
    fun setDocumentVersion(uri: Uri, version: Int) {
        synchronized(lock) {
            documentVersions[uri] = version
        }
    }

    /** The last LSP document version reported for [uri], or `null` for unopened files. */
    fun documentVersion(uri: Uri): Int? = synchronized(lock) { documentVersions[uri] }

    /** Forgets the document version after a document was closed. */
    fun clearDocumentVersion(uri: Uri) {
        synchronized(lock) {
            documentVersions.remove(uri)
        }
    }

    private data class ParseSnapshot(
        val content: String,
        val hash: String,
        val revision: Long,
        val cached: ParseResult<CompilationUnit>?,
        val solver: JavaSymbolSolver,
        val generation: Int,
    )

    private fun parseSync(path: Uri): ParseResult<CompilationUnit> {
        // Snapshot content, revision and the cache entry atomically so a cache hit cannot pair
        // the old text with a newer revision/version.
        val snapshot = synchronized(lock) {
            val content = content(path)
            val hash = contentHash(content)
            val entry = cached[path]
            ParseSnapshot(
                content = content,
                hash = hash,
                revision = revisions[path] ?: 0L,
                cached = entry?.takeIf { it.hash == hash }?.result,
                solver = solver,
                generation = solverGeneration,
            )
        }
        snapshot.cached?.let { cachedResult ->
            // A no-op/reverting edit can hit the current cached parse; still (re)publish its
            // diagnostics for the current revision/document version.
            announceResult(path, snapshot.content, snapshot.hash, snapshot.generation, snapshot.revision, cachedResult)
            return cachedResult
        }

        onBeforeParse?.invoke(path)
        val jp = createJavaParser(snapshot.solver)
        val result = jp.parse(snapshot.content)
        result.result.ifPresent {
            it.setStorage(path.path, jp.parserConfiguration.characterEncoding)
            runCatching { it.storage.get().sourceRoot }
                .onSuccess { root -> addSourceFolder(root) }
                .onFailure { e -> Logger.warn(e) { "cannot derive source root for $path" } }
        }
        announceResult(path, snapshot.content, snapshot.hash, snapshot.generation, snapshot.revision, result)
        return result
    }

    private fun CompletableFuture<ParseResult<CompilationUnit>>.unpack() =
        thenApply { if (it.isSuccessful) it.result.get() else throw NullPointerException() }

    private fun announceResult(
        path: Uri,
        content: String,
        hash: String,
        generation: Int,
        revision: Long,
        result: ParseResult<CompilationUnit>
    ) {
        if (result.isSuccessful && result.result.isPresent) {
            Logger.debug { "$path parsed" }
        }
        val diagnostics = parseDiagnostics(result)
        synchronized(lock) {
            // A parse of older text must neither replace the cache entry nor publish diagnostics.
            if ((revisions[path] ?: 0L) != revision) return
            val current = runCatching { content(path) }.getOrNull() ?: return
            if (contentHash(current) != hash) return
            // A parse that started before a solver rebuild may hold unresolved nodes; never cache
            // it, but its parse diagnostics still describe the current text and can be published.
            if (generation == solverGeneration) {
                cached[path] = CacheEntry(hash, result)
            }
            // Publish after the cache write, still under the lock that guards revision/version so
            // a concurrent didChange cannot slip a new version onto these old diagnostics.
            publishDiagnostics(path, diagnostics, documentVersions[path])
        }
    }

    private fun parseDiagnostics(result: ParseResult<CompilationUnit>): MutableList<Diagnostic> =
        if (result.isSuccessful && result.result.isPresent) {
            mutableListOf()
        } else {
            result.problems.map(::parseProblemDiagnostic).toMutableList()
        }

    private fun publishDiagnostics(path: Uri, diagnostics: List<Diagnostic>, version: Int?) {
        runCatching {
            server.client.publishDiagnostics(PublishDiagnosticsParams(path.value, diagnostics, version))
        }.onFailure { Logger.debug(it) { "cannot publish diagnostics for $path" } }
    }

    /** Publishes an empty diagnostics list for a closed document, clearing its squiggles. */
    fun publishEmptyDiagnostics(uri: Uri) {
        synchronized(lock) {
            publishDiagnostics(uri, emptyList(), documentVersions[uri])
        }
    }

    private fun getSourcePath(cu: CompilationUnit): Path? =
        cu.storage.map { it.sourceRoot }.orElse(null)

    fun addSourceFolder(folder: Path) {
        // the root derived from an unsaved buffer may not exist yet (a new package);
        // `JavaParserTypeSolver` rejects a missing directory, so it is registered once
        // a later parse finds it on disk
        if (!Files.isDirectory(folder)) return
        val added = synchronized(lock) { folder !in sourceFolders && sourceFolders.add(folder) }
        if (added) {
            rebuildSolver()
        }
    }

    /**
     * Rebuilds the symbol solver from the registered source folders and drops every cached parse,
     * so the next request is analysed with the new solver.
     *
     * In-flight parses are forgotten rather than cancelled: the parse that discovered the folder is
     * one of them, and cancelling its [CompletableFuture] would fail the request waiting for it.
     * Results of a parse that started before the rebuild are not cached (see [solverGeneration]),
     * so a stale AST never becomes the cached one.
     */
    private fun rebuildSolver() {
        synchronized(lock) {
            val folders = sourceFolders.toList()
            val elements = mutableListOf<TypeSolver>(ClassLoaderTypeSolver(ClassLoader.getSystemClassLoader()))
            // a registered folder may have been deleted since: skip it instead of
            // failing every later rebuild
            elements.addAll(
                folders.mapNotNull { folder ->
                    runCatching { JavaParserTypeSolver(folder) }
                        .onFailure { e -> Logger.warn(e) { "skipping source folder $folder" } }
                        .getOrNull()
                }
            )
            solver = JavaSymbolSolver(CombinedTypeSolver(elements))
            solverGeneration++
            cached.clear()
        }
        synchronized(inParsing) {
            inParsing.clear()
        }
    }

    fun getDiagnostics(path: Uri): CompletableFuture<MutableList<Diagnostic>> =
        getParseResult(path).thenApply { result ->
            if (result.isSuccessful) {
                val project = server.config.get(path.path)
                val problems = mutableListOf<LintProblem>()
                val facade = JmlLintingFacade(
                    JmlLintingConfig(disabledRules = project?.disabledLinter ?: emptySet())
                )
                // Use the reporter overload: it does not sort by (possibly null) locations.
                facade.lint(LintProblemReporter { problems.add(it) }, listOf(result.result.get()))
                problems.mapNotNull { problem ->
                    val range = problem.location?.toRange()?.getOrNull()?.asRange ?: return@mapNotNull null
                    Diagnostic(
                        range,
                        problem.message,
                        lintSeverity(problem.level),
                        problem.ruleId.ifEmpty { "jmltk-lint" }
                    )
                }.toMutableList()
            } else {
                result.problems.map(::parseProblemDiagnostic).toMutableList()
            }
        }

    fun getParseResult(path: Uri): CompletableFuture<ParseResult<CompilationUnit>> {
        synchronized(inParsing) {
            inParsing[path]?.let { existing ->
                // A failed parse can complete just before whenComplete removes it from the map;
                // never hand that completed failure to a later request (the file may now exist
                // or the failure may have been transient).
                if (!existing.isCompletedExceptionally) return existing
                inParsing.remove(path, existing)
            }
            val future = CompletableFuture.supplyAsync { parseSync(path) }
            // Publish the future before attaching the cleanup, so a parse that completes on
            // another thread can never be re-inserted into the map after its removal.
            inParsing[path] = future
            // The entry is transient: it never outlives the parse, success or failure.
            future.whenComplete { _, _ ->
                synchronized(inParsing) {
                    inParsing.remove(path, future)
                }
            }
            return future
        }
    }

    operator fun get(path: Uri): CompletableFuture<CompilationUnit> = getParseResult(path).unpack()
    operator fun get(path: TextDocumentIdentifier) = get(Uri(path.uri))

    fun <T> reportOnParseError(uri: Uri, it: ParseResult<T>) {
        if (!it.isSuccessful) {
            synchronized(lock) {
                publishDiagnostics(uri, it.problems.map(::parseProblemDiagnostic), documentVersions[uri])
            }
        }
    }

    fun invalidate(uri: Uri) {
        synchronized(inParsing) {
            // Forget, do not cancel, an in-flight parse (see [setContent]): requests that joined
            // the future would otherwise fail with a CancellationException.
            inParsing.remove(uri)
        }
        synchronized(lock) {
            cached.remove(uri)
            nextRevision(uri)
        }
    }
}

/** Maps a lint rule level string (`ERROR`, `WARN`, `HINT`) to an LSP diagnostic severity. */
private fun lintSeverity(level: String): DiagnosticSeverity = when (level.uppercase(Locale.ROOT)) {
    "ERROR" -> DiagnosticSeverity.Error
    "WARN", "WARNING" -> DiagnosticSeverity.Warning
    "INFO", "INFORMATION" -> DiagnosticSeverity.Information
    "HINT" -> DiagnosticSeverity.Hint
    else -> DiagnosticSeverity.Warning
}

/** Converts a parser problem into a diagnostic, using a valid zero range when it has no location. */
internal fun parseProblemDiagnostic(problem: com.github.javaparser.Problem): Diagnostic =
    Diagnostic(
        problem.location.asRange,
        problem.verboseMessage,
        DiagnosticSeverity.Error,
        "jmltk-parse"
    )

/**
 * Represents URIs send from the client. These are different than Java URI class!
 * Incoming URIs have full protocol specifiers: `file://<path with root>`.
 *
 * `file:` URIs are decoded with [java.net.URI], so percent-encoded characters (`%20`, UTF-8
 * names) and the Windows drive form `file:///D:/a/b` become the intended path. Values with
 * another scheme (or otherwise not parseable as a URI) fall back to stripping the `file://`
 * prefix.
 */
@JvmInline
value class Uri(val value: String) {
    /** A KeY proof file (`.key`), by its name (case-insensitive). */
    val isKeyFile: Boolean
        get() = value.substringBefore('?').substringBefore('#').lowercase().endsWith(".key")

    /** A Java source or JML specification file (`.java`, `.jml`), by its name (case-insensitive). */
    val isJavaOrJmlFile: Boolean
        get() = value.substringBefore('?').substringBefore('#').lowercase().let {
            it.endsWith(".java") || it.endsWith(".jml")
        }

    /**
     * Decodes a `file:` URI with [java.net.URI] so percent-encoded characters (`%20`, UTF-8 names)
     * and the Windows drive form `file:///D:/a/b` become the intended path. The host `localhost`
     * (`file://localhost/home/a`) denotes the local machine, like an empty authority. Any other
     * host (`file://server/share/a`) is a remote file and maps to the UNC path `//server/share/a`.
     * Values with another scheme (or otherwise not parseable as a URI) fall back to stripping the
     * `file://` prefix.
     */
    val path: Path
        get() = runCatching {
            val uri = java.net.URI(value)
            val host = uri.host
            when {
                uri.scheme != "file" || host.isNullOrEmpty() -> Paths.get(uri)
                host.equals("localhost", ignoreCase = true) -> Paths.get(java.net.URI("file", null, uri.path, null))
                else -> Paths.get("//$host${uri.path}")
            }
        }.getOrElse { Paths.get(value.removePrefix("file://")) }

    val file: File
        get() = path.toFile()
}

/** The `didOpen` languageIds analysed as Java/JML whatever the file is named. */
private val JAVA_LANGUAGE_IDS = setOf("java", "text/java", "jml")

class JmlTextDocumentService(private val server: JmlLanguageServer) : TextDocumentService {
    val repo = AstRepository(server)

    val jmlDocumentHighlighter = JmlDocumentHighlighter()
    val keyDocumentHighlighter = KeyDocumentHighlighter()
    val highlighters = listOf(jmlDocumentHighlighter, keyDocumentHighlighter)

    override fun didOpen(params: DidOpenTextDocumentParams) {
        val uri = Uri(params.textDocument.uri)
        // Never log the text of the document (it may be confidential); uri/version suffice.
        Logger.info("didOpen: {} (version {})", params.textDocument.uri, params.textDocument.version)
        // Semantic tokens for .key documents also read the buffer, so record it for every kind.
        repo.setContent(uri, params.textDocument.text, params.textDocument.version)
        if (uri.isKeyFile) {
            return
        }
        // Decide by file name as well as languageId: clients send `jml` for `.jml` spec
        // files, and an empty languageId when they detect no filetype (`nvim -u NONE`).
        val languageId = params.textDocument.languageId
        if (uri.isJavaOrJmlFile || languageId in JAVA_LANGUAGE_IDS) {
            // Analyse the text the client just opened, not the (possibly absent) file on disk.
            repo.getParseResult(uri)
        }
    }

    override fun didChange(params: DidChangeTextDocumentParams) {
        val uri = Uri(params.textDocument.uri)
        Logger.info("didChange: {} (version {})", params.textDocument.uri, params.textDocument.version)
        val change = params.contentChanges.lastOrNull() ?: return
        // Full synchronization: the last change carries the complete document text.
        repo.setContent(uri, change.text, params.textDocument.version)
        if (!uri.isKeyFile) {
            // Re-analyse so versioned push diagnostics reflect (and clear) the current buffer.
            repo.getParseResult(uri)
        }
    }

    override fun didClose(params: DidCloseTextDocumentParams) {
        val uri = Uri(params.textDocument.uri)
        Logger.info("didClose: {}", params.textDocument.uri)
        repo.publishEmptyDiagnostics(uri)
        repo.removeContent(uri)
        repo.invalidate(uri)
        repo.clearDocumentVersion(uri)
    }

    override fun didSave(params: DidSaveTextDocumentParams) {
        val uri = Uri(params.textDocument.uri)
        Logger.info("didSave: {}", params.textDocument.uri)
        repo.removeContent(uri)
        repo.invalidate(uri)
    }

    private fun supportsMarkdownHover(): Boolean {
        val formats = server.capabilities.textDocument?.hover?.contentFormat
        return formats == null || formats.isEmpty() ||
            formats.any { it.equals(MarkupKind.MARKDOWN, ignoreCase = true) }
    }

    private fun markupContent(text: String): MarkupContent =
        MarkupContent(if (supportsMarkdownHover()) MarkupKind.MARKDOWN else MarkupKind.PLAINTEXT, text)

    override fun hover(params: HoverParams): CompletableFuture<Hover?> =
        if (Uri(params.textDocument.uri).isKeyFile) {
            CompletableFuture.supplyAsync { null }
        } else {
            repo[params.textDocument]
                .thenApplyAsync {
                    val symbol = findSymbol(params.position, it)
                    if (symbol == null) {
                        findKeyword(params, it)
                    } else {
                        val text = runCatching { getHoverMessage(symbol.resolve()) }
                            .recoverCatching { getHoverMessage(symbol.calculateResolvedType()) }
                            .getOrElse { "---\nType and name unresolved" }
                        Hover(
                            markupContent(
                                """Symbol ${symbol.nameAsString}
                        ---
                        $text "
""".trimIndent()
                            )
                        )
                    }
                }.exceptionally {
                    Logger.debug(it) { "hover unavailable for ${params.textDocument.uri}" }
                    null
                }
        }

    private fun getHoverMessage(r: ResolvedDeclaration?): String = if (r is AssociableToAST && r.toAst().isPresent) {
        getHoverMessage(r.toAst().get())
    } else {
        """---\n$r"""
    }

    private fun getHoverMessage(ast: Node): String {
        val targetUri = ast.findCompilationUnit().get().storage.get().path
        val targetRange = ast.asRange
        val targetSelectionRange = targetRange.start.line
        return """---
                  $targetUri:$targetSelectionRange
                  """.trimIndent()
    }

    private fun getHoverMessage(r: ResolvedType) = if (r is AssociableToAST && r.toAst().isPresent) {
        getHoverMessage(r.toAst().get())
    } else {
        """---\n$r"""
    }

    private fun findKeyword(params: HoverParams, cu: CompilationUnit): Hover? {
        val node = findTopMostJmlishNode(params.position, cu)
        if (node != null) {
            val tokenRange = node.tokenRange.get()
            val pos = params.position.asPosition
            val javaToken = tokenRange.find { it.range.get().contains(pos) }
            return javaToken?.text?.let { retrieveDocumentation(it) }
        }
        return null
    }

    private val jmlDocumentationIndex by lazy { JmlDocumentationIndex() }

    private fun retrieveDocumentation(tokenText: String): Hover =
        jmlDocumentationIndex.get(tokenText)
            ?.let { text -> Hover(markupContent(text)) }
            ?: Hover(markupContent("No documentation given for keyword `$tokenText`"))

    override fun signatureHelp(params: SignatureHelpParams): CompletableFuture<SignatureHelp> {
        /*val path = Uri(params.textDocument.uri)
        val pos = params.position
        val active =
            params.context.activeSignatureHelp.signatures[params.context.activeSignatureHelp.activeSignature]
         */
        return CompletableFuture.supplyAsync {
            SignatureHelp()
        }
    }

    override fun declaration(params: DeclarationParams): CompletableFuture<Either<MutableList<out Location>, MutableList<out LocationLink>>> {
        if (Uri(params.textDocument.uri).isKeyFile) {
            return CompletableFuture.completedFuture(Either.forLeft(arrayListOf()))
        }
        return repo[params.textDocument]
            .thenApplyAsync { findSymbol(params.position, it) }
            .thenApplyAsync {
                resolveSymbolInDocument(
                    it,
                    linkSupport = server.capabilities.textDocument?.declaration?.linkSupport == true
                )
            }
            .exceptionally { resolveSymbolInDocument(null, linkSupport = false) }
    }

    private fun resolveSymbolInDocument(
        nameExpr: NameExpr?,
        linkSupport: Boolean
    ): Either<MutableList<out Location>, MutableList<out LocationLink>> {
        if (nameExpr != null) {
            val r = runCatching { nameExpr.resolve() }.getOrElse {
                // An unresolved name is a normal answer for "go to declaration", not an error.
                Logger.debug(it) { "cannot resolve ${nameExpr.nameAsString}" }
                return Either.forLeft(arrayListOf())
            }
            if (r is AssociableToAST && r.toAst().isPresent) {
                val ast = r.toAst().get()
                val targetUri = ast.findCompilationUnit().get().storage.get().path.toUri().toString()
                val targetRange = ast.asRange
                val targetSelectionRange = targetRange
                // TODO be more specific dependening targeted type
                return if (linkSupport) {
                    Either.forRight(
                        arrayListOf(LocationLink(targetUri, targetRange, targetSelectionRange)) as MutableList<out LocationLink>
                    )
                } else {
                    Either.forLeft(
                        arrayListOf(Location(targetUri, targetRange)) as MutableList<out Location>
                    )
                }
            }
        }
        return Either.forLeft(arrayListOf())
    }

    private fun findSymbol(position: Position, it: CompilationUnit): NameExpr? {
        val p = position.toJavaParser()
        val queue = LinkedList<Node>()
        queue.add(it)
        while (queue.isNotEmpty()) {
            val n = queue.pollLast()
            val range = n.range.get()
            val contains = range.contains(p)
            if (contains && n is NameExpr) {
                return n
            }
            if (contains) {
                queue.addAll(n.childNodes)
            }
        }
        return null
    }

    private fun findSymbolByRange(position: Position, it: ParseResult<CompilationUnit>): NameExpr? {
        if (!it.result.isPresent) return null
        var current: Node = it.result.get()
        val pos = position.toJavaParser()

        next@ while (current.range.get().contains(pos)) {
            if (current is NameExpr) {
                return current
            }

            for (child in current.childNodes) {
                if (child.range.get().contains(pos)) {
                    current = child
                    continue@next
                }
            }
        }
        return null
    }

    private fun hierarchicalDocumentSymbols(): Boolean =
        server.capabilities.textDocument?.documentSymbol?.hierarchicalDocumentSymbolSupport == true

    private fun encodeSymbols(
        uri: String,
        symbols: List<DocumentSymbol>
    ): MutableList<Either<SymbolInformation, DocumentSymbol>> =
        if (hierarchicalDocumentSymbols()) {
            symbols.map { Either.forRight<SymbolInformation, DocumentSymbol>(it) }.toMutableList()
        } else {
            val flat = mutableListOf<SymbolInformation>()
            symbols.forEach { flattenSymbol(uri, it, null, flat) }
            flat.map { Either.forLeft<SymbolInformation, DocumentSymbol>(it) }.toMutableList()
        }

    private fun flattenSymbol(
        uri: String,
        symbol: DocumentSymbol,
        container: String?,
        out: MutableList<SymbolInformation>
    ) {
        out.add(SymbolInformation(symbol.name, symbol.kind, Location(uri, symbol.range), container))
        symbol.children.orEmpty().forEach { flattenSymbol(uri, it, symbol.name, out) }
    }

    override fun documentSymbol(params: DocumentSymbolParams): CompletableFuture<MutableList<Either<SymbolInformation, DocumentSymbol>>> {
        Logger.info("documentSymbol: {}", params.textDocument.uri)
        val uri = Uri(params.textDocument.uri)
        return if (uri.isKeyFile) {
            val text = repo.contentOf(uri)
            CompletableFuture.supplyAsync {
                runCatching { KeyCatchSymbols(uri, text).run().mapNotNull { it.right } }
                    .getOrElse {
                        Logger.warn(it) { "cannot collect document symbols for $uri" }
                        emptyList()
                    }
            }.thenApply { symbols -> encodeSymbols(params.textDocument.uri, symbols) }
        } else {
            repo[uri].thenApply {
                resolveSymbol(it)
            }.thenApply { symbols -> encodeSymbols(params.textDocument.uri, symbols) }
                .exceptionally { mutableListOf() }
        }
    }

    private fun resolveSymbol(compilationUnit: CompilationUnit): List<DocumentSymbol> {
        Logger.info("Resolve symbols for compilation unit")
        val visitor = JmlCatchSymbols()
        val a = compilationUnit.accept(visitor, null) ?: arrayListOf()
        Logger.info("Symbols caught: {}", a.size)
        return a
    }

    override fun codeAction(params: CodeActionParams): CompletableFuture<MutableList<Either<Command, CodeAction>>> {
        val uri = Uri(params.textDocument.uri)
        if (uri.isKeyFile) {
            return CompletableFuture.completedFuture(universalCommands(uri).toMutableList())
        }
        return repo[uri]
            .thenApplyAsync {
                val project = server.config.get(uri.path)
                val snippetSupport = server.capabilities.textDocument
                    ?.completion?.completionItem?.snippetSupport == true
                CodeActionCollector(
                    server.actions,
                    project?.disabledCodeActions ?: emptySet(),
                    snippetSupport
                )
                    .collect(params.textDocument.uri, it, params.range)
                    .toMutableList().also { actions -> actions.addAll(universalCommands(uri)) }
            }
            .exceptionally {
                Logger.warn(it) { "code actions unavailable for $uri" }
                universalCommands(uri).toMutableList()
            }
    }

    internal fun universalCommands(uri: Uri): List<Either<Command, CodeAction>> =
        if (uri.isKeyFile) {
            emptyList()
        } else {
            listOf(Either.forLeft(CreateKeyProjectFile().command()))
        }

    override fun codeLens(params: CodeLensParams): CompletableFuture<MutableList<out CodeLens>> {
        Logger.info("codeLens: {}", params)
        val uri = Uri(params.textDocument.uri)
        if (uri.isKeyFile) {
            return CompletableFuture.completedFuture(mutableListOf())
        }
        val project = server.config.get(uri.path)
        return repo[params.textDocument].applyOn(
            CodeLensCollector(
                params.textDocument.uri,
                server.actions,
                project?.disabledCodeActions ?: emptySet()
            ),
            arrayListOf()
        )
    }

    /** Resolve is not advertised (`resolveProvider=false`); return the lens unchanged. */
    override fun resolveCodeLens(unresolved: CodeLens): CompletableFuture<CodeLens> =
        CompletableFuture.completedFuture(unresolved)

    private fun findTopMostJmlishNode(position: Position, cu: CompilationUnit): Node? =
        findTopMostJmlishNode(position.toJavaParser(), cu)

    private fun findTopMostJmlishNode(position: JPosition, cu: CompilationUnit): Node? =
        findNode(position, cu) {
            it is Jmlish ||
                (it is Modifier && it.keyword.toString().startsWith("JML_"))
        }

    private fun findNode(
        p: Position, it: Node,
        pred: (Node) -> Boolean = { it.childNodes.isEmpty() }
    ) = findNode(p.toJavaParser(), it, pred)

    private fun findNode(
        p: JPosition, it: Node,
        pred: (Node) -> Boolean = { it.childNodes.isEmpty() }
    ): Node? {
        val queue = LinkedList<Node>()
        queue.add(it)
        while (queue.isNotEmpty()) {
            val n = queue.poll()
            val contains = n.range.get().contains(p)
            if (contains && pred(n)) {
                return n
            }

            for (node in n.childNodes) {
                if (node.range.get().contains(p)) {
                    queue.add(node)
                }
            }
        }
        return null
    }

    override fun selectionRange(params: SelectionRangeParams): CompletableFuture<MutableList<SelectionRange>> {
        val uri = Uri(params.textDocument.uri)
        if (uri.isKeyFile) {
            return CompletableFuture.completedFuture(
                params.positions.map { SelectionRange(Range(it, it), null) }.toMutableList()
            )
        }
        return repo[params.textDocument]
            .thenApplyAsync { selectionRanges(it, params.positions).toMutableList() }
            .exceptionally {
                val cause = (it as? java.util.concurrent.CompletionException)?.cause ?: it
                if (cause !is NullPointerException) {
                    server.client.logMessage(
                        MessageParams(
                            MessageType.Error,
                            it.toString() + "\n" + it.stackTraceToString()

                        )
                    )
                }
                params.positions.map { p -> SelectionRange(Range(p, p), null) }.toMutableList()
            }
    }

    /**
     * The selection ranges for [positions], always one per requested position. A position outside
     * every node gets an empty range at that position instead of being dropped.
     */
    internal fun selectionRanges(cu: CompilationUnit, positions: List<Position>): List<SelectionRange> =
        positions.map { p -> findNode(p, cu)?.parentalSelectionRange ?: SelectionRange(Range(p, p), null) }

    /**
     * Semantic tokens for Java/JML and KeY files. A missing or unreadable file (or a
     * highlighter failure) degrades to an empty token list instead of a JSON-RPC error.
     */
    override fun semanticTokensFull(params: SemanticTokensParams): CompletableFuture<SemanticTokens> =
        CompletableFuture.supplyAsync {
            val doc = Uri(params.textDocument.uri)
            val text = runCatching { repo.contentOf(doc) ?: doc.path.readText() }.getOrNull()
                ?: return@supplyAsync SemanticTokens()
            runCatching {
                when {
                    doc.isKeyFile -> keyDocumentHighlighter.analyzeToken(text)
                    doc.isJavaOrJmlFile -> jmlDocumentHighlighter.analyzeToken(text)
                    else -> SemanticTokens()
                }
            }.getOrElse {
                Logger.debug(it) { "semantic tokens unavailable for ${params.textDocument.uri}" }
                SemanticTokens()
            }
        }

    override fun diagnostic(params: DocumentDiagnosticParams): CompletableFuture<DocumentDiagnosticReport> {
        Logger.info("diagnostic: {}", params)
        val path = Uri(params.textDocument.uri)
        if (path.isKeyFile) {
            return CompletableFuture.completedFuture(emptyDiagnosticReport())
        }
        return repo.getDiagnostics(path).thenApply {
            Logger.info("Found errors: {}", it)
            DocumentDiagnosticReport(RelatedFullDocumentDiagnosticReport(it))
        }.exceptionally {
            Logger.warn(it) { "diagnostics unavailable for $path" }
            emptyDiagnosticReport()
        }
    }

    private fun emptyDiagnosticReport() =
        DocumentDiagnosticReport(RelatedFullDocumentDiagnosticReport(mutableListOf()))

    /**
     * Folding is not advertised in the server capabilities; answer immediately with an
     * empty list instead of parsing the document (clients then keep their own folding).
     */
    override fun foldingRange(params: FoldingRangeRequestParams): CompletableFuture<List<FoldingRange>> =
        CompletableFuture.completedFuture(emptyList())
}

/* Returns the "smallest" parent node covering the range completely. */
fun Node.narrowDownTo(range: Range): Node? = narrowDownTo(range.asRange)
/* Returns the "smallest" parent node covering the range completely. */
tailrec fun Node.narrowDownTo(range: com.github.javaparser.Range): Node? {
    if (this.range.getOrNull()?.contains(range) ?: false) {
        for (child in childNodes) {
            if (child.range.getOrNull()?.contains(range) ?: false) {
                return child.narrowDownTo(range)
            }
        }
        return this
    }
    return null
}

/** LSP positions are 0-based and their columns are 0-based; JavaParser positions are 1-based. */
fun Position.toJavaParser() = JPosition(line + 1, character + 1)
fun JPosition.toLsp() = Position(line - 1, column - 1)

private fun <T> CompletableFuture<CompilationUnit>.applyOn(
    collector: ResultingVisitor<T>,
    default: T
): CompletableFuture<T> =
    thenApplyAsync {
        it.accept(collector, null)
        val r = collector.result
        Logger.info("Result: {}", r)
        r
    }.exceptionally {
        default
    }
