/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lint

import io.github.jmltoolkit.lint.rules.DefaultNullity

/**
 * Configuration of the JML linter facade and its rules.
 *
 * Example:
 * ```kotlin
 * val config = JmlLintingConfig(checkSpecVisibility = false, disabledRules = setOf("..."))
 * val facade = JmlLintingFacade(config)
 * ```
 *
 * `disabledRules` accepts current fully-qualified rule class names and the
 * former `com.github.jmlparser.lint.rules` names of [io.github.jmltoolkit.lint.rules.AllowedJmlClauses]
 * and [io.github.jmltoolkit.lint.rules.PurityValidator]. The legacy
 * `checkNameClashes` and `checkMissingNames` properties are retained as
 * deprecated no-ops for source compatibility with existing callers.
 *
 * @author Alexander Weigl
 * @version 1 (12/29/21)
 */
data class JmlLintingConfig(
    /** Legacy unused flag retained as a no-op for source compatibility. */
    @Deprecated("Unused legacy flag; this option has no effect.")
    val checkNameClashes: Boolean = true,
    /** Legacy unused flag retained as a no-op for source compatibility. */
    @Deprecated("Unused legacy flag; this option has no effect.")
    val checkMissingNames: Boolean = true,
    /**
     * The default nullity for a top-level class (JML Reference Manual, §3.4).
     * The standard default is `non_null_by_default`, but it may be altered by tools.
     */
    val topLevelNullity: DefaultNullity = DefaultNullity.NON_NULL,
    /**
     * Whether the JSpecify nullness annotations (`@NullMarked`, `@NullUnmarked`,
     * `@NonNullApi`, `@NonNullFields`) should be taken into account by the nullity
     * lint rules, with their semantics. Disabled by default; when disabled, JSpecify
     * annotations are ignored and only the JML default nullity modifiers and their
     * annotation forms are checked.
     */
    val checkJspecifyNullness: Boolean = false,
    /**
     * Whether the visibility of names referenced in JML specifications should be
     * checked against the privacy level of the specification context: an expression
     * in a context of a given privacy level may only refer to names at that level
     * or more visible, and only where Java visibility rules also permit it
     * (e.g. a public invariant may not mention a private field).
     */
    val checkSpecVisibility: Boolean = true,
    /**
     * Fully qualified [LintRule] class names that are skipped by [JmlLintingFacade], i.e. the
     * `disabledLinter` entries of a `jmlproject.json`. Former
     * `com.github.jmlparser.lint.rules.*` names of moved rules are accepted as aliases.
     */
    val disabledRules: Set<String> = emptySet(),
) {
    fun isDisabled(lintRule: LintRule): Boolean {
        val name = lintRule.javaClass.name
        if (name in disabledRules) return true
        return legacyRuleAliases.any { (legacy, canonical) ->
            canonical == name && legacy in disabledRules
        }
    }

    companion object {
        /** Former rule package names kept working for existing `jmlproject.json` files. */
        private val legacyRuleAliases = mapOf(
            "com.github.jmlparser.lint.rules.AllowedJmlClauses" to
                "io.github.jmltoolkit.lint.rules.AllowedJmlClauses",
            "com.github.jmlparser.lint.rules.PurityValidator" to
                "io.github.jmltoolkit.lint.rules.PurityValidator",
        )
    }
}
