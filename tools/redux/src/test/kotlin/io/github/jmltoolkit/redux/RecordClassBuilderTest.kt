/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.redux

import com.github.javaparser.JavaParser
import com.github.javaparser.ParserConfiguration
import com.github.javaparser.ast.Modifier
import com.github.javaparser.ast.body.ClassOrInterfaceDeclaration
import com.github.javaparser.ast.body.ConstructorDeclaration
import com.github.javaparser.ast.body.MethodDeclaration
import com.github.javaparser.ast.body.RecordDeclaration
import com.github.javaparser.ast.expr.BinaryExpr
import com.github.javaparser.ast.expr.Expression
import com.github.javaparser.ast.expr.MethodCallExpr
import com.github.javaparser.ast.expr.NameExpr
import com.github.javaparser.ast.jml.body.JmlBodyClauseKeyword
import com.github.javaparser.ast.jml.body.JmlClassExprDeclaration
import com.github.javaparser.ast.jml.expr.JmlQuantifiedExpr
import com.github.javaparser.ast.stmt.LocalClassDeclarationStmt
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.net.URI
import java.nio.file.Path
import javax.tools.DiagnosticCollector
import javax.tools.JavaFileObject
import javax.tools.SimpleJavaFileObject
import javax.tools.ToolProvider

internal class RecordClassBuilderTest {
    @TempDir
    lateinit var tempDir: Path

    private fun parse(source: String): com.github.javaparser.ast.CompilationUnit {
        val config = ParserConfiguration()
            .setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_25)
            .setProcessJml(true)
        val result = JavaParser(config).parse(source)
        result.problems.forEach { System.err.println(it) }
        assertThat(result.isSuccessful).isTrue()
        return result.result.get()
    }

    private fun parseRecord(source: String): RecordDeclaration =
        parse(source).findFirst(RecordDeclaration::class.java).orElseThrow()

    private fun compile(source: String): Pair<Boolean, String> {
        val compiler = ToolProvider.getSystemJavaCompiler()
        val diagnostics = DiagnosticCollector<JavaFileObject>()
        val outDir = tempDir.resolve("classes-${System.nanoTime()}").also { it.toFile().mkdirs() }
        val file = object : SimpleJavaFileObject(URI.create("string:///Source.java"), JavaFileObject.Kind.SOURCE) {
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

    private fun verifyReparseAndCompile(source: String): com.github.javaparser.ast.CompilationUnit {
        val printed = source
        val reparsed = parse(printed)
        val (ok, diagnostics) = compile(printed)
        assertThat(ok).withFailMessage("$diagnostics\n$printed").isTrue()
        return reparsed
    }

    @Test
    fun zeroComponentRecordProducesValidOutput() {
        val cu = parse("record R() {}")
        val result = RecordClassBuilder().apply(cu)

        assertThat(result).isSameAs(cu)
        val clazz = cu.findFirst(ClassOrInterfaceDeclaration::class.java).orElseThrow()
        assertThat(clazz.nameAsString).isEqualTo("R")
        assertThat(clazz.fields).isEmpty()
        val constructor = clazz.constructors.single()
        assertThat(constructor.parameters).isEmpty()
        val equals = clazz.getMethodsByName("equals").single()
        assertThat(equals.getContracts()).hasSize(1)
        val equalsContract = equals.getContracts().single().toString()
        assertThat(equalsContract).contains("true")
        assertThat(equalsContract).doesNotContain("&& )")
        assertThat(equalsContract).doesNotContain("&&)")
        assertThat(clazz.getMethodsByName("toString").single().body).isPresent
        verifyReparseAndCompile(cu.toString())
    }

    @Test
    fun copiesTypeParametersImplementedTypesAnnotationsAndComments() {
        val cu = parse(
            """
            /** A generic record. */
            @Deprecated
            record R<T>(T x) implements java.io.Serializable {
            }
            """
        )
        val result = RecordClassBuilder().apply(cu)

        assertThat(result).isSameAs(cu)
        val clazz = cu.findFirst(ClassOrInterfaceDeclaration::class.java).orElseThrow()
        assertThat(clazz.typeParameters.map { it.nameAsString }).containsExactly("T")
        assertThat(clazz.implementedTypes.map { it.asString() }).contains("java.io.Serializable")
        assertThat(clazz.annotations.map { it.nameAsString }).contains("Deprecated")
        assertThat(clazz.extendedTypes).isEmpty()
        assertThat(clazz.comment).isPresent
        assertThat(clazz.comment.orElseThrow().content).contains("A generic record.")
        verifyReparseAndCompile(cu.toString())
    }

    @Test
    fun explicitCanonicalConstructorIsPreservedOnceAndCompactIsConverted() {
        val explicitCu = parse(
            """
            record R(int x) {
                R(int x) {
                    if (x < 0) {
                        throw new IllegalArgumentException();
                    }
                    this.x = x;
                }

                R() {
                    this(0);
                }
            }
            """
        )
        RecordClassBuilder().apply(explicitCu)
        val explicitClass = explicitCu.findFirst(ClassOrInterfaceDeclaration::class.java).orElseThrow()
        assertThat(explicitClass.constructors.filter { it.parameters.size == 1 }).hasSize(1)
        val canonical = explicitClass.constructors.single { it.parameters.size == 1 }
        assertThat(canonical.parameters.single().type.asString()).isEqualTo("int")
        val canonicalStatements = canonical.body.orElseThrow().statements
        assertThat(canonicalStatements).hasSize(2)
        assertThat(canonicalStatements[0].isIfStmt).isTrue()
        val canonicalAssign = canonicalStatements[1].asExpressionStmt().expression as com.github.javaparser.ast.expr.AssignExpr
        assertThat((canonicalAssign.target as com.github.javaparser.ast.expr.FieldAccessExpr).nameAsString).isEqualTo("x")
        assertThat((canonicalAssign.value as com.github.javaparser.ast.expr.NameExpr).nameAsString).isEqualTo("x")
        assertThat(explicitClass.constructors).hasSize(2)
        verifyReparseAndCompile(explicitCu.toString())

        val compactCu = parse(
            """
            record R(int x) {
                R {
                    if (x < 0) {
                        throw new IllegalArgumentException();
                    }
                }
            }
            """
        )
        RecordClassBuilder().apply(compactCu)
        val compactClass = compactCu.findFirst(ClassOrInterfaceDeclaration::class.java).orElseThrow()
        assertThat(compactClass.constructors).hasSize(1)
        val compactConstructor = compactClass.constructors.single()
        assertThat(compactConstructor.parameters.single().type.asString()).isEqualTo("int")
        val compactStatements = compactConstructor.body.orElseThrow().statements
        assertThat(compactStatements).hasSize(2)
        assertThat(compactStatements[0].isIfStmt).isTrue()
        val compactAssign = compactStatements[1].asExpressionStmt().expression as com.github.javaparser.ast.expr.AssignExpr
        assertThat((compactAssign.target as com.github.javaparser.ast.expr.FieldAccessExpr).nameAsString).isEqualTo("x")
        assertThat((compactAssign.value as com.github.javaparser.ast.expr.NameExpr).nameAsString).isEqualTo("x")
        verifyReparseAndCompile(compactCu.toString())
    }

    @Test
    fun traversesAndReplacesNestedAndLocalRecords() {
        val cu = parse(
            """
            class Outer {
                record Inner(int x) {
                }

                void m() {
                    record Local(int y) {
                    }
                }
            }
            """
        )
        val result = RecordClassBuilder().apply(cu)

        assertThat(result).isSameAs(cu)
        assertThat(cu.findAll(RecordDeclaration::class.java)).isEmpty()
        val classes = cu.findAll(ClassOrInterfaceDeclaration::class.java)
        val inner = classes.single { it.nameAsString == "Inner" }
        assertThat(inner.parentNode.orElseThrow()).isInstanceOf(ClassOrInterfaceDeclaration::class.java)
        assertThat(inner.modifiers.map { it.keyword })
            .contains(Modifier.DefaultKeyword.STATIC, Modifier.DefaultKeyword.FINAL)
        val localStmt = classes.single { it.nameAsString == "Local" }.parentNode.orElseThrow()
        assertThat(localStmt).isInstanceOf(LocalClassDeclarationStmt::class.java)
        verifyReparseAndCompile(cu.toString())
    }

    @Test
    fun generatesValidReferenceContractsAndQuantifiedInvariant() {
        val cu = parse("record R(String name, int x) {}")
        RecordClassBuilder().apply(cu)

        val clazz = cu.findFirst(ClassOrInterfaceDeclaration::class.java).orElseThrow()
        val equals = clazz.getMethodsByName("equals").single()
        val contract = equals.getContracts().single().toString()
        assertThat(contract).contains("o != null")
        assertThat(contract).contains("((R) o).name")
        assertThat(contract).doesNotContain("o.name")
        val equalsBody = equals.body.orElseThrow().toString()
        assertThat(equalsBody).contains("java.util.Objects.equals")

        val idMeansEquals = clazz.members
            .filterIsInstance<JmlClassExprDeclaration>()
            .single { it.name.orElse(null)?.asString() == "id_means_equals" }
        val quantified = idMeansEquals.invariant as JmlQuantifiedExpr
        assertThat(quantified.variables.map { it.nameAsString }).containsExactly("a", "b")
        assertThat(quantified.expressions).isNotEmpty()

        verifyReparseAndCompile(cu.toString())
    }

    @Test
    fun flagsControlSpecificationBodiesAndInvariantKind() {
        val noSpecCu = parse("record R(int x) {}")
        RecordClassBuilder(addSpecification = false).apply(noSpecCu)
        val noSpecClass = noSpecCu.findFirst(ClassOrInterfaceDeclaration::class.java).orElseThrow()
        assertThat(noSpecClass.members.filterIsInstance<JmlClassExprDeclaration>()).isEmpty()
        assertThat(noSpecClass.getMethodsByName("equals").single().contracts).isEmpty()
        verifyReparseAndCompile(noSpecCu.toString())

        val axiomCu = parse("record R(int x) {}")
        RecordClassBuilder(useInvariantFree = false).apply(axiomCu)
        val axiomClass = axiomCu.findFirst(ClassOrInterfaceDeclaration::class.java).orElseThrow()
        val invariants = axiomClass.members.filterIsInstance<JmlClassExprDeclaration>()
        assertThat(invariants).isNotEmpty()
        assertThat(invariants.map { it.kind.value() }).containsOnly(JmlBodyClauseKeyword.AXIOM)

        val abstractCu = parse("record R(int x) {}")
        RecordClassBuilder(addBodies = false).apply(abstractCu)
        val abstractClass = abstractCu.findFirst(ClassOrInterfaceDeclaration::class.java).orElseThrow()
        assertThat(abstractClass.modifiers.map { it.keyword }).contains(Modifier.DefaultKeyword.ABSTRACT)
        for (name in listOf("equals", "hashCode", "toString")) {
            val method = abstractClass.getMethodsByName(name).single()
            assertThat(method.body).isEmpty()
            assertThat(method.modifiers.map { it.keyword }).doesNotContain(Modifier.DefaultKeyword.FINAL)
        }
        verifyReparseAndCompile(abstractCu.toString())
    }

    @Test
    fun overwroteNamedMethodDoesNotSuppressZeroArgGetter() {
        val cu = parse(
            """
            record R(int x) {
                int x(int y) {
                    return y;
                }
            }
            """
        )
        RecordClassBuilder().apply(cu)

        val clazz = cu.findFirst(ClassOrInterfaceDeclaration::class.java).orElseThrow()
        val xMethods = clazz.methods.filter { it.nameAsString == "x" }
        assertThat(xMethods).hasSize(2)
        val getter = xMethods.single { it.parameters.isEmpty() }
        assertThat(getter.modifiers.map { it.keyword })
            .contains(Modifier.DefaultKeyword.PUBLIC, Modifier.DefaultKeyword.FINAL)
        val getterReturn = getter.body.orElseThrow().statements.single() as com.github.javaparser.ast.stmt.ReturnStmt
        assertThat((getterReturn.expression.orElseThrow() as NameExpr).nameAsString).isEqualTo("x")
        val overload = xMethods.single { it.parameters.isNotEmpty() }
        assertThat(overload.parameters.single().nameAsString).isEqualTo("y")
        verifyReparseAndCompile(cu.toString())
    }

    @Test
    fun explicitZeroArgAccessorIsPreserved() {
        val cu = parse(
            """
            record R(int x) {
                public int x() {
                    return x;
                }
            }
            """
        )
        RecordClassBuilder().apply(cu)

        val clazz = cu.findFirst(ClassOrInterfaceDeclaration::class.java).orElseThrow()
        assertThat(clazz.methods.filter { it.nameAsString == "x" }).hasSize(1)
        val accessorReturn = clazz.methods.single { it.nameAsString == "x" }
            .body.orElseThrow().statements.single() as com.github.javaparser.ast.stmt.ReturnStmt
        assertThat((accessorReturn.expression.orElseThrow() as NameExpr).nameAsString).isEqualTo("x")
        verifyReparseAndCompile(cu.toString())
    }

    @Test
    fun toStringUsesRecordSeparatorAndFormat() {
        val cu = parse("record R(int x, int y) {}")
        RecordClassBuilder().apply(cu)
        val clazz = cu.findFirst(ClassOrInterfaceDeclaration::class.java).orElseThrow()
        val toString = clazz.getMethodsByName("toString").single()
        val literals = toString.body.orElseThrow()
            .findAll(com.github.javaparser.ast.expr.StringLiteralExpr::class.java)
            .map { it.asString() }
        assertThat(literals).containsExactly("R[", "x=", ", ", "y=", "]")
    }

    @Test
    fun transitiveInvariantUsesCorrectReceiver() {
        val cu = parse("record Point(int x, int y) {}")
        val record = cu.findFirst(RecordDeclaration::class.java).orElseThrow()
        val clazz = RecordClassBuilder().apply(record) as ClassOrInterfaceDeclaration

        val eqTrans = clazz.members
            .filterIsInstance<JmlClassExprDeclaration>()
            .single { it.name.orElse(null)?.asString() == "eq_trans" }
        val invariant = eqTrans.invariant as JmlQuantifiedExpr
        assertThat(invariant.expressions).hasSize(2)

        val premise = invariant.expressions[0] as BinaryExpr
        assertThat(callName(premise.left)).isEqualTo("equals")
        assertThat(receiverName(premise.left)).isEqualTo("a")
        assertThat(argumentName(premise.left)).isEqualTo("b")
        assertThat(callName(premise.right)).isEqualTo("equals")
        assertThat(receiverName(premise.right)).isEqualTo("b")
        assertThat(argumentName(premise.right)).isEqualTo("c")

        val conclusion = invariant.expressions[1]
        assertThat(callName(conclusion)).isEqualTo("equals")
        assertThat(receiverName(conclusion)).isEqualTo("a")
        assertThat(argumentName(conclusion)).isEqualTo("c")
    }

    @Test
    fun nestedRecordBecomesStaticClass() {
        val record = parseRecord(
            """
            class Outer {
                record Inner(int x) {}
            }
            """
        )

        val clazz = RecordClassBuilder().apply(record) as ClassOrInterfaceDeclaration

        assertThat(clazz.modifiers.map { it.keyword })
            .contains(Modifier.DefaultKeyword.STATIC, Modifier.DefaultKeyword.FINAL)
    }

    @Test
    fun localRecordBecomesNonStaticLocalClass() {
        val cu = parse(
            """
            class Outer {
                void m() {
                    record Local(int x) {}
                }
            }
            """
        )
        val record = cu.findFirst(RecordDeclaration::class.java).orElseThrow()

        val clazz = RecordClassBuilder().apply(record) as ClassOrInterfaceDeclaration

        assertThat(clazz.modifiers.map { it.keyword })
            .contains(Modifier.DefaultKeyword.FINAL)
            .doesNotContain(Modifier.DefaultKeyword.STATIC)
        assertThat(clazz.parentNode.orElseThrow()).isInstanceOf(LocalClassDeclarationStmt::class.java)
        verifyReparseAndCompile(cu.toString())
    }

    @Test
    fun topLevelRecordIsNotStatic() {
        val record = parseRecord("record Point(int x, int y) {}")

        val clazz = RecordClassBuilder().apply(record) as ClassOrInterfaceDeclaration

        assertThat(clazz.modifiers.map { it.keyword })
            .doesNotContain(Modifier.DefaultKeyword.STATIC)
    }

    private fun callName(expression: Expression): String =
        (expression as MethodCallExpr).nameAsString

    private fun receiverName(expression: Expression): String =
        ((expression as MethodCallExpr).scope.orElse(null) as NameExpr).nameAsString

    private fun argumentName(expression: Expression): String =
        ((expression as MethodCallExpr).arguments.single() as NameExpr).nameAsString
}
