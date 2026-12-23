/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lsp

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.CliktError
import com.github.ajalt.clikt.core.UsageError
import com.github.ajalt.clikt.core.parse
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.int
import com.google.gson.GsonBuilder
import org.eclipse.lsp4j.jsonrpc.Launcher
import org.eclipse.lsp4j.launch.LSPLauncher
import org.eclipse.lsp4j.services.LanguageClient
import org.eclipse.lsp4j.services.LanguageServer
import org.tinylog.Logger
import org.tinylog.configuration.Configuration
import java.io.InputStream
import java.io.OutputStream
import java.io.PrintWriter
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.nio.file.Files
import java.nio.file.Paths
import java.nio.file.attribute.PosixFilePermissions
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

/**
 * Entry point of the JMLtk language server.
 *
 * @author Alexander Weigl
 * @version 1 (10.07.22)
 */
object Main {
    @JvmStatic
    fun main(args: Array<String>) {
        val command = JmlLspCommand()
        try {
            command.parse(args)
        } catch (e: UsageError) {
            command.echoFormattedHelp(e)
            exitProcess(2)
        } catch (e: CliktError) {
            command.echoFormattedHelp(e)
            exitProcess(e.statusCode)
        }
    }
}

/**
 * Parses and dispatches CLI arguments for the server, returning the process exit status and
 * writing usage/errors through [echo]. Runners are injectable so tests can assert the
 * no-mode/usage and mode-dispatch behavior without opening a real server or exiting the JVM.
 */
internal fun runLspCli(
    args: Array<String>,
    echo: (String) -> Unit = { System.err.println(it) },
    launchStdio: (InputStream, OutputStream) -> Unit = { i, o -> launchLanguageServer(i, o) },
    launchServer: (Int) -> Unit = { runAsServer(it) },
    launchClient: (Int) -> Unit = { runAsClient(it) },
): Int {
    val command = JmlLspCommand(launchStdio, launchServer, launchClient, echo)
    return try {
        command.parse(args)
        0
    } catch (e: UsageError) {
        command.echoFormattedHelp(e)
        2
    } catch (e: CliktError) {
        command.echoFormattedHelp(e)
        e.statusCode
    }
}

/**
 * The `jmltk-lsp` command. A mode (`--stdio`, `--server <port>` or `--client <port>`) is
 * required; running without one prints usage and exits nonzero. Logging is disabled by
 * default and only writes to the explicitly requested `--log-file` (created with owner-only
 * permissions where supported).
 */
class JmlLspCommand(
    private val launchStdioOverride: ((InputStream, OutputStream) -> Unit)? = null,
    private val launchServerOverride: ((Int) -> Unit)? = null,
    private val launchClientOverride: ((Int) -> Unit)? = null,
    echoHandler: ((String) -> Unit)? = null,
) : CliktCommand("jmltk-lsp") {
    init {
        if (echoHandler != null) {
            configureContext {
                echoMessage = { _, message, _, _ ->
                    echoHandler(message.toString())
                    Unit
                }
            }
        }
    }

    private val traceEnabled by option("--trace", help = "Trace LSP messages (- for stderr, otherwise a file)")

    private val stdioMode by option("--stdio", help = "Run the language server over stdin/stdout").flag()
    private val serverMode by option("--server", help = "Listen for one client on the given TCP port").int()
    private val client by option("--client", help = "Connect to a listening server on the given TCP port").int()

    private val logFile by option("--log-file", help = "Optional log file (disabled by default)")

    override fun run() {
        if (!stdioMode && serverMode == null && client == null) {
            throw UsageError("No server mode selected. Use --stdio, --server <port>, or --client <port>.")
        }
        configureLogging(logFile)
        try {
            when {
                stdioMode -> launchStdioOverride?.invoke(System.`in`, System.out)
                    ?: launchLanguageServer(System.`in`, System.out, trace = traceEnabled)

                serverMode != null -> launchServerOverride?.invoke(serverMode!!) ?: runAsServer(serverMode!!)

                client != null -> launchClientOverride?.invoke(client!!) ?: runAsClient(client!!)
            }
        } catch (e: Exception) {
            Logger.error(e)
        }
    }

    fun createServerLauncher(
        server: LanguageServer,
        input: InputStream,
        output: OutputStream
    ): Launcher<LanguageClient> = createServerLauncher(server, input, output, traceEnabled, null)

    companion object {
        @JvmStatic
        fun configureJson(builder: GsonBuilder): GsonBuilder = builder
    }
}

/** Configures tinylog: no console/file output unless [logFile] is explicitly given. */
internal fun configureLogging(logFile: String?) {
    fun set(key: String, value: String) = runCatching { Configuration.set(key, value) }
    set("writer.console", "disabled")
    if (logFile == null) {
        set("level", "off")
        return
    }
    runCatching {
        val path = Paths.get(logFile).toAbsolutePath()
        path.parent?.let { Files.createDirectories(it) }
        if (!Files.exists(path)) Files.createFile(path)
        runCatching { Files.setPosixFilePermissions(path, PosixFilePermissions.fromString("rw-------")) }
    }
    set("writer", "file")
    set("writer.level", "debug")
    set("writer.file", logFile)
    set("writer.format", "{date} {class}.{method}(): {message}")
}

internal fun launchLanguageServer(
    input: InputStream,
    output: OutputStream,
    trace: String? = null,
    onClose: (() -> Unit)? = null,
) {
    val server = JmlLanguageServer()
    val executor = Executors.newCachedThreadPool { runnable ->
        Thread(runnable, "jml-lsp").apply { isDaemon = false }
    }
    val launcher = createServerLauncher(server, input, output, trace, executor)
    val client: LanguageClient = launcher.remoteProxy
    server.connect(client)
    val listening = launcher.startListening()
    Thread({
        try {
            listening.get()
        } catch (_: Exception) {
            // disconnection/cancellation still tears the connection down below
        } finally {
            runCatching { server.shutdown().get(2, TimeUnit.SECONDS) }
            runCatching { input.close() }
            runCatching { output.close() }
            executor.shutdownNow()
            runCatching { onClose?.invoke() }
        }
    }, "jml-lsp-cleanup").apply {
        isDaemon = true
        start()
    }
}

private fun createServerLauncher(
    server: LanguageServer,
    input: InputStream,
    output: OutputStream,
    trace: String?,
    executor: java.util.concurrent.ExecutorService?,
): Launcher<LanguageClient> {
    val builder = LSPLauncher.Builder<LanguageClient>()
        .setLocalService(server)
        .setRemoteInterface(LanguageClient::class.java)
        .setInput(input)
        .setOutput(output)
        .validateMessages(true)
        .configureGson(JmlLspCommand::configureJson)
        .setClassLoader(JmlLspCommand::class.java.classLoader)
    if (executor != null) {
        builder.setExecutorService(executor)
    }
    if (trace != null) {
        Logger.info("Tracing enabled: {}", trace)
        if (trace == "-") {
            builder.traceMessages(PrintWriter(System.err))
        } else {
            builder.traceMessages(PrintWriter(trace))
        }
    }
    return builder.create()
}

private fun runAsClient(port: Int) {
    val socket = Socket("localhost", port)
    socket.tcpNoDelay = true
    socket.keepAlive = true
    launchLanguageServer(socket.getInputStream(), socket.getOutputStream()) {
        runCatching { socket.close() }
    }
}

private fun runAsServer(port: Int) {
    ServerSocket(port, 1, InetAddress.getLoopbackAddress()).use { serverSocket ->
        Logger.info("Listening on {}", serverSocket.localSocketAddress)
        while (!serverSocket.isClosed) {
            val socket = try {
                serverSocket.accept()
            } catch (e: SocketException) {
                Logger.debug(e) { "server socket closed" }
                break
            } catch (e: Exception) {
                Logger.error(e)
                continue
            }
            socket.tcpNoDelay = true
            socket.keepAlive = true
            try {
                launchLanguageServer(socket.getInputStream(), socket.getOutputStream()) {
                    runCatching { socket.close() }
                }
            } catch (e: Exception) {
                Logger.error(e)
                runCatching { socket.close() }
            }
        }
    }
}
