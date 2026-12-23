/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lsp.project

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import org.tinylog.kotlin.Logger
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.io.path.writeText

/**
 *
 * @author Alexander Weigl
 * @version 1 (04.02.24)
 */
object Project {
    internal const val FILENAME = "jmlproject.json"

    /** The hidden spelling of [FILENAME], read and watched like the visible file. */
    internal const val HIDDEN_FILENAME = ".jmlproject.json"

    /** The config file names of a folder, most specific (the hidden one) first. */
    internal val CONFIG_FILENAMES = listOf(HIDDEN_FILENAME, FILENAME)

    @OptIn(ExperimentalSerializationApi::class)
    private val json = Json {
        prettyPrint = true
        this.isLenient = true
        this.encodeDefaults = true
        this.allowStructuredMapKeys = true
        this.allowTrailingComma = true
        this.coerceInputValues = true
        this.ignoreUnknownKeys = true
    }

    /**
     * Writes [pd] to [path]. IO and serialization failures are logged with tinylog rather
     * than thrown, because saving a default project config is best-effort.
     */
    fun save(path: Path, pd: ProjectDefinition): Path {
        try {
            val string = json.encodeToString(pd)
            path.writeText(string)
        } catch (e: Exception) {
            Logger.warn(e) { "cannot save project definition to $path" }
        }
        return path
    }

    /**
     * Reads the project definition stored at [path], falling back to the default definition and
     * logging when the file cannot be read or does not contain valid JSON.
     */
    fun read(path: Path): ProjectDefinition =
        runCatching { json.decodeFromString<ProjectDefinition>(path.readText()) }
            .onFailure { Logger.warn(it) { "cannot read project definition from $path, using defaults" } }
            .getOrElse { ProjectDefinition() }

    fun create(path: Path): Path =
        path.resolve(FILENAME).let {
            if (!it.exists()) save(it, ProjectDefinition())
            it
        }

    /** Searches [path] and its parents for a `jmlproject.json`, stopping safely at the root. */
    fun find(path: Path): Path? {
        var current: Path? = path.toAbsolutePath().normalize()
        while (current != null) {
            val candidate = current.resolve(FILENAME)
            if (Files.exists(candidate)) return candidate
            val parent = current.parent
            if (parent == current) return null
            current = parent
        }
        return null
    }
}
