/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lsp.project

import kotlinx.serialization.Serializable

/**
 * The settings stored in a `jmlproject.json` file.
 *
 * @author Alexander Weigl
 * @version 1 (04.02.24)
 */
@Serializable
data class ProjectDefinition(
    var enabledKeys: Set<String> = setOf(),
    var usedKeys: Set<Set<String>> = setOf(),
    var sourcePaths: List<SourcePath> = listOf(),
    /** Fully qualified [io.github.jmltoolkit.lint.LintRule] class names to disable (the SARIF `ruleId`). */
    var disabledLinter: Set<String> = setOf(),
    /** [io.github.jmltoolkit.lsp.actions.LspAction.id] values of the code actions that must not be offered. */
    var disabledCodeActions: Set<String> = setOf(
        "jml.verify.liskov",
        "jml.welldefinedness-check",
    ),
)

@Serializable
data class SourcePath(var path: String, var dependsOn: List<String> = listOf())
