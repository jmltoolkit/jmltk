/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.symbolsolver.resolution;

import com.github.javaparser.JavaParser;
import com.github.javaparser.ParseResult;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.body.ClassOrInterfaceDeclaration;
import com.github.javaparser.ast.body.TypeDeclaration;
import com.github.javaparser.ast.expr.Expression;
import com.github.javaparser.ast.expr.FieldAccessExpr;
import com.github.javaparser.ast.expr.LambdaExpr;
import com.github.javaparser.ast.expr.MethodCallExpr;
import com.github.javaparser.ast.expr.MethodReferenceExpr;
import com.github.javaparser.resolution.Resolvable;
import com.github.javaparser.resolution.TypeSolver;
import com.github.javaparser.resolution.UnsolvedSymbolException;
import com.github.javaparser.resolution.declarations.ResolvedMethodDeclaration;
import com.github.javaparser.resolution.declarations.ResolvedReferenceTypeDeclaration;
import com.github.javaparser.resolution.declarations.ResolvedValueDeclaration;
import com.github.javaparser.symbolsolver.JavaSymbolSolver;
import com.github.javaparser.symbolsolver.javassistmodel.JavassistClassDeclaration;
import com.github.javaparser.symbolsolver.resolution.typesolvers.ClassLoaderTypeSolver;
import com.github.javaparser.symbolsolver.resolution.typesolvers.CombinedTypeSolver;
import com.github.javaparser.symbolsolver.resolution.typesolvers.MemoryTypeSolver;
import com.github.javaparser.symbolsolver.resolution.typesolvers.ReflectionTypeSolver;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import javassist.ClassPool;
import javassist.CtClass;
import javassist.CtField;
import javassist.NotFoundException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests which declaration a qualified name (JLS 6.5.2, 6.5.6.2) and a name imported by a static import declaration (7.5.3,
 * 7.5.4) denote. The declaration that an expression denotes has type {@code long}, and every other declaration with the
 * same name has another type.
 */
class QualifiedNameTest {

    static class Superclass {
        private static int f;
    }

    interface Constants {
        long f = 1;
    }

    static class Subclass extends Superclass implements Constants {}

    static class Nested {
        static class BA {}

        static class A {}

        class Inner {}
    }

    enum Constant {}

    /** A subclass does not inherit a private field (8.2). */
    @Test
    void privateFieldOfSuperclass() {
        String types = "class A { private static int f; } interface I { long f = 1; }"
                + " class B extends A implements I { } enum E implements I { K } record R() implements I { }";
        for (String expression : new String[] {"B.f", "b.f", "new B().f", "bs[0].f", "E.f", "E.K.f", "R.f"}) {
            assertDenotesLong(
                    expression, types + " class Test { void m(B b, B[] bs) { use(%s); } void use(Object o) { } }");
        }
        for (String expression : new String[] {"this.f", "super.f", "C.f", "C.this.f"}) {
            assertDenotesLong(
                    expression, types + " class C extends B { void m() { use(%s); } void use(Object o) { } }");
        }
    }

    /** The types of class files have the same members. */
    @Test
    void privateFieldOfSuperclassInClassFile() throws NotFoundException {
        TypeSolver typeSolver = new ReflectionTypeSolver(false);
        assertEquals(
                "long",
                typeSolver
                        .solveType(Subclass.class.getCanonicalName())
                        .getField("f")
                        .getType()
                        .describe());
        assertEquals(
                "long",
                new JavassistClassDeclaration(ClassPool.getDefault().get(Subclass.class.getName()), typeSolver)
                        .getField("f")
                        .getType()
                        .describe());
    }

    /** A declared field hides the fields of the supertypes (8.3), also if the enclosing class is a supertype. */
    @Test
    void fieldOfAnonymousClass() {
        for (String expression : new String[] {"f", "this.f"}) {
            assertDenotesLong(
                    expression,
                    "class A { public int f; A m() { return new A() { long f; void n() { use(%s); } }; } void use(Object o) { } }");
        }
    }

    /** A superclass can declare a member class with the simple name of the subclass. */
    @Test
    void superclassWithMemberClassOfSameName() {
        for (String expression : new String[] {"f", "this.f"}) {
            assertDenotesLong(
                    expression,
                    "class B { long f; static class A { } }"
                            + " class A extends B { void m() { use(%s); } void use(Object o) { } }");
        }
    }

    /** A class file can contain a field whose type is not found. */
    @Test
    void classFileWithUnknownFieldType(@TempDir Path directory) throws Exception {
        ClassPool classPool = new ClassPool(true);
        classPool.makeClass("Unknown");
        CtClass library = classPool.makeClass("Library");
        library.addField(CtField.make("private Unknown g;", library));
        library.addField(CtField.make("public static long f;", library));
        library.writeFile(directory.toString());
        try (URLClassLoader classLoader =
                new URLClassLoader(new URL[] {directory.toUri().toURL()})) {
            assertEquals(
                    "long",
                    new ClassLoaderTypeSolver(classLoader)
                            .solveType("Library")
                            .getField("f")
                            .getType()
                            .describe());
        }
    }

    /** A class file of the unnamed package has the same package as the class files of its supertypes there (8.2). */
    @Test
    void inheritedFieldInUnnamedPackageOfClassFile() throws Exception {
        ClassPool classPool = new ClassPool(true);
        CtClass superclass = classPool.makeClass("A");
        superclass.addField(CtField.make("static long f;", superclass));
        CtClass subclass = classPool.makeClass("B", superclass);
        MemoryTypeSolver typeSolver = new MemoryTypeSolver();
        typeSolver.addDeclaration("A", new JavassistClassDeclaration(superclass, typeSolver));
        assertEquals(
                "long",
                new JavassistClassDeclaration(subclass, typeSolver)
                        .getVisibleField("f")
                        .getType()
                        .describe());
    }

    /** The class name in front of this denotes the enclosing class, not an anonymous subclass of this class (15.8.4). */
    @Test
    void fieldOfEnclosingClass() {
        assertDenotesLong(
                "A.this.f",
                "class A { private long f; A m() { return new A() { public int f; void n() { use(%s); } }; } void use(Object o) { } }");
    }

    /** A supertype that is not found does not concern the names of other types. */
    @Test
    void typeWithUnknownSupertype() {
        String types = "class A { static long f; } interface I extends Unknown { }";
        for (String type : new String[] {
            "class T extends Unknown",
            "interface T extends Unknown",
            "enum T implements Unknown",
            "class T implements I",
            "interface T extends I",
            "enum T implements I",
            "record T() implements I"
        }) {
            assertDenotesLong(
                    "A.f",
                    types + type + (type.startsWith("enum") ? " { K; " : " { ")
                            + "static void m() { use(%s); } static void use(Object o) { } }");
        }
        assertDenotesLong(
                "A.f", types + "class T { Object o = new I() { void m() { use(%s); } }; void use(Object o) { } }");
    }

    /** A static import declaration imports the static members of a type that are accessible (7.5.3, 7.5.4). */
    @Test
    void staticImport() {
        String[] library = {
            "package q; public class A { private static int f; static int g; protected static int h; public int i;"
                    + " public static int j; public static class B { public static long k; } }",
            "package q; public interface I { long f = 1, g = 1, h = 1, i = 1, j = 1; }",
            "package q; public class C extends A.B { }"
        };
        String test = " class Test { void m() { use(%s); } void use(Object o) { } }";
        for (String name : new String[] {"f", "g", "h", "i"}) {
            assertDenotesLong(name, "package p; import static q.A.*; import static q.I.*;" + test, library);
        }
        assertDenotesLong("j", "package p; import static q.A.B.*; import static q.I.*;" + test, library);
        assertDenotesLong("j", "package p; import static q.A.*; import static q.I.j;" + test, library);
        assertDenotesLong("k", "package p; import static q.C.*;" + test, library);
        assertDenotesLong("k", "package p; import static q.C.k;" + test, library);
        assertDenotesLong("l", "package q; import static q.D.*;" + test, "package q; class D { static long l; }");
    }

    /** A static import declaration can name a type of a class file. */
    @Test
    void staticImportOfTypeInClassFile() {
        String type = Subclass.class.getCanonicalName();
        for (String name : new String[] {type + ".*", type + ".f"}) {
            assertDenotesLong(
                    "f",
                    "package " + Subclass.class.getPackageName() + "; import static " + name + ";"
                            + " class Test { void m() { use(%s); } void use(Object o) { } }");
        }
    }

    /** A static import declaration of a type that is not found does not concern other names. */
    @Test
    void staticImportOfUnknownType() {
        String test = " class A { static long f; static long m() { return 0; } }"
                + " class Test { void m() { use(%s); } void use(Object o) { } }";
        assertDenotesLong("A.f", "import static p.Unknown.*;" + test);
        assertDenotesLong("A.m()", "import static p.Unknown.A;" + test);
    }

    /** A static import declaration can name a type of the same compilation unit. */
    @Test
    void staticImportOfTypeInSameCompilationUnit() {
        String test = "package p; import static p.Test.E.*; import static p.Test.B.*;"
                + " class Test { enum E { K; long f; } static class B extends A { } static class A { static long g; }"
                + " void m() { use(%s); } void use(Object o) { } }";
        assertDenotesLong("K.f", test);
        assertDenotesLong("g", test);
        assertDenotesLong("A.g", test);
    }

    /** The scope of a local class or interface is the rest of its block, including its own declaration (6.3). */
    @Test
    void localClass() {
        for (String statements : new String[] {
            "{ class A { static int f; } } use(%s);",
            "use(%s); class A { static int f; }",
            "switch (k) { case 0: class A { static int f; } break; default: use(%s); }",
            "Runnable r = () -> { class A { static int f; } }; use(%s);"
        }) {
            assertDenotesLong(
                    "A.f",
                    "class A { static long f; }" + " class Test { void m(int k) { " + statements
                            + " } void use(Object o) { } }");
        }
        for (String statements : new String[] {
            "class A { static long f; } use(%s);",
            "class A { static long f; void n() { use(%s); } }",
            "interface A { long f = 1; } use(%s);",
            "record A() { static long f; } use(%s);",
            "switch (1) { case 0: class A { static long f; } use(%s); }",
            "Runnable r = () -> { class A { static long f; } use(%s); };"
        }) {
            assertDenotesLong(
                    "A.f", "class A { static int f; } class Test { { " + statements + " } void use(Object o) { } }");
        }
        assertDenotesLong(
                "b.f",
                "class A { static class B { int f; } } class C { static class B { long f; } }"
                        + " class Test { { class A extends C { void m(A.B b) { use(%s); } } } void use(Object o) { } }");
    }

    /** The scope of a member class is the body of its class (6.3). The superclass is not a member of a class. */
    @Test
    void memberClass() {
        for (String test : new String[] {
            "class Test extends B.A { void m() { use(%s); } void use(Object o) { } }",
            "class Test { void m() { new B.A() { void n() { use(%s); } }; } void use(Object o) { } }",
            "class Test { void m() { new Object() { static class A { static int f; } }; use(%s); } void use(Object o) { } }",
            "enum Test { K { static class A { static int f; } }, L { void m() { use(%s); } }; void use(Object o) { } }"
        }) {
            assertDenotesLong("A.f", "class A { static long f; } class B { static class A { static int f; } } " + test);
        }
        for (String test : new String[] {
            "class Test { void m() { new Object() { static class A { static long f; } void n() { use(%s); } }; } void use(Object o) { } }",
            "enum Test { K { static class A { static long f; } void m() { use(%s); } }; void use(Object o) { } }",
            "enum Test { K { static class A { static long f; } class B { void m() { use(%s); } } }; void use(Object o) { } }"
        }) {
            assertDenotesLong("A.f", "class A { static int f; } " + test);
        }
        FieldAccessExpr nameInAnnotation = parse("class A { static final long f = 1; } @interface N { long value(); }"
                        + " @N(A.f) class Test { static class A { static final int f = 1; } }")
                .findFirst(FieldAccessExpr.class)
                .get();
        assertEquals("long", nameInAnnotation.resolve().getType().describe());
    }

    /**
     * The scope of an inherited member type is the body of the class (6.3, 8.5). It shadows the class itself and the types
     * with the same name that are declared outside of the class (6.4.1).
     */
    @Test
    void inheritedMemberType() {
        for (String test : new String[] {
            "class A { static int f; } class Test extends C { void m() { use(%s); } void use(Object o) { } }",
            "class A { static int f; } class Test extends C { class D { void m() { use(%s); } } void use(Object o) { } }",
            "class A { static int f; } enum Test implements I { K; void m() { use(%s); } void use(Object o) { } }",
            "class A { static int f; } class Test { void m() { new C() { void n() { use(%s); } }; } void use(Object o) { } }",
            "class Test { static class A { static int f; } static class D extends C { void m() { use(%s); } } static void use(Object o) { } }",
            "class A extends C { static int f; void m() { use(%s); } void use(Object o) { } }"
        }) {
            assertDenotesLong(
                    "A.f",
                    "interface I { class A { static long f; } } class B { static class A { static long f; } } class C extends B { } "
                            + test);
        }
    }

    /** An import declaration on demand imports accessible types only (7.5.2), and also inherited member types (7.5.4). */
    @Test
    void importOnDemandAndTypeWithSameName() {
        assertDenotesLong(
                "A.f",
                "package p; import q.*; import static r.C.*; class Test { void m() { use(%s); } void use(Object o) { } }",
                "package q; class A { public static int f; }",
                "package r; public class B { public static class A { public static long f; } }",
                "package r; public class C extends B { }");
    }

    /** A static import declaration imports the static member types that are accessible (7.5.3, 7.5.4). */
    @Test
    void staticImportOfMemberType() {
        String[] library = {
            "package q; class S { static class A { int f; } }",
            "package q; public class C extends S { public static int A, B, D, E; protected static class B { int f; }"
                    + " public class D { int f; } private static class E { int f; } }",
            "package r; public class C { public static class A { public long f; } public static class B extends A { }"
                    + " public static class D extends A { } public static class E extends A { } }"
        };
        for (String type : new String[] {"A", "B", "D", "E"}) {
            for (String imported : new String[] {type, "*"}) {
                assertDenotesLong(
                        "a.f",
                        "package p; import static q.C." + imported + "; import r.C.*; class Test { void m(" + type
                                + " a) { use(%s); } void use(Object o) { } }",
                        library);
            }
        }
    }

    /** A name denotes the only accessible member type, if the type has several with this name (6.5.5.2). */
    @Test
    void inaccessibleMemberTypeOfSuperclass() {
        for (String modifier : new String[] {"", "protected"}) {
            String[] library = {
                "package q; public class B { " + modifier + " static class A { public static int f; } }",
                "package q; public interface I { class A { public static long f; } }",
                "package q; public class C extends B implements I { }"
            };
            String test = " { void m() { use(%s); } void use(Object o) { } }";
            assertDenotesLong("q.C.A.f", "package p; class Test" + test, library);
            assertDenotesLong("A.f", "package p; import static q.C.A; class Test" + test, library);
            assertDenotesLong("A.f", "package p; import static q.C.*; class Test" + test, library);
            assertDenotesLong("f", "package p; class Test extends q.C.A" + test, library);
            if (modifier.isEmpty()) {
                assertDenotesLong("A.f", "package p; class Test extends q.C" + test, library);
            }
        }
    }

    /** A name is ambiguous if it can denote several accessible member types of a class (6.5.5.2, 8.5). */
    @Test
    void ambiguousMemberType() {
        String[] library = {
            "package q; public class B { static class A { public static int f; } protected static class D { public static int f; } }",
            "package q; public interface I { class A { public static long f; } class D { public static long f; } }",
            "package q; public class C extends B implements I { }"
        };
        String test = " { void m(q.C c) { use(%s); } void use(Object o) { } }";
        assertAmbiguous("A.f", "package q; class Test extends C" + test, library);
        assertAmbiguous("C.A.f", "package q; class Test" + test, library);
        assertAmbiguous("q.C.A.f", "package q; class Test" + test, library);
        assertAmbiguous("c.new A().f", "package q; class Test" + test, library);
        assertAmbiguous("A.f", "package q; import static q.C.A; class Test" + test, library);
        assertAmbiguous("D.f", "package p; class Test extends q.C" + test, library);
        assertAmbiguous("q.C.D.f", "package p; class Test extends q.B { class E" + test + " }", library);
        assertAmbiguous(
                "D.f",
                "package p; class Test { void m() { new q.C() { void n() { use(%s); } }; } void use(Object o) { } }",
                library);
    }

    /** A member type that is inherited from several supertypes is one type (8.5). */
    @Test
    void memberTypeInheritedOnSeveralPaths() {
        assertDenotesLong(
                "A.f",
                "interface I { class A { static long f; } } interface J extends I { } class B implements I { }"
                        + " class Test extends B implements I, J { void m() { use(%s); } void use(Object o) { } }");
    }

    /** A name is ambiguous if several types with this name are imported in the same way (6.5.5.1, 7.5). */
    @Test
    void ambiguousImport() {
        String[] library = {
            "package q; public class A { public static long f; }",
            "package r; public class B { public static class A { public static long f; } }",
            "package r; public class C extends B { }",
            "package r; public interface I { class A { public static long f; } }"
        };
        String test = " class Test { void m() { use(%s); } void use(Object o) { } }";
        assertAmbiguous("A.f", "package p; import q.*; import static r.C.*;" + test, library);
        assertAmbiguous("A.f", "package p; import static r.C.A; import static r.I.A;" + test, library);
        assertDenotesLong("A.f", "package p; import static r.C.*; import static r.B.*;" + test, library);
        assertDenotesLong("A.f", "package p; import q.A; import static r.C.*; import static r.I.*;" + test, library);
    }

    /** The supertypes of the enclosing classes are solved once for each name. */
    @Test
    void deeplyNestedClass() {
        String classes = IntStream.range(0, 40)
                .mapToObj(i -> "class C" + i + " extends B implements I { ")
                .collect(Collectors.joining());
        assertTimeoutPreemptively(
                Duration.ofSeconds(20),
                () -> assertDenotesLong(
                        "A.f",
                        "class A { static long f; } class B { } interface I { } class Test { " + classes
                                + "void m() { use(%s); } void use(Object o) { }" + " }".repeat(40) + " }"));
    }

    /** The scope of a member type is the body of its class or interface, not the header (6.3). */
    @Test
    void typeInHeader() {
        for (String type : new String[] {
            "interface I extends A { interface A { int f = 1; } }",
            "class I implements A { interface A { int f = 1; } }",
            "enum I implements A { K; interface A { int f = 1; } }",
            "record I() implements A { interface A { int f = 1; } }"
        }) {
            assertDenotesLong(
                    "I.f",
                    "interface A { long f = 1; } class Test { " + type
                            + " void m() { use(%s); } void use(Object o) { } }");
        }
        ClassOrInterfaceDeclaration sealedInterface = parse(
                        "sealed interface I permits A { interface A { } }" + " non-sealed interface A extends I { }")
                .findFirst(ClassOrInterfaceDeclaration.class)
                .get();
        assertEquals("A", sealedInterface.getPermittedTypes().get(0).resolve().describe());
    }

    /**
     * A type parameter shadows the types with the same name that are declared outside of its class (6.4.1). It is not a
     * member type of the class (6.5.5.2).
     */
    @Test
    void typeParameterAndTypeWithSameName() {
        assertDenotesLong(
                "a.f()",
                "class B { long f() { return 0; } }"
                        + " class Test { { class A { int f() { return 0; } } class C<A extends B> { void m(A a) { use(%s); } } }"
                        + " void use(Object o) { } }");
        for (String declarations :
                new String[] {"class B<A> extends C { } class Test {", "class Test { static class B<A> extends C { }"
                }) {
            assertDenotesLong(
                    "a.f",
                    "class C { static class A { long f; } } " + declarations
                            + " void m(B.A a) { use(%s); } void use(Object o) { } }");
        }
    }

    /**
     * In a qualified class instance creation expression the name of the class denotes a member class, the names in the
     * type arguments do not (15.9.1).
     */
    @Test
    void qualifiedClassInstanceCreation() {
        for (String creation : new String[] {
            "c.new A<A>()",
            "c.new B<A>()",
            "d.new A<A>()",
            "e.new A<A>()",
            "g.new A<A>()",
            "l.get(0).new A<A>()",
            "c.new A<A>() { }"
        }) {
            assertDenotesLong(
                    creation + ".get().f",
                    "class A { long f; } class C { class A<T> { int f; T get() { return null; } } class B<T> extends A<T> { } }"
                            + " class D extends C { } class Test { <E extends C, G extends E> void m(C c, D d, E e, G g,"
                            + " java.util.List<? extends G> l) { use(%s); } void use(Object o) { } }");
        }
    }

    /** The type of a class instance creation expression with a class body is the anonymous class (15.9.5). */
    @Test
    void memberClassOfAnonymousClass() {
        String creation = "new C() { class A { long f; } }";
        for (String scope : new String[] {creation, "(" + creation + ")", "c", "d"}) {
            assertDenotesLong(
                    scope + ".new A().f",
                    "class C { class A { int f; } } class Test { void m() { var c = " + creation
                            + "; var d = c; use(%s); } void use(Object o) { } }");
        }
    }

    /** The binary name of a member class in a class file ends with its simple name (13.1). */
    @Test
    void memberClassInClassFile() throws NotFoundException {
        TypeSolver typeSolver = new ReflectionTypeSolver(false);
        for (ResolvedReferenceTypeDeclaration type : List.of(
                typeSolver.solveType(Nested.class.getCanonicalName()),
                new JavassistClassDeclaration(ClassPool.getDefault().get(Nested.class.getName()), typeSolver))) {
            assertEquals(
                    Nested.A.class.getCanonicalName(),
                    type.getMemberTypes("A").get(0).getQualifiedName());
            assertEquals(
                    Nested.BA.class.getCanonicalName(),
                    type.getMemberTypes("BA").get(0).getQualifiedName());
            assertTrue(type.getMemberTypes("A").get(0).isStatic());
            assertFalse(type.getMemberTypes("Inner").get(0).isStatic());
        }
        // the superclass of an enum class is java.lang.Enum (8.9)
        assertEquals(
                Enum.EnumDesc.class.getCanonicalName(),
                typeSolver
                        .solveType(Constant.class.getCanonicalName())
                        .getMemberTypes("EnumDesc")
                        .get(0)
                        .getQualifiedName());
    }

    /** A class file can contain a member class whose superinterface is not found. */
    @Test
    void classFileWithUnknownSuperinterfaceOfMemberClass(@TempDir Path directory) throws Exception {
        ClassPool classPool = new ClassPool(true);
        CtClass library = classPool.makeClass("Library");
        CtClass memberClass = library.makeNestedClass("A", true);
        CtClass otherMemberClass = library.makeNestedClass("B", true);
        otherMemberClass.addInterface(classPool.makeInterface("Unknown"));
        for (CtClass type : List.of(library, memberClass, otherMemberClass)) {
            type.writeFile(directory.toString());
        }
        try (URLClassLoader classLoader =
                new URLClassLoader(new URL[] {directory.toUri().toURL()})) {
            assertEquals(
                    "Library.A",
                    new ClassLoaderTypeSolver(classLoader)
                            .solveType("Library")
                            .getMemberTypes("A")
                            .get(0)
                            .getQualifiedName());
        }
    }

    /** A variable that is imported by a static import declaration has precedence over a type (6.5.2). */
    @Test
    void staticImportAndTypeWithSameName() {
        assertDenotesLong(
                "A.f",
                "package p; import static q.I.*; class A { static int f; }"
                        + " class Test { void m() { use(%s); } void use(Object o) { } }",
                "package q; public interface I { V A = new V(); }",
                "package q; public class V { public long f; }");
    }

    /** A name denotes the only accessible field, if the type has several members with this name (6.5.6.2). */
    @Test
    void inaccessibleFieldOfSuperclass() {
        for (String modifier : new String[] {"", "protected"}) {
            assertDenotesLong(
                    "B.f",
                    "package p; import q.B; class Test { void m() { use(%s); } void use(Object o) { } }",
                    "package q; public class A { " + modifier + " static int f; }",
                    "package q; public interface I { long f = 1; }",
                    "package q; public class B extends A implements I { }");
        }
    }

    /** A field that is not a member of a type does not have precedence over a member type with the same name (6.5.2). */
    @Test
    void memberTypeAndPrivateFieldOfSuperclass() {
        String types = "class V { int f; } class A { private static V X; } interface I { class X { static long f; } }"
                + " class B extends A { static class X { static long f; } } class C extends A implements I { }";
        String test = " class Test { void m() { use(%s); } void use(Object o) { } }";
        assertDenotesLong("B.X.f", types + test);
        assertDenotesLong("C.X.f", types + test);
    }

    /** A variable has precedence over a type with the same name (6.4.2). */
    @Test
    void variableAndTypeWithSameName() {
        String types = "class A { static int f; static int m() { return 0; } static class B { static int f; } }"
                + " class V { long f; V B; long m() { return 0; } } class C { static V A; }";
        for (String expression : new String[] {
            "A.f", "A.m()", "A.B.f", "A.B.m()", "Test.X.f", "Test.X.m()", "X.f", "X.m()", "C.A.f", "C.A.m()"
        }) {
            assertDenotesLong(
                    expression,
                    types + " class Test { static V X; static class X { static int f; static int m() { return 0; } }"
                            + " void m(V A) { use(%s); } void use(Object o) { } }");
        }
        FieldAccessExpr length = parse(
                        "class A { static long length; } class Test { int m(int[] A) { return A.length; } }")
                .findFirst(FieldAccessExpr.class)
                .get();
        assertEquals("int", length.calculateResolvedType().describe());
    }

    /** A type that is in scope has precedence over a package with the same name (6.5.2). */
    @Test
    void typeAndPackageWithSameName() {
        String library = "package p.q; public class A { public static long f; public static long m() { return 0; }"
                + " public static class B { public static long f; } }";
        String test = "package r; class Test { void m() { use(%s); } void use(Object o) { } }";
        for (String expression : new String[] {"p.q.A.f", "p.q.A.m()", "p.q.A.B.f"}) {
            assertDenotesLong(expression, test, library, "package r.p; public class q { public static String A; }");
            assertDenotesLong(expression, test, library, "package r.p.q; public class A { public static int f; }");
        }
        assertDenotesLong(
                "p.A.f",
                "class Test { static class p { static class A { static long f; } } void m() { use(%s); } void use(Object o) { } }",
                "package p; public class A { public static int f; }");
    }

    /** A comment between the identifiers of a name does not change its meaning (3.7). */
    @Test
    void commentInName() {
        for (String expression : new String[] {"A./* B */B.f", "A.B /* f */ .f", "A.B./* f */f"}) {
            assertDenotesLong(
                    expression,
                    "class A { static class B { static long f; } }"
                            + " class Test { void m() { use(%s); } void use(Object o) { } }");
        }
    }

    /** The name in front of a method reference denotes a variable, if there is a variable with this name (15.13). */
    @Test
    void variableAndTypeWithSameNameInMethodReference() {
        String types = "class A { static int m() { return 0; } static class B { static int m() { return 0; } } }"
                + " class V { V B; long m() { return 0; } } enum E { K; long m() { return 0; } }";
        String test = " class Test { static V X; static class X { static int m() { return 0; } }"
                + " void m(V A) { java.util.function.Supplier<Object> s = %s; } }";
        for (String name : new String[] {"A", "A.B", "X", "Test.X", "E.K"}) {
            MethodReferenceExpr reference = parse(types + test.formatted(name + "::m"))
                    .findFirst(MethodReferenceExpr.class)
                    .get();
            assertEquals("long", reference.resolve().getReturnType().describe(), name);
        }
        for (String name : new String[] {"A", "A.B"}) {
            MethodReferenceExpr reference = parse(types + test.formatted(name + "::new"))
                    .findFirst(MethodReferenceExpr.class)
                    .get();
            assertEquals(name, reference.getScope().calculateResolvedType().describe());
        }
    }

    /** The scope of a method reference is a value if it is a variable, also with the name of its own class (15.13). */
    @Test
    void functionalInterfaceTypeOfMethodReference() {
        String test =
                "import java.util.function.*; class A { long m() { return 0; } static class B { static long n() { return 0; } } }"
                        + " class C extends A { } class Test { void m(A A) { use(%s); }"
                        + " void use(Supplier<Object> s) { } void use2(Function<java.util.List<String>, Object> f) { } }";
        for (String expression : new String[] {"A::m", "C.B::n"}) {
            assertEquals(
                    "java.util.function.Supplier<java.lang.Object>",
                    parse(test.formatted(expression))
                            .findFirst(MethodReferenceExpr.class)
                            .get()
                            .calculateResolvedType()
                            .describe(),
                    expression);
        }
        assertEquals(
                "java.util.function.Function<java.util.List<java.lang.String>, java.lang.Object>",
                parse(test.replace("use(%s)", "use2(java.util.List<String>::size)"))
                        .findFirst(MethodReferenceExpr.class)
                        .get()
                        .calculateResolvedType()
                        .describe());
    }

    /** The type of the variable in front of a method name determines the type of a lambda expression (15.27.3). */
    @Test
    void variableAndTypeWithSameNameInFrontOfLambdaExpression() {
        LambdaExpr lambda = parse("class A { } class V<T> { void m(java.util.function.Consumer<T> c) { } }"
                        + " class Test { void m(V<Long> A) { A.m(x -> { }); } }")
                .findFirst(LambdaExpr.class)
                .get();
        assertEquals(
                "java.util.function.Consumer<java.lang.Long>",
                lambda.calculateResolvedType().describe());
    }

    /** A private field of a superclass can be spec_public. */
    @Test
    void privateFieldInJmlAnnotation() {
        FieldAccessExpr field = parse("class A { private /*@ spec_public */ long f; }"
                        + " class B extends A { /*@ requires this.f > 0; */ void m() { } }")
                .findFirst(FieldAccessExpr.class)
                .get();
        assertEquals("long", field.resolve().getType().describe());
        assertEquals("long", field.calculateResolvedType().describe());
    }

    /**
     * Compares the type of the declaration that an expression denotes, and the type of the expression.
     *
     * @param expression a name, a field access or a method call
     * @param program the compilation unit with a call of the method use for the expression
     * @param library further compilation units
     */
    private static void assertDenotesLong(String expression, String program, String... library) {
        Expression argument = parseArgument(expression, program, library);
        Resolvable<?> name = (Resolvable<?>) argument;
        assertEquals(
                "long",
                (argument.isMethodCallExpr()
                                ? ((ResolvedMethodDeclaration) name.resolve()).getReturnType()
                                : ((ResolvedValueDeclaration) name.resolve()).getType())
                        .describe(),
                expression);
        assertEquals("long", argument.calculateResolvedType().describe(), expression);
    }

    private static void assertAmbiguous(String expression, String program, String... library) {
        Expression argument = parseArgument(expression, program, library);
        assertThrows(UnsolvedSymbolException.class, ((Resolvable<?>) argument)::resolve, expression);
    }

    private static Expression parseArgument(String expression, String program, String... library) {
        return parse(program.formatted(expression), library)
                .findFirst(MethodCallExpr.class, call -> call.getNameAsString().equals("use"))
                .get()
                .getArgument(0);
    }

    private static CompilationUnit parse(String program, String... library) {
        MemoryTypeSolver types = new MemoryTypeSolver();
        ParserConfiguration configuration = new ParserConfiguration()
                .setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_21)
                .setSymbolResolver(
                        new JavaSymbolSolver(new CombinedTypeSolver(new ReflectionTypeSolver(false), types)));
        configuration.setProcessJml(true);
        for (String unit : library) {
            parse(unit, configuration, types);
        }
        return parse(program, configuration, types);
    }

    private static CompilationUnit parse(String program, ParserConfiguration configuration, MemoryTypeSolver types) {
        ParseResult<CompilationUnit> result = new JavaParser(configuration).parse(program);
        assertTrue(result.isSuccessful(), () -> result.getProblems().toString());
        CompilationUnit unit = result.getResult().get();
        for (TypeDeclaration<?> type : unit.findAll(TypeDeclaration.class)) {
            type.getFullyQualifiedName().ifPresent(name -> types.addDeclaration(name, type.resolve()));
        }
        return unit;
    }
}
