/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.stat

import com.github.javaparser.JavaParser
import com.github.javaparser.ParserConfiguration
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class ModelMethodUsageTest {
    @Test
    fun `counts model methods and spec usages`() {
        val stats = stats(
            """
            class A {
                /*@ model_behavior
                    requires true;
                    ensures \result > 0;
                    model int m() { return 1; }
                @*/
                /*@ requires m() > 0; @*/
                int f() { return 1; }
            }
            """.trimIndent()
        )
        assertThat(stats[StatisticKey.totalModelMethods]).isEqualTo(1)
        assertThat(stats[StatisticKey.MODEL_METHOD_USAGES]).isEqualTo(1)
        assertThat(stats[StatisticKey.UNUSED_MODEL_METHODS]).isEqualTo(0)
    }

    @Test
    fun `unused model methods are counted`() {
        val stats = stats(
            """
            class A {
                /*@ model_behavior
                    requires true;
                    ensures \result > 0;
                    model int m() { return 1; }
                @*/
                int f() { return 1; }
            }
            """.trimIndent()
        )
        assertThat(stats[StatisticKey.UNUSED_MODEL_METHODS]).isEqualTo(1)
    }

    @Test
    fun `java body calls do not count as spec usages`() {
        val stats = stats(
            """
            class A {
                /*@ model_behavior
                    requires true;
                    ensures \result > 0;
                    model int m() { return 1; }
                @*/
                int f() { return m(); }
            }
            """.trimIndent()
        )
        assertThat(stats[StatisticKey.MODEL_METHOD_USAGES]).isEqualTo(0)
        assertThat(stats[StatisticKey.UNUSED_MODEL_METHODS]).isEqualTo(1)
    }

    @Test
    fun `accessible and proof-script expressions count as model usages`() {
        val stats = stats(
            """
            class A {
                int[] a;
                /*@ model int m() { return 1; } @*/
                //@ accessible a : (\forall int i; i >= 0 ==> m() > 0);
                //@ requires (\forall int i; i >= 0 ==> m() > 0);
                void f() {
                    //@ assert m() > 0 \by { auto; instantiate var: "x" with: m() > 0; };
                }
            }
            """.trimIndent()
        )
        assertThat(stats[StatisticKey.MODEL_METHOD_USAGES]).isEqualTo(4)
        assertThat(stats[StatisticKey.UNUSED_MODEL_METHODS]).isEqualTo(0)
    }

    private fun stats(code: String): Statistics {
        val cu = parser.parse(code).result.orElseThrow()
        val statistics = Statistics()
        JmlStatisticsReporter().visit(cu, statistics)
        return statistics.summary()
    }

    private val parser =
        JavaParser(
            ParserConfiguration().apply {
                setProcessJml(true)
                setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_21)
            }
        )
}
