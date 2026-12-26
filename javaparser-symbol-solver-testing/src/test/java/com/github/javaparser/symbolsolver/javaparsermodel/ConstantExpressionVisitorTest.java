/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.symbolsolver.javaparsermodel;

import com.github.javaparser.JavaParser;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.ast.body.VariableDeclarator;
import com.github.javaparser.resolution.TypeSolver;
import com.github.javaparser.resolution.UnsolvedSymbolException;
import com.github.javaparser.symbolsolver.AbstractSymbolResolutionTest;
import com.github.javaparser.symbolsolver.reflectionmodel.ReflectionFieldDeclaration;
import com.github.javaparser.symbolsolver.resolution.typesolvers.CombinedTypeSolver;
import com.github.javaparser.symbolsolver.resolution.typesolvers.JarTypeSolver;
import com.github.javaparser.symbolsolver.resolution.typesolvers.ReflectionTypeSolver;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.reflect.Field;
import javassist.ClassPool;
import javassist.CtClass;
import javassist.CtField;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Tests the values of constant expressions (JLS 15.29). The expected value is the same expression, so that the Java
 * compiler computes it. The value {@code null} is expected for an expression that is not constant.
 */
class ConstantExpressionVisitorTest extends AbstractSymbolResolutionTest {

    static class Library {
        static final boolean FLAG = true;
        static final boolean COMPUTED = Boolean.parseBoolean("true");
        final char instance = 'i';
    }

    private static final String CLASSES = """
            package com.github.javaparser.symbolsolver.javaparsermodel;

            import com.github.javaparser.symbolsolver.javaparsermodel.ConstantExpressionVisitorTest.Library;

            interface Constants { int ONE = 1; }
            @interface Annotation { long TWO = 2; }
            class Base extends Library {
                private static final int ONE = 2;
                protected final byte inherited = Constants.ONE;
                protected final int blank;
                Base() { this.blank = 1; }
            }
            class Specification {
                static final int MISSING;
                static final Object REFERENCE;
                void method() { MISSING = 0; }
            }
            class Test extends Base implements Constants {
                static final String TEXT = Constants.ONE + "a", CYCLE = Test.CYCLE + "a";
                static final Integer BOXED = 1;
                static final int COMPUTED = BOXED, BLANK, PARENTHESIZED, DERIVED = Specification.MISSING;
                static { BLANK = 1; (PARENTHESIZED) = 1; }
                static int variable = 1;
                Test test;
                void method(final int parameter) {
                    final int local = ONE + 2;
                    final var inferred = (short) local;
                    final int assigned;
                    assigned = 1;
                    final Unknown created = Unknown.create();
                    Object value = %s;
                }
            }
            """;

    @Test
    void literals() throws IOException {
        assertValue(true, "true");
        assertValue('\'', "'\\''");
        assertValue(' ', "'\\s'");
        assertValue('\n', "'\\u005cn'");
        assertValue("a\tb", "\"a\\tb\"");
        assertValue("a\n", "\"\"\"\n a\n \"\"\"");
        assertValue(0x7F_FF, "0x7F_FF");
        assertValue(0xFFFFFFFF, "0xFFFFFFFF");
        assertValue(-2147483648, "-2147483648");
        assertValue(-9223372036854775808L, "-9223372036854775808L");
        assertValue(1_0.5F, "1_0.5F");
        assertValue(0x1.8p1, "0x1.8p1");
        assertValue(1e2d, "1e2d");
        assertValue(null, "null");
    }

    @Test
    void integralOperators() throws IOException {
        assertValue(2147483647 + 1, "2147483647 + 1");
        assertValue(2147483647 + 1L, "2147483647 + 1L");
        assertValue(65536 * 65536, "65536 * 65536");
        assertValue(-7 / 2, "-7 / 2");
        assertValue(-7 % 'a', "-7 % 'a'");
        assertValue(~5 & 0xFF | 1 ^ 3L, "~5 & 0xFF | 1 ^ 3L");
        assertValue(+'a', "+'a'");
        assertValue(1 << 33L, "1 << 33L");
        assertValue(-1L << 33, "-1L << 33");
        assertValue(-8 >> 1, "-8 >> 1");
        assertValue(-8 >>> 28, "-8 >>> 28");
        assertValue(-8L >>> 28, "-8L >>> 28");
        assertValue(null, "1 / 0");
        assertValue(null, "1L % 0");
    }

    @Test
    void floatingPointOperators() throws IOException {
        assertValue(0.1f + 0.2f, "0.1f + 0.2f");
        assertValue(0.1 + 0.2, "0.1 + 0.2");
        assertValue(16777217 + 0f, "16777217 + 0f");
        assertValue(1 / 3f, "1 / 3f");
        assertValue(-5.5 % 2, "-5.5 % 2");
        assertValue(1 / 0., "1 / 0.");
        assertValue(1 / -0f, "1 / -0f");
        assertValue(0. / 0 == 0. / 0, "0. / 0 == 0. / 0");
    }

    @Test
    void comparisonsAndLogicalOperators() throws IOException {
        assertValue('a' < 98L, "'a' < 98L");
        assertValue(1 <= 0.5, "1 <= 0.5");
        assertValue(2 > 1 == true, "2 > 1 == true");
        assertValue(1.5 >= 1 != false, "1.5 >= 1 != false");
        assertValue(!true || true & false ^ true, "!true || true & false ^ true");
        assertValue(true && (false | true), "true && (false | true)");
        assertValue("a" + 1 == "a1", "\"a\" + 1 == \"a1\"");
        assertValue("a" != "b", "\"a\" != \"b\"");
        assertValue(null, "false && variable == 1");
        assertValue(null, "\"a\" == null");
        assertValue(null, "\"a\" instanceof String");
    }

    @Test
    void stringConcatenation() throws IOException {
        assertValue("a" + 'b' + 1 + 2L + 1.0f + 1e10 + true, "\"a\" + 'b' + 1 + 2L + 1.0f + 1e10 + true");
        assertValue('a' + 1 + "b", "'a' + 1 + \"b\"");
        assertValue(null, "\"a\" + null");
    }

    @Test
    void casts() throws IOException {
        assertValue((byte) 200, "(byte) 200");
        assertValue((char) 97.9, "(char) 97.9");
        assertValue((short) 'a', "(short) 'a'");
        assertValue((int) 1e20, "(int) 1e20");
        assertValue((long) 3.7f, "(long) 3.7f");
        assertValue((float) 0.1, "(float) 0.1");
        assertValue((String) "a", "(String) \"a\"");
        assertValue(null, "(Integer) 1");
        assertValue(null, "(Object) \"a\"");
        assertValue(null, "(Comparable<String> & java.io.Serializable) \"a\"");
    }

    /** The type of a conditional expression depends on both operands (15.25.2). */
    @Test
    void conditionalExpressions() throws IOException {
        assertValue(true ? 1 : 'a', "true ? 1 : 'a'");
        assertValue(false ? 1 : 65536 + 'a', "false ? 1 : 65536 + 'a'");
        assertValue(true ? 65536 : 'a', "true ? 65536 : 'a'");
        assertValue(true ? (byte) 1 : (short) 2, "true ? (byte) 1 : (short) 2");
        assertValue(true ? (byte) 1 : 'a', "true ? (byte) 1 : 'a'");
        assertValue(true ? 1 : 2.0, "true ? 1 : 2.0");
        assertValue(1 < 2 ? "a" : "b", "1 < 2 ? \"a\" : \"b\"");
        assertValue(null, "true ? 1 : \"a\"");
        assertValue(null, "true ? 1 : variable");
    }

    /** The simple name of a constant variable (4.12.4) is constant, and its qualified name if a type qualifies it. */
    @Test
    void names() throws IOException {
        assertValue(1, "ONE");
        assertValue(1, "Test.ONE");
        assertValue(2L, "Annotation.TWO");
        assertValue("1a", "TEXT");
        assertValue((byte) 1, "inherited");
        assertValue(3, "local");
        assertValue((short) 3, "inferred");
        for (String name : new String[] {
            "CYCLE",
            "BOXED",
            "COMPUTED",
            "BLANK",
            "PARENTHESIZED",
            "blank",
            "variable",
            "parameter",
            "assigned",
            "this.inherited",
            "test.inherited",
            "test.ONE",
            "test.test.ONE",
            "Test.test.ONE",
            "created",
            "Thread.State.NEW"
        }) {
            assertValue(null, name);
        }
    }

    /** A field without the initializer that a Java class requires (8.3.1.2) can be a constant variable. */
    @Test
    void unknownValues() throws IOException {
        for (String expression : new String[] {
            "unknown",
            "Unknown.FLAG",
            "Specification.MISSING",
            "DERIVED",
            "-Specification.MISSING",
            "\"a\" + Specification.MISSING",
            "(byte) Specification.MISSING",
            "true ? 1 : Specification.MISSING"
        }) {
            assertValue(ConstantExpressionVisitor.UNKNOWN, expression);
        }
        for (String expression : new String[] {
            "Specification.REFERENCE",
            "(Integer) Specification.MISSING",
            "Specification.MISSING < variable",
            "variable == unknown",
            "(Unknown) variable",
            "Unknown.FLAG ? 1 : variable"
        }) {
            assertValue(null, expression);
        }
    }

    /** The values of constant variables in class files (JVMS 4.7.2). */
    @Test
    void namesOfLibraryFields() throws IOException {
        assertValue(Library.FLAG, "Library.FLAG");
        assertValue('i', "instance");
        assertValue(Character.MAX_VALUE, "Character.MAX_VALUE");
        assertValue(Long.MIN_VALUE, "java.lang.Long.MIN_VALUE");
        assertValue(2, "junit.textui.TestRunner.EXCEPTION_EXIT");
        assertValue(null, "Library.COMPUTED");
        assertValue(null, "java.io.File.separator");
    }

    /** A class can be loaded without a class file, for example a class that is generated at runtime. */
    @Test
    void classWithoutClassFile() throws Exception {
        CtClass generated = ClassPool.getDefault().makeInterface("Generated");
        generated.addField(CtField.make("public static final int VALUE = 1;", generated));
        byte[] bytes = generated.toBytecode();
        Field field = new ClassLoader() {
            Class<?> define() {
                return defineClass("Generated", bytes, 0, bytes.length);
            }
        }.define().getField("VALUE");
        generated.detach();
        ReflectionFieldDeclaration declaration = new ReflectionFieldDeclaration(field, new ReflectionTypeSolver());
        assertThrows(UnsolvedSymbolException.class, declaration::getConstantValue);
    }

    private void assertValue(Object expected, String expression) throws IOException {
        TypeSolver typeSolver = new CombinedTypeSolver(
                new ReflectionTypeSolver(false), new JarTypeSolver(adaptPath("src/test/resources/junit-4.8.1.jar")));
        ParserConfiguration configuration =
                new ParserConfiguration().setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_21);
        Object value = new JavaParser(configuration)
                .parse(CLASSES.formatted(expression))
                .getResult()
                .get()
                .findFirst(
                        VariableDeclarator.class,
                        declarator -> declarator.getNameAsString().equals("value"))
                .flatMap(VariableDeclarator::getInitializer)
                .get()
                .accept(new ConstantExpressionVisitor(typeSolver), null);
        assertEquals(expected, value, expression);
    }
}
