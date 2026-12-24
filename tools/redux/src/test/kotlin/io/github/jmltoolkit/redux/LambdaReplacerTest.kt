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
import com.github.javaparser.ast.stmt.ReturnStmt
import com.github.javaparser.symbolsolver.JavaSymbolSolver
import com.github.javaparser.symbolsolver.resolution.typesolvers.ReflectionTypeSolver
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.net.URI
import java.nio.file.Path
import javax.tools.DiagnosticCollector
import javax.tools.JavaFileObject
import javax.tools.SimpleJavaFileObject
import javax.tools.ToolProvider

internal class LambdaReplacerTest {
    @TempDir
    lateinit var tempDir: Path

    private fun parse(source: String): com.github.javaparser.ast.CompilationUnit {
        val config = ParserConfiguration()
            .setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_25)
            .setProcessJml(true)
            .setSymbolResolver(JavaSymbolSolver(ReflectionTypeSolver(true)))
        val result = JavaParser(config).parse(source)
        result.problems.forEach { System.err.println(it) }
        assertThat(result.isSuccessful).isTrue()
        return result.result.get()
    }

    private fun transform(source: String): com.github.javaparser.ast.CompilationUnit {
        val cu = parse(source)
        LambdaReplacer(NameGenerator()).apply(cu)
        return cu
    }

    private fun generatedClasses(cu: com.github.javaparser.ast.CompilationUnit): List<ClassOrInterfaceDeclaration> =
        cu.findAll(ClassOrInterfaceDeclaration::class.java)
            .filter { it.nameAsString.startsWith("__GENERATED_") }

    private fun generatedByInterface(
        generated: List<ClassOrInterfaceDeclaration>,
        interfaceName: String
    ): Pair<ClassOrInterfaceDeclaration, MethodDeclaration> {
        val clazz = generated.single {
            it.implementedTypes.single().asString() == interfaceName
        }
        return clazz to clazz.methods.single()
    }

    private fun compile(source: String, name: String = "A"): Pair<Boolean, String> {
        val compiler = ToolProvider.getSystemJavaCompiler()
        val diagnostics = DiagnosticCollector<JavaFileObject>()
        val outDir = tempDir.resolve("classes-$name").also { it.toFile().mkdirs() }
        val file = object : SimpleJavaFileObject(URI.create("string:///$name.java"), JavaFileObject.Kind.SOURCE) {
            override fun getCharContent(ignoreEncodingErrors: Boolean): CharSequence = source
        }
        val ok = compiler.getTask(
            null,
            null,
            diagnostics,
            listOf("-d", outDir.toString()),
            null,
            listOf(file)
        ).call()
        return ok to diagnostics.diagnostics.joinToString("\n") { it.toString() }
    }

    @Test
    fun infersFunctionalInterfacesMethodNamesAndReturnTypes() {
        val generated = generatedClasses(
            transform(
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
        )

        assertThat(generated).hasSize(6)

        val (_, supplier) = generatedByInterface(generated, "java.util.function.Supplier<java.lang.String>")
        assertThat(supplier.nameAsString).isEqualTo("get")
        assertThat(supplier.type.asString()).isEqualTo("java.lang.String")

        val (_, consumer) = generatedByInterface(generated, "java.util.function.Consumer<java.lang.Integer>")
        assertThat(consumer.nameAsString).isEqualTo("accept")
        assertThat(consumer.type.asString()).isEqualTo("void")

        val (_, function) =
            generatedByInterface(generated, "java.util.function.Function<java.lang.String,java.lang.String>")
        assertThat(function.nameAsString).isEqualTo("apply")
        assertThat(function.type.asString()).isEqualTo("java.lang.String")

        val (_, biConsumer) =
            generatedByInterface(generated, "java.util.function.BiConsumer<java.lang.Integer,java.lang.String>")
        assertThat(biConsumer.nameAsString).isEqualTo("accept")
        assertThat(biConsumer.type.asString()).isEqualTo("void")

        val (_, biFunction) = generatedByInterface(
            generated,
            "java.util.function.BiFunction<java.lang.Integer,java.lang.String,java.lang.String>"
        )
        assertThat(biFunction.nameAsString).isEqualTo("apply")
        assertThat(biFunction.type.asString()).isEqualTo("java.lang.String")

        val (_, runnable) = generatedByInterface(generated, "java.lang.Runnable")
        assertThat(runnable.nameAsString).isEqualTo("run")
        assertThat(runnable.type.asString()).isEqualTo("void")
    }

    @Test
    fun generatesCompleteMethodForFunctionExpressionBody() {
        val cu = transform(
            """
            class A {
                void m() {
                    java.util.function.Function<String, String> f = s -> s;
                }
            }
            """
        )
        val generated = generatedClasses(cu)

        assertThat(generated).hasSize(1)
        val method = generated.single().methods.single()
        assertThat(method.nameAsString).isEqualTo("apply")
        assertThat(method.modifiers.map { it.keyword }).contains(Modifier.DefaultKeyword.PUBLIC)
        assertThat(method.annotations.map { it.nameAsString }).contains("Override")
        assertThat(method.type.asString()).isEqualTo("java.lang.String")
        assertThat(method.parameters).hasSize(1)
        assertThat(method.parameters.single().nameAsString).isEqualTo("s")
        assertThat(method.parameters.single().type.asString()).isEqualTo("java.lang.String")
        val body = method.body.orElseThrow()
        assertThat(body.statements).hasSize(1)
        val ret = body.statements.single() as ReturnStmt
        assertThat((ret.expression.orElseThrow() as com.github.javaparser.ast.expr.NameExpr).nameAsString)
            .isEqualTo("s")

        val reparsed = parse(cu.toString())
        assertThat(reparsed.findFirst(ClassOrInterfaceDeclaration::class.java)).isPresent()
        val (ok, diagnostics) = compile(cu.toString())
        assertThat(ok).withFailMessage(diagnostics).isTrue()
    }

    @Test
    fun resolvesPredicateInterfaceAndImplicitParameter() {
        val cu = transform(
            """
            import java.util.function.Predicate;
            class A {
                void m() {
                    Predicate<Integer> p = a -> a > 10;
                }
            }
            """
        )
        val generated = generatedClasses(cu)

        assertThat(generated).hasSize(1)
        val clazz = generated.single()
        assertThat(clazz.implementedTypes.single().asString())
            .isEqualTo("java.util.function.Predicate<java.lang.Integer>")
        val method = clazz.methods.single()
        assertThat(method.nameAsString).isEqualTo("test")
        assertThat(method.type.asString()).isEqualTo("boolean")
        assertThat(method.parameters.single().type.asString()).isEqualTo("java.lang.Integer")
        val ret = method.body.orElseThrow().statements.single() as ReturnStmt
        val comparison = ret.expression.orElseThrow() as com.github.javaparser.ast.expr.BinaryExpr
        assertThat(comparison.operator).isEqualTo(com.github.javaparser.ast.expr.BinaryExpr.Operator.GREATER)
        assertThat((comparison.left as com.github.javaparser.ast.expr.NameExpr).nameAsString).isEqualTo("a")
        assertThat((comparison.right as com.github.javaparser.ast.expr.IntegerLiteralExpr).asNumber()).isEqualTo(10)

        val (ok, diagnostics) = compile(cu.toString())
        assertThat(ok).withFailMessage(diagnostics).isTrue()
    }

    @Test
    fun resolvesCustomFunctionalInterface() {
        val cu = transform(
            """
            class A {
                @FunctionalInterface
                interface TestPredicateInline<T> {
                    boolean test(T x);
                }

                void m() {
                    TestPredicateInline<Integer> p = a -> a > 10;
                }
            }
            """
        )
        val generated = generatedClasses(cu)

        assertThat(generated).hasSize(1)
        val clazz = generated.single()
        assertThat(clazz.implementedTypes.single().asString())
            .contains("TestPredicateInline<java.lang.Integer>")
        val method = clazz.methods.single()
        assertThat(method.nameAsString).isEqualTo("test")
        assertThat(method.type.asString()).isEqualTo("boolean")
        assertThat(method.parameters.single().type.asString()).isEqualTo("java.lang.Integer")

        val (ok, diagnostics) = compile(cu.toString())
        assertThat(ok).withFailMessage(diagnostics).isTrue()
    }

    @Test
    fun resolvesFunctionWithPrimitiveBoxing() {
        val cu = transform(
            """
            import java.util.function.Function;
            class A {
                void m() {
                    Function<Integer, Integer> f = x -> x + 1;
                }
            }
            """
        )
        val clazz = generatedClasses(cu).single()
        assertThat(clazz.implementedTypes.single().asString())
            .isEqualTo("java.util.function.Function<java.lang.Integer,java.lang.Integer>")
        val method = clazz.methods.single()
        assertThat(method.nameAsString).isEqualTo("apply")
        assertThat(method.type.asString()).isEqualTo("java.lang.Integer")
        assertThat(method.parameters.single().type.asString()).isEqualTo("java.lang.Integer")

        val (ok, diagnostics) = compile(cu.toString())
        assertThat(ok).withFailMessage(diagnostics).isTrue()
    }

    @Test
    fun supportsThreeParameterLambda() {
        val cu = transform(
            """
            class A {
                @FunctionalInterface
                interface Tri<X, Y, Z, R> {
                    R apply(X a, Y b, Z c);
                }

                void m() {
                    Tri<Integer, Integer, Integer, Integer> f = (a, b, c) -> a + b + c;
                }
            }
            """
        )
        val clazz = generatedClasses(cu).single()
        assertThat(clazz.implementedTypes.single().asString())
            .contains("Tri<java.lang.Integer,java.lang.Integer,java.lang.Integer,java.lang.Integer>")
        val method = clazz.methods.single()
        assertThat(method.nameAsString).isEqualTo("apply")
        assertThat(method.parameters).hasSize(3)
        assertThat(method.parameters.map { it.type.asString() })
            .containsExactly("java.lang.Integer", "java.lang.Integer", "java.lang.Integer")
        assertThat(method.type.asString()).isEqualTo("java.lang.Integer")

        val (ok, diagnostics) = compile(cu.toString())
        assertThat(ok).withFailMessage(diagnostics).isTrue()
    }

    @Test
    fun staticMethodLambdaIsStaticAndCapturesLocals() {
        val cu = transform(
            """
            import java.util.function.IntUnaryOperator;
            class A {
                static int run(int x) {
                    int outer = 2;
                    IntUnaryOperator f = y -> y + x + outer;
                    return f.applyAsInt(1);
                }
            }
            """
        )
        val clazz = generatedClasses(cu).single()
        assertThat(clazz.modifiers.map { it.keyword }).contains(Modifier.DefaultKeyword.STATIC)
        val fieldNames = clazz.fields.map { it.variables.single().nameAsString }
        assertThat(fieldNames).containsExactlyInAnyOrder("x", "outer")
        assertThat(clazz.methods.single().nameAsString).isEqualTo("applyAsInt")
        val instance = cu.findAll(com.github.javaparser.ast.expr.ObjectCreationExpr::class.java)
            .single { it.type.nameAsString == clazz.nameAsString }
        assertThat(instance.arguments.map { it.toString() }).containsExactlyInAnyOrder("x", "outer")

        val (ok, diagnostics) = compile(cu.toString())
        assertThat(ok).withFailMessage(diagnostics).isTrue()
    }

    @Test
    fun instanceLambdaUsesOuterInstanceAndCapturesLocals() {
        val cu = transform(
            """
            import java.util.function.IntUnaryOperator;
            class A {
                private final int test = 1;
                void m(int i) {
                    int outer = 10;
                    IntUnaryOperator f = x -> x + outer + test + i;
                    f.applyAsInt(1);
                }
            }
            """
        )
        val clazz = generatedClasses(cu).single()
        assertThat(clazz.modifiers.map { it.keyword }).doesNotContain(Modifier.DefaultKeyword.STATIC)
        val fieldNames = clazz.fields.map { it.variables.single().nameAsString }
        assertThat(fieldNames).containsExactlyInAnyOrder("outer", "i")

        val (ok, diagnostics) = compile(cu.toString())
        assertThat(ok).withFailMessage(diagnostics).isTrue()
    }

    @Test
    fun infersReturnTypeFromVoidExpressionBody() {
        val cu = transform(
            """
            class A {
                void helper() { }
                void m() {
                    Runnable runnable = () -> helper();
                }
            }
            """
        )
        val generated = generatedClasses(cu)

        assertThat(generated).hasSize(1)
        val (_, runnable) = generatedByInterface(generated, "java.lang.Runnable")
        assertThat(runnable.nameAsString).isEqualTo("run")
        assertThat(runnable.type.asString()).isEqualTo("void")

        val (ok, diagnostics) = compile(cu.toString())
        assertThat(ok).withFailMessage(diagnostics).isTrue()
    }

    @Test
    fun transformsFixtureLambdasAndCompilesThem() {
        val classLoader = javaClass.classLoader
        for (fixture in listOf("Test.java", "TestGeneric.java")) {
            val source = classLoader.getResourceAsStream("lambda/$fixture")!!.use { it.readBytes().decodeToString() }
            val cu = transform(source)
            assertThat(generatedClasses(cu)).isNotEmpty()
            val (ok, diagnostics) = compile(cu.toString())
            assertThat(ok).withFailMessage("$fixture:\n$diagnostics\n$cu").isTrue()
        }
    }

    @Test
    fun transformsInlinePredicateFixture() {
        val source = javaClass.classLoader.getResourceAsStream("lambda/TestPredicateInline.java")!!
            .use { it.readBytes().decodeToString() }
        val cu = transform(source)
        val generated = generatedClasses(cu)
        assertThat(generated).isNotEmpty()
        assertThat(parse(cu.toString()).toString()).isNotBlank()
        val predicateClasses = generated.filter { clazz ->
            clazz.implementedTypes.any { type -> type.asString().contains("Predicate") }
        }
        assertThat(predicateClasses).isNotEmpty()
        val methods = predicateClasses.map { it.methods.single() }
        assertThat(methods.map { it.nameAsString }).containsOnly("test")
        assertThat(methods.map { it.type.asString() }).containsOnly("boolean")

        val (ok, diagnostics) = compile(cu.toString())
        assertThat(ok).withFailMessage("$diagnostics\n$cu").isTrue()
    }

    @Test
    fun rewritesExplicitThisAndSuperToEnclosingInstance() {
        val cu = transform(
            """
            class Base {
                String name() { return "base"; }
            }
            class A extends Base {
                void consume(A other) { }
                @Override
                String name() { return "a"; }
                void m() {
                    Runnable r = () -> consume(this);
                    java.util.function.Supplier<String> s1 = () -> this.name();
                    java.util.function.Supplier<String> s2 = () -> super.name();
                    java.util.function.Supplier<java.util.function.Supplier<String>> nested =
                        () -> () -> this.name();
                    r.run();
                }
            }
            """
        )

        val (ok, diagnostics) = compile(cu.toString())
        assertThat(ok).withFailMessage("$diagnostics\n$cu").isTrue()
    }

    @Test
    fun genericReceiverLambdaResolvesSubstitutedParameterTypes() {
        val cu = transform(
            """
            import java.util.ArrayList;
            import java.util.List;
            class A {
                void m() {
                    List<String> xs = new ArrayList<>();
                    xs.forEach(s -> System.out.println(s.length()));
                    List<Integer> lengths = xs.stream().map(s -> s.length()).toList();
                    lengths.size();
                }
            }
            """
        )
        val (ok, diagnostics) = compile(cu.toString())
        assertThat(ok).withFailMessage("$diagnostics\n$cu").isTrue()
    }

    @Test
    fun qualifiesOuterReferencesWithDeclaringEnclosingType() {
        val cu = transform(
            """
            class A {
                int x = 1;
                int foo() { return x + 1; }
                class B {
                    void m() {
                        Runnable r = () -> System.out.println(x + foo());
                    }
                }
            }
            """
        )
        val (ok, diagnostics) = compile(cu.toString())
        assertThat(ok).withFailMessage("$diagnostics\n$cu").isTrue()
    }

    @Test
    fun inheritedMembersTriggerOuterInstanceCapture() {
        val cu = transform(
            """
            class Base {
                int x = 1;
                int foo() { return x + 1; }
            }
            class Sub extends Base {
                void m() {
                    Runnable r = () -> System.out.println(x + foo());
                }
            }
            """
        )
        val subClasses = generatedClasses(cu)
        assertThat(subClasses).hasSize(1)
        assertThat(subClasses.single().modifiers.map { it.keyword })
            .doesNotContain(Modifier.DefaultKeyword.STATIC)
        val (ok, diagnostics) = compile(cu.toString())
        assertThat(ok).withFailMessage("$diagnostics\n$cu").isTrue()
    }

    @Test
    fun inheritedMembersInInnerSubclassTriggerOuterInstanceCapture() {
        val cu = transform(
            """
            class Outer {
                class Base {
                    int x = 1;
                    int foo() { return x + 1; }
                }
                class Sub extends Base {
                    void m() {
                        Runnable r = () -> System.out.println(x + foo());
                    }
                }
            }
            """
        )
        val generated = generatedClasses(cu)
        assertThat(generated).hasSize(1)
        assertThat(generated.single().modifiers.map { it.keyword })
            .doesNotContain(Modifier.DefaultKeyword.STATIC)
        val (ok, diagnostics) = compile(cu.toString())
        assertThat(ok).withFailMessage("$diagnostics\n$cu").isTrue()
    }

    @Test
    fun doesNotRewriteThisOrCallsInsideAnonymousAndLocalClassesInLambda() {
        val cu = transform(
            """
            class A {
                void use(Object value) { }
                void m() {
                    Runnable r = () -> {
                        Runnable anon = new Runnable() {
                            int own = 1;
                            void helper() { }
                            @Override
                            public void run() {
                                helper();
                                use(this);
                                System.out.println(this.own);
                            }
                        };
                        class Local {
                            void helper() { }
                            void run() {
                                helper();
                                use(this);
                            }
                        }
                        anon.run();
                        new Local().run();
                    };
                }
            }
            """
        )
        val generated = generatedClasses(cu)
        assertThat(generated).isNotEmpty()
        val (ok, diagnostics) = compile(cu.toString())
        assertThat(ok).withFailMessage("$diagnostics\n$cu").isTrue()
    }

    @Test
    fun interfaceDefaultLambdaBindsOuterInstanceAndTypeVariable() {
        val cu = transform(
            """
            class A {
                interface Predicate<T> {
                    boolean test(T value);
                    default Predicate<T> and(Predicate<? super T> other) {
                        return value -> test(value) && other.test(value);
                    }
                }
            }
            """
        )
        val generated = generatedClasses(cu)
        assertThat(generated).isNotEmpty()
        val (ok, diagnostics) = compile(cu.toString())
        assertThat(ok).withFailMessage("$diagnostics\n$cu").isTrue()
    }

    @Test
    fun carriesFunctionalThrowsClauseToGeneratedMethod() {
        val cu = transform(
            """
            import java.io.IOException;
            class A {
                @FunctionalInterface
                interface Thrower<T> {
                    T get() throws IOException;
                }
                void m() {
                    Thrower<String> t = () -> { throw new IOException("boom"); };
                }
            }
            """
        )
        val clazz = generatedClasses(cu).single()
        val method = clazz.methods.single()
        assertThat(method.thrownExceptions.map { it.asString() }).containsExactly("java.io.IOException")

        val (ok, diagnostics) = compile(cu.toString())
        assertThat(ok).withFailMessage("$diagnostics\n$cu").isTrue()
    }

    @Test
    fun nameGeneratorAvoidsCollisionsIteratively() {
        val generator = NameGenerator()
        val position = com.github.javaparser.Position(4, 1)
        val names = (1..5).map { generator.generate("__GENERATED_", position) }
        assertThat(names).doesNotHaveDuplicates()
        assertThat(names.first()).isEqualTo("__GENERATED_L4")
    }
}
