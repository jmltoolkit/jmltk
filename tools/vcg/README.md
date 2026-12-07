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
  (`VerificationMode.UNBOUNDED`, mathematical integers) data types.
* Loops: unrolling (with a global default depth and per-loop overrides) or abstraction
  by invariant / loop contract (including `decreases`, `breaks`, `continues`).
* Method calls: inlining or replacement by the callee's JML contract (assert
  precondition, havoc assignable locations, assume postcondition). The
  supported-construct gate is applied to inlined callee bodies and enum-member
  callees.
* Frame self-check: the verified method's own *direct* heap writes — field stores
  (`this.f`, `o.f`, static fields) and array element stores (`a[i] = v`) — are
  checked at exit against its `assignable` clauses. A case without a clause is the
  JML default `\everything` and imposes no check; `\everything` likewise; `\nothing`
  rejects any direct write; field entries cover the matching normalized key (bare
  `f` normalizes to `this.f`, a static field keeps its bare key); `a[*]` covers
  every index and `a[i]` covers a write to the same, provably equal index. Writes
  performed by called methods are out of scope (the callee's own frame and the
  call-site havoc handle them), and unsupported frame shapes are rejected instead
  of being treated as `\everything`.
* Exceptions: `try/catch/finally` are encoded via abrupt-completion flags,
  including multi-catch (`catch (A | B e)`); the last catch’s handled path
  resumes after the try, and catch/`finally` rethrows are preserved. JML
  `signals` clauses are parsed but not yet checked.
* Constructors: instance field initializers and instance initializer blocks run
  in JLS 12.5 textual order before the constructor body, over the JLS default
  entry state (`0` / `false` / `null`); static initializer blocks are not
  modeled.
* Arrays: one-dimensional initializers (`new T[]{...}`, `T[] a = {...}`) bind
  the length and every element store; `char[]` element reads zero-extend while
  `byte[]`/`short[]` sign-extend.
* Java type hierarchy: `T`/`U` sorts with `subtype`/`instanceof`/`cast`/`typeof`;
  instance fields read/written on arbitrary receivers via per-field heap selectors.
* Optional runtime checks (`VcgOptions`): division-by-zero, array bounds, and signed
  arithmetic overflow.
* Java 14 switch expressions with constant arrow arms (including `case null`) and
  text blocks are translated. Switch expressions also lower type/record pattern
  arms and `when` guards; block/`yield`/`throw` arms are rejected with structured
  diagnostics.
* Java pattern matching: `instanceof` type patterns, record patterns, and pattern
  switches (including `when` guards) are lowered to guards plus per-branch
  pattern bindings. Java `assert` is checked as an assertion obligation.

## Unsupported constructs

Constructs without a sound model are rejected up front with a structured
`UnsupportedFeatureException` carrying a source range: lambdas, method
references, anonymous classes, enums, block contracts, try-with-resources, and
JML keywords/binders outside the supported set. An `assignable` frame expression
the self-check cannot reason about (for example a conditional or a cast over a
location) is rejected the same way when the body has a direct heap write, rather
than being widened to `\everything`. Other unsupported Java
constructs include labeled statements, `synchronized` blocks, local classes, and
multi-dimensional arrays. JML `signals`/`signals_only` clauses are parsed but
not checked. Instance initializer blocks and
non-constant instance field initializers are executed for constructor
verification only; static initializer blocks are not modeled. Constructs inside
those initializers go through the same supported-construct gate, and an
unmodelled method call in an initializer fails loudly unless
`--allow-unrefined-calls` is set. A constructor `requires` that mentions an
instance field sees the field's default value; a non-default requirement makes
the constructor uncallable and its postconditions vacuously proved. Datatype- and
record-sorted fields have no modelled default and stay unconstrained.
Floating-point is not modeled either: `float`/`double`
literals and types (parameters, returns, locals, casts and contract expressions)
are rejected, as are `float`/`double` fields of the enclosing type — including
`float[]`/`double[]` arrays — so a class with such a field is not verifiable.
Known gaps (not rejected yet): `float`/`double` fields inherited from a
supertype, and `\datatype` components of those types.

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

## Source layout

| File | Purpose |
| ---- | ------- |
| `Normalizer.kt` | Normalises a statement block into three-address form (simple assignments, desugared loops/switch, JML assert/assume) |
| `ir/NfStmt.kt` | The normal-form IR nodes |
| `Vcg.kt` | The SP-based condition generator over the normal form |
| `ExprTranslator.kt` | (JML) expression to SMT, against the current SSA environment |
| `VcgOptions.kt` / `VcgContext` | Configuration and task context |
| `VcgResult.kt` | `VerificationCondition` + solver checking |
