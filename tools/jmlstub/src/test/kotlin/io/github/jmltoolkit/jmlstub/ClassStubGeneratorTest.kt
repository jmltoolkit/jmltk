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
import com.github.javaparser.ast.jml.clauses.JmlContract
import com.github.javaparser.ast.type.ArrayType
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test
import java.nio.file.Path

/**
 * Tests for [ClassStubGenerator] class-file stubbing.
 */
class ClassStubGeneratorTest {
    @Test
    fun `generates the same class repeatedly in one JVM`() {
        val path = classPath("GenericFixture")
        val first = ClassStubGenerator(path).generate().toString()
        val second = ClassStubGenerator(path).generate().toString()
        assertThat(second).isEqualTo(first)
    }

    @Test
    fun `reparsed stub has bodies varargs generics and resolved field types`() {
        val output = ClassStubGenerator(classPath("GenericFixture")).generate().toString()
        assertThat(output).doesNotContain("transient java.lang.String")
        assertThat(output).contains("java.lang.String... labels")

        val reparsed = parseWithJml(output)
        val type = reparsed.types().single() as ClassOrInterfaceDeclaration
        assertThat(type.nameAsString).isEqualTo("GenericFixture")
        assertThat(type.typeParameters.map { it.nameAsString }).containsExactly("T")
        assertThat(type.typeParameters.single().typeBound.map { it.toString() })
            .containsExactly("java.lang.Comparable<T>")

        val fields = type.fields.associateBy { it.variables.single().nameAsString }
        assertThat(fields.keys).containsExactly("count", "items", "names")
        assertThat(fields["count"]!!.variables.single().type.toString()).isEqualTo("int")
        assertThat(fields["items"]!!.variables.single().type.toString())
            .isEqualTo("java.util.List<T>")
        val namesType = fields["names"]!!.variables.single().type
        assertThat(namesType).isInstanceOf(ArrayType::class.java)
        assertThat((namesType as ArrayType).componentType.toString()).isEqualTo("java.lang.String")

        assertThat(type.constructors).hasSize(1)
        val constructor = type.constructors.single()
        assertThat(constructor.body.isPresent).isTrue()
        assertThat(constructor.parameters.single().type.toString()).isEqualTo("java.util.List<T>")

        val first = type.methods.single { it.nameAsString == "first" }
        assertThat(first.body.isPresent).isTrue()
        assertThat(first.type.toString()).isEqualTo("T")
        assertThat(first.findAll(JmlContract::class.java)).isNotEmpty()

        val map = type.methods.single { it.nameAsString == "map" }
        assertThat(map.typeParameters.map { it.nameAsString }).containsExactly("R")
        assertThat(map.type.toString()).isEqualTo("java.util.Map<T, R>")
        val labels = map.parameters.last()
        assertThat(labels.isVarArgs).isTrue()
        assertThat(labels.type.toString()).isEqualTo("java.lang.String")
        assertThat(map.findAll(JmlContract::class.java)).isNotEmpty()
    }

    private fun parseWithJml(source: String): CompilationUnit {
        val parserConfig = ParserConfiguration()
        parserConfig.setProcessJml(true)
        return JavaParser(parserConfig).parse(source).result.orElseThrow()
    }

    @Test
    fun `member order is deterministic and synthetic filter policy is consistent`() {
        val path = classPath("GenericFixture")
        val first = ClassStubGenerator(path).generate()
        val second = ClassStubGenerator(path).generate()
        assertThat(second.toString()).isEqualTo(first.toString())

        val type = StaticJavaParser.parse(first.toString()).types().single() as ClassOrInterfaceDeclaration
        assertThat(type.fields.map { it.variables.single().nameAsString })
            .containsExactly("count", "items", "names").inOrder()
        assertThat(type.methods.map { it.nameAsString })
            .containsExactly("first", "hidden", "map").inOrder()
        assertThat(type.methods.map { it.isPublic }).containsExactly(true, false, true).inOrder()

        val bridge = ClassStubGenerator(classPath("BridgeFixture")).generate()
        val bridgeType = StaticJavaParser.parse(bridge.toString()).types().single() as ClassOrInterfaceDeclaration
        assertThat(bridgeType.methods.map { it.nameAsString }).containsExactly("compareTo")
        assertThat(bridgeType.methods.single().parameters.single().type.toString())
            .isEqualTo("fixture.BridgeFixture")
    }

    @Test
    fun `abstract and native methods have no body but concrete methods do`() {
        val output = ClassStubGenerator(classPath("AbstractFixture")).generate().toString()
        val type = StaticJavaParser.parse(output).types().single() as ClassOrInterfaceDeclaration
        assertThat(type.isAbstract).isTrue()

        val work = type.methods.single { it.nameAsString == "work" }
        assertThat(work.body.isPresent).isFalse()
        val nativeCall = type.methods.single { it.nameAsString == "nativeCall" }
        assertThat(nativeCall.body.isPresent).isFalse()
        val concrete = type.methods.single { it.nameAsString == "concrete" }
        assertThat(concrete.body.isPresent).isTrue()
        assertThat(concrete.body.orElseThrow().statements.single())
            .isInstanceOf(com.github.javaparser.ast.stmt.ThrowStmt::class.java)
    }

    private fun classPath(name: String): Path =
        Path.of("build/classes/java/test/fixture/$name.class")
}
