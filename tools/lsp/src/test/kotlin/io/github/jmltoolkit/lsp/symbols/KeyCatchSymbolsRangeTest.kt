/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lsp.symbols

import com.google.common.truth.Truth.assertThat
import io.github.jmltoolkit.lsp.Uri
import org.eclipse.lsp4j.DocumentSymbol
import org.eclipse.lsp4j.Position
import org.eclipse.lsp4j.Range
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path

private const val KEY_FILE = """
\settings {
    "keyVisibility=visible"
}

\sorts {
    Nat;
}

\schemaVariables {
    \term Nat n;
}

\rules (testChoice:testValue) {
    test_rule {
        \find(n)
        \closegoal
    }
}
"""

class KeyCatchSymbolsRangeTest {
    @Test
    fun `symbol ranges are 0-based and end after the start`(@TempDir dir: Path) {
        val keyFile = dir.resolve("sorts.key").also {
            it.toFile().writeText(KEY_FILE.trimIndent())
        }
        val symbols = KeyCatchSymbols(Uri(keyFile.toUri().toString())).run().mapNotNull { it.right }
        val rulesLine = KEY_FILE.trimIndent().lines().indexOfFirst { it.startsWith("\\rules") }

        val nat = symbols.flatMap { it.children.orEmpty() }.first { it.name == "Nat" }
        assertThat(nat.range).isEqualTo(Range(Position(5, 4), Position(5, 7)))

        val sorts = symbols.first { it.name == "Sorts" }
        assertThat(sorts.range.start).isEqualTo(Position(4, 0))

        val rules = symbols.first { it.name.startsWith("Rules") }
        assertThat(rules.range.start.line).isEqualTo(rulesLine)
        assertThat(rules.selectionRange.start).isEqualTo(rules.range.start)
        assertThat(rules.children.orEmpty().map { it.name }).contains("test_rule")

        symbols.forEach(::assertValidRanges)
    }

    private fun assertValidRanges(symbol: DocumentSymbol) {
        val r = symbol.range
        assertThat(r.end.line).isAtLeast(r.start.line)
        if (r.end.line == r.start.line) assertThat(r.end.character).isAtLeast(r.start.character)
        assertThat(symbol.selectionRange.start.line).isAtLeast(r.start.line)
        assertThat(symbol.selectionRange.end.line).isAtMost(r.end.line)
        symbol.children.orEmpty().forEach(::assertValidRanges)
    }
}
