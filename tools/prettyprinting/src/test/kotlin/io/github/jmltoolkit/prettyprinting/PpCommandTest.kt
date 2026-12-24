/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.prettyprinting

import com.github.ajalt.clikt.core.CliktError
import com.github.ajalt.clikt.core.UsageError
import com.github.ajalt.clikt.core.parse
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path

class PpCommandTest {
    private fun rejects(vararg args: String) {
        assertThatThrownBy { PpCommand().parse(arrayOf(*args)) }
            .isInstanceOf(UsageError::class.java)
    }

    @Test
    fun `rejects non-positive widths`() {
        rejects("--width", "0")
        rejects("--width", "-5")
    }

    @Test
    fun `rejects css without full html`(@TempDir dir: Path) {
        val css = dir.resolve("pygments.css").toFile().apply { writeText("code {}") }
        rejects("--css", css.path)
        rejects("--format", "html", "--css", css.path)
        rejects("--format", "latex", "--html-full")
    }

    @Test
    fun `rejects latex flags for other formats`() {
        rejects("--format", "html", "--latex-raw")
        rejects("--format", "text", "--latex-preamble")
        rejects("--format", "latex", "--latex-raw", "--style", "monokai")
        rejects("--format", "html", "--style", "monokai")
    }

    @Test
    fun `rejects invalid style names`() {
        rejects("--format", "latex", "--style", "bad}name")
        rejects("--format", "latex", "--style", "bad\\name")
    }

    @Test
    fun `unreadable input exits with status 1`(@TempDir dir: Path) {
        val missing = dir.resolve("Missing.java").toString()
        val error = assertThrows(CliktError::class.java) { PpCommand().parse(arrayOf(missing)) }
        assertThat(error.statusCode).isEqualTo(1)
    }

    @Test
    fun `pretty print failure exits with status 3`(@TempDir dir: Path) {
        val broken = dir.resolve("Broken.java").toFile().apply { writeText("class {") }
        val error = assertThrows(CliktError::class.java) { PpCommand().parse(arrayOf("-p", broken.path)) }
        assertThat(error.statusCode).isEqualTo(3)
    }
}
