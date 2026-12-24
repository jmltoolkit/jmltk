# tools/build-helpers Review-Fix Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Make the KSP rule-doc processor fail loudly on misconfiguration, handle KSP rounds/declarations correctly, and stop dragging parser dependencies onto the processor classpath.

**Architecture:** Keep the single-processor design; validate options in the provider, make `SpecialDocsProcessor` round-aware, use the explicit resource output API, and add unit tests with fake KSP `CodeGenerator`/`Resolver`. Replace `standard-kotlin` with a minimal JVM/Kotlin convention for this build-tool module.

**Tech Stack:** Kotlin, KSP `SymbolProcessorProvider`, Gradle convention plugins, JUnit 5.

**Spec:** `doc/design/tools-review.md` (section `build-helpers`).

## Global Constraints

- JDK 21; `./gradlew` only.
- Module must not expose `jmlparser-core` to `:tools:lint`'s KSP processor classpath.
- Service descriptor at `src/main/resources/META-INF/services/com.google.devtools.ksp.processing.SymbolProcessorProvider` must stay tracked.
- Every task ends green on module tests, `spotlessCheck`, and one commit (`fix(build-helpers): …`).

## Review Focus

1. Missing/typo'd `specialInterface` KSP argument — build fails with a clear message (Task 1).
2. Two classes in both top-level and nested/object scopes — both produce docs (Task 2).
3. Duplicate qualified names across KSP rounds — one resource, warn on true collision (Task 3).
4. A declaration without a containing `KSFile` — skipped without NPE (Task 2).
5. Fresh checkout without generated resources — test asserts the service descriptor loads and docs are emitted for `:tools:lint` rules (Task 4).

---

### Task 1: Fail fast and remove unused `output` option

Covers BH-M1, BH-M2.

**Files:**
- Modify: `tools/build-helpers/src/main/kotlin/SpecialDocsProcessorProvider.kt`
- Create: `tools/build-helpers/src/test/kotlin/io/github/jmltoolkit/buildhelpers/kdoc/SpecialDocsProcessorProviderTest.kt`
- Modify: `tools/build-helpers/build.gradle.kts` (add test deps via minimal convention)

**Interfaces:**
- `SpecialDocsProcessorProvider.create(environment: SymbolProcessorEnvironment): SymbolProcessor`
  reads `environment.options["specialInterface"] ?: error("KSP option 'specialInterface' is required")`.

- [ ] **Step 1: Write failing test** constructing an environment map without `specialInterface` and
  asserting `IllegalStateException` with that message; also assert an unknown `output` option no longer
  appears in `environment.options` handling (option removed from docs/build script if present).
- [ ] **Step 2: Run `./gradlew :tools:build-helpers:test` → FAIL.**
- [ ] **Step 3: Implement** literal error, delete dead `resourceFolder`/`output` read, update KDoc.
- [ ] **Step 4: Run tests → PASS.**
- [ ] **Step 5: Commit** `fix(build-helpers): fail fast on missing specialInterface option`.

---

### Task 2: Traverse nested declarations and handle missing containing files

Covers BH-M3, BH-M4, BH-L1.

**Files:**
- Modify: `SpecialDocsProcessorProvider.kt`
- Test: same test file (or `SpecialDocsProcessorTest.kt`)

**Interfaces:**
- Processor scans all `KSClassDeclaration`s recursively via `KSDeclaration.declarations`; skips when
  `file == null`; uses `codeGenerator.createNewFileByPath(Dependencies(aggregating = false, sourceFile),
  "META-INF/docs/$qualifiedName.md", "md")`.

- [ ] **Step 1: Write failing tests** with fake `KSFile` containing a top-level rule and a nested class
  implementing the target; assert two generated files and their paths. Add a declaration whose
  `containingFile == null`; assert no exception and no file.
- [ ] **Step 2: Run to confirm failure.**
- [ ] **Step 3: Implement** recursive traversal (do not recurse into target interface itself), null
  check, per-file non-aggregating dependency, `createNewFileByPath`, and move logging after null/doc
  checks. Decide explicit inclusion rules: include concrete classes only (`ClassKind.CLASS`, not
  abstract) and exclude the target interface itself; test both `LintRuleVisitor` exclusion and rule
  inclusion.
- [ ] **Step 4: Run tests → PASS.**
- [ ] **Step 5: Commit** `fix(build-helpers): traverse nested rules and use per-file docs dependencies`.

---

### Task 3: Make resource emission round- and collision-safe

Covers BH-M5, BH-L3.

**Files:**
- Modify: `SpecialDocsProcessorProvider.kt`
- Test: same test file

**Interfaces:**
- `SpecialDocsProcessor` keeps `processed: MutableSet<String>`; skips already-emitted qualified names;
  logs warning when two distinct declarations map to the same docs path; no empty `catch`.

- [ ] **Step 1: Write failing tests** where `process` is invoked twice with the same file (second must
  emit nothing and not throw) and where two declarations share a qualified name (warn captured via
  logger).
- [ ] **Step 2: Run to confirm failure.**
- [ ] **Step 3: Implement** round tracking, duplicate-name detection before `.toMap()`, remove empty
  catch (`FileAlreadyExistsException` handling preserved only for already-processed names), fix
  formatting of the catch block.
- [ ] **Step 4: Run tests → PASS.**
- [ ] **Step 5: Commit** `fix(build-helpers): make rule-doc generation multi-round safe`.

---

### Task 4: Lighten the build convention and add an end-to-end lint docs test

Covers BH-M6, BH-M7, BH-L2.

**Files:**
- Modify: `tools/build-helpers/build.gradle.kts`
- Modify: `build-logic/src/main/kotlin/` (only if a shared lightweight convention is needed)
- Modify: `tools/lint/build.gradle.kts` only if configuration changes
- Test: `tools/build-helpers/src/test/kotlin/.../SpecialDocsProcessorProviderTest.kt`

**Interfaces:**
- `tools/build-helpers` applies only `kotlin("jvm")` + Java conventions + `implementation(ksp-api)`;
  no `jmlparser-core`, no test bundles beyond JUnit 5; add `testImplementation` for KSP/testing as
  needed.

- [ ] **Step 1: Write failing check** (Gradle configuration assertion or dependency test) asserting
  `:tools:build-helpers` runtime/processor classpath contains no `jmlparser-core`. Add test that
  ServiceLoader loads the provider from the packaged jar/resource.
- [ ] **Step 2: Verify failure** via `./gradlew :tools:build-helpers:dependencies --configuration runtimeClasspath`.
- [ ] **Step 3: Change build script** to minimal convention; keep service descriptor; run
  `./gradlew :tools:build-helpers:test :tools:lint:test` to verify generated docs still exist for all
  registered concrete rules (add a lint-side test if not already present).
- [ ] **Step 4: Run tests + `spotlessCheck` → PASS.**
- [ ] **Step 5: Commit** `build(build-helpers): decouple KSP processor from parser classpath`.
