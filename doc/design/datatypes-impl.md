# JML Algebraic Data Types Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add spec-only algebraic data types (`\datatype`, constructors, selectors, functions, `\match`) to JMLtk and carry them through parsing, printing, validation, and VCG/SMT generation.

**Architecture:** New AST nodes under `ast/jml/{body,expr}` and new grammar rules in `java.jj`; a JML-only `JmlDatatypeIndex`/`JmlDatatypeValidator` resolves and checks declarations without touching the Java symbol solver; the VCG emits `declare-datatypes`, constructor/selector/function terms, quantified function axioms, and lowers `\match` to nested `ite`.

**Tech Stack:** Java 21, JavaCC (`java.jj`), Kotlin 2.x (VCG), JUnit 5, AssertJ/Google Truth, SMT-LIB via `SmtQuery`, Z3 for solver tests.

**Spec:** `doc/design/datatypes.md`

## Global Constraints

- Use the Gradle wrapper only: `./gradlew`.
- Never hand-edit generated output (visitors, metamodel, pretty printer, `JavaToken` kinds). Change sources and run `./scripts/run-generators.sh`; commit the regenerated diff.
- New Java files need the license header from `gradle/header`.
- Every new lexer token must be classified in `com.github.javaparser.TokenTypes#getCategory`.
- JML processing only runs with `ParserConfiguration#setProcessJml(true)`.
- Spotless (palantir-java-format, ktlint) and Checkstyle must pass: `./gradlew spotlessCheck checkstyleMain`.
- No changes to `javaparser-symbol-solver-core`; ADT types are spec-only like `JmlLogicType`.

## Review Focus

- A `\match` whose scrutinee is a nullary constructor and whose other arms use binders: the tester term must be `((_ is Ctor) x)` and binders must read through selectors.
- A datatype in a standalone `/*@ … @*/` block before a type: it must attach to the following type and be visible to that type's contracts.
- A recursive expression-body function: it must use `declare-fun` + a quantified axiom, never `define-fun`.
- A `\match` missing one constructor without a wildcard: validation must report it instead of emitting an under-specified term.
- An ADT name equal to a Java class name in the same file: SMT mangling (`jml_dt_…`) must keep the sorts distinct.

---

### Task 1: Declaration AST nodes and tokens

**Files:**
- Create: `javaparser-core/src/main/java/com/github/javaparser/ast/jml/body/JmlDatatypeDeclaration.java`
- Create: `javaparser-core/src/main/java/com/github/javaparser/ast/jml/body/JmlDatatypeConstructor.java`
- Create: `javaparser-core/src/main/java/com/github/javaparser/ast/jml/body/JmlDatatypeFunction.java`
- Create: `javaparser-core/src/main/java/com/github/javaparser/ast/jml/body/JmlDatatypeFunctionClause.java`
- Modify: `javaparser-core/src/main/javacc/java.jj` (three token rules)
- Modify: `javaparser-core/src/main/java/com/github/javaparser/TokenTypes.java`
- Modify: `javaparser-core-metamodel-generator/src/main/java/com/github/javaparser/generator/metamodel/MetaModelGenerator.java`
- Test: `jmlparser-jml-tests/src/test/java/com/github/jml/parser/JmlDatatypeAstTest.java`

**Interfaces:**
- Produces: `JmlDatatypeDeclaration(SimpleName name, NodeList<TypeParameter> typeParameters, NodeList<JmlDatatypeConstructor> constructors, NodeList<JmlDatatypeFunction> functions)`; getters `getName()`, `getTypeParameters()`, `getConstructors()`, `getFunctions()`.
- Produces: `JmlDatatypeConstructor(SimpleName name, NodeList<Parameter> parameters)`.
- Produces: `JmlDatatypeFunction(Type type, SimpleName name, NodeList<Parameter> parameters, Expression body, NodeList<JmlDatatypeFunctionClause> clauses)`; `getBody()` is `Optional<Expression>`.
- Produces: `JmlDatatypeFunctionClause(NodeList<JmlPattern> patterns, Expression body)`.

- [ ] **Step 1: Write the failing AST test**

```java
package com.github.jml.parser;

import com.github.javaparser.ast.NodeList;
import com.github.javaparser.ast.jml.body.*;
import com.github.javaparser.ast.expr.SimpleName;
import com.github.javaparser.ast.type.PrimitiveType;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class JmlDatatypeAstTest {
    @Test
    void declarationExposesItsParts() {
        var nil = new JmlDatatypeConstructor(new SimpleName("nil"), new NodeList<>());
        var length = new JmlDatatypeFunction(
                new PrimitiveType(PrimitiveType.Primitive.INT), new SimpleName("length"),
                new NodeList<>(), null, new NodeList<>());
        var dt = new JmlDatatypeDeclaration(
                new SimpleName("List"), new NodeList<>(),
                new NodeList<>(nil), new NodeList<>(length));
        assertEquals("List", dt.getNameAsString());
        assertEquals(1, dt.getConstructors().size());
        assertEquals(1, dt.getFunctions().size());
        assertFalse(length.getBody().isPresent());
    }
}
```

- [ ] **Step 2: Run the test to verify it fails**

Run: `./gradlew :jmlparser-jml-tests:test --tests "com.github.jml.parser.JmlDatatypeAstTest"`
Expected: compilation failure because the four classes do not exist.

- [ ] **Step 3: Add the four AST classes**

Follow `JmlProofArg`/`JmlLemmaDeclaration`: `@AllFieldsConstructor`, the `@Generated` main constructor with `customInitialization()`, `accept`, generated property accessors, `replace`, `clone`, `getMetaModel`, and the `is/as/to/if` methods. `JmlDatatypeDeclaration` extends `JmlClassLevelDeclaration<JmlDatatypeDeclaration>`; the other three extend `Node`. Mark the optional `body` field `@OptionalProperty`.

- [ ] **Step 4: Add tokens and metamodel registration**

In `java.jj` add `| <DATATYPE: "\\datatype">`, `| <MATCH: "\\match">`, `| <FAT_ARROW: "=>">` to the token section. In `TokenTypes#getCategory`, classify `DATATYPE` and `MATCH` as `KEYWORD` and `FAT_ARROW` as `SEPARATOR`. Add the four classes to `ALL_NODE_CLASSES` after the existing `Jml*` body declarations.

- [ ] **Step 5: Regenerate and run**

Run: `./gradlew :jmlparser-core-metamodel-generator:run :jmlparser-core-generators:run && ./gradlew spotlessApply`
Then: `./gradlew :jmlparser-jml-tests:test --tests "com.github.jml.parser.JmlDatatypeAstTest"`
Expected: PASS; the regenerated visitor/metamodel files are part of the commit. Do not run
`./scripts/run-generators.sh` until the generated files are committed — its final
`git diff --exit-code` is meant for a clean tree.

- [ ] **Step 6: Commit**

```bash
git add javaparser-core javaparser-core-metamodel-generator jmlparser-jml-tests
git commit -m "feat(core): add JML datatype declaration AST nodes"
```

---

### Task 2: Match and pattern AST nodes, `\match` grammar, printing

**Files:**
- Create: `javaparser-core/src/main/java/com/github/javaparser/ast/jml/expr/JmlMatchExpr.java`
- Create: `javaparser-core/src/main/java/com/github/javaparser/ast/jml/expr/JmlMatchArm.java`
- Create: `javaparser-core/src/main/java/com/github/javaparser/ast/jml/expr/JmlPattern.java`
- Create: `javaparser-core/src/main/java/com/github/javaparser/ast/jml/expr/JmlConstructorPattern.java`
- Create: `javaparser-core/src/main/java/com/github/javaparser/ast/jml/expr/JmlVariablePattern.java`
- Create: `javaparser-core/src/main/java/com/github/javaparser/ast/jml/expr/JmlWildcardPattern.java`
- Modify: `javaparser-core/src/main/javacc/java.jj` (`JmlPrimaryPrefix`, new `JmlMatchArm`/`JmlPattern` rules)
- Modify: `javaparser-core/src/main/java/com/github/javaparser/printer/ConcreteSyntaxModel.java`
- Modify: `javaparser-core-metamodel-generator/src/main/java/com/github/javaparser/generator/metamodel/MetaModelGenerator.java`
- Test: `jmlparser-jml-tests/src/test/java/com/github/jml/parser/JmlMatchParseTest.java`

**Interfaces:**
- Consumes: tokens `MATCH`, `FAT_ARROW`, `UNNAMED_PLACEHOLDER`.
- Produces: `JmlMatchExpr(Expression selector, NodeList<JmlMatchArm> arms)`; `JmlMatchArm(JmlPattern pattern, Expression body)`.
- Produces: `JmlConstructorPattern(SimpleName name, NodeList<JmlPattern> arguments)`, `JmlVariablePattern(SimpleName name)`, `JmlWildcardPattern()`.

- [ ] **Step 1: Write the failing parse/print test**

```java
package com.github.jml.parser;

import com.github.javaparser.StaticJavaParser;
import com.github.javaparser.ast.jml.expr.*;
import com.github.javaparser.printer.ConcreteSyntaxModel;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class JmlMatchParseTest {
    @Test
    void parsesConstructorsBindersAndWildcard() {
        String src = "\\match xs { case nil() => 0; case cons(h, _) => 1 + length(h); }";
        var expr = StaticJavaParser.parseJmlExpression(src);
        assertInstanceOf(JmlMatchExpr.class, expr);
        var m = expr.asJmlMatchExpr();
        assertEquals(2, m.getArms().size());
        assertEquals("nil", m.getArms().get(0).getPattern().asJmlConstructorPattern().getNameAsString());
        assertTrue(m.getArms().get(1).getPattern().asJmlConstructorPattern()
                .getArguments().get(1).isJmlWildcardPattern());
        assertEquals(src, ConcreteSyntaxModel.genericPrettyPrint(m));
    }
}
```

- [ ] **Step 2: Run the test to verify it fails**

Run: `./gradlew :jmlparser-jml-tests:test --tests "com.github.jml.parser.JmlMatchParseTest"`
Expected: compilation failure (missing classes) or parse failure at `<MATCH>`.

- [ ] **Step 3: Add the six AST classes**

`JmlMatchExpr` extends `JmlExpression`; the rest extend `Node`. Add all six to `ALL_NODE_CLASSES`. Register the generated metamodel/visitor output with `./scripts/run-generators.sh` after the grammar compiles.

- [ ] **Step 4: Add the grammar rules**

In `JmlPrimaryPrefix` add:

```
| <MATCH> {begin=token();}
  expr=Expression()
  "{" (arm=JmlMatchArm() {arms.add(arm);})* "}"
  { ret = new JmlMatchExpr(range(begin, token()), expr, arms); }
```

Add:

```
JmlMatchArm JmlMatchArm():
{ JmlPattern p; Expression body; }
{ <CASE> p=JmlPattern() <FAT_ARROW> body=Expression() ";" { return new JmlMatchArm(range(p, body), p, body); } }

JmlPattern JmlPattern():
{ SimpleName name; NodeList<JmlPattern> args = new NodeList<>(); }
{
  <UNNAMED_PLACEHOLDER> { return new JmlWildcardPattern(tokenRange()); }
| LOOKAHEAD(SimpleName() "(") name=SimpleName() "(" [ args=JmlPatternList() ] ")"
  { return new JmlConstructorPattern(range(name, token()), name, args); }
| name=SimpleName() { return new JmlVariablePattern(range(name, name), name); }
}
```

- [ ] **Step 5: Add CSM printing**

Add `ConcreteSyntaxModel` entries that print `\match <selector> { case <pattern> => <body>; … }`. For patterns print `_`, `name(...)`, or `name` as parsed.

- [ ] **Step 6: Run the test and the token test**

Run: `./gradlew :jmlparser-jml-tests:test --tests "com.github.jml.parser.JmlMatchParseTest" :jmlparser-core-testing:test --tests "*TokenTypesTest"`
Expected: PASS.

- [ ] **Step 7: Commit**

```bash
git add javaparser-core javaparser-core-metamodel-generator jmlparser-jml-tests
git commit -m "feat(core): parse JML match expressions and patterns"
```

---

### Task 3: `\datatype` declaration grammar, pretty printing, round-trip

**Files:**
- Modify: `javaparser-core/src/main/javacc/java.jj` (`JmlClassLevelInner`, new declaration rules)
- Modify: `javaparser-core/src/main/java/com/github/javaparser/printer/ConcreteSyntaxModel.java`
- Modify: `javaparser-core/src/main/java/com/github/javaparser/printer/DefaultPrettyPrinterVisitor.java`
- Test: `jmlparser-jml-tests/src/test/java/com/github/jml/parser/JmlDatatypeParseTest.java`

**Interfaces:**
- Consumes: the four declaration classes and the `\match` grammar from Tasks 1–2.
- Produces: `JmlClassLevelInner` returns a `JmlDatatypeDeclaration` for `\datatype`.

- [ ] **Step 1: Write the failing parse test**

```java
package com.github.jml.parser;

import com.github.javaparser.JavaParser;
import com.github.javaparser.ast.jml.body.JmlDatatypeDeclaration;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class JmlDatatypeParseTest {
    private static final String SRC = """
        \\datatype List<A> {
          nil();
          cons(A head, List<A> tail);
          int length(List<A> xs) =
            \\match xs {
              case nil()      => 0;
              case cons(h, t) => 1 + length(t);
            };
          List<A> append(List<A> xs, List<A> ys);
          append(nil(), ys)       = ys;
          append(cons(h, t), ys) = cons(h, append(t, ys));
        };
        """;

    @Test
    void parsesConstructorsFunctionsAndEquations() {
        var r = new JavaParser().parseJmlClassLevel(SRC);
        assertTrue(r.isSuccessful(), r.getProblems().toString());
        var dt = (JmlDatatypeDeclaration) r.getResult().get().getChildren().get(0);
        assertEquals(2, dt.getConstructors().size());
        assertEquals(2, dt.getFunctions().size());
        assertEquals(2, dt.getFunctions().get(1).getClauses().size());
        assertEquals(SRC.strip(), dt.toString().strip());
    }
}
```

- [ ] **Step 2: Run the test to verify it fails**

Run: `./gradlew :jmlparser-jml-tests:test --tests "com.github.jml.parser.JmlDatatypeParseTest" --tests "*"` (or the single test)
Expected: parse failure at `\datatype`.

- [ ] **Step 3: Add the grammar**

Add `LOOKAHEAD(1) element = JmlDatatypeDeclaration(modifiers)` to `JmlClassLevelInner` and implement:

```
JmlDatatypeDeclaration(ModifierHolder modifiers):
  <DATATYPE> name=SimpleName() [ typeParameters=TypeParameters() ] "{"
  ( LOOKAHEAD(SimpleName() "(") c=JmlDatatypeConstructor() {ctors.add(c);} )*
  ( f=JmlDatatypeFunction() {funcs.add(f);} )*
  "}" ";"
```

The constructor lookahead is exactly `SimpleName() "("`: a typed function starts
with a type followed by a name, not by `(`, so it fails the lookahead. `JmlDatatypeConstructor`
parses `name "(" [ParameterList] ")" ";"`. `JmlDatatypeFunction` parses
`Type name "(" [ParameterList] ")" [ "=" Expression() ] ";"` followed by
`( LOOKAHEAD(EquationStart()) clause )*`. `EquationStart()` is the syntactic lookahead
`SimpleName() "(" (JmlPattern() ("," JmlPattern())*)? ")" "="`. Constructors must precede
functions so this choice stays LL(k). Add a `JmlPatternList()` helper.

- [ ] **Step 4: Add CSM and pretty-printer output**

Print the canonical multi-line form from the spec: `\datatype Name<T> {`, one constructor per line, then functions and their equations, then `};`. Add `DefaultPrettyPrinterVisitor.visit(JmlDatatypeDeclaration)` delegating to the CSM sequence so the output matches `toString()`.

- [ ] **Step 5: Run the test**

Run: `./gradlew :jmlparser-jml-tests:test --tests "com.github.jml.parser.JmlDatatypeParseTest"`
Expected: PASS.

- [ ] **Step 6: Commit**

```bash
git add javaparser-core jmlparser-jml-tests
git commit -m "feat(core): parse JML datatype declarations and equations"
```

---

### Task 4: Standalone `/*@ … @*/` blocks

**Files:**
- Modify: `javaparser-core/src/main/javacc/java.jj` (`JmlTypeLevelStart`)
- Modify: `javaparser-core/src/main/java/com/github/javaparser/jml/JmlProcessor.java:217-245`
- Test: `jmlparser-jml-tests/src/test/java/com/github/jml/parser/JmlDatatypePlacementTest.java`

**Interfaces:**
- Consumes: `JmlDatatypeDeclaration` from Task 3.
- Produces: standalone datatypes become members of the following `TypeDeclaration`; a block with no following type reports a `Problem`.

- [ ] **Step 1: Write the failing placement test**

```java
package com.github.jml.parser;

import com.github.javaparser.JavaParser;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.ast.jml.body.JmlDatatypeDeclaration;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class JmlDatatypePlacementTest {
    private JavaParser parser() {
        return new JavaParser(new ParserConfiguration().setProcessJml(true));
    }

    @Test
    void attachesToFollowingType() {
        String src = """
            /*@ \\datatype List { nil(); cons(int head, List tail); }; @*/
            class Foo { /*@ ensures true; @*/ void m() {} }
            """;
        var cu = parser().parse(src).getResult().orElseThrow();
        var foo = cu.getType(0);
        assertTrue(foo.getMembers().stream().anyMatch(JmlDatatypeDeclaration.class::isInstance));
    }

    @Test
    void reportsBlockWithoutFollowingType() {
        String src = "/*@ \\datatype List { nil(); }; @*/";
        var r = parser().parse(src);
        assertTrue(r.getProblems().stream().anyMatch(p -> p.getMessage().contains("datatype")));
    }
}
```

- [ ] **Step 2: Run the test to verify it fails**

Run: `./gradlew :jmlparser-jml-tests:test --tests "com.github.jml.parser.JmlDatatypePlacementTest"`
Expected: FAIL; the standalone block is not accepted or is reported as unsupported.

- [ ] **Step 3: Extend `JmlTypeLevelStart`**

Allow the sequence `[imports] (modifiers [ \datatype declaration ])* <EOF>` and return the datatype nodes in the `ArbitraryNodeContainer`.

- [ ] **Step 4: Attach in `JmlProcessor`**

In `visit(JmlDocType)`, handle `child instanceof JmlDatatypeDeclaration`: if `next != null`, add it to `next.getMembers()`; otherwise `reporter.report(child, "JML datatype requires a following type declaration.")`.

- [ ] **Step 5: Run the test**

Run: `./gradlew :jmlparser-jml-tests:test --tests "com.github.jml.parser.JmlDatatypePlacementTest"`
Expected: PASS.

- [ ] **Step 6: Commit**

```bash
git add javaparser-core jmlparser-jml-tests
git commit -m "feat(core): attach standalone JML datatypes to the following type"
```

---

### Task 5: `JmlDatatypeIndex` and `JmlDatatypeValidator`

**Files:**
- Create: `javaparser-core/src/main/java/com/github/javaparser/jml/datatype/JmlDatatypeIndex.java`
- Create: `javaparser-core/src/main/java/com/github/javaparser/jml/datatype/JmlDatatypeValidator.java`
- Modify: `javaparser-core/src/main/java/com/github/javaparser/jml/JmlProcessor.java` (`postProcess`)
- Test: `jmlparser-jml-tests/src/test/java/com/github/jml/parser/JmlDatatypeValidationTest.java`

**Interfaces:**
- Produces: `JmlDatatypeIndex.of(CompilationUnit)`, `datatype(String)`, `constructor(String)`, `function(String)`, `datatypeOfConstructor(String)`, `datatypeOfFunction(String)`, `selectorType(String constructor, String field)`, `constructorsOf(String datatype)`, `datatypeOf(Type)`.
- Produces: `JmlDatatypeValidator.validate(CompilationUnit cu, ProblemReporter reporter)`.

- [ ] **Step 1: Write the failing validation tests**

```java
package com.github.jml.parser;

import com.github.javaparser.JavaParser;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.Problem;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class JmlDatatypeValidationTest {
    private static List<Problem> problems(String src) {
        return new JavaParser(new ParserConfiguration().setProcessJml(true))
                .parse(src).getProblems();
    }

    @Test
    void rejectsNonExhaustiveMatch() {
        var ps = problems("""
            class T {
              /*@ \\datatype B { t(); f(); }; @*/
              //@ requires b != t();
              //@ ensures \\result == \\match b { case t() => 1; };
              int m(B b) { return 0; }
            }""");
        assertTrue(ps.stream().anyMatch(p -> p.getMessage().contains("exhaustive")));
    }

    @Test
    void acceptsWildcardArm() {
        var ps = problems("""
            class T {
              /*@ \\datatype B { t(); f(); }; @*/
              //@ ensures \\result == \\match b { case t() => 1; case _ => 2; };
              int m(B b) { return 0; }
            }""");
        assertTrue(ps.stream().noneMatch(p -> p.getMessage().contains("exhaustive")));
    }

    @Test
    void rejectsDuplicateConstructorAndWrongEquationName() {
        var ps = problems("""
            class T {
              /*@ \\datatype B { t(); t(); }; @*/
              /*@ \\datatype C { c(); int g(C x); h(c()) = 1; }; @*/
              void m() {}
            }""");
        assertTrue(ps.stream().anyMatch(p -> p.getMessage().contains("duplicate constructor")));
        assertTrue(ps.stream().anyMatch(p -> p.getMessage().contains("equation")));
    }
}
```

- [ ] **Step 2: Run the test to verify it fails**

Run: `./gradlew :jmlparser-jml-tests:test --tests "com.github.jml.parser.JmlDatatypeValidationTest"`
Expected: FAIL; no diagnostics are produced yet.

- [ ] **Step 3: Implement the index**

Walk `cu.findAll(JmlDatatypeDeclaration.class)`, build `LinkedHashMap` indexes, and expose the lookup methods. Treat a `Type` as a datatype type when it is a `ClassOrInterfaceType` whose outer name matches an indexed datatype.

- [ ] **Step 4: Implement the validator**

Use a visitor over datatype declarations and `\match` expressions. Report with `reporter.report(node, "…")`. Messages must contain the exact words asserted above: `duplicate constructor`, `exhaustive`, `equation`. Exhaustiveness accepts a top-level wildcard or variable-pattern arm; otherwise every constructor of the scrutinee datatype must appear.

- [ ] **Step 5: Hook validation into `JmlProcessor`**

After the loop over active key sets in `postProcess`, when `r.isPresent()` **and**
`r.get() instanceof CompilationUnit cu`, call
`JmlDatatypeValidator.validate(cu, new ProblemReporter(result.getProblems()::add))`
once. Do not run it per key set, and do not run it for the fragment entry points
(`parseJmlClassLevel` and friends) whose result is an `ArbitraryNodeContainer`.

- [ ] **Step 6: Run the tests**

Run: `./gradlew :jmlparser-jml-tests:test --tests "com.github.jml.parser.JmlDatatypeValidationTest"`
Expected: PASS.

- [ ] **Step 7: Commit**

```bash
git add javaparser-core jmlparser-jml-tests
git commit -m "feat(core): validate JML datatype declarations and matches"
```

---

### Task 6: `SmtType.Datatype` and VCG datatype declaration

**Files:**
- Modify: `tools/smt/src/main/kotlin/io/github/jmltoolkit/smt/model/SmtType.kt`
- Create: `tools/vcg/src/main/kotlin/io/github/jmltoolkit/vcg/DatatypeEncoder.kt`
- Modify: `tools/vcg/src/main/kotlin/io/github/jmltoolkit/vcg/Vcg.kt` (`verify()`, `checkSupported`)
- Test: `tools/vcg/src/test/kotlin/AdtDeclarationTest.kt`

**Interfaces:**
- Produces: `SmtType.Datatype(val name: String, val args: List<SmtType>)` printing `name` or `(name arg…)`.
- Produces: `DatatypeEncoder(index: JmlDatatypeIndex, query: SmtQuery)` with `declareAll()`, `constructorTerm(MethodCallExpr): SExpr?`, `selectorTerm(MethodCallExpr): SExpr?`, `functionTerm(MethodCallExpr): SExpr?`, `sortOf(Type): SmtType?`.
- Produces: `Vcg.setupDatatypes()` runs after `set-logic`.

- [ ] **Step 1: Write the failing VCG declaration test**

```kotlin
package io.github.jmltoolkit.vcg

import com.github.javaparser.JavaParser
import com.github.javaparser.ParserConfiguration
import com.github.javaparser.ast.body.MethodDeclaration
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AdtDeclarationTest {
    private fun query(src: String): String {
        val cu = JavaParser(ParserConfiguration().setProcessJml(true)).parse(src).result.orElseThrow()
        val md = cu.findAll(MethodDeclaration::class.java).first { it.nameAsString == "m" }
        return Vcg(VcgContext.of(md), VcgOptions()).verify().query.toString()
    }

    @Test
    fun declaresDatatypeSort() {
        val q = query("""
            class T {
              /*@ \\datatype List { nil(); cons(int head, List tail); }; @*/
              //@ ensures true;
              void m(List xs) {}
            }""".trimIndent())
        assertTrue(q.contains("(declare-datatypes"))
        assertTrue(q.contains("jml_dt_List_nil"))
        assertTrue(q.contains("jml_dt_List_cons_head"))
    }
}
```

- [ ] **Step 2: Run the test to verify it fails**

Run: `./gradlew :tools:vcg:test --tests "io.github.jmltoolkit.vcg.AdtDeclarationTest"`
Expected: FAIL; no `declare-datatypes` command is emitted.

- [ ] **Step 3: Add `SmtType.Datatype`**

Add `class Datatype(val name: String, val args: List<SmtType>) : SmtType(...)` whose `toString` is `name` when `args` is empty and `($name ${args.joinToString(" ")})` otherwise.

- [ ] **Step 4: Implement `DatatypeEncoder.declareAll()`**

Collect datatypes from the CU, emit one grouped `(declare-datatypes ((jml_dt_List arity) …) ((…)))` command using `term.command`/`term.list`/`SList`, with constructors and selectors mangled as `jml_dt_<Dt>_<ctor>` and `jml_dt_<Dt>_<ctor>_<field>`. Parametric datatypes use `(par (<params>) (<constructors>))`; declare each type parameter as an uninterpreted sort. Nullary constructors are plain symbols in N-ary form.

- [ ] **Step 5: Hook into `Vcg`**

In `verify()`, after `set-logic`, create the index from the callable's `CompilationUnit` and call `setupDatatypes()`. Add `JmlMatchExpr` and `JmlDatatypeDeclaration` to `checkSupported` so they are not rejected.

- [ ] **Step 6: Run the test**

Run: `./gradlew :tools:vcg:test --tests "io.github.jmltoolkit.vcg.AdtDeclarationTest"`
Expected: PASS.

- [ ] **Step 7: Commit**

```bash
git add tools/smt tools/vcg
git commit -m "feat(vcg): declare JML datatypes in SMT queries"
```

---

### Task 7: Constructor, selector, and function terms

**Files:**
- Modify: `tools/vcg/src/main/kotlin/io/github/jmltoolkit/vcg/DatatypeEncoder.kt`
- Modify: `tools/vcg/src/main/kotlin/io/github/jmltoolkit/vcg/ExprTranslator.kt`
- Modify: `tools/vcg/src/main/kotlin/io/github/jmltoolkit/vcg/Vcg.kt`
- Test: `tools/vcg/src/test/kotlin/AdtTermsTest.kt`

**Interfaces:**
- Consumes: `DatatypeEncoder` and `SmtType.Datatype` from Task 6.
- Produces: `ExprTranslator` constructor parameter `datatypeHandler: (MethodCallExpr) -> SExpr? = { null }`, checked before `callHandler`.
- Produces: `Vcg.handleCall` checks the encoder before Java call resolution.

- [ ] **Step 1: Write the failing term test**

```kotlin
package io.github.jmltoolkit.vcg

import com.github.javaparser.JavaParser
import com.github.javaparser.ParserConfiguration
import com.github.javaparser.ast.body.MethodDeclaration
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AdtTermsTest {
    private fun query(ensures: String): String {
        val src = """
            class T {
              /*@ \\datatype List { nil(); cons(int head, List tail); int length(List xs); }; @*/
              //@ ensures $ensures;
              void m(List xs) {}
            }""".trimIndent()
        val cu = JavaParser(ParserConfiguration().setProcessJml(true)).parse(src).result.orElseThrow()
        val md = cu.findAll(MethodDeclaration::class.java).first { it.nameAsString == "m" }
        return Vcg(VcgContext.of(md), VcgOptions()).verify().query.toString()
    }

    @Test
    fun translatesConstructorSelectorAndFunction() {
        val q = query("length(cons(1, nil())) == 1")
        assertTrue(q.contains("(jml_dt_List_length (jml_dt_List_cons 1 jml_dt_List_nil))"))
        val s = query("cons.head(cons(1, nil())) == 1")
        assertTrue(s.contains("(jml_dt_List_cons_head (jml_dt_List_cons 1 jml_dt_List_nil))"))
    }
}
```

- [ ] **Step 2: Run the test to verify it fails**

Run: `./gradlew :tools:vcg:test --tests "io.github.jmltoolkit.vcg.AdtTermsTest"`
Expected: FAIL; calls fall through to the Java call handler.

- [ ] **Step 3: Implement the encoder term methods**

`constructorTerm`: recognise a scope-less `MethodCallExpr` whose name is an indexed constructor; translate arguments and emit `(jml_dt_<Dt>_<ctor> args…)`, or the bare symbol for a nullary constructor. `selectorTerm`: recognise a call whose scope is `NameExpr(ctor)` and whose name is a field of that constructor; emit `(jml_dt_<Dt>_<ctor>_<field> arg)`. `functionTerm`: recognise an indexed function; emit `(jml_dt_<Dt>_<fn> args…)`.

- [ ] **Step 4: Wire the handler**

Add the `datatypeHandler` parameter to `ExprTranslator` (last parameter with a default) and call it at the start of `visit(MethodCallExpr)`, before the `\old`/`\invariant_for` special cases. In `Vcg`, pass `{ call -> encoder.constructorTerm(call) ?: encoder.selectorTerm(call) ?: encoder.functionTerm(call) }`. Add the same check at the top of `handleCall` so runtime-position terms (e.g. `//@ assume length(xs) > 0;`) work.

- [ ] **Step 5: Run the test**

Run: `./gradlew :tools:vcg:test --tests "io.github.jmltoolkit.vcg.AdtTermsTest"`
Expected: PASS.

- [ ] **Step 6: Commit**

```bash
git add tools/vcg
git commit -m "feat(vcg): translate JML constructors, selectors and functions"
```

---

### Task 8: `\match` lowering and function axioms

**Files:**
- Modify: `tools/vcg/src/main/kotlin/io/github/jmltoolkit/vcg/ExprTranslator.kt`
- Modify: `tools/vcg/src/main/kotlin/io/github/jmltoolkit/vcg/DatatypeEncoder.kt`
- Modify: `tools/vcg/src/main/kotlin/io/github/jmltoolkit/vcg/Vcg.kt`
- Test: `tools/vcg/src/test/kotlin/AdtMatchAndAxiomsTest.kt`

**Interfaces:**
- Consumes: the encoder and handler from Tasks 6–7.
- Produces: `DatatypeEncoder.matchTerm(expr: JmlMatchExpr, translate: (Expression, Map<String, SExpr>) -> SExpr): SExpr`; `DatatypeEncoder.declareFunctions()` emits `declare-fun`/`define-fun` and axioms.
- Produces: `ExprTranslator` constructor parameter `matchHandler: (JmlMatchExpr) -> SExpr? = { null }`, checked at the start of `visit(JmlMatchExpr)`.

- [ ] **Step 1: Write the failing tests**

```kotlin
package io.github.jmltoolkit.vcg

import com.github.javaparser.JavaParser
import com.github.javaparser.ParserConfiguration
import com.github.javaparser.ast.body.MethodDeclaration
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AdtMatchAndAxiomsTest {
    private fun query(function: String, ensures: String): String {
        val src = """
            class T {
              /*@ \\datatype List { nil(); cons(int head, List tail); $function }; @*/
              //@ ensures $ensures;
              void m(List xs) {}
            }""".trimIndent()
        val cu = JavaParser(ParserConfiguration().setProcessJml(true)).parse(src).result.orElseThrow()
        val md = cu.findAll(MethodDeclaration::class.java).first { it.nameAsString == "m" }
        return Vcg(VcgContext.of(md), VcgOptions()).verify().query.toString()
    }

    @Test
    fun lowersMatchToIteWithTestersAndSelectors() {
        val q = query("", "\\match xs { case nil() => 0; case cons(h, t) => 1 } == 0")
        assertTrue(q.contains("((_ is jml_dt_List_nil) xs)"))
        assertTrue(q.contains("jml_dt_List_cons_head"))
    }

    @Test
    fun recursiveFunctionGetsAQuantifiedAxiom() {
        val q = query("int length(List xs) = \\match xs { case nil() => 0; case cons(h, t) => 1 + length(t); };",
            "length(xs) >= 0")
        assertTrue(q.contains("(declare-fun jml_dt_List_length"))
        assertTrue(q.contains("(assert (forall"))
        assertTrue(q.contains("jml_dt_List_length"))
    }
}
```

- [ ] **Step 2: Run the tests to verify they fail**

Run: `./gradlew :tools:vcg:test --tests "io.github.jmltoolkit.vcg.AdtMatchAndAxiomsTest"`
Expected: FAIL; `JmlMatchExpr` is not translated or function axioms are absent.

- [ ] **Step 3: Implement `visit(JmlMatchExpr)`**

Infer the datatype from the first constructor pattern via the index. Translate the selector, then fold arms from last to first: a constructor arm becomes `(ite ((_ is Ctor) scrut) body rest)`; a variable pattern is the `else` (and binds the scrutinee to the variable name); a wildcard is the `else`. Bind subpattern variables through selectors by adding a local `bindings` map checked first in `visit(NameExpr)`. Save/restore the map around nested matches. Implement the fold in `DatatypeEncoder.matchTerm(expr, translate)`, where `translate(body, bindings)` is supplied by `ExprTranslator`; wire it through the `matchHandler` parameter described in the Interfaces block.

- [ ] **Step 4: Implement function axioms**

`declareFunctions()` runs after `declareAll()`:

- declaration-only function → `(declare-fun jml_dt_<Dt>_<fn> (params) ret)`.
- expression-body only and not self-referential → `(define-fun …)`.
- recursive expression-body → `declare-fun` plus `(assert (forall (params) (= (fn params) body)))`.
- clauses → `declare-fun` plus one `(assert (forall (binders) (= (fn patternArgs) clauseBody)))` per clause. For each constructor of the first parameter not covered by a clause's first pattern, add the residual axiom with the default body; report a validation problem earlier if there is no default.

- [ ] **Step 5: Run the tests**

Run: `./gradlew :tools:vcg:test --tests "io.github.jmltoolkit.vcg.AdtMatchAndAxiomsTest"`
Expected: PASS.

- [ ] **Step 6: Add a golden query**

Add an `adtLengthAppend` method to `tools/vcg/src/test/resources/VcgExamples.java` in its own class, add `arrayOf("adtLengthAppend", "U", "UNBOUNDED")` to `VcgGoldenQueriesTest.cases()`, and regenerate with:

```bash
UPDATE_GOLDEN=1 ./gradlew :tools:vcg:test --tests "io.github.jmltoolkit.vcg.VcgGoldenQueriesTest"
```

Review the new `golden/adtLengthAppend__U.smt2` diff before committing.

- [ ] **Step 7: Commit**

```bash
git add tools/vcg
git commit -m "feat(vcg): lower JML match and encode datatype function axioms"
```

---

### Task 9: `smt` tool support, docs, changelog

**Files:**
- Modify: `tools/smt/src/main/kotlin/io/github/jmltoolkit/smt/JmlExpr2Smt.kt`
- Modify: `jmltk-changelog.md`
- Modify: `/home/weigl/work/jmltoolkit.github.io/content/…` (user-facing JML datatypes page)
- Test: `tools/smt/src/test/kotlin/JmlMatchSmtTest.kt` (create if the module has no test source set; otherwise add to the existing one)

**Interfaces:**
- Consumes: `SmtType.Datatype` from Task 6.
- Produces: `JmlExpr2Smt` constructor parameter `datatypeHandler: (MethodCallExpr) -> SExpr? = { null }` and `visit(JmlMatchExpr)` using the same nested-`ite` shape.

- [ ] **Step 1: Write the failing smt-tool test**

```kotlin
package io.github.jmltoolkit.smt

import com.github.javaparser.StaticJavaParser
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class JmlMatchSmtTest {
    @Test
    fun lowersMatchThroughTheConfiguredHandler() {
        val expr = StaticJavaParser.parseJmlExpression(
            "\\match xs { case nil() => 0; case cons(h, t) => 1 }")
        val q = SmtQuery()
        val tr = JmlExpr2Smt(q, IntArithmeticTranslator(q)) { call ->
            if (call.nameAsString == "nil") SmtTermFactory.symbol("nil") else null
        }
        val term = expr.accept(tr, null)
        assertTrue(q.toString().contains("ite") || term.toString().contains("ite"))
    }
}
```

- [ ] **Step 2: Run the test to verify it fails**

Run: `./gradlew :tools:smt:test --tests "*JmlMatchSmtTest"`
Expected: compilation failure because the handler parameter and `visit(JmlMatchExpr)` do not exist.

- [ ] **Step 3: Implement the smt-tool handler**

Add the optional handler before `callHandler`-style dispatch and implement `visit(JmlMatchExpr)` with the same tester/selector/`ite` construction as the VCG. Keep it dependency-free: the handler supplies constructor/selector terms.

- [ ] **Step 4: Update the changelog**

Add to `jmltk-changelog.md` under `Unreleased` → `Added`:

```
- JML algebraic data types: `\datatype` declarations with constructors, selectors,
  functions/equations, and exhaustive `\match`; parsed, validated, pretty-printed,
  and translated to SMT datatypes in the VCG.
```

- [ ] **Step 5: Update the docs site**

Add a page under `content/` describing the syntax from `doc/design/datatypes.md` §2, the `\match` exhaustiveness rule, and the VCG/SMT support.

- [ ] **Step 6: Run the full verification**

```bash
./scripts/run-generators.sh
./gradlew spotlessCheck checkstyleMain
./gradlew :jmlparser-jml-tests:test :jmlparser-core-testing:test :tools:vcg:test :tools:smt:test
```
Expected: all green, and `git diff --exit-code` after `run-generators.sh` is empty.

- [ ] **Step 7: Commit**

```bash
git add tools/smt jmltk-changelog.md
git commit -m "feat(smt): lower JML match in the expression translator; docs"
```

---

## Self-Review Notes

- Spec §2 (syntax) → Tasks 2–3; §2.2 selectors → Task 7; §2.3 functions/equations → Tasks 3, 8; §2.4 match → Tasks 2, 5, 8.
- Spec §3 (AST) → Tasks 1–2; §3.1 placement → Task 4.
- Spec §4 (grammar/printing) → Tasks 2–3.
- Spec §5 (index/validation) → Task 5.
- Spec §6 (VCG/SMT) → Tasks 6–8.
- Spec §7 (tests/docs) → every task plus Task 9.
- Deliberate limitation enforced in Task 8: equations match the first parameter; other parameters are binders. Document this in `doc/design/datatypes.md` §8 if it is not already there.
