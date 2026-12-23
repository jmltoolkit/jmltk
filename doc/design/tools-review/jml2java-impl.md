# tools/jml2java Review-Fix Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Stop silent semantic corruption and crashes: rebuild enclosing expressions correctly, make generated names translation-scoped, validate unsupported forms explicitly, preserve evaluation order, and fix accumulator/filter/bound handling.

**Architecture:** Replace `GenericVisitorAdapter` misuse with either explicit visitors that reconstruct parent nodes or a detached-tree rewrite pass that returns both prelude and translated expression. Introduce one `TranslationContext` shared by recursive translations (counter/name allocator, generated block builder, error collector). Validate unsupported forms before mutating output. Fix loop/accumulator semantics and convert tests to semantic/reparse/compile assertions.

**Tech Stack:** Kotlin, JavaParser/JML AST, JUnit 5, SnakeYAML fixtures (or Kotlin tests).

**Spec:** `doc/design/tools-review.md` (section `jml2java`).

## Global Constraints

- JDK 21; `./gradlew` only.
- Generated code must parse as Java; where practical, tests compile with `javax.tools.JavaCompiler`.
- Public API may gain structured exception/result; keep `Jml2JavaFacade.translate` callers in repo
  compiling (grep all usages before changing).
- Every task ends green on `:tools:jml2java:test` + `spotlessCheck`, one commit (`fix(jml2java): …`).

## Review Focus

1. `!(\forall int i : a; i > 0)` and `foo(\sum int i : a; i)` — `!`/call preserved, not dropped (Task 1).
2. Nested quantifiers `(\forall int x : a; (\exists int y : a; y > x))` — generated Java has unique
   declarations and compiles (Task 2).
3. `\forall int x; x > 2; x > 5 * z` / non-numeric domain — clear unsupported diagnostic with range, no
   NPE/partial block (Task 3).
4. `a != null ==> (\forall int i : 0..a.length; ...)` — no NPE when `a == null` (Task 4).
5. `\product double e : a; e + 1` — accumulator declared `double`, not `int` (Task 5).

---

### Task 1: Replace `GenericVisitorAdapter` with correct expression reconstruction

Covers J2J-H1.

**Files:**
- Modify: `tools/jml2java/src/main/kotlin/io/github/jmltoolkit/jml2java/Jml2JavaTranslator.kt`,
  `Jml2JavaFacade.kt`
- Test: `Jml2JavaTranslatorTest.kt`

**Interfaces:**
- `translateExpression(e: Expression, ctx: TranslationContext): Translated(block, expr)` handles unary,
  method call, field access, cast, conditional, array access, enclosed, multi-compare, `\let`,
  `JmlQuantifiedExpr`, and rejects unsupported JML nodes with `UnsupportedJmlException(node, reason)`.
- No `null` expression returned; no `accept(...)!!` on visitor result.

- [ ] **Step 1: Write failing tests** asserting generated statements/expression for unary `!`, method
  call wrapping sum, field access, cast, conditional, array access, and `JmlMultiCompareExpr`; parse
  each output snippet with `StaticJavaParser.parseBlock`/method wrapper.
- [ ] **Step 2: Run `./gradlew :tools:jml2java:test` → FAIL.**
- [ ] **Step 3: Implement** explicit visitors/rewriter that reconstruct enclosing nodes; delete no-op
  `super.visit` overrides.
- [ ] **Step 4: Run tests → PASS.**
- [ ] **Step 5: Commit** `fix(jml2java): preserve enclosing expressions when translating JML`.

---

### Task 2: Translation-scoped context and unique names

Covers J2J-H2.

**Files:**
- Modify: `Jml2JavaFacade.kt`, `Jml2JavaTranslator.kt`
- Test: `Jml2JavaTranslatorTest.kt`

**Interfaces:**
- `internal class TranslationContext` holds counter/name allocator, output block, symbol factory;
  recursive calls reuse same instance; `Jml2JavaFacade.translate` creates one per call and accepts
  `Jml2JavaTranslator` internal constructor.
- All generated identifiers unique within a translation; bound JML variables renamed or validated to
  avoid shadowing outer generated names/user binders.

- [ ] **Step 1: Write failing tests** for nested quantifiers, sequential top-level translate calls
  merged into one block, and binder named like generated prefix; assert no duplicate variable names and
  compile generated method.
- [ ] **Step 2: Run to confirm failure.**
- [ ] **Step 3: Implement** shared context/name generation; thread through visitors.
- [ ] **Step 4: Run tests → PASS.**
- [ ] **Step 5: Commit** `fix(jml2java): scope generated names to one translation`.

---

### Task 3: Structured validation and error handling

Covers J2J-H3, J2J-H4.

**Files:**
- Modify: `Jml2JavaFacade.kt`, `Jml2JavaTranslator.kt`
- Create: `Jml2JavaException.kt` (or similar)
- Test: `Jml2JavaTranslatorTest.kt`

**Interfaces:**
- `class UnsupportedJmlException(val node: Node, reason: String) : RuntimeException(...)` with token
  range in message.
- `containsJmlExpression` non-null guard; null input throws `IllegalArgumentException`.
- Multi-variable classic quantifiers either nest loops for all binders or reject explicitly with
  `UnsupportedJmlException` (choose: reject with clear message in first pass; add nested-loop support
  if tests require corpus forms).
- Translate into fresh block/state; commit to caller's block only on success. Replace `assert(...)`
  input checks with explicit validation/exception.
- `findBound` failures throw diagnostic instead of bare `IllegalArgumentException`/NPE.

- [ ] **Step 1: Write failing tests** for `translate(null)`, unbounded quantifier, non-numeric domain,
  multi-variable binder, unsupported binder/operator; assert exception type/message contains range and
  output block unchanged on failure.
- [ ] **Step 2: Run to confirm failures.**
- [ ] **Step 3: Implement** validation/error type/commit-on-success; check all corpus usages/tests
  compile.
- [ ] **Step 4: Run tests → PASS.**
- [ ] **Step 5: Commit** `fix(jml2java): report unsupported quantifiers with structured errors`.

---

### Task 4: Preserve evaluation order and short-circuiting

Covers J2J-H5.

**Files:**
- Modify: `Jml2JavaTranslator.kt` (binary/implication handling, hoisting)
- Test: `Jml2JavaTranslatorTest.kt`

**Interfaces:** Translation may no longer hoist preludes across `&&`, `||`, `==>`, `? :` when the
right branch depends on left condition (e.g. null-guarded array/index access). Options: generate helper
methods/lambdas, guarded `if` blocks, or (minimum) reject expressions where hoisting would cross
short-circuit operator with a clear unsupported error; document chosen behavior. Tests pin behavior.

- [ ] **Step 1: Write failing tests** for `a != null ==> (\forall int i : 0..a.length; ...)` and
  `cond ? (\let ...) : x`; either assert guarded generated code or expect
  `UnsupportedJmlException` (choose guarded generation if feasible, else explicit rejection).
- [ ] **Step 2: Run to confirm failure/unsound output.**
- [ ] **Step 3: Implement** guarded prelude generation or explicit rejection + KDoc.
- [ ] **Step 4: Run tests → PASS.**
- [ ] **Step 5: Commit** `fix(jml2java): preserve short-circuit evaluation order`.

---

### Task 5: Fix accumulators, filters, bounds, ranges, let, traversal

Covers J2J-H6, J2J-H7, J2J-M1, J2J-M2, J2J-M3, J2J-M4.

**Files:**
- Modify: `Jml2JavaTranslator.kt`, `Jml2JavaFacade.kt`
- Test: `Jml2JavaTranslatorTest.kt`, `tools/jml2java/src/test/resources/expr.yaml`

**Interfaces:**
- Accumulator type derived from bound variable/translated value resolved type (`double`/`long`/`int`),
  initial literal matching type; test updates double product expected output.
- Element-accumulate filter expressions translated through the same visitor; combine with `&&`.
- Bound extraction searches only bound/range clause, validates clause shape, rejects unsupported forms
  rather than guessing from list sizes.
- Range upper endpoint hoisted to temp variable; parentheses respected (`EnclosedExpr` unwrapped).
- `\let` initializers translated, avoid unconditional symbol resolution when syntactic fallback works,
  enable/update tests.
- `containsJmlExpression` traverses all descendants (including `ArrayCreationLevel`); RANGE operator
  explicitly handled or rejected.

- [ ] **Step 1: Write failing tests** for double/long sum/product, JML filter (`==>`/nested quantifier),
  `(\forall int i; 0 <= i && i < n; m <= i)` bound choice, `(\forall int x; x > 0; x < n; P)` rejection,
  `: (0..n)`, let with JML initializer, JML inside array dimension.
- [ ] **Step 2: Run to confirm failures.**
- [ ] **Step 3: Implement** fixes; update `expr.yaml` expected values/remove disabled entries that now
  work; enable let tests.
- [ ] **Step 4: Run tests → PASS.**
- [ ] **Step 5: Commit** `fix(jml2java): correct accumulators, filters, bounds, and let translation`.

---

### Task 6: Cleanup, AST ownership, semantic tests, KDoc

Covers J2J-M5, J2J-M6, J2J-M7, J2J-L1, J2J-L2, J2J-L3.

**Files:**
- Modify: `Jml2JavaFacade.kt`, `Jml2JavaTranslator.kt`, `build.gradle.kts`, tests, `PatternTest.kt`
- Delete unused stub `embeddLoopInvariant` (after grep for callers) / no-op overrides

**Interfaces:** clones input nodes consistently before reparenting; removes unused serialization test
dependency; declares actual parser/symbol-solver API deps; KDoc on public API with statement-placement
contract.

- [ ] **Step 1: Rewrite tests** to assert AST/semantic output and reparse/compile generated Java;
  add real assertions to `PatternTest`; remove debug prints/duplicate YAML entries; test names descriptive.
- [ ] **Step 2: Implement** node cloning discipline, remove dead code/stub, build/KDoc cleanup.
- [ ] **Step 3: Run** `./gradlew :tools:jml2java:test :tools:smt:test spotlessCheck` → PASS (smt uses
  jml2java? check dependency; run all affected).
- [ ] **Step 4: Commit** `test(jml2java): assert generated Java semantics and clean up dead paths`.

## Parallel-review addenda

- Task 5: bound extraction must preserve all residual range conjuncts (e.g. `0 <= i && i < n && P` keeps
  `P`) and guard against inclusive-bound overflow in generated loops; add tests.
