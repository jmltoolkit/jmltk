/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.symbolsolver.resolution;

import com.github.javaparser.JavaParser;
import com.github.javaparser.ParseResult;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.expr.MethodCallExpr;
import com.github.javaparser.ast.expr.NameExpr;
import com.github.javaparser.resolution.UnsolvedSymbolException;
import com.github.javaparser.resolution.declarations.ResolvedValueDeclaration;
import com.github.javaparser.symbolsolver.JavaSymbolSolver;
import com.github.javaparser.symbolsolver.resolution.typesolvers.ReflectionTypeSolver;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests that a simple name denotes a declaration only in the scope of this declaration (JLS 6.3). Every test solves the
 * names {@code x} of a method body. The enclosing class declares a field {@code x} of type {@code int[]}, and every
 * other declaration of {@code x} in a test has another type. The type of a name therefore identifies its declaration.
 */
class ScopeOfDeclarationTest {

    /** The scope of a variable of the ForInit part ends with the statement. */
    @Test
    void variableOfForStatement() {
        assertTypes("for (int x = 0; x < 1; x++) { use(x); } use(x);", "int", "int", "int", "int[]");
        assertTypes("for (int x = 0; x < 1; x++) { } if (b) { return; } else { use(x); }", "int", "int", "int[]");
    }

    /** The scope of the variable of an enhanced for statement is the contained statement, not the Expression. */
    @Test
    void variableOfEnhancedForStatement() {
        assertTypes("for (int x : x) { use(x); } use(x);", "int[]", "int", "int[]");
    }

    /** The scope of a resource is the rest of the resource specification and the try block. */
    @Test
    void resource() {
        assertTypes(
                "try (Reader r = open(x); Reader x = open(r); Reader s = open(x)) { use(x); }"
                        + " catch (IOException e) { use(x); } finally { use(x); } use(x);",
                "int[]",
                "java.io.Reader",
                "java.io.Reader",
                "int[]",
                "int[]",
                "int[]");
    }

    /** The scope of an exception parameter is the block of the catch clause. */
    @Test
    void exceptionParameter() {
        assertTypes(
                "try { use(x); } catch (RuntimeException x) { use(x); } finally { use(x); } use(x);",
                "int[]",
                "java.lang.RuntimeException",
                "int[]",
                "int[]");
    }

    /** The scope of a variable declared in a switch block is the rest of the switch block. */
    @Test
    void variableOfSwitchBlock() {
        assertTypes(
                "switch (k) { case 0: use(x); int x = 0; use(x); break; case 1: x = 1; { use(x); } } use(x);",
                "int[]",
                "int",
                "int",
                "int",
                "int[]");
    }

    /** The scope of a variable includes its own initializer and the declarators to its right. */
    @Test
    void declaratorsOfOneDeclaration() {
        assertTypes("int y = x.length, x = (x = 1) + y, z = x;", "int[]", "int", "int");
        assertTypes("for (int y = x.length, x = 0; x < y; ) { }", "int[]", "int");
    }

    /** The scope of a field is the class body. It includes the initializer of the field. */
    @Test
    void initializerOfField() {
        assertTypes("class L { long x = (x = 1) + 1; }", "long");
    }

    /** The scope of a variable begins with its declaration, also if an equal statement precedes the declaration. */
    @Test
    void equalStatementsAroundDeclaration() {
        assertTypes("use(x); int x = 0; use(x);", "int[]", "int");
    }

    /** The scope of a variable is the rest of the block that directly contains the declaration. */
    @Test
    void variableOfBlock() {
        assertTypes("{ int x = 0; { use(x); } } use(x);", "int", "int[]");
        assertTypes("int x = 0; { while (x < 1) { x = 1; } }", "int", "int");
    }

    /** A pattern variable introduced by a statement is in scope in the following statements of the block (6.3.2.1). */
    @Test
    void patternVariableIntroducedByStatement() {
        for (String statement : new String[] {
            "use(x);",
            "for (use(x); b; ) { }",
            "for (; b; ) { use(x); }",
            "for (int i : new int[x]) { }",
            "for (int i : new int[1]) { use(x); }",
            "try (Reader r = open(x)) { } catch (IOException e) { }",
            "try { use(x); } finally { }"
        }) {
            assertTypes("if (!(o instanceof Integer x)) { return; } " + statement, "java.lang.Integer");
        }
        assertTypes("while (!(o instanceof Integer x)) { use(x); } use(x);", "int[]", "java.lang.Integer");
        assertTypes("for (; !(o instanceof Integer x); ) { use(x); } use(x);", "int[]", "java.lang.Integer");
        assertTypes("do { use(x); } while (!(o instanceof Integer x)); use(x);", "int[]", "java.lang.Integer");
    }

    /** A loop with a break does not introduce a pattern variable, even if a finally clause keeps the break from exiting. */
    @Test
    void patternVariableOfLoopWithBreak() {
        assertTypes("while (!(o instanceof Integer x)) { break; } use(x);", "int[]");
        assertTypes("while (!(o instanceof Integer x)) { try { break; } finally { return; } } use(x);", "int[]");
        assertTypes("while (!(o instanceof Integer x)) { while (true) { break; } break; } use(x);", "int[]");
        assertTypes("while (!(o instanceof Integer x)) { while (b) { break; } } use(x);", "java.lang.Integer");
    }

    /** A labeled statement introduces the pattern variables of its statement if no break leaves it (6.3.2.7). */
    @Test
    void patternVariableIntroducedByLabeledStatement() {
        assertTypes("l: if (!(o instanceof Integer x)) { return; } use(x);", "java.lang.Integer");
        assertTypes("l: if (!(o instanceof Integer x)) { if (b) { break l; } return; } use(x);", "int[]");
    }

    /** An if statement introduces a pattern variable if its statement cannot complete normally (6.3.2.2, 14.22). */
    @Test
    void patternVariableAndNormalCompletion() {
        for (String statement : new String[] {
            "while (true) { }",
            "while ((true)) { }",
            "for (;;) { }",
            "for (; true; ) { }",
            "while (1 < 2) { }",
            "final boolean t = !false; for (; t; ) { }",
            "do { } while (Integer.MAX_VALUE > 0);",
            "do { } while (true);",
            "do { return; } while (b);",
            "while (true) { Runnable r = () -> { while (b) { break; } }; }",
            "switch (c) { case E e -> { return; } }",
            "while (true) { try { break; } finally { return; } }",
            "while (true) { try { use(o); } catch (RuntimeException e) { break; } finally { return; } }",
            "l: { try { try { break l; } finally { use(o); } } finally { return; } }",
            "do { try { continue; } finally { return; } } while (b);"
        }) {
            assertTypes("if (!(o instanceof Integer x)) { " + statement + " } use(x);", "java.lang.Integer");
        }
        assertTypes(
                "if (!(o instanceof Integer x)) { switch (c) { case null -> { return; } case x -> { return; } } } use(x);",
                "Test.E",
                "java.lang.Integer");
        for (String statement : new String[] {
            "while (true) { if (b) { break; } }",
            "l: while (true) { while (true) { break l; } }",
            "while (k < 2) { }",
            "final boolean t = b; for (; t; ) { }",
            "do { } while (1 > 2);",
            "do { continue; } while (b);",
            "do { if (b) { continue; } return; } while (b);",
            "switch (k) { case 0 -> { return; } }",
            "while (true) { try { break; } finally { use(o); } }",
            "while (true) { try { use(o); } finally { break; } }",
            "try { while (true) { break; } } finally { use(o); }"
        }) {
            assertTypes("if (!(o instanceof Integer x)) { " + statement + " } use(x);", "int[]");
        }
    }

    /**
     * A name is not resolved if it denotes a pattern variable or a field, depending on a value or a selector type that
     * is not known.
     */
    @Test
    void patternVariableAndUnknownCondition() {
        String body = "class L { static final int T; } if (!(o instanceof Integer x)) { %s } use(x);";
        for (String statement : new String[] {
            "while (L.T > 0) { }",
            "for (; unknown; ) { }",
            "do { } while (Unknown.T);",
            "while ((Unknown) 3 == (Unknown) 4) { }",
            "do { continue; } while (L.T > 0);",
            "if (b) { while (L.T > 0) { } } else { return; }",
            "try { while (L.T > 0) { } } catch (RuntimeException e) { return; }",
            "l: while (L.T > 0) { }",
            "switch (Unknown.T) { case 0 -> { return; } }"
        }) {
            NameExpr name = names(body.formatted(statement)).get(0);
            assertThrows(UnsolvedSymbolException.class, name::resolve);
            assertThrows(UnsolvedSymbolException.class, name::calculateResolvedType);
            assertTypes(body.replace("Integer x", "Integer y").formatted(statement), "int[]");
        }
        for (String statement : new String[] {
            "while (L.T > 0) { break; }",
            "for (; unknown; ) { break; }",
            "while (L.T > k) { }",
            "do { } while (Unknown.T && b);",
            "while ((Unknown) 3 == o) { }",
            "if (b) { while (L.T > 0) { } }",
            "while (L.T > 0) { } use(o);"
        }) {
            assertTypes(body.formatted(statement), "int[]");
        }
        for (String statement : new String[] {
            "do { return; } while (L.T > 0);",
            "while (L.T > 0) { } return;",
            "if (b) { while (L.T > 0) { } return; } else { return; }",
            "switch (Unknown.T) { default: return; }"
        }) {
            assertTypes(body.formatted(statement), "java.lang.Integer");
        }
    }

    /** A value that is not known concerns only the pattern variables of the if statement that contains it. */
    @Test
    void unknownConditionOfOtherIfStatement() {
        String other = "if (!(o instanceof String y)) { while (Unknown.T) { } }";
        assertTypes(other + " if (!(o instanceof Integer x)) { return; } use(x);", "java.lang.Integer");
        assertTypes("if (!(o instanceof Integer x)) { return; } " + other + " use(x);", "java.lang.Integer");
        assertTypes(other + " use(x);", "int[]");
    }

    /** The value of a condition is computed once, also if it depends on names that other statements could introduce. */
    @Test
    void manyLoopsWithNamesInCondition() {
        String[] expected = new String[31];
        Arrays.fill(expected, "int[]");
        String body = IntStream.range(1, expected.length)
                .mapToObj(i -> "if (!(o instanceof Integer x" + i + ")) { while (x.length > 0) { } } ")
                .collect(Collectors.joining("", "", "use(x);"));
        assertTimeoutPreemptively(Duration.ofSeconds(20), () -> assertTypes(body, expected));
        assertTimeoutPreemptively(
                Duration.ofSeconds(20), () -> assertTypes(body.replace("x.length > 0", "Unknown.T"), "int[]"));
    }

    /** The number of statements in front of a name does not limit the lookup. */
    @Test
    void manyStatementsInFrontOfName() {
        String statements = IntStream.range(0, 1000)
                .mapToObj(i -> "if (!(o instanceof Integer y" + i + ")) { while (T) { } } ")
                .collect(Collectors.joining());
        assertTypes("final boolean T = 1 < 2; " + statements + "use(x);", "int[]");
    }

    /**
     * A pattern variable introduced by a statement of a switch labeled statement group is in scope in the following
     * statements of the group (6.3.2.6).
     */
    @Test
    void patternVariableIntroducedInSwitchBlock() {
        assertTypes(
                "switch (k) { case 0: if (!(o instanceof Integer x)) { break; } use(x); break; default: use(x); }",
                "java.lang.Integer",
                "int[]");
    }

    /** A pattern variable is not in scope in the left operand of its instanceof expression (6.3.1). */
    @Test
    void leftOperandOfInstanceof() {
        assertTypes("if ((Object) x instanceof Integer x) { use(x); }", "int[]", "java.lang.Integer");
    }

    /** The simple name of an enum constant denotes the constant in a case label, not in the statements (14.11.1). */
    @Test
    void enumConstantInCaseLabel() {
        assertTypes("switch (c) { case x: use(x); }", "Test.E", "int[]");
    }

    /** The scope of a variable of a case pattern is the guard and the statements, not the pattern itself (6.3.3). */
    @Test
    void variableOfCasePattern() {
        assertTypes(
                "class L { static final String x = \"\"; void m(Object o) { switch (o) {"
                        + " case @Deprecated(since = x) Integer x when x > 0: use(x); break; default: use(x); } } }",
                "java.lang.String",
                "java.lang.Integer",
                "java.lang.Integer",
                "java.lang.String");
    }

    /** A pattern variable that the guard introduces when true is in scope in the statements of the entry (6.3.3). */
    @Test
    void variableOfGuard() {
        assertTypes(
                "switch (o) { case E e when k > 0 && (Object) e instanceof Comparable<?> x -> use(x);"
                        + " default -> use(x); }",
                "java.lang.Comparable<?>",
                "int[]");
    }

    /** The scope of a parameter of a lambda expression is the lambda body. With var the type is inferred (15.27.1). */
    @Test
    void parameterOfLambdaExpression() {
        for (String parameter : Arrays.asList("x", "(var x)", "(String x)")) {
            assertTypes(
                    "java.util.function.Function<String, Object> f = " + parameter + " -> x; use(x);",
                    "java.lang.String",
                    "int[]");
        }
        assertTypes("java.util.Optional.of(\"\").map((var x) -> x);", "java.lang.String");
    }

    /** The scope of a member of an anonymous class is the class body, not the arguments of the creation. */
    @Test
    void memberOfAnonymousClass() {
        assertTypes("use(new Thread(\"\" + x) { long x; void m() { use(x); } });", "int[]", "long");
        assertTypes("self(x).new Inner(x) { long x; void m() { use(x); } };", "int[]", "int[]", "long");
        assertEquals(
                Arrays.asList("java.io.Reader", "java.lang.String"),
                parse("new Thread(\"\" + open(o)) { String open(Object o) { return open(o); } };", true)
                        .findAll(MethodCallExpr.class)
                        .stream()
                        .map(call -> call.resolve().getReturnType().describe())
                        .collect(Collectors.toList()));
    }

    /** The scope of a member of the class body of an enum constant is this class body, not the arguments. */
    @Test
    void memberOfEnumConstant() {
        assertTypes(
                "class L { static final String x = \"\"; enum M {"
                        + " A(x) { long x; void m() { use(x); } }, B(x) { void m() { use(x); } }; M(Object o) { } } }",
                "java.lang.String",
                "long",
                "java.lang.String",
                "java.lang.String");
    }

    /** The scope of a member is the class body, the scope of a parameter is the method body. */
    @Test
    void annotationInFrontOfBody() {
        for (String declaration : new String[] {
            "@Deprecated(since = x) class M { long x; }",
            "@Deprecated(since = x) void m(long x) { }",
            "void m(@Deprecated(since = x) long x) { }",
            "void m(long x, @Deprecated(since = x) long y) { }",
            "class M<@A(x) T> { long x; }",
            "Object o = new @A(x) Object() { long x; };"
        }) {
            assertTypes("class L { static final String x = \"\"; " + declaration + " }", "java.lang.String");
        }
    }

    /** The scope of a member of a record class includes the header of the record declaration. */
    @Test
    void memberOfRecordClass() {
        assertTypes(
                "class L { static final int x = 1; @interface M { long value(); }"
                        + " record R(@M(x) int y) { static final long x = 1; } }",
                "long");
    }

    /** A local class and an anonymous class inherit the fields of their supertypes that are not private (8.2). */
    @Test
    void inheritedField() {
        assertTypes("class A { long x; } class L extends A { void m() { use(x); } }", "long");
        assertTypes("interface I { long x = 1; } class L implements I { void m() { use(x); } }", "long");
        assertTypes("interface I { long x = 1; } record R() implements I { long m() { return x; } }", "long");
        assertTypes("class A { long x; } new A() { void m() { use(x); } };", "long");
        assertTypes("class A { private long x; } class L extends A { void m() { use(x); } }", "int[]");
        assertTypes("class A { private long x; } new A() { void m() { use(x); } };", "int[]");
        assertTypes(
                "class A { long x; } class B extends A { private int x; } new B() { void m() { use(x); } };", "int[]");
    }

    /** An anonymous class inherits the member types of all its supertypes (8.5), here {@code Map.Entry}. */
    @Test
    void inheritedMemberType() {
        assertTypes(
                "new java.util.concurrent.ConcurrentSkipListMap<Long, Long>() { void m(Entry<Long, Long> x) { use(x); } };",
                "java.util.Map.Entry<java.lang.Long, java.lang.Long>");
    }

    /** The parameters of a compact constructor are declared implicitly (8.10.4.2). */
    @Test
    void parameterOfCompactConstructor() {
        List<NameExpr> names = names("record R(long x) { R { x = x + 1; } long m() { return x; } }");
        assertEquals(
                Arrays.asList(true, true, false),
                names.stream().map(name -> name.resolve().isParameter()).collect(Collectors.toList()));
    }

    /** The scope of a loop variable includes the loop specification (JML reference manual, 11.10). */
    @Test
    void loopSpecification() {
        assertTypes(
                "/*@ loop_invariant x >= 0; decreases 1 - x; */ for (int x = 0; b; ) { } use(x);",
                "int",
                "int",
                "int[]");
        assertTypes("//@ loop_invariant x >= 0;\n for (int x : new int[1]) { } use(x);", "int", "int[]");
    }

    /** The scope of a name declared in a contract begins with its clause (JML reference manual, 8.6.7). */
    @Test
    void forallClause() {
        assertTypes(
                "class L { /*@ requires x != null; forall long x; ensures x > 0; */ void m() { } }", "int[]", "long");
    }

    /** The JML markers begin and end do not introduce a local scope (JML reference manual, 11.12). */
    @Test
    void statementsBetweenBeginAndEnd() {
        assertTypes("//@ refining ensures true;\n//@ begin\n int x = 0; use(x);\n//@ end\n use(x);", "int", "int");
        assertTypes(
                "//@ refining ensures true;\n//@ begin\n if (!(o instanceof Integer x)) { return; } use(x);\n//@ end\n"
                        + " use(x);",
                "java.lang.Integer",
                "java.lang.Integer");
        assertTypes(
                "//@ refining ensures true;\n//@ begin\n use(o); class L { long x; } new L() { void m() { use(x); } };\n//@ end\n",
                "long");
        assertTypes(
                "if (!(o instanceof Integer x)) {\n//@ refining ensures true;\n//@ begin\n return;\n//@ end\n } use(x);",
                "java.lang.Integer");
    }

    /** A JML annotation behind a statement does not change the names of the Java program. */
    @Test
    void annotationBehindReturn() {
        String body = "if (!(o instanceof Integer x)) { return;\n//@ unreachable;\n } use(x);";
        assertTypes(body, "java.lang.Integer");
        NameExpr name = names(parse(body, false)).get(0);
        assertEquals(
                "java.lang.Integer",
                ((ResolvedValueDeclaration) name.resolve()).getType().describe());
    }

    /** The scope of a variable declared in a let expression ends with the let expression. */
    @Test
    void letExpression() {
        assertTypes("//@ assert (\\let int x = 1; x > 0) && x != null;\n", "int", "int[]");
    }

    /** The scope of a ghost variable declared in a block is the rest of the block. */
    @Test
    void ghostVariable() {
        assertTypes(
                "//@ assert x != null;\n //@ ghost int x = 0;\n //@ assert x == 0;\n { //@ assert x == 0;\n }",
                "int[]",
                "int",
                "int");
    }

    /**
     * Solves the names {@code x} of a method body and compares the types of their declarations.
     *
     * @param body the statements of the method
     * @param expected the types of the declarations in the order of the names in the source
     */
    private static void assertTypes(String body, String... expected) {
        List<NameExpr> names = names(body);
        assertEquals(
                Arrays.asList(expected),
                names.stream()
                        .map(name -> ((ResolvedValueDeclaration) name.resolve())
                                .getType()
                                .describe())
                        .collect(Collectors.toList()),
                body);
        assertEquals(
                Arrays.asList(expected),
                names.stream()
                        .map(name -> name.calculateResolvedType().describe())
                        .collect(Collectors.toList()),
                body);
    }

    /** Returns the names {@code x} of a method body in the order of the source. */
    private static List<NameExpr> names(String body) {
        return names(parse(body, true));
    }

    private static List<NameExpr> names(CompilationUnit unit) {
        return unit.findAll(NameExpr.class).stream()
                .filter(name -> name.getNameAsString().equals("x"))
                .sorted(Comparator.comparing(name -> name.getBegin().get()))
                .collect(Collectors.toList());
    }

    private static CompilationUnit parse(String body, boolean processJml) {
        ParserConfiguration configuration = new ParserConfiguration()
                .setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_21)
                .setSymbolResolver(new JavaSymbolSolver(new ReflectionTypeSolver()));
        configuration.setProcessJml(processJml);
        ParseResult<CompilationUnit> result = new JavaParser(configuration)
                .parse("import java.io.*;\n"
                        + "class Test {\n"
                        + "  enum E { x }\n"
                        + "  @java.lang.annotation.Target({java.lang.annotation.ElementType.TYPE_USE}) @interface A { String value(); }\n"
                        + "  class Inner { Inner(Object o) { } }\n"
                        + "  int[] x;\n"
                        + "  void use(Object o) { }\n"
                        + "  Test self(Object o) { return this; }\n"
                        + "  Reader open(Object o) { return null; }\n"
                        + "  void method(Object o, E c, int k, boolean b) {\n" + body + "\n}\n"
                        + "}");
        assertTrue(result.isSuccessful(), () -> result.getProblems().toString());
        return result.getResult().get();
    }
}
