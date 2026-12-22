# JJBMC JML→Java Translation Transfer Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Move PR #65's verification-oriented JML→Java transformation (`CreateMethodContracts`, `EmbeddContracts`, `Jml2JavaContractFacade`, `TranslationMode`, havoc/nondet/CProver emission, quantifier splitting/normalisation) into the `:tools:jml2java` module, ported to current `main` AST APIs.

**Architecture:** A self-contained contract-translation layer is added beside the existing expression translator in `tools/jml2java` (same package `io.github.jmltoolkit.jml2java`). The existing `Jml2JavaFacade` / `Jml2JavaTranslator` and their tests stay untouched. The transferred facade is renamed `Jml2JavaContractFacade` to avoid the name clash with the existing facade; `CreateMethodContracts`/`EmbeddContracts` take a new `Jml2JavaTranslationOptions` instead of `JJBMCOptions`.

**Tech Stack:** Kotlin 2.x, JDK 21 toolchain, Gradle wrapper (`./gradlew`), JavaParser/JML AST from `:jmlparser-core`, JUnit 5 + Truth + SnakeYAML (all already on the module's classpath — no dependency changes).

**Spec:** PR #65 `weigl/jjbmc` (head `e7f50ddd425a2d3298fbd34b20aaa5d992194fef`), directory `tools/jjbmc/src/main/kotlin/jjbmc/jml2java/` and `tools/jjbmc/src/main/resources/cli/CProver.java`, plus the scope decisions below.

## Scope & Decisions

- **Base:** `origin/main`, new feature branch (e.g. `feat/jml2java-jjbmc-translation`). PR #65 is **not** edited: rewiring `:tools:jjbmc` to depend on `:tools:jml2java` and deleting its inline copy is a follow-up once #65 is rebased. (If this work is instead folded into #65, only Task 1's "create" steps become `git mv` plus a `project(":tools:jml2java")` dependency in `tools/jjbmc/build.gradle.kts`.)
- **Transfer verbatim in behaviour:** `havoc`/`nondet*` emission, `TranslationMode` (ASSUME/ASSERT/JAVA/DEMONIC), `CreateMethodContracts`, `EmbeddContracts` (method contracts, `\old` snapshots, `signals_only`, while/for loop invariants/decreases/assignable), `NormalizeBinaryExpressions`, `QuantifierSplitter`, `ReplaceVariable`, `CProver.java` stub resource.
- **Rename only where forced:** incoming `Jml2JavaFacade` → `Jml2JavaContractFacade` (the module already owns `io.github.jmltoolkit.jml2java.Jml2JavaFacade` for classic JML expressions); `JJBMCOptions` → `Jml2JavaTranslationOptions(maxArraySize: Int = 5, forceInliningMethods: Boolean = false)` (defaults mirror PR #65's `JJBMCOptions` defaults: unwind 7 → `max(7 - 2, 0) = 5`; `forceInliningMethods = false`); package `jjbmc.jml2java` → `io.github.jmltoolkit.jml2java`; `jjbmc.UnsupportedException` → `io.github.jmltoolkit.jml2java.UnsupportedException`.
- **Do not port:** `VerifyState.kt` (unused anywhere in PR #65); PR #65's stale `unit-tests/expected/Simple1.java` and `actual/.gitignore` (the expected file predates the Kotlin port — it has requires/ensures swapped, `ReturnExc` instead of `ReturnException`, and a `void __RESULT__` — so the moved whole-CU test asserts semantics instead of that snapshot).
- **Fix one bug while porting:** `QuantifierSplitter.getUpperBound` returns `expressions[0]` for the three-expression bounded form instead of `expressions[1]` (Task 2).
- **Keep generated marker as `@javax.annotation.processing.Generated("JJBMC")`** and the emitted `org.cprover.CProver` import unchanged; downstream #65 expects them.
- **Known limitations, out of scope (document in PR body, not fixed here):** loop contracts require exactly one `decreases` (otherwise `EmbeddContracts` throws); only `decreases`, not `decreasing`, is gathered (`JmlClauseKeyword.DECREASES`); abstract/interface methods with contracts will fail on `body.get()`; `Jml2JavaExpressionTranslator.maxArraySize` is hard-coded `0` so `\old` under a quantifier could divide by zero; `Jml2JavaContractFacade.currentNode` is global mutable state; no `\sum`/`\product`/`\num_of` and no element-domain quantifiers in the transferred translator (the existing `Jml2JavaTranslator` keeps those).

## Global Constraints

- Use `./gradlew` (wrapper), from the repo root; JDK 21 toolchain is provisioned by Gradle.
- Do not modify `tools/jml2java/src/main/kotlin/io/github/jmltoolkit/jml2java/Jml2JavaFacade.kt`, `Jml2JavaTranslator.kt`, or existing tests `Jml2JavaTests.kt`, `Jml2JavaTranslatorTest.kt`, `PatternTest.kt`.
- No new Gradle dependencies; `build.gradle.kts` stays unchanged.
- Copied files keep their existing `SPDX-License-Identifier` headers; new files use the header from `gradle/header`.
- Formatting is ktlint via Spotless: finish each task with `./gradlew :tools:jml2java:spotlessCheck` (run `:tools:jml2java:spotlessApply` if it fails).
- Commit per task with the given message. One changelog bullet under `* Area tools/jml2java` in `doc/jmltk-changelog.md` (`## Unreleased — 1.2.1-SNAPSHOT`), single physical line, prepended to that area's sub-list (Task 4).

## Review Focus

Ordered by likelihood of biting a user; each is pinned by a test in the task named:

1. **Contract clause direction and single-exit returns** — `requires` must appear as `CProver.assume` at method entry, `ensures` as a Java `assert` before return, and an explicit `return x` in the body must assign `__RESULT__` and throw `ReturnException` caught by the wrapper (Task 3, `translates a method contract…`).
2. **`\result` inside `ensures`** — must be replaced by `__RESULT__`, not emitted as invalid Java (Task 3, `result is translated…`).
3. **`\old(e)` in a contract expression** — must be replaced by the `old_<n>` snapshot variable and the snapshot declarations hoisted before the body (Task 3, `old expressions are replaced…`).
4. **Loop contracts** — a `while` with `loop_invariant`/`decreases`/`assignable` must emit the entry assert, havoc for assignable, entry assume, per-iteration invariant assert, decreases check against `oldD<n>`, and the `CProver.assume(false)` back-edge cut (Task 3, `loop contract is embedded…`).
5. **Unsupported method clauses fail loudly** — a contract with a clause outside `requires`/`ensures`/`assignable`/`signals_only` (e.g. `diverges`) must throw `IllegalStateException` rather than silently dropping it (Task 3, `unsupported method clause fails loudly`).

---

### Task 1: Port the `jjbmc.jml2java` package into `:tools:jml2java`

**Files:**
- Create:
  - `tools/jml2java/src/main/kotlin/io/github/jmltoolkit/jml2java/Jml2JavaTranslationOptions.kt`
  - `tools/jml2java/src/main/kotlin/io/github/jmltoolkit/jml2java/TranslationMode.kt`
  - `tools/jml2java/src/main/kotlin/io/github/jmltoolkit/jml2java/UnsupportedException.kt`
  - `tools/jml2java/src/main/kotlin/io/github/jmltoolkit/jml2java/ReplaceVariable.kt`
  - `tools/jml2java/src/main/kotlin/io/github/jmltoolkit/jml2java/QuantifierSplitter.kt`
  - `tools/jml2java/src/main/kotlin/io/github/jmltoolkit/jml2java/NormalizeBinaryExpressions.kt`
  - `tools/jml2java/src/main/kotlin/io/github/jmltoolkit/jml2java/Jml2JavaContractFacade.kt`
  - `tools/jml2java/src/main/kotlin/io/github/jmltoolkit/jml2java/CreateMethodContracts.kt`
  - `tools/jml2java/src/main/kotlin/io/github/jmltoolkit/jml2java/EmbeddContracts.kt`
  - `tools/jml2java/src/main/kotlin/io/github/jmltoolkit/jml2java/Jml2JavaExpressionTranslator.kt`
  - `tools/jml2java/src/main/resources/cli/CProver.java`
  - `tools/jml2java/src/test/kotlin/io/github/jmltoolkit/jml2java/Jml2JavaExpressionTranslatorTest.kt`
  - `tools/jml2java/src/test/resources/unit-tests/expr-translation-tests.yml`
  - `tools/jml2java/src/test/resources/unit-tests/input/Simple1.java`
- Modify: none

**Interfaces:**
- Produces:
  - `data class Jml2JavaTranslationOptions(val maxArraySize: Int = 5, val forceInliningMethods: Boolean = false)`
  - `enum class TranslationMode { ASSUME, ASSERT, JAVA, DEMONIC; fun switchPolarity(): TranslationMode }`
  - `class UnsupportedException(message: String) : RuntimeException(message)`
  - `object Jml2JavaContractFacade` with `translate(cu: CompilationUnit, options: Jml2JavaTranslationOptions): CompilationUnit`, `translate(expression: Expression, mode: TranslationMode): Result`, `Result(var value: Expression, var statements: NodeList<Statement> = NodeList(), var necessaryVars: NodeList<Statement> = NodeList())`, `assume(Expression): Statement`, `assert_(Expression): BlockStmt`, `havoc(Expression): Statement`, `storeOlds(Expression, Int): MutableList<Statement?>`, `pprint(Node?): String`, `containsJmlExpression(Expression?): Boolean`, `unroll(JmlMultiCompareExpr): Expression`, `resolvedType2Type(ResolvedType): Type?`, `createGeneratedAnnotation(): AnnotationExpr`, `createCProverImport(): ImportDeclaration`, `createExceptionClass(): ClassOrInterfaceDeclaration`, `ignoreNodeByAnnotation(NodeWithAnnotations<*>): Boolean`
  - `class CreateMethodContracts(private val maxArraySize: Int)` + `constructor(options: Jml2JavaTranslationOptions)`
  - `class EmbeddContracts(private val forceInliningMethods: Boolean, private val maxArraySize: Int)` + `constructor(options: Jml2JavaTranslationOptions)`
  - `object QuantifierSplitter` (`getVariable`, `getLowerBound`, `getUpperBound`), `class NormalizeBinaryExpressions : ModifierVisitor<Any?>`, `class ReplaceVariable(val orig: String, val replacement: String)`

- [ ] **Step 1: Fetch the PR branch and copy the package**

```bash
git fetch origin weigl/jjbmc
SRC=e7f50ddd425a2d3298fbd34b20aaa5d992194fef
for f in TranslationMode UnsupportedException ReplaceVariable QuantifierSplitter NormalizeBinaryExpressions \
         CreateMethodContracts EmbeddContracts Jml2JavaExpressionTranslator; do
  git show "$SRC:tools/jjbmc/src/main/kotlin/jjbmc/jml2java/$f.kt" \
    > "tools/jml2java/src/main/kotlin/io/github/jmltoolkit/jml2java/$f.kt"
done
git show "$SRC:tools/jjbmc/src/main/kotlin/jjbmc/jml2java/Jml2JavaFacade.kt" \
  > tools/jml2java/src/main/kotlin/io/github/jmltoolkit/jml2java/Jml2JavaContractFacade.kt
mkdir -p tools/jml2java/src/main/resources/cli
git show "$SRC:tools/jjbmc/src/main/resources/cli/CProver.java" \
  > tools/jml2java/src/main/resources/cli/CProver.java
git show "$SRC:tools/jjbmc/src/test/resources/unit-tests/expr-translation-tests.yml" \
  > tools/jml2java/src/test/resources/unit-tests/expr-translation-tests.yml
mkdir -p tools/jml2java/src/test/resources/unit-tests/input
git show "$SRC:tools/jjbmc/src/test/resources/unit-tests/input/Simple1.java" \
  > tools/jml2java/src/test/resources/unit-tests/input/Simple1.java
```

Do not copy `VerifyState.kt`, `expected/Simple1.java`, or `actual/.gitignore`.

- [ ] **Step 2: Adapt package, names, options and current-main AST APIs**

Apply these mechanical edits (no logic changes):

- Every copied `.kt` file: `package jjbmc.jml2java` → `package io.github.jmltoolkit.jml2java`.
- `Jml2JavaContractFacade.kt`: rename `object Jml2JavaFacade` → `object Jml2JavaContractFacade` and all self-references (`Jml2JavaFacade.` → `Jml2JavaContractFacade.`); `translate(cu: CompilationUnit, options: Jml2JavaTranslationOptions): CompilationUnit`; delete `import jjbmc.JJBMCOptions`.
- `Jml2JavaTranslationOptions.kt` (new, this content):

```kotlin
/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.jml2java

/** Options for the contract-embedding translation. */
data class Jml2JavaTranslationOptions(
    val maxArraySize: Int = 5,
    val forceInliningMethods: Boolean = false,
)
```

- `UnsupportedException.kt`: keep the class, change the package to `io.github.jmltoolkit.jml2java` (same header).
- `CreateMethodContracts.kt`: delete `import jjbmc.JJBMCOptions`; replace the secondary constructor with `constructor(options: Jml2JavaTranslationOptions) : this(options.maxArraySize)`; replace `JmlClauseKind.ENSURES`/`REQUIRES`/`ASSIGNABLE` with `JmlClauseKeyword.ENSURES`/`REQUIRES`/`ASSIGNABLE` and import `com.github.javaparser.ast.jml.clauses.JmlClauseKeyword`.
- `EmbeddContracts.kt`: delete `import jjbmc.JJBMCOptions`; secondary constructor `constructor(options: Jml2JavaTranslationOptions) : this(options.forceInliningMethods, options.maxArraySize)`; replace every `JmlClauseKind` import/constant with `JmlClauseKeyword`; `gatherAnd`/`gather` take `jmlClauseKind: JmlClauseKeyword`; `gather` compares `clause.kind.value == jmlClauseKind` (current main AST: `JmlClause.getKind()` is a `JmlClauseKind` node whose `.value` is the `JmlClauseKeyword`); `containsInvalidClauses` tests `clause.kind.value` against `JmlClauseKeyword.ASSIGNABLE`, `REQUIRES`, `ENSURES`, `SIGNALS_ONLY`; loop gathers use `JmlClauseKeyword.LOOP_INVARIANT`, `ASSIGNABLE`, `DECREASES`.
- `NormalizeBinaryExpressions.kt`: delete `import jjbmc.UnsupportedException`; in the `UnaryExpr` branch build `val expressions: NodeList<Expression> = NodeList()` (main's `JmlQuantifiedExpr` constructor takes `NodeList<Expression>`, not `NodeList<Expression?>`); the `JmlQuantifiedExpr(tokenRange.get(), getDualQuantifier(...), quantifiedExpression.variables, expressions)` call then type-checks.
- `Jml2JavaExpressionTranslator.kt`: imports become `io.github.jmltoolkit.jml2java.Jml2JavaContractFacade.resolvedType2Type` and `io.github.jmltoolkit.jml2java.Jml2JavaContractFacade.unroll`; call `Jml2JavaContractFacade.containsJmlExpression(e)` (and `Jml2JavaContractFacade.Result`).
- `TranslationMode.kt`, `ReplaceVariable.kt`, `QuantifierSplitter.kt`: package line only (**do not fix the `getUpperBound` bug yet — Task 2 does it test-first**).

- [ ] **Step 3: Compile the module**

Run: `./gradlew :tools:jml2java:compileKotlin`
Expected: `BUILD SUCCESSFUL`. If Kotlin reports remaining drift, fix it mechanically (property getter syntax such as `n.contracts`/`n.expressions` is fine; do not change translation logic).

- [ ] **Step 4: Write the adapted expression-translator test (ported from PR #65)**

Create `tools/jml2java/src/test/kotlin/io/github/jmltoolkit/jml2java/Jml2JavaExpressionTranslatorTest.kt` from `git show "$SRC:tools/jjbmc/src/test/kotlin/jjbmc/jml2java/Jml2JavaExpressionTranslatorTest.kt"` with:

- `package io.github.jmltoolkit.jml2java`
- `Jml2JavaFacade` → `Jml2JavaContractFacade`; `JJBMCOptions()` → `Jml2JavaTranslationOptions()`; drop the `import jjbmc.JJBMCOptions`
- keep only the `readExpressionTests` `@ParameterizedTest` method (`testTranslation(expr, expected, mode)`) and its companions (`base`, `readExpressionTests`, the symbol-solver `init` block with `parent`)
- delete `findCompleteTranslationTests`, `testTranslation(check: ParseResult<CompilationUnit>)`, `source`, `expectedSources`, `actualSources` (the whole-CU coverage moves to `Jml2JavaContractFacadeTest` in Task 3). Keep `base = Paths.get("src", "test", "resources", "unit-tests")`.

- [ ] **Step 5: Run the expression-translator tests**

Run: `./gradlew :tools:jml2java:test --tests 'io.github.jmltoolkit.jml2java.Jml2JavaExpressionTranslatorTest'`
Expected: `BUILD SUCCESSFUL` (all `expr-translation-tests.yml` cases pass). If one expected string differs, compare against JavaParser pretty-printing drift before touching the fixture; report any real semantic mismatch instead of editing expectations.

- [ ] **Step 6: Run the existing module tests to prove no regression**

Run: `./gradlew :tools:jml2java:test`
Expected: `BUILD SUCCESSFUL` — existing `Jml2JavaTests`, `Jml2JavaTranslatorTest`, `PatternTest` still pass.

- [ ] **Step 7: Format and commit**

Run `./gradlew :tools:jml2java:spotlessApply` if needed, then `./gradlew :tools:jml2java:spotlessCheck` → `BUILD SUCCESSFUL`.

```bash
git add tools/jml2java/src/main/kotlin/io/github/jmltoolkit/jml2java tools/jml2java/src/main/resources/cli/CProver.java \
        tools/jml2java/src/test/kotlin/io/github/jmltoolkit/jml2java/Jml2JavaExpressionTranslatorTest.kt \
        tools/jml2java/src/test/resources/unit-tests
git commit -m "feat(jml2java): port the JJBMC contract translation pipeline"
```

---

### Task 2: Fix the three-expression upper bound in `QuantifierSplitter`

**Files:**
- Modify: `tools/jml2java/src/main/kotlin/io/github/jmltoolkit/jml2java/QuantifierSplitter.kt` (`getUpperBound(n: JmlQuantifiedExpr)`, the `expressions.size == 3` branch)
- Test: `tools/jml2java/src/test/kotlin/io/github/jmltoolkit/jml2java/QuantifierSplitterTest.kt`

**Interfaces:**
- Consumes: `QuantifierSplitter.getLowerBound(n: JmlQuantifiedExpr): Expression?`, `getUpperBound(n: JmlQuantifiedExpr): Expression?` from Task 1.
- Produces: correct upper bound for `(\forall T v; lo; hi; P)` (`hi`, exclusive) — the form `Jml2JavaExpressionTranslator.visitForallLoop`/`visitExistsLoop` iterate with `loopVar < upperBound`.

- [ ] **Step 1: Write the failing test**

```kotlin
package io.github.jmltoolkit.jml2java

import com.github.javaparser.StaticJavaParser
import com.github.javaparser.ast.jml.expr.JmlQuantifiedExpr
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class QuantifierSplitterTest {
    @Test
    fun `three-expression bounded form uses the middle expression as upper bound`() {
        val n = StaticJavaParser.parseJmlExpression("(\\forall int i; 0; n; i < n)") as JmlQuantifiedExpr
        assertThat(QuantifierSplitter.getLowerBound(n).toString()).isEqualTo("0")
        assertThat(QuantifierSplitter.getUpperBound(n).toString()).isEqualTo("n")
    }
}
```

- [ ] **Step 2: Run it and watch it fail**

Run: `./gradlew :tools:jml2java:test --tests 'io.github.jmltoolkit.jml2java.QuantifierSplitterTest'`
Expected: FAIL — `getUpperBound` returns `0` (reads `expressions[0]`).

- [ ] **Step 3: Fix the branch**

In `QuantifierSplitter.getUpperBound(n: JmlQuantifiedExpr)`, for `n.expressions.size == 3` return `n.expressions[1]` instead of `n.expressions[0]`.

- [ ] **Step 4: Run the test and the module suite**

Run: `./gradlew :tools:jml2java:test`
Expected: `BUILD SUCCESSFUL`.

- [ ] **Step 5: Commit**

```bash
git add tools/jml2java/src/main/kotlin/io/github/jmltoolkit/jml2java/QuantifierSplitter.kt \
        tools/jml2java/src/test/kotlin/io/github/jmltoolkit/jml2java/QuantifierSplitterTest.kt
git commit -m "fix(jml2java): take the upper bound of the bounded quantifier form from expressions[1]"
```

---

### Task 3: Pin the contract-embedding behaviour with semantic tests

**Files:**
- Create: `tools/jml2java/src/test/kotlin/io/github/jmltoolkit/jml2java/Jml2JavaContractFacadeTest.kt`

**Interfaces:**
- Consumes: `Jml2JavaContractFacade.translate(cu: CompilationUnit, options: Jml2JavaTranslationOptions): CompilationUnit`, `Jml2JavaContractFacade.translate(expression: Expression, mode: TranslationMode): Result`, `Jml2JavaContractFacade.pprint(Node?): String`, `Jml2JavaTranslationOptions()` from Task 1.

- [ ] **Step 1: Write the contract-embedding tests**

In `Jml2JavaContractFacadeTest.kt`, add a parse helper and these five tests:

```kotlin
package io.github.jmltoolkit.jml2java

import com.github.javaparser.JavaParser
import com.github.javaparser.ParserConfiguration
import com.github.javaparser.StaticJavaParser
import com.github.javaparser.ast.CompilationUnit
import com.github.javaparser.ast.expr.Expression
import com.github.javaparser.symbolsolver.JavaSymbolSolver
import com.github.javaparser.symbolsolver.resolution.typesolvers.ReflectionTypeSolver
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class Jml2JavaContractFacadeTest {
    private fun parseJml(code: String): CompilationUnit {
        val config = ParserConfiguration().apply {
            setProcessJml(true)
            setJmlKeys(listOf(listOf("jjbmc")))
            setSymbolResolver(JavaSymbolSolver(ReflectionTypeSolver(true)))
        }
        return JavaParser(config).parse(code).result.get()
    }

    private fun translate(cu: CompilationUnit): String =
        normalize(
            Jml2JavaContractFacade.pprint(
                Jml2JavaContractFacade.translate(cu, Jml2JavaTranslationOptions())
            )
        )

    private fun normalize(text: String): String = text.replace("\\s+".toRegex(), " ")

    private fun translateExpression(expr: String, mode: TranslationMode): Expression =
        Jml2JavaContractFacade.translate(
            StaticJavaParser.parseJmlExpression<Expression>(expr),
            mode
        ).value
```

Tests and the exact fragments each asserts (`normalize` collapses whitespace: `replace("\\s+".toRegex(), " ")`):

1. `translates a method contract into assume, assert and a rewritten return`
   - Input: `class A { /*@ requires x > 0; ensures \result > 0; assignable \nothing; @*/ int foo(int x) { return x; } }`
   - Assert normalized text contains: `import org.cprover.CProver;`, `class ReturnException extends Exception`, `CProver.assume(x > 0)`, `assert __RESULT__ > 0`, `__RESULT__ = x`, `throw new ReturnException()`, `catch (ReturnException`, `CProver.nondetInt()`, `fooContract`, `assert x > 0`, `@javax.annotation.processing.Generated("JJBMC")`; and in `fooVerification` the `CProver.assume(x > 0)` occurrence precedes `assert __RESULT__ > 0` (compare `indexOf` on the substring after `fooVerification`).
2. `result is translated to the result variable`
   - `assertThat(translateExpression("\\result > 0", TranslationMode.ASSERT).toString()).isEqualTo("__RESULT__ > 0")`
3. `old expressions are replaced by their snapshot variable`
   - `assertThat(translateExpression("\\old(x) == x", TranslationMode.ASSERT).toString()).matches("old_\\d+ == x")`
4. `loop contract is embedded with invariant checks and decreases`
   - Input: `class A { void m(int n) { int i = 0; /*@ loop_invariant i >= 0; decreases n - i; assignable \nothing; @*/ while (i < n) { i++; } } }`
   - Assert normalized text contains: `oldD`, `= n - i`, `assert i >= 0;`, `CProver.assume(i >= 0)`, `if (i < n)`, `CProver.assume(false)`, and that the `assert i >= 0;` at loop end is followed by a decreases assertion containing `oldD` and `<`.
5. `unsupported method clause fails loudly`
   - Input: `class A { /*@ requires x > 0; diverges true; @*/ void foo(int x) {} }`
   - `assertThrows<IllegalStateException> { Jml2JavaContractFacade.translate(parseJml(input), Jml2JavaTranslationOptions()) }`

- [ ] **Step 2: Run the tests**

Run: `./gradlew :tools:jml2java:test --tests 'io.github.jmltoolkit.jml2java.Jml2JavaContractFacadeTest'`
Expected: PASS. If any assertion fails, verify the emitted translation against the input contract: `requires` → `CProver.assume`, `ensures` → `assert`, `\result` → `__RESULT__`, `\old` → `old_<n>`; fix the ported code only for genuine defects found (e.g. missing `clone()` on a reused AST node) and keep the test as the pin. If the loop test reveals a crash instead of wrong text, report the stack trace before changing behaviour.

- [ ] **Step 3: Run the full module suite, format and commit**

Run: `./gradlew :tools:jml2java:test :tools:jml2java:spotlessCheck`
Expected: `BUILD SUCCESSFUL`.

```bash
git add tools/jml2java/src/test/kotlin/io/github/jmltoolkit/jml2java/Jml2JavaContractFacadeTest.kt
git commit -m "test(jml2java): pin contract embedding, loop invariants and old/result translation"
```

---

### Task 4: Changelog and final verification

**Files:**
- Modify: `doc/jmltk-changelog.md` (`* Area tools/jml2java` sub-list under `## Unreleased — 1.2.1-SNAPSHOT`)

**Interfaces:**
- Consumes: commit hash of Task 1 (`git rev-parse --short HEAD~2` after the Task 3 commit).

- [ ] **Step 1: Add the changelog bullet**

Prepend a single line at the top of the `* Area tools/jml2java` sub-list (above the existing `[Fixed]` `5c5726974` bullet):

```
  * [Added] tools/jml2java: the contract-embedding translation from JJBMC (PR #65) is now part of the module — `CreateMethodContracts`, `EmbeddContracts`, `Jml2JavaContractFacade` with `TranslationMode`, havoc/nondet and `CProver` emission, quantifier splitting/normalisation, and the `CProver.java` stub — with the three-expression upper-bound bug fixed (feature branch `feat/jml2java-jjbmc-translation`, pre-merge `<task-1-hash>`)
```

Replace `<task-1-hash>` with the short hash of the Task 1 commit (`git rev-parse --short <commit>`); if a PR number exists by then add `, PR #<n>`. Keep it one physical line.

- [ ] **Step 2: Verify the module and commit**

Run: `./gradlew :tools:jml2java:test :tools:jml2java:spotlessCheck`
Expected: `BUILD SUCCESSFUL`.

```bash
git add doc/jmltk-changelog.md
git commit -m "docs(changelog): record the JJBMC translation transfer into tools/jml2java"
```
