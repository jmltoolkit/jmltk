/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.jml2java

import com.github.javaparser.ast.Node

/**
 * Reports a JML construct that [Jml2JavaTranslator] cannot translate into Java.
 *
 * @property node the offending AST node
 * @property reason human-readable explanation of why the construct is unsupported
 */
class UnsupportedJmlException(
    val node: Node,
    val reason: String
) : RuntimeException("$reason (at tokens ${formatTokenRange(node)})") {
    companion object {
        private fun formatTokenRange(node: Node): String {
            val range = node.tokenRange.orElse(null)?.toRange()?.orElse(null) ?: return "unknown"
            val begin = range.begin
            val end = range.end
            return "${begin.line}:${begin.column}-${end.line}:${end.column}"
        }
    }
}
