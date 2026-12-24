/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lint

import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.ServiceLoader

class RuleDocumentationTest {
    @Test
    fun `every registered lint rule has generated documentation`() {
        val loader = RuleDocumentationTest::class.java.classLoader
        val ruleNames = ServiceLoader.load(LintRule::class.java).map { it.javaClass.name }.distinct()
        assertTrue(ruleNames.isNotEmpty())
        val missing = ruleNames.filter { loader.getResource("META-INF/docs/$it.md") == null }
        assertTrue(missing.isEmpty(), "Missing generated rule documentation: $missing")
    }

    @Test
    fun `abstract helper has no generated documentation`() {
        val loader = RuleDocumentationTest::class.java.classLoader
        assertNull(loader.getResource("META-INF/docs/${LintRuleVisitor::class.java.name}.md"))
    }
}
