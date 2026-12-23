# tools/xpath Review-Fix Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Make the AST-to-DOM adapter obey core DOM contracts and turn `XPathFacade` into a usable, side-effect-free query API.

**Architecture:** Keep `JPDocument`/`JPRootElement`/`JPElement`/`JPAttr*` adapters; fix node types, attribute metadata, nullability, and exception consistency. Change `XPathFacade.query` to accept non-null XPath and return typed results instead of printing. Add DOM/XPath contract tests.

**Tech Stack:** Kotlin, W3C DOM, JDK XPath, JUnit 5, JavaParser/JML AST.

**Spec:** `doc/design/tools-review.md` (section `xpath`).

## Global Constraints

- JDK 21; `./gradlew` only.
- No changes outside `tools/xpath/**` (CLI wiring of `xpath` is a separate CLI task).
- Public APIs get KDoc describing DOM mapping and pseudo-attribute semantics.
- Every task ends green on `:tools:xpath:test` + `spotlessCheck`, one commit (`fix(xpath): …`).

## Review Focus

1. XPath query returning the synthetic root, an attribute, or an element — all are returned without
   `ClassCastException` (Task 2).
2. `attributes.item(length)` / `childNodes.item(length)` — returns `null`, not exception (Task 3).
3. Real vs pseudo attributes — same owner document, parent, node type, and mutation exception (Tasks 1, 3).
4. Empty and multi-compilation-unit `JPRootElement` — no `NoSuchElementException`; sibling links correct (Task 3).
5. Invalid/blank XPath — throws a documented `XPathExpressionException`/`IllegalArgumentException`, no stdout (Task 2).

---

### Task 1: Fix DOM node types and attribute metadata

Covers XP-H1, XP-H2, XP-M4, XP-L4 (cheap contract items).

**Files:**
- Modify: `tools/xpath/src/main/kotlin/io/github/jmltoolkit/xpath/JPDocument.kt`
- Modify: `tools/xpath/src/main/kotlin/io/github/jmltoolkit/xpath/JPAttr.kt`
- Modify: `tools/xpath/src/main/kotlin/io/github/jmltoolkit/xpath/JPAttrPseudo.kt`
- Modify: `tools/xpath/src/main/kotlin/io/github/jmltoolkit/xpath/JPElement.kt`
- Modify: `tools/xpath/src/main/kotlin/io/github/jmltoolkit/xpath/JPRootElement.kt`
- Test: `tools/xpath/src/test/kotlin/io/github/jmltoolkit/xpath/JPElementTest.kt`

**Interfaces:**
- `JPDocument.getNodeType(): Short = Node.DOCUMENT_NODE`; `hasChildNodes()` returns `root != null`;
  `getOwnerDocument(): Document? = null`.
- `JPAttr`/`JPAttrPseudo` return `Node.ATTRIBUTE_NODE`, `ownerDocument = ownerElement.ownerDocument`,
  `parentNode = null`, `ownerElement = element`.
- `isSameNode(other)` uses identity (`this === other`).
- `JPRootElement.lookupPrefix` returns `null` when absent; `JPElement.getNodeValue()`/document/root
  `getNodeValue()` return `null` (DOM spec), `getTextContent()` documented.

- [ ] **Step 1: Write failing tests** asserting node types for document/root/element/real attr/pseudo
  attr, `ownerDocument` non-null on real attr, `parentNode == null`, `ownerElement` correct, and
  `isSameNode(this)` true.
- [ ] **Step 2: Run `./gradlew :tools:xpath:test` → FAIL.**
- [ ] **Step 3: Implement** the contract fixes across the five classes; keep pseudo-attribute modifier
  behavior documented.
- [ ] **Step 4: Run tests → PASS.**
- [ ] **Step 5: Commit** `fix(xpath): correct DOM node types and attribute metadata`.

---

### Task 2: Redesign `XPathFacade.query` result API

Covers XP-H3.

**Files:**
- Modify: `tools/xpath/src/main/kotlin/io/github/jmltoolkit/xpath/XPathFacade.kt`
- Test: `tools/xpath/src/test/kotlin/io/github/jmltoolkit/xpath/JPElementTest.kt` (or new `XPathFacadeTest.kt`)

**Interfaces:**
- Produces:
  - `fun query(node: CompilationUnit, expression: String): List<Node>` (non-null expression; returns
    matched DOM nodes for `NODESET`).
  - Optional overloads for scalar results (`queryString`, `queryBoolean`, `queryNumber`) if needed by
    CLI; use `XPathConstants` with explicit return types.
- Throws `XPathExpressionException` for invalid XPath; never writes to stdout.

- [ ] **Step 1: Write failing tests:**
  ```kotlin
  @Test fun `query returns element, root, and attribute results`() {
      val cu = StaticJavaParser.parse("class A { int x; }")
      assertThat(XPathFacade.query(cu, "//ClassOrInterfaceDeclaration")).hasSize(1)
      assertThat(XPathFacade.query(cu, "/project")).hasSize(1)
      assertThat(XPathFacade.query(cu, "//@name").map { it.nodeName }).allMatch { it == "name" }
  }
  ```
  Add invalid XPath test expecting `XPathExpressionException`.
- [ ] **Step 2: Run to confirm failure.**
- [ ] **Step 3: Implement** node-set evaluation returning `List<org.w3c.dom.Node>`, removing
  `println`/`JPElement` cast/nullable query parameter; update existing test callers.
- [ ] **Step 4: Run tests → PASS.**
- [ ] **Step 5: Commit** `fix(xpath): return typed XPath results without stdout side effects`.

---

### Task 3: Fix remaining DOM contracts

Covers XP-M1, XP-M2, XP-M3, XP-M5, XP-M6, XP-M7.

**Files:**
- Modify: `DocumentFactories.kt`, `JPElement.kt`, `JPAttr.kt`, `JPAttrPseudo.kt`, `JPRootElement.kt`,
  `PseudoAttributeHelper.kt`
- Test: `JPElementTest.kt` / new `DomContractTest.kt`

**Interfaces:**
- `JPElement.hasAttributes(): Boolean = attributes.isNotEmpty()`.
- `NodeList.item(index): Node? = list.getOrNull(index)`; `NamedNodeMap.item(index): Attr? = ...getOrNull`.
- All read-only mutation methods throw `DOMException(DOMException.NO_MODIFICATION_ALLOWED_ERR, "read-only")`.
- `PseudoAttributeHelper` uses `clazz.isInstance(node)` (or `isAssignableFrom`) and non-null `Element`.
- `JPRootElement` initializes `posInParent` for children and returns null for first/last child when
  empty; or make multi-CU constructor internal if unsupported — choose and document.
- `JPElement.getProperty` returns nullable `PropertyMetaModel?` or is removed if unused.

- [ ] **Step 1: Write failing tests** for `hasAttributes()`, out-of-range `item`, uniform
  `DOMException` from every mutation method, provider base-class matching, empty/multi-CU root.
- [ ] **Step 2: Run to confirm failure.**
- [ ] **Step 3: Implement** fixes; add KDoc on all public types/methods (XP-L1) while touching files.
- [ ] **Step 4: Run tests → PASS.**
- [ ] **Step 5: Commit** `fix(xpath): complete DOM contract behavior and tests`.

---

### Task 4: Coverage, hygiene, and KDoc

Covers XP-M8, XP-L1, XP-L2, XP-L3, XP-L5.

**Files:**
- Modify: `tools/xpath/build.gradle.kts`, `DocumentFactories.kt` (unused import),
  `AttribModifier.kt`, `JPAttr.kt`
- Test: `tools/xpath/src/test/kotlin/...` (expand)

**Interfaces:** no API change beyond documenting that `AttribModifier` exposes all keywords with
`true`/`false` values and requires value predicates (`[@PUBLIC='true']`).

- [ ] **Step 1: Write failing/coverage tests** for blank/whitespace attributes, `getValue` null
  handling, `AttribModifier` presence behavior, `DocumentFactories` ServiceLoader discovery,
  `PseudoAttributeProvider` extension.
- [ ] **Step 2: Implement** null-safe `getValue` (`?.toString() ?: ""` or omit), `toString()` boolean
  conversion, remove empty dependencies block/unused import; document KDoc.
- [ ] **Step 3: Run** `./gradlew :tools:xpath:test spotlessCheck` → PASS.
- [ ] **Step 4: Commit** `docs(xpath): document pseudo-attributes and cover DOM facades`.
