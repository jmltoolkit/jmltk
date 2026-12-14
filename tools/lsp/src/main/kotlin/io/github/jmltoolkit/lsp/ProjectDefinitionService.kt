/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lsp

import io.github.jmltoolkit.lsp.project.Project
import io.github.jmltoolkit.lsp.project.ProjectDefinition
import java.io.IOException
import java.nio.file.ClosedWatchServiceException
import java.nio.file.Path
import java.nio.file.StandardWatchEventKinds
import java.nio.file.WatchService
import java.util.concurrent.TimeUnit

/**
 * Maps documents to the [ProjectDefinition] of the nearest enclosing `jmlproject.json`.
 *
 * The definitions are created (when missing) and loaded for every workspace folder passed to
 * [update]; a daemon watcher reloads a definition when its file changes.
 */
class ProjectDefinitionService {
    private val lock = Any()

    private var rootFolders: List<Path> = listOf()
    private var configFiles: Set<Path> = setOf()

    private var config: MutableMap<Path, ProjectDefinition> = hashMapOf()

    private var backgroundThread: Thread? = null
    private var watchService: WatchService? = null

    /**
     * Returns the definition of the nearest enclosing config of [document], or `null` when the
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

    fun update(workspaceFolders: List<Uri>) {
        removeWatchers()
        synchronized(lock) {
            rootFolders = workspaceFolders.map { it.path.toAbsolutePath().normalize() }
            configFiles = rootFolders.map { Project.create(it).toAbsolutePath().normalize() }.toSet()
            config = configFiles.associateWith { Project.read(it) }.toMutableMap()
        }
        newWatchers()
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
        val fs = synchronized(lock) { rootFolders.firstOrNull() }?.fileSystem ?: return
        val ws = fs.newWatchService()
        synchronized(lock) {
            for (configFile in configFiles) {
                configFile.parent?.register(ws, StandardWatchEventKinds.ENTRY_MODIFY)
            }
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
            config[configPath] = Project.read(configPath)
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
