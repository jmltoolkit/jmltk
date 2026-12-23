/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.prettyprinting

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class JmlFmtTest {
    @Test
    fun `formats a whole compilation unit`() {
        val out = JmlFmt().pp("public class A { int f(){return 1;} }", 100)
        val expected = """
            public class A {
              int f() {
                return 1;
              }
            }
        """.trimIndent() + "\n"
        assertThat(out).isEqualTo(expected)
    }

    @Test
    fun `preserves jml comments`() {
        val out = JmlFmt().pp("public class A { /*@ requires x > 0; @*/ int f(){return 1;} }", 100)
        assertThat(out).contains("/*@ requires x > 0; @*/")
        assertThat(out).contains("int f()")
    }

    @Test
    fun `preserves jml line comments`() {
        val out = JmlFmt().pp("class A { //@ invariant x > 0;\n int x; }", 100)
        assertThat(out).contains("//@ invariant x > 0;")
        assertThat(out).doesNotContain("// @")
    }

    @Test
    fun `classifies jml and ordinary comments`() {
        assertThat(isJmlComment("/*@ invariant x > 0; @*/")).isTrue()
        assertThat(isJmlComment("//@ requires x > 0;")).isTrue()
        assertThat(isJmlComment("/*+@ invariant x > 0; @*/")).isTrue()
        assertThat(isJmlComment("//+KEY@ ghost x;")).isTrue()
        assertThat(isJmlComment("//-KEY@ ghost x;")).isTrue()
        assertThat(isJmlComment("//+openjml@ inline")).isTrue()
        assertThat(isJmlComment("/*+KEY@ requires x > 0; @*/")).isTrue()
        assertThat(isJmlComment("/*+key+openjml@ F*/")).isTrue()
        assertThat(isJmlComment("//+KEY-ESC@ ghost x;")).isTrue()
        assertThat(isJmlComment("//-KEY-ESC@ ghost x;")).isTrue()
        assertThat(isJmlComment("/*+key-openjml@ invariant x > 0; @*/")).isTrue()
        assertThat(isJmlComment("//+\$key@ ghost x;")).isTrue()
        assertThat(isJmlComment("/*+clé@ invariant x > 0; @*/")).isTrue()
        assertThat(isJmlComment("/*+@ empty tag */")).isTrue()
        assertThat(isJmlComment("/*user@example*/")).isFalse()
        assertThat(isJmlComment("//user@example")).isFalse()
    }

    @Test
    fun `reformats ordinary block comments containing at signs`() {
        val out = JmlFmt().pp("class A {\n/*user@example\n     continuation */\nint x;\n}\n", 100)
        assertThat(out).contains("  /*user@example\n  continuation */")
        assertThat(out).doesNotContain("     continuation")
    }

    @Test
    fun `reindents multiline jml block comments moved deeper`() {
        val input = "class A {\n/*@ requires x > 0;\n    ensures x > 0; @*/\nint f() { return 1; }\n}\n"
        val out = JmlFmt().pp(input, 100)
        assertThat(out).contains("  /*@ requires x > 0;\n      ensures x > 0; @*/")
        assertThat(out).contains("  int f()")
    }

    @Test
    fun `preserves tagged jml comments`() {
        val line = JmlFmt().pp("class A {\n//+KEY@ ghost \\bigint hash = 0;\nint x;\n}\n", 100)
        assertThat(line).contains("//+KEY@ ghost \\bigint hash = 0;")
        assertThat(line).doesNotContain("// +KEY@")

        val block = JmlFmt().pp("class A {\n/*+KEY@ invariant x > 0; @*/\nint x;\n}\n", 100)
        assertThat(block).contains("/*+KEY@ invariant x > 0; @*/")
    }

    @Test
    fun `preserves multi-key negative-key and unicode tagged jml comments`() {
        val line = JmlFmt().pp("class A {\n//+KEY-ESC@ ghost int x;\n//+\$clé@ ghost int y;\nint z;\n}\n", 100)
        assertThat(line).contains("//+KEY-ESC@ ghost int x;")
        assertThat(line).contains("//+\$clé@ ghost int y;")

        val block = JmlFmt().pp("class A {\n/*+key-openjml@ invariant x > 0; @*/\nint x;\n}\n", 100)
        assertThat(block).contains("/*+key-openjml@ invariant x > 0; @*/")
    }

    @Test
    fun `formats tagged jml block comments with the shared prefix check`() {
        val out = JmlFmt().pp("class A {\n/*+@ invariant x > 0; @*/\nint x;\n}\n", 100)
        assertThat(out).contains("  /*+@ invariant x > 0; @*/")
    }

    @Test
    fun `formatting is idempotent`() {
        val fmt = JmlFmt()
        val source =
            "class A {\n" +
                "  //@ requires x > 0;\n" +
                "  /*@ requires x > 0;\n" +
                "      ensures x > 0; @*/\n" +
                "  int f() {\n" +
                "    return 1;\n" +
                "  }\n" +
                "}\n"
        val once = fmt.pp(source, 100)
        assertThat(fmt.pp(once, 100)).isEqualTo(once)
        assertThat(once).contains("//@ requires x > 0;")
        assertThat(once).contains("ensures x > 0; @*/")
    }
}
