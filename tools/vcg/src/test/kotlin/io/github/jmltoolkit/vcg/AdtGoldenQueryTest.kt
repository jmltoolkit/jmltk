/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.vcg

import com.github.javaparser.JavaParser
import com.github.javaparser.ParserConfiguration
import com.github.javaparser.ast.body.MethodDeclaration
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path

/**
 * Golden snapshot of the ADT query, kept in its own resource file so datatype
 * declarations do not leak into the shared `VcgExamples.java` snapshots.
 */
class AdtGoldenQueryTest {
    @Test
    fun adtQueryMatchesGoldenSnapshot() {
        val cu =
            JavaParser(ParserConfiguration().setProcessJml(true))
                .parse(javaClass.getResourceAsStream("/AdtExamples.java")!!)
                .result
                .orElseThrow()
        val method =
            cu.findAll(MethodDeclaration::class.java).first { it.nameAsString == "adtLengthAppend" }
        val query =
            Vcg(VcgContext.of(method), VcgOptions(mode = VerificationMode.UNBOUNDED))
                .verify()
                .query
                .toString()
                .trimEnd() + "\n"
        val goldenPath = Path.of("src/test/resources/golden/adtLengthAppend__U.smt2")
        if (System.getenv("UPDATE_GOLDEN") == "1") {
            Files.writeString(goldenPath, query, StandardCharsets.UTF_8)
        } else {
            val golden = Files.readString(goldenPath, StandardCharsets.UTF_8)
            assertEquals(golden, query)
        }
    }
}
