/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.stat

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test
import java.util.concurrent.Callable
import java.util.concurrent.Executors

class StatisticsTest {
    @Test
    fun `fresh statistics exposes built-in defaults through string lookup`() {
        val stats = Statistics()
        assertThat(stats["TOTAL_METHODS"]).isEqualTo(0)
        assertThat(stats["total_methods"]).isEqualTo(0)
        assertThat(stats["Spec_Lines"]).isEqualTo(0)
        assertThat(stats["\\REQUIRES"]).isEqualTo(0)
        assertThat(stats["NOT_A_STATISTIC"]).isNull()
    }

    @Test
    fun `built-in keys are registered eagerly`() {
        val keys = StatisticKeys.keys
        val expected =
            listOf(
                "TOTALCLASSES",
                "TOTAL_METHODS",
                "TOTAL_FIELDS",
                "SPECIFIED_METHODS",
                "GHOST_FIELDS",
                "totalModelMethods",
                "pureMethods",
                "totalQuantifiers",
                "SPEC_LINES",
                "SPEC_NODES",
                "SPEC_COMPLEXITY",
                "QUANTIFIER_MAX_DEPTH",
                "MODEL_METHOD_USAGES",
                "UNUSED_MODEL_METHODS",
            )
        expected.forEach { name ->
            assertThat(keys).containsKey(StatisticKeys.normalize(name))
        }
    }

    @Test
    fun `parameterized keys register under their initialized normalized name`() {
        val key = StatisticKeys.binder("\\forall")
        assertThat(key.name).isEqualTo("BINDER_FORALL")
        assertThat(StatisticKeys.keys["BINDER_FORALL"]).isSameInstanceAs(key)
        assertThat(StatisticKeys.keys).doesNotContainKey("")

        val constructed = StatisticKey.ArbitraryIntSumKey("CUSTOM_KEY")
        assertThat(StatisticKeys.keys["CUSTOM_KEY"]).isSameInstanceAs(constructed)
        assertThat(StatisticKeys.keys).doesNotContainKey("")
    }

    @Test
    fun `addition only contains keys present in either operand`() {
        val left = Statistics()
        left[StatisticKey.SPEC_LINES] = 3
        left[StatisticKey.QUANTIFIER_MAX_DEPTH] = 7
        val right = Statistics()
        right[StatisticKey.TOTAL_METHODS] = 2
        right[StatisticKey.QUANTIFIER_MAX_DEPTH] = 3

        val sum = left + right
        assertThat(sum[StatisticKey.SPEC_LINES]).isEqualTo(3)
        assertThat(sum[StatisticKey.TOTAL_METHODS]).isEqualTo(2)
        assertThat(sum[StatisticKey.QUANTIFIER_MAX_DEPTH]).isEqualTo(7)
        assertThat(sum[StatisticKey.REQUIRES_DISJUNCTS]).isEqualTo(0)
        assertThat(sum.data().keys)
            .containsExactly(
                StatisticKey.SPEC_LINES,
                StatisticKey.TOTAL_METHODS,
                StatisticKey.QUANTIFIER_MAX_DEPTH
            )
    }

    @Test
    fun `double sum key was removed`() {
        assertThat(StatisticKey::class.java.declaredClasses.map { it.simpleName })
            .doesNotContain("DoubleSumKey")
    }

    @Test
    fun `concurrent registration produces complete registry snapshot`() {
        val executor = Executors.newFixedThreadPool(4)
        try {
            val tasks =
                (0 until 20).map { i ->
                    Callable {
                        val key = StatisticKeys.binder("THREAD_$i")
                        assertThat(StatisticKeys.keys["BINDER_THREAD_$i"]).isSameInstanceAs(key)
                    }
                }
            executor.invokeAll(tasks).forEach { it.get() }
            val keys = StatisticKeys.keys
            (0 until 20).forEach { i ->
                assertThat(keys).containsKey("BINDER_THREAD_$i")
            }
        } finally {
            executor.shutdownNow()
        }
    }
}
