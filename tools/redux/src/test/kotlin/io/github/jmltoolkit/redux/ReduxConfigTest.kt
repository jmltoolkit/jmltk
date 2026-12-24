/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.redux

import com.github.javaparser.JavaParser
import com.github.javaparser.ParserConfiguration
import com.github.javaparser.ast.Node
import com.github.javaparser.ast.body.ClassOrInterfaceDeclaration
import com.github.javaparser.symbolsolver.JavaSymbolSolver
import com.github.javaparser.symbolsolver.resolution.typesolvers.ReflectionTypeSolver
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatExceptionOfType
import org.junit.jupiter.api.Test
import java.util.ServiceLoader

internal class ReduxConfigTest {
    @Test
    fun disableAndEnableUseClassNameKeys() {
        val config = ReduxConfig()
        config.disable(LambdaReplacer::class.java)

        assertThat(config.isEnabled(LambdaReplacer::class.java.name)).isFalse()
        assertThat(config.isEnabled(AddForeachCountVariable::class.java.name)).isTrue()
        assertThat(config.getDisabled()).containsExactly(LambdaReplacer::class.java.name)

        config.enable(LambdaReplacer::class.java)
        assertThat(config.isEnabled(LambdaReplacer::class.java.name)).isTrue()
        assertThat(config.getDisabled()).isEmpty()
    }

    @Test
    fun disabledSetIsImmutableCopy() {
        val config = ReduxConfig()
        config.disable(LambdaReplacer::class.java)
        val snapshot = config.getDisabled()

        assertThatExceptionOfType(UnsupportedOperationException::class.java)
            .isThrownBy { (snapshot as MutableSet<String>).add("other") }
        config.disable(RecordClassBuilder::class.java)
        assertThat(snapshot).containsExactly(LambdaReplacer::class.java.name)
    }

    @Test
    fun serviceLoaderDiscoversAllTransformersWithNoArgConstructors() {
        val providers = ServiceLoader.load(Transformer::class.java).map { it.javaClass.name }.toSet()

        assertThat(providers).contains(
            AddForeachCountVariable::class.java.name,
            RecordClassBuilder::class.java.name,
            LambdaReplacer::class.java.name
        )
        assertThat(ServiceLoader.load(Transformer::class.java).toList()).hasSize(3)
    }

    @Test
    fun facadeSkipsDisabledTransformerAndReturnsNonNullNodes() {
        val disabledConfig = ReduxConfig()
        disabledConfig.disable(LambdaReplacer::class.java)
        val facade = ReduxFacade.create(disabledConfig)
        val cu = parseLambdaClass()
        val result: List<Node> = facade.apply(listOf(cu))

        assertThat(result).hasSize(1)
        assertThat(result.single()).isSameAs(cu)
        assertThat(cu.findAll(ClassOrInterfaceDeclaration::class.java).map { it.nameAsString })
            .noneMatch { it.startsWith("__GENERATED_") }

        val enabledFacade = ReduxFacade.create(ReduxConfig())
        val enabledCu = parseLambdaClass()
        val enabledResult: List<Node> = enabledFacade.apply(listOf(enabledCu))
        assertThat(enabledResult).hasSize(1)
        assertThat(enabledResult.single()).isSameAs(enabledCu)
        assertThat(enabledCu.findAll(ClassOrInterfaceDeclaration::class.java).map { it.nameAsString })
            .anyMatch { it.startsWith("__GENERATED_") }
    }

    @Test
    fun explicitTransformerListFiltersThroughConfigOnlyOnCreate() {
        val config = ReduxConfig()
        val facade = ReduxFacade(config, listOf(AddForeachCountVariable()))
        val cu = parseLambdaClass()
        val result: List<Node> = facade.apply(listOf(cu))

        assertThat(result.single()).isSameAs(cu)
        assertThat(cu.findAll(ClassOrInterfaceDeclaration::class.java).map { it.nameAsString })
            .noneMatch { it.startsWith("__GENERATED_") }
    }

    private fun parseLambdaClass(): com.github.javaparser.ast.CompilationUnit {
        val config = ParserConfiguration()
            .setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_25)
            .setProcessJml(true)
            .setSymbolResolver(JavaSymbolSolver(ReflectionTypeSolver(true)))
        val result = JavaParser(config).parse(
            """
            class A {
                void m() {
                    Runnable r = () -> { };
                }
            }
            """
        )
        assertThat(result.isSuccessful).isTrue()
        return result.result.get()
    }
}
