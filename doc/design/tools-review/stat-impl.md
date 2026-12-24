# tools/stat Review-Fix Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Make statistics correct and crash-free across XML/TEXT/JSON/CSV, reconcile model-method rows, and fix `SPEC_LINES` ownership.

**Architecture:** Keep `JmlStatisticsReporter` + `Statistics` + output classes. Replace the fragile legacy `ExpressionComplexity` visitor with explicit per-node cost accumulation, teach row output about `JmlMethodDeclaration`, make `SpecLinesAnalyzer` assign unique line ownership, and tighten key registry/output escaping/state.

**Tech Stack:** Kotlin, JavaParser/JML AST, JUnit 5 + Truth/AssertJ.

**Spec:** `doc/design/tools-review.md` (section `stat`).

## Global Constraints

- JDK 21; `./gradlew` only.
- Output formats (TEXT/JSON/CSV/XML) remain stable in shape; column names/keys stay compatible.
- Every task ends green on `:tools:stat:test` + `:tools:cli:test` where output changes, `spotlessCheck`, one commit (`fix(stat): …`).

## Review Focus

1. `requires s == "abc";` / `s.equals("a")` / `this.x > 0` in XML mode — no NPE, deterministic numeric complexity (Task 1).
2. Model method in a class — text/JSON/CSV include a method row and class totals equal sum of rows (Task 2).
3. One JML comment containing a class invariant and a method `requires` — spec lines counted once (Task 3).
4. `keepJmlDocs=false` parser — documented/validated behavior, not silent divergence (Task 3).
5. `Statistics()["TOTAL_METHODS"]` on a fresh JVM — returns `0` or documented non-null default (Task 5).

---

### Task 1: Rewrite `ExpressionComplexity` as an explicit accumulating visitor

Covers STAT-H1 (and `StatVisitor.kt` crash path).

**Files:**
- Modify: `tools/stat/src/main/kotlin/io/github/jmltoolkit/stat/StatVisitor.kt`
- Modify: `tools/stat/src/main/kotlin/io/github/jmltoolkit/stat/ExpressionCosts.kt`
- Test: `tools/stat/src/test/kotlin/io/github/jmltoolkit/stat/StatVisitorRefiningTest.kt` (or new
  `ExpressionComplexityTest.kt`)

**Interfaces:** `ExpressionComplexity` overrides every expression node used in tests, returns `Int`
cost with children summed, uses operator-specific `ExpressionCosts` fields (`plus`, `minus`, `times`,
`div`, `rem`, `and`, `or`, comparison, call, index...), handles `StringLiteralExpr`, `ThisExpr`,
`FieldAccessExpr`, `ObjectCreationExpr`, `LongLiteralExpr`, `NullLiteralExpr`, `JmlLetExpr` body+inits,
`JmlQuantifiedExpr` domain+filter+body, `JmlMultiCompareExpr` operands; no `requireNonNull`/null unbox.

- [ ] **Step 1: Write failing tests** running XML/visitor path over expressions using string literal,
  field access, `this.x`, `new Object()`, method call, each binary operator, and nested JML shapes;
  assert exact costs and no exception.
- [ ] **Step 2: Run `./gradlew :tools:stat:test --tests "*ExpressionComplexity*"` → FAIL.**
- [ ] **Step 3: Implement** explicit visitors/summing helpers; map each `BinaryExpr.Operator` to its
  cost; remove unused costs or use them.
- [ ] **Step 4: Run tests → PASS.**
- [ ] **Step 5: Commit** `fix(stat): make expression complexity exhaustive and crash-free`.

---

### Task 2: Report model methods and reconcile class totals

Covers STAT-H2.

**Files:**
- Modify: `tools/stat/src/main/kotlin/io/github/jmltoolkit/stat/StatisticOutput.kt`
- Modify: `tools/stat/src/main/kotlin/io/github/jmltoolkit/stat/JmlStatisticsReporter.kt`
- Test: `JmlStatisticsReporterTest.kt` / new output test

**Interfaces:** row collection unwraps `JmlMethodDeclaration` and reports its inner `MethodDeclaration`
with stats; wrapper `subStat` ownership fixed so inner method holds totals; `--column` applies to model
rows (`MODEL_METHOD_USED_SHARE`).

- [ ] **Step 1: Write failing test**: parse class with `model int m() { return 1; }` and `int f()`;
  assert both method rows exist with expected counts and class `TOTAL_METHODS == 2` equals row count.
- [ ] **Step 2: Run to confirm failure.**
- [ ] **Step 3: Implement** unwrapping in `report(type)`/row builder; ensure reporter attaches stats to
  inner method (or redirect wrapper stats), preserving class totals.
- [ ] **Step 4: Run tests → PASS.**
- [ ] **Step 5: Commit** `fix(stat): include model-method rows in all outputs`.

---

### Task 3: Fix `SPEC_LINES` ownership and parser-doc dependency

Covers STAT-H3, STAT-M1.

**Files:**
- Modify: `tools/stat/src/main/kotlin/io/github/jmltoolkit/stat/SpecLinesAnalyzer.kt`
- Modify: `JmlStatisticsReporter.kt` (CU owner handling/validation)
- Test: `SpecLinesTest.kt`

**Interfaces:**
- Collect line intervals per owner, merge overlapping ranges globally, assign each line once (nearest
  owner rule documented) before expanding with `JmlDoc` ranges.
- Reporter validates/documents `keepJmlDocs`: either compute comment ranges without relying on
  `JmlDoc`, or fail with clear message when docs absent; apply CU-owned intervals to CU stats.

- [ ] **Step 1: Write failing tests** for mixed-owner comment example expecting `SPEC_LINES == 3`;
  default-parser (`keepJmlDocs=false`) produces same count or documented error; CU-owned standalone
  comment counted.
- [ ] **Step 2: Run to confirm failure.**
- [ ] **Step 3: Implement** interval merging + owner assignment; handle CU owner; update KDoc.
- [ ] **Step 4: Run tests → PASS.**
- [ ] **Step 5: Commit** `fix(stat): avoid double-counting shared JML comment lines`.

---

### Task 4: Fix XML/statistics traversal gaps

Covers STAT-M2, STAT-M3, STAT-M4.

**Files:**
- Modify: `StatVisitor.kt`, `JmlStatisticsReporter.kt`, `Statistics.kt`, `StatisticKey.kt`
- Test: `StatVisitorRefiningTest.kt`, `JmlStatisticsReporterTest.kt`

**Interfaces:**
- XML behavior attribute uses resolved behavior symbol text (not `Optional[...]`); missing storage/range
  handled with stable fallback.
- `visit(FieldDeclaration)` calls `super.visit`/visits modifiers and annotations.
- `JmlRepresentsDeclaration` increments `JML_BODY_DECLARATION`; accessible declarations analyzed by
  `SpecComplexityAnalyzer`.

- [ ] **Step 1: Write failing tests** parsing string CU (no storage) in XML mode, field with
  `public model` modifiers, `represents`/`accessible` counts and complexity.
- [ ] **Step 2: Run to confirm failure.**
- [ ] **Step 3: Implement** fixes; remove dead `StatVisitor` stubs/commented code (STAT-L1) while here.
- [ ] **Step 4: Run tests → PASS.**
- [ ] **Step 5: Commit** `fix(stat): repair XML attributes and field/class-level statistics`.

---

### Task 5: Eager, normalized, thread-safe key registry and typed statistics

Covers STAT-M5, STAT-M6.

**Files:**
- Modify: `StatisticKey.kt`, `Statistics.kt`, `StatisticOutput.kt`
- Test: new `StatisticsTest.kt`

**Interfaces:**
- All built-in keys registered eagerly at class init (no reliance on nested object initialization);
  `Statistics.get(String)` normalizes via `StatisticKeys.normalize`; parameterized keys register only
  after their name is initialized; registry synchronized/immutable snapshot.
- `Statistics.plus` only aggregates present keys or uses per-key identity; remove dead `DoubleSumKey`;
  generic `set`/`get` overloads.

- [ ] **Step 1: Write failing tests** fresh-JVM string lookup, case-insensitive name, malformed
  parameterized key init, plus with sparse maps, wrong-type storage compile rejection.
- [ ] **Step 2: Run to confirm failure.**
- [ ] **Step 3: Implement** eager registration list, normalize lookup, synchronized registry, presence-
  aware aggregation, typed operators.
- [ ] **Step 4: Run tests → PASS.**
- [ ] **Step 5: Commit** `fix(stat): make statistic key registry deterministic and additive`.

---

### Task 6: Output robustness, exact tests, docs, cleanup

Covers STAT-M7, STAT-L2, STAT-L3, STAT-L4, STAT-L5.

**Files:**
- Modify: `StatisticOutput.kt`, `StatisticsJsonOutput.kt`, `StatisticKey.kt`, `SpecComplexity.kt`,
  `StatVisitor.kt`
- Test: `StatisticsTxtOutputTest.kt`, `SpecComplexityTest.kt`, `SpecMetricsTest.kt`, new JSON/CSV
  escaping test; move resource usage to classpath.

**Interfaces:**
- JSON keys escaped; printf format avoided for dynamic column names (padding helper); `Locale.ROOT` for
  digit formatting; `run` clears/guards state; `withIndent` uses `try/finally`.
- Tests assert exact counts and absence of `Optional`/`null` artifacts; remove debug prints; split XML
  traversal gaps or document legacy limitations.

- [ ] **Step 1: Write failing/coverage tests** for special keys, locale, repeated `run`, CSV/JSON
  escaping, exact complexity metrics, missing XML nesting; remove `assume`/substring-only checks.
- [ ] **Step 2: Run to confirm failure** where behavior is wrong.
- [ ] **Step 3: Implement** escaping/locale/state fixes; remove dead code/polarity parameter fix; add
  KDoc on public stat APIs.
- [ ] **Step 4: Run** `./gradlew :tools:stat:test spotlessCheck` → PASS.
- [ ] **Step 5: Commit** `fix(stat): harden outputs and make metric tests exact`.

## Parallel-review addenda

- Task 2/4: cover model-method usage for non-class types and accessible/proof-script expressions.
