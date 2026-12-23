/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lint

import com.github.javaparser.TokenRange
import com.github.javaparser.ast.Node

/**
 * A single lint finding reported by a [LintRule].
 *
 * Example:
 * ```kotlin
 * val problem = LintProblem("ERROR", "message", range, null, "names", "JML-GHOST-1")
 * ```
 *
 * @property level one of [LintRule.HINT], [LintRule.WARN] or [LintRule.ERROR]
 * @property message the rendered diagnostic text
 * @property location the source token range, or null when no location is available
 * @property cause the underlying exception for internal rule failures
 * @property category the optional rule category
 * @property ruleId the stable diagnostic rule identifier
 * @property artifactUri the source file URI when known
 * @author Alexander Weigl
 * @version 1 (13.10.22)
 */
data class LintProblem(
    val level: String,
    val message: String,
    val location: TokenRange?,
    val cause: Throwable?,
    val category: String?,
    val ruleId: String,
    val artifactUri: String? = null,
) {
    constructor(level: String, message: String, location: TokenRange?, ruleId: String) : this(
        level, message, location,
        null, null, ruleId
    )
}

/**
 * Returns the source URI of the compilation unit containing [node], when it was
 * parsed from or associated with a file storage.
 */
internal fun artifactUriOf(node: Node): String? =
    node.findCompilationUnit().orElse(null)?.getStorage()?.orElse(null)?.getPath()?.toUri()?.toString()
