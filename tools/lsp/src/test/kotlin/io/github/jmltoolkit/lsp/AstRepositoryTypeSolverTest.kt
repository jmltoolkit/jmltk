/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lsp

import com.github.javaparser.ast.body.ClassOrInterfaceDeclaration
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

class AstRepositoryTypeSolverTest : TestUtilities() {
    @Test
    fun `resolves a project class from a sibling source file`(@TempDir dir: Path) {
        val pkg = dir.resolve("src/demo")
        Files.createDirectories(pkg)
        val helper = pkg.resolve("Helper.java")
            .also { it.toFile().writeText("package demo; public class Helper { }") }
        val main = pkg.resolve("Main.java")
            .also { it.toFile().writeText("package demo; class Main extends Helper { }") }

        val repo = languageServer.jmlTextDocumentService.repo
        repo.getParseResult(Uri(helper.toUri().toString())).get()
        val cu = repo.getParseResult(Uri(main.toUri().toString())).get().result.get()

        val extended = cu.findFirst(ClassOrInterfaceDeclaration::class.java).get().extendedTypes.first()
        assertThat(extended.resolve().describe()).isEqualTo("demo.Helper")
    }

    @Test
    fun `the parse that discovers the source folder is re-analysed with it`(@TempDir dir: Path) {
        val pkg = dir.resolve("src/demo")
        Files.createDirectories(pkg)
        pkg.resolve("Helper.java").toFile().writeText("package demo; public class Helper { }")
        val main = pkg.resolve("Main.java")
            .also { it.toFile().writeText("package demo; class Main extends Helper { }") }

        val repo = languageServer.jmlTextDocumentService.repo
        val uri = Uri(main.toUri().toString())
        // The first parse registers `src`; its AST predates the solver rebuild and is not cached.
        repo.getParseResult(uri).get()
        // The next request must be analysed by the rebuilt solver.
        val cu = repo.getParseResult(uri).get().result.get()

        val extended = cu.findFirst(ClassOrInterfaceDeclaration::class.java).get().extendedTypes.first()
        assertThat(extended.resolve().describe()).isEqualTo("demo.Helper")
    }

    @Test
    fun `a source folder that does not exist does not break later resolution`(@TempDir dir: Path) {
        val repo = languageServer.jmlTextDocumentService.repo
        // e.g. the root derived from an unsaved buffer in a package not created yet
        repo.addSourceFolder(dir.resolve("missing/src"))

        val pkg = dir.resolve("src/demo")
        Files.createDirectories(pkg)
        val helper = pkg.resolve("Helper.java")
            .also { it.toFile().writeText("package demo; public class Helper { }") }
        val main = pkg.resolve("Main.java")
            .also { it.toFile().writeText("package demo; class Main extends Helper { }") }
        repo.getParseResult(Uri(helper.toUri().toString())).get()
        val cu = repo.getParseResult(Uri(main.toUri().toString())).get().result.get()

        val extended = cu.findFirst(ClassOrInterfaceDeclaration::class.java).get().extendedTypes.first()
        assertThat(extended.resolve().describe()).isEqualTo("demo.Helper")
    }
}
