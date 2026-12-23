# tools/utils Review-Fix Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Make the shared AST utilities safe to mutate and call, kill silent data loss in JML helpers, and cover them with tests.

**Architecture:** Keep the existing API surface where callers depend on it; tighten mutation contracts (`findAndApply`, `unroll`, `JavaTemplate`) to use snapshots, detached/attached discipline, and explicit errors. Replace the deprecated type construction and remove the unimplemented `createJointContract` mutation. Move the test fixture base class onto reliable classpath lookup.

**Tech Stack:** Kotlin, JDK 21, JavaParser/JML AST, JUnit 5 + Truth/AssertJ.

**Spec:** `doc/design/tools-review.md` (section `utils`).

## Global Constraints

- JDK 21 via Gradle toolchain; always `./gradlew`.
- Tests JUnit 5; prefer `var`; KDoc on public APIs with examples.
- Only touch `tools/utils/**` and the `tools/redux`/`tools/smt` call sites listed in tasks.
- Every task ends with green `./gradlew :tools:utils:test`, `spotlessCheck`, and one commit (`fix(utils): …`).
- Add one changelog bullet per user-visible fix under `tools/utils` in `doc/jmltk-changelog.md` when the fix lands.

## Review Focus

1. A root node matching the target predicate with descendants — all descendants are still visited (Task 1).
2. A callback returning a replacement node that contains the original node — no self-reference/cycle (Task 1).
3. Parsed nodes carrying line/block comments — `Pattern.match` still matches structurally (Task 6).
4. `TestWithJavaParser` subclass in another package — resource lookup resolves from classpath root, fails loudly if missing (Task 6).
5. Unsupported resolved types in `resolvedType2Type` — exception names the type and source shape (Task 3).

---

### Task 1: Make `Helper.findAndApply` contract and traversal safe

Covers UT-H1.

**Files:**
- Modify: `tools/utils/src/main/kotlin/Helper.kt`
- Test: `tools/utils/src/test/kotlin/io/github/jmltoolkit/utils/HelperTest.kt`

**Interfaces:**
- Produces: `fun findAndApply(clazz: Class<out Node>, node: Node, fn: Function<Node, Node>): Node`
  with documented contract: `fn` must not call `replace` on the visited node; it returns either `node`
  itself or a detached replacement. `findAndApply` replaces once and visits descendants of the result.
- Consumes: `tools/redux` will be fixed to stop self-replacing in `AddForeachCountVariable` (redux plan).

- [ ] **Step 1: Write failing tests.** Add to `HelperTest.kt`:
  ```kotlin
  @Test fun `root match still visits descendants`() {
      val cu = StaticJavaParser.parse("class A { void m() { Runnable r = () -> { Runnable s = () -> {}; }; } }")
      var seen = 0
      Helper.findAndApply(LambdaExpr::class.java, cu) { seen++; it }
      assertThat(seen).isEqualTo(2)
  }

  @Test fun `replacement children are visited and detached replacement is not re-wrapped`() {
      val cu = StaticJavaParser.parse("class A { void m() { int a = 1; } }")
      val first = cu.findAll(ForEachStmt::class.java)
      val wrapped = Helper.findAndApply(NameExpr::class.java, cu) { n ->
          if (n.nameAsString == "a") NameExpr("b") else n
      }
      assertThat(wrapped.findAll(NameExpr::class.java).map { it.nameAsString }).containsExactly("b")
  }
  ```
  Add a cycle test where the callback returns a `BlockStmt` containing the visited node; assert the
  call terminates and the visited node has exactly one parent (`node.parentNode.isPresent`).

- [ ] **Step 2: Run to confirm failure:** `./gradlew :tools:utils:test --tests "*HelperTest*"`.

- [ ] **Step 3: Implement.** In `Helper.kt`, replace the early root return with a single queue seeded
  with `node`; track `IdentityHashMap`-backed visited set of `Node`; on match call `fn.apply(n)` once,
  and only call `n.replace(replacement)` when `replacement !== n` and `n.parentNode.isPresent`;
  enqueue `replacement.childNodes` (never the visited node if it is now inside `replacement`). Update
  KDoc with the callback contract and add an explicit test-visible behavior for replacement failure
  (return original subtree unchanged, do not enqueue children twice).

- [ ] **Step 4: Run tests:** `./gradlew :tools:utils:test --tests "*HelperTest*"` → PASS.

- [ ] **Step 5: Commit:**
  ```bash
  git add tools/utils/src/main/kotlin/Helper.kt tools/utils/src/test/kotlin/io/github/jmltoolkit/utils/HelperTest.kt
  git commit -m "fix(utils): make findAndApply traversal and replacement safe"
  ```

---

### Task 2: Fix multi-compare unrolling parent corruption

Covers UT-H2.

**Files:**
- Modify: `tools/utils/src/main/kotlin/JMLUtils.kt`
- Test: `tools/utils/src/test/kotlin/JMLUtilsTest.kt` (create)

**Interfaces:**
- Produces: `fun unroll(n: JmlMultiCompareExpr): Expression` returning a detached expression tree;
  never calls `setParentNode` on the result; validates `operators.size >= expressions.size - 1` and
  non-empty `expressions` with `IllegalArgumentException`.

- [ ] **Step 1: Write failing tests:**
  ```kotlin
  @Test fun `unroll leaves parent child list consistent`() {
      val cu = StaticJavaParser.parseJmlExpression("0 <= x < n")
      val multi = cu.findFirst(JmlMultiCompareExpr::class.java).get()
      val out = JMLUtils.unroll(multi)
      assertThat(out.parentNode).isEmpty()
      assertThat(multi.parentNode.get().childNodes).contains(multi)
      assertThat(multi.parentNode.get().childNodes).doesNotContain(out)
  }

  @Test fun `single expression returns a clone`() {
      val cu = StaticJavaParser.parseJmlExpression("0 <= x")
      val multi = cu.findFirst(JmlMultiCompareExpr::class.java).get()
      val out = JMLUtils.unroll(multi)
      assertThat(out).isNotSameAs(multi.expressions[0])
      assertThat(out.parentNode).isEmpty()
  }
  ```
  Add malformed-AST tests for empty expressions and short operators list expecting `IllegalArgumentException`.

- [ ] **Step 2: Run to confirm failure.** Build expression with the appropriate JML parser helper
  (`JavaParser.parseJmlExpression` / test utility in module) — adjust test helper if needed.

- [ ] **Step 3: Implement.** Build clauses with `BinaryExpr`/`BooleanLiteralExpr`; clone the single
  expression (`n.expressions[0].clone()`), never call `setParentNode`, validate inputs first.

- [ ] **Step 4: Run:** `./gradlew :tools:utils:test --tests "*JmlUtilsTest*"` → PASS.

- [ ] **Step 5: Commit:**
  ```bash
  git add tools/utils/src/main/kotlin/JMLUtils.kt tools/utils/src/test/kotlin/JMLUtilsTest.kt
  git commit -m "fix(utils): keep unrolled multi-compare expressions detached"
  ```

---

### Task 3: Canonicalize `resolvedType2Type`

Covers UT-M4.

**Files:**
- Modify: `tools/utils/src/main/kotlin/JMLUtils.kt`
- Test: `tools/utils/src/test/kotlin/JMLUtilsTest.kt`

**Interfaces:**
- Produces: `fun resolvedType2Type(rType: ResolvedType): Type` building scoped types with type
  arguments; throws `IllegalArgumentException("Unsupported type: ${rType.describe()}")` for
  type-variable/wildcard/unknown kinds.

- [ ] **Step 1: Write failing tests:** parse `List<String>` / `java.util.Map<String, Integer>` /
  `String[]` via `StaticJavaParser.parseType`, resolve them, convert, and assert round-trip
  `toString()` plus `ClassOrInterfaceType.getTypeArguments().isPresent`; assert message contains the
  `<T>` type variable description.

- [ ] **Step 2: Run to confirm failure** — current code produces raw `ClassOrInterfaceType("java.util.List")`.

- [ ] **Step 3: Implement** using `StaticJavaParser.parseClassOrInterfaceType(rType.qualifiedName)` and
  recursively adding type arguments for `ResolvedReferenceType`; map arrays/primitives properly.

- [ ] **Step 4: Run:** `./gradlew :tools:utils:test --tests "*JmlUtilsTest*"` → PASS.

- [ ] **Step 5: Commit** with message `fix(utils): preserve scope and generics in resolvedType2Type`.

---

### Task 4: Make contract flattening explicit and remove mutating `createJointContract`

Covers UT-M5, UT-M6.

**Files:**
- Modify: `tools/utils/src/main/kotlin/JMLUtils.kt`
- Modify: `tools/smt/src/main/kotlin/io/github/jmltoolkit/smt/JmlExpr2Smt.kt` (delete dead call at `:202`)
- Test: `tools/utils/src/test/kotlin/JMLUtilsTest.kt`

**Interfaces:**
- Produces: `fun flattenContractsInPlace(node: NodeWithContracts)` or keep `unroll(NodeList<JmlContract>)`
  returning flattened list without mutating inputs; document clause order and parent metadata handling.
- Removes: `fun createJointContract(m: NodeList<JmlContract>): JmlContract` (unused after smt cleanup).

- [ ] **Step 1: Write failing tests:** nested contract with parent `requires` + child `ensures` flattens
  into leaves in deterministic order; parent clause metadata not lost silently (either copied and
  documented or rejected with `IllegalArgumentException` when parent has behavior/name/modifiers);
  calling `JMLUtils.unroll(list)` does not leave stale `subContracts` ownership.
- [ ] **Step 2: Run to confirm failure.**
- [ ] **Step 3: Implement** the pure-list flattening and delete `createJointContract`; remove the
  unused `val contract = JMLUtils.createJointContract(...)` block in `JmlExpr2Smt.kt:200-206` and its
  imports. Update `tools/vcg` callers only if signature changes (keep existing `unroll` overload name
  to minimize churn).
- [ ] **Step 4: Run** `./gradlew :tools:utils:test :tools:smt:test` → PASS.
- [ ] **Step 5: Commit** with message `fix(utils): flatten contracts without stale mutation; drop joint-contract stub`.

---

### Task 5: Fix `JavaTemplate` traversal and nullability

Covers UT-H3, UT-M7.

**Files:**
- Modify: `tools/utils/src/main/kotlin/JavaTemplate.kt`
- Test: `tools/utils/src/test/kotlin/JavaTemplateTest.kt` (create)

**Interfaces:**
- Produces: `fun replace(node: Node)` iterating `node.childNodes.toList()`; recurses into replaced
  nodes; `SubstitutionFactory.substitutionOf(node: Node): Node?`; `IdentifierSubstitution` uses
  `MutableMap<String, String>` and non-null factory parameters.

- [ ] **Step 1: Write failing tests:** template with two children where factory returns a brand-new
  child for the first (assert no CME, both replaced and replacement children substituted); map with
  missing key leaves node unchanged; `from` methods reject null at compile time (no runtime check
  needed).
- [ ] **Step 2: Run to confirm failure.**
- [ ] **Step 3: Implement** snapshot iteration, replacement-aware recursion, non-null signatures and
  copy constructor map (`MutableMap.toMutableMap()`), document KDoc.
- [ ] **Step 4: Run** `./gradlew :tools:utils:test --tests "*JavaTemplateTest*"` → PASS.
- [ ] **Step 5: Commit** with message `fix(utils): make JavaTemplate traversal snapshot-safe`.

---

### Task 6: Fix `Pattern` comment sensitivity, test infrastructure, and hygiene

Covers UT-M8, UT-M9, UT-M10, UT-L15, UT-L16, partial UT-L12/L13.

**Files:**
- Modify: `tools/utils/src/main/kotlin/Pattern.kt`
- Modify: `tools/utils/src/main/kotlin/TestWithJavaParser.kt` (move to test fixtures or fix lookup)
- Modify: `tools/utils/src/test/kotlin/TestTokenRangesPreciseness.kt`
- Modify: `tools/utils/build.gradle.kts`
- Create tests: `tools/utils/src/test/kotlin/io/github/jmltoolkit/utils/PatternTest.kt`,
  `LineColumnIndexTest.kt`

**Interfaces:**
- `Pattern.match` ignores the `comment` property in `JavaParserMetaModel` traversal and compares
  placeholder bindings structurally (comment-insensitive `EqualsVisitor` or clone-without-comments).
- `TestWithJavaParser` resource lookup uses classpath-root resource or explicit constructor parameter
  and throws `IllegalStateException` with problems when expected resource is present but unparsable.

- [ ] **Step 1: Write failing tests:** parsed node with line comment matches fresh pattern; placeholder
  repeated label requires structural equality ignoring comments; `LineColumnIndex` tests for
  multiline/trailing-newline/CRLF/invalid ranges; move `TestTokenRangesPreciseness` into package
  `io.github.jmltoolkit.utils` and replace the `@`-space skip with an explicit assertion of expected
  token text.
- [ ] **Step 2: Run to confirm failure.**
- [ ] **Step 3: Implement** matching skip for `comment` property, safe fixture lookup (prefer moving
  base class to `src/test/kotlin` if other modules can use it via test fixtures; otherwise explicit
  path), remove snakeyaml test dependency, update token fixture path to classpath
  `../examples` → copy `VerifiedIdentityHashMap.java` into `src/test/resources` only if size is
  acceptable, otherwise resolve repository root via system property passed by Gradle.
- [ ] **Step 4: Run** `./gradlew :tools:utils:test spotlessCheck` → PASS.
- [ ] **Step 5: Commit** with message `fix(utils): comment-insensitive patterns and reliable test fixtures`.
