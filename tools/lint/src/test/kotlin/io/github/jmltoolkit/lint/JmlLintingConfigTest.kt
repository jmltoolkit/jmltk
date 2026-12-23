/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lint

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.ServiceLoader

class JmlLintingConfigTest {
    @Test
    fun `spec visibility flag disables the visibility rule`() {
        val without = JmlLintingFacade(JmlLintingConfig(checkSpecVisibility = false)).linters
        assertTrue(
            without.none { it.javaClass.simpleName == "SpecVisibilityValidator" },
            "SpecVisibilityValidator must be disabled when checkSpecVisibility=false",
        )
        val with = JmlLintingFacade(JmlLintingConfig()).linters
        assertTrue(
            with.any { it.javaClass.simpleName == "SpecVisibilityValidator" },
            "SpecVisibilityValidator must be registered by default",
        )
    }

    @Test
    fun `disabled rules are skipped by the facade`() {
        val rule = ServiceLoader.load(LintRule::class.java).first()
        val config = JmlLintingConfig(disabledRules = setOf(rule.javaClass.name))
        assertTrue(config.isDisabled(rule))
        assertFalse(JmlLintingFacade(config).linters.any { it.javaClass.name == rule.javaClass.name })
    }
}
