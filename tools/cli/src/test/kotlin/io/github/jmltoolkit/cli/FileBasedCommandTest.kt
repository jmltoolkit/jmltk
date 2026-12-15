/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.cli

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class FileBasedCommandTest {
    private val command = object : FileBasedCommand("test") {
        override fun run() = Unit
    }

    @Test
    fun `JML processing is enabled by default`() {
        assertTrue(command.createParserConfiguration().isProcessJml)
    }

    @Test
    fun `JML processing can be disabled`() {
        assertFalse(command.createParserConfiguration(disableJml = true).isProcessJml)
    }
}
