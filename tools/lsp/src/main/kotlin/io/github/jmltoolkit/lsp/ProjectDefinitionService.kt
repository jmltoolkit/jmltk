/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lsp

import io.github.jmltoolkit.lsp.project.Project
import io.github.jmltoolkit.lsp.project.ProjectDefinition
import org.tinylog.kotlin.Logger
import java.io.IOException
import java.nio.file.ClosedWatchServiceException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardWatchEventKinds
import java.nio.file.WatchService
import java.util.concurrent.TimeUnit

/**
 * Maps documents to the [ProjectDefinition] of the `jmlproject.json` of the workspace folder that
 * contains them.
 *
 * The definitions are created (when missing) and loaded for every workspace folder passed to
 * [update]; a daemon watcher reloads or resets a definition when its file changes or disappears.
 */
class ProjectDefinitionService {
    private val lock = Any()

    private var rootFolders: List<Path> = listOf()
    private var configFiles: Set<Path> = setOf()

    private var config: MutableMap<Path, ProjectDefinition> = hashMapOf()

    private var backgroundThread: Thread? = null
    private var watchService: WatchService? = null

    /**
     * Returns the definition of the workspace config that applies to [document], or `null` when the
     * document is outside every workspace folder.
     */
    fun get(document: Path): ProjectDefinition? {
        var directory: Path? = document.toAbsolutePath().normalize()
        synchronized(lock) {
            while (directory != null) {
                val candidate = directory.resolve(Project.FILENAME)
                if (candidate in configFiles) return config[candidate]
                if (directory == directory.root) return null
                directory = directory.parent
            }
        }
        return null
    }

    /**
     * Registers the `jmlproject.json` of each folder. With [createMissing] a folder without one
     * gets a default file (the client named it a workspace folder); otherwise a missing file is
     * only watched, so the server does not write into a directory the client never declared
     * a workspace (a bare `rootUri`/`rootPath`).
     */
    fun update(workspaceFolders: List<Uri>, createMissing: Boolean = true) {
        synchronized(lock) {
            removeWatchers()
            rootFolders = workspaceFolders.map { it.path.toAbsolutePath().normalize() }
            configFiles = rootFolders.map { folder ->
                val file = if (createMissing) Project.create(folder) else folder.resolve(Project.FILENAME)
                file.toAbsolutePath().normalize()
            }.toSet()
            config = configFiles.associateWith { if (Files.exists(it)) Project.read(it) else ProjectDefinition() }
                .toMutableMap()
            newWatchers()
        }
    }

    /** Stops the watcher thread and releases its watch service. */
    fun close() {
        synchronized(lock) {
            removeWatchers()
        }
    }

    private fun removeWatchers() {
        backgroundThread?.interrupt()
        backgroundThread = null
        try {
            watchService?.close()
        } catch (_: IOException) {
            // the watcher thread may already have closed the service
        }
        watchService = null
    }

    private fun newWatchers() {
        val fs = rootFolders.firstOrNull()?.fileSystem ?: return
        val ws = try {
            fs.newWatchService()
        } catch (e: IOException) {
            Logger.warn(e) { "cannot watch the project config files" }
            return
        }
        val kinds = arrayOf(
            StandardWatchEventKinds.ENTRY_CREATE,
            StandardWatchEventKinds.ENTRY_MODIFY,
            StandardWatchEventKinds.ENTRY_DELETE
        )
        for (configFile in configFiles) {
            val parent = configFile.parent ?: continue
            runCatching { parent.register(ws, *kinds) }
                .onFailure { Logger.warn(it) { "cannot watch $parent" } }
        }
        watchService = ws
        backgroundThread = Thread(Watcher(ws), "jmlproject-watcher").also {
            it.isDaemon = true
            it.start()
        }
    }

    /** Reloads [configPath] when it is one of the registered config files. */
    private fun updateConfig(configPath: Path) {
        synchronized(lock) {
            if (configPath !in configFiles) return
            config[configPath] =
                if (Files.exists(configPath)) Project.read(configPath) else ProjectDefinition()
        }
    }

    inner class Watcher(
        private val ws: WatchService,
    ) : Runnable {
        override fun run() {
            try {
                ws.use {
                    while (!Thread.currentThread().isInterrupted) {
                        val key = ws.poll(1, TimeUnit.SECONDS) ?: continue
                        val directory = key.watchable() as? Path
                        for (event in key.pollEvents()) {
                            if (event.kind() == StandardWatchEventKinds.OVERFLOW) continue
                            val context = event.context() as? Path ?: continue
                            val configPath = (directory?.resolve(context) ?: context).toAbsolutePath().normalize()
                            updateConfig(configPath)
                        }
                        if (!key.reset()) break
                    }
                }
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            } catch (_: ClosedWatchServiceException) {
                // the service was closed by removeWatchers() or its thread was interrupted
            }
        }
    }
}
