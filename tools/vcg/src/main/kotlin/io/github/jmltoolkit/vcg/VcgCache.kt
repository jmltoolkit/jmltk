/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.vcg

import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.Properties
import java.util.concurrent.ConcurrentHashMap

/**
 * Storage for previously computed solver answers of verification-condition queries.
 *
 * The keys are content hashes (see [VcgFacade.contentKey]): two verification runs
 * whose queries send the exact same content to the SMT solver share an entry, no
 * matter how the individual conditions are named.
 *
 * Implementations must be thread-safe: [VcgFacade.check] is invoked concurrently
 * from the facade's [java.util.concurrent.ForkJoinPool].
 */
interface VcgCache {
    /** The stored per-condition statuses for [key], or `null` when absent. */
    fun get(key: String): List<VcgResult.Status>?

    /** Remembers [statuses] (one entry per condition, in emission order) for [key]. */
    fun put(key: String, statuses: List<VcgResult.Status>)

    /** Number of cached queries. */
    val size: Int

    /** Re-reads the persisted state (no-op for in-memory caches). */
    fun load() {}

    /** Writes the state to the backing store (no-op for in-memory caches). */
    fun save() {}
}

/** A process-local [VcgCache] that is never persisted. */
class InMemoryVcgCache : VcgCache {
    private val entries = ConcurrentHashMap<String, List<VcgResult.Status>>()

    override fun get(key: String): List<VcgResult.Status>? = entries[key]

    override fun put(key: String, statuses: List<VcgResult.Status>) {
        entries[key] = statuses
    }

    override val size: Int
        get() = entries.size
}

/**
 * A [VcgCache] persisted as a [java.util.Properties] file: one entry per query, the
 * value being the comma-separated per-condition statuses in emission order.
 *
 * [load] is invoked by the caller (e.g. before starting a verification run) and
 * [save] afterwards; both are no-ops when the file does not exist / is unreadable.
 * An unparsable entry (a corrupt or older-format value) is skipped while the
 * remaining entries are kept: file content never aborts a load.
 */
class FileVcgCache(private val file: Path) : VcgCache {
    private val entries = ConcurrentHashMap<String, List<VcgResult.Status>>()

    override fun get(key: String): List<VcgResult.Status>? = entries[key]

    override fun put(key: String, statuses: List<VcgResult.Status>) {
        entries[key] = statuses
    }

    override val size: Int
        get() = entries.size

    override fun load() {
        // A reload is a fresh snapshot: stale entries must disappear even when the
        // file is missing, unreadable or corrupt.
        entries.clear()
        if (!Files.exists(file)) return
        val props = Properties()
        try {
            Files.newInputStream(file).use { props.load(it) }
        } catch (e: IOException) {
            // a corrupt or half-written cache is not an error: start fresh
            return
        } catch (e: IllegalArgumentException) {
            // malformed property text (e.g. a bad \uXXXX escape): start fresh
            return
        }
        for ((key, value) in props) {
            val statuses = parse(value.toString()) ?: continue
            entries[key.toString()] = statuses
        }
    }

    override fun save() {
        var tmp: Path? = null
        try {
            val target = file.toAbsolutePath()
            val parent = target.parent
            parent?.let { Files.createDirectories(it) }
            val dir = parent ?: target.root ?: Path.of(".")
            // write to a sibling temp file first, then atomically replace the target:
            // a crash or full disk during the write leaves the previous cache intact
            tmp = Files.createTempFile(dir, tempFilePrefix(target), ".tmp")
            val props = Properties()
            for ((key, statuses) in entries) {
                props.setProperty(key, statuses.joinToString(",") { it.name })
            }
            Files.newOutputStream(tmp).use { props.store(it, "vcg solver-result cache (content-hash -> statuses)") }
            try {
                Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (e: AtomicMoveNotSupportedException) {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING)
            }
            tmp = null
        } catch (e: IOException) {
            // ignore: a read-only location must not abort a verification run
        } catch (e: IllegalArgumentException) {
            // invalid temp-file prefix/dir must not abort a verification run either
        } finally {
            if (tmp != null) {
                try {
                    Files.deleteIfExists(tmp)
                } catch (_: IOException) {
                    // best-effort cleanup of a temp file from a failed save
                }
            }
        }
    }

    /**
     * `Files.createTempFile` requires a prefix of at least three characters and the
     * random suffix must still fit into the platform file-name limit. Short cache
     * names (e.g. `--vcg-cache x`) are padded, long ones truncated.
     */
    private fun tempFilePrefix(target: Path): String {
        val name = target.fileName?.toString().orEmpty().ifEmpty { "vcg-cache" }
        val prefix = name.take(80) + "."
        return if (prefix.length < 3) prefix.padEnd(3, '_') else prefix
    }

    /** Parses one comma-separated status list, or `null` for an unparsable value
     *  (a corrupt or older-format entry is skipped, not an error). */
    private fun parse(value: String): List<VcgResult.Status>? {
        if (value.isEmpty()) return emptyList()
        return try {
            val parts = value.split(',')
            if (parts.any { it.isEmpty() }) null else parts.map { VcgResult.Status.valueOf(it) }
        } catch (e: IllegalArgumentException) {
            null
        }
    }
}
