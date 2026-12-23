# tools/jmlstub Review-Fix Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Make `.java` stubbing actually strip implementations while preserving JML, implement `--merge`, and produce resolvable JRE/class stubs with safe tests.

**Architecture:** Keep the three front ends (`StubGenerator`, `ClassStubGenerator`, `JREClassStubGenerator`) but add a shared stub-AST builder for types/fields/constructors/methods. `StubGenerator` parses with JML enabled, applies a body-stripping transformer and configured options. `JmlStubCombiner` merges members/clauses per documented policy. JRE/class generators emit canonical generic/type-aware source. Golden tests use temp dirs and compile/reparse checks.

**Tech Stack:** Kotlin, JavaParser/JML AST, Javassist, reflection, JUnit 5.

**Spec:** `doc/design/tools-review.md` (section `jmlstub`).

## Global Constraints

- JDK 21; `./gradlew` only.
- CLI contract: `stubby` output must be compilable/parseable stub source; existing golden format may
  be updated where it encodes bugs.
- Never write into tracked `src/test/resources` during tests; use `@TempDir`.
- Every task ends green on `:tools:jmlstub:test` + `:tools:cli:test` where CLI changes, `spotlessCheck`,
  one commit (`fix(jmlstub): …`).

## Review Focus

1. Source file with method `return 42;` and JML `requires x > 0; ensures \result > 0;` — stub has no
   body and still contains the JML clauses (Task 1).
2. `--merge` of two files declaring same class with different methods — both methods preserved per
   policy (Task 2, plus CLI wiring in cli plan).
3. `record R() {}` not relevant here; JRE `java.util.List<E>` stub includes `<E>` and compiles/resolves
   (Task 3).
4. `.class` generation repeated in one JVM for same class — no duplicate-class-definition error (Task 4).
5. Any test run in a clean or shared temp filesystem — never deletes `/tmp` or writes into `src/` (Task 5).

---

### Task 1: Strip bodies and preserve JML in `StubGenerator`

Covers JS-H1, JS-H2.

**Files:**
- Modify: `tools/jmlstub/src/main/kotlin/io/github/jmltoolkit/jmlstub/StubGenerator.kt`
- Modify: `StubConfig`/options usage in same module
- Test: `tools/jmlstub/src/test/kotlin/io/github/jmltoolkit/jmlstub/JmlStubGeneratorTest.kt`

**Interfaces:**
- Parser built with `ParserConfiguration().setProcessJml(true)` when JML keys/preserve enabled;
  configured `jmlKeys` cleared/replaced correctly.
- Transformer clears executable method/constructor/initializer bodies (leaving `{}` or no body) and
  applies `preserveContracts`, `addGeneratedAnnotation`, `throwUnsupportedForStubs`, `jmlKeys`
  (implement each or remove from public `StubConfig` with KDoc).
- Test asserts output does not contain `return 42;` and contains actual `requires`/`ensures` AST nodes
  (not vacuous `contains("compute")`).

- [ ] **Step 1: Write failing tests** for source stubbing body removal and JML contract preservation,
  config option effects; assert via reparsed AST.
- [ ] **Step 2: Run `./gradlew :tools:jmlstub:test --tests "*JmlStubGeneratorTest*"` → FAIL.**
- [ ] **Step 3: Implement** body stripping/JML parser configuration/option handling; decide/remove
  unused config fields with KDoc.
- [ ] **Step 4: Run tests → PASS.**
- [ ] **Step 5: Commit** `fix(jmlstub): strip method bodies and preserve JML contracts`.

---

### Task 2: Implement `JmlStubCombiner` merging

Covers JS-H3.

**Files:**
- Modify: `tools/jmlstub/src/main/kotlin/io/github/jmltoolkit/jmlstub/JmlStubCombiner.kt`
- Test: `JmlStubGeneratorTest.kt` or new `JmlStubCombinerTest.kt`

**Interfaces:** `combine(units: List<CompilationUnit>): CompilationUnit` merges types with same qualified
name: fields/methods additive (avoid duplicate signatures; first or latest wins per documented rule),
contracts from latest unit merged into chosen member; imports unioned; empty input throws
`IllegalArgumentException`. Remove dead imports/loop/config.

- [ ] **Step 1: Write failing tests** with two units defining `class A { void m(); }` and
  `class A { void n(); /*@ ensures true; @*/ }`; assert both methods, contract, and imports present.
- [ ] **Step 2: Run to confirm failure.**
- [ ] **Step 3: Implement** merging with deterministic order and cloning to avoid parent aliasing;
  document policy in KDoc.
- [ ] **Step 4: Run tests → PASS.**
- [ ] **Step 5: Commit** `fix(jmlstub): implement specification/class merging`.

---

### Task 3: Correct JRE stub generation for generics, nested types, annotations, arrays

Covers JS-H4, JS-M9, JS-M10, JS-M12.

**Files:**
- Modify: `tools/jmlstub/src/main/kotlin/io/github/jmltoolkit/jmlstub/JREClassStubGenerator.kt`
- Maybe shared AST builder created in Task 4; create it here if convenient
- Test: `JmlStubGeneratorTest.kt`, update `src/test/resources/JREstubs/expected/*` goldens in place

**Interfaces:**
- Emit class/method type parameters from reflection `typeParameters`; use `genericSuperclass`/
  `genericInterfaces`/`genericType` with canonical nested names (`java.lang.invoke.MethodHandles.Lookup`)
  and imports; field/method types parsed via `StaticJavaParser.parseType`/`Type` construction rather
  than `ClassOrInterfaceType(String)`; primitive/array types correct.
- Annotation conversion uses `NullLiteralExpr`, char literal, `ArrayExpr`/proper literal for primitive
  arrays, `ClassExpr`, qualified enum constants; add needed imports; skip/handle synthetic members
  consistently; filter constructors visibility consistently with chosen policy.
- `StubConfig` unused fields removed/implemented; `Class.forName` failures become clear error.

- [ ] **Step 1: Write failing tests** for `List<E>`, `String` return type generics, nested class name,
  array field import, annotation values (null/char/int[]/Class/enum). Add a test that reparses output
  and resolves types against a minimal type solver or compiles representative stubs.
- [ ] **Step 2: Run to confirm failures.**
- [ ] **Step 3: Implement** generic/type-aware generation; regenerate/update goldens; remove debug
  `println`/empty loops/dead imports (JS-L14, JS-L15).
- [ ] **Step 4: Run tests → PASS.**
- [ ] **Step 5: Commit** `fix(jmlstub): generate resolvable generic JRE stubs`.

---

### Task 4: Harden `ClassStubGenerator` and share AST builder

Covers JS-M7, JS-M8, JS-M13.

**Files:**
- Create: `tools/jmlstub/src/main/kotlin/io/github/jmltoolkit/jmlstub/StubAstFactory.kt`
- Modify: `ClassStubGenerator.kt`, `JREClassStubGenerator.kt`, `StubGenerator.kt`,
  `tools/jmlstub/build.gradle.kts`
- Test: new `ClassStubGeneratorTest.kt`

**Interfaces:**
- Per-generation `ClassPool` (or `detach` `CtClass` in `finally`) and append class/dependency roots;
  repeated generation of same class succeeds.
- Shared factory builds types/fields/constructors/methods with consistent visibility/synthetic
  filtering and deterministic sorting.
- Build: remove unused `:tools:utils` api, dedupe `:jmlparser-core`, declare Javassist `implementation`.

- [ ] **Step 1: Write failing tests** generating same class twice in one JVM, generating a class with
  reference/array/generic fields, verifying deterministic member order and filter policy.
- [ ] **Step 2: Run to confirm failure (duplicate definition error).**
- [ ] **Step 3: Implement** pooled lifecycle/shared builder/dependency cleanup.
- [ ] **Step 4: Run tests → PASS.**
- [ ] **Step 5: Commit** `fix(jmlstub): isolate class pools and unify stub AST construction`.

---

### Task 5: Fix test safety, glob handling, docs, and coverage

Covers JS-H5, JS-M6, JS-M11, JS-L16, JS-L17.

**Files:**
- Modify: `StubGenerator.kt` (`matchesPattern`), test files and resources,
  `ClassStubGenerator.kt`/`JREClassStubGenerator.kt` KDoc, `tools/jmlstub/src/test/resources`
- Test: `JmlStubGeneratorTest.kt`, new pattern tests

**Interfaces:** `matchesPattern` treats `**` as zero-or-more package segments and escapes regex
metacharacters including `\`; KDoc on public generator classes/methods; tests use `@TempDir`, close
`Files.list` streams, never write into tracked resources.

- [ ] **Step 1: Write failing  tests** for `com.**.MyClass` matching `com.MyClass`, `**.MyClass`
  matching `MyClass`, backslash escapes; replace temp-dir test with `@TempDir` plus real assertions;
  move golden "actual" output to temp dir.
- [ ] **Step 2: Run to confirm failures.**
- [ ] **Step 3: Implement** glob fixes, test cleanup, KDoc, remove debug stdout, clean unused fixtures.
- [ ] **Step 4: Run** `./gradlew :tools:jmlstub:test spotlessCheck` → PASS.
- [ ] **Step 5: Commit** `fix(jmlstub): harden glob matching and test isolation`.

## Parallel-review addenda

- Task 3/4: `ClassStubGenerator` must not assign `null` bodies to constructors/concrete methods; varargs
  must keep `...` (not `transient`); generic type variables must be declared on generated types/methods.
  Add tests asserting reparsed generated Java has those properties.
