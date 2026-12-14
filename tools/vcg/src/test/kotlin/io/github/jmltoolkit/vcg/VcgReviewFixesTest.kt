/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.vcg

import com.github.javaparser.JavaParser
import com.github.javaparser.ParserConfiguration
import com.github.javaparser.ast.CompilationUnit
import com.github.javaparser.ast.body.MethodDeclaration
import com.github.javaparser.symbolsolver.JavaSymbolSolver
import com.github.javaparser.symbolsolver.resolution.typesolvers.CombinedTypeSolver
import com.github.javaparser.symbolsolver.resolution.typesolvers.JavaParserTypeSolver
import com.github.javaparser.symbolsolver.resolution.typesolvers.ReflectionTypeSolver
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import java.nio.file.Files
import java.nio.file.Path

/**
 * Regression tests for the defects found in the `tools/vcg` code review. Each case
 * inspects the *generated* query (no solver is needed: Z3 is optional in this
 * environment), so the encoding is pinned independently of a verdict.
 */
@Timeout(180)
class VcgReviewFixesTest {
    private val fixtureDir = Path.of("src/test/resources")
    private val parser = newParser(fixtureDir)
    private val cu by lazy { parse(fixtureDir.resolve("VcgExamples.java")) }

    private val unbounded = VcgOptions(mode = VerificationMode.UNBOUNDED)

    private fun newParser(root: Path): JavaParser =
        JavaParser(
            ParserConfiguration()
                .setProcessJml(true)
                .setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_21)
                .setSymbolResolver(
                    JavaSymbolSolver(
                        CombinedTypeSolver(
                            JavaParserTypeSolver(root),
                            ReflectionTypeSolver()
                        )
                    )
                )
        )

    private fun parse(file: Path): CompilationUnit {
        val result = parser.parse(file)
        assertTrue(result.isSuccessful, "$file: ${result.problems}")
        return result.result.orElseThrow()
    }

    private fun method(cu: CompilationUnit, name: String): MethodDeclaration {
        val found = cu.findAll(MethodDeclaration::class.java).filter { it.nameAsString == name }
        assertEquals(1, found.size, "expected exactly one method $name in the fixture")
        return found[0]
    }

    private fun vcgFor(name: String, options: VcgOptions = unbounded): VcgResult {
        val res = Vcg(VcgContext.of(method(cu, name)), options).verify()
        assertTrue(res.conditions.isNotEmpty(), "no VCs generated for $name")
        return res
    }

    /** Verifies [methodName] of an inline [source]: a one-file type solver rooted at a temp dir. */
    private fun vcgForSource(
        source: String,
        methodName: String,
        options: VcgOptions = unbounded,
        fileName: String = "ReviewFixes.java",
    ): VcgResult {
        val dir = Files.createTempDirectory("vcg-review-fixes")
        val file = dir.resolve(fileName)
        Files.writeString(file, source)
        val cu = newParser(dir).parse(file)
        assertTrue(cu.isSuccessful, "$file: ${cu.problems}")
        val res = Vcg(VcgContext.of(method(cu.result.orElseThrow(), methodName)), options).verify()
        assertTrue(res.conditions.isNotEmpty(), "no VCs generated for $methodName")
        return res
    }

    private fun postcondition(result: VcgResult): String =
        result.conditions.single { it.kind == "postcondition" }.obligation.toString()

    private val mapVersion = Regex("\\\$\\d+$")

    //region 1. `\old(o.f)` reads the pre-state

    @Test
    fun `old of a written receiver field reads the pre state map`() {
        for (mode in listOf(VerificationMode.UNBOUNDED, VerificationMode.BOUNDED)) {
            val post = postcondition(
                vcgFor("oldReceiverFieldClaimUnchanged", VcgOptions(mode = mode))
            )
            val eq = Regex("\\(= \\(select (fld\\\$\\S+) b\\) \\(select (fld\\\$\\S+) b\\)\\)").find(post)
            assertNotNull(eq, "expected the postcondition to compare two field-map reads ($mode):\n$post")
            val current = eq!!.groupValues[1]
            val old = eq.groupValues[2]
            assertTrue(
                mapVersion.containsMatchIn(current),
                "the live side must be a `\$n` map version ($mode):\n$post"
            )
            assertFalse(
                mapVersion.containsMatchIn(old),
                "the \\old side must be the base (un-versioned) map ($mode):\n$post"
            )
        }
    }

    @Test
    fun `old of an unwritten receiver field keeps reading the base map`() {
        val result = vcgFor("readReceiverFieldUnchanged")
        val post = postcondition(result)
        val reads = Regex("\\(select (fld\\\$[^\\s()]+) b\\)").findAll(post)
            .map { it.groupValues[1] }
            .toSet()
        assertEquals(1, reads.size, "both views must read the same (base) map:\n$post")
        val base = reads.single()
        assertFalse(mapVersion.containsMatchIn(base), "no write, so no version may exist:\n$post")
        val declarations = result.query.toString().lines().count { it.startsWith("(declare-const $base ") }
        assertEquals(1, declarations, "the field map must be declared exactly once:\n${result.query}")
    }

    //endregion

    //region 2. heap writes are never dropped
    /** The `declare-const` commands of every field map of [field]. */
    private fun fieldMapDeclarations(result: VcgResult, field: String): List<String> =
        result.query.toString().lines().filter {
            it.startsWith("(declare-const fld\$") && it.contains(".$field ")
        }

    @Test
    fun `a field store through an array element reaches the field map`() {
        val result = vcgFor("storeThroughArrayElement")
        assertEquals(
            1, fieldMapDeclarations(result, "value").size,
            "the field map must be declared exactly once:\n${result.query}"
        )
        val post = postcondition(result)
        assertTrue(
            result.query.toString().contains("(store "),
            "the store must reach the field map:\n${result.query}"
        )
        assertTrue(
            Regex("\\(= \\(select fld\\\$\\S+ \\(select pts 0\\)\\) 5\\)").containsMatchIn(post),
            "the postcondition must read the stored value through the same map:\n$post"
        )
    }

    @Test
    fun `a field store through an array element is not a tautology`() {
        val post = postcondition(vcgFor("storeThroughArrayElementClaimUnchanged"))
        val reads = Regex("\\(select (fld\\\$[^\\s()]+) \\(select pts 0\\)\\)").findAll(post)
            .map { it.groupValues[1] }
            .toSet()
        assertEquals(2, reads.size, "the \\old and the current read must differ:\n$post")
        assertTrue(reads.any { mapVersion.containsMatchIn(it) }, "one side must be a map version:\n$post")
        assertTrue(reads.any { !mapVersion.containsMatchIn(it) }, "one side must be the base map:\n$post")
    }

    @Test
    fun `a heap write performed only by a catch body survives the merge`() {
        val result = vcgFor("writeInCatch")
        assertEquals(
            1, fieldMapDeclarations(result, "value").size,
            "the field map must not be declared twice:\n${result.query}"
        )
        val post = postcondition(result)
        val reads = Regex("\\(select (fld\\\$[^\\s()]+) b\\$?\\d*\\)").findAll(post).map { it.groupValues[1] }.toSet()
        assertEquals(2, reads.size, "the \\old and the current read must differ:\n$post\n${result.query}")
        assertTrue(reads.any { mapVersion.containsMatchIn(it) }, "the catch write must version the map:\n$post")

        val valueResult = vcgFor("writeInCatchValue")
        val valuePost = postcondition(valueResult)
        assertTrue(
            Regex("\\(= \\(select fld\\\$\\S+ b\\$?\\d*\\) 5\\)").containsMatchIn(valuePost),
            "the catch write must be visible after the try:\n$valuePost\n${valueResult.query}"
        )
    }

    //endregion
}
