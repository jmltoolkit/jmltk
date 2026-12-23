# tools/smt Review-Fix Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Make solver output parsing and JML→SMT encoding correct/sound for common Java/JML constructs, fix arithmetic/scoping/process bugs, and strengthen tests so solver errors fail loudly.

**Architecture:** Rewrite `SExprParser` as a proper SMT-LIB tokenizer/parser; fix `SmtQuery` frame scoping/declarations/naming; complete `ArithmeticTranslator` casts/promotions and type metadata; fill gaps in `JmlExpr2Smt` (array initializers, instanceof, casts, FP, method calls, strings) or reject unsupported constructs explicitly; harden `Solver` process lifecycle/timeouts/answers; remove dead `preamble.smt2` and consolidate/document the VCG translator relationship.

**Tech Stack:** Kotlin, SMT-LIB 2, Z3, JavaParser/JML AST, JUnit 5.

**Spec:** `doc/design/tools-review.md` (section `smt`).

## Global Constraints

- JDK 21; `./gradlew` only.
- Do not change VCG golden queries except where shared translator/sort fixes intentionally correct them
  (coordinate with `vcg` plan; update goldens in that task).
- Solver tests must fail on `SolverAnswer.consumeErrors()` non-empty for generated queries.
- Every task ends green on `:tools:smt:test` (+ `:tools:wd:test`/`:tools:vcg:test` where affected),
  `spotlessCheck`, one commit (`fix(smt): …`).

## Review Focus

1. `(- 7)` in get-value/model output parses as unary minus of 7, not `(0 7)` (Task 1).
2. `x / y` in BOUNDED mode produces sort-correct query or explicit error, not ill-sorted Z3 rejection (Task 3).
3. `new int[] {}` and `new int[] {1,2}` encode valid Boolean assertions (Task 4).
4. `SmtQuery.push(); pop()` removes the pushed frame, not an equal root frame (Task 2).
5. Timeout/cancel vs empty answer distinguishable; stderr-heavy solver does not deadlock (Task 5).

---

### Task 1: Rewrite `SExprParser` lexing/parsing

Covers SMT-H1, SMT-M9, SMT-L1, SMT-L2 (parser side).

**Files:**
- Modify: `tools/smt/src/main/kotlin/io/github/jmltoolkit/smt/solver/SExprParser.kt`
- Test: create `tools/smt/src/test/kotlin/io/github/jmltoolkit/smt/solver/SExprParserTest.kt`

**Interfaces:** Parser accepts SMT-LIB symbols (simple chars including `_ $ ! @ . - + * / = < > ?`, quoted
`|...|`), numerals as `BigInteger`/BigDecimal, `(- n)` unary minus, `(- x)` application, `#x`/`#b`,
decimals, strings with `""` escaping; `parse(reader: Reader)` documented one-shot or takes persistent
`PushbackReader`; EOF via explicit `-1` sentinel.

- [ ] **Step 1: Write failing parser tests** covering `(- 7)`, `(- x)`, large numerals (> Int.MAX),
  `#x1f`, `#b101`, `1.5`, `|my sym|`, `_i`/`__RAND_1`, `"a""b"`, nested lists, errors for bad input.
- [ ] **Step 2: Run `./gradlew :tools:smt:test --tests "*SExprParserTest*"` → FAIL.**
- [ ] **Step 3: Implement** tokenizer/parser rewrite; keep existing public `parse` entry points
  compatible or add overload returning remaining char; update `Solver` callers.
- [ ] **Step 4: Run tests → PASS.**
- [ ] **Step 5: Commit** `fix(smt): parse SMT-LIB numerals, symbols, and strings correctly`.

---

### Task 2: Fix `SmtQuery` scoping, declarations, and fresh names

Covers SMT-H5, SMT-M4, SMT-M5.

**Files:**
- Modify: `tools/smt/src/main/kotlin/io/github/jmltoolkit/smt/SmtQuery.kt`,
  `SMTFacade.kt`, `JmlExpr2Smt.kt`
- Test: new `SmtQueryTest.kt`

**Interfaces:**
- `pop()` uses `variableStack.removeAt(lastIndex)` and requires matching push (`IllegalStateException`
  on underflow).
- Fresh-name counters (`anon_array_*`, `anon*`, `__RAND_*`) live in `SmtQuery` or a query-scoped
  allocator passed to visitors; `declareConst` has explicit conflict handling (return/false/log or
  error) and `declareFun` API for uninterpreted functions (field access, `bv$length`/`int$length`,
  string ops); `SMTFacade` declares needed functions lazily or documents required environment.
- Statement API `addCommand` used by literals/seq model checks duplicates or tracks declarations.

- [ ] **Step 1: Write failing tests** for push/pop equal empty frames, underflow, two translations into
  same query producing distinct names, conflicting declareConst, field/length declaration emission.
- [ ] **Step 2: Run to confirm failure.**
- [ ] **Step 3: Implement** frame/name/declaration fixes and callers.
- [ ] **Step 4: Run tests → PASS.**
- [ ] **Step 5: Commit** `fix(smt): fix query frame scoping and declaration tracking`.

---

### Task 3: Fix arithmetic translation: sorts, casts, shifts, promotion, type cache

Covers SMT-H6, SMT-H7, SMT-M1, SMT-M2, SMT-M3, SMT-M11, SMT-M12 (conversion parts).

**Files:**
- Modify: `BitVectorArithmeticTranslator.kt`, `IntArithmeticTranslator.kt`,
  `ArithmeticTranslator.kt`, `SmtTermFactory.kt`, `model/SmtType.kt`,
  `JmlExpr2Smt.kt` (fallback sort/unary), `SMTFacade.kt`
- Test: extend `SmtLiteralAndQuantifierTest.kt`, `ElementQuantifierSmtTest.kt`, new
  `ArithmeticTranslatorTest.kt`

**Interfaces:**
- Shift distance converted/promoted to left operand width before masking/bvshl; int/long mixed shifts
  sort-correct.
- `IntArithmeticTranslator` implements Java integer narrowing/wrapping semantics for casts in
  UNBOUNDED mode or explicitly rejects with `UnsupportedFeatureException`; BOUNDED cast sets
  `javaType` on result (`CHAR` zero-extends later).
- `realType()` returns `Real`; `SmtType.STRING` has sort rendering; `makeIntVar` declares matching sort
  and returns typed variable; aggregate quantifiers implemented or rejected.
- `SmtType.getBitVec` cache synchronized or value-based `equals`/`hashCode`; type dispatch uses value
  equality/consistent identity.
- `makeNull`/`makeThis`/`makeSuper` return `JAVA_OBJECT`-typed atoms.
- Unresolved-name fallback uses active mode's integer sort; unary PLUS handled; prefix inc/dec result
  width/type correct; conditional expression numeric/FP promotion mirrors runtime atom; local binder
  shadow fixed.

- [ ] **Step 1: Write failing tests** for `1 << 2L`, `1L << 2`, `(byte) 300`, `(char) 200`,
  `type(REAL)` rendering, `STRING` sort, `makeIntVar` sort, `cond ? 1 : 2L`, `cond ? 1 : 0.5`,
  `+byteExpr`, `++byteVar`, `\forall Object o; o != null` rejection/sort.
- [ ] **Step 2: Run to confirm failures.**
- [ ] **Step 3: Implement** translator/type fixes; run `:tools:smt:test :tools:wd:test` and update any
  vcg goldens only after vcg plan Task 7 coordination.
- [ ] **Step 4: Run tests → PASS.**
- [ ] **Step 5: Commit** `fix(smt): correct arithmetic sorts, casts, and promotion`.

---

### Task 4: Complete/correct `JmlExpr2Smt` expression handling

Covers SMT-H2, SMT-H3, SMT-H4, SMT-M5 (callers), SMT-M12 remaining.

**Files:**
- Modify: `JmlExpr2Smt.kt`, `BitVectorArithmeticTranslator.kt` (add `cast`/`makeVar`/literal APIs)
- Test: `SmtTest.kt` fixtures `expr.yaml`, new `JmlExpr2SmtTest.kt`

**Interfaces:**
- `ArrayInitializerExpr`: emit `(assert (= (select arr i) val))` + length (or `arr = (store ...)`),
  handle empty arrays, remove dead `zero`.
- `InstanceOfExpr`: emit SMT `instanceof` with proper type sort; or throw unsupported rather than true.
- `CastExpr`/`DoubleLiteralExpr`: implement via translator cast/FP literal; `MethodCallExpr` implement
  basic pure calls or throw clear unsupported (no `TODO` crash); remove dead contract lookup.
- Other unsupported nodes throw `UnsupportedFeatureException`/`IllegalArgumentException` with node text,
  not Kotlin null.
- Ensure array-index/dimension sort promotion via translator.

- [ ] **Step 1: Write failing tests** for array initializer empty/non-empty generating valid SMT (run
  through solver if available or assert SMT shape), `instanceof` false for incompatible/null,
  cast/double literal translation, method call explicit unsupported error, `expr.yaml` re-enabled.
- [ ] **Step 2: Run to confirm failures.**
- [ ] **Step 3: Implement** expression handlers; enable previously disabled YAML fixtures with real
  expected output; make `SmtTest` fail when expected field missing.
- [ ] **Step 4: Run tests → PASS.**
- [ ] **Step 5: Commit** `fix(smt): correct array initializers, instanceof, casts, and unsupported paths`.

---

### Task 5: Harden solver process, timeouts, answers, watchdog

Covers SMT-M6, SMT-M7, SMT-M8, SMT-L4.

**Files:**
- Modify: `solver/Solver.kt`, `solver/SolverAnswer.kt`, `solver/Watchdog?` (wherever watchdog lives),
  `Z3.kt`
- Test: `SolverTest.kt`

**Interfaces:**
- Drain/redirect solver stderr (include in exception diagnostics); writer thread closes stdin in
  `finally`; writer failures propagated except cancellation shutdown.
- `SolverAnswer` carries status (complete/timeout/cancelled) or solver throws documented timeout
  exception; `isSymbol`/`expectSymbol`/`errorMessage` safe on empty/non-atom answers, diagnostics
  include actual/expected.
- Watchdog receives effective `deadlineMillis` (default-resolved) and terminates process; blocking
  callback respected/documented.
- `Z3.z3Installed` uses direct process probe with timeout, volatile/synchronized cache, drained streams.

- [ ] **Step 1: Write failing tests** with stub process emitting large stderr then answer, writer
  throwing, timeout with `timeoutMillis=0`/default, cancelled run, malformed/empty answer accessors,
  concurrent `Z3.z3Installed`.
- [ ] **Step 2: Run to confirm failures.**
- [ ] **Step 3: Implement** fixes; verify process destroyed in tests (portable check / liveness).
- [ ] **Step 4: Run tests → PASS.**
- [ ] **Step 5: Commit** `fix(smt): drain solver stderr and make timeout/answer states explicit`.

---

### Task 6: Architecture cleanup, dead preamble, tests, build/KDoc

Covers SMT-M10, SMT-M13, SMT-L3, SMT-L5, SMT-L6.

**Files:**
- Delete or rewrite: `tools/smt/preamble.smt2`
- Modify: `tools/smt/build.gradle.kts`, `SmtTermFactory.kt` (negative numeral format decision + doc),
  `SmtTest.kt`, `expr.yaml`, public APIs KDoc
- Coordinate with vcg plan on translator duplication documentation/deprecation

**Interfaces:**
- Delete unusable `preamble.smt2` or move corrected version into resources with `(_ FloatingPoint e s)`
  sorts and test feeding it to Z3; no contradictory assertions.
- Document `JmlExpr2Smt` vs VCG `ExprTranslator` roles; mark old path deprecated where appropriate and
  reference consolidation follow-up (avoid dual maintenance).
- Build: remove stale placeholder comment, declare actual API dependencies (`:jmlparser-core`,
  `:jmlparser-symbol-solver-core` as needed), no reliance on transitive `tools:utils` api.
- Tests: only register dynamic tests for present fields; annotate/remove disabled fixtures; add direct
  tests for query/div/rem/FP/process termination.

- [ ] **Step 1: Update tests** for missing-field YAML entries to fail/require fields; add parser/query/
  cast/division/process tests.
- [ ] **Step 2: Implement** cleanup/build/docs/preamble decision; negative numeral emitting standard
  `(- n)` (update goldens after checking VCG compatibility).
- [ ] **Step 3: Run** `./gradlew :tools:smt:test :tools:wd:test spotlessCheck` → PASS.
- [ ] **Step 4: Commit** `test(smt): require real assertions and clean up dead preamble/build`.

## Parallel-review addenda

- Task 5: check solver process exit status and surface non-zero exits distinctly from valid responses.
- Task 6: audit/document raw/injectable atom APIs (`SmtTermFactory`/`SExpr`) so callers cannot bypass
  type metadata unsafely, or validate them; add tests.
