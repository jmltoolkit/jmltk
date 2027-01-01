# JMLtk — J/K Release Changelog

This is the detailed, entry-per-change changelog. The condensed, human-readable release notes are in
[`../jmltk-changelog.md`](../jmltk-changelog.md); both describe the same releases.

Complementary to [`changelog.md`](../changelog.md), which documents the upstream JavaParser releases.

This file documents the fork releases that carry the **J** (JML) and **K** (KeY) feature sets, reconstructed
from the git history of the two forks that were merged into this repository:

- **KeY fork** — [wadoon/key-javaparser](https://github.com/wadoon/key-javaparser): releases `K1` … `K13.6`.
- **JML fork** — [jmltoolkit/jmltk](https://github.com/jmltoolkit/jmltk) (formerly `wadoon/jmlparser`): releases
  `-b2` … `-b7` before the merge, then the combined `-J<JML>-K<KeY>` scheme.

Commit hashes are given for every entry so that each claim can be verified with `git show <hash>` / `git log`.
Hashes that refer to a feature branch rather than to `main` are marked as such. A few historical hashes
(`82b6d7869`, `b66825037`, `0b2a7a359`, `183af569e`, `3da7c7825`) come from pre-merge fork histories and are
kept for provenance; they are not reachable from `main`, so `git show` only works if that history is present
locally.

## Version scheme

Fork-local SemVer (`MAJOR.MINOR.PATCH`), independent of the upstream JavaParser version. Source of truth:
`version=` in `gradle.properties`. Bump rules: patch = bugfix, minor = feature/upstream merge, major = breaking
change; keep `-SNAPSHOT` between releases. Version `1.0.0` (2026-10-25) was the first SemVer release; it
corresponds to the composite `3.28.2-J8.0-K13.6` below. `main` carries the next minor (`1.3.0-SNAPSHOT`); the
`1.0.x` maintenance line is released from `releases/JMLtk-v1.0.x` branches.

Up to `1.0.0` the fork used the composite scheme `<JavaParser>-J<JML>-K<KeY>`:

- **J** counts the JML (Java Modeling Language) feature level — JML AST nodes (`ast/jml/**`), JML grammar, JMLDoc,
  contracts, stipulations (`\by` scripts), etc. Built in the JML fork since 2022.
- **K** counts the KeY feature level — KeY-specific AST nodes (`KeyCatchBranch`, `KeyMarkerStatement`,
  `ArrayLengthValueDeclaration`, `LogicalType`, …), ghost variables/modifiers, method-frame resolution, KeY-style
  semantics. Developed in the KeY fork (key-javaparser) since 2021.
- The combined scheme starts with `3.28.0-J7.0-K10.1-SNAPSHOT` (2026-02-03), when `key/master` was merged into
  the JML fork; the J count continued as J7.0 → J8.0, while the K count continued from K10.1 (KeY fork) through
  K13.6.

Release markers found in the history (tags): `k1`, `k2`, `k3`, `v3.25.3-K3`, `v3.25.3-K5`, `K11.1`,
`KEY-JAVAPARSER-3.28.0-K13.6`, `JMLtk-v1.0.0`. Old releases were published from `pom.xml` (Maven); since the
July 2026 Gradle migration the version lives in `gradle.properties`.

---

## Unreleased — 1.3.0-SNAPSHOT

<!-- Editing rules: one `* Area ...` sub-list per module, ordered as in CONTRIBUTING.md; add a nested single-line `* [CATEGORY] area: ...` bullet at the top of the matching area sub-list. Never reorder or reflow existing Unreleased bullets; resolve conflicts by keeping both bullets. See CONTRIBUTING.md -> "Changelog entries". -->

This section covers all user-visible changes on `main` since `1.0.0`. The `1.1.0` line was never released, so work done while `gradle.properties` said `1.1.0-SNAPSHOT` is recorded here as well. The generic KeY meta-construct statement is additionally listed under `1.0.1`, because it is backported to the `1.0.x` maintenance line.

Single-binding element quantification over arrays, ranges and `Iterable`/`SequencedCollection` (feature branch `weigl/quantarray`, design `doc/design/quantarray.md`, implementation plan `doc/design/quantarray-impl.md`): for-each style binder domains `(\forall int e : a; e > 0)`, `(\forall int i : 0..n; a[i] > 0)` and `(\forall var x : list; x != null)`, uniformly for `\forall`, `\exists`, `\sum`, `\product` and `\num_of`. Index+element multi-binding (`int i, T e : a[i]`) stays deferred. Feature ⇒ minor bump (`1.1.0-SNAPSHOT` → `1.2.0-SNAPSHOT`). Merged to `main` as the squashed commit `a36ea22be` (PR #83); the per-phase hashes below refer to the `weigl/quantarray` feature branch (`origin/weigl/quantarray`), not to `main`.

**VCG (`tools/vcg`, branch `weigl/vcg`, PR #69; experimental)** — JML `\sum` generalized quantifiers with a *bounded* integer range and a *direct array-read body* are modeled in the VCG as a lazily-declared recursive SMT function (`(define-fun-rec jmlSum a lo hi …)`, unfolding along the index range with `hi <= lo` → `0`), so KeY's firstTouch 08 for-each sum contract (`maintaining s == \sum int j; 0 <= j && j < \index; a[j]`) verifies in both BOUNDED and UNBOUNDED mode; every other `\sum` shape is rejected with a structured `UnsupportedFeatureException`. The whole tool is marked experimental: semantics are under active development, and unsupported constructs are rejected rather than approximated.

**Language Server Protocol & keyword-node AST (PR #61, `weigl/lsp`)** — Makes JML keywords first-class AST nodes and reworks the jmltk LSP server (code actions, document symbols, server plumbing). Rebased onto `main` after PR #69 (`7db10d373`); commit hashes below refer to the rebased `weigl/lsp` branch.

* Area `core`
  * [Changed] core: merge upstream JavaParser 3.29.0 — Java 27 language level, local enum declarations (`LocalEnumDeclarationStmt`), parser/lexer/lexical-preservation fixes, iterative `TreeVisitorValidator`, and locale-independent keyword handling — while preserving the fork's JML/KeY AST and behavior (`54d6ab17e`, PR #217).
  * [Changed] core: optional JavaParser AST constructor parameters (`scope`, `typeArguments`, `qualifier`, `elseStmt`, `finallyBlock`, `anonymousClassBody`) are annotated with JSpecify `@Nullable`, generated parser constructors accept a nullable `TokenRange`, the AST model packages are marked `@NullMarked` so required constructor parameters are non-null without explicit `@NonNull`, generated marker annotations omit empty parentheses, and AST `accept` methods allow nullable visitor type arguments; Kotlin tooling was updated for strict nullability (`b74d72eb7`, `10fab88af`, `eb09b525f`, feature branch `fix/213-nullable-constructor-params`, PR #216).
  * [Fixed] core: a field of an annotation interface is public, static and final, a field of an anonymous class inside an interface is not (JLS 9.3) (`fe16647db`, PR #211).
  * [Fixed] core: the Unicode escapes of a literal are translated before its incidental white space and its escape sequences (JLS 3.3, 3.10.6), before `'\u005cn'` had the value 92 instead of 10 (`2e989c756`, PR #211).
  * [Changed] core: `StringEscapeUtils#unescapeJavaTextBlock` no longer translates Unicode escapes, the new method `StringEscapeUtils#unescapeUnicode` does (`2e989c756`, PR #211).
  * [Fixed] core: the escape sequence `\s` denotes a space in character and string literals (JLS 3.10.7), before `'\s'` had the value `s` (`728a2d4f6`, PR #211).
  * [Fixed] core: the parent of the loop specification of an enhanced `for` statement is this statement, so that the names in the specification can be resolved (`efbba1205`, PR #211).
  * [Changed] core: `CommentsInserter` distributes comments to disjoint sibling ranges in one sorted pass (with the previous scan retained as fallback for overlapping siblings), removes per-child stream/set churn, and avoids irrelevant subtree sorting while attributing line comments (`9a590712c`, feature branch `perf/validation-comments`).
  * [Changed] core: validator batching caches matching single-node validators by node class, allocates problem buffers only when problems are reported, and caches non-empty `NodeList` metamodel properties per `NodeMetaModel` (`9a590712c`, feature branch `perf/validation-comments`).
  * [Changed] core: `LineEndingProcessingProvider` tracks CR/LF/CRLF with primitive counters instead of allocating a `String`/`Optional` and updating a `HashMap` for every input character (`3c430ded4`, feature branch `perf/core-hot-paths`).
  * [Changed] core: token processing and AST pre/post-order traversal use `ArrayDeque` instead of synchronized `java.util.Stack`, `CommonTokenAction` skips the work stack when a token has no special tokens, and `Name.asString()` builds qualified names iteratively in one `StringBuilder` (`3c430ded4`, feature branch `perf/core-hot-paths`).
  * [Changed] core: `Validators` batches contiguous `SingleNodeTypeValidator`/`TreeVisitorValidator` checks into one AST walk while preserving reported problem order (`3c430ded4`, feature branch `perf/core-hot-paths`).
  * [Fixed] core: a modifier-only JML doc grouped with a preceding class-level doc keeps its `spec_public`/`nullable`/`non_null` modifiers on the following field instead of attaching them to the earlier doc's declaration; `JmlProcessor` now maps each parsed child back to its own `JmlDoc` (`540aa4779`, #167).
  * [Added] core: JML refining blocks — `//@ refining` introduces the contract of the following `//@ begin … //@ end` region, which is grouped into a `JmlRefiningStmt` carrying the contract and its statements; `begin`/`end` are contextual JML keywords and stray or unbalanced markers are reported (feature branch `feat/refining-blocks`, commit `6733eea82`, PR #138).
  * [Fixed] core: a class-level JML contract written before a `lemma` stays on the lemma instead of leaking onto the next member or being dropped at the end of the class; `JmlLemmaDeclaration` now implements `NodeWithContracts` and owns its `requires`/`ensures` clauses (`java.jj`, `JmlProcessor`, pretty printer; `a988a787b`, feature branch, #151).
  * [Added] core: JML algebraic data types — spec-only `\datatype` declarations with constructors, selectors, functions/equations and exhaustive `\match`, plus AST, grammar, CSM/printing and `JmlDatatypeIndex`/`JmlDatatypeValidator` (feature branch `weigl/jml-datatypes`, `aeeaf3eb9`..`e6466190f`, PR #123).
  * [Fixed] core: JML documentation comments inside enum bodies are parsed instead of reaching the modifier-only grammar, so method contracts in enums and invariants before, between or after the constants parse; docs before an enum constant are kept as `JmlDocDeclaration` members (`java.jj`, `Issues` tests; `dbfeba263`, PR #133).
  * [Fixed] core: class-level ghost fields keep their source order in `ClassOrInterfaceDeclaration#getMembers()` instead of being inserted in reverse (`5bef21ca1`, PR #118).
  * [Fixed] core: JML contracts on lambda expressions are preserved by `LambdaExpr#toString()` and the default pretty printer instead of being dropped (`92b7e5718`, PR #112).
  * [Added] core: type-level JML docs may declare model types (`/*@ model class VVV {} @*/`); parsed declarations are inserted into the compilation unit, and `model` is accepted as a class/interface modifier (`4477492e6`, PR #106).
  * [Added] core: class-level expression labels (`invariant positive: ...`) are retained on `JmlClassExprDeclaration` and printed, and the pretty printer emits the actual clause kind (`axiom`, `constraint`, `initially`, `invariant`) instead of always `invariant` (`0caf3defc`, PR #106).
  * [Changed] core: JML primary prefixes (`\forall`, `\let`, labels) are gated by `processJml`, so plain-Java parsing no longer probes them on every `(`; plain grammar parsing is ~15% faster in `support/bench`, and JML quantifier syntax no longer parses when `processJml=false` (`f084c2094`, PR #106).
  * [Changed] core: `Identifier()` now short-circuits speculative lookahead with an O(1) token-kind predicate, cutting parse time by ~33% (plain grammar), ~27% (JML grammar), ~23% (JML full) and ~18% (plain full) in `support/bench` (`527f6b795`, PR #106).
  * [Added] AST: `JmlQuantifiedVariable extends VariableDeclarator` with one optional iterable/range domain per binding, including metamodel/CSM/printer support (`cad7b3e33`; printers/CSM `63929f86f`).
  * [Added] Grammar (Phase 2, `8bedf4eeb`): an iterable domain binds exactly one variable — multi-binding domains are rejected with a fix-it message; `var` in a binding is normalized to `VarType` and accepted (validator exemption in `8bedf4eeb`).
  * [Added] Validation (Phase 4): the iterable must be pure and must not reference the bound variable; binding-kind checks for ranges, arrays and `Iterable` generators (`cbb0656a5`).
  * [Added] Type inference (Phase 6): the static type of a bound variable is the element type of its domain — component type for arrays, first `Iterable<T>` type argument, `int` for ranges (`46f413f44`, Phase 6).
  * [Added] Backends (Phase 7): core `JmlQuantifierDesugarer` rewriting range/array domains into the classic index form, used by the KeY path and the LSP quick-fix (`2b5a6cfcd`); jml2java: enhanced-for (array/`Iterable`) and index-loop (range) translations with `\sum`/`\product`/`\num_of` accumulation (`2b5a6cfcd`); smt: `forall` encodings for range/array domains, loud "not supported yet" for `Iterable`; also fixes `SmtTermFactory.list(List<SExpr>)` dropping quantifier binder variables (`cada36591`); wd: domain well-definedness (non-null, purity, evaluated once) for element domains (`da286b21c`); stat: `totalElementQuantifiers` plus per-binder `BINDER_ELEMENT_*` counters (`9c1dcaf1d`); lsp: "Expand quantifier domain" quick-fix, no crash on kind 4 (`f8f156aec`).
  * [Added] Tests & corpus: `jmlparser-jml-tests` M1 suite (`28e1e7afc`), desugarer unit tests, the `QuantArray.java` corpus fixture exercised by `FullExamplesTest`, and the ghost-array example `GhostArrayQuantifier.java` (`879cff35c`; all parser/backend suites green). Review/formatting follow-ups: `710ccbbe8`, `40912bfdf`, `ddb240755`.
  * [Added] Proof scripts on JML formatted statements (`//@ assert … \by { … };`, also `assume`/`set`): the grammar now accepts an optional `\by` block after the expression, ported from KeY's `assertionProof`/`proofCmd`/`proofCmdCase`/`proofArg`/`proofCmdSuffix` productions (`050050976`, PR #77). Adds the `FROM_GOAL` token (`\from_goal`); `obtain` remains contextual. The proof-script AST was reworked into a `JmlProofStmt` hierarchy — `JmlProofCmdStmt`, `JmlProofCaseStmt`, `JmlProofObtainStmt` (kinds `=`, `\such_that`, `\from_goal`) and `JmlProofArg`; the old `JmlProofScript`/`JmlProofCmd`/`JmlProofCmdCase` names and `Node.associatedSpecificationComments` are gone. Printers, visitors, metamodel and symbol-solver support are updated.
  * [Added] JML math-mode modifiers: KeY's `spec_bigint_math` / `spec_java_math` / `spec_safe_math` pragmas now parse beside the existing `code_*_math` modifiers, as class/type/method/field/constructor modifiers (`Modifier(JML_SPEC_*_MATH)`; `ModifierValidator` accepts all six math keywords) (`4e3d2af0b`, PR #78). Type-level pragmas are attached to the following type declaration by `JmlProcessor`. Also fixes `JmlDocSanitizer`: the `@` of a single-line `@*/` closing is blanked unconditionally, so single-line JML comments on line 1 (or on the same line as a declaration) no longer leave a stray `@`.
  * [Added] KeY label-after-keyword JML statements: `JmlExpressionStmt` gained an optional `label` (`SimpleName`), so KeY's formatted `assert LAB: e;` / `set SN: x = …;` parse and round-trip next to the JML-standard prefix form (`JmlLabelStmt`); grammar, CSM and pretty printer updated, regression tests in `JmlLabeledAssertTest` (`42eded62c`, PR #86).
  * [Added] **Experimental** — `//@ lemma Name(params) \by { … };` proof-command lemmas as class-body declarations (only KeY's `assertionProof` script form — a definitional `lemma … = expr;` or `assert …` form is deliberately **not** part of this port, `a193b16ad`): `JmlLemmaDeclaration` AST node (`cafecb694`, Phase 1), `JavaToken` kind renumber for the `LEMMA` token (`963e22c3e`), grammar incl. the mandatory `\by` script and the `use_lemma` proof command following the `obtain` pattern (`2f7a5dbba`, Phase 2), `ConcreteSyntaxModel`/pretty-printer entries (`3a0e365f0`, Phase 3; visitor methods restored in `4c183a33a`), language-level validation incl. lemma modifier rules (`b5c6f61ec`, Phase 4), M1 parser/printer/lexical-preserving-printer test corpus with the VerifyThis 2025.1 MinExcludant0 miniature (`0a2b5207a`, Phase 5), symbol-solver resolution of lemma parameters from inside the lemma body and its `\by` script — `\seq`/`\bigint` parameter names resolve and their types fail cleanly instead of crashing (`14ba7bd97`, Phase 6), and M3 tool backends: `wd`/`jml2java`/`smt` no-op visits, `stat` `totalLemmas`/`LEMMA_<name>`/`useLemmaCommands` counters plus `<jml-lemma>` XML elements, `lsp` document symbols and expression well-definedness code actions (`830d1346d`, Phase 7).
  * [Added] AST + grammar: `JmlMergePointStmt` for JML state-merging points, e.g. `merge_point \by "MergeByPredicateAbstraction" \lattice conjunctive \predicate (int x) : x >= 0, x == \old(b) || x == -\old(b);` — all of `\by`, `\lattice` and `\predicate` are optional and must appear in this fixed order. The values of `\by`/`\lattice` may be given as a string literal or as a plain identifier; both forms are normalized to a `StringLiteralExpr` in the AST, exposed as the `by`, `lattice`, `predicateVariable` and `predicates` properties on `JmlMergePointStmt`. Includes metamodel, CSM, visitor and pretty-printer support, plus parser tests (`5753c8615`; the option `\using` was renamed to `\by` in `ee02b030a`/`105b2c45b`; PR #90).
  * [Added] Examples: unblocked `key/firstTouch/11-StateMerging/A.java` (bare `merge_point;`) and rewrote `key/firstTouch/11-StateMerging/Gcd.java` from the legacy KeY `merge_proc`/`merge_params` syntax to the new `merge_point` options in `FullExamplesTest`.
  * [Deferred] Method-level `use_lemma` statements (`//@ use_lemma …;` outside a `\by {…}` proof script); lemma declarations as resolvable symbols — see `doc/design/lemmata-impl.md` → "Deferred / open".
  * [Fixed] Parser: JML clauses now keep **all** heap specifiers instead of only the last one. `JmlHeaps()` returned a single-element list, and both `JmlAccessibleClause` and `JmlMultiExprClauses` looped with `(heaps=JmlHeaps())*`, reassigning the list on every iteration: `assignable<heap><savedHeap> a[0..3];` parsed as `heaps = [savedHeap]` and the `<heap>` specifier was silently dropped. KeY then saw no assignable clause for the base heap and `JMLSpecFactory.translateAssignable` widened the frame to `\everything`, which made the JavaCard proofs `setArray1`, `setArray2` and `arrayFillNonAtomic` fail to close (the anonymisation set included unrelated locations, so `isTransient(a)` and the transaction-depth side conditions could not be discharged). `JmlHeaps()` now consumes every consecutive `<heap>` specifier into one list, so all call sites use a single `(heaps=JmlHeaps())`. The two dropped-heap TODOs are fixed as well: `loop_invariant` heaps are passed to the `JmlSimpleExprClause`, and class-level `accessible` declarations store them in a new `heaps` property of `JmlClassAccessibleDeclaration` (metamodel, visitors and clone code regenerated). The pretty printer now renders each specifier in angle brackets (`JmlMultiExprClause` used to concatenate the names). Regression test `MultiHeapClauseTest` covers `assignable`, `accessible`, `loop_invariant`, the class-level declaration, printing and the single-heap case (`9c4f5235c`, feature branch `fix/jml-multi-heaps-append`, PR #102).
  * [Fixed] Parser: `assignable_free` (the free counterpart of `assignable`, used by KeY) is now a clause keyword: it parses into a `JmlMultiExprClause` with `JmlClauseKind.ASSIGNABLE_FREE`, in method and loop contracts alike (`ba2c0f3d3`, PR #100). It previously fell through the clause parser, and the leftover `assignable_free field;` matched the class-level JML fallback as a `FieldDeclaration`, inserting a bogus field of that type into the class body (KeY's converter failed with `UnsolvedSymbolException`); loop contracts rejected it loudly. The new lexer token shifts the numeric `JavaToken.Kind` values after `ASSIGNABLE` by one (`JavaToken` regenerated).
  * [Fixed] KeY proof scripts inside method bodies: a single-command `\by cmd;` form no longer needs a second `;`; nested `rule "…" \by { case … }` scripts are no longer swallowed by the proof-command argument list (`\by` is a valid identifier token, so it used to be taken as an argument); nested `assert … \by auto;` commands inside a proof block parse (the `assert` keyword is lexed as `JML_ASSERT`); and the Java ≥ 1.4 `assert`-identifier validation exempts proof-command names. This makes KeY's `heap/quicksort/Quicksort.java` parse again — the ghost local grouped with its following `\by` script is now a `JmlGhostStmt` → `ExpressionStmt` → `VariableDeclarationExpr` instead of being reported as a misplaced class-level `JmlFieldDeclaration` (`java.jj`, `Java1_0Validator`, `ModelDeclarationInMethodTest`; feature branch `weigl/fixjmltkkey`, pre-merge commit `8f9ab4462`, PR #99).
  * [Fixed] Model methods, ghost methods, model/ghost fields (and other class-level JML declarations) placed *inside a method body* are now rejected with a targeted problem — e.g. `Model method modelMethod is not allowed within methods.` / `Ghost method ghostMethod is not allowed within methods.` / `Model field modelField is not allowed within methods.` — instead of the raw method-level grammar error ("Encountered unexpected token …") plus the generic `Could not handle the JML comment.` fallback (`JmlProcessor`; parser tests in `ModelDeclarationInMethodTest`, commit `7332d0126`). Local ghost variables (`/*@ ghost int local; */`), which JML deliberately allows inside methods, keep parsing.
  * [Fixed] Pretty printer: `JmlDoc` content is printed verbatim again. `JmlDoc.getContent()` holds the complete JML comment, including its delimiters (`//@ …` or `/*@ … */`), but `DefaultPrettyPrinterVisitor.visit(JmlDoc)` wrapped it in a fresh single-line JML comment, doubling the markers (`//@ //@ requires true;`, `//@ /*@ nullable */`) whenever a raw `JmlDoc` was printed outside an open JML comment — exactly the doubled markers observed in KeY's `KeyJavaPipelineTest` snapshots (KeY issue #3759, where `SpecialJavaPrinter` works around it). The visitor now emits `getContent()` verbatim, matching `PrettyPrintVisitor` and the pre-`dd3c446dc` behavior; regression test `JmlDocPrintingTest` covers line and block comments, both programmatically built and parsed (feature branch `fix/jml-doc-double-print`, commit `ab18765b4`, PR #108).
  * [Removed] AST + grammar: `KeyMergePointStmt` (KeY ProofJava merge points, `merge_point ( <expr> );`; introduced in 1.0.0, `d71ad6e6c`) — the `KeyMergePointStatement()` grammar rule, its `ConcreteSyntaxModel` and pretty-printer entries, all generated visitor/metamodel support, and the `isKeyMergePointStmt` / `asKeyMergePointStmt` / `toKeyMergePointStmt` / `ifKeyMergePointStmt` type-casting methods on `Statement` are gone. The `MERGE_POINT` lexer token is gone as well: `merge_point` is no longer a reserved word and is recognized as a JML merge point contextually — the same identifier-by-image pattern as `obtain` and `use_lemma` — only when directly followed by `;` or one of the `\by` / `\lattice` / `\predicate` options, in both the `merge_point` and the KeY `$mergePoint` spelling (PR #97, `b8136e914` + `9a5e1ed85`). The KeY ProofJava form `merge_point ( expr );` therefore no longer parses as a merge point at all — with a following `(` it is an ordinary method invocation (`ExpressionStmt` of a `MethodCallExpr`) — and `merge_point` can be used as a plain identifier (fields, local variables, method names). **Breaking**: the AST class and the `JavaToken.MERGE_POINT` kind are gone, and the numeric `JavaToken` kinds of all subsequent token types are shifted down by one.
  * [Added] JML keywords are now AST nodes: abstract `JmlKeywordNode` (implements `Jmlish`) with a `JmlKeyword` interface (`jmlSymbol()`/`asString()`), and three keyword nodes — `JmlContractBehavior` (a contract's behavior keyword, incl. British spellings and `feasible_behavior` → `behavior`), `JmlClauseKind` (wrapping `JmlClauseKeyword`, e.g. `requires`/`ensures`/`assignable`/`signals`/`forall`) and `JmlBodyClauseKind` (wrapping `JmlBodyClauseKeyword`, e.g. `invariant`/`constraint`/`axiom`/`initially`). Clause/body-clause keywords are now child nodes with a token range (`3fe1e049e`, `059960182`).
  * [Added] Grammar (`java.jj`): behavior and clause productions now build the keyword nodes; loop/model contracts pass `null` behavior where none is present.
  * [Changed] *Breaking* (downstream, in particular KeY): `com.github.javaparser.ast.stmt.Behavior` is removed; `JmlContract` now stores a `JmlContractBehavior` node or `null` instead of `Behavior.NONE` (`getBehavior()` → `Optional<JmlContractBehavior>`, `behavior()` now `@Nullable`). `JmlClause` subclasses no longer keep their own `kind` field — the keyword node is a regular child, so clause child-node counts shift by one. `abrupt_behavior` now maps to `JmlBehaviorKeyword.ABRUPT` instead of being folded into `BREAK`. `Node.associatedSpecificationComments`/`ObservableProperty.ASSOCIATED_SPECIFICATION_COMMENTS` removed; `Node.treeIterator` is public.
  * [Changed] Error positions for malformed local variable declarations: `BlockStatement` lookahead rewritten to `Modifiers() Type() Identifier() (ArrayBracketPair())* ("," | "=" | ";")` so `int i = ;` is reported at the offending token instead of the statement start (regression `VariableDeclarationErrorPositionTest`).
  * [Changed] Regenerated metamodel, `JavaParserMetaModel`, visitors and pretty-printers for the keyword nodes and the merged `JmlQuantifiedVariable`/KeY label nodes (`08e80b657`, `932199960`, `381bd2f68`, `982a4dd9d`, `0285d722d`); canonical regeneration after the rebase is `efa77e201`.
  * [Fixed] `JmlClauseKeyword` token constants corrected (`DETERMINES`/`LOOP_DETERMINES`/`SEPARATES`/ `LOOP_SEPARATES` no longer point at `DURATION_REDUNDANTLY`); `DECREASING_REDUNDANTLY` added so `decreasing_redundantly` loop contracts parse (`0bf519ce9`).
  * [Fixed] KeY label-after-keyword printing (`assert LAB: e;`) restored in the hand-maintained printers after the rebase (`381bd2f68`, `982a4dd9d`, `0285d722d`); `JmlProcessor`/grammar error-positioning restored.

* Area `symbol-solver`
  * [Changed] symbol-solver: adopt the upstream JavaParser 3.29.0 resolution refactor (`MemberResolutionLogic` candidate collection, receiver type-argument overload resolution, `NameExpr#resolve` returning `ResolvedDeclaration`, and method-reference/type-inference fixes) while keeping the fork's JLS scope, visibility and method-frame resolution behavior and constant-expression normal-completion analysis (`54d6ab17e`, PR #217).
  * [Fixed] symbol-solver: a loop whose condition is a constant expression with value true can complete normally only by a `break` (JLS 14.22, 15.29), before only the literal `true` was recognized (`421e691eb`, PR #211).
  * [Fixed] symbol-solver: the parts of a qualified name are classified from left to right, a variable has precedence over a type and a type over a package (JLS 6.4.2, 6.5.2); `resolve()` and `calculateResolvedType()` use the same classification (`ee8554759`, PR #211).
  * [Fixed] symbol-solver: a static import declaration imports only accessible static fields, a field imported by its name shadows a field imported on demand (JLS 6.4.1, 7.5.3, 7.5.4) (`33c197279`, PR #211).
  * [Fixed] symbol-solver: a qualified name denotes a field that is a member of the type (JLS 6.5.6.2, 8.2), not a private field of a superclass (`36bed74cf`, PR #211).
  * [Removed] symbol-solver: the public method `ReflectionFieldDeclaration#replaceType` (`36bed74cf`, PR #211).
  * [Fixed] symbol-solver: a simple name denotes a type only in the scope of its declaration (JLS 6.3), the body of a class is the scope of its inherited member types (JLS 8.5) (`d9cb06f7c`, PR #211).
  * [Changed] symbol-solver: `Context#solveType` throws an `UnsolvedSymbolException` if the name of a type is ambiguous (JLS 6.5.5), before it returned one of the types (`d9cb06f7c`, PR #211).
  * [Removed] symbol-solver: the public class `ClassOrInterfaceDeclarationExtendsContext` and the method `solveType` of `JavaParserTypeDeclarationAdapter` and `JavaParserTypeAdapter`, whose type parameter now has the bound `TypeDeclaration` (`d9cb06f7c`, PR #211).
  * [Fixed] symbol-solver: a class name in front of `this` denotes the enclosing class with this name, not an anonymous subclass (JLS 15.8.4) (`82c7bc882`, PR #211).
  * [Removed] symbol-solver: the protected method `JavaParserFacade#findContainingTypeDeclOrObjectCreationExpr(Node, String)`, replaced by `findContainingTypeDecl(Node, String)` (`82c7bc882`, PR #211).
  * [Fixed] symbol-solver: a local or anonymous class inherits the fields and member types of its supertypes that are not private (JLS 8.2) (`5509ef328`, PR #211).
  * [Fixed] symbol-solver: a simple name denotes a declaration only in the scope of this declaration (JLS 6.3), e.g. the variable of a `for`, enhanced `for` or `try` statement is not found after the statement; `resolve()` and `calculateResolvedType()` use the same lookup (`045089531`, PR #211).
  * [Removed] symbol-solver: the public classes `InstanceOfExprContext` and `VariableSymbolDeclarator` and the methods `StatementContext#solveInBlock`, `StatementContext#solveInBlockAsValue`, `AbstractJavaParserContext#findExposedPatternInParentContext` and `AbstractJavaParserContext#solveWithAsValue` (`045089531`, PR #211).
  * [Fixed] symbol-solver: whether a `while`, `do`, `for`, `switch` or labeled statement can complete normally is decided as in JLS 14.22, which determines the scope of the pattern variables that a statement introduces (`dcedf6ee9`, PR #211).
  * [Fixed] symbol-solver: the access filter of the method lookup follows JLS 6.6 for calls in nested classes: a private method is accessible in the whole top-level type that contains its declaration, and a protected method is accessible in the classes nested in a subclass (`35628abd6`, PR #175).
  * [Fixed] symbol-solver: overload resolution for arguments of primitive array type treats `int[]` as assignable only to `int[]` (JLS 5.2), restoring the equality check that `570aec9` dropped from `MethodResolutionLogic#isBoxingCompatibleWithTypeSolver`; `java.util.Arrays.copyOf(int[], int)` no longer reports an ambiguous call (KeYProject/key#4070). Variadic calls now check every grouped argument against the component type and pass a single array argument as the array, so `int[]` is rejected for `Integer...`/`long...` and accepted for `int...` (feature branch `fix/primitive-array-overloads`, commit `981b0c111`, PR #126).
  * [Fixed] symbol-solver: qualified `this` expressions (`TypeName.this`) resolve `TypeName` among the lexically enclosing class declarations (JLS 15.8.4) instead of the innermost enclosing class, and field access on a qualified `this` resolves in the named enclosing class (pre-merge `303df9b2c`, PR #129).
  * [Fixed] symbol-solver: simple names of fields and methods resolve to the actual members of a type (JLS 8.2, 8.3, 8.4.8) — `private` members are no longer inherited, package-private members are inherited only when the whole inheritance chain is in the declaring type's package, a declared field hides same-named supertype fields even when it is private, and a method of the class enclosing a superclass is no longer taken as a member of that superclass, so the name falls back to the enclosing class (`ResolvedReferenceTypeDeclaration#getVisibleFields`/`isInheritedBy`, `JavaParserTypeDeclarationAdapter`; `517ee2a95`, PR #130).
  * [Fixed] symbol-solver: `instanceof` pattern variables are in scope in the consequent of a JML implication (`a ==> b`) and in the antecedent of a backward implication (`a <== b`), mirroring the `&&` rule of JLS 6.3.1.1; the parser stores `==>`/`<==` as `BinaryExpr` operators, so the scope rule belongs in `BinaryExprContext` (`88d31f174`, PR #120).
  * [Fixed] symbol-solver: KeY `ccatch(SomeException t)` branch parameters resolve inside the branch body through the new `KeyCcatchParameterContext`, like ordinary `catch` parameters; `ccatch(\Return int val)` already resolved (`88d31f174`, PR #120).
  * [Fixed] Symbol resolution: interface methods with no explicit access modifier are public, not package-private, so they are no longer discarded when called from another package (`MethodResolutionLogic`, `f680c8f6f`, PR #92).

* Area `cli`
  * [Fixed] cli: the shared parser configuration clears JavaParser's default empty JML key pass, normalizes comma-separated `--jml-key` values and forwards `keepJmlDocs`, so `stat` and `vcg` process every contract once instead of duplicating obligations (feature branch `fix/tools-review`, pre-merge `c79c1da62`).
  * [Fixed] cli: `stubby` writes packaged stubs to nested package directories, creates parent directories, honours `--merge` and selects the primary type deterministically (feature branch `fix/tools-review`, pre-merge `da649e65f`).
  * [Fixed] cli: parse problems are reported on stderr even when a partial AST exists, commands exit nonzero on parse failures and missing inputs, `vcg` exits nonzero on failing conditions (with `--fail-on-unknown` for unknown results), and unexpected exceptions are printed without a stack trace (feature branch `fix/tools-review`, pre-merge `d206474e8`).
  * [Fixed] cli: `stat -t xml` uses the shared row output abstraction and honours `--column`, dead `StatMain` and the unused `verbose`/lint helpers are removed, placeholder command help is accurate, non-positive `--loop-unroll`/`--vcg-timeout` values are rejected, and the distribution no longer template-expands every file (feature branch `fix/tools-review`, pre-merge `ce439a95d`).
  * [Fixed] cli: directory input expansion is sorted and does not follow symlinks, unreadable directories are reported, `vcg` derives source roots from packages/directories and accepts `--source-root`/`--class-path`, and packaged sibling types resolve (feature branch `fix/tools-review`, pre-merge `be11fc419`).
  * [Fixed] cli: the updater parses naive and 3-9 digit fractional dates as UTC, requires a distribution ZIP asset, replaces `bin/` and `lib/` through a staged rollback-safe swap without writing through symlinks, strips credentials on cross-origin redirects, and ships executable with README usage (feature branch `fix/tools-review`, pre-merge `e401183fb`).
  * [Changed] cli: the shell tester asserts exit codes and preserves indentation while normalizing line endings, VCG shell fixtures use bundled fixtures, the LSP stdio probe validates `Content-Length` and ignores stderr, and CLI E2E subprocesses receive the google-java-format exports (feature branch `fix/tools-review`, pre-merge `d90e66a49`).
  * [Added] cli: `jmltk vcg --vcg-timeout <seconds>` sets the per-callable solver timeout (default 60) (feature branch `weigl/vcg-timeouts`, pre-merge `a54ed4e3f`).
  * [Added] cli: `jmltk vcg --no-unwinding-check` turns off the new `loop-unwinding` condition for unrolled loops (feature branch `fix/vcg-soundness-review`, pre-merge `85668b7be`, PR #192).
  * [Fixed] cli: the shared parser configuration honours `--disable-jml` instead of inverting it, and the unimplemented `jml2java`, `lint`, `xpath` and `wd` subcommands fail with a clear error instead of throwing `NotImplementedError` or silently succeeding (`5c5726974`, PR #190).
  * [Added] cli: `jmltk vcg` end-to-end subprocess tests and shell fixtures for the four KeY firstTouch examples (05-ReverseArray honest UNKNOWN/FAIL, 06-BinarySearch and 10-SITA proven via loop invariants, 08-Java5 proven in both modes); the shell tester gained a `sortOutput` comparison mode (`d0ee30440`).
  * [Fixed] CLI/LSP: `jmltk` crashed on JDK 21 as soon as it ran on a real terminal, with `ClassCastException: Cannot cast java.lang.Integer to java.lang.foreign.MemorySegment` at `mordant...ffm.FfmLayoutsKt.varHandle`. Clikt 5.1.0 pulls Mordant 3.0.2, whose FFM terminal backend calls `MemoryLayout.varHandle` with the JDK 22 signature (an extra `long` offset coordinate); the CLI's `--enable-native-access` makes Mordant select that backend on JDK 21, where the preview FFM API yields a different coordinate type. Mordant is now constrained to 3.1.1, which skips the FFM provider below Java 22 and falls back to JNA (feature branch `weigl/prettyprint-cli`, commit `db7d5d10b`, PR #101).
  * [Fixed] cli: Windows `jmltk` launcher loaded the wrong `ParserConfiguration` — the distribution shipped two `com.github.javaparser` implementations, the fork core and KeY's proofjava fork (`org.key-project.proofjava:javaparser-core:3.28.0-K13.6`, pulled in by the LSP's `key.core`). The Windows start script must use the `%APP_HOME%\lib\*` classpath wildcard (cmd.exe cannot hold an explicit 100+-jar classpath: `%APP_HOME%` expands to absolute paths and any single `set CLASSPATH=` line exceeds the 8191-character limit), and Java expands that wildcard in directory-enumeration order, so Windows could load KeY's `ParserConfiguration` first and `jmltk vcg` crashed with `NoSuchMethodError` on `ParserConfiguration.setProcessJml(boolean)`. The CLI runtime now excludes the proofjava fork, so the distribution carries exactly one `com.github.javaparser` implementation (the fork core) and directory order cannot matter (`63aaf0907`).

* Area `tools`
  * [Fixed] xpath: DOM adapters now follow W3C node and attribute contracts (node types, owner/parent metadata, uniform read-only `DOMException`s, null out-of-range `item` lookups, sibling links for multi-unit roots, subclass-aware pseudo-attribute providers), and `XPathFacade.query` returns typed DOM nodes plus scalar `queryString`/`queryBoolean`/`queryNumber` results without stdout side effects while rejecting blank or invalid expressions (feature branch `fix/tools-review-xpath`, pre-merge `08add363d`).
  * [Fixed] tools/smt: `Solver.run` enforces its deadline as a wall-clock bound — the query write and answer parse run on a daemon reader thread and the caller returns the answers collected so far when the deadline (or cancellation) fires, even if a solver process neither exits nor closes its streams (feature branch `weigl/vcg-timeouts`, pre-merge `c4d4989a3`).
  * [Fixed] tools/smt: `Solver.run` writes the query on its own thread while the answers are parsed, so a query whose answers overflow the stdout pipe before it is fully written (4 KiB on Windows) no longer deadlocks until the deadline (feature branch `weigl/vcg-timeouts`, pre-merge `29001eb7c`).
  * [Fixed] tools: `Helper.findAndApply` traverses and replaces the polled node instead of looping on the root, `RecordClassBuilder` emits the correct transitivity invariant and keeps transformed nested/local records static, and `LambdaReplacer` generates the right functional-interface method names and return types (`5c5726974`, PR #190).
  * [Fixed] tools: XPath DOM child access no longer recurses in its lazy initializer and attribute lookup is name-aware while returning an empty string for missing attributes; the web playground wires the ESC and OpenJml keys correctly (`5c5726974`, PR #190).
  * [Added] tools/smt: `\match` expressions delegate to a caller-supplied handler instead of fabricating selector names (feature branch `weigl/jml-datatypes`, `1c050a065`, PR #123).
  * [Added] Utility helpers in `tools/utils` (`JMLUtils`), `stat` counters, `lint` rule package move, `redux` `RecordClassBuilder`, `jmlstub` `JREClassStubGenerator` updated for the keyword nodes.

* Area `tools/utils`
  * [Fixed] tools/utils: `Pattern.match` ignores comments and compares repeated placeholders structurally without comments, `LineColumnIndex` validates positions and ranges, and `TestWithJavaParser` resolves classpath-root resources and fails loudly on missing or unparsable fixtures (feature branch `fix/tools-review`, commit `63893b12d`).
  * [Fixed] tools/utils: `JavaTemplate` iterates a snapshot of children, substitutes replacement subtrees, accepts nullable substitutions and copies `IdentifierSubstitution` maps (feature branch `fix/tools-review`, commit `8580fe3d1`).
  * [Changed] tools/utils: contract flattening returns cloned leaves in documented clause order, rejects parent metadata that would be lost and removes the unimplemented `createJointContract` stub (feature branch `fix/tools-review`, commit `58e06977d`).
  * [Fixed] tools/utils: `resolvedType2Type` preserves scoped names and generic type arguments and reports unsupported kinds with the resolved type description (feature branch `fix/tools-review`, commit `1f733a37b`).
  * [Fixed] tools/utils: `JMLUtils.unroll(JmlMultiCompareExpr)` returns a detached expression without corrupting the original parent's child list and rejects empty expressions or missing operators (feature branch `fix/tools-review`, commit `67f97a4e8`).
  * [Fixed] tools/utils: `Helper.findAndApply` traverses root and replacement subtrees once, rejects replacements containing the visited node and leaves the original subtree unchanged when a replacement cannot be installed (feature branch `fix/tools-review`, commit `bdf457f96`).

* Area `tools/build-helpers`
  * [Fixed] build-helpers: the KSP rule-doc processor fails fast on a missing `specialInterface` option, exports only concrete top-level and nested rule classes, is multi-round and collision safe with a warning, and no longer pulls `jmlparser-core` onto its classpath (feature branch `fix/tools-review`, commits `4c73fb725`..`1cde030ac`).

* Area `tools/redux`
  * [Fixed] tools/redux: lambda lowering now resolves the target functional interface/parameter types and captured locals without swallowing resolution errors, foreach counting terminates with an initialized `\count` incremented after the body, record rewriting emits valid compilable Java/JML in place, and config keys/ServiceLoader transformer discovery work (`18553cb2f`, feature branch `fix/tools-review`).

* Area `tools/web`
  * [Fixed] tools/web: the parse playground handles parse failures without HTTP 500, builds a single lowercased JML key list, preserves submitted checkbox and source state, renders labels once, removes the empty lint panel, pins CodeMirror 5.65.16 with SRI, rejects oversized input, caps AST depth, parses off the event loop, migrates to the Ktor 3 server HTML builder, and binds `127.0.0.1` by default (feature branch `fix/tools-review-web`, pre-merge `14b58a634`..`7a98a85bb`).

* Area `support/bench`
  * [Added] support/bench: new parse benchmark (`--corpus plain|jml|path:<dir>`, `--mode grammar|full`, `--baseline`, `--verify`) that separates grammar cost from validator cost, reports per-round medians and best-of-N, and verifies per-file AST fingerprints against committed baselines; four baselines live under `support/bench/baseline/` (`da0b05cdb`, PR #106).
  * [Fixed] support/bench: baseline file names are normalized to `/` instead of platform separators, so the committed baselines and `--verify` work on Windows as well as Linux/macOS (`e59bac74d`, PR #106).

* Area `tools/vcg`
  * [Fixed] tools/vcg: re-review follow-up — one lexical scope for the whole switch block across fall-through case groups (cleaned after the switch), and loop exceptional-exit analysis now scans nested throwing calls inside call arguments/receivers and assignment target receiver/index expressions (`0c69281e2`, feature branch `fix/tools-review-vcg`, pre-merge).
  * [Fixed] tools/vcg: follow-up review fixes — lexical scopes for standalone blocks, loop bodies and switch cases; caller frame checks for default/`\everything`, inlined and constructor frames; per-condition capture of impure `while` pattern scopes; String-index checks only for string receivers; a `normal_behavior` no-throw obligation; and field selectors keyed by the field's declaring type (`0b4d54427`, feature branch `fix/tools-review-vcg`, pre-merge).
  * [Fixed] tools/vcg: review-plan soundness and infrastructure fixes — empty-requires spec cases and default `\everything` frames, complete loop exit/guard/merge handling, local/field scoping and scoped branch locals, attached normal-form lowering with single pattern/selector evaluation, Java evaluation order for stores/calls/compound assignments, callee/constructor frame enforcement and frame-shape validation, bounded `\sum` bounds, shared string literals, guarded switch expressions, cast/quantifier/array-sort fixes, datatype declaration order/arity/overlap validation, pure specification-call enforcement, IEEE-754 `\count` equality, inlined/constructor exception paths and exceptional invariant checks, refining-block validation in initializers and inlined callees, crash-safe atomic cache persistence, tokenizer-aware cache normalization, non-UNKNOWN memoization with solver/timeout arguments, solver-error alignment per condition, batch exception unwrapping/cancellation, and test helpers failing on solver errors (`23b6965db`..`d3a737b23`, feature branch `fix/tools-review-vcg`, pre-merge).
  * [Added] tools/vcg: JML model methods with a `return e;` body are unfolded in specifications, and `assignable a[lo .. hi]` ranges are supported in method, call-site and loop frames; the ClassicQuickHeap fixture now uses the original's `coupled()`/`siftInv(...)` and range frames (feature branch `feat/vcg-model-methods`, pre-merge `c19f05dc8`, PR #195)
  * [Changed] tools/vcg: a contract call's `a[i]`/`a[lo .. hi]` frame keeps the elements outside it (it used to havoc the whole array), the caller's frame must cover those entries, and an abstracted loop keeps the elements outside its own element/range frame (feature branch `feat/vcg-model-methods`, pre-merge `c19f05dc8`, PR #195)
  * [Fixed] tools/vcg: a method's own `assignable a[i]` index is evaluated in the pre-state, not after the body changed `i` (feature branch `feat/vcg-model-methods`, pre-merge `c19f05dc8`, PR #195)
  * [Added] tools/vcg: JML/KeY sequences in UNBOUNDED mode: `\seq` ghost fields, `set` statements, `\bigint` casts, `\seq_empty`/`\seq_singleton`/`\seq_concat`/`\seq_def`, `\dl_seqSwap` and an axiomatic `\dl_seqPerm`, so the ClassicQuickHeap fixture now proves the original's multiset-preservation contracts (feature branch `feat/vcg-ghost-seq`, pre-merge `f82e2771f`, PR #194)
  * [Added] tools/vcg: a VCG-adapted copy of the KeY-verified `ClassicQuickHeap` case study (min-QuickHeap, sift/partition/pop with loop invariants and contract calls) verifies completely in UNBOUNDED mode, and code mutants of it do not (feature branch `feat/vcg-quickheap`, pre-merge `e29efce40`, PR #193).
  * [Fixed] tools/vcg: a callee's `\old(...)` at a contract call denotes the state at the call (it read the caller's entry state, and the callee's parameters became free constants), and `\old(e)` under a quantifier keeps the quantified variables (feature branch `feat/vcg-quickheap`, pre-merge `7577f1642`, PR #193).
  * [Fixed] tools/vcg: an abstracted loop havocs the locations its calls may write (they kept their pre-loop values), its condition's runtime checks may use the invariant, and a path that threw or returned before the loop keeps its state (feature branch `feat/vcg-quickheap`, pre-merge `7577f1642`, PR #193).
  * [Fixed] tools/vcg: `&&`/`||` short-circuit the right operand's runtime checks and call effects, and a call-site havoc applies only when the call runs (a field written by a call in one branch leaked to the other) (feature branch `feat/vcg-quickheap`, pre-merge `7577f1642`, PR #193).
  * [Fixed] tools/vcg: an `a[i]`/`a[*]` frame or element-only loop write keeps the array's identity, length and non-nullness, `new T[...]` is distinct from existing references, and writes into a freshly allocated array satisfy every `assignable` clause (feature branch `feat/vcg-quickheap`, pre-merge `7577f1642`, PR #193).
  * [Added] tools/vcg: shifts by a literal distance are modeled in UNBOUNDED mode as integer arithmetic (exact for in-range operands) (feature branch `feat/vcg-quickheap`, pre-merge `7577f1642`, PR #193).
  * [Added] tools/vcg: per-instance solver timeout — `VcgResult.check`/`failedConditions` take `timeoutMillis` (0 = the solver's 60 s default) and `VcgFacade` forwards a per-facade budget to every callable's query; the VCG test classes run each test instance in a preemptively timed thread (JUnit `ThreadMode.SEPARATE_THREAD`) with a per-fixture solver budget (60 s, overridable with `-Dvcg.solverTimeoutMillis=…`) that fails naming the fixture, the budget and the answered/condition counts when the solver stream is truncated (feature branch `weigl/vcg-timeouts`, pre-merge `ef90f0e3d`, `c78a0f19f`).
  * [Fixed] tools/vcg: `continue` in a `for`/`foreach` loop runs the update, `break`/`continue` in the first iteration of a `do` loop target that loop, and an inner loop left by `break` is live again when an enclosing unrolled loop re-runs it; each previously made the loop unexitable within the unrolling depth so later checks held vacuously (feature branch `fix/vcg-soundness-review`, pre-merge `85668b7be`, PR #192).
  * [Fixed] tools/vcg: `finally` runs after `return`, `break`/`continue` and an uncaught exception (the pending completion resumes unless `finally` completes abruptly), and an uncaught exception keeps the state at the throw instead of the pre-try state (feature branch `fix/vcg-soundness-review`, pre-merge `85668b7be`, PR #192).
  * [Changed] tools/vcg: every unrolled loop gets a `loop-unwinding` condition asserting it has exited after its unrolling depth, so executions that iterate longer fail that check instead of being silently dropped; opt out with `VcgOptions.checkUnwinding = false` (feature branch `fix/vcg-soundness-review`, pre-merge `85668b7be`, PR #192).
  * [Fixed] tools/vcg: a nested `break` in a pattern switch leaves the switch instead of the enclosing loop, a `foreach` operand is evaluated once, `a[f()] += e` evaluates the index once, the pattern variable of `if (!(x instanceof T v)) return;` is bound after the `if`, a detached pattern cast resolves to the declared nested type instead of an undeclared sort, and a user type named `Integer`/`Long`/`Float`/`Double` is no longer replaced by the `java.lang` constant (feature branch `fix/vcg-soundness-review`, pre-merge `85668b7be`, PR #192).
  * [Fixed] tools/vcg: `VcgFacade` no longer caches UNKNOWN verdicts, and a `;` inside an SMT string literal or quoted symbol no longer truncates the cache key (feature branch `fix/vcg-soundness-review`, pre-merge `85668b7be`, PR #192).
  * [Fixed] tools/vcg: constructor and abstracted-loop frame handling — a constructor frame entry whose field name merely contains "everything"/"nothing" is no longer read as the keyword, an unmodelled constructor frame shape (such as `pts[0].x` or `args[*]`, previously silently ignored) is now a hard, source-anchored `UnsupportedFeatureException`, an abstracted loop whose body may throw (`throw` in the loop, or a call that can raise) havocs the continuation's `$exc`/`$excval` so its exceptional exit survives the loop and a loop whose body cannot throw leaves the continuation state unchanged, and an unresolvable call is no longer printed to stderr (feature branch `weigl/vcg-review-fixes`, pre-merge `993dd1f1d`, `e372f3e51`).
  * [Fixed] tools/vcg: a call-site frame entry (`assignable this.f`/`p.f`, and `\everything`) now havocs the receiver field even when the caller never read or wrote it, declaring the base identity-keyed map first so it stays the pre-state and `\old(o.f)` can no longer compare a map version with itself; a varargs callee keeps its in-CU contract, and the receiver-bound `\everything` havoc takes the field sort from the receiver (feature branch `weigl/vcg-review-fixes`, pre-merge `e472fbf01`, `a540b83cf`, `993dd1f1d`).
  * [Fixed] tools/vcg: `\old(o.f)` of a receiver field is evaluated against the pre-state field map instead of the current one, so a postcondition such as `ensures b.v == \old(b.v)` is no longer a tautology after the body writes `b.v` (feature branch `weigl/vcg-review-fixes`, pre-merge `70d0f5581`).
  * [Fixed] tools/vcg: heap writes whose receiver is not a plain variable (`pts[0].x = v`, `a.b.c = v`) and writes first performed inside a `catch` clause are no longer dropped — the store goes through the identity-keyed field map the read uses, a field map introduced only by a catch body is merged into the post-try state, and a store whose receiver is not a value (`C.f = v`) is now rejected with a source-anchored `UnsupportedFeatureException` instead of being dropped, while `super.f = v` — which previously failed with an opaque error — now gets the same diagnostic (feature branch `weigl/vcg-review-fixes`, pre-merge `463f59eb5`).
  * [Fixed] tools/vcg: a callee's contract is bound to the overload the symbol solver selects (same-name same-arity overloads used to assume the wrong method's `ensures`), reference parameters are bound to the argument's location instead of a caller variable that shares the parameter name, and a void method's `ensures` is checked only on normal completion (guarded by `!$exc`) (feature branch `weigl/vcg-review-fixes`, pre-merge `a36b333a2`, `29cf5c0d6`, `c002e5843`).
  * [Fixed] tools/vcg: the `\sum` base case is typed at the array element sort, so a BOUNDED `\sum` over `long[]`/`byte[]`/`short[]` is well-sorted instead of producing an ill-sorted `define-fun-rec` (non-integer element sorts are now rejected), and `FileVcgCache.load` skips an unparsable entry instead of aborting the run (feature branch `weigl/vcg-review-fixes`, pre-merge `6369f41bc`, `c30eafd04`).
  * [Fixed] tools/vcg: JML `set`/`hence_by` statements and the `switch` forms the normal form cannot model (arrow entries used to fall through, a multi-pattern case kept only its first label, a constant label in a mixed constant+pattern label group was dropped, a non-final pattern-switch `default` was truncated) are rejected with a source-anchored `UnsupportedFeatureException` or lowered correctly (feature branch `weigl/vcg-review-fixes`, pre-merge `5cd43f22b`, `c055bc6d5`, `3a6000b10`).
  * [Fixed] tools/vcg: the `jmlSum` recurrence step is guarded by `lo <= hi` (and, in BOUNDED, by the signed maximum where `hi+1` wraps) like `jmlCount`, so a query containing a direct `\sum` is no longer inconsistent and no longer proves every obligation vacuously; a direct sum over known contents now refutes a wrong total, and the BOUNDED length fold that invented an undeclared, untied `$len_<symbol>` constant is removed in favour of the real length function (`61aa92340`, PR #181).
  * [Added] tools/vcg: count-style `\sum` terms (`\sum int j; lo <= j && j < hi; a[j] == v ? 1 : 0`, also the symmetric `v == a[j]` and values naming an outer binder, as in `\forall int a; …; \sum int b; …; votes[b] == a ? 1 : 0`) are modeled as a lazily declared recursive `jmlCount` function with the array's index result sort and a range-guarded step axiom, direct sums and every other `\sum` shape stay unchanged, and the KeY `MajorityVoting` challenge is accepted and pinned with its remaining engine limitations (feature branch `weigl/vcg-sum-indicator`, pre-merge `4222d97fe`, PR #180).
  * [Fixed] tools/vcg: `assignable` frames are honored at contract call sites and in `LOOP_CONTRACT` loops — callee entries are rebound to the caller's state (`this`, `this.f`/bare `f`, parameter receivers `p.f`, array parameters `p[i]`/`p[*]`, enclosing static `C.f`), `\nothing`/`\everything`/`assignable_free` are handled, loop-body heap writes must be covered by the loop's `assignable`, and unmodeled frame shapes or loop clause kinds abort with a source-anchored `UnsupportedFeatureException` instead of being silently dropped (feature branch `weigl/vcg-assignable`, `8bf34e7cc`, PR #176).
  * [Added] tools/vcg: `float`/`double` are modeled as IEEE-754 binary32/binary64 (`(_ FloatingPoint 8 24)`/`(_ FloatingPoint 11 53)`) in both verification modes — exact-bit-pattern literals, `RNE` arithmetic with a `fmod`-faithful Java `%` (correcting the IEEE `fp.rem`), `fp.eq` for `==`/`!=` (`NaN != NaN`, `+0.0 == -0.0`), Java-saturating FP→`int`/`long` casts (NaN→0), `int`/`long`→FP and `float`↔`double` conversions, FP promotion (`double` wins over `float`), and FP parameters/returns/locals/fields (own and inherited)/arrays/`\datatype` components plus the `Float`/`Double` and `Integer`/`Long` `MAX_VALUE`/`MIN_VALUE`/`NaN`/infinity constants; FP in the string model, boxed `Float`/`Double` and `\sum` over FP arrays stay rejected (feature branch `weigl/vcg-fp-model`, pre-merge `70a4ed9f0`, PR #174).
  * [Added] tools/vcg: contract calls to a callee with explicit `signals`/`signals_only` clauses model an exceptional call outcome — a fresh `EXC`/`EXCVAL` pair, per-spec-case `signals`/`signals_only` assumptions, and the callee's `ensures` only under `!$exc`; callees without signals clauses keep the residual normal-completion default (feature branch `weigl/vcg-callee-signals`, `d72744743`, PR #171).
  * [Added] tools/vcg: array covariance and `ArrayStoreException` are modeled for arrays allocated directly in the verified body — the runtime component type of `new T[...]` is tracked per location, and storing a value whose static type is not assignable to it emits a falsifiable `array-store` type-match obligation (discharged by `new`-allocation `typeof` facts; `null`, statically assignable values, primitive elements and every `Object[]` store emit nothing), while arrays with an unknown runtime component type keep the old model (feature branch `weigl/vcg-array-store`, `12b75d3b0`, PR #172).
  * [Added] tools/vcg: Java `String +` concatenation (String/String, String/char, char/String and a `null` literal) plus `isEmpty` and `contains` are modeled on the abstract-string model, while other operand types are rejected with a structured diagnostic (feature branch `weigl/vcg-string-concat-methods`, `ee1c7f6d6`, PR #161).
  * [Changed] tools/vcg: for-each over a non-array `Iterable`/collection operand is rejected with a source-anchored `UnsupportedFeatureException` instead of being mis-desugared into a non-existent `length`/`[]` index loop; only array for-each is modeled (feature branch `weigl/vcg-foreach-iterable`, `0f0e21e5e`, PR #162).
  * [Added] tools/vcg: the verified method's own direct heap writes (field stores and array element stores) are checked against its `assignable` clauses — `\nothing` rejects direct writes, field and `a[*]`/`a[i]` entries cover the matching locations, and unsupported frame shapes are rejected with a source-anchored diagnostic; writes performed by called methods stay out of scope (feature branch `weigl/vcg-assignable-selfcheck`, `71686cc64`, PR #160).
  * [Fixed] tools/vcg: catch, cast and `instanceof` type sorts are resolved to the symbol solver's qualified name (whitelist fallback for detached nodes), so an unqualified `IllegalStateException` or custom exception catch matches the sort constant of its allocation (feature branch `weigl/vcg-typehierarchy-qualify`, `1ac6ebf55`, PR #164).
  * [Changed] tools/vcg: `float`/`double` fields inherited through the resolved supertype hierarchy and `\datatype` float/double constructor components or function signatures are rejected with source-anchored diagnostics instead of silently leaving an unconstrained value or emitting a REAL/FP sort (feature branch `weigl/vcg-float-double-remaining`, pre-merge `b19cf8d05`, PR #165).
  * [Fixed] tools/vcg: compound array assignments (`a[i] /= 2`, `%=`, `>>=`, `>>>=`, …) keep the element Java type through the cloned read, so `char[]` elements zero-extend and `byte[]`/`short[]` sign-extend exactly as direct reads do; a non-array-sorted store into an array location (`data = (int[]) o`) is rejected with a source-anchored `UnsupportedFeatureException` instead of an ill-sorted equality (feature branch `weigl/vcg-array-edge-cases`, `bd0605172`, PR #166).
  * [Fixed] tools/vcg: every catch clause's post-body environment is merged into the post-try state as a first-match-guarded `ite` over the clause guards, so a first-clause match no longer resumes with the last clause's values (feature branch `weigl/vcg-multicatch-value-merge`, `24b7151ea`, PR #169).
  * [Fixed] tools/vcg: record-pattern match conditions test each reference component (`accessor instanceof ComponentType`, recursively for nested record patterns) and each component binding assumes `nonNull(accessor)`, so a `null` component no longer selects the arm and a non-null component carries its non-null fact (feature branch `weigl/vcg-record-pattern-precision`, `e35cadb3a`, PR #170).
  * [Added] tools/vcg: refining blocks are verified — `requires` clauses are assumed on entry and `ensures` clauses asserted after the block; other clause kinds, nested contracts, non-NONE behaviours and `\old`/`\result` in the clauses are rejected with a dedicated diagnostic (feature branch `feat/refining-blocks`, commits `c951d119f`, `7d92616e3`, PR #138).
  * [Added] tools/vcg: a callable's own JML `signals` and `signals_only` clauses are self-verified at exit — guarded by the abrupt-completion flag `$exc` instead of `$ret`, with the `signals` exception parameter bound to the thrown value, union exception types lowered to a disjunction of type matches, and `\nothing`/`\everything` handled — while a callee's signals clauses are not yet assumed at call sites (feature branch `weigl/vcg-signals-clauses`, `31ea81a3a`, PR #155).
  * [Changed] tools/vcg: non-empty `static { ... }` initializer blocks of the enclosing type are rejected with a source-anchored `UnsupportedFeatureException` instead of being silently ignored; empty blocks stay verifiable, `static final` field initializers keep folding, and constant-final assignments inside a block are rejected too (feature branch `weigl/vcg-static-initializers`, pre-merge `1fd7176`).
  * [Changed] tools/vcg: boxed primitive types (`Integer`, `Long`, `Boolean`, `Character`, `Short`, `Byte`, `Float`, `Double`) are now rejected in parameters, return types, local variable declarations, casts and enclosing-type fields with one source-anchored `UnsupportedFeatureException` (`unsupported: boxed type '…' (auto-boxing/unboxing is not modeled)`) instead of being treated as ordinary references and failing later or being mis-modeled (`d78148b7c`, PR #157).
  * [Changed] tools/vcg: `var` local declarations and generic type variables in the verified callable or its enclosing type are rejected with a structured `UnsupportedFeatureException` instead of falling back to the mode's `int` sort; concrete parameterized reference types such as `List<String>` remain supported (`db3531259`, PR #158).
  * [Changed] tools/vcg: `diverges true`/`diverges_redundantly true` and `accessible \everything` are accepted as no-ops, while every other `diverges`/`accessible` clause shape — including in loop contracts — is rejected with a source-anchored diagnostic instead of being silently ignored, because termination reasoning and read frames are not modeled (feature branch `weigl/vcg-diverges-accessible`, `9e1b174a0`, PR #159).
  * [Added] tools/vcg: switch-expression pattern arms and `when` guards are lowered through `PatternSupport` instead of failing with an NPE or silently dropping the guard; `yield`/`throw` arms are rejected with a structured diagnostic (feature branch `weigl/vcg-switch-expr-patterns`, `2051619f2`, PR #139).
  * [Added] tools/vcg: instance initializer blocks and non-constant instance field initializers are executed when verifying constructors, so constructor postconditions can rely on them (pre-merge `eefeac45f`, PR #140).
  * [Fixed] tools/vcg: try-with-resources is rejected with a source-anchored UnsupportedFeatureException instead of silently ignoring resource declarations (feature branch `weigl/vcg-try-with-resources`, `ce5d9ef6a`, PR #141).
  * [Added] tools/vcg: multi-catch clauses (`catch (A | B e)`) are modeled as a disjunction of type matches instead of emitting an invalid union type constant (feature branch `weigl/vcg-multi-catch`, `1f47cd4e5`, PR #142).
  * [Added] tools/vcg: one-dimensional array initializers (`new T[]{...}`, `T[] a = {...}`) bind element stores and length instead of leaving the array unconstrained (feature branch `weigl/vcg-array-initializers`, `8119eaaf7`, PR #143).
  * [Fixed] tools/vcg: storing `null` into a `non_null` array location now emits a well-sorted falsifiable nullcheck instead of a vacuously true check and an ill-sorted equality (feature branch `weigl/vcg-nonnull-array-null-store`, `9b5d1130a`, PR #144).
  * [Fixed] tools/vcg: `char[]` element reads carry their element type and zero-extend on integer promotion, so `0xFFFF` reads as `65535` instead of `-1` (59285b945, PR #145).
  * [Fixed] tools/vcg: a single catch clause's handled path now reaches the post-try merge, guarded by the try's own statement guard, so a caught path that falls through is verified instead of being vacuously excluded, a dead try after a throw is no longer resurrected, and a catch/finally rethrow is not resumed as a normal path (feature branch `weigl/vcg-last-catch-resume`, `73860e974`, PR #146).
  * [Fixed] tools/vcg: `CallStrategy.INLINE` runs the supported-construct gate on the inlined callee body, so rejected constructs are diagnosed instead of silently modeled (feature branch `weigl/vcg-inline-validation`, `27553a3c2`, PR #147).
  * [Changed] tools/vcg: float/double literals and float/double callable or enclosing-field types are rejected with a structured, source-anchored diagnostic instead of producing an unsupported/ill-sorted query (feature branch `weigl/vcg-float-double-reject`, pre-merge `11fb9ee61`, PR #148).
  * [Added] tools/vcg: `declare-datatypes` emission, constructor/selector/function terms, `\match` lowering to nested `ite`, all functions declared before their quantified axioms, correct nullary/parametric constructor encoding, and a Z3-backed ground-fact test (feature branch `weigl/jml-datatypes`, `50046f301`..`892cc9ed0`, PR #123).
  * [Added] tools/vcg: Java `instanceof` type patterns, record patterns, pattern switches (including `when` guards) and Java `assert` are lowered/checked; the full #114 corpus now passes at generation or proof level (`e56830923`, PR #115).
  * [Added] tools/vcg: Java switch expressions with constant arrow arms (including `case null`) are lowered to guarded expressions, and text blocks are translated as string literals; the #114 corpus proves both (`e531dc022`, PR #115).
  * [Added] tools/vcg: #114 corpus tests for the KeY stack #4055 fixtures, plus structured `UnsupportedFeatureException` diagnostics for Java type patterns and record patterns (previously mis-encoded or failing with an internal SMT type error) (`949f30064`, PR #115).
  * [Added] **Experimental** — vcg: `\sum` encoding — range-bound checks, array-read-body validation (`KeySumBadShapes`), and the BOUNDED length fold (`bv$length sym` → shared implicit `$len_<sym>` constant plus one ground `>= 0` assert) that makes the recursive-function queries terminate under Z3; KeY loop-position `\index` binds the type-tagged `$idxN` loop-counter register; `\strictly_nothing` joins the assignable whitelist (`e8c120ab9`). The element/range-domain bindings introduced with #83 (`\forall int e : a; …`, `\sum int e : a; …`) are rejected loudly — no desugaring exists, and expanding the body over the whole index type would be unsound.

* Area `tools/lsp`
  * [Fixed] tools/lsp: verification progress now checks `window.workDoneProgress`, waits for token confirmation before beginning, always pairs Begin/End and cleans its handle, stops cancelled work via thread interruption/cancellation, and shutdown cancels remaining handles (feature branch `fix/tools-review-lsp`, pre-merge `7502a5821`).
  * [Fixed] tools/lsp: LSP ranges convert end-exclusive UTF-16 positions correctly (including non-BMP columns), multi-line JML/KeY semantic tokens are split per line with string/number/boolean literal types, and missing-file semantic token requests return empty tokens (feature branch `fix/tools-review-lsp`, pre-merge `c2ae2fd69`).
  * [Fixed] tools/lsp: parse caches key content with SHA-256 and publish only for the still-current revision, push versioned parse diagnostics that clear on successful parse/close, map lint severities, and skip null locations (feature branch `fix/tools-review-lsp`, pre-merge `30df5c66e`).
  * [Fixed] tools/lsp: the final `doc.md` keyword entry is indexed, declaration/URI encoding and link capability are honored, quick fixes fall back to plain `TextEdit` without snippet support and avoid double spaces, and code actions only target nodes overlapping the request (feature branch `fix/tools-review-lsp`, pre-merge `6493138be`).
  * [Fixed] tools/lsp: workspace-folder initialization/updates and opt-in `jmlproject.json` creation, document-scoped `project.key` writes and command argument validation, nested/shadowed/multi-array boundary fixes, module/UTF-16/null-safe symbols, capability-aware hover/symbols, immediate empty folding and unchanged code-lens resolve, removed dead services/resources, nonzero no-mode CLI usage, and secure opt-in logging with connection cleanup (feature branch `fix/tools-review-lsp`, pre-merge `50790de34`, `022e3fb1f`).
  * [Fixed] tools/lsp: KeY's bundled `org.key-project.proofjava` JavaParser is excluded, `key.ui` and unused tool module dependencies are dropped, and the module uses the root project version (feature branch `fix/tools-review-lsp`, pre-merge `9d97ade1a`).
  * [Added] tools/lsp: the project config may be hidden as `.jmlproject.json`; it is read and watched like the visible `jmlproject.json` and preferred when both exist, while a default is still written only for declared workspace folders and only under the visible name (feature branch `fix/lsp-open-and-config`, pre-merge `762a41e06`, PR #198)
  * [Fixed] tools/lsp: opening a `.jml` file (languageId `jml`) or a buffer with an empty languageId parses it and publishes its diagnostics again, a client that sends only `rootUri`/`rootPath` no longer gets a default `jmlproject.json` written into that directory, and `.java`, `.jml` and `.key` file names are matched case-insensitively (feature branch `fix/lsp-open-and-config`, pre-merge `762a41e06`, PR #198)
  * [Fixed] tools/lsp: `SmtRunner` drains z3's stdout and stderr while z3 runs instead of after it exits, so a large output no longer blocks z3 forever (feature branch `weigl/vcg-timeouts`, pre-merge `29001eb7c`).
  * [Fixed] tools/lsp: the Add Quantification, Add Name and Add Behavior quick fixes insert after the node's last character instead of before it, and Add Quantification names the type (`int`) instead of printing the resolved type's debug string (feature branch `fix/lsp-hardening`, pre-merge `51e0abd25`, PR #188)
  * [Fixed] tools/lsp: a request can no longer get the AST of an older version of the document, `jml.verify.liskov` no longer blocks the message thread while parsing, and a source root that does not exist no longer breaks symbol resolution for the session (feature branch `fix/lsp-hardening`, pre-merge `51e0abd25`, PR #188)
  * [Fixed] tools/lsp: `workspace/executeCommand` reads the document uri from the JSON string argument LSP4J delivers, so the verify commands find their method/contract and `disabledCodeActions` is enforced for real clients (feature branch `fix/lsp-hardening`, pre-merge `ea2188ea6`, PR #188).
  * [Fixed] tools/lsp: code-action edits carry a null document version instead of `-1`, so version-checking clients apply them to the open buffer (feature branch `fix/lsp-hardening`, pre-merge `af8416d49`, PR #188).
  * [Fixed] tools/lsp: `file://localhost/...` URIs resolve to the local path instead of `/localhost/...` (feature branch `fix/lsp-hardening`, pre-merge `6c9617ccf`, PR #188).
  * [Fixed] tools/lsp: `didSave`/`didClose` no longer cancel an in-flight parse, which failed the requests waiting on it with a `CancellationException` (feature branch `fix/lsp-hardening`, pre-merge `bc46582ed`, PR #188).
  * [Fixed] tools/lsp: a code-lens action that throws is logged and skipped instead of dropping every lens of the document (feature branch `fix/lsp-hardening`, pre-merge `f19dd3038`, PR #188).
  * [Fixed] tools/lsp: token-range diagnostics end at the exclusive end column, covering the complete token instead of stopping one character short (feature branch `fix/lsp-hardening`, commit `56ecb1648`, PR #188).
  * [Added] tools/lsp: headless Neovim smoke test exercising the real `vim.lsp` client paths (hover float, pushed parse diagnostics, document-symbol location list, code-action picker) against the installed server (`scripts/lsp-client-smoke.sh`, `tools/lsp/smoke/`, PR #188).
  * [Fixed] tools/lsp: the server analyses the open editor buffer, cleans up failed/cancelled parses, rebuilds the symbol solver from the project source folders, decodes percent-encoded and UNC file URIs, answers requests on unparseable and unsaved documents without errors, keeps KeY symbol ranges valid, dispatches commands as `(uri, range)` through one action registry, makes the quantifier quick fixes produce edits, keeps the stdio server process alive, and honors `jmlproject.json`'s `disabledLinter`/`disabledCodeActions` (pre-merge `81abf6791`, PR #188).
  * [Added] LSP code actions reworked to a common `LspAction` interface discovered via `ServiceLoader`: `AddBehaviorKeyword`, `AddNameToClauseOrContract`, `AddQuantification`, `AddBoundary` + `ExpandQuantifierDomain` (via `JmlQuantifierDesugarer`), `AddStubs` code lens; reworked `WellDefinednessCheck`, `VerifyAgainstParent`, `CreateKeyProjectFile`; `StartKey` removed (`2a6964969`, `4060e3764`, `0bf519ce9`).
  * [Added] Document symbols: `JmlCatchSymbols` (contracts, clauses, JML fields/represents/accessible declarations) and `KeyCatchSymbols` (function declarations, predicates, schema variables, taclets).
  * [Added] Server/launcher: custom `Launcher` construction (executor service, message validation, new `--trace [-|file]`, `tcpNoDelay` + `keepAlive`), semantic tokens for `**/*.{jml,java}` and `**/*.key`, expanded docs (`doc.md`, new `sol.md`), `eglot.el`.
  * [Added] Tests: `VariableDeclarationErrorPositionTest`, `CodeActionsUnitTest`, `JmlCatchSymbolsTest`, `KeyCatchSymbolsTest`, `CodeActionCollectorTest`, `ElementQuantifierCodeActionTest`, `JmlClauseKeywordTest`; LSP suite grows 17 → 53 tests (instruction coverage 39.6% → 61.6%) (`2a6964969`).
  * [Fixed] `AddNameToClauseOrContract` no longer crashes the whole `textDocument/codeAction` request for unsupported declarations (only claims nodes `createEdit`/`hasName` support); `CodeActionCollector` guards `isCallableForNode`/`createCodeAction` so a failing action degrades to "no action" instead of aborting the request (`AddQuantification`'s unresolved-symbol path included).
  * [Fixed] `AddBehaviorKeyword` emits a valid VS Code snippet choice and drops the empty `NONE` keyword from the choices (`4060e3764`).
  * [Fixed] Unimplemented actions no longer advertised: `WellDefinednessCheck` stops offering its quick-fix, `AddStubs` stops registering the code lens; `VerifyAgainstParent` cache populated so the offered command reports.

* Area `tools/lint`
  * [Changed] tools/lint: `AllowedJmlClauses` and `PurityValidator` moved to `io.github.jmltoolkit.lint.rules` (old `com.github.jmlparser.lint.rules` names remain accepted as `disabledRules`/`jmlproject.json` aliases, while code imports must migrate; the old service descriptor is gone), `checkNameClashes`/`checkMissingNames` are retained as deprecated no-ops for source compatibility, `AssignableLocsetValidator` scopes ghost-locset environments to enclosing types/callables and preceding declarations in source order, loop-invariant information-flow clauses are covered, and `JML-DUP-*` findings carry artifact URI/category through `LintProblemMeta.create` (feature branch `fix/tools-review-lint`, pre-merge commit `760ebaacd`).
  * [Fixed] tools/lint: reporter message arguments are formatted with `String.format(Locale.ROOT, ...)`, fresh ghost locals are no longer flagged, assignable checks accept `\nothing`/`\everything` and receiver/field/array frames without aborting, valid `assignable_free`/`determines`/`decreasing_redundantly` clauses are accepted, ghost `set` statements and `signals` purity checks work, metadata/SARIF output is schema-valid with surfaced internal failures and null-safe sorting, and the remaining rules (config flags, result context, signals `Throwable` handling, nullity coverage, duplicate-name signatures/scopes, visibility statements/interface members, locset domain/evaluator, floating-point formula comparisons) were corrected (feature branch `fix/tools-review-lint`, pre-merge commits `dbdbe4dd0`..`0d43b3b51`).
  * [Fixed] tools/lint: a single `signals_only` clause no longer warns, visibility checking covers prefix references in access chains, long-literal comparison is exact and `x == x` is not assumed true for floating-point names, and `AllowedJmlClauses` checks constructor and nested contracts (`5c5726974`, PR #190).
  * [Added] tools/lint: JML `signals` clauses accept union exception types (`signals (A | B e) ...`) end-to-end; the lint rule resolves every union member against `java.lang.Exception` and no longer aborts on a detached `java.lang.Exception` node (`7587ff1ab`, PR #111).
  * [Added] Lint: rule registration re-enabled and seven new JML lint rules added — `AssignableLocsetValidator`, `DefaultNullityValidator`, `ExceptionVarCheck`, `JmlDuplicateNamesValidator`, `SignalsExceptionTypeCheck`, `SpecVisibilityValidator`, `TrivialFormulaValidator` — plus KSP-based export of rule documentation via the new `tools/build-helpers` processor module (`50560208f`, PR #68); the rules are exposed through the LSP. Fixes the missing KSP provider service file (the `build-*` ignore pattern hid `build-helpers`), rule initialization before use, and `DefaultNullityValidator` reading its config before initialization.

* Area `tools/smt`
  * [Fixed] tools/smt: SMT-LIB parsing, query scoping/declarations, arithmetic casts/promotions, array initializers, `instanceof`/unsupported-expression handling, and solver process lifecycle/timeouts/diagnostics were corrected, and negative numerals now use standard `(- n)` syntax (feature branch `fix/tools-review`, pre-merge `2231a1809`).
  * [Added] tools/smt: `SmtType.Uninterpreted`, a `declare-sort` sort whose theory is given by axioms (used by the VCG's sequence model) (feature branch `feat/vcg-ghost-seq`, pre-merge `f82e2771f`, PR #194)
  * [Fixed] tools/smt: integer `/` and `%` on mathematical integers (UNBOUNDED mode) truncate toward zero like Java instead of using SMT-LIB's Euclidean `div`/`mod` (feature branch `fix/vcg-soundness-review`, pre-merge `2b90f001d`, PR #192).
  * [Fixed] tools/smt: `\exists` is encoded with `exists` instead of `forall`, Java integer literals are emitted as decimal SMT-LIB values, and string literals are escaped for SMT-LIB (`5c5726974`, PR #190).

* Area `tools/wd`
  * [Fixed] tools/wd: expression well-definedness covers all expression nodes, binds quantified values, checks dereference/index/non-null obligations and `\old`/`\fresh` arity, and the facade returns a three-state result with solver diagnostics instead of collapsing errors into a boolean (`e6f322eaa`, feature branch `fix/tools-review-wd`).
  * [Fixed] tools/wd: quantified well-definedness binds all declared variables and separates filters from the body, and method-call well-definedness includes receiver scope checks (`5c5726974`, PR #190).

* Area `tools/stat`
  * [Fixed] tools/stat: expression complexity, `SPEC_LINES` ownership and parser-doc independence, model-method rows, XML attributes and class-level statistics, eager typed statistic keys, and TEXT/JSON/CSV escaping/locale/state handling were corrected so statistics are crash-free and reconcile across outputs (feature branch `fix/tools-review-stat`, commits `cb3fccce0`, `e4145a559`, `3f41b7fa4`, `ac593db6a`, `7b699c721`, pre-merge).
  * [Changed] tools/stat: XML output recurses into refining blocks, so the contract and enclosed statements appear under the `jml-refining` element instead of being omitted (feature branch `feat/refining-blocks`, commit `3857398ab`, PR #138).
  * [Added] `tools/stat`: new AST-only specification metrics — `SPEC_LINES`, `SPEC_NODES`, `SPEC_COMPLEXITY`, top-level requires/ensures disjuncts, quantifier depth/alternations/rebindings/polarity flips, and model-method usages/unused models; `jmltk stat` now also supports `-t json`/`-t csv` and a working `--column` filter (`932c913`, feature branch `weigl/stat-spec-metrics`).

* Area `tools/jml2java`
  * [Added] tools/jml2java: the contract-embedding translation from JJBMC (PR #65) is now part of the module — `CreateMethodContracts`, `EmbeddContracts`, `Jml2JavaContractFacade` with `TranslationMode`, havoc/nondet and `CProver` emission, quantifier splitting/normalisation, and the `CProver.java` stub — with the three-expression upper-bound bug fixed (feature branch `feat/jml2java-jjbmc-translation`, pre-merge `f8b50a5b7`)
  * [Fixed] tools/jml2java: JML expression translation preserves enclosing operators, scopes generated identifiers per translation, reports unsupported quantifiers and malformed bounds with token ranges, keeps short-circuit evaluation order, and derives accumulator types, filters, ranges and `\let` initializers from the AST (feature branch `fix/tools-review-jml2java`, pre-merge `6e5554ffd`).
  * [Fixed] tools/jml2java: classic quantifier upper bounds, loop-variable increments and `\forall` result handling are correct, and `\exists` uses dedicated existential loops instead of negated forall (`5c5726974`, PR #190).

* Area `tools/jmlstub`
  * [Fixed] tools/jmlstub: `.java` stubs strip method, constructor and initializer bodies while preserving parsed JML contracts, and honor `jmlKeys`, `preserveContracts` and `throwUnsupportedForStubs` while dropping the unimplemented `addGeneratedAnnotation` option (feature branch `fix/tools-review`, commit `9146af4fe`).
  * [Fixed] tools/jmlstub: `JmlStubCombiner` merges duplicate types additively, unions imports and retains contracts from later declarations instead of cloning only the last unit, and drops its unused config parameter (feature branch `fix/tools-review`, commit `813a04afd`).
  * [Fixed] tools/jmlstub: JRE and class stubs declare type variables, emit canonical nested/array/generic/annotation types and varargs, produce compilable throwing bodies with isolated Javassist pools, and report missing JRE classes clearly (feature branch `fix/tools-review`, commits `edb7e1be2`, `77ac58bc9`).
  * [Fixed] tools/jmlstub: `matchesPattern` treats `**` as zero or more package segments and escapes literal backslashes, while golden tests write output to temp directories instead of tracked resources (feature branch `fix/tools-review`, commit `1d3a5d1f0`).
  * [Fixed] tools/jmlstub: generated stub contracts use `assignable \everything;` instead of `accessible true;`, with updated JRE stub goldens (`5c5726974`, PR #190).

* Area `tools/prettyprinting`
  * [Fixed] tools/prettyprinting: `renderAll` preserves trailing blank lines/whitespace and CRLF separators, snippet formatting keeps comments and honors explicit snippet kinds and `$COMPACT_CLASS` declarations, key-tagged and multiline JML comments are recognized and re-indented, and highlighting/lexing fixes label classification, backslash keywords, dot-float literals and multi-character operators (feature branch `fix/tools-review-prettyprinting`, pre-merge `556269a4b`, `625248a7b`, `9a49b3130`, `9887fb21c`).
  * [Changed] tools/prettyprinting: CLI rejects invalid option combinations, non-positive widths and unsafe style names, the no-op `--minted` flag is removed, `renderAll` emits one `\usemintedstyle`, minted text spans use Pygments escaping, `LatexRenderer.preamble` requires raw mode, and the stray `mlpp.FeatureExtractor`/`:tools:utils` dependency is removed with shared google-java-format exports (feature branch `fix/tools-review-prettyprinting`, pre-merge `9887fb21c`, `ca7199b0c`).
  * [Added] `tools/prettyprinting`: new `jmltk-pp` CLI (also `jmltk pp`, `jmltk format`) that pretty-prints Java/JML from files or stdin and highlights it for terminals (256-color ANSI), HTML (Pygments class names), and LaTeX (minted `\PYG` body or semantic `\jml` macros); snippets are auto-detected and JML comments are highlighted (`f4365af91`, feature branch `weigl/prettyprint-cli`, PR #101).

* Area `docs`
  * [Added] docs: Emacs + Eglot screenshot capture script and five captured LSP screenshots (editor, hover, diagnostics, code actions, document symbols) for the language server (`scripts/lsp-screenshots.sh`, `doc/design/lsp-screenshots/`, PR #188).
  * [Added] docs: JML algebraic data types design and implementation plan (`doc/design/datatypes.md`, `doc/design/datatypes-impl.md`) and a user-facing docs page (feature branch `weigl/jml-datatypes`, `44bc5b33e`, `690b7ffdb`, PR #123).
  * [Added] Design & implementation plan: `doc/design/lemmata-impl.md` (`96d4bd0b6`, Phase 0).
  * [Changed] docs: define changelog editing rules in `CONTRIBUTING.md` and `AGENTS.md` — one single-line bullet per change, nested under the `* Area ...` sub-list of the module it touches, never reordering existing bullets — so concurrent pull requests resolve changelog conflicts by keeping both bullets (`56593f27f`, PR #117).

* Area `build`
  * [Changed] build: bump `version` to `1.3.0-SNAPSHOT` and `upstreamBase` to `3.29.0` for the JavaParser 3.29.0 merge (`54d6ab17e`, PR #217).
  * [Changed] build: the Ubuntu test job's hang guard is raised from 20 to 25 minutes (the job now needs ~17-20 minutes: VCG tests 12-15 min plus the remaining modules ~6 min, and #195 was cancelled at the former bound during the shell scripts), and the remaining Z3-backed test classes (`SoundnessReviewFixesTest`, `QuickHeapEngineFixesTest`, `AdtMatchAndAxiomsTest`, `SolverTest`, `VerifyMethodProgressTest`, `WDVisitorExprTest`) run under JUnit's preemptive `ThreadMode.SEPARATE_THREAD` timeout and the shared per-instance solver budget (feature branch `fix/vcg-suite-timeouts`, pre-merge `e146542d7`).
  * [Changed] build: the CI Maven Central mirror now also covers `pluginManagement` in the root and `build-logic` settings and the `build-logic` build script — the path that answered 429 while resolving the Kotlin plugin classpath for Gradle 9.9.4 — keeping the Plugin Portal and Central as fallbacks (`16ff31750`, PR #186).
  * [Changed] build: on CI (`CI` environment variable set) dependencies resolve from Google's Maven Central mirror first, with `mavenCentral()` kept as the fallback, and Gradle retries transient repository failures (HTTP 429/5xx, connection resets) six times with a 2 s initial backoff, so Maven Central rate limiting of the shared GitHub runner egress IPs no longer fails a job; local builds and published artifacts keep resolving from Maven Central only (`5c5631063`, PR #183).
  * [Fixed] build: pin the patched transitive releases behind the open Dependabot alerts — freemarker 2.3.35, plexus-utils 4.0.3, commons-io 2.16.1, commons-lang3 3.18.0 and guava 33.8.0-jre for the test classpath (JBehave 5.2.0, Google Truth), jackson-core/jackson-databind 2.22.3 on the root and build-logic plugin classpaths (Dokka 2.3.0), and commons-lang3 3.18.0 for `:tools:cli`/`:tools:lsp` runtime through scala-isabelle (feature branch `fix/dependabot-alerts`, commit `d5d763a85`, PR #136).
  * [Fixed] build: report/Dokka aggregation iterates the root subprojects and registers only modules with a build script, so container projects (`:tools`, `:support`) and non-Dokka module READMEs no longer break `:aggregateCoverageReport`, `:aggregateTestReport` or `:dokkaGeneratePublicationHtml` (feature branch `fix/support-aggregation`, PR #119).
  * [Changed] CI: the test matrix runs on macOS and Windows again (`7605d114d`, PR #18). The Windows combination had been disabled in PR #102 after its jobs hung in the Gradle test step and the cache-save post steps failed; the cause was repository cache pressure, not VCG/SMT: the repository held 40 Actions cache entries totalling about 10.4 GiB, above GitHub's 10 GiB limit, so cache saves raced and were evicted. The VCG/SMT tests pass on Windows, and after clearing all caches the previously failing job completed in 15 minutes on a cold cache. Windows is re-enabled (feature branch `ci/re-enable-windows-tests`, commit `1948b08d3`). Pushes to `releases/*` branches run the test and formatting checks (`87f7d1329`, PR #96).
  * [Fixed] Build: `:dokkaGeneratePublicationHtml` failed with `Unexpected classifier: "#"`, breaking the Weekly Builds job since the `tools/vcg` module was merged. Dokka treats every module's `README.md` as module documentation and splits it at any `#` followed by `Module` or `Package`, so the vcg README's `## Module layout` heading was parsed as a second module-doc fragment. The README now starts with Dokka's required `# Module vcg` header and the section is named `## Source layout` (feature branch `fix/dokka-vcg-module-docs`, commit `81f34fcfe`).

## 1.0.2 — 2026-12-06

Maintenance release on the `1.0.x` line; the fixes below are backports of the `main` changes recorded under `Unreleased — 1.2.1-SNAPSHOT`.

* Area `core`
  * [Fixed] core: JML documentation comments inside enum bodies are parsed instead of reaching the modifier-only grammar, so method contracts in enums and invariants before, between or after the constants parse; docs before an enum constant are kept as `JmlDocDeclaration` members (`java.jj`, `Issues` tests; backport `ef4eda510`, PR #134).

* Area `symbol-solver`
  * [Fixed] symbol-solver: simple names of fields and methods resolve to the actual members of a type (JLS 8.2, 8.3, 8.4.8) — `private` members are no longer inherited, package-private members are inherited only when the whole inheritance chain is in the declaring type's package, and a declared field hides same-named supertype fields even when it is private (backport `a04b5d077`, PR #131).
  * [Fixed] symbol-solver: qualified `this` expressions (`TypeName.this`) resolve `TypeName` among the lexically enclosing class declarations (JLS 15.8.4) instead of the innermost enclosing class, and field access on a qualified `this` resolves in the named enclosing class (backport `f5acb180b`, PR #128).
  * [Fixed] symbol-solver: overload resolution for arguments of primitive array type treats `int[]` as assignable only to `int[]` (JLS 5.2), so `java.util.Arrays.copyOf(int[], int)` is no longer ambiguous; variadic calls check every grouped argument against the component type and pass a single array argument as the array (backport `322df47d6`, PR #127).

## 1.0.1 — 2026-12-06

<!-- Editing rules: see CONTRIBUTING.md -> "Changelog entries". -->

Generic KeY meta-construct statement (feature branch `feat/generic-keymeta-construct`): one
function-call-style production `#name(arg1, …, argN)` replaces the 23 name-specific
`KeyMetaConstructStatement()` alternatives, the construct name is lexed as `SVIDENTIFIER`
instead of a dedicated token, and `KeyMetaConstruct` stores its arguments in a single ordered
child list. Breaking API and grammar change; carried on the 1.0.x release line
(`1.0.0` → `1.0.1-SNAPSHOT`). This is a deliberate exception to the bump rules above (a breaking change
shipped as a patch on the maintenance line); the same change is also on `main` for `1.2.0-SNAPSHOT`.

Mainline squash: `a2e5e4b23` (PR #95). On `releases/JMLtk-v1.0.1` the feature commit is `e11972fe6` and the
version is set to `1.0.1` in `c25a757e1`; the release is tagged `JMLtk-1.0.1`.

* Area `core`
  * [Breaking] `KeyMetaConstruct`: `getChild()` (`Node`) + `getSchemas()` (`NodeList<Node>`) are replaced by a single ordered `getChildren()` (`NodeList<Node>`). Parser constructor is now `KeyMetaConstruct(TokenRange, String kind, NodeList<Node> children)` with varargs helpers `(TokenRange, String | JavaToken, Node...)`; fluent accessors `kind()` / `children()`.
  * [Breaking] Grammar: the 23 dedicated `#name` statement tokens are deleted. Construct names are lexed as `SVIDENTIFIER` and disambiguated in `Statement()` by a pure semantic lookahead over the reserved-name set (`GeneratedJavaParserBase.isKeyMetaConstructName`), which is now configurable per parser configuration (see the `[Added]` bullets below). A statement-level `#name(…)` with a *non-reserved* name is parsed as a plain expression statement, exactly as before; a bare `#ident` without `(` remains a statement placeholder.
  * [Breaking] Construct names containing hyphens are renamed to camelCase, so every `#name` is a valid Java identifier: `#switch-to-if` → `#switchToIf`, `#do-break` → `#doBreak`, `#enhancedfor-elim` → `#enhancedforElim`, `#evaluate-arguments` → `#evaluateArguments`, `#expand-method-body` → `#expandMethodBody`, `#for-to-while` → `#forToWhile`, `#method-call` → `#methodCall`, `#static-initialisation` → `#staticInitialisation`, `#array-post-declaration` → `#arrayPostDeclaration`, `#resolve-multiple-var-decl` → `#resolveMultipleVarDecl`, `#init-array-creation-transient` → `#initArrayCreationTransient`, `#init-array-assignments` → `#initArrayAssignments`, `#init-array-creation` → `#initArrayCreation`, `#unwind-loop-bounded` → `#unwindLoopBounded`, `#unwind-loop` → `#unwindLoop`, `#special-constructor-call` → `#specialConstructorCall`, `#post-work` → `#postWork`, `#constructor-call` → `#constructorCall`. The `schemajava.txt` test corpus is updated accordingly.
  * [Breaking] The expression-position constructs `#static-evaluate` / `#create-object` / `#length-reference` are renamed to `#staticEvaluate` / `#createObject` / `#lengthReference`, and the `#isstatic` token with its `IsStaticMC()` production is removed. `#create-object` and `#length-reference` are adopted as `#createObject` and `#lengthReference` for use in KeY schemas. None of the four is given any special case in the grammar: `#staticEvaluate(…)`, `#createObject(…)`, `#lengthReference(…)` and `#isstatic(…)` parse as plain `MethodCallExpr` calls in both expression and statement position (like any non-reserved `#name(…)`). The `KeyMetaConstructExpression` AST node — whose only parser producer was `#isstatic` — is removed, along with `Expression.asKeyMetaConstructExpression()` and its visitor/metamodel/pretty-printer entries.
  * [Breaking] `ObservableProperty`: `SCHEMAS` is replaced by `CHILDREN`.
  * [Changed] The trailing `;` of a meta-construct statement is uniformly optional (previously mandatory for most constructs and absent for `#forToWhile`/`#switchToIf`). The pretty printer does not print a `;`, keeping the canonical no-semicolon form for the loop/if transformers.
  * [Changed] Arguments may be a schema variable (bare `#ident` → `KeyExpressionSV`), a nested construct call (`#mn(#elist)`), an assignment, a labeled statement (`#lb0: break #lb1;`), or a control statement (`for`/`while`/`do`/`if`/`switch`/`try`/`synchronized`/`assert`/`break`/`continue`/ `return`/`throw`).
  * [Changed] Out of scope (unchanged): `KeyMetaConstructType` (`#typeof`) keeps its dedicated token, as do the `#set` / `#commit` / `#finish` / `#abort` / `#catchAll` statement tokens.
  * [Added] `ParserConfiguration`: the reserved names of the generic `#name(…)` meta-construct statements are now configurable — `setKeyMetaConstructNames(Set<String>)` / `getKeyMetaConstructNames()`, with the previous 23-name table moved to the public constant `ParserConfiguration.DEFAULT_KEY_META_CONSTRUCT_NAMES` (the default). Semantics are full replacement: names outside the configured set fall back to ordinary expression statements, and an empty set disables meta-construct parsing. The configured set is pushed into the parser on every parse, like the other configuration values.
  * [Added] `KeyMetaConstructArg()` grammar production; the now-unused `VariableSV()`/`JumpLabelSV()` productions are removed.
  * [Added] `KeyMetaConstructTest` (javaparser-key-testing): round-trip tests — parse → print → re-parse preserves the ordered arguments; mixed argument shapes; labeled-statement arguments; the no-semicolon forms `#forToWhile`/`#switchToIf`; and non-reserved `#name(…)` staying an expression statement. Configured-name tests: full replacement (a custom name becomes a meta-construct while a standard one falls back), an empty set (expression statement with `;`, parse failure without), and a custom construct round-trip. The `#isstatic(…)` fallback test (two-argument statement form, one-argument expression form, round-trip) covers the removed `#isstatic` production.
  * [Added] Fallback tests for the renamed expression-position constructs: `#createObject(…)`, `#lengthReference(…)` and `#staticEvaluate(…)` parse as `MethodCallExpr` and round-trip.

* Area `docs`
  * [Changed] The jmltoolkit.github.io documentation of the meta-construct names must be updated to the new camelCase identifiers and the generic `#name(…)` syntax.

---

## Combined releases (JML + KeY, this repository)

### Version 3.28.2-J8.0-K13.6  (2026-10-25, prepared)

Second combined release. Completes the K13.6 feature level on this lineage: the KeY fork published K13.6 on
2026-07-20 (`c26f62ea3`, tagged `KEY-JAVAPARSER-3.28.0-K13.6`), but that fix never crossed back into the JML
fork's release line — this release cherry-picks it. The pre-merge prepare commit is `0b2a7a359` "prepare
release 3.28.2-J8.0-K13.6" and the cherry-pick is `183af569e` (patch-identical to `c26f62ea3`); neither is
reachable from `main`. The published commit is `0e5e605fb` on `main` / `33b8f38a2` at tag `JMLtk-v1.0.0`.

* Area `core`
  * [Fixed] The other three K13.6 fixes from the KeY fork were already present in `3.28.2-J8.0-K13.5`: weak `JavaParserFacade` cache (`febe5a8a9`), call-context threading through `solveMethodAsUsage` (`f6b2260d4`), and the missing `ConcreteSyntaxModel` classes (`a8bb0355b`).

* Area `symbol-solver`
  * [Fixed] Method resolution for overloaded methods with array-typed arguments when the basetype is a primitive integral type — cherry-picked from the KeY fork (`c26f62ea3`; the pre-merge cherry-pick `183af569e` has the same patch): during the recursive descend of an array type the primitive check now uses `equals` instead of `isAssignableBy`.

### Version 3.28.2-J8.0-K13.5  (2026-10-25)

First combined release, and the first release built with Gradle instead of Maven. Base
JavaParser is 3.28.2. Release commits: `82b6d7869`/`b66825037` "prepare release" (pre-merge forks; not
reachable from `main`).

* Area `core`
  * [Added] JML contracts on `LambdaExpression` (PR #60, `82b57d207`)
  * [Added] Contracts on `CompactConstructorDeclaration` (PR #59, `9bfabd52e`)
  * [Added] KeY integration updates — "changes for KeY" (PR #54, `cbb924bbd`): grammar/`JavaToken` handling for KeY ghost syntax, `GhostTest`
  * [Added] `JmlQuantifiedExpr` now uses `VariableDeclarator` (PR #48, `418503588`); `JmlLabeledClause` renamed (PR #49, `caadb91ac`)
  * [Fixed] Grammar: precise error positions for malformed variable declarations (PRs #71/#72, squashed as `6782cb6fc`; the original PR commit `3da7c7825` is not reachable from `main`)

* Area `symbol-solver`
  * [Fixed] Method resolution for overloaded methods with array-typed arguments when the basetype is a primitive integral type (`7883cd9d0`)

* Area `tools/lsp`
  * [Added] LSP distribution revived (PR #55, `0a68a74e2`)

* Area `tools/stat`
  * [Added] `Stat` tool (PR #36, `f3cb5f207`)

* Area `tools/jmlstub`
  * [Added] JRE stub generation restored — "Stubby is back" (PR #35, `5106df9a3`)

* Area `build`
  * [Added] Test suite re-activated (PR #21, `570aec9d9`)
  * [Changed] Build migrated to Gradle; Maven build files removed (`d13918922`, `a384db3bc`); Spotless/Checkstyle alignment (`e0ee2bab4`, `1fb8c8376`); default branch `master` → `main` (`b5eb7957b`)
  * [Changed] CodeQL workflow added; SonarQube removed (`a4f72415e`, `3913e89c2`)
  * [Changed] Upstream JavaParser 3.28.1 and 3.28.2 merged (includes phase-2 poly-expression inference for method/constructor references, multi-pattern case-label rules, OSGi support)
  * [Fixed] CodeQL findings: unused imports, statements with no effect, unclosed files (`14327cd25`, `5194c58f1`, `a3c1c9d5f`, `7795d099d`)

---

## KeY releases (wadoon/key-javaparser)

### Version 3.28.0-K13.6  (2026-07-20)

Tagged `KEY-JAVAPARSER-3.28.0-K13.6`. Release commit: `056533f92` "release 3.28.0-K13.6".

* Area `core`
  * [Fixed] `StackOverflowError`: thread the call context through `solveMethodAsUsage` (`f6b2260d4`)
  * [Fixed] Memory leak: `JavaParserFacade` cache now holds its values weakly (`febe5a8a9`)
  * [Fixed] Missing `ConcreteSyntaxModel` classes (`a8bb0355b`)

* Area `symbol-solver`
  * [Fixed] Method resolution for overloaded methods with array-typed arguments when the basetype is a primitive integral type (`c26f62ea3`)

### Version 3.28.0-K13.5  (2026-07-04)

Release commit: `7ecfed818` "the version 3.28.0-K13.5".

* Area `symbol-solver`
  * [Fixed] Method-frame resolution (`c863d4768`)

### Version 3.28.0-K13.4  (2026-03-05)

Release commit: `dd2ad4fba` "Fix protected visibility rules and version bump".

* Area `symbol-solver`
  * [Fixed] Protected-visibility rules in the symbol resolver

### Version 3.28.0-K13.3  (2026-03-05)

`b5a850cbf` "Fix internal types test and bump version" — internal-types handling.

### Version 3.28.0-K13.2  (2026-03-05)

`0d48924ca` "inner classes can see anything" — inner classes can resolve members of their enclosing scopes.

### Version 3.28.0-K13.1  (2026-03-04)

`6a841a2e3` "Bump to 13.1" — minor release after K13.0.

### Version 3.28.0-K13.0  (2026-03-04)

* Area `core`
  * [Added] `KeyMarkerStatement` AST node (`e92599acb`)

### Version 3.28.0-K12.10  (2026-03-04)

* Area `symbol-solver`
  * [Changed] Method resolution now considers the call context (`71f74fb40` + bump `566636ea1`)

### Version 3.28.0-K12.9  (2026-03-04)

`4fbdf1492` "K12.9" — minor release.

### Version 3.28.0-K12.8  (2026-03-04)

`08c4721bc` "K12.8" — minor release.

### Version 3.28.0-K12.7  (2026-03-04)

`3ad29b010` "set version to K12.7" — minor release.

### Version 3.28.0-K12.5  (2026-03-03)

Release commit: `4564ffe65` "set version to K12.5". Covers the K11.2 → K12.5 iterations.

* Area `core`
  * [Added] JML commentary handling in the parser (`a944396b3`)
  * [Added] JMLDoc support for KeY AST nodes — "K12.2 now with JMLDoc" (`6a260468d`)
  * [Added] Setters and pretty printing for the JML/KeY nodes (`e8da511eb`); missing meta classes (`12a358398`)
  * [Fixed] Resolution inside `KeyCatchBranch` now respects its parameters (`de35187e1`)
  * [Fixed] Error in `JmlDocsStatements` (`d5b953858`)

* Area `symbol-solver`
  * [Fixed] `AssignableToPrimitive` interface (`7ac76ac42`, K11.2)

### Version 3.28.0-K11.1  (2026-03-02)

Tagged `K11.1`. Release commit: `e09ddd7b0` "AssignableToPrimitive interface". This entry also covers the
development iterations since K7, which the fork versioned as K8…K11-pre and K10.1:

* Area `core`
  * [Added] `ArrayLengthValueDeclaration` opened up (K10, `bd3e650ac`)
  * [Added] Non-`Optional` getters using nullable (JSpecify) annotations (K11-pre, `6125dfb99`); JSpecify annotations on setters and return values (K10.1, `bcce6b70c`)
  * [Added] Catch-clause groundwork — "catch is required" (`3ee9eba0f`, K8 iteration)
  * [Fixed] `KeyCatchClauseSV` (K9, `d325b863d`)
  * [Fixed] Static `JavaParser` disabled in the tooling path (`c2507bfdd`)
  * [Changed] Grammar rule rename (`aaba2f83f`)
  * [Added] New annotation to avoid lexical-preserving-printer errors caused by dynamic method resolution (`3004dfd69`)

* Area `symbol-solver`
  * [Added] `AssignableToPrimitive` interface (`e09ddd7b0`)

* Area `build`
  * [Changed] Base rebased from 3.26.3 via 3.27.0/3.27.1 to 3.28.0 (upstream merges `71dcd5c56`, `55348354e`, `6dbb2be00`)

### Version 3.26.3-K7  (2024-12-23)

"Fix test cases, release complete" (`ca6d9dc97`, `86115cb03`). Base JavaParser 3.26.3; the fork tracked upstream
3.25.4 → 3.25.8 → 3.26.2 → 3.26.3 in this cycle and prepared the KeY catch-clause support released in the
following iterations.

* Area `build`
  * [Changed] Upstream JavaParser 3.25.4 → 3.26.3 tracked (`67dcf3c50`, `afaffe24e`, `c37b0d5b0`, …); base rebased to 3.25.8 (`d38558571`) and finally 3.26.3 (`874efbc1f`, `24dd80a0a`)

### Version 3.25.3-K6  (2023-06-29)

"New release" (`dd2a13d15`).

* Area `core`
  * [Changed] Ghost-modifier pretty printing (`424e7e5b6`)

### Version 3.25.3-K5  (2023-06-23)

Tagged `v3.25.3-K5`. Release commit: `d0eb777bc` "relese K5: KeY as class types".

* Area `core`
  * [Added] "KeY as class types": new `LogicalType` AST node and `LogicalTypes` utility, grammar updates (`d0eb777bc`)
  * [Added] `javaparser-key-testing` module
  * [Fixed] Pretty-printer holes for the KeY constructs — issues #2/#3/#4 (`89724d7f0`, `c8223e169`, `e65ab3f05`)
  * [Fixed] `setTransactionType` in constructor (issue #5, `c92594cd1`)

### Version 3.25.2-K3  (2023-04-17)

Tagged `k3`. Release commit: `af7303951` "version K3".

* Area `core`
  * [Changed] Java 17 sealed/non-sealed classes support (`25b12b3ed`)
  * [Changed] Empty `BlockStmt` without range no longer errors (`9f925d5a7`)

(Previous iteration K2, `3.25.2-K2-SNAPSHOT`/tag `k2`, added method-frame name resolution — `490278748`.)

### Version 3.24.1-K1  (2022-03-04)

Tagged `k1`. Release commit: `211d31f46` "set non-snapshot" (merge of the `weigl/keyadditions` branch,
`027c37505`). Initial KeY fork release.

* Area `core`
  * [Added] KeY syntax / proof parser (`9810b8ded`, `f8ecacf87`) — the basis of `\by` proof scripts
  * [Added] KeY's modifiers and implicit identifiers (`b650a92fe`); `KEYIDENTIFIER` changed to the `$<id>` token rule (`e945cc169`)
  * [Added] `Key`-prefixed AST classes (`KeyTypeSV` et al.; KeY-prefix classes renamed to a `Key` prefix, `2c07a5c50`; `KeyTypeSV` attribute renamed `name` → `text`, `7e8783227`)

---

## JML releases (this repository, before the KeY merge)

### Version 3.26.2-b7  (2025-01-23)

"Release 3.26.2-b7" (`54a11df57`).

* Area `core`
  * [Added] Generation of annotated getters without `Optional` (`870b5ce70`)
  * [Added] Javadoc-error-ignorance fix and token-types test fix (`ccdd9901a`, `a6decfba8`)
  * [Fixed] Regression in the printer (`82e3e91b2`)

### Version 3.26.2-b6  (2024-11-15)

"Set version to 3.26.2-b6-SNAPSHOT" (`b89f51c48`) after merging upstream 3.26.2 — "fix merge errors" (`cb46f5b57`).

### Version 3.25.10-b6  (2024-05-23)

* Area `core`
  * [Fixed] Missing JML delimiters in pretty printing (`72507343c`)

### Version 3.25.10-b3  (2024-05-04)

* Area `core`
  * [Changed] Clean-up of deprecated JML AST classes (`5a1852c82`)
  * [Changed] Renaming of AST nodes (`bfaa6b1c2`)

* Area `docs`
  * [Changed] Docs moved to the GitHub wiki (`4ea8d929f`)

### Version 3.25.10-b2  (2024-05-03)

* Area `core`
  * [Added] `JmlClauseIfClause` and `JmlCallableClause` (`f2ef7f2f0`)
  * [Added] JML clauses in `TypeCastingGenerator` (`0f20de0d6`); contract lists in methods/constructors are mandatory (`ba3385f58`); meta-model regeneration (`30ce07988`)

---

## Version history (all distinct J/K version states in the git history)

| Version state | Date | Commit / tag | Fork |
|---|---|---|---|
| `3.24.1-K1-SNAPSHOT` | 2022-03-04 | `49afba28d` | KeY |
| `3.24.1-K1` | 2022-03-04 | `211d31f46`, tag `k1` | KeY |
| `3.24.1-K2-SNAPSHOT` | 2022-03-04 | `2ea2789e0` | KeY |
| `3.25.2-K2-SNAPSHOT` | 2023-04-15 | `e5d29e4a7`, tag `k2` | KeY |
| `3.25.2-K3-SNAPSHOT` | 2023-04-17 | `af7303951`, tag `k3` | KeY |
| `3.25.2-K4-SNAPSHOT` | 2023-05-24 | `575a36ac1` | KeY |
| `3.25.3-K4-SNAPSHOT` | 2023-05-24 | `185b6a8a5`, tag `v3.25.3-K3` | KeY |
| `3.25.3-K5-SNAPSHOT` | 2023-05-24 | `bd8db3116` | KeY |
| `3.25.3-K5` | 2023-06-23 | `d0eb777bc`, tag `v3.25.3-K5` | KeY |
| `3.25.3-K6-SNAPSHOT` | 2023-06-23 | `14997a791` | KeY |
| `3.25.3-K7-SNAPSHOT` | 2023-06-29 | `dd2a13d15` (release of K6) | KeY |
| `3.25.8-K7-SNAPSHOT` | 2024-02-03 | `d38558571` | KeY |
| `3.26.2-K7-SNAPSHOT` | 2024-12-09/21 | `4739d5750`, `874efbc1f` | KeY |
| `3.26.3-K7-SNAPSHOT` | 2024-12-21/23 | `24dd80a0a`, `ca6d9dc97` (release of K7) | KeY |
| `3.26.3-K8-SNAPSHOT` | 2024-12-26 | `3ee9eba0f` | KeY |
| `3.26.3-K9-SNAPSHOT` | 2025-01-03 | `d325b863d` | KeY |
| `3.26.3-K10-SNAPSHOT` | 2025-01-08/11 | `bd3e650ac`, `6125dfb99` (K11-pre) | KeY |
| `3.27.0-K10-SNAPSHOT` | 2025-06-19 | `63f374098` | KeY |
| `3.28.0-K10-SNAPSHOT` | 2026-02-01/02 | `6dbb2be00`, `86a694b8d` | KeY |
| `3.28.0-K10.1-SNAPSHOT` | 2026-02-02 | `2d516a68e` | KeY |
| `3.28.0-J7.0-K10.1-SNAPSHOT` | 2026-02-03 | `a096d093f` (first combined) | JML (jmltk) |
| `3.28.0-J8.0-K10.1-SNAPSHOT` | 2026-02-03 | `02012f2ca` | JML (jmltk) |
| `3.28.0-K11.1-SNAPSHOT` | 2026-03-02 | `e09ddd7b0`, tag `K11.1` | KeY |
| `3.28.0-K12.0/12.2/12.3-SNAPSHOT` | 2026-03-03 | `a944396b3`, `6a260468d`, `de35187e1` | KeY |
| `3.28.0-K12.5` | 2026-03-03 | `4564ffe65` | KeY |
| `3.28.0-K12.7` | 2026-03-04 | `3ad29b010` | KeY |
| `3.28.0-K12.8` | 2026-03-04 | `08c4721bc` | KeY |
| `3.28.0-K12.9` | 2026-03-04 | `4fbdf1492` | KeY |
| `3.28.0-K12.10` | 2026-03-04 | `566636ea1` | KeY |
| `3.28.0-K13.0` | 2026-03-04 | `e92599acb` | KeY |
| `3.28.0-K13.1` | 2026-03-04 | `6a841a2e3` | KeY |
| `3.28.0-K13.2` | 2026-03-05 | `0d48924ca` | KeY |
| `3.28.0-K13.3` | 2026-03-05 | `b5a850cbf` | KeY |
| `3.28.0-K13.4` | 2026-03-05 | `dd2ad4fba` | KeY |
| `3.28.0-J8.0-K13.4` | 2026-03-07 | `de600d8e9` | JML (jmltk) |
| `3.28.1-J8.0-K13.4` | 2026-05-10 | `1d5f30f1b` | JML (jmltk) |
| `3.28.1-J8.0-K13.6-SNAPSHOT` | 2026-07-04 | `085061d4a` | JML (jmltk) |
| `3.28.0-K13.5` | 2026-07-04 | `7ecfed818` | KeY |
| `3.28.1-J8.0-K13.5-SNAPSHOT` | 2026-07-06 | `a8238e94a` | JML (jmltk) |
| `3.28.2-J8.0-K13.5-SNAPSHOT` | 2026-07-06 | `acf8dc398` | JML (jmltk) |
| `3.28.0-K13.6` | 2026-07-20 | `056533f92`, tag `KEY-JAVAPARSER-3.28.0-K13.6` | KeY |
| `3.28.0-K13.7-SNAPSHOT` | 2026-07-20 | `0336c93d6` | KeY |
| `3.28.2-J8.0-K13.5` | 2026-10-25 | `82b6d7869` (release) | JML (jmltk) |
| `3.28.2-J8.0-K13.6` | 2026-10-25 | `0b2a7a359` (prepare release) | JML (jmltk) |
| `1.0.0` (= `3.28.2-J8.0-K13.6`) | 2026-10-25 | `0e5e605fb` (prepare and release, `main`); tag `JMLtk-v1.0.0` → `33b8f38a2` (same tree) | JML (jmltk) |
| `1.1.0-SNAPSHOT` | 2026-10-25 | `df1e08542` (starting version) | JML (jmltk) |
| `1.2.0-SNAPSHOT` | 2026-11-01/07 | `a36ea22be`, `37d5a8db4` | JML (jmltk) |
| `1.0.1-SNAPSHOT` | 2026-11-08 | `3d5260a47` | JML (jmltk, `releases/JMLtk-v1.0.1`) |
| `1.0.1` | 2026-11-14 | `c25a757e1` (set version); tag `JMLtk-1.0.1` → `47fabcefb` | JML (jmltk, `releases/JMLtk-v1.0.1`) |
| `1.0.2` | 2026-12-06 | `91d569139` (set version, tag `JMLtk-1.0.2`) | JML (jmltk, `releases/JMLtk-v1.0.2`) |

`222cd3086` briefly reset the working version on `main` to `1.1.0-SNAPSHOT` on 2026-11-02; the following
`weigl/lemmata` merge (`37d5a8db4`) restored `1.2.0-SNAPSHOT`. The `1.0.1` maintenance branch is cut from
`1.0.0` and does not contain the `1.2.0-SNAPSHOT` changes.

JML `-b` iterations: `3.25.10-b2` (`f2ef7f2f0`, 2024-05-03), `3.25.10-b3` (`6cca21e71`, 2024-05-04),
`3.25.10-b6` (`72507343c`, 2024-05-23), `3.26.2-b6` (`b89f51c48`, 2024-11-15), `3.26.2-b7`
(`54a11df57`, 2025-01-23), then `3.27.0-b7-SNAPSHOT` / `3.27.1-b7-SNAPSHOT` until the KeY merge
(`71dcd5c56`, 2025-06-19 / `55348354e`, 2025-12-31).
