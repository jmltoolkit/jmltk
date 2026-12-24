/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.stat

import com.github.javaparser.JavaParser
import com.github.javaparser.ParserConfiguration
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class SpecMetricsTest {
    @Test
    fun `counts top-level disjuncts`() {
        val stats = stats(
            """
            class A {
                /*@ requires a > 0 || b > 0 || c > 0;
                    ensures \result > 0 && (\result == a || \result == b);
                @*/
                int f(int a, int b, int c) { return a; }
            }
            """.trimIndent()
        )
        assertThat(stats[StatisticKey.REQUIRES_DISJUNCTS]).isEqualTo(3)
        assertThat(stats[StatisticKey.MAX_REQUIRES_DISJUNCTS]).isEqualTo(3)
        assertThat(stats[StatisticKey.ENSURES_DISJUNCTS]).isEqualTo(1)
    }

    @Test
    fun `aggregates complexity and max depth`() {
        val stats = stats(
            """
            class A {
                /*@ requires (\forall int i; i >= 0 ==> (\exists int j; j > i));
                    ensures (\forall int k; k > 0);
                @*/
                int f() { return 0; }
            }
            """.trimIndent()
        )
        assertThat(stats[StatisticKey.totalQuantifiers]).isEqualTo(3)
        assertThat(stats[StatisticKey.QUANTIFIER_MAX_DEPTH]).isEqualTo(2)
        assertThat(stats[StatisticKey.QUANTIFIER_ALTERNATIONS]).isEqualTo(1)
        assertThat(stats[StatisticKey.SPEC_COMPLEXITY]).isEqualTo(25)
        assertThat(stats[StatisticKey.SPEC_NODES]).isEqualTo(26)
    }

    @Test
    fun `includes jml statements and class expressions`() {
        val stats = stats(
            """
            class A {
                /*@ invariant x >= 0; @*/
                int x;
                void m(int x) {
                    /*@ assert x > 0; @*/
                }
            }
            """.trimIndent()
        )
        assertThat(stats[StatisticKey.SPEC_NODES]).isEqualTo(8)
        assertThat(stats[StatisticKey.SPEC_COMPLEXITY]).isEqualTo(2)
    }

    @Test
    fun `includes signals and represents expressions`() {
        val stats = stats(
            """
            class A {
                int x;
                /*@ represents x = (\forall int i; i > 0); @*/
                /*@ signals (Exception e) (\exists int i; i > 0); @*/
                void m() {}
            }
            """.trimIndent()
        )
        assertThat(stats[StatisticKey.totalQuantifiers]).isEqualTo(2)
        assertThat(stats[StatisticKey.QUANTIFIER_MAX_DEPTH]).isEqualTo(1)
        assertThat(stats[StatisticKey.SPEC_NODES]).isEqualTo(16)
        assertThat(stats[StatisticKey.SPEC_COMPLEXITY]).isEqualTo(12)
    }

    @Test
    fun `includes proof script argument expressions`() {
        val without =
            stats(
                """
                class A {
                    void m() {
                        //@ assert x > 0;
                    }
                }
                """.trimIndent()
            )
        val withProof =
            stats(
                """
                class A {
                    void m() {
                        //@ assert x > 0 \by { auto; instantiate var: "x" with: (\exists int j; j > 0); };
                    }
                }
                """.trimIndent()
            )
        assertThat(without[StatisticKey.SPEC_NODES]).isEqualTo(4)
        assertThat(without[StatisticKey.SPEC_COMPLEXITY]).isEqualTo(1)
        assertThat(withProof[StatisticKey.totalQuantifiers]).isEqualTo(1)
        assertThat(withProof[StatisticKey.SPEC_NODES]).isEqualTo(13)
        assertThat(withProof[StatisticKey.SPEC_COMPLEXITY]).isEqualTo(8)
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
