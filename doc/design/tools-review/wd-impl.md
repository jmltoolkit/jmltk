# tools/wd Review-Fix Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Make well-definedness checking exhaustive and sound on common JML/Java expressions, fix quantified/division SMT sorts, and give the facade a safe result contract.

**Architecture:** Keep `WDVisitorExpr` → SMT obligations → `WdFacade` Z3 query design. Replace implicit `GenericVisitorAdapter` behavior with explicit exhaustive visitors that never return null; thread a proper variable-binding translation context for quantifier values; align types/translators; change facade to a tri-state/enum result and handle solver errors/timeouts.

**Tech Stack:** Kotlin, JavaParser/JML AST, `tools/smt` translators/Solver/Z3, JUnit 5.

**Spec:** `doc/design/tools-review.md` (section `wd`).

## Global Constraints

- JDK 21; `./gradlew` only.
- Coordinate with `tools/smt` plan for `SmtQuery`/`JmlExpr2Smt`/`ArithmeticTranslator` fixes.
- Keep Z3-dependent tests skipped only when Z3 is truly unavailable; pure visitor tests must always run.
- Every task ends green on `:tools:wd:test` + `spotlessCheck`, one commit (`fix(wd): …`).

## Review Focus

1. `x / 2L`, `x == null`, `this.x > 0`, `s.equals("a")` — no NPE, correct WD obligations (Task 1).
2. `(\forall int i : a; i > 0)` and `\choose ... i > 0` — bound variable used in SMT, not free constant (Task 2).
3. `x / y`, `x % y` with resolver-less facade — sort-correct SMT query or structured unsupported (Task 3).
4. Solver timeout/error/unknown — distinct result, no exception/false "not well-defined" (Task 3).
5. `\let int x = 1 / 0; x > 0` — rejected as not well-defined (Task 1).

---

### Task 1: Complete and harden `WDVisitorExpr` coverage

Covers WD-H1, WD-H2, WD-H6, WD-M7, WD-M8, WD-M10, WD-M11, WD-M12, WD-M14.

**Files:**
- Modify: `tools/wd/src/main/kotlin/WDVisitor.kt`
- Test: `tools/wd/src/test/kotlin/WDVisitorRegressionTest.kt` (expand; solver-free WD predicate tests)
- Create: `tools/wd/src/test/kotlin/io/github/jmltoolkit/wd/WDVisitorExprTest.kt` after package move or
  keep existing package path per module convention.

**Interfaces:**
- Explicit override for every `Expression` node: literals (`LongLiteralExpr`, `NullLiteralExpr`,
  `StringLiteralExpr`, `ClassExpr` → true), `ConditionalExpr` (all branches), `ObjectCreationExpr`
  (receiver/type/args), `SwitchExpr` entries, `JmlMultiCompareExpr` all operands, `JmlBinaryInfixExpr`,
  `JmlMatchExpr`, `JmlSetComprehensionExpr`, `VariableDeclarationExpr`, `ArrayCreationExpr`
  (dimensions + optional initializer), `JmlLetExpr` (all initializers + body).
- No super-adapter null returns; `wd(e, arg)` threads `arg`; `ClassExpr` returns true; implication
  lowering clones operands instead of constructing nodes around existing children.
- Element-domain quantifier enforces documented non-null precondition.

- [ ] **Step 1: Write failing solver-free tests** calling `WDVisitorExpr`/predicate on each node kind
  asserting `BooleanLiteralExpr(true)`/formula shape without NPE; include `\let` initializer `1/0`
  expected `false` and `new int[n]` no longer crashes.
- [ ] **Step 2: Run `./gradlew :tools:wd:test` → FAIL.**
- [ ] **Step 3: Implement** explicit visitors with helper accumulator; remove dead `WDVisitor` or
  document; clone operands before reparenting.
- [ ] **Step 4: Run tests → PASS.**
- [ ] **Step 5: Commit** `fix(wd): cover all expression nodes without NPEs`.

---

### Task 2: Bind quantified variables in value translation and align sorts

Covers WD-H3, WD-M11, WD-M13 (partial).

**Files:**
- Modify: `WDVisitor.kt`
- Modify: `tools/smt/src/main/kotlin/io/github/jmltoolkit/smt/JmlExpr2Smt.kt` (expose bound-variable
  translation helper — coordinate with smt Task 2/4)
- Test: `WDVisitorRegressionTest.kt` / solver-backed test

**Interfaces:**
- `WDVisitorExpr` passes quantifier variable bindings through a `VariableStack`/translator context
  when translating filter/body values; computes `bodyValue` only for binders needing it (`\choose`).
- Binder type mapping uses translator's type mapping for arrays/reference types instead of catch→INT.
- Resolver-dependent method calls in translated values either use configured resolver or produce
  structured unsupported result, not exception.

- [ ] **Step 1: Write failing tests** for `\forall int i; ...; a[i] > 0` filter/body referencing bound
  variable and `\choose int i; true; i > 0`; assert generated SMT uses bound variable/valid sorts
  (semantic solver test where Z3 available; string/structural test otherwise).
- [ ] **Step 2: Run to confirm failure.**
- [ ] **Step 3: Implement** binding-aware translation and type mapping.
- [ ] **Step 4: Run tests → PASS.**
- [ ] **Step 5: Commit** `fix(wd): translate quantified values with bound variables`.

---

### Task 3: Facade result contract, error handling, sort consistency

Covers WD-H4, WD-H5, WD-M16, WD-L19.

**Files:**
- Modify: `tools/wd/src/main/kotlin/WdFacade.kt`
- Create: `WdBResult.kt` or inline sealed enum
- Modify: `WDVisitor.kt` (entity type fallback/translator configuration)
- Test: solver-backed `WdFacadeTest.kt` + unit tests with stub/mocked solver if Solver not injectable
  (add injectable execute function)

**Interfaces:**
- `enum class WellDefinedness { WELL_DEFINED, NOT_WELL_DEFINED, UNKNOWN }` or sealed result; facade
  catches missing Z3/IO errors and returns/diagnostics errors documented; exposes `isWellDefined` only
  if CLI/tests need boolean with caller-visible exception for errors.
- Check `SolverAnswer` errors/empty list explicitly; timeout/`unknown` maps to `UNKNOWN`; remove
  `println(query)`/`println(ans)`.
- Unresolved name sort fallback matches active translator (or require resolver option); variable
  denominator `x / y` produces type-correct query.
- Allow injecting `Solver`/timeout/parser configuration; simplify constant `true` without solver.

- [ ] **Step 1: Write failing tests** for variable denominator, solver returning `unknown`/error/empty
  answer (inject fake answer/solver), missing Z3 throws/returns error as documented, and no stdout output.
- [ ] **Step 2: Run to confirm failure/crash.**
- [ ] **Step 3: Implement** result type/error handling/sort fix/injection; update callers (`tools/cli` if
  wired) to new API.
- [ ] **Step 4: Run tests → PASS.**
- [ ] **Step 5: Commit** `fix(wd): distinguish unknown/solver errors and align SMT sorts`.

---

### Task 4: Reference/null obligations and argument arity checks

Covers WD-M9.

**Files:**
- Modify: `WDVisitor.kt`
- Test: `WDVisitorRegressionTest.kt`

**Interfaces:**
- `FieldAccessExpr` adds non-null receiver obligation where contract requires; `ArrayAccessExpr` adds
  non-null array + `0 <= idx < arr.length` obligation; `MethodCallExpr` adds receiver non-null (and
  documented contract preconditions if resolver available or reject).
- `\old`/`\pre`/`\past`/`\fresh` validate argument count/type/labels instead of indexing `[0]` blindly;
  `\fresh` enforces documented non-null argument.

- [ ] **Step 1: Write failing tests** for `o.f` with nullable `o`, `a[i]` bounds/null, `\fresh()` no args,
  `\old()` no args, `\fresh` with label.
- [ ] **Step 2: Run to confirm failures.**
- [ ] **Step 3: Implement** obligations/arity validation.
- [ ] **Step 4: Run tests → PASS.**
- [ ] **Step 5: Commit** `fix(wd): add dereference/index obligations and arity validation`.

---

### Task 5: Test infrastructure, package/KDoc, build cleanup

Covers WD-M15, WD-L17, WD-L18.

**Files:**
- Modify: `tools/wd/src/test/kotlin/WDVisitorExprTest.kt`, `WDVisitorRegressionTest.kt`,
  test CSVs, `tools/wd/build.gradle.kts`, `WdFacade.kt`, `WDVisitor.kt`

**Interfaces:** Split pure-WD tests from Z3-dependent tests; move test classes to package
`io.github.jmltoolkit.wd` (source already declared in that package); remove duplicate CSV row/blank
lines; replace fragile SMT-text assertions with semantic assertions or normalized structural checks;
remove unused `api(":jmlparser-symbol-solver-core")` if unused; add KDoc for public facade/visitor.

- [ ] **Step 1: Reorganize tests** so non-Z3 tests always run; add CSV cases for new node kinds and error
  paths; assert structured facade results rather than strings.
- [ ] **Step 2: Implement** build/KDoc cleanup and dead-code removal (`WDVisitor` or document).
- [ ] **Step 3: Run** `./gradlew :tools:wd:test spotlessCheck` → PASS (note skipped solver tests only if
  Z3 absent).
- [ ] **Step 4: Commit** `test(wd): separate solver tests and document well-definedness API`.
