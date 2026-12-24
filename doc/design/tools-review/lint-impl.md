# tools/lint Review-Fix Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Eliminate false positives/crashes on valid JML, make diagnostics/SARIF accurate, and add exact rule tests.

**Architecture:** Keep the facade + `ServiceLoader` rule API. Fix message formatting at the single reporter point, fix each broken rule's symbol-resolution/guard logic, derive allowed clause sets from the parser's `ContractType`, and surface internal rule failures instead of silently logging them.

**Tech Stack:** Kotlin, JavaParser/JML AST, ServiceLoader, JUnit 5, Truth/AssertJ.

**Spec:** `doc/design/tools-review.md` (section `lint`).

## Global Constraints

- JDK 21; `./gradlew` only.
- Existing rule IDs/categories stay stable where tests/config depend on them; new diagnostics follow
  `JML-<AREA>-<n>`.
- Tests must fail on parse/internal-linter errors; no `Assumptions.assumeTrue(parse.isSuccessful)` as a
  way to hide broken fixtures.
- Every task ends green on `:tools:lint:test` + `spotlessCheck`, one commit (`fix(lint): …`).

## Review Focus

1. `//@ assignable \nothing;` / `\everything` — no `UnsolvedSymbolException`, no abort (Task 3).
2. `//@ set rep = x;` — not reported as impure (Task 5).
3. `assignable_free` and `determines` — accepted as valid clauses (Task 4).
4. Fresh local ghost variable in a method — not reported as duplicate (Task 2).
5. Any finding with `%s` args — message contains actual clause/variable text (Task 1).

---

### Task 1: Fix message formatting and assert rendered messages

Covers LINT-H1.

**Files:**
- Modify: `tools/lint/src/main/kotlin/io/github/jmltoolkit/lint/LintProblemReporter.kt`
- Test: `tools/lint/src/test/kotlin/LinterTest.kt` (or new `LintProblemReporterTest.kt`)

**Interfaces:** `report(...)` formats with `String.format(Locale.ROOT, message, *args)`; no message
contains `[Ljava.lang.Object;`.

- [ ] **Step 1: Write failing test** invoking a rule with args (`trivial formula` and duplicate ghost
  name) asserting exact message text and absence of `[Ljava.lang.Object;`.
- [ ] **Step 2: Run `./gradlew :tools:lint:test --tests "*LintProblemReporterTest*"` → FAIL.**
- [ ] **Step 3: Implement** spread formatting + `Locale.ROOT`.
- [ ] **Step 4: Run tests → PASS.**
- [ ] **Step 5: Commit** `fix(lint): format diagnostic arguments correctly`.

---

### Task 2: Fix `OverridingLocalNamesInGhost` resolution

Covers LINT-H2.

**Files:**
- Modify: `tools/lint/src/main/kotlin/io/github/jmltoolkit/lint/rules/OverridingLocalNamesInGhost.kt`
- Test: `LinterTest.kt` / new rule test + fixture

**Interfaces:** Resolve name in enclosing Java scope (attach/query enclosing block/method context or
exclude declarations owned by the ghost variable itself); unresolved names skip with debug log;
resolution exceptions caught per reference (no rule abort).

- [ ] **Step 1: Write failing tests:** fresh ghost local `q = ...` produces no problem; ghost local
  shadowing parameter/local produces exactly one problem with correct message/location.
- [ ] **Step 2: Run to confirm failure (current reports fresh `q`).**
- [ ] **Step 3: Implement** scope-aware resolution and exception guard; update KDoc.
- [ ] **Step 4: Run tests → PASS.**
- [ ] **Step 5: Commit** `fix(lint): stop flagging fresh ghost locals as duplicates`.

---

### Task 3: Harden `AssignableValidator` for valid frame expressions

Covers LINT-H3.

**Files:**
- Modify: `tools/lint/src/main/kotlin/io/github/jmltoolkit/lint/rules/AssignableValidator.kt`
- Test: `LinterTest.kt`, fixture `tools/lint/src/test/resources/Locsets.java`

**Interfaces:** Handle `\nothing`, `\strictly_nothing`, `\everything` before resolution; handle
`ThisExpr`, `FieldAccessExpr`, `ArrayAccessExpr` wildcard/range; catch resolution exceptions and report
or skip with diagnostic; call `super.visit`; remove dead `Emptiness` domain.

- [ ] **Step 1: Write failing tests**: clause with `\nothing` followed by `a[0]` in same CU must not
  log internal error and must still check `a[0]`; `this` field frame and qualified `obj.f` do not error.
- [ ] **Step 2: Run to confirm failure (`UnsolvedSymbolException`).**
- [ ] **Step 3: Implement** special-literal fast path, expression-type dispatch, guarded resolution,
  `super.visit`, removed dead code.
- [ ] **Step 4: Run tests → PASS.**
- [ ] **Step 5: Commit** `fix(lint): support special frame literals and receiver forms in assignable checks`.

---

### Task 4: Derive allowed clauses from parser contract metadata

Covers LINT-H4.

**Files:**
- Modify: `tools/lint/src/main/kotlin/io/github/jmltoolkit/lint/rules/AllowedJmlClauses.kt`
- Test: `LinterTest.kt`, fixture `AllowedJmlClauses.java`

**Interfaces:** Allowed clause kinds derived from `JmlClauseKeyword`/`ContractType` (or one shared
table listing `ASSIGNABLE_FREE`, `DECREASING_REDUNDANTLY`, `DETERMINES`/`SEPARATES` loop variants).
`currentlyAllowed` removed; `BLOCK`/`LOOP` sets deduplicated via helper.

- [ ] **Step 1: Update test** to assert `assignable_free` in constructor/method and `determines`/
  `decreasing_redundantly` in appropriate contexts produce no findings; assert truly invalid clause
  still reported.
- [ ] **Step 2: Run to confirm failure.**
- [ ] **Step 3: Implement** clause table from parser metadata (compile-time exhaustive where possible).
- [ ] **Step 4: Run tests → PASS.**
- [ ] **Step 5: Commit** `fix(lint): accept valid JML clauses in allowed-clause rule`.

---

### Task 5: Fix `PurityValidator` for `set`, messages, resolution, signals

Covers LINT-H5.

**Files:**
- Modify: `tools/lint/src/main/kotlin/io/github/jmltoolkit/lint/rules/PurityValidator.kt`
- Test: rule test + fixture

**Interfaces:** `JmlExpressionStmt` with `JmlStmtKind.SET` is allowed (check only RHS purity);
assignment diagnostic sets `text = ASSIGNMENT_NOT_PURE`; `MethodCallExpr.resolve()` exceptions handled
(structured unknown/unsupported); include `JmlSignalsClause` in checked clauses; KDoc example corrected.

- [ ] **Step 1: Write failing tests:** `//@ set rep = x;` produces no finding; `requires x = 2;` message
  contains meaningful text not `"null"`; unresolved call does not abort rule; `signals (...) impure()`
  is reported.
- [ ] **Step 2: Run to confirm failure.**
- [ ] **Step 3: Implement** fixes.
- [ ] **Step 4: Run tests → PASS.**
- [ ] **Step 5: Commit** `fix(lint): allow ghost set statements and harden purity checks`.

---

### Task 6: Fix problem metadata, SARIF conversion, and facade error/sort behavior

Covers LINT-M2, LINT-M3, LINT-M4, LINT-M11.

**Files:**
- Modify: `LintProblemMeta.kt`, `JmlLintingFacade.kt`, `LintProblem.kt`, `LintProblemReporter.kt`
- Modify: `tools/lint/build.gradle.kts`
- Test: new `SarifTest.kt`, `JmlLintingFacadeTest.kt`

**Interfaces:**
- `LintProblemMeta.create` passes ID as `ruleId`, category from meta (or `null`), location range.
- `asSarif(problems, ...)` maps `ERROR→error`, `WARN→warning`, `HINT→note`, emits valid `kind`
  (`fail`/omitted), populates `PhysicalLocation` (artifact URI + region from `TokenRange`) and
  consistent rule descriptors/IDs.
- `lint()` sorts null-safely (`compareBy(nullsLast())` on begin); internal rule failures produce
  `LintProblem` with `cause` or explicit error result, never only log.
- Align `violations`/`gson` dependency visibility; move `sarif-schema-2.1.0.json` into test resources
  or remove.

- [ ] **Step 1: Write failing tests** asserting `ruleId` on a nullity problem, sorting with a
  null-location problem, SARIF JSON levels/kind/location/rule IDs validated against schema, and thrown
  rule surfaced as failure.
- [ ] **Step 2: Run to confirm failure.**
- [ ] **Step 3: Implement** metadata/SARIF/facade changes; adjust build deps.
- [ ] **Step 4: Run tests → PASS.**
- [ ] **Step 5: Commit** `fix(lint): emit accurate metadata and schema-valid SARIF`.

---

### Task 7: Fix configuration flags and remaining rule logic

Covers LINT-M1, LINT-M5, LINT-M6, LINT-M7, LINT-M8, LINT-M9, LINT-M10.

**Files:**
- Modify: `JmlLintingConfig.kt`, `JmlLintingFacade.kt`
- Modify rules: `ResultVarCheck.kt`, `SignalsExceptionTypeCheck.kt`, `DefaultNullityValidator.kt`,
  `JmlDuplicateNamesValidator.kt`, `SpecVisibilityValidator.kt`, `LocsetEvaluator.kt`,
  `LocsetDomain.kt`, `AssignableLocsetValidator.kt`
- Tests: rule-specific test files/fixtures

**Interfaces:**
- `checkSpecVisibility=false` disables `SpecVisibilityValidator`; legacy unused flags removed/documented.
- `ResultVarCheck` uses return-type context stack across all method children (`super.visit`).
- Signals accepts `Throwable` and subtypes; ancestor computation guarded.
- Nullity checks cover constructors/enums/records/annotations, exact annotation name match, no duplicate
  ancestor conflicts, no mutable per-run fields when shared.
- Duplicate names compares full parameter types; checks constructor locals and annotation declarations.
- Visibility treats interface/annotation members as implicitly public; checks JML statements.
- Locset evaluator handles actual set-expression AST nodes, fixes lattice join/minus/toString,
  distinguishes `ALL_ARRAY_ELEMENTS`/`ALL_OBJECT_FIELDS`, uses structural index checks, passes ghost
  locset environment where feasible.

- [ ] **Step 1: Write failing tests** for each listed behavior (one test per bullet in its module test
  class, using exact problem IDs/counts).
- [ ] **Step 2: Run to confirm failures.**
- [ ] **Step 3: Implement** rule fixes incrementally, running the module tests after each group.
- [ ] **Step 4: Run `./gradlew :tools:lint:test` → PASS.**
- [ ] **Step 5: Commit** `fix(lint): correct remaining rule false positives and negatives`.

---

### Task 8: Test hardening, dead-code/service cleanup, packaging

Covers LINT-M12, LINT-L1, LINT-L2, LINT-L3, LINT-L4, LINT-L5, LINT-L6.

**Files:**
- Delete: dead validators `JavaContainsJmlConstruct.kt`, `MethodBodyHasNoContract.kt`,
  `JmlJavaNameClashes.kt`, stale `META-INF/services/com.github.jmlparser.lint.LintRule`
- Modify: `LinterTest.kt`, `EverythingWrong.java`, escapes in `AssignableLocsetValidator.kt`,
  package declarations/service entries to `io.github.jmltoolkit.lint.rules` or documented legacy names
- Add: `ExceptionVarCheck` tests, per-rule tests, `tools/lint/README.md` (or documented rule list)

**Interfaces:** no behavior change except corrected `\\nothing` message text and consistent rule names.

- [ ] **Step 1: Replace `assumeTrue`/print-only tests** with explicit parse assertions; add assertions
  for `everythingWrong` expected finding set, absence of `JML-GHOST-1` on fresh locals, exact
  `VALID`/`INVALID` formula values, absence of facade error logs.
- [ ] **Step 2: Remove dead code/stale resource; fix escaping; add missing tests and README.**
- [ ] **Step 3: Run** `./gradlew :tools:lint:test spotlessCheck` → PASS.
- [ ] **Step 4: Commit** `test(lint): assert exact findings and remove stale dead code`.

## Parallel-review addenda

- Task 7: add `FormulaEvaluator` tests/fixes for floating-point literal comparisons producing wrong
  truth values (`FormulaEvaluator.kt:223-244`); duplicate-name detection must respect lexical scope as
  well as parameter signatures.
