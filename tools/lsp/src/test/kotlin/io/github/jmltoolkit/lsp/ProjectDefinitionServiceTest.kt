/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lsp

import com.google.common.truth.Truth.assertThat
import io.github.jmltoolkit.lsp.project.Project
import io.github.jmltoolkit.lsp.project.ProjectDefinition
import org.junit.jupiter.api.Assumptions
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFileAttributeView
import java.nio.file.attribute.PosixFilePermissions
import java.util.concurrent.TimeUnit

class ProjectDefinitionServiceTest {
    @Test
    fun `resolves a document to its enclosing workspace config`(@TempDir dir: Path) {
        val doc = dir.resolve("src/demo/A.java")
        Files.createDirectories(doc.parent)
        doc.toFile().writeText("class A {}")
        val service = ProjectDefinitionService()
        try {
            service.update(listOf(Uri(dir.toUri().toString())))
            assertThat(service.get(doc)).isNotNull()
            // initialize must not unexpectedly write a config file into the workspace
            assertThat(Files.exists(dir.resolve("jmlproject.json"))).isFalse()
        } finally {
            service.close()
        }
    }

    @Test
    fun `opt-in creation writes a default project config`(@TempDir dir: Path) {
        val service = ProjectDefinitionService(createMissingConfig = true)
        try {
            service.update(listOf(Uri(dir.toUri().toString())))
            assertThat(Files.exists(dir.resolve("jmlproject.json"))).isTrue()
        } finally {
            service.close()
        }
    }

    @Test
    fun `returns null for a document outside every workspace`(@TempDir workspace: Path, @TempDir outside: Path) {
        val service = ProjectDefinitionService()
        service.update(listOf(Uri(workspace.toUri().toString())))
        try {
            assertThat(service.get(outside.resolve("A.java"))).isNull()
        } finally {
            service.close()
        }
    }

    @Test
    fun `reloads the config after it changes`(@TempDir dir: Path) {
        val service = ProjectDefinitionService()
        try {
            service.update(listOf(Uri(dir.toUri().toString())))
            dir.resolve("jmlproject.json").toFile()
                .writeText("""{"sourcePaths":[{"path":"src"}]}""")
            assertThat(awaitDefinition(service, dir.resolve("src/A.java"))?.sourcePaths.orEmpty())
                .isNotEmpty()
        } finally {
            service.close()
        }
    }

    /** Polls [service] for a definition of [doc] whose [field] is non-empty, within ten seconds. */
    private fun awaitDefinition(service: ProjectDefinitionService, doc: Path): ProjectDefinition? {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        var definition: ProjectDefinition? = null
        while (System.nanoTime() < deadline) {
            definition = service.get(doc)
            if (definition?.sourcePaths?.isNotEmpty() == true) break
            Thread.sleep(100)
        }
        return definition
    }

    @Test
    fun `uses a hidden config when there is no visible one`(@TempDir dir: Path) {
        val service = ProjectDefinitionService()
        try {
            dir.resolve(".jmlproject.json").toFile()
                .writeText("""{"sourcePaths":[{"path":"src"}]}""")
            service.update(listOf(Uri(dir.toUri().toString())))
            assertThat(service.get(dir.resolve("src/A.java"))?.sourcePaths.orEmpty()).isNotEmpty()
        } finally {
            service.close()
        }
    }

    @Test
    fun `prefers the hidden config when both exist`(@TempDir dir: Path) {
        val service = ProjectDefinitionService()
        try {
            dir.resolve("jmlproject.json").toFile()
                .writeText("""{"sourcePaths":[{"path":"visible"}]}""")
            dir.resolve(".jmlproject.json").toFile()
                .writeText("""{"sourcePaths":[{"path":"hidden"}]}""")
            service.update(listOf(Uri(dir.toUri().toString())))
            assertThat(service.get(dir.resolve("src/A.java"))?.sourcePaths.orEmpty().map { it.path })
                .containsExactly("hidden")
        } finally {
            service.close()
        }
    }

    @Test
    fun `picks up a hidden config created after start`(@TempDir dir: Path) {
        val service = ProjectDefinitionService()
        try {
            // a bare rootUri registers a missing config for watching instead of writing one
            service.update(listOf(Uri(dir.toUri().toString())), createMissing = false)
            assertThat(service.get(dir.resolve("src/A.java"))?.sourcePaths.orEmpty()).isEmpty()

            dir.resolve(".jmlproject.json").toFile()
                .writeText("""{"sourcePaths":[{"path":"src"}]}""")
            assertThat(awaitDefinition(service, dir.resolve("src/A.java"))?.sourcePaths.orEmpty())
                .isNotEmpty()
        } finally {
            service.close()
        }
    }

    @Test
    fun `picks up a visible config created after start`(@TempDir dir: Path) {
        val service = ProjectDefinitionService()
        try {
            service.update(listOf(Uri(dir.toUri().toString())), createMissing = false)
            dir.resolve("jmlproject.json").toFile()
                .writeText("""{"sourcePaths":[{"path":"src"}]}""")
            assertThat(awaitDefinition(service, dir.resolve("src/A.java"))?.sourcePaths.orEmpty())
                .isNotEmpty()
        } finally {
            service.close()
        }
    }

    @Test
    fun `find terminates at the filesystem root`(@TempDir dir: Path) {
        val root = dir.root
        assertThat(Project.find(root)).isNull()
        assertThat(Project.find(dir.resolve("missing/nested"))).isNull()
        val candidate = dir.resolve("jmlproject.json").also { it.toFile().writeText("{}") }
        assertThat(Project.find(dir.resolve("missing/nested"))).isEqualTo(candidate)
    }

    @Test
    fun `save logs and does not throw when the directory is read-only`(@TempDir dir: Path) {
        val readOnly = Files.createDirectory(dir.resolve("read-only"))
        try {
            Assumptions.assumeTrue(
                Files.getFileStore(readOnly).supportsFileAttributeView(PosixFileAttributeView::class.java),
                "POSIX file permissions required"
            )
            Files.setPosixFilePermissions(readOnly, PosixFilePermissions.fromString("r-xr-xr-x"))
            Assumptions.assumeFalse(Files.isWritable(readOnly), "directory is still writable (e.g. running as root)")
            Project.save(readOnly.resolve("jmlproject.json"), ProjectDefinition())
            assertThat(Files.exists(readOnly.resolve("jmlproject.json"))).isFalse()
        } finally {
            runCatching { Files.setPosixFilePermissions(readOnly, PosixFilePermissions.fromString("rwxr-xr-x")) }
        }
    }
}
