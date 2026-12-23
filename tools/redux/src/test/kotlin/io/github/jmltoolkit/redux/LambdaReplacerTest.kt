/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.redux

import com.github.javaparser.JavaParser
import com.github.javaparser.ParserConfiguration
import com.github.javaparser.ast.Modifier
import com.github.javaparser.ast.body.ClassOrInterfaceDeclaration
import com.github.javaparser.ast.body.MethodDeclaration
import com.github.javaparser.symbolsolver.JavaSymbolSolver
import com.github.javaparser.symbolsolver.resolution.typesolvers.ReflectionTypeSolver
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

internal class LambdaReplacerTest {
    private fun transform(source: String): List<ClassOrInterfaceDeclaration> {
        val config = ParserConfiguration()
            .setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_25)
            .setProcessJml(true)
            .setSymbolResolver(JavaSymbolSolver(ReflectionTypeSolver(true)))
        val result = JavaParser(config).parse(source)
        result.problems.forEach { System.err.println(it) }
        assertThat(result.isSuccessful).isTrue()
        val cu = result.result.get()
        val transformed = LambdaReplacer(NameGenerator()).apply(cu)
        assertThat(transformed).isSameAs(cu)
        return cu.findAll(ClassOrInterfaceDeclaration::class.java)
            .filter { it.nameAsString.startsWith("__GENERATED_") }
    }

    private fun generatedByInterface(
        generated: List<ClassOrInterfaceDeclaration>,
        interfaceName: String
    ): Pair<ClassOrInterfaceDeclaration, MethodDeclaration> {
        val clazz = generated.single {
            it.implementedTypes.single().asString() == interfaceName
        }
        return clazz to clazz.methods.single()
    }

    @Test
    fun infersFunctionalInterfacesMethodNamesAndReturnTypes() {
        val generated = transform(
            """
            class A {
                void m() {
                    java.util.function.Supplier<String> supplier = () -> "value";
                    java.util.function.Consumer<Integer> consumer = (Integer x) -> { };
                    java.util.function.Function<String, String> function = (String s) -> s;
                    java.util.function.BiConsumer<Integer, String> biConsumer = (Integer x, String s) -> { };
                    java.util.function.BiFunction<Integer, String, String> biFunction = (Integer x, String s) -> s;
                    Runnable runnable = () -> { };
                }
            }
            """
        )

        assertThat(generated).hasSize(6)

        val (_, supplier) = generatedByInterface(generated, "java.util.function.Supplier<java.lang.String>")
        assertThat(supplier.nameAsString).isEqualTo("get")
        assertThat(supplier.type.asString()).isEqualTo("java.lang.String")

        val (_, consumer) = generatedByInterface(generated, "java.util.function.Consumer<Integer>")
        assertThat(consumer.nameAsString).isEqualTo("accept")
        assertThat(consumer.type.asString()).isEqualTo("void")

        val (_, function) =
            generatedByInterface(generated, "java.util.function.Function<String,java.lang.String>")
        assertThat(function.nameAsString).isEqualTo("apply")
        assertThat(function.type.asString()).isEqualTo("java.lang.String")

        val (_, biConsumer) =
            generatedByInterface(generated, "java.util.function.BiConsumer<Integer,String>")
        assertThat(biConsumer.nameAsString).isEqualTo("accept")
        assertThat(biConsumer.type.asString()).isEqualTo("void")

        val (_, biFunction) = generatedByInterface(
            generated,
            "java.util.function.BiFunction<Integer,String,java.lang.String>"
        )
        assertThat(biFunction.nameAsString).isEqualTo("apply")
        assertThat(biFunction.type.asString()).isEqualTo("java.lang.String")

        val (_, runnable) = generatedByInterface(generated, "Runnable")
        assertThat(runnable.nameAsString).isEqualTo("run")
        assertThat(runnable.type.asString()).isEqualTo("void")
    }

    @Test
    fun generatesCompleteMethodForFunctionExpressionBody() {
        val generated = transform(
            """
            class A {
                void m() {
                    java.util.function.Function<String, String> f = s -> s;
                }
            }
            """
        )

        assertThat(generated).hasSize(1)
        val method = generated.single().methods.single()
        assertThat(method.nameAsString).isEqualTo("apply")
        assertThat(method.modifiers.map { it.keyword }).contains(Modifier.DefaultKeyword.PUBLIC)
        assertThat(method.annotations.map { it.nameAsString }).contains("Override")
        assertThat(method.type.asString()).isIn("String", "java.lang.String")
        assertThat(method.parameters).hasSize(1)
        assertThat(method.parameters.single().nameAsString).isEqualTo("s")
        assertThat(method.parameters.single().type.asString()).isIn("String", "java.lang.String")
        val body = method.body.orElseThrow()
        assertThat(body.statements).hasSize(1)
        val ret = body.statements.single() as com.github.javaparser.ast.stmt.ReturnStmt
        assertThat((ret.expression.orElseThrow() as com.github.javaparser.ast.expr.NameExpr).nameAsString)
            .isEqualTo("s")

        val reparsed = JavaParser(
            ParserConfiguration()
                .setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_25)
                .setProcessJml(true)
        ).parse(generated.single().findCompilationUnit().orElseThrow().toString())
        reparsed.problems.forEach { System.err.println(it) }
        assertThat(reparsed.isSuccessful).isTrue()
    }

    @Test
    fun infersReturnTypeFromVoidExpressionBody() {
        val generated = transform(
            """
            class A {
                void helper() { }
                void m() {
                    Runnable runnable = () -> helper();
                }
            }
            """
        )

        assertThat(generated).hasSize(1)
        val (_, runnable) = generatedByInterface(generated, "Runnable")
        assertThat(runnable.nameAsString).isEqualTo("run")
        assertThat(runnable.type.asString()).isEqualTo("void")
    }
}
