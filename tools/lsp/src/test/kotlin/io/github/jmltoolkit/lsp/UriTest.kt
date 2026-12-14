/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lsp

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Assumptions
import org.junit.jupiter.api.Test
import java.io.File
import java.nio.file.Paths

class UriTest {
    @Test
    fun `decodes percent-encoded paths`() {
        assertThat(Uri("file:///tmp/a%20b/Foo.java").path)
            .isEqualTo(Paths.get("/tmp/a b/Foo.java"))
    }

    @Test
    fun `decodes non-ASCII names`() {
        assertThat(Uri("file:///tmp/%C3%A4/Foo.java").path)
            .isEqualTo(Paths.get("/tmp/ä/Foo.java"))
    }

    @Test
    fun `keeps the Windows drive form`() {
        Assumptions.assumeTrue(File.separatorChar == '\\')
        assertThat(Uri("file:///D:/a/b/Foo.java").path).isEqualTo(Paths.get("D:/a/b/Foo.java"))
    }

    @Test
    fun `maps an authority to a UNC path`() {
        assertThat(Uri("file://server/share/a.java").path)
            .isEqualTo(Paths.get("//server/share/a.java"))
    }
}
