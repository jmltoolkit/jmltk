/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.cli

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class CommandHelpTest {
    private val commands = listOf("jml2java", "lint", "stat", "wd", "xpath", "stubby")

    @Test
    fun `help texts do not contain the copy-pasted Clikt sample`() {
        for (command in commands) {
            val result = runCliProcess(command, "--help")
            assertEquals(0, result.exitCode, "$command --help: ${result.stderr}")
            assertFalse(
                result.stdout.contains("customer and subscription", ignoreCase = true),
                "$command --help still contains the Clikt sample:\n${result.stdout}"
            )
            assertFalse(result.stdout.isBlank(), "$command --help is empty")
            assertTrue(result.stdout.startsWith("Usage: jmltk $command"), result.stdout)
        }
    }

    @Test
    fun `stat help no longer exposes the dead verbose option`() {
        val result = runCliProcess("stat", "--help")
        assertEquals(0, result.exitCode, result.stderr)
        assertFalse(result.stdout.contains("--verbose"), result.stdout)
        assertFalse(result.stdout.contains("Level of verbosity"), result.stdout)
    }
}
