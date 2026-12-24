/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.cli

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ParserConfigurationTest {
    private val command = object : FileBasedCommand("test") {
        override fun run() = Unit
    }

    @Test
    fun `explicit jml key is the only JML pass`() {
        val config = command.createParserConfiguration(jmlKeys = listOf("key"))
        assertEquals(listOf(listOf("key")), config.jmlKeys)
        assertTrue(config.isProcessJml)
    }

    @Test
    fun `empty user keys use the documented default exactly once`() {
        val config = command.createParserConfiguration()
        assertEquals(listOf(listOf("key")), config.jmlKeys)
    }

    @Test
    fun `comma-separated keys become one normalized key set`() {
        val config = command.createParserConfiguration(jmlKeys = listOf("key, openjml", " esc "))
        assertEquals(listOf(listOf("key", "openjml", "esc")), config.jmlKeys)
    }

    @Test
    fun `blank keys fall back to the default`() {
        val config = command.createParserConfiguration(jmlKeys = listOf(" , "))
        assertEquals(listOf(listOf("key")), config.jmlKeys)
    }

    @Test
    fun `disabled JML clears the default key pass and turns processing off`() {
        val config = command.createParserConfiguration(jmlKeys = listOf("key"), disableJml = true)
        assertFalse(config.isProcessJml)
        assertTrue(config.jmlKeys.isEmpty())
    }

    @Test
    fun `keepJmlDocs is forwarded`() {
        val config = command.createParserConfiguration(jmlKeys = listOf("key"), keepJmlDocs = true)
        assertTrue(config.isKeepJmlDocs)
    }
}
