# Further Specification Statistics Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add spec-size, disjunct, quantifier-complexity, and model-method usage metrics to `:tools:stat`, expose them in TEXT/JSON/CSV, and wire the ignored `--column` filter.

**Architecture:** New AST analyzers (`SpecComplexity`, `SpecLinesAnalyzer`, `ModelMethodUsage`) feed new `StatisticKey`s from `JmlStatisticsReporter`. A collecting output base renders the same row model as TEXT, JSON, and CSV. `StatCommand` passes selected columns to all three.

**Tech Stack:** Kotlin 2.4.21, JDK 21, JavaParser/JMLtk core, JUnit 5 + Truth/AssertJ, Clikt, python shell-test harness.

**Spec:** `doc/design/further-spec-statistics.md`

## Global Constraints

- JDK 21 toolchain; Kotlin 2.4.21; use `./gradlew` only.
- New Kotlin files use the license header from `gradle/header`, package `io.github.jmltoolkit.stat`, 4-space indent, ktlint.
- Metrics are AST-only and deterministic; no symbol solver dependency.
- `SPEC_COMPLEXITY` weights live in one object: `quantifiers*3 + maxDepth*2 + alternations*5 + rebindings*3 + polarityFlips*2 + ceil(size/10)`.
- `--column` matching is case-insensitive; `TYPE` and `NAME` are always emitted.
- The XML path is unchanged; JSON and CSV are new.
- Changelog entry under `Unreleased`/`Added`; docs update in `/home/weigl/work/jmltoolkit.github.io/content/tools/stat/_index.md`.
- Final gates: `./gradlew :tools:stat:test :tools:cli:compileKotlin spotlessCheck`, `python3 scripts/shelltester.py tools/cli/shell-tests/stat`.

## Review Focus

1. **Double counting spec lines**: nested clauses, contracts inside model-method wrappers, class invariants, and JML statements must not count the same source line twice. (Task 2)
2. **Aggregation correctness**: sums accumulate through method → class → CU → TOTAL; `IntMaxKey` keeps the max; derived model share uses aggregated counts, not averaged percentages. (Tasks 1, 3, 4, 5)
3. **Filtering**: `--column` is case-insensitive, keeps `TYPE`/`NAME`, and an empty selection still shows all columns in TEXT/JSON/CSV. (Task 5)
4. **Escaping**: JSON/CSV remain valid for names containing quotes, commas, backslashes, or newlines. (Task 5)
5. **Model-method attribution**: Java-body calls are ignored; spec calls are attributed to the caller type; unused methods to the declaring type. (Task 4)

---

### Task 1: Statistic keys and quantifier complexity analyzer

**Files:**
- Modify: `tools/stat/src/main/kotlin/io/github/jmltoolkit/stat/StatisticKey.kt`
- Create: `tools/stat/src/main/kotlin/io/github/jmltoolkit/stat/SpecComplexity.kt`
- Test: `tools/stat/src/test/kotlin/io/github/jmltoolkit/stat/SpecComplexityTest.kt`

**Interfaces:**
- Consumes: `JmlQuantifiedExpr`, `BinaryExpr`, `UnaryExpr`, `Expression`, `Node`.
- Produces:
  ```kotlin
  data class SpecComplexity(
      val quantifiers: Int,
      val maxDepth: Int,
      val alternations: Int,
      val rebindings: Int,
      val polarityFlips: Int,
      val size: Int,
  ) {
      val score: Int
  }

  internal object SpecComplexityAnalyzer {
      fun analyze(expression: Expression): SpecComplexity
  }
  ```
  New keys: `SPEC_LINES`, `SPEC_NODES`, `SPEC_COMPLEXITY`, `QUANTIFIER_MAX_DEPTH`, `QUANTIFIER_ALTERNATIONS`, `QUANTIFIER_REBINDINGS`, `POLARITY_FLIPS`, `REQUIRES_DISJUNCTS`, `ENSURES_DISJUNCTS`, `MAX_REQUIRES_DISJUNCTS`, `MAX_ENSURES_DISJUNCTS`, `MODEL_METHOD_USAGES`, `UNUSED_MODEL_METHODS`.

- [ ] **Step 1: Add the new keys**

In `StatisticKey.kt`, after the existing data objects:

```kotlin
data object SPEC_LINES : IntSumKey()
data object SPEC_NODES : IntSumKey()
data object SPEC_COMPLEXITY : IntSumKey()
data object QUANTIFIER_MAX_DEPTH : IntMaxKey()
data object QUANTIFIER_ALTERNATIONS : IntSumKey()
data object QUANTIFIER_REBINDINGS : IntSumKey()
data object POLARITY_FLIPS : IntSumKey()
data object REQUIRES_DISJUNCTS : IntSumKey()
data object ENSURES_DISJUNCTS : IntSumKey()
data object MAX_REQUIRES_DISJUNCTS : IntMaxKey()
data object MAX_ENSURES_DISJUNCTS : IntMaxKey()
data object MODEL_METHOD_USAGES : IntSumKey()
data object UNUSED_MODEL_METHODS : IntSumKey()
```

- [ ] **Step 2: Write the failing analyzer test**

```kotlin
package io.github.jmltoolkit.stat

import com.github.javaparser.ast.expr.Expression
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class SpecComplexityTest {
    private fun expr(code: String): Expression =
        parse("class A { /*@ requires $code; @*/ void m() {} }")
            .findFirst(com.github.javaparser.ast.jml.clauses.JmlSimpleExprClause::class.java)
            .get()
            .expression

    @Test
    fun `counts nesting alternation and rebinding`() {
        val c = SpecComplexityAnalyzer.analyze(
            expr("(\\forall int i; i >= 0 ==> (\\exists int i; i > 0 && p(i)))")
        )
        assertThat(c.quantifiers).isEqualTo(2)
        assertThat(c.maxDepth).isEqualTo(2)
        assertThat(c.alternations).isEqualTo(1)
        assertThat(c.rebindings).isEqualTo(1)
    }

    @Test
    fun `counts polarity flips and size`() {
        val c = SpecComplexityAnalyzer.analyze(expr("!(a > 0) ==> (b > 0 && c > 0)"))
        assertThat(c.polarityFlips).isAtLeast(2)
        assertThat(c.size).isGreaterThan(5)
        assertThat(c.score).isGreaterThan(0)
    }

    @Test
    fun `score uses the documented weights`() {
        val c = SpecComplexity(quantifiers = 1, maxDepth = 2, alternations = 1, rebindings = 0, polarityFlips = 2, size = 25)
        assertThat(c.score).isEqualTo(3 + 4 + 5 + 0 + 4 + 3)
    }

    private fun parse(code: String) = com.github.javaparser.JavaParser(
        com.github.javaparser.ParserConfiguration().apply { setProcessJml(true) }
    ).parse(code).result.orElseThrow()
}
```

- [ ] **Step 3: Run the test to verify it fails**

Run: `./gradlew :tools:stat:test --tests "io.github.jmltoolkit.stat.SpecComplexityTest"`
Expected: FAIL to compile (`SpecComplexity`, `SpecComplexityAnalyzer` unresolved).

- [ ] **Step 4: Implement the analyzer**

- Walk nodes recursively with `depth`, `bound: Set<String>`, `polarity: Boolean`, `parentBinder`.
- `JmlQuantifiedExpr`: increment quantifiers; update max depth; count alternation when both binders are `\forall`/`\exists` and differ; count rebinding for variable names already in `bound`; add names; walk variables and expressions.
- `UnaryExpr.LOGICAL_COMPLEMENT`: increment polarity flips and flip polarity.
- `BinaryExpr.IMPLICATION`: increment polarity flips and walk the antecedent with flipped polarity.
- Every other node: walk `childNodes`; increment `size` per visited node.
- `score = quantifiers * 3 + maxDepth * 2 + alternations * 5 + rebindings * 3 + polarityFlips * 2 + (size + 9) / 10`.

- [ ] **Step 5: Run the test to verify it passes**

Run: `./gradlew :tools:stat:test --tests "io.github.jmltoolkit.stat.SpecComplexityTest"`
Expected: PASS (3 tests).

- [ ] **Step 6: Commit**

```bash
git add tools/stat/src/main/kotlin/io/github/jmltoolkit/stat/StatisticKey.kt tools/stat/src/main/kotlin/io/github/jmltoolkit/stat/SpecComplexity.kt tools/stat/src/test/kotlin/io/github/jmltoolkit/stat/SpecComplexityTest.kt
git commit -m "feat(stat): add quantifier complexity analyzer"
```

---

### Task 2: Lines-of-spec analyzer and reporter integration

**Files:**
- Create: `tools/stat/src/main/kotlin/io/github/jmltoolkit/stat/SpecLinesAnalyzer.kt`
- Modify: `tools/stat/src/main/kotlin/io/github/jmltoolkit/stat/JmlStatisticsReporter.kt`
- Test: `tools/stat/src/test/kotlin/io/github/jmltoolkit/stat/SpecLinesTest.kt`

**Interfaces:**
- Consumes: `CompilationUnit`, `JmlContract`, `JmlClassLevelDeclaration`, `JmlStatement`, `JmlDoc`, `Node`.
- Produces: `internal object SpecLinesAnalyzer { fun analyze(cu: CompilationUnit): Map<Node, Int> }` (owner node → line count).

- [ ] **Step 1: Write the failing test**

```kotlin
package io.github.jmltoolkit.stat

import com.github.javaparser.ast.body.MethodDeclaration
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class SpecLinesTest {
    @Test
    fun `counts contract lines once`() {
        val cu = parse(
            """
            class A {
                /*@ requires x > 0;
                    ensures \result > 0;
                @*/
                int f(int x) { return x; }
            }
            """.trimIndent()
        )
        val global = computeStatistics(cu)
        assertThat(global[StatisticKey.SPEC_LINES]).isEqualTo(3)

        val method = cu.findFirst(MethodDeclaration::class.java).get()
        val methodStats = method.getData(DATA_KEY_STATISTICS).summary()
        assertThat(methodStats[StatisticKey.SPEC_LINES]).isEqualTo(3)
    }

    @Test
    fun `does not double count nested clauses or class expressions`() {
        val cu = parse(
            """
            class A {
                /*@ invariant x >= 0; @*/
                int x;
                /*@ requires x > 0;
                    ensures \result > 0;
                @*/
                int f(int x) {
                    /*@ assert x > 0; @*/
                    return x;
                }
            }
            """.trimIndent()
        )
        assertThat(computeStatistics(cu)[StatisticKey.SPEC_LINES]).isEqualTo(5)
    }

    private fun parse(code: String) = com.github.javaparser.JavaParser(
        com.github.javaparser.ParserConfiguration().apply { setProcessJml(true); setKeepJmlDocs(true) }
    ).parse(code).result.orElseThrow()

    private fun computeStatistics(cu: com.github.javaparser.ast.CompilationUnit): Statistics {
        val stats = Statistics()
        JmlStatisticsReporter().visit(cu, stats)
        return stats.summary()
    }
}
```

- [ ] **Step 2: Run the test to verify it fails**

Run: `./gradlew :tools:stat:test --tests "io.github.jmltoolkit.stat.SpecLinesTest"`
Expected: FAIL (`SPEC_LINES` is 0).

- [ ] **Step 3: Implement `SpecLinesAnalyzer`**

- Roots: all `JmlContract`, all `JmlClassLevelDeclaration`, root `JmlStatement`s (no `JmlStatement` ancestor), all `JmlDoc` (line count = `content.count { it == '\n' } + 1`).
- For range roots use `node.range` and `begin.line..end.line`.
- Owner: nearest `MethodDeclaration`, `ConstructorDeclaration`, `TypeDeclaration`, or `JmlMethodDeclaration.methodDeclaration`; fall back to `CompilationUnit`.
- Group ranges per owner, sort, merge overlapping/adjacent ranges, sum lengths.
- Return non-zero owners.

- [ ] **Step 4: Integrate into `JmlStatisticsReporter`**

Add a `private var specLines: Map<Node, Int> = emptyMap()` and set it at the start of `visit(CompilationUnit)` before `super.visit`.

In `visit(MethodDeclaration)`, `visit(ConstructorDeclaration)`, and `visit(ClassOrInterfaceDeclaration)`, after creating the substat:

```kotlin
specLines[n]?.let { s[StatisticKey.SPEC_LINES] = it }
```

`ConstructorDeclaration` gets a substat (`arg.subStat(n)`) without changing method counts.

- [ ] **Step 5: Run the test to verify it passes**

Run: `./gradlew :tools:stat:test --tests "io.github.jmltoolkit.stat.SpecLinesTest"`
Expected: PASS (2 tests).

- [ ] **Step 6: Commit**

```bash
git add tools/stat/src/main/kotlin/io/github/jmltoolkit/stat/SpecLinesAnalyzer.kt tools/stat/src/main/kotlin/io/github/jmltoolkit/stat/JmlStatisticsReporter.kt tools/stat/src/test/kotlin/io/github/jmltoolkit/stat/SpecLinesTest.kt
git commit -m "feat(stat): count specification lines"
```

---

### Task 3: Disjunct and complexity metrics in the reporter

**Files:**
- Modify: `tools/stat/src/main/kotlin/io/github/jmltoolkit/stat/JmlStatisticsReporter.kt`
- Create: `tools/stat/src/main/kotlin/io/github/jmltoolkit/stat/Disjuncts.kt`
- Test: `tools/stat/src/test/kotlin/io/github/jmltoolkit/stat/SpecMetricsTest.kt`

**Interfaces:**
- Consumes: `SpecComplexityAnalyzer`, new keys, `JmlClauseKeyword`.
- Produces: `internal fun topLevelDisjuncts(expression: Expression): Int`; `internal fun Statistics.addComplexity(c: SpecComplexity)`; `internal fun Statistics.addDisjuncts(keyword: JmlClauseKeyword, expression: Expression)`.

- [ ] **Step 1: Write the failing test**

```kotlin
package io.github.jmltoolkit.stat

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class SpecMetricsTest {
    @Test
    fun `counts top-level disjuncts`() {
        val stats = stats(
            """
            class A {
                /*@ requires a > 0 || b > 0 || c > 0;
                    ensures \result > 0 && (\result == a || \result == b);
                @*/
                int f(int a, int b, int c) { return a; }
            }
            """.trimIndent()
        )
        assertThat(stats[StatisticKey.REQUIRES_DISJUNCTS]).isEqualTo(3)
        assertThat(stats[StatisticKey.MAX_REQUIRES_DISJUNCTS]).isEqualTo(3)
        assertThat(stats[StatisticKey.ENSURES_DISJUNCTS]).isEqualTo(1)
    }

    @Test
    fun `aggregates complexity and max depth`() {
        val stats = stats(
            """
            class A {
                /*@ requires (\forall int i; i >= 0 ==> (\exists int j; j > i));
                    ensures (\forall int k; k > 0);
                @*/
                int f() { return 0; }
            }
            """.trimIndent()
        )
        assertThat(stats[StatisticKey.totalQuantifiers]).isEqualTo(3)
        assertThat(stats[StatisticKey.QUANTIFIER_MAX_DEPTH]).isEqualTo(2)
        assertThat(stats[StatisticKey.QUANTIFIER_ALTERNATIONS]).isEqualTo(1)
        assertThat(stats[StatisticKey.SPEC_COMPLEXITY]).isGreaterThan(0)
        assertThat(stats[StatisticKey.SPEC_NODES]).isGreaterThan(10)
    }

    @Test
    fun `includes jml statements and class expressions`() {
        val stats = stats(
            """
            class A {
                /*@ invariant x >= 0; @*/
                int x;
                void m(int x) {
                    /*@ assert x > 0; @*/
                }
            }
            """.trimIndent()
        )
        assertThat(stats[StatisticKey.SPEC_NODES]).isGreaterThan(0)
        assertThat(stats[StatisticKey.SPEC_COMPLEXITY]).isGreaterThan(0)
    }

    private fun stats(code: String): Statistics {
        val cu = com.github.javaparser.JavaParser(
            com.github.javaparser.ParserConfiguration().apply { setProcessJml(true) }
        ).parse(code).result.orElseThrow()
        val statistics = Statistics()
        JmlStatisticsReporter().visit(cu, statistics)
        return statistics.summary()
    }
}
```

- [ ] **Step 2: Run the test to verify it fails**

Run: `./gradlew :tools:stat:test --tests "io.github.jmltoolkit.stat.SpecMetricsTest"`
Expected: FAIL (disjunct/complexity keys are 0).

- [ ] **Step 3: Implement `topLevelDisjuncts` and the statistics helpers**

`topLevelDisjuncts` unwraps `EnclosedExpr`, sums both sides for `BinaryExpr.OR`, otherwise returns 1.

`Statistics.addComplexity`:

```kotlin
internal fun Statistics.addComplexity(c: SpecComplexity) {
    this[StatisticKey.QUANTIFIER_MAX_DEPTH] =
        maxOf(this[StatisticKey.QUANTIFIER_MAX_DEPTH], c.maxDepth)
    this[StatisticKey.QUANTIFIER_ALTERNATIONS] += c.alternations
    this[StatisticKey.QUANTIFIER_REBINDINGS] += c.rebindings
    this[StatisticKey.POLARITY_FLIPS] += c.polarityFlips
    this[StatisticKey.SPEC_NODES] += c.size
    this[StatisticKey.SPEC_COMPLEXITY] += c.score
}
```

`Statistics.addDisjuncts` maps `REQUIRES`/`REQUIRES_FREE`/`REQUIRES_REDUNDANTLY` to the requires keys and the ensures variants to the ensures keys; update sum and max.

- [ ] **Step 4: Hook into the visitor**

- `visit(JmlSimpleExprClause)`: add complexity for `n.expression`, add disjuncts for `n.kind.value`, then `super.visit`.
- `visit(JmlMultiExprClause)`: add complexity and disjuncts for every expression in `n.expressions`.
- `visit(JmlClassExprDeclaration)`: add complexity for `n.invariant`.
- `visit(JmlExpressionStmt)`: add complexity for `n.expression`, then `super.visit`.
- Do not add `totalQuantifiers` again; `visit(JmlQuantifiedExpr)` already does.

- [ ] **Step 5: Run the test to verify it passes**

Run: `./gradlew :tools:stat:test --tests "io.github.jmltoolkit.stat.SpecMetricsTest"`
Expected: PASS (3 tests).

- [ ] **Step 6: Commit**

```bash
git add tools/stat/src/main/kotlin/io/github/jmltoolkit/stat/Disjuncts.kt tools/stat/src/main/kotlin/io/github/jmltoolkit/stat/JmlStatisticsReporter.kt tools/stat/src/test/kotlin/io/github/jmltoolkit/stat/SpecMetricsTest.kt
git commit -m "feat(stat): add disjunct and complexity metrics"
```

---

### Task 4: Model-method usage and unused models

**Files:**
- Create: `tools/stat/src/main/kotlin/io/github/jmltoolkit/stat/ModelMethodUsage.kt`
- Modify: `tools/stat/src/main/kotlin/io/github/jmltoolkit/stat/JmlStatisticsReporter.kt`
- Test: `tools/stat/src/test/kotlin/io/github/jmltoolkit/stat/ModelMethodUsageTest.kt`

**Interfaces:**
- Consumes: `TypeDeclaration`, `MethodDeclaration`, `MethodCallExpr`, `Modifier.DefaultKeyword.JML_MODEL`.
- Produces:
  ```kotlin
  internal data class ModelMethodUsage(val definitions: Int, val usages: Int, val unused: Int)
  internal object ModelMethodUsageAnalyzer {
      fun analyze(type: TypeDeclaration<*>): ModelMethodUsage
  }
  ```

- [ ] **Step 1: Write the failing test**

```kotlin
package io.github.jmltoolkit.stat

import com.github.javaparser.JavaParser
import com.github.javaparser.ParserConfiguration
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class ModelMethodUsageTest {
    @Test
    fun `counts model methods and spec usages`() {
        val stats = stats(
            """
            class A {
                /*@ model_behavior
                    requires true;
                    ensures \result > 0;
                    model int m() { return 1; }
                @*/
                /*@ requires m() > 0; @*/
                int f() { return 1; }
            }
            """.trimIndent()
        )
        assertThat(stats[StatisticKey.totalModelMethods]).isEqualTo(1)
        assertThat(stats[StatisticKey.MODEL_METHOD_USAGES]).isEqualTo(1)
        assertThat(stats[StatisticKey.UNUSED_MODEL_METHODS]).isEqualTo(0)
    }

    @Test
    fun `unused model methods are counted`() {
        val stats = stats(
            """
            class A {
                /*@ model_behavior
                    requires true;
                    ensures \result > 0;
                    model int m() { return 1; }
                @*/
                int f() { return 1; }
            }
            """.trimIndent()
        )
        assertThat(stats[StatisticKey.UNUSED_MODEL_METHODS]).isEqualTo(1)
    }

    @Test
    fun `java body calls do not count as spec usages`() {
        val stats = stats(
            """
            class A {
                /*@ model_behavior
                    requires true;
                    ensures \result > 0;
                    model int m() { return 1; }
                @*/
                int f() { return m(); }
            }
            """.trimIndent()
        )
        assertThat(stats[StatisticKey.MODEL_METHOD_USAGES]).isEqualTo(0)
        assertThat(stats[StatisticKey.UNUSED_MODEL_METHODS]).isEqualTo(1)
    }

    private fun stats(code: String): Statistics {
        val cu = JavaParser(ParserConfiguration().apply { setProcessJml(true) }).parse(code).result.orElseThrow()
        val statistics = Statistics()
        JmlStatisticsReporter().visit(cu, statistics)
        return statistics.summary()
    }
}
```

- [ ] **Step 2: Run the test to verify it fails**

Run: `./gradlew :tools:stat:test --tests "io.github.jmltoolkit.stat.ModelMethodUsageTest"`
Expected: FAIL (usage keys are 0).

- [ ] **Step 3: Implement the analyzer**

- `modelMethods = type.findAll(MethodDeclaration::class.java).filter { it.hasModifier(Modifier.DefaultKeyword.JML_MODEL) && nearestType(it) === type }` (model methods live inside `JmlMethodDeclaration`, so `type.methods` does not see them).
- `modelNames = modelMethods.map { it.nameAsString }.toSet()`.
- `calls = type.findAll(MethodCallExpr::class.java).filter { call -> call.nameAsString in modelNames && inJml(call) && nearestType(call) === type }`.
- `inJml`: walk parents; true if any `javaClass.packageName.startsWith("com.github.javaparser.ast.jml")` **and** no `BlockStmt`/`MethodDeclaration`/`ConstructorDeclaration` lies between the call and that JML node (model-method bodies and Java bodies are code, not specifications).
- `nearestType`: nearest `TypeDeclaration<*>` ancestor.
- `definitions = modelMethods.size`; `usages = calls.size`; `unused = modelMethods.count { m -> calls.none { it.nameAsString == m.nameAsString } }`.

- [ ] **Step 4: Hook into `visit(ClassOrInterfaceDeclaration)`**

After `s.inc(TOTALCLASSES)`:

```kotlin
val usage = ModelMethodUsageAnalyzer.analyze(n)
s[StatisticKey.MODEL_METHOD_USAGES] = usage.usages
s[StatisticKey.UNUSED_MODEL_METHODS] = usage.unused
```

`totalModelMethods` remains the definitions count from `visit(MethodDeclaration)`.

- [ ] **Step 5: Run the test to verify it passes**

Run: `./gradlew :tools:stat:test --tests "io.github.jmltoolkit.stat.ModelMethodUsageTest"`
Expected: PASS (3 tests).

- [ ] **Step 6: Commit**

```bash
git add tools/stat/src/main/kotlin/io/github/jmltoolkit/stat/ModelMethodUsage.kt tools/stat/src/main/kotlin/io/github/jmltoolkit/stat/JmlStatisticsReporter.kt tools/stat/src/test/kotlin/io/github/jmltoolkit/stat/ModelMethodUsageTest.kt
git commit -m "feat(stat): track model method usages"
```

---

### Task 5: Shared row output, JSON, CSV, and `--column`

**Files:**
- Modify: `tools/stat/src/main/kotlin/io/github/jmltoolkit/stat/StatisticOutput.kt`
- Create: `tools/stat/src/main/kotlin/io/github/jmltoolkit/stat/StatisticsJsonOutput.kt`
- Create: `tools/stat/src/main/kotlin/io/github/jmltoolkit/stat/StatisticsCsvOutput.kt`
- Modify: `tools/cli/src/main/kotlin/io/github/jmltoolkit/cli/StatCommand.kt`
- Test: `tools/stat/src/test/kotlin/io/github/jmltoolkit/stat/StatisticsJsonCsvOutputTest.kt`

**Interfaces:**
- Consumes: `StatisticOutput`, `Statistics`, `StatisticKey`.
- Produces:
  ```kotlin
  data class StatisticRow(val type: String, val name: String, val values: Map<String, Any>)
  abstract class CollectingStatisticOutput(statSelect: Set<String>?) : StatisticOutput(statSelect)
  class StatisticsJsonOutput(out: PrintWriter, statSelect: Set<String>?) : CollectingStatisticOutput(statSelect)
  class StatisticsCsvOutput(out: PrintWriter, statSelect: Set<String>?) : CollectingStatisticOutput(statSelect)
  ```

- [ ] **Step 1: Write the failing output test**

```kotlin
package io.github.jmltoolkit.stat

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test
import java.io.PrintWriter
import java.io.StringWriter

class StatisticsJsonCsvOutputTest {
    private fun stats(): Statistics {
        val s = Statistics()
        s[StatisticKey.SPEC_LINES] = 3
        s[StatisticKey.totalModelMethods] = 2
        s[StatisticKey.UNUSED_MODEL_METHODS] = 1
        s[StatisticKey.REQUIRES_DISJUNCTS] = 2
        return s
    }

    private fun renderJson(columns: Set<String>? = null): String {
        val sw = StringWriter()
        val out = StatisticsJsonOutput(PrintWriter(sw), columns)
        out.start()
        out.reportLine("C", "A \"quoted\", name", stats())
        out.end()
        return sw.toString()
    }

    @Test
    fun `json contains selected columns and escapes names`() {
        val json = renderJson(setOf("SPEC_LINES"))
        assertThat(json).contains("\"TYPE\": \"C\"")
        assertThat(json).contains("\"NAME\": \"A \\\"quoted\\\", name\"")
        assertThat(json).contains("\"SPEC_LINES\": 3")
        assertThat(json).doesNotContain("REQUIRES_DISJUNCTS")
    }

    @Test
    fun `json derives used model share`() {
        val json = renderJson(null)
        assertThat(json).contains("\"MODEL_METHOD_USED_SHARE\": 50")
    }

    @Test
    fun `csv quotes fields and keeps type and name`() {
        val sw = StringWriter()
        val out = StatisticsCsvOutput(PrintWriter(sw), setOf("SPEC_LINES"))
        out.start()
        out.reportLine("C", "A, B", stats())
        out.end()
        assertThat(sw.toString()).isEqualTo(
            "TYPE,NAME,SPEC_LINES\n\"C\",\"A, B\",3\n"
        )
    }
}
```

- [ ] **Step 2: Run the test to verify it fails**

Run: `./gradlew :tools:stat:test --tests "io.github.jmltoolkit.stat.StatisticsJsonCsvOutputTest"`
Expected: FAIL to compile (output classes unresolved).

- [ ] **Step 3: Refactor to a collecting base**

Add `StatisticRow`. Move `StatisticsTxtOutput`'s row/column collection into `CollectingStatisticOutput`:

- `reportLine` stores `TYPE`, `NAME`, all `summary.data()` values keyed by `key.name`.
- Add derived `MODEL_METHOD_USED_SHARE` when `totalModelMethods > 0`.
- `columns()` = `TYPE`, `NAME`, then all other keys filtered by `statSelect` (case-insensitive), sorted.
- `textValue(key, value)`: use `StatisticKeys.keys[key]?.toString(value)` when available, else `value.toString()`.
- `StatisticsTxtOutput` renders the existing table from these rows.

- [ ] **Step 4: Implement JSON and CSV**

JSON: array of objects, two-space pretty print, keys `TYPE`, `NAME`, then selected columns; escape `"`, `\`, `\n`, `\r`, `\t`; numbers unquoted. Start `[\n`, end `\n]\n`, rows separated by `,\n`.

CSV: header line, then one row per statistic row; quote string fields and double embedded quotes; leave numeric values unquoted. `TYPE`/`NAME` are always present.

- [ ] **Step 5: Wire `StatCommand`**

```kotlin
val columns = selectedColumns.map { it.trim() }.filter { it.isNotEmpty() }.toSet().takeIf { it.isNotEmpty() }

when (textOutput) {
    OutputFormat.TEXT -> runOutput(StatisticsTxtOutput(PrintWriter(System.out), columns))
    OutputFormat.JSON -> runOutput(StatisticsJsonOutput(PrintWriter(System.out), columns))
    OutputFormat.CSV -> runOutput(StatisticsCsvOutput(PrintWriter(System.out), columns))
    OutputFormat.XML -> generateXmlOutput(nodes, config)
}
```

with:

```kotlin
private fun runOutput(output: StatisticOutput) {
    output.start()
    output.run(rootStats, nodes.toList())
    output.end()
}
```

`rootStats` and `nodes` must be fields or parameters of the helper; keep the helper local to `run()` if preferred.

Keep the XML branch as-is.

- [ ] **Step 6: Run the test to verify it passes**

Run: `./gradlew :tools:stat:test --tests "io.github.jmltoolkit.stat.StatisticsJsonCsvOutputTest"`
Expected: PASS (3 tests).

- [ ] **Step 7: Run the existing stat tests**

Run: `./gradlew :tools:stat:test`
Expected: all pass, including `StatisticsTxtOutputTest`.

- [ ] **Step 8: Commit**

```bash
git add tools/stat/src/main/kotlin/io/github/jmltoolkit/stat/StatisticOutput.kt tools/stat/src/main/kotlin/io/github/jmltoolkit/stat/StatisticsJsonOutput.kt tools/stat/src/main/kotlin/io/github/jmltoolkit/stat/StatisticsCsvOutput.kt tools/cli/src/main/kotlin/io/github/jmltoolkit/cli/StatCommand.kt tools/stat/src/test/kotlin/io/github/jmltoolkit/stat/StatisticsJsonCsvOutputTest.kt
git commit -m "feat(stat): add JSON and CSV outputs and column filtering"
```

---

### Task 6: CLI shell test, docs, changelog, and final verification

**Files:**
- Create: `tools/cli/shell-tests/stat/json.txt`
- Create: `tools/cli/shell-tests/stat/Example.java`
- Modify: `jmltk-changelog.md`
- Modify: `/home/weigl/work/jmltoolkit.github.io/content/tools/stat/_index.md`

- [ ] **Step 1: Add the shell fixture and test**

`Example.java`:

```java
public class Example {
    /*@ requires x > 0; ensures \result > 0; @*/
    int f(int x) { return x; }
}
```

`json.txt` (generate the expected output with the installed CLI after the implementation):

```text
---
run: tools/cli/build/install/jmltk/bin/jmltk stat -t json --column SPEC_LINES tools/cli/shell-tests/stat/Example.java
ignoreStderr: true
---
<Generate this fixture with the installed CLI after Task 5; paste the command's exact stdout.>
```

- [ ] **Step 2: Build and run the shell test**

```bash
./gradlew :tools:cli:installDist
python3 scripts/shelltester.py tools/cli/shell-tests/stat
```

Expected: `stat/help.txt` and `stat/json.txt` pass.

- [ ] **Step 3: Add the changelog entry**

Under `Unreleased`/`Added`:

```markdown
- `tools/stat`: new AST-only specification metrics — `SPEC_LINES`, `SPEC_NODES`, `SPEC_COMPLEXITY`, top-level requires/ensures disjuncts, quantifier depth/alternations/rebindings/polarity flips, and model-method usages/unused models; `jmltk stat` now also supports `-t json`/`-t csv` and a working `--column` filter.
```

Append the 9-character hash of the commit produced by Task 5 in parentheses, marked as a feature-branch hash for `weigl/stat-spec-metrics`.

- [ ] **Step 4: Update the docs page**

In `/home/weigl/work/jmltoolkit.github.io/content/tools/stat/_index.md`, document the new columns, the complexity formula, the model-usage heuristic, and `-t json`/`-t csv` examples.

- [ ] **Step 5: Run the final gates**

```bash
./gradlew :tools:stat:test :tools:cli:compileKotlin spotlessCheck
python3 scripts/shelltester.py tools/cli/shell-tests/stat
```

Expected: all green.

- [ ] **Step 6: Commit**

```bash
git add tools/cli/shell-tests/stat jmltk-changelog.md
git commit -m "docs(stat): document specification metrics"
```

---

## Self-Review Notes

- Spec coverage: keys/complexity (Task 1), spec lines (Task 2), disjuncts/complexity integration (Task 3), model usage (Task 4), output/CLI (Task 5), shell/docs/changelog (Task 6).
- Types consistent: `SpecComplexity`, `SpecLinesAnalyzer.analyze`, `ModelMethodUsage`, `CollectingStatisticOutput`, `StatisticRow`.
- Review Focus tests live in `SpecLinesTest` (double counting), `SpecMetricsTest`/`SpecComplexityTest` (aggregation), `StatisticsJsonCsvOutputTest` (filter/escaping), `ModelMethodUsageTest` (attribution).
- XML deliberately unchanged.
