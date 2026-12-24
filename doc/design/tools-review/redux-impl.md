# tools/redux Review-Fix Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Make lambda lifting, foreach counting, and record rewriting emit valid, faithful Java/JML, and make configuration/ServiceLoader actually work.

**Architecture:** Keep the `Transformer` interface and stateless transformation entry points. Fix each transformer independently: lambda replacer infers the target interface/resolves types and emits bodies/captures; foreach counter returns its replacement without self-replacing; record builder copies record metadata/constructors and replaces the node in its parent. Fix config key format and either provide a no-arg constructor + service descriptors or remove the dead ServiceLoader path.

**Tech Stack:** Kotlin, JavaParser/JML AST, JUnit 5, `javax.tools.JavaCompiler` (or JavaParser reparse) in tests.

**Spec:** `doc/design/tools-review.md` (section `redux`).

## Global Constraints

- JDK 21; `./gradlew` only.
- Coordinate with `tools/utils` Task 1: `findAndApply` no longer permits callbacks to self-replace.
- Every task ends green on `:tools:redux:test` + `spotlessCheck`, one commit (`fix(redux): …`).

## Review Focus

1. Lambda expression body `(String s) -> s` — generated method has `public`, `@Override`, and `return s;` (Task 1).
2. `Predicate<Integer> p = a -> a > 10` — implements `Predicate<Integer>`, not `Function`/`Consumer` (Task 2).
3. `AddForeachCountVariable().apply(cu)` on class with a foreach loop — terminates, replaces once, `\count` starts at 0 (Task 3).
4. `record R() {}` and `record R<T>(T x) implements Serializable {}` — produce parseable/compilable output (Task 4).
5. `ReduxConfig().disable(LambdaReplacer::class.java); ReduxFacade.create(config)` — skips replacer and loadable providers actually load (Task 5).

---

### Task 1: Attach lambda body and visibility in generated method

Covers RDX-H1.

**Files:**
- Modify: `tools/redux/src/main/kotlin/io/github/jmltoolkit/redux/LambdaReplacer.kt`
- Test: `tools/redux/src/test/kotlin/io/github/jmltoolkit/redux/LambdaReplacerTest.kt`

**Interfaces:** Generated `MethodDeclaration` gets `PUBLIC` + `@Override`, returns expression body
converted to `return expr;` when interface return type non-void, copies statement body directly;
static nested class where valid.

- [ ] **Step 1: Write failing test**: transform `Function<String,String> f = s -> s;`; assert output
  parses with JavaParser and contains `public String apply(String s) { return s; }` (AST assertions,
  not whitespace strings).
- [ ] **Step 2: Run `./gradlew :tools:redux:test --tests "*LambdaReplacerTest*"` → FAIL.**
- [ ] **Step 3: Implement** body attachment/visibility/`@Override` conversion.
- [ ] **Step 4: Run tests → PASS.**
- [ ] **Step 5: Commit** `fix(redux): generate complete lambda implementation methods`.

---

### Task 2: Resolve target functional interface, generics, parameters, captures

Covers RDX-H2, RDX-M1, RDX-M2, RDX-L4.

**Files:**
- Modify: `LambdaReplacer.kt`, `NameGenerator` (iterative/collision check)
- Test: `LambdaReplacerTest.kt` (use existing unused fixtures `lambda/Test*.java`)

**Interfaces:**
- `assignToType(lambda, context)` resolves expected functional interface from variable type/return
  type/argument type via symbol solver; fallback only when unknown and then boxed primitive return types.
- Implicitly typed lambda parameters get resolved parameter types (not `UnknownType`), any arity
  supported.
- Captured effectively-final locals/params passed via synthetic fields/constructor parameters; static
  method lambdas generate static class or pass `this` only when needed.
- `inferExpressionType` handles all return paths and surfaces resolution errors; no silent void
  fallback when target type is known.

- [ ] **Step 1: Write failing tests** for custom `TestPredicateInline` interface, `Predicate<Integer>`,
  `Function<Integer,Integer>` (primitive boxing), 3-parameter lambda, implicit `a -> a > 10`, lambda in
  static method, lambda capturing local.
- [ ] **Step 2: Run to confirm failures** (some reproduce `ParseProblemException`/`ASM could not be infered`).
- [ ] **Step 3: Implement** resolution/capture/name generation; compile generated source in tests via
  `ToolProvider.getSystemJavaCompiler()` with classpath including test fixture interface.
- [ ] **Step 4: Run tests → PASS.**
- [ ] **Step 5: Commit** `fix(redux): resolve lambda target types and captured state`.

---

### Task 3: Fix foreach count transformation and `findAndApply` contract usage

Covers RDX-H3, RDX-H4.

**Files:**
- Modify: `tools/redux/src/main/kotlin/io/github/jmltoolkit/redux/AddForeachCountVariable.kt`
- Test: create `AddForeachCountVariableTest.kt`

**Interfaces:** Callback must not call `replace`; returns a `BlockStmt` replacing the `ForEachStmt`
once. Declares `int \count = 0;` before a nested counter or resets it for the loop, and increments
after the loop body executes per iteration (handle `continue` semantics or document Java/JML loop
`\count` convention).

- [ ] **Step 1: Write failing tests:** apply transformer to `CompilationUnit` and directly to
  `ForEachStmt`; assert termination, single replacement, output reparses, `\count` has initializer `0`,
  increment order after body. Include non-block body and `continue`.
- [ ] **Step 2: Run to confirm current behavior hangs/fails (use timeout in test).**
- [ ] **Step 3: Implement** return-without-self-replace and correct init/increment placement (use
  `try/finally` style increment around body, or documented JML convention).
- [ ] **Step 4: Run tests → PASS.**
- [ ] **Step 5: Commit** `fix(redux): terminate foreach counting correctly`.

---

### Task 4: Fix `RecordClassBuilder` output validity and traversal

Covers RDX-H5, RDX-H6, RDX-H7, RDX-H8, RDX-M3, RDX-M4, RDX-M5, RDX-M6, RDX-M7, RDX-M8.

**Files:**
- Modify: `tools/redux/src/main/kotlin/io/github/jmltoolkit/redux/RecordClassBuilder.kt`
- Modify: `helper.kt` (if contract attach/print support needed)
- Test: `RecordClassBuilderTest.kt`

**Interfaces:**
- Zero-component records produce valid contracts (`ensures true;`, no empty `&&`).
- Copy type parameters, implemented types, annotations, comments; preserve member accessors; filter
  explicit canonical/compact constructors when transferring members and convert compact constructor
  body once.
- `apply(node)` traverses nested `RecordDeclaration`s and replaces each in its parent (via
  `record.replace(clazz)`), returning root.
- Generated JML: cast `o` before field access, guard `o != null`, define `id_means_equals` properly
  (quantified or removed if unspecified).
- Use `invariantKind` from `useInvariantFree`; define `addBodies` semantics (e.g. abstract class or no
  class output? choose: keep concrete with bodies only when true; document); `toString` matches record
  formatting; getter suppression checks zero-arg signature.
- Decide on `extends Record`: keep only if documented as verifier-only, otherwise remove; test with
  `javac` when output is intended to compile.

- [ ] **Step 1: Write failing tests** for zero components, generic + interface record, explicit and
  compact constructors, nested record replacement, reference component contracts, flags,
  overloaded component-named method, and reparse of generated output (plus `javac` check if applicable).
- [ ] **Step 2: Run to confirm failures** (`ParseProblemException` on empty record etc.).
- [ ] **Step 3: Implement** fixes; ensure constructor contracts printed (check core printer dependency
  and document/raise issue if core CSM cannot print them — in that case skip emitting unprintable
  contract or extend printer in a separate core task).
- [ ] **Step 4: Run tests → PASS.**
- [ ] **Step 5: Commit** `fix(redux): produce valid record rewrites in place`.

---

### Task 5: Fix config keys and ServiceLoader facade

Covers RDX-H9, RDX-H10, RDX-L2, RDX-L5 (unused lsp dep).

**Files:**
- Modify: `ReduxConfig.kt`, `ReduxFacade.kt`, `LambdaReplacer.kt` (no-arg ctor or provider)
- Create: `tools/redux/src/main/resources/META-INF/services/io.github.jmltoolkit.redux.Transformer`
- Modify: `tools/lsp/build.gradle.kts` (drop unused `:tools:redux` if no source references it)
- Test: new `ReduxConfigTest.kt`

**Interfaces:** `disable(clazz)`/`enable(clazz)` store `clazz.name`; `isEnabled` matches class name.
Providers file lists transformers that have no-arg constructors; `LambdaReplacer` gets a default
`NameGenerator` or factory provider. `getDisabled()` returns immutable copy; `apply` returns `List<Node>`.

- [ ] **Step 1: Write failing tests** for disable/enable by class name, `ServiceLoader` discovery,
  facade filtering, immutable disabled set.
- [ ] **Step 2: Run to confirm failure.**
- [ ] **Step 3: Implement** config key fix/service descriptor; remove unused LSP dependency.
- [ ] **Step 4: Run tests → PASS.**
- [ ] **Step 5: Commit** `fix(redux): make transformer configuration and discovery work`.

---

### Task 6: Test cleanup, KDoc, and fixture usage

Covers RDX-M9, RDX-L1, RDX-L3.

**Files:**
- Modify: `tools/redux/src/test/kotlin/io/github/jmltoolkit/redux/LambdaReplacerTest.kt`,
  `RecordClassBuilderTest.kt`, `helper.kt`, `AddForeachCountVariable.kt`, `Transformer.kt`
- Delete unused fixtures or convert to tests

**Interfaces:** no behavior change beyond cloning/reparenting safety and KDocs.

- [ ] **Step 1: Replace vacuous `assertThat(cu).isSameAs(cu)`/whitespace-string assertions** with
  AST/compile assertions; use or delete `lambda/Test*.java` fixtures; add tests for `helper.attachContract`,
  missing KDoc public APIs.
- [ ] **Step 2: Clone/move AST nodes consistently in record builder; remove dead `attachTypeSpec` or
  document/use it; fix filename capitalization (`helper.kt` optional) and KDocs.**
- [ ] **Step 3: Run** `./gradlew :tools:redux:test spotlessCheck` → PASS.
- [ ] **Step 4: Commit** `test(redux): assert transformer output semantics and clean fixtures`.
