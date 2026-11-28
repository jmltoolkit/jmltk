# Further specification statistics (`:tools:stat`)

Issue: <https://github.com/jmltoolkit/jmltk/issues/47>
Date: 2026-11-28
Status: approved design, implementation pending
Module: `:tools:stat` (plus `:tools:cli` for JSON/CSV wiring)

## Goal

Extend the statistics computed by `JmlStatisticsReporter` with deterministic, AST-only metrics for specification size, disjunctive structure, quantifier complexity, and model-method usage, and expose them through the existing `jmltk stat` table as well as JSON and CSV.

## Non-goals

- Duplicate specification-expression detection (a list report is a separate feature).
- Unused non-model methods or semantic symbol resolution; model-method calls are matched by simple name.
- Extending the legacy XML path; XML stays on `StatVisitor`.
- A normalized 0–100 score. The score is additive and intentionally tunable.

## Metrics

All metrics are `StatisticKey` entries, so they aggregate through `Statistics.summary()` and appear in every row.

### Lines of spec

`SPEC_LINES` counts source lines covered by top-level JML regions:

- `JmlContract` (method/loop/block/statement contracts),
- `JmlClassLevelDeclaration` (`invariant`, `constraint`, `initially`, `axiom`, `represents`, `accessible`),
- root `JmlStatement`s (`assert`, `assume`, `ghost`, `set`, …),
- `JmlDoc` comments.

A node is a root when it has no counted JML ancestor. Line ranges are sorted and merged per owner; the owner is the nearest `MethodDeclaration`, `ConstructorDeclaration`, `JmlMethodDeclaration`'s method, or `TypeDeclaration`. This avoids counting nested clauses twice and attributes a contract to its method.

### Disjuncts

For each `requires`/`ensures` expression, `topLevelDisjuncts(e)` unwraps parentheses and splits only on top-level `||`:

- `x > 0` → 1
- `a || b || c` → 3
- `a && (b || c)` → 1

Keys: `REQUIRES_DISJUNCTS`, `ENSURES_DISJUNCTS` (sum), `MAX_REQUIRES_DISJUNCTS`, `MAX_ENSURES_DISJUNCTS` (max). `free`/`redundantly` variants count with their base kind.

### Quantifier complexity

For every clause expression, class-level expression, and JML statement expression, walk the AST and collect:

- `quantifiers`: number of `JmlQuantifiedExpr` nodes (the existing `totalQuantifiers` remains the aggregate count).
- `maxDepth`: deepest quantifier nesting.
- `alternations`: parent/child quantifier pairs where both are `\forall` or `\exists` and their binders differ (`\forall` inside `\exists`, `\exists` inside `\forall`).
- `rebindings`: quantified variable names already bound by an enclosing quantifier.
- `polarityFlips`: heuristic count of logical complement (`!`) and implication (`==>`) antecedent boundaries.
- `size`: number of AST nodes in the expression.

Keys: `QUANTIFIER_MAX_DEPTH` (max), `QUANTIFIER_ALTERNATIONS` (sum), `QUANTIFIER_REBINDINGS` (sum), `POLARITY_FLIPS` (sum), `SPEC_NODES` (sum), and `SPEC_COMPLEXITY` (sum).

The documented score is:

```
quantifiers*3 + maxDepth*2 + alternations*5 + rebindings*3 + polarityFlips*2 + ceil(size/10)
```

The weights live in one Kotlin object so they can be tuned without touching the visitor. The score is a heuristic, not a verification cost.

### Model methods

- `totalModelMethods` already counts declarations (methods with the JML `model` modifier); it remains the definition count.
- `MODEL_METHOD_USAGES`: `MethodCallExpr` nodes inside JML AST nodes whose simple name matches a model method declared in the same type.
- `UNUSED_MODEL_METHODS`: model methods whose simple name is never called from a spec.
- Derived `MODEL_METHOD_USED_SHARE`: `(definitions - unused) * 100 / definitions` per output row; no aggregation key is stored because percentages cannot be summed.

Calls are attributed to the caller's type; unused methods to the declaring type. Matching is by simple name, so overloads and external model methods are a documented heuristic.

## Output

### TEXT

`StatisticsTxtOutput` keeps its current layout; new keys become columns automatically. `--column` (currently parsed but ignored) filters columns case-insensitively.

### JSON

`-t json` writes an array of objects:

```json
[
  {"TYPE": "C", "NAME": "Example", "SPEC_LINES": 4, "SPEC_COMPLEXITY": 17, ...}
]
```

Counts are JSON numbers, text values strings. `TYPE`/`NAME` are always present; other fields follow `--column`.

### CSV

`-t csv` writes a header `TYPE,NAME,<columns>` and one row per statistic row, with RFC 4180 quoting.

### XML

Unchanged; `generateXmlOutput` remains the legacy `StatVisitor` path.

## Implementation outline

- `StatisticKey.kt`: new `IntSumKey`/`IntMaxKey` objects.
- `SpecComplexity.kt`: `SpecComplexity` data class, analyzer, and score weights.
- `SpecLinesAnalyzer.kt`: line-range roots, owner attribution, merge.
- `ModelMethodUsage.kt`: per-type definitions/usages/unused.
- `JmlStatisticsReporter.kt`: set `SPEC_LINES` per owner; add complexity/disjuncts in clause and class-expression visitors; add JML statement and constructor handling.
- `StatisticOutput.kt`: extract a shared collecting base `StatisticRow`; refactor TEXT; add `StatisticsJsonOutput` and `StatisticsCsvOutput`; derived model-share column.
- `StatCommand.kt`: wire `--column`, JSON, CSV.
- Tests: `SpecMetricsTest`, `SpecComplexityTest`, `ModelMethodUsageTest`, `StatisticsJsonCsvOutputTest`; one shell test `tools/cli/shell-tests/stat/json.txt`.
- Changelog and `content/tools/stat` docs.

## Testing strategy

Exact-count unit tests on small snippets for every metric and aggregation level (method and class/global). Output tests assert JSON/CSV shape and `--column` filtering. The shell test pins the CLI wiring for `-t json --column SPEC_LINES`. Existing `stat` tests must stay green.
