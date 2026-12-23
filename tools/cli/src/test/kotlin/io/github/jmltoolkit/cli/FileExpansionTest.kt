/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.cli

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import kotlin.io.path.createDirectories
import kotlin.io.path.createFile
import kotlin.io.path.createSymbolicLinkPointingTo
import kotlin.io.path.writeText

class FileExpansionTest {
    @TempDir
    lateinit var temp: Path

    @Test
    fun `expands directories in deterministic sorted order`() {
        val root = temp.resolve("root")
        root.resolve("z.java").apply { parent.createDirectories(); writeText("class Z {}") }
        root.resolve("a").apply { createDirectories() }
        root.resolve("a/x.java").writeText("class X {}")
        root.resolve("b.java").writeText("class B {}")
        root.resolve("notes.txt").createFile()

        val expanded = expandInputFiles(listOf(root.toFile()))

        assertEquals(
            listOf("a/x.java", "b.java", "z.java"),
            expanded.map { root.relativize(it.toPath()).toString().replace('\\', '/') }
        )
    }

    @Test
    fun `directory symlink cycles terminate and are not followed`() {
        val root = temp.resolve("cycle")
        root.createDirectories()
        root.resolve("A.java").writeText("class A {}")
        val link = root.resolve("loop")
        try {
            link.createSymbolicLinkPointingTo(root)
        } catch (e: UnsupportedOperationException) {
            assumeTrue(false, "symlinks unsupported: ${e.message}")
        } catch (e: IOException) {
            assumeTrue(false, "cannot create symlink: ${e.message}")
        }

        val expanded = expandInputFiles(listOf(root.toFile()))

        assertEquals(listOf("A.java"), expanded.map { root.relativize(it.toPath()).toString().replace('\\', '/') })
    }

    @Test
    fun `reports unreadable directories`() {
        val root = temp.resolve("unreadable")
        root.createDirectories()
        root.resolve("Ok.java").writeText("class Ok {}")
        val blocked = root.resolve("blocked")
        blocked.createDirectories()
        val permissions = try {
            Files.getPosixFilePermissions(blocked)
        } catch (e: UnsupportedOperationException) {
            assumeTrue(false, "POSIX permissions unsupported")
            return
        }
        try {
            Files.setPosixFilePermissions(blocked, PosixFilePermissions.fromString("---------"))
        } catch (e: IOException) {
            assumeTrue(false, "cannot change permissions: ${e.message}")
            return
        }
        try {
            assumeTrue(!Files.isReadable(blocked), "running with permissions that can read chmod 000 dirs")
            val errors = mutableListOf<String>()
            val expanded = expandInputFiles(listOf(root.toFile())) { errors.add(it) }
            assertTrue(expanded.any { it.name == "Ok.java" }, expanded.toString())
            assertTrue(errors.any { it.contains("blocked") }, errors.toString())
        } finally {
            Files.setPosixFilePermissions(blocked, permissions)
        }
    }
}
