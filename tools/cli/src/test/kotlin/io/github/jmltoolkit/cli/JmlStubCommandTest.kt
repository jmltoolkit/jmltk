/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.cli

import com.github.ajalt.clikt.core.parse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.readText
import kotlin.io.path.writeText

class JmlStubCommandTest {
    @TempDir
    lateinit var temp: Path

    private fun source(path: String, content: String): Path {
        val file = temp.resolve(path)
        file.parent.createDirectories()
        file.writeText(content)
        return file
    }

    @Test
    fun `writes packaged stubs to package directories and honours merge`() {
        val first = source(
            "src/com/example/Foo.java",
            """
            package com.example;
            public class Foo { public int a() { return 1; } }
            """.trimIndent()
        )
        val second = source(
            "src/com/example/FooSpec.java",
            """
            package com.example;
            public class Foo { public int b() { return 2; } }
            """.trimIndent()
        )
        val out = temp.resolve("out/nested")

        JmlStubCommand().parse(
            listOf("-o", out.toString(), "--merge", "com.example.Foo", first.toString(), second.toString())
        )

        val stub = out.resolve("com/example/Foo.java")
        assertTrue(stub.toFile().isFile, "expected stub at $stub")
        val text = stub.readText()
        assertTrue("int a()" in text, text)
        assertTrue("int b()" in text, text)
    }

    @Test
    fun `multiple top-level types deterministically select the primary type file name`() {
        val file = source(
            "src/com/example/Multi.java",
            """
            package com.example;
            public class Multi { public int a() { return 1; } }
            class Helper { public int b() { return 2; } }
            """.trimIndent()
        )
        val out = temp.resolve("out")
        JmlStubCommand().parse(listOf("-o", out.toString(), file.toString()))
        assertTrue(out.resolve("com/example/Multi.java").toFile().isFile)
    }
}
