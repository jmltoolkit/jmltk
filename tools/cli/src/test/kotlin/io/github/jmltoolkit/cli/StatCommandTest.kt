/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.cli

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayInputStream
import java.nio.file.Path
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.io.path.writeText

class StatCommandTest {
    @TempDir
    lateinit var temp: Path

    private fun example(): Path {
        val file = temp.resolve("Example.java")
        file.writeText(
            """
            public class Example {
                /*@ requires x > 0; ensures \result > 0; @*/
                int f(int x) { return x; }
            }
            """.trimIndent()
        )
        return file
    }

    @Test
    fun `json output honours column filtering`() {
        val result = runCliProcess("stat", "-t", "json", "--column", "SPEC_LINES", example().toString())
        assertEquals(0, result.exitCode, result.stderr)
        assertTrue(result.stdout.contains("\"SPEC_LINES\": 1"), result.stdout)
        assertFalse(result.stdout.contains("COMPLEXITY"), result.stdout)
    }

    @Test
    fun `csv output honours column filtering`() {
        val result = runCliProcess("stat", "-t", "csv", "--column", "SPEC_LINES", example().toString())
        assertEquals(0, result.exitCode, result.stderr)
        val lines = result.stdout.trim().lines()
        assertEquals("TYPE,NAME,SPEC_LINES", lines.first())
        assertTrue(lines.any { it.contains("TOTAL") && it.endsWith(",1") }, result.stdout)
    }

    @Test
    fun `text output honours column filtering`() {
        val result = runCliProcess("stat", "-t", "text", "--column", "SPEC_LINES", example().toString())
        assertEquals(0, result.exitCode, result.stderr)
        assertTrue(result.stdout.contains("SPEC_LINES"), result.stdout)
        assertFalse(result.stdout.contains("COMPLEXITY"), result.stdout)
    }

    @Test
    fun `xml output uses shared row abstraction and honours column filtering`() {
        val result = runCliProcess("stat", "-t", "xml", "--column", "SPEC_LINES", example().toString())
        assertEquals(0, result.exitCode, result.stderr)
        assertTrue(result.stdout.contains("name=\"SPEC_LINES\""), result.stdout)
        assertFalse(result.stdout.contains("COMPLEXITY"), result.stdout)
        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(ByteArrayInputStream(result.stdout.toByteArray()))
        assertEquals("statistics", document.documentElement.tagName)
        assertTrue(document.getElementsByTagName("row").length > 0, result.stdout)
    }

    @Test
    fun `disable-jml turns JML processing off`() {
        val enabled = runCliProcess("stat", "-t", "json", "--column", "CONTRACT_METHOD", example().toString())
        val disabled = runCliProcess(
            "stat", "-t", "json", "--column", "CONTRACT_METHOD", "--disable-jml", example().toString()
        )
        assertEquals(0, enabled.exitCode, enabled.stderr)
        assertEquals(0, disabled.exitCode, disabled.stderr)
        assertTrue(enabled.stdout.contains("\"CONTRACT_METHOD\": 1"), enabled.stdout)
        assertFalse(disabled.stdout.contains("CONTRACT_METHOD"), disabled.stdout)
    }
}
