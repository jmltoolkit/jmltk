/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lsp

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test
import java.io.File

class DependencyHygieneTest {
    @Test
    fun `runtime classpath has no duplicate proofjava javaparser or KeY UI`() {
        val entries = System.getProperty("java.class.path").orEmpty().split(File.pathSeparator)
        assertThat(entries).isNotEmpty()
        assertThat(entries.filter { it.contains("proofjava", ignoreCase = true) }).isEmpty()
        assertThat(entries.filter { it.contains("key.ui", ignoreCase = true) }).isEmpty()
    }

    @Test
    fun `lsp module uses the root project version`() {
        val workspace = File(System.getProperty("jmltk.lsp.workspace") ?: "workspace")
        val root = workspace.absoluteFile.parentFile.parentFile.parentFile
        val expected = File(root, "gradle.properties").readLines()
            .first { it.startsWith("version=") }
            .substringAfter('=')
            .trim()
        assertThat(System.getProperty("jmltk.lsp.projectVersion")).isEqualTo(expected)
    }
}
