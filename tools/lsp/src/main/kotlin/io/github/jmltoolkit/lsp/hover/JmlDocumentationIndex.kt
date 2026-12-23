/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lsp.hover

/**
 * Indexes the keyword documentation in `/doc.md` by the keyword names listed in each
 * `%keywords ...` header. A section is terminated by a `-----` separator or by the next
 * `%keywords` header (or EOF), so the final section is indexed as well and keywords never
 * leak into a following section.
 */
class JmlDocumentationIndex {
    private val index by lazy {
        val map = mutableMapOf<String, String>()
        val lines = javaClass.getResourceAsStream("/doc.md")
            ?.bufferedReader()?.readLines()
            ?: error("Could not load /doc.md")

        var keys = emptySet<String>()
        val builder = StringBuilder()
        fun flush() {
            if (keys.isNotEmpty() && builder.isNotEmpty()) {
                val text = builder.toString().intern()
                for (key in keys) {
                    map[key] = text
                }
            }
            builder.clear()
            keys = emptySet()
        }
        for (line in lines) {
            when {
                line.startsWith("%keywords") -> {
                    flush()
                    keys = line.substringAfter(' ')
                        .split(' ')
                        .filter { it.isNotEmpty() }
                        .toSet()
                }

                line.startsWith("-----") -> flush()

                else -> builder.appendLine(line)
            }
        }
        // The last section ends at EOF, without a trailing separator.
        flush()
        map
    }

    fun get(entry: String) = index[entry]
}
