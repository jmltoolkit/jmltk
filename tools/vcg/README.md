# Module vcg

## Verification Condition Generator (VCG)

> **Status: experimental.** Semantics are under active development; constructs the
> engine cannot model are rejected with structured diagnostics instead of being
> approximated, and verdicts should not yet be treated as production proof results.

This module implements a verification condition generator for Java programs annotated
with JML. It translates a method or constructor and its contract into a set of SMT
formulas that can be checked by an SMT solver (e.g. Z3, via `:tools:smt`).

## Capabilities

* `Vcg` — entry point. Given a `VcgContext` (a `MethodDeclaration` /
  `ConstructorDeclaration` plus its merged `JmlContract`) and a `VcgOptions`, it
  produces a `VcgResult`: an `SmtQuery` with one check-sat block per verification
  condition, annotated with `:named` attributes and source `Range`s.
* `VcgResult.check()` / `failedConditions()` — run a solver and classify every
  condition as `PROVEN` / `FAILED` / `UNKNOWN`.
* Bounded (`VerificationMode.BOUNDED`, Java overflow via bit-vectors) and unbounded
  (`VerificationMode.UNBOUNDED`, mathematical integers) data types. In UNBOUNDED mode a
  shift by a literal distance is integer arithmetic (`x << c` = `x * 2^c`, `x >> c` =
  `floor(x / 2^c)`, `x >>> c` shifts the two's-complement value of a negative `x`),
  exact for operands in the `int`/`long` range; other shifts and the bitwise operators
  are rejected. `&&` and `||` short-circuit: the right operand's runtime checks and side
  effects (calls included) only apply when the left operand does not decide the result.
* Loops: unrolling (with a global default depth and per-loop overrides) or abstraction
  by invariant / loop contract (including `decreases`, `breaks`, `continues`). An
  unrolled loop gets a `loop-unwinding` condition asserting that it has exited after
  its depth, so an execution that iterates longer fails that check instead of being
  silently dropped (`VcgOptions.checkUnwinding`, on by default). A `continue` in a
  `for`/`foreach` loop still runs the update part, and a `break`/`continue` in the
  first iteration of a `do` loop targets that loop. A `foreach` operand is evaluated
  once, before the first iteration. An abstracted loop havocs the locations its body
  writes directly *and* those its calls may write (a contract call's mapped
  `assignable` entries; anything unmapped widens to every field and array); an array
  changed only element-wise keeps its identity, length and non-nullness. The loop
  condition's runtime checks may use the invariant, and a path that left before the
  loop (an earlier `return` or `throw`) keeps its state.
* JML `model` methods whose body is a single `return e;` are unfolded where a
  specification calls them (`m(...)` or `this.m(...)` of the type containing the
  call), with the parameters bound to the translated arguments. Recursive and
  overloaded model methods are rejected, as is a quantifier in the body that
  rebinds a parameter name; model methods are definitions and are not verified
  themselves.
* Method calls: inlining or replacement by the callee's JML contract (assert
  precondition, havoc assignable locations, assume postcondition). A callee's
  `\old(...)` denotes the state at the call, with the parameters bound to the
  arguments; the havoc only applies when the call is executed. `\old(e)` under a
  quantifier keeps the quantifier's variables. The
  supported-construct gate is applied to inlined callee bodies and enum-member
  callees.
* **Assignable frames**: `assignable`/`modifies` clauses (including the `_free` and
  `_redundantly` variants) are honored in three places:
    * *Method self-check*: the verified method's own *direct* heap writes — field
      stores (`this.f`, `o.f`, static fields) and array element stores (`a[i] = v`)
      — are checked at exit against its `assignable` clauses. Element writes into an
      array the method allocated itself are always allowed (fresh objects are not
      framed); every `new T[...]` is distinct from the references the state holds. A case without a
      clause is the JML default `\everything` and imposes no check; `\everything`
      likewise; `\nothing` rejects any direct write; field entries cover the
      matching normalized key (bare `f` normalizes to `this.f`, a static field
      keeps its bare key); `a[*]` covers every index, `a[i]` covers a write to
      the same, provably equal index, and `a[lo .. hi]` covers `lo <= k <= hi`
      (nothing when `hi < lo`). Indices and bounds are evaluated in the pre-state.
      The array element and range entries of a contract call's frame count as
      writes of the caller too (an arbitrary index of the entry), so a callee
      whose frame reaches outside the caller's fails the check; the field entries
      of calls are not checked.
    * *Call-site havoc*: a `CONTRACT` call maps every callee frame entry into the
      caller's state using the already-evaluated argument expressions and the
      receiver (arguments are never re-evaluated):
        * `\everything` (or no frame clause) havocs every caller-visible field and
          array; `\nothing`/`\strictly_nothing` havocs nothing;
        * `this.f` and a bare field `f` of the callee havoc the receiver's `f`
          (identity-keyed field map plus the flat `this.f` slot);
        * `this` havocs every field of the receiver (scalar/object fields through
          their field map, arrays through their flat caller slot; a field the
          caller never read or wrote has no slot and needs nothing);
        * `p.f` (`p` a callee parameter) refreshes the caller's field-map entry for
          `f` on the argument term;
        * `a[i]`, `a[lo .. hi]` and `a[*]` (`a` an array parameter or an array
          field of the receiver) havoc the caller's array, keeping its identity,
          length and non-nullness; all element and range entries of one array are
          havocked together, and the elements outside every entry keep their
          values (indices and bounds evaluated in the call's pre-state);
        * `p` (a primitive or array parameter) has no caller-visible effect (the
          variable is callee-local);
        * `C.f` (a static field) havocs the bare `f` key when `C` is the verified
          callable's enclosing type; a static field of another class is not
          tracked by the query (no effect).
    * *Loop frames*: with `LoopStrategy.LOOP_CONTRACT`, every heap write recorded
      while executing the abstract loop iteration gets a `loop-assignable`
      obligation `write.guard ==> covered` against the loop's `assignable` clause.
      `\nothing` makes every body write falsifiable, `\everything` / no clause
      imposes nothing, and a local-variable-only write is not a heap write. The
      body-derived havoc (`modifiedLocations`) is unchanged, except that an array
      the body changes element-wise only, with element/range entries in the loop
      frame, keeps its elements outside those entries (both `INVARIANT` and
      `LOOP_CONTRACT`). This needs the entries to denote the same elements in
      every iteration (their bounds do not depend on what the loop modifies) and a
      body without inlined calls; with `INVARIANT` the body's writes to such an
      array, direct or by a contract call, get the `loop-assignable` obligation.
      `UNROLL` does not consult loop contracts at all, and `INVARIANT` otherwise
      ignores the loop frame.
    * *Rejection instead of silent drops*: object-parameter entries (`assignable p`
      for a reference `p`), array-field entries of a non-`this` receiver
      (`b.data[0]`, `b.f[i]`), nested selectors (`p.f.g`), conditionals,
      `\datatype` selectors and every other unmodeled frame shape abort generation
      with a source-anchored `UnsupportedFeatureException`; a frame entry is never
      read as `\everything`. Casts and parentheses around a supported location are
      looked through (a cast does not change the denoted storage). A loop contract
      may only carry the modeled clause kinds (`assignable`/`modifies`,
      `loop_invariant`/`maintaining`/`invariant`, `decreases`/`decreasing`/
      `measured_by`, `breaks`, `continues`, `returns`); `requires`, `ensures`,
      `signals`, `signals_only` in a loop contract are rejected loudly.
* Exceptions: `try/catch/finally` are encoded via abrupt-completion flags,
  including multi-catch (`catch (A | B e)`). Every catch clause’s post-body
  environment is merged into the post-try state as a first-match-guarded `ite`
  over the clause guards, so the matching clause’s values resume and `finally`
  sees them; the last catch’s handled path resumes after the try, and
  catch/`finally` rethrows are preserved. `finally` runs on every path that entered
  the `try`, including `return`, `break`/`continue` and an uncaught exception; the
  pending completion resumes afterwards unless `finally` itself completes abruptly. A
  callable's *own* JML `signals`/`signals_only` clauses are checked as exit
  obligations (guarded by `$exc`, with the `signals` exception parameter bound
  to the thrown value; `signals_only` takes the union of all listed types in a
  spec case, so `\nothing` forbids every escaping exception and `\everything`
  is vacuous). A *callee's* `signals`/`signals_only` clauses are assumed at
  contract call sites (see below). Catch, cast and
  `instanceof`/pattern types are resolved to their qualified names before
  becoming sort constants (with the `java.lang.*` whitelist as a fallback for
  unresolvable nodes); the type hierarchy declares every in-CU type under its
  resolved qualified name as well, so an unqualified custom or library
  exception matches the same sort constant as its allocation.
* Callee exception contracts: at a `CONTRACT` call to a callee with explicit
  `signals`/`signals_only` clauses, the call gets a fresh exceptional-outcome
  flag/value. The callee’s `signals` clauses are assumed on the matching
  exceptional path, `signals_only` restricts the thrown type (or forbids an
  exceptional exit for `\nothing`), and the callee's `ensures` is assumed only
  when the call did not throw (`!$exc`). Assumptions are per spec case, guarded
  by that case’s `requires`. A callee without explicit signals clauses keeps the
  residual normal-completion default: `ensures` is assumed unconditionally and
  no exceptional call outcome is modelled.
* JML termination and read-frame clauses: `diverges true` /
  `diverges_redundantly true` (“may diverge”, no termination obligation) and
  `accessible \everything` (no read restriction) are accepted as no-ops. Every
  other `diverges`/`accessible` shape is rejected with a source-anchored
  diagnostic, because termination reasoning and read frames are not modeled.
* Constructors: instance field initializers and instance initializer blocks run
  in JLS 12.5 textual order before the constructor body, over the JLS default
  entry state (`0` / `false` / `null`); static initializer blocks are rejected
  unless empty (class initialization is not modeled).
* Arrays: one-dimensional initializers (`new T[]{...}`, `T[] a = {...}`) bind
  the length and every element store; `char[]` element reads zero-extend while
  `byte[]`/`short[]` sign-extend. For-each is modeled for array operands only:
  `for (T x : arr)` is desugared to an index loop over `arr.length`/`arr[i]`.
  An `Iterable`/collection operand is rejected up front with a structured
  diagnostic — the engine does not execute `iterator()`/`hasNext()`/`next()`,
  so an index-loop desugaring would be unsound. Compound element assignments
  (`a[i] /= 2`, `%=`, `>>=`, `>>>=`, …) keep the element type through the
  cloned read, so the extension behavior is the same as for a direct read.
  Array locations hold SMT arrays only: a non-array-sorted store such as
  `data = (int[]) o` (`U`-sorted) is rejected with a structured diagnostic
  instead of an ill-sorted equality; the literal `null` and array-valued stores
  are modeled as before. Array covariance and
  `ArrayStoreException` are modeled for arrays allocated directly in the body:
  `Object[] a = new String[1]` records `String` as the runtime component type,
  so `a[0] = new Object()` emits a falsifiable `array-store` runtime type-match
  obligation (discharged by the `typeof`/`instanceof` fact of a `new String()`,
  and statically discharged for values whose Java type is assignable to the
  component type, for `null`, for primitive elements, and for every `Object[]`
  store). The residual limitation is an array whose runtime component type is
  not statically known — a parameter, field, callee result, alias, or
  loop-merged allocation: those keep the older model and emit no obligation.
* JML bounded `\sum` (`jmlSum`/`jmlCount`): a generalized quantifier
  `\sum T j; lo <= j && j < hi; a[j]` over a direct array read is modeled as the
  lazily declared recursive function `(jmlSum a lo hi)` with the element result sort
  (FP element arrays stay rejected: the summation recurrence is integer-only). The
  count/indicator idiom `\sum T j; lo <= j && j < hi; a[j] == v ? 1 : 0` — also
  `v == a[j] ? 1 : 0`, parenthesized, and with `v` an *outer* binder value as in
  `\forall int a; …; \sum int b; …; votes[b] == a ? 1 : 0` — is modeled as
  `(jmlCount a lo hi v)` with the array's **index** result sort (`Int` in UNBOUNDED,
  `(_ BitVec 32)` in BOUNDED), because a count is an integer, not an element. Both
  functions unfold along the range (`hi <= lo` → `0`) and are declared once per
  query and array sort, with deterministic, SMT-safe sort suffixes (e.g.
  `jmlCount$Int_fp64`). Counts accept any element sort, including FP: the indicator
  uses IEEE-754 `fp.eq` for FP elements, so `NaN` is unequal to itself and
  `+0.0 == -0.0` (as in Java/JML); other elements compare with SMT-LIB `=`.
  Both recurrence steps are guarded by `lo <= hi` (and, in BOUNDED, by the signed
  maximum, where `hi+1` would wrap); an unguarded step also constrains the empty
  range, where it forces every element to zero (sum) or to differ from `v` (count)
  and turns the whole query unsat. The guarded model is **sound**: a direct `\sum`
  over known contents refutes a wrong total instead of proving every obligation
  vacuously. Any other `\sum` shape (multi-variable binders, missing/extra range
  conjuncts, non-array terms, and conditional terms that are not the count idiom)
  is rejected with a structured `UnsupportedFeatureException`. Array lengths use
  the real per-sort length function in both modes; the earlier BOUNDED fold into an
  undeclared `$len_<symbol>` constant (which Z3 rejected and which was not tied to
  the array's actual length) has been removed, so a `\sum` bounded by `a.length`
  can use the known length. Known solver limitation: the BOUNDED KeyFor-style
  loop invariant over a symbolic prefix (`jmlSum`/`jmlCount` at an abstract
  `\index`) is not discharged by Z3 — it reports `UNKNOWN`/`FAILED`, never a
  vacuous proof; UNBOUNDED proves it.
* Java type hierarchy: `T`/`U` sorts with `subtype`/`instanceof`/`cast`/`typeof`;
  instance fields read/written on arbitrary receivers via per-field heap selectors.
* Abstract string model (`--check-string-index`, on by default): `equals`,
  `charAt`/`codePointAt`, `concat`, `indexOf` (both overloads), `substring`,
  `startsWith`, `replace(char, char)`, `length`, `isEmpty` and `contains`, plus
  Java `String +` concatenation. `String + String`, `String + char` (the
  character becomes a fresh one-character string) and a `null` literal operand
  (rendered as `"null"`) are modeled; the result is always non-null. Other
  operand types (`int`, `long`, `boolean`, objects, `char[]`, …) require Java's
  `String.valueOf` conversion, which the model does not have, so they are
  rejected with a source-anchored diagnostic instead of an ill-sorted query.
  With the flag off, a string `+` is rejected the same way.
* JML/KeY sequences (UNBOUNDED mode only; BOUNDED rejects them): `\seq` ghost
  fields of the enclosing type, `//@ set f = e;` statements on a ghost field or
  local, `\bigint` casts (the identity on mathematical integers), and the sequence
  terms `s.length`, `s[i]`, `==`/`!=` (extensional), `\seq_empty`,
  `\seq_singleton`, `\seq_concat`, `(\seq_def int q; lo; hi; e)`,
  `\dl_seqSwap` and `\dl_seqPerm`. Sequences are an uninterpreted sort with
  Dafny-style axioms (length, element access, one axiom family per constructor);
  their standard model is the finite integer lists. Elements are integers, and an
  out-of-range read is unspecified, as in KeY. `\dl_seqPerm` is axiomatized by
  what multiset equality implies (an equivalence, equal lengths, a swap of two
  elements is a permutation), not defined, so a permutation that needs counting
  arguments cannot be proven. A `\seq_def` is named by a fresh constant and is
  rejected under a quantifier. Ghost fields live in the flat `this.f` slot: a
  call on another receiver whose frame names a ghost field is rejected. A false
  sequence contract is often `UNKNOWN` rather than `FAILED` (the solver cannot
  build a counterexample against the quantified axioms).
* Type predicates: `subtype`, `instanceof` and `typeof` are independent
  uninterpreted predicates: only the ground `typeof`/`instanceof` facts emitted
  for an allocation (under `checkCast`) tie a value to its sort, and no
  post-processing axiom derives `instanceof` along the subtype edges. Relating
  those predicates globally is future work; the VCG rejects or over-approximates
  such queries rather than assuming a stronger type theory.
* Optional runtime checks (`VcgOptions`): division-by-zero, array bounds, and signed
  arithmetic overflow.
* Java 14 switch expressions with constant arrow arms (including `case null`) and
  text blocks are translated. Switch expressions also lower type/record pattern
  arms and `when` guards; block/`yield`/`throw` arms are rejected with structured
  diagnostics.
* Java pattern matching: `instanceof` type patterns, record patterns, and pattern
  switches (including `when` guards) are lowered to guards plus per-branch
  pattern bindings. Record-pattern components are matched individually (reference
  components get an `instanceof` test and a non-null binding fact), so a `null`
  component does not select the arm. Java `assert` is checked as an assertion obligation.

* Datatypes, strings, specification calls and exceptional exits: `\datatype` sorts
  are declared after the base type sorts `T`/`U`, so reference-typed components map to
  `U`; datatype term lookup only applies when no Java method resolves and validates
  constructor/selector/function arity and clause pattern overlap (contradictory or
  overlapping function clauses are rejected). A method call in a specification
  expression must be a pure modeled operation (model method, datatype function,
  `\seq` function, or a modeled `String` operation under `--check-string-index`);
  impure calls are rejected instead of havocking/emitting obligations in a contract.
  `String.length()` modeling requires the resolved receiver (or `this`'s enclosing
  type) to be exactly `java.lang.String`/`StringBuilder`/`StringBuffer`; other
  classes' `length()` calls resolve normally. Inlined calls propagate their
  `$exc`/`$excval` flags into the caller (so a surrounding `try/catch` catches a
  throwing inlined body), constructor contract calls with `signals`/`signals_only`
  model a fresh exceptional outcome, and non-helper instance methods also check the
  class invariant on exceptional exit. Java identifiers starting with `$` are
  rejected because that prefix is reserved for internal SMT constants.
## Unsupported constructs

Constructs without a sound model are rejected up front with a structured
`UnsupportedFeatureException` carrying a source range: lambdas, method
references, anonymous classes, enums, block contracts, try-with-resources,
for-each over a non-array `Iterable`/collection operand (only array for-each is
modeled), and JML keywords/binders outside the supported set. `var` local variable
declarations (type inference is not modeled) and generic type variables in the
verified callable or its enclosing type (parameters, return types, locals and
fields whose resolved type is a type variable) are rejected as well; ordinary
parameterized reference types such as `List<String>` remain supported because
their type arguments are erased to the reference sort. An `assignable` frame
expression the engine cannot map soundly (for example a conditional, a nested
selector such as `p.f.g`, or an array-field entry of a non-`this` receiver) is
rejected the same way at the method self-check, at contract call sites and in
loop contracts, rather than being widened to `\everything`. Other unsupported Java
constructs include labeled statements, `synchronized` blocks, local classes, and
multi-dimensional arrays. A callee's JML `signals`/`signals_only` clauses are
assumed at contract call sites (see above); the verified callable's own clauses
are checked. `diverges` clauses other than `diverges true` and `accessible`
clauses other than `accessible \everything` are rejected: termination and read
frames are not modeled. Instance initializer blocks and
non-constant instance field initializers are executed for constructor
verification only. Class initialization is not modeled: a non-empty
`static { ... }` initializer block of the enclosing type is rejected with a
source-anchored `UnsupportedFeatureException` (an empty block is allowed, and a
`static final` field initializer keeps folding to its constant value), because
its effects are neither executed at callable entry nor soundly assumable — a
mutable static field may have been modified by earlier code. Constant-final
assignments inside a static block are not folded either: such a block is
non-empty and therefore rejected. Non-constant static field initializers remain
unmodeled (left unconstrained). Constructs inside
those initializers go through the same supported-construct gate, and an
unmodelled method call in an initializer fails loudly unless
`--allow-unrefined-calls` is set. A constructor `requires` that mentions an
instance field sees the field's default value; a non-default requirement makes
the constructor uncallable and its postconditions vacuously proved. Datatype- and
record-sorted fields have no modelled default and stay unconstrained.
Floating-point is modelled as IEEE-754 in **both** verification modes:
`float` is SMT-LIB binary32 (`(_ FloatingPoint 8 24)`) and `double` is binary64
(`(_ FloatingPoint 11 53)`), with round-to-nearest-even (the Java/JEP 306 strict
semantics). This covers literals (built from the exact Java bit pattern, never a
decimal re-parse), parameters, returns, locals, instance and inherited fields,
`float[]`/`double[]` elements, and JML `\datatype` components and function
signatures; the `Float`/`Double` constants `NaN`, `POSITIVE_INFINITY`,
`NEGATIVE_INFINITY`, `MAX_VALUE`, `MIN_VALUE` and `MIN_NORMAL` resolve to their
exact values, as do `Integer`/`Long` `MAX_VALUE`/`MIN_VALUE`.

Arithmetic uses `fp.add`/`fp.sub`/`fp.mul`/`fp.div` with rounding mode `RNE`. Java's
`%` is C's `fmod` (truncated remainder, sign of the dividend) — **not** the IEEE-754
`remainder`, which is what SMT-LIB's `fp.rem` computes (nearest quotient). The model
therefore derives the fmod result from `fp.rem` on the operand magnitudes and
corrects by one divisor where the two differ (an exact operation), and Java's `%`
semantics are pinned by tests with positive/negative dividends *and* divisors.
Comparisons are `fp.lt`/`fp.leq`/`fp.gt`/`fp.geq`, and Java `==`/`!=`
is `fp.eq`, so `NaN` is unequal to itself and `+0.0 == -0.0`. Conversions follow
JLS 5.1.2/5.1.3: `int`/`long` → `float`/`double` rounds (`long` → `float` goes
through the exact mathematical integer to avoid double rounding), `float` →
`double` is exact, `double` → `float` rounds, and an explicit `(int)`/`(long)`
cast truncates toward zero and saturates (`NaN` → `0`, out-of-range → `MIN_VALUE`/
`MAX_VALUE`, exactly as the JVM) before a narrower `(byte)`/`(short)`/`(char)`
cast keeps the low bits. An `int`/`long` operand of an FP operation is promoted
(`double` wins over `float`, `float` wins over the integers).

Residual limits: floating-point stays outside the abstract-string model (`"" + f`
and `String.valueOf(f)` are rejected), auto-boxed `Float`/`Double` references are
rejected (no boxing model), `\sum` over an FP array is rejected (the summation
recurrence is integer-only; the count/indicator shape `a[j] == v ? 1 : 0` *is*
supported over FP arrays, with IEEE-754 `fp.eq`), and `\datatype` components are compared with SMT-LIB
`=` — bitwise on FP — so a datatype term with a `NaN` component is equal to
itself and `+0.0`/`-0.0` components are distinct. Bitwise/shift operators on FP do
not exist in Java and stay unsupported.

Boxed primitive types are not modeled either: `Integer`, `Long`, `Boolean`,
`Character`, `Short` and `Byte` (and the reference types `Float`/`Double`) are
rejected in parameters, return types, locals, casts and enclosing-type fields —
including arrays of boxed elements — with
`unsupported: boxed type 'java.lang.Integer' (auto-boxing/unboxing is not modeled)`,
so a class with such a field is not verifiable. A boxed type that only appears as
a method-call result (for example `Integer.valueOf(1)`) is a residual limitation:
it is currently not rejected up front and may still fail later.

## CLI

The `jmltk` CLI exposes a `vcg` subcommand:

```
jmltk vcg --unbounded [--loop-invariant|--loop-unroll N] [--check-division] \
          [--check-index] File.java ...
```

Parses the files with symbol resolution, runs the VCG on every JML-annotated
callable, and prints a per-condition line (`ok` / `FAIL` / `????`) followed by a
summary.

## LSP

The language server exposes a `Verify method (VCG)` code-lens on JML-annotated
methods (`jml.verify.vcg`). Activating it runs the generator and reports the
`proven / failed / unknown` counts (and failing condition descriptions) to the
client.

## Known tooling limitation: `verify()` rewrites the AST

`Vcg.verify()` normalises the *live* `MethodDeclaration`/`ConstructorDeclaration`
body in place: single-statement branches become blocks, `instanceof` pattern
conditions are replaced by the equivalent test and the pattern bindings are
materialized as declarations (`if (o instanceof P p) { … }` becomes
`if (o instanceof P) { P p = (P) o; … }`), and array initializers become
`new T[]{...}` creations. Other loop/switch conditions are left in place; their
selectors are atomized when the statement is executed.
A caller must re-parse (or clone before the call) if it needs the original tree.

The rewrite is deliberate: the normalizer keeps nodes attached to their compilation
unit because symbol resolution is what supplies field sorts, call targets and cast
types. A clone-based variant (`normalize(body.clone())`) was measured against the
whole `:tools:vcg:test` suite — every clone is detached, resolution fails, and the
queries change (pattern switches, `instanceof` statements, array initializers,
contract callees, field maps). A non-destructive `verify()` therefore needs a
resolution side-table for the detached tree; until then the behaviour is documented
rather than silently changing.

## Source layout

| File | Purpose |
| ---- | ------- |
| `Normalizer.kt` | Normalises a statement block into three-address form (simple assignments, desugared loops/switch, JML assert/assume) |
| `ir/NfStmt.kt` | The normal-form IR nodes |
| `Vcg.kt` | The SP-based condition generator over the normal form |
| `ExprTranslator.kt` | (JML) expression to SMT, against the current SSA environment |
| `VcgOptions.kt` / `VcgContext` | Configuration and task context |
| `VcgResult.kt` | `VerificationCondition` + solver checking |
