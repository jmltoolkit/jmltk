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
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

/**
 * Review fixes for the recursive `\sum` model (the base-case zero must have the
 * element sort, not the mode's integer sort) and for the persisted solver-result
 * cache (an unparsable entry must not abort `load()`).
 *
 * The `\sum` assertions inspect the generated query text only: Z3 is not required
 * and the tests must pass without it.
 */
@Timeout(120)
class ReviewFixesSumAndCacheTest {
    @TempDir
    lateinit var tempDir: Path

    private fun parse(fileName: String, source: String): CompilationUnit {
        val sourceRoot = tempDir.resolve(fileName.removeSuffix(".java"))
        Files.createDirectories(sourceRoot)
        val file = sourceRoot.resolve(fileName)
        Files.writeString(file, source)
        val parser = JavaParser(
            ParserConfiguration()
                .setProcessJml(true)
                .setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_21)
                .setSymbolResolver(
                    JavaSymbolSolver(
                        CombinedTypeSolver(
                            JavaParserTypeSolver(sourceRoot),
                            ReflectionTypeSolver()
                        )
                    )
                )
        )
        val result = parser.parse(file)
        assertTrue(result.isSuccessful, "$fileName: ${result.problems}")
        return result.result.orElseThrow()
    }

    private fun method(cu: CompilationUnit, name: String): MethodDeclaration =
        cu.findAll(MethodDeclaration::class.java).first { it.nameAsString == name }

    private fun sumQuery(cu: CompilationUnit, methodName: String): String {
        val result = Vcg(VcgContext.of(method(cu, methodName)), VcgOptions(mode = VerificationMode.BOUNDED)).verify()
        assertTrue(result.conditions.isNotEmpty(), "no VCs generated for $methodName")
        return result.query.toString()
    }

    // The recursive function is declared once per array sort; the base-case zero
    // is `((_ int2bv <element width>) 0)` and the declared result sort equals the
    // element sort. Before the fix the zero was always the mode's 32-bit literal,
    // so `long[]`/`byte[]`/`short[]` definitions had mismatched `ite` branches.
    private fun assertWellSortedSum(query: String, elementWidth: Int) {
        val fnName = if (elementWidth == 32) "jmlSum" else "jmlSum\$bv32_bv$elementWidth"
        val marker = "(define-fun-rec $fnName "
        assertTrue(query.contains(marker), "missing `$marker` in:\n$query")
        val definition = query.substringAfter(marker)
        val expectedHead =
            "((a (Array (_ BitVec 32) (_ BitVec $elementWidth))) (lo (_ BitVec 32)) (hi (_ BitVec 32)))" +
                " (_ BitVec $elementWidth) (ite (bvsle hi lo) ((_ int2bv $elementWidth) 0) "
        assertTrue(
            definition.startsWith(expectedHead),
            "the definition of $fnName must declare the element sort and type its zero at that sort" +
                " (element width $elementWidth):\n${definition.take(400)}"
        )
        // the recursive branch is an element-sorted addition and the index arithmetic
        // stays at the 32-bit index sort
        assertTrue(
            definition.contains("(bvadd ($fnName a lo (bvsub hi ((_ int2bv 32) 1)))"),
            "the recursive branch of $fnName must stay at the element sort $elementWidth:\n${definition.take(400)}"
        )
    }

    private val sumWidthsSource = """
        class SumWidths {
            //@ requires a != null;
            //@ ensures true;
            static boolean sumInt(int[] a) {
                //@ assert (\sum int j; 0 <= j && j < a.length; a[j]) >= 0;
                return true;
            }

            //@ requires a != null;
            //@ ensures true;
            static boolean sumLong(long[] a) {
                //@ assert (\sum int j; 0 <= j && j < a.length; a[j]) >= 0;
                return true;
            }

            //@ requires a != null;
            //@ ensures true;
            static boolean sumByte(byte[] a) {
                //@ assert (\sum int j; 0 <= j && j < a.length; a[j]) >= 0;
                return true;
            }

            //@ requires a != null;
            //@ ensures true;
            static boolean sumShort(short[] a) {
                //@ assert (\sum int j; 0 <= j && j < a.length; a[j]) >= 0;
                return true;
            }
        }
    """.trimIndent()

    @Test
    fun `sum zero has the element sort in bounded mode`() {
        val cu = parse("SumWidths.java", sumWidthsSource)
        assertWellSortedSum(sumQuery(cu, "sumInt"), 32)
        assertWellSortedSum(sumQuery(cu, "sumLong"), 64)
        assertWellSortedSum(sumQuery(cu, "sumByte"), 8)
        assertWellSortedSum(sumQuery(cu, "sumShort"), 16)
    }

    @Test
    fun `sum over a non-integer element sort is rejected`() {
        val cu = parse(
            "SumBoolean.java",
            """
            class SumBoolean {
                //@ requires a != null;
                //@ ensures true;
                static boolean sumBoolean(boolean[] a) {
                    //@ assert (\sum int j; 0 <= j && j < a.length; a[j]) == 0;
                    return true;
                }
            }
            """.trimIndent()
        )
        val ex = assertThrows(UnsupportedFeatureException::class.java) {
            Vcg(VcgContext.of(method(cu, "sumBoolean")), VcgOptions(mode = VerificationMode.BOUNDED)).verify()
        }
        assertTrue(ex.message!!.contains("not integer-valued"), ex.message)
    }

    @Test
    fun `cache load skips an unparsable entry and keeps the valid ones`() {
        val file = tempDir.resolve("vcg-cache.properties")
        Files.writeString(
            file,
            """
            good=PROVEN,FAILED
            info=UNKNOWN
            broken=PROVEN,BOGUS
            """.trimIndent()
        )
        val cache = FileVcgCache(file)
        // Status.valueOf threw here before the fix; file content must never abort the load
        cache.load()
        assertEquals(listOf(VcgResult.Status.PROVEN, VcgResult.Status.FAILED), cache.get("good"))
        assertEquals(listOf(VcgResult.Status.UNKNOWN), cache.get("info"))
        assertNull(cache.get("broken"))
        assertEquals(2, cache.size)
    }

    @Test
    fun `cache save works with short target file names`() {
        val file = tempDir.resolve("x")
        val cache = FileVcgCache(file)
        cache.put("short", listOf(VcgResult.Status.PROVEN, VcgResult.Status.UNKNOWN))
        cache.save()
        assertTrue(Files.exists(file), "cache file must be written for a short name")
        val reloaded = FileVcgCache(file)
        reloaded.load()
        assertEquals(listOf(VcgResult.Status.PROVEN, VcgResult.Status.UNKNOWN), reloaded.get("short"))
    }

    @Test
    fun `cache load survives malformed property text`() {
        val file = tempDir.resolve("vcg-cache-bad-escape.properties")
        // Properties.load rejects the malformed \uXXXX escape; load() must start fresh
        Files.writeString(file, "key=\\uZZZZ\n")
        val cache = FileVcgCache(file)
        cache.load()
        assertEquals(0, cache.size)
    }
}
