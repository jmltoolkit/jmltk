/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.jmlstub

import com.github.javaparser.JavaParser
import com.github.javaparser.ParserConfiguration
import com.github.javaparser.StaticJavaParser
import com.github.javaparser.ast.CompilationUnit
import com.github.javaparser.ast.body.ClassOrInterfaceDeclaration
import com.github.javaparser.ast.body.MethodDeclaration
import com.github.javaparser.ast.expr.ArrayInitializerExpr
import com.github.javaparser.ast.expr.CharLiteralExpr
import com.github.javaparser.ast.expr.ClassExpr
import com.github.javaparser.ast.expr.IntegerLiteralExpr
import com.github.javaparser.ast.expr.NullLiteralExpr
import com.github.javaparser.ast.jml.clauses.JmlClauseKeyword
import com.github.javaparser.ast.jml.clauses.JmlContract
import com.github.javaparser.ast.jml.clauses.JmlSimpleExprClause
import com.github.javaparser.ast.stmt.ThrowStmt
import com.github.javaparser.ast.type.ArrayType
import com.github.javaparser.ast.type.PrimitiveType
import com.github.javaparser.printer.DefaultPrettyPrinter
import com.github.javaparser.printer.configuration.DefaultPrinterConfiguration
import com.github.javaparser.symbolsolver.JavaSymbolSolver
import com.github.javaparser.symbolsolver.resolution.typesolvers.ReflectionTypeSolver
import com.google.common.truth.Truth.assertThat
import fixture.AnnotatedSample
import fixture.FixtureAnnotation
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import org.junit.jupiter.api.assertThrowsExactly
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.util.stream.Collectors
import kotlin.io.path.*

/**
 * Tests for JmlStubGenerator functionality.
 *
 * @author Alexander Weigl
 * @version 1 (7/19/26)
 */
class JmlStubGeneratorTest {
    private val generator = StubGenerator(StubConfig())

    @TempDir
    lateinit var tempDir: Path

    @Test
    fun `test stub generation from source string`() {
        val sourceCode = """
            public class TestClass {
                public int getValue() {
                    return 42;
                }

                public void setValue(int value) {
                    // Some implementation
                }

                public String getName() {
                    return "Test";
                }
            }
        """.trimIndent()

        val cu = StaticJavaParser.parse(sourceCode)
        val stub = generator.run(listOf(listOf(cu))).first()
        val methodCount = stub.findAll(MethodDeclaration::class.java).size
        assertThat(methodCount).isEqualTo(3)
    }

    @Test
    fun `test stub generation preserves method signatures`() {
        val sourceCode = """
            public class Calculator {
                public int add(int a, int b) { return a + b; }
                public double divide(double a, double b) { return a / b; }
                public boolean isEqual(int a, int b) { return a == b; }
            }
        """.trimIndent()

        val cu = StaticJavaParser.parse(sourceCode)
        val stub = generator.run(cu)

        val methods = stub.findAll(MethodDeclaration::class.java)
        val addMethod = methods.find { it.nameAsString == "add" }
        assertThat(addMethod).isNotNull()
        assertThat(addMethod!!.type.toString()).isEqualTo("int")
        assertThat(addMethod.parameters.size).isEqualTo(2)
    }

    @Test
    fun `test combine specifications`() {
        val specs = listOf(
            "requires x > 0;",
            "ensures \\result > 0;",
            "assigns \\nothing;"
        )

        val combined = generator.combineSpecifications(specs)

        assertThat(combined).contains("requires x > 0;")
        assertThat(combined).contains("ensures \\result > 0;")
        assertThat(combined).contains("assigns \\nothing;")
    }

    @Test
    fun `test source stub strips bodies and preserves JML contracts in AST`() {
        val sourceCode = """
            public class ContractClass {
                /*@ requires x > 0;
                  ensures \result > 0; */
                public int compute(int x) {
                    return 42;
                }
            }
        """.trimIndent()

        val cu = parseWithJml(sourceCode)
        val stub = generator.run(cu)
        val output = stub.toString()
        assertThat(output).doesNotContain("return 42")

        val reparsed = parseWithJml(output)
        val method = reparsed.findAll(MethodDeclaration::class.java).single { it.nameAsString == "compute" }
        assertThat(method.body.map { it.statements.size }.orElse(0)).isEqualTo(0)
        assertThat(method.findAll(JmlContract::class.java)).isNotEmpty()

        val clauses = method.findAll(JmlSimpleExprClause::class.java)
        val requires = clauses.single { it.kind.value == JmlClauseKeyword.REQUIRES }
        val ensures = clauses.single { it.kind.value == JmlClauseKeyword.ENSURES }
        assertThat(requires.expression.toString()).isEqualTo("x > 0")
        assertThat(ensures.expression.toString()).isEqualTo("\\result > 0")
    }

    @Test
    fun `test preserveContracts false removes contracts`() {
        val sourceCode = """
            public class ContractClass {
                /*@ requires x > 0;
                  ensures \result > 0; */
                public int compute(int x) {
                    return 42;
                }
            }
        """.trimIndent()

        val generatorWithConfig = StubGenerator(StubConfig(preserveContracts = false))
        val stub = generatorWithConfig.run(parseWithJml(sourceCode))
        assertThat(stub.toString()).doesNotContain("requires")
        val reparsed = parseWithJml(stub.toString())
        assertThat(reparsed.findAll(JmlContract::class.java)).isEmpty()
        assertThat(reparsed.findAll(JmlSimpleExprClause::class.java)).isEmpty()
    }

    @Test
    fun `test throwUnsupportedForStubs emits throwing bodies`() {
        val sourceCode = """
            public class ThrowingStub {
                public ThrowingStub() {
                    int unused = 1;
                }

                public int compute(int x) {
                    return x * 2;
                }
            }
        """.trimIndent()

        val generatorWithConfig = StubGenerator(StubConfig(throwUnsupportedForStubs = true))
        val stub = generatorWithConfig.run(StaticJavaParser.parse(sourceCode))
        val reparsed = StaticJavaParser.parse(stub.toString())
        val methods = reparsed.findAll(MethodDeclaration::class.java)
        val compute = methods.single { it.nameAsString == "compute" }
        val statement = compute.body.orElseThrow().statements.single()
        assertThat(statement is ThrowStmt).isTrue()
        val ctor = reparsed.findFirst(com.github.javaparser.ast.body.ConstructorDeclaration::class.java).orElseThrow()
        assertThat(ctor.body.orElseThrow().statements.single() is ThrowStmt).isTrue()
    }

    @Test
    fun `excluded types are removed from emitted compilation units`() {
        val cu = StaticJavaParser.parse("class A { int a() { return 1; } } class B { int b() { return 2; } }")
        val generatorWithExclusion = StubGenerator(StubConfig(excludeClasses = listOf("B")))
        val stub = generatorWithExclusion.run(cu)
        val emitted = stub.findCompilationUnit().orElseThrow()
        assertThat(emitted.types().map { it.nameAsString }).containsExactly("A")
        assertThat(emitted.toString()).doesNotContain("class B")
    }

    @Test
    fun `all excluded types fail with a clear error`() {
        val cu = StaticJavaParser.parse("class A {} class B {}")
        val generatorWithExclusion = StubGenerator(StubConfig(excludeClasses = listOf("A", "B")))
        val error = assertThrowsExactly<IllegalArgumentException> {
            generatorWithExclusion.run(cu)
        }
        assertThat(error).hasMessageThat().contains("No stub types generated")
    }

    @Test
    fun `test parser configuration clears default jml keys and applies configured keys`() {
        val generatorWithKeys = StubGenerator(StubConfig(jmlKeys = listOf("esc")))
        val parserConfig = generatorWithKeys.parser.parserConfiguration
        assertThat(parserConfig.isProcessJml).isTrue()
        assertThat(parserConfig.jmlKeys).containsExactly(listOf("esc"))
    }

    private fun parseWithJml(source: String): CompilationUnit {
        val parserConfig = ParserConfiguration()
        parserConfig.setProcessJml(true)
        return JavaParser(parserConfig).parse(source).result.orElseThrow()
    }

    @Test
    fun `test empty compilation unit handling`() {
        val combiner = JmlStubCombiner()
        assertThrowsExactly<IllegalArgumentException> {
            combiner.combine(emptyList())
        }
    }

    @Test
    fun `test with compilation unit`() {
        val combiner = ClassStubGenerator(Path("build/classes/java/test/TestClass.class"))
        val result = combiner.generate()
        // Normalize line endings: the pretty printer uses the system separator (CRLF on Windows)
        val text = result.toString().replace("\r\n", "\n").lines().joinToString("\n") { it.trimEnd() }
        assertThat(text).isEqualTo(
            """
            public class TestClass {

                public TestClass() {
                    throw new UnsupportedOperationException();
                }

                /*@ public normal_behavior
                    requires true;
                    ensures true;
                    assignable \everything;

                */
                public java.lang.String getName() {
                    throw new UnsupportedOperationException();
                }

                /*@ public normal_behavior
                    requires true;
                    ensures true;
                    assignable \everything;

                */
                public int getValue() {
                    throw new UnsupportedOperationException();
                }

                /*@ public normal_behavior
                    requires true;
                    ensures true;
                    assignable \everything;

                */
                public void setValue(int value) {
                    throw new UnsupportedOperationException();
                }
            }

        """.trimIndent()
        )
    }

    @Test
    fun `test stub generator with directory`() {
        val sourceFile = tempDir.resolve("Sample.java")
        sourceFile.writeText(
            """
            package sample;

            public class Sample {
                public int value() {
                    return 42;
                }
            }
            """.trimIndent()
        )

        val stubs = StubGenerator(StubConfig(files = listOf(tempDir))).call()

        assertThat(stubs).hasSize(1)
        val cu = stubs.single()
        assertThat(cu.packageDeclaration.orElseThrow().nameAsString).isEqualTo("sample")
        val output = cu.toString()
        assertThat(output).doesNotContain("return 42")
        val method = cu.findAll(MethodDeclaration::class.java).single { it.nameAsString == "value" }
        assertThat(method.body.map { it.statements.size }.orElse(0)).isEqualTo(0)
        assertThat(Files.exists(tempDir)).isTrue()
        assertThat(Files.exists(sourceFile)).isTrue()
    }

    @Test
    fun `test matchesPattern with exact match`() {
        assertThat(matchesPatternForTest("com.example.MyClass", "com.example.MyClass")).isTrue()
        assertThat(matchesPatternForTest("com.example.MyClass", "com.example.OtherClass")).isFalse()
    }

    private fun matchesPatternForTest(fqdn: String, pattern: String) = matchesPattern(pattern).matches(fqdn)

    @Test
    fun `test matchesPattern with single wildcard`() {
        // * matches anything except dots
        assertThat(matchesPatternForTest("com.example.MyClass", "com.example.*")).isTrue()
        assertThat(matchesPatternForTest("com.MyClass", "*.MyClass")).isTrue()
        assertThat(matchesPatternForTest("com.example.MyClass", "com.*.MyClass")).isTrue()
        // Should not match across package boundaries with single *
        assertThat(matchesPatternForTest("com.example.MyClass", "com.*")).isFalse()
    }

    @Test
    fun `test matchesPattern with double wildcard`() {
        // ** matches zero or more package segments
        assertThat(matchesPatternForTest("com.example.MyClass", "**.MyClass")).isTrue()
        assertThat(matchesPatternForTest("MyClass", "**.MyClass")).isTrue()
        assertThat(matchesPatternForTest("com.example.MyClass", "com.**")).isTrue()
        assertThat(matchesPatternForTest("com", "com.**")).isTrue()
        assertThat(matchesPatternForTest("com.example.subpkg.MyClass", "com.**.MyClass")).isTrue()
        assertThat(matchesPatternForTest("com.MyClass", "com.**.MyClass")).isTrue()
        assertThat(matchesPatternForTest("com.deep.nested.pkg.MyClass", "**.MyClass")).isTrue()
    }

    @Test
    fun `test matchesPattern escapes regex metacharacters including backslash`() {
        assertThat(matchesPatternForTest("com\\d.MyClass", "com\\d.MyClass")).isTrue()
        assertThat(matchesPatternForTest("com1.MyClass", "com\\d.MyClass")).isFalse()
        assertThat(matchesPatternForTest("com.(a+b).MyClass", "com.(a+b).MyClass")).isTrue()
        assertThat(matchesPatternForTest("com.aab.MyClass", "com.(a+b).MyClass")).isFalse()
        assertThat(matchesPatternForTest("com.[x].MyClass", "com.[x].MyClass")).isTrue()
    }

    @Test
    fun `test typeIn with list of patterns`() {
        val patterns = listOf("*.Test", "**.MyIntegrationTest", "com.example.Excluded")

        assertThat(typeInForTest("com.example.MyTest", patterns)).isFalse()  // matches *.Test
        assertThat(typeInForTest("com.example.MyIntegrationTest", patterns)).isTrue()  // matches **.IntegrationTest
        assertThat(typeInForTest("com.example.Excluded", patterns)).isTrue()  // exact match
        assertThat(typeInForTest("com.example.NormalClass", patterns)).isFalse()
    }

    private fun typeInForTest(fqdn: String, patterns: List<String>) = typeIn(fqdn, patterns.map { matchesPattern(it) })

    @Test
    fun `test matchesPattern with complex patterns`() {
        // Complex real-world patterns
        assertThat(matchesPatternForTest("org.junit.Test", "**.Test")).isTrue()
        assertThat(matchesPatternForTest("org.junit.jupiter.api.Test", "**.Test")).isTrue()
        assertThat(
            matchesPatternForTest(
                "com.google.common.util.concurrent.ListenableFuture",
                "com.google.**"
            )
        ).isTrue()
        assertThat(matchesPatternForTest("java.lang.String", "java.**")).isTrue()
        assertThat(matchesPatternForTest("javax.servlet.http.HttpServlet", "javax.**.http.*")).isTrue()
    }

    @Test
    fun `test annotation conversion handles null char arrays class and enum values`() {
        val annotation = AnnotatedSample::class.java.getAnnotation(FixtureAnnotation::class.java)
        val imports = mutableSetOf<String>()
        val expr = annotation.toJavaParser(imports)
        assertThat(expr).isInstanceOf(com.github.javaparser.ast.expr.NormalAnnotationExpr::class.java)
        val pairs = (expr as com.github.javaparser.ast.expr.NormalAnnotationExpr).pairs
            .associateBy { it.nameAsString }
        assertThat(pairs["letter"]!!.value).isInstanceOf(CharLiteralExpr::class.java)
        assertThat(pairs["letter"]!!.value.toString()).isEqualTo("'z'")
        val numbers = pairs["numbers"]!!.value as ArrayInitializerExpr
        assertThat(numbers.values.map { it.toString() }).containsExactly("1", "2", "3").inOrder()
        assertThat(numbers.values[0]).isInstanceOf(IntegerLiteralExpr::class.java)
        val classValue = pairs["type"]!!.value as ClassExpr
        assertThat(classValue.typeAsString).isEqualTo("java.lang.String")
        assertThat(pairs["unit"]!!.value.toString()).isEqualTo("java.util.concurrent.TimeUnit.SECONDS")
        assertThat(pairs["text"]!!.value.toString()).isEqualTo("\"hello\"")
        assertThat(imports).contains("java.util.concurrent.TimeUnit")

        val nullValue: Any? = null
        assertThat(nullValue.toExpression()).isInstanceOf(NullLiteralExpr::class.java)
    }

    @Test
    fun `test JRE stub preserves type variables generics arrays varargs and annotations`() {
        val cu = JREClassStubGenerator(AnnotatedSample::class.java).generate()
        val output = cu.toString()
        val reparsed = StaticJavaParser.parse(output)
        val type = reparsed.types().single() as ClassOrInterfaceDeclaration

        val imports = reparsed.imports.map { it.nameAsString }
        assertThat(imports).contains("java.io.File")
        assertThat(imports).contains("java.util.List")
        assertThat(imports).contains("java.util.Map")
        assertThat(imports).contains("java.util.concurrent.TimeUnit")

        val filesField = type.fields.single { it.variables.single().nameAsString == "files" }
        val filesType = filesField.variables.single().type
        assertThat(filesType).isInstanceOf(ArrayType::class.java)
        assertThat((filesType as ArrayType).componentType.toString()).isEqualTo("java.io.File")
        assertThat(filesField.annotations).hasSize(1)

        val lookupField = type.fields.single { it.variables.single().nameAsString == "lookup" }
        assertThat(lookupField.variables.single().type.toString())
            .isEqualTo("java.util.Map<java.lang.String, java.util.List<java.lang.Integer>>")

        val process = type.methods.single { it.nameAsString == "process" }
        assertThat(process.typeParameters.map { it.nameAsString }).containsExactly("T")
        assertThat(process.type.toString()).isEqualTo("java.util.List<T>")
        assertThat(process.annotations).hasSize(1)
        assertThat(process.body.isPresent).isTrue()
        assertThat(process.body.orElseThrow().statements.single()).isInstanceOf(ThrowStmt::class.java)

        val input = process.parameters[0]
        assertThat(input.type.toString()).isEqualTo("java.util.Map<java.lang.String, T>")
        assertThat(input.annotations).hasSize(1)
        val rest = process.parameters[1]
        assertThat(rest.isVarArgs).isTrue()
        assertThat(rest.type.toString()).isEqualTo("java.lang.String")
    }

    @Test
    fun `test JRE List stub declares type parameter emits generics and resolves`() {
        val cu = JREClassStubGenerator(Class.forName("java.util.List")).generate()
        val output = cu.toString()
        assertThat(output).doesNotContain("$")
        val reparsed = StaticJavaParser.parse(output)
        val type = reparsed.types().single() as ClassOrInterfaceDeclaration
        assertThat(type.typeParameters.map { it.nameAsString }).containsExactly("E")

        val staticOf = type.methods.single { it.nameAsString == "of" && it.parameters.isEmpty() }
        assertThat(staticOf.type.toString()).isEqualTo("java.util.List<E>")
        assertThat(staticOf.body.isPresent).isTrue()

        val get = type.methods.single { it.nameAsString == "get" }
        assertThat(get.type.toString()).isEqualTo("E")
        assertThat(get.body.isPresent).isFalse()

        val resolved = parseWithResolver(output)
        val resolvedType = resolved.types().single() as ClassOrInterfaceDeclaration
        assertThat(resolvedType.typeParameters.map { it.nameAsString }).containsExactly("E")
        val resolvedOf = resolvedType.methods.single {
            it.nameAsString == "of" && it.parameters.isEmpty()
        }
        assertThat(resolvedOf.typeAsString).contains("java.util.List")
    }

    @Test
    fun `test JRE String stub uses nested canonical names array imports and method type parameters`() {
        val output = JREClassStubGenerator(Class.forName("java.lang.String")).generate().toString()
        assertThat(output).doesNotContain("$")
        val reparsed = StaticJavaParser.parse(output)
        val type = reparsed.types().single() as ClassOrInterfaceDeclaration

        val transform = type.methods.single { it.nameAsString == "transform" }
        assertThat(transform.typeParameters.map { it.nameAsString }).containsExactly("R")
        assertThat(transform.type.toString()).isEqualTo("R")

        val resolveConstantDesc = type.methods.single { it.nameAsString == "resolveConstantDesc" }
        val lookupParam = resolveConstantDesc.parameters.single()
        assertThat(lookupParam.type.toString()).isEqualTo("java.lang.invoke.MethodHandles.Lookup")

        val serialPersistentFields = type.fields.single {
            it.variables.single().nameAsString == "serialPersistentFields"
        }
        val fieldType = serialPersistentFields.variables.single().type
        assertThat(fieldType).isInstanceOf(ArrayType::class.java)
        assertThat((fieldType as ArrayType).componentType.toString()).isEqualTo("java.io.ObjectStreamField")
        assertThat(reparsed.imports.map { it.nameAsString }).contains("java.io.ObjectStreamField")
        assertThat(reparsed.imports.map { it.nameAsString })
            .contains("java.lang.invoke.MethodHandles.Lookup")

        val charAt = type.methods.single { it.nameAsString == "charAt" }
        assertThat(charAt.parameters.single().type).isInstanceOf(PrimitiveType::class.java)
        assertThat(charAt.body.isPresent).isTrue()

        val resolved = parseWithResolver(output)
        val lookup = resolved.findAll(com.github.javaparser.ast.type.ClassOrInterfaceType::class.java)
            .single { it.toString() == "java.lang.invoke.MethodHandles.Lookup" }
        assertThat(lookup.resolve().describe()).isEqualTo("java.lang.invoke.MethodHandles.Lookup")
    }

    @Test
    fun `test unknown JRE class produces clear error`() {
        val error = assertThrowsExactly<IllegalArgumentException> {
            StubGenerator(StubConfig(jreClasses = listOf("no.such.MissingClass"))).call()
        }
        assertThat(error).hasMessageThat().contains("no.such.MissingClass")
    }

    private fun parseWithResolver(source: String): CompilationUnit {
        val parserConfig = ParserConfiguration()
        parserConfig.setSymbolResolver(JavaSymbolSolver(ReflectionTypeSolver(true)))
        return JavaParser(parserConfig).parse(source).result.orElseThrow()
    }

    @TestFactory
    fun testJREClasses(): List<DynamicTest> {
        val expectedDir = Paths.get("src/test/resources/JREstubs/expected")
        val target = tempDir.resolve("actual")
        Files.createDirectories(target)
        val files = Files.list(expectedDir).use { stream ->
            stream.sorted().collect(Collectors.toList())
        }
        return files.map { expected ->
            DynamicTest.dynamicTest(expected.fileName.toString()) {
                testJREClass(expected, target)
            }
        }
    }

    private val printer = DefaultPrettyPrinter(DefaultPrinterConfiguration())

    private fun testJREClass(it: Path, target: Path) {
        val name = it.fileName.toString()
        val clazz = Class.forName(name)
        val cu = JREClassStubGenerator(clazz).generate()
        // Normalize line endings: the pretty printer uses the system separator (CRLF on Windows)
        val actual = printer.print(cu).replace("\r\n", "\n")
        target.resolve(name).writeText(actual)

        assertThat(actual).isEqualTo(
            it.readText().replace("\r\n", "\n")
        )
    }
}
