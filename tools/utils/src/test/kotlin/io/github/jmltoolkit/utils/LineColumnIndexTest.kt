/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.utils

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

internal class LineColumnIndexTest {
    @Test
    fun `substring spans multiple lines`() {
        val lci = LineColumnIndex("alpha\nbeta\ngamma")

        assertThat(lci.substring(1, 1, 2, 4)).isEqualTo("alpha\nbeta")
        assertThat(lci.positionToOffset(3, 1)).isEqualTo(11)
    }

    @Test
    fun `trailing newline addresses the empty last line`() {
        val content = "a\n"
        val lci = LineColumnIndex(content)

        assertThat(lci.positionToOffset(2, 1)).isEqualTo(content.length)
        assertThat(lci.substring(1, 1, 1, 1)).isEqualTo("a")
    }

    @Test
    fun `CRLF line breaks keep offsets aligned`() {
        val lci = LineColumnIndex("a\r\nb")

        assertThat(lci.positionToOffset(2, 1)).isEqualTo(3)
        assertThat(lci.substring(1, 1, 2, 1)).isEqualTo("a\r\nb")
    }

    @Test
    fun `rejects invalid positions and ranges`() {
        val lci = LineColumnIndex("ab\ncd")

        assertThatThrownBy { lci.positionToOffset(0, 1) }
            .isInstanceOf(IllegalArgumentException::class.java)
        assertThatThrownBy { lci.positionToOffset(1, 0) }
            .isInstanceOf(IllegalArgumentException::class.java)
        assertThatThrownBy { lci.positionToOffset(3, 1) }
            .isInstanceOf(IllegalArgumentException::class.java)
        assertThatThrownBy { lci.positionToOffset(1, 4) }
            .isInstanceOf(IllegalArgumentException::class.java)
        assertThatThrownBy { lci.substring(2, 1, 1, 1) }
            .isInstanceOf(IllegalArgumentException::class.java)
        assertThatThrownBy { lci.substring(2, 1, 2, 3) }
            .isInstanceOf(IllegalArgumentException::class.java)
    }
}
