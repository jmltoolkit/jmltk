# tools/vcg Review-Fix Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Close the soundness gaps in VC generation (spec-case assumptions, abstract loop exits, scoping, AST attachment, evaluation order, framing, expression encoding) and make tests fail on solver errors/UNKNOWN.

**Architecture:** Keep the strongest-postcondition VCG and normal-form IR. Fix the engine in layers: entry/spec assumptions → loop/exit merge → scoping/callee views → Normalizer attachment/pattern lowering → evaluation order → frame validation → expression/datatype encoding → cache/API → test hardening. Each task is independently testable with a Right/Wrong or golden fixture; never update goldens until the accompanying semantic test proves the new behavior is intended.

**Tech Stack:** Kotlin, JavaParser/JML AST, SMT-LIB/Z3 via `tools/smt`, JUnit 5.

**Spec:** `doc/design/tools-review.md` (section `vcg`). Findings are marked `VCG-H*`/`VCG-M*`.

## Global Constraints

- JDK 21; `./gradlew` only (VCG tests are split into their own CI job; use
  `./gradlew :tools:vcg:test` and respect solver timeouts).
- No unsound "fix" that only suppresses a fixture; tests must assert `FAILED` for falsifiable mutants,
  not merely `!= PROVEN` (`UNKNOWN`).
- Generated SMT must be error-free: test/helper queries check `SolverAnswer.consumeErrors()` empty.
- Coordinate with `tools/smt` plan for translator/parser changes and `tools/cli` for golden/CLI paths.
- Every task ends green on `:tools:vcg:test` (+ `spotlessCheck`), one commit (`fix(vcg): …`).

## Review Focus

1. Method with `requires x > 100; ensures true; also ensures x > 100;` — body failing `x > 100` for
   `x=0` reports `FAILED`, not `PROVEN` (Task 1).
2. Invariant/contract loop with `return 5;` and `ensures \result == 0;` — reports `FAILED` (Task 2).
3. Method with field `int n` and parameter/local `int n` — writes/reads target the local, not field (Task 3).
4. For-loop `for (Foo f = new Foo(); ...)` and do-while over reference locals — types resolve; no
   ill-sorted SMT (Task 4).
5. `assignable \nothing;` calling callee with `assignable this.f;` — assignable obligation emitted /
   reported `FAILED` (Task 6).

---

### Task 1: Fix entry `requires` assumption and call-site frame defaults

Covers VCG-H1, VCG-M22.

**Files:**
- Modify: `tools/vcg/src/main/kotlin/io/github/jmltoolkit/vcg/Vcg.kt` (`assumeRequires`,
  `contractCall`/`constructorContract`/`callModifiedLocations` frame selection)
- Test: `tools/vcg/src/test/kotlin/VcgSemanticsTest.kt` (or new
  `io/github/jmltoolkit/vcg/SoundnessReviewFixesTest.kt` additions)

**Interfaces:**
- `assumeRequires`: if any spec case has empty `requires`, add no global assumption; otherwise assert
  disjunction of case conjunctions (same rule as call-site forced cases).
- Frame default: per spec case, "no assignable clause" means `\everything`; if any case defaults to
  everything, call-site havoc widens to everything (union semantics documented).

- [ ] **Step 1: Write failing tests:** Right/Wrong pair for empty-requires case proving unsound
  postcondition; mixed case frame with one no-assignable case havocs beyond explicit location.
- [ ] **Step 2: Run failing test(s):** confirm current `PROVEN` on wrong fixture.
- [ ] **Step 3: Implement** assumption and frame-default fixes.
- [ ] **Step 4: Run tests → PASS.**
- [ ] **Step 5: Commit** `fix(vcg): honor empty-requires spec cases and default frames`.

---

### Task 2: Fix loop exit merge semantics (invariant/contract and unrolled)

Covers VCG-H2, VCG-H12, VCG-M5, VCG-M6.

**Files:**
- Modify: `Vcg.kt` (`invariantLoop`, `unrollLoop`, `modifiedLocations`, `execReturn`,
  `callsIn` interaction covered in Task 7)
- Test: `VcgSemanticsTest.kt` / `SoundnessReviewFixesTest.kt`

**Interfaces:**
- Both loop strategies preserve all exit paths: normal fall-through, condition false, `break`/`continue`,
  `return` (`RESULT`/`RET` included in modified set and exit phi), exceptional (`EXC`). Do not globally
  assert `not cond`/`not $ret`/`not $brk`; guard normal path and merge exit values via
  `ite(entryGuard, acc, preValue)`/exit record list so false entry guard preserves pre-loop state.
- Unroll next-iteration prefix conjoins `not EXC`; condition side effects/obligations only on live
  path.
- `modifiedLocations` includes condition calls/side effects and runtime alias keys affected by element
  stores (or conservatively havocs affected map/time).
- Loop preservation/variant premise includes entry guard `g`.

- [ ] **Step 1: Write failing tests:** invariant loop with failing early return; contract loop with
  break clause; unrolled loop after early `return` (dead loop must not alter postcondition); loop body
  throwing with side-effecting condition; unreachable loop invariant obligation not spuriously failed;
  condition-call havoc inside loop.
- [ ] **Step 2: Run failing tests → confirm wrong verdicts/errors.**
- [ ] **Step 3: Implement** unified exit merge/guards/prefix/modified-location/premise fixes.
- [ ] **Step 4: Run tests → PASS.**
- [ ] **Step 5: Commit** `fix(vcg): preserve all loop exit paths and guards`.

---

### Task 3: Fix local/field scoping and callee view hygiene

Covers VCG-H3, VCG-H5, VCG-H16.

**Files:**
- Modify: `Vcg.kt` (`localKey`, `setupContext`, `execIf`/try-catch merge, `calleeView`, `bindReceiver`,
  `flatWrite`)
- Modify: `Normalizer.kt` if `NfLocal` needs declared-ness marker
- Test: `SoundnessReviewFixesTest.kt`

**Interfaces:**
- Track declared local/parameter names in scope; `localKey` maps declared bare local/parameter to its
  local slot, never `this.<name>`; field access only for unresolved implicit-this targets or explicit
  `this.`/`FieldAccessExpr`.
- Block scopes drop branch/catch-introduced keys at scope exit; merge one-sided keys guarded by branch
  condition instead of unguarded adoption.
- `calleeView` built from callee-visible state (callee params, receiver/this fields, globals/maps) not
  copy of caller locals; resolved bare fields in callee contracts use callee class fields.

- [ ] **Step 1: Write failing tests:** field `int n` + parameter/local `int n` (reads/writes); local
  declared in `if` branch invisible after; catch parameter/local leak; caller local named `n` where
  callee contract reads field `n`.
- [ ] **Step 2: Run to confirm unsound/wrong results.**
- [ ] **Step 3: Implement** scope tracking/lookup/callee view fixes.
- [ ] **Step 4: Run tests → PASS.**
- [ ] **Step 5: Commit** `fix(vcg): separate locals from fields and scope branch variables`.

---

### Task 4: Keep AST attached in Normalizer; fix patterns and foreach

Covers VCG-H4, VCG-H8, VCG-H9, VCG-H10, VCG-M8, VCG-M13, VCG-M15.

**Files:**
- Modify: `Normalizer.kt`, `PatternSupport.kt`, `ir/NfStmt.kt`
- Test: `NormalizerTest.kt`, `ReviewFixesNormalizerTest.kt`, new pattern/foreach tests

**Interfaces:**
- Replace string-reparsed for-init/update and cloned do-while body/switch selector with attached-node
  normalization (or attach clones to CU and carry original loop IDs for option maps); capture
  target/array index expressions as temps in IR rather than detached clones.
- Foreach over field/call captures iterable once in fresh local; never synthesize `NameExpr` from dotted
  key; only skip capture for plain locals not reassigned by body.
- Pattern guards/selectors atomized into fresh temp once; bindings stored branch-locally in environment
  (no textual subtree clone substitution); record components validated; negated `while` post-loop
  pattern assumptions only on normal exit (no `break`), guarded.
- `withOrigin` on block/for/foreach preserves child origins (only set when null).
- `InvariantFold` resolves ancestors via symbol solver across files/records and uses stable identity.

- [ ] **Step 1: Write failing tests:** for-init `new Foo()` contract preconditions/type resolution;
  do-while reference local/cast resolution; switch method-call selector; foreach over field modified by
  body; record pattern in `instanceof` expression with wrong component; `while (!(x instanceof T v))`
  with `break` exiting while pattern false; origin line numbers for nested statement errors; inherited
  invariant from another file.
- [ ] **Step 2: Run to confirm failures (resolution errors/unsound verdicts).**
- [ ] **Step 3: Implement** attachment/atomization/scoping/origin/ancestor fixes.
- [ ] **Step 4: Run tests → PASS.**
- [ ] **Step 5: Commit** `fix(vcg): keep normalized AST attached and lower patterns once`.

---

### Task 5: Fix Java evaluation order for stores, calls, compound assignments

Covers VCG-H6.

**Files:**
- Modify: `Vcg.kt` (`execAssign`, `contractCall`, `inlineCall`, compound assign paths)
- Modify: `Normalizer.kt` if target hoisting belongs there
- Test: new `EvaluationOrderTest.kt` / `SoundnessReviewFixesTest.kt`

**Interfaces:**
- For stores: evaluate array reference/index or receiver (and hoist into temps) before RHS; reuse same
  terms for store and bounds/null checks.
- For calls (contract/inline): translate receiver before arguments.
- Compound assignment/inc-dec hoists impure field receiver as done for impure array indices; avoids
  cloning/evaluating target twice.

- [ ] **Step 1: Write failing tests:** `a[i++] = i`, `a[next()] = next()`, `obj().f += 1`,
  `getArr()[i] += 1`, callee receiver `recv().m(next())` with side-effecting/contract-havoc receiver.
- [ ] **Step 2: Run to confirm wrong verdicts.**
- [ ] **Step 3: Implement** evaluation-order/target hoisting.
- [ ] **Step 4: Run tests → PASS.**
- [ ] **Step 5: Commit** `fix(vcg): preserve Java evaluation order for stores and calls`.

---

### Task 6: Enforce frames for callee fields/constructor initializers and frame syntax

Covers VCG-H7, VCG-M1, VCG-M2, VCG-M3, VCG-M20.

**Files:**
- Modify: `Vcg.kt` (`contractCall`, `checkAssignable`, `frameEntry`, `unwrapFrameExpr`,
  `execAssign` field/array store paths, `fieldSelector`, `runInstanceInitializers`)
- Test: `VcgSemanticsTest.kt` / `SoundnessReviewFixesTest.kt`

**Interfaces:**
- Record guarded `HeapWrite` for every callee mapped field entry; track constructor instance
  initializer writes and check constructor frame.
- Non-`this` array-field stores modeled via per-receiver map/selector update or structured
  `UnsupportedFeatureException`; never silently dropped.
- `fieldSelector` cache keyed by declaring type/sort and function name includes qualifier.
- Validate frame shapes unconditionally (separate validation from write checks): share one
  `unwrapFrameExpr` handling casts/parens, normalize static `C.f`, reject nested/conditional receiver
  shapes explicitly; resolve bare frame name against locals/params/fields.

- [ ] **Step 1: Write failing tests:** caller `assignable \nothing` calling callee
  `assignable this.f`; constructor initializer writing unassignable field; `o.arr = v` store/read;
  classes A/B with same field name different sorts; `assignable \nothing` with `assignable p`/nested
  selector rejected even with no direct writes; casted frame accepted per README.
- [ ] **Step 2: Run to confirm failures.**
- [ ] **Step 3: Implement** frame/write/cache/unwrap fixes; update README if any residual limitation.
- [ ] **Step 4: Run tests → PASS.**
- [ ] **Step 5: Commit** `fix(vcg): enforce frames for callee and initializer writes`.

---

### Task 7: Fix expression encoding: `\sum` bounds, strings, switches, casts, quantifiers

Covers VCG-H11, VCG-H13, VCG-H14, VCG-M4, VCG-M11, VCG-M12, VCG-M13, VCG-M17, VCG-M19.

**Files:**
- Modify: `ExprTranslator.kt`, `Vcg.kt`
- Test: `ExprTranslatorTest.kt`, `VcgSemanticsTest.kt`, golden queries as needed

**Interfaces:**
- `\sum`/count bounds carry inclusive/exclusive flag and normalize strict bounds; fix `left < j`
  branch; reject unbounded/contradictory rather than silently empty; tests for `<=`, `>`, `<`, bounds.
- Single string literal allocator used by contract and body paths; uses `asString()` (escapes/TextBlock),
  always emits declared prefixed SMT-safe symbol; updates `ExprTranslatorTest` expectation.
- Switch expressions translated through guarded atom path (arms evaluated under selector match guard),
  not eager `accept` with `guard=true`; or reject arm calls explicitly; update Issue114 tests to no
  longer need `allowUnrefinedCalls`.
- Conditional/FP promotion in `ExprTranslator`; cast preserves target `javaType`, array casts rejected/
  modeled; null literal `isNullLiteral` check.
- Quantifier binders map reference/datatype logic types or throw structured unsupported; array binder
  index sort matches translator mode (BOUNDED BV32); record `instanceof` uses full component condition.
- Array index/size/dimension expressions promoted to model int sort in BOUNDED; runtime zero
  comparison literal matches operand sort.

- [ ] **Step 1: Write failing tests** for strict/inclusive sums, escaped/TextBlock literals and `"null"`/
  `"true"`/variable-name collisions, switch arm side-effect call not selected, conditional mixed
  int/long/double/null, reference cast field sort, record pattern component mismatch in expression,
  `\forall Object o`, array binder BOUNDED, byte-index array access, long division zero.
- [ ] **Step 2: Run to confirm failures.**
- [ ] **Step 3: Implement** expression fixes; update affected goldens only with passing semantic tests.
- [ ] **Step 4: Run tests → PASS.**
- [ ] **Step 5: Commit** `fix(vcg): correct sum bounds, literals, switches, and expression sorts`.

---

### Task 8: Datatype/string/method/call-site semantics fixes

Covers VCG-H15, VCG-M16, VCG-M18, VCG-M21, VCG-M23, VCG-M24, VCG-M25, VCG-M14.

**Files:**
- Modify: `Vcg.kt`, `DatatypeEncoder.kt`, `ExprTranslator.kt`, `JmlSeqModel.kt`
- Test: `AdtDeclarationTest.kt`, `AdtTermsTest.kt`, `SeqVcgTest.kt`, `ExprTranslatorTest.kt`

**Interfaces:**
- Declare `T`/`U` sorts before datatypes; add reference-typed datatype field/function test.
- Datatype term lookup validates name+arity+context (or only when Java resolution fails); explicit
  arity/sort diagnostic.
- `isStringLike` requires resolved receiver/declaring type `java.lang.String` (or supported
  StringBuilder operations per-op), `this` only when enclosing type matches.
- Model-method expansion converts arguments to parameter types via translator and uses atom/call path
  safely.
- Spec-expression calls use pure/guarded path: no engine-state havoc/obligations outside enclosing
  guard; reject impure calls in specs if unsupported.
- FP count uses `fp.eq`/NaN semantics or documented rejection; update README/tests.
- Internal names use impossible/reserved prefix or validate `declareConst` collisions; `$` in Java
  identifiers accounted for.
- `callsIn` scans assignment receivers/array bases and switch selectors.

- [ ] **Step 1: Write failing tests** for reference datatype field with Z3, datatype name colliding with
  Java method and wrong arity, `this` non-String class length call, model method `boolean f(long x)`
  called with int literal, spec expression helper call side effects, NaN/±0 FP count, user identifier
  `$result`, loop body call in `o().f = v`/`switch (step())`.
- [ ] **Step 2: Run to confirm failures.**
- [ ] **Step 3: Implement** fixes; update README/KDoc where behavior documented.
- [ ] **Step 4: Run tests → PASS.**
- [ ] **Step 5: Commit** `fix(vcg): validate datatypes, string receivers, and spec calls`.

---

### Task 9: Engine infrastructure: refining validation, cache, batch API, build

Covers VCG-M7, VCG-M10, plus L review items on memoization/API/build.

**Files:**
- Modify: `Vcg.kt` (`validateRefiningBlocks`/`rejectUnsupported`), `VcgCache.kt`, `VcgResult.kt`,
  `VcgFacade.kt`, `tools/vcg/build.gradle.kts`
- Test: `ReviewFixesSumAndCacheTest.kt` / new `VcgCacheTest.kt`, `VcgFacadeTest.kt`

**Interfaces:**
- `rejectUnsupported(root)` includes refining-block validation so constructor initializers and inlined
  callees reject unsupported refining clauses.
- `FileVcgCache.load` clears entries before load on failure; save writes temp file + atomic move;
  reject `","` corrupt status encoding.
- `VcgResult.check` does not permanently memoize `UNKNOWN`; timeout/solver args participate.
- `VcgFacade.verifyAll/verifyAndCheckAll` unwrap `ExecutionException` causes (preserve structured
  exception) and cancel remaining tasks on failure; callback errors separated or all suppressed.
- `contentKey` normalization tokenizer-aware for strings/quoted symbols.
- Build: `api(project(":tools:utils"))` if parser types exposed in public API.
- Stale KDoc comments corrected (switch/assert/signals/loop docs).

- [ ] **Step 1: Write failing tests** for cache reload after corrupt load, atomic save failure
  simulation, retry after UNKNOWN with larger timeout, batch exception type, refining block in
  constructor/inlined callee rejected, normalization not altering string literals.
- [ ] **Step 2: Run to confirm failures.**
- [ ] **Step 3: Implement** infrastructure fixes.
- [ ] **Step 4: Run tests → PASS.**
- [ ] **Step 5: Commit** `fix(vcg): harden refining validation, cache, and batch APIs`.

---

### Task 10: Test hardening, solver-error assertions, KDoc, split fixtures

Covers VCG-L: silent solver errors, UNKNOWN-accepting negatives, scratch test, KDoc/comments.

**Files:**
- Modify: test helpers in `VcgSemanticsTest.kt`, `VcgTest.kt`, `Issue114CorpusTest.kt`,
  `AdtMatchAndAxiomsTest.kt`, `ClassicQuickHeapVcgTest.kt`, `ModelRangeVcgTest.kt`, `SeqVcgTest.kt`,
  `QuickHeapEngineFixesTest.kt`; `KeyReverseScratchTest.kt` → real test or delete/move parser config;
  `VcgResult` error path if needed
- Test files themselves.

**Interfaces:**
- Test helpers assert `answer.consumeErrors()` empty and surface errors in failure message.
- Negative/mutant fixtures assert `FAILED` (or explicitly documented `UNKNOWN` allowance with budget);
  no `!= PROVEN` where a falsifiable counterexample exists.
- Add fixtures from Tasks 1–8 to regression suite; move scratch parser config to test utility.
- Split `VcgSemanticsTest` by feature if time permits; keep goldens for structural subset to reduce
  churn (optional but recommended).
- Add KDoc to public VCG APIs and fix stale comments (`Vcg.kt:309-311`, `VcgOptions`, `UnsupportedFeatureException`).

- [ ] **Step 1: Introduce failing solver-error check** on a deliberately malformed query to prove helper
  catches errors; then apply helper to all tests.
- [ ] **Step 2: Tighten negative assertions** and fix resulting fixture issues (link to earlier tasks).
- [ ] **Step 3: Run** `./gradlew :tools:vcg:test spotlessCheck` → PASS.
- [ ] **Step 4: Commit** `test(vcg): fail on solver errors and assert real counterexamples`.

## Parallel-review addenda

- Task 7: negative array dimensions currently contradict the unconditional nonnegative length axiom
  (`Vcg.kt:2843-2864`, `ExprTranslator.kt:1462-1467`), making contexts inconsistent and obligations
  vacuously provable. Make negative dimensions an explicit failure/check rather than constraining length
  nonnegative unconditionally, and replace the test at `VcgSemanticsTest.kt:2557-2573` that expects the
  incorrect proof with a `FAILED`/error assertion.
- Task 8: cover inline/constructor exception paths, exceptional invariant checks, pre-state frame
  identity (not textual identity), and contradictory datatype axioms; add tests.
- Task 9: align solver errors with the specific VC/obligation so an `(error ...)` response cannot be
  reported as `PROVEN` or attached to the wrong condition (`VcgResult.kt:108-136`); add a regression test.
