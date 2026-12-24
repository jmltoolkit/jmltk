# Tools Modules Review Findings (Spec)

Scope: code review of every Gradle module under `tools/` in the JMLtk repository (2026-12-22).
`tools/examples` is a single example source file and is out of scope. Each module has its own
implementation plan under `doc/design/tools-review/<module>-impl.md`; plans reference the finding IDs
below.

## Cross-cutting constraints

- JDK 21 via Gradle toolchain; always use `./gradlew`.
- Kotlin style: spotless (ktlint), checkstyle for Java; KDoc on public APIs with a syntax example.
- Tests: JUnit 5 (Jupiter); AssertJ/Truth available. Prefer `var`.
- No hand edits to generated sources; run `./scripts/run-generators.sh` only if grammar/AST changes.
- User-visible changes need a changelog bullet in `doc/jmltk-changelog.md` (one nested bullet per change,
  single physical line, under the touching module's area sub-list in `Unreleased`).
- Every task ends green on the module's tests, `spotlessCheck`, and one commit.
- Shared defects to coordinate across plans:
  - Default `ParserConfiguration.jmlKeys` starts as `[[]]`; append-on-default duplicates every contract
    pass (`CLI-H1`, `WEB-H2`).
  - Detached/cloned AST nodes break JavaParser symbol resolution (`VCG-H4`, `J2J-M6`, `RDX-L3`,
    `UT-H2`).
  - `GenericVisitorAdapter` returns first non-null child or null; direct extension silently drops
    subexpressions (`WD-H1`, `J2J-H1`, `STAT-H1`).
  - Tests that pass by assumption, substring match, disabled fixture, or swallowed solver errors hide
    real defects (all plans).
  - `api`/`implementation` and duplicate-JavaParser dependency hygiene (`LSP-M7`, `SMT-L6`, `VCG` build,
    `PP-L15`).

## Module findings

### build-helpers
- BH-M1 read but unused `output` KSP option (`SpecialDocsProcessorProvider.kt:16-17`).
- BH-M2 placeholder `specialInterface` default silently disables the processor (`:15`).
- BH-M3 nullable `containingFile!!` and incorrect per-class `aggregating = true` (`:38,50`).
- BH-M4 only top-level declarations scanned for rule docs (`:27-30`).
- BH-M5 empty collision catch and no KSP multi-round guard (`:41,47-58`).
- BH-M6 `standard-kotlin` drags `jmlparser-core`/test bundles onto KSP processor classpath.
- BH-M7 zero tests for the processor.
- BH-L1 fragile `createNewFile(packageName = "META-INF/docs/")`.
- BH-L2 target interface excluded while abstract helper exported; BH-L3 noisy logging.

### cli
- CLI-H1 default `jmlKeys` not cleared → every JML contract parsed/attached twice; comma handling
  inconsistent between `vcg`/`stat`/shared helper; goldens encode duplicates.
- CLI-H2 `stubby` resolves packages as one segment, never creates parents, and never passes `--merge`.
- CLI-M1 `reportOnError` returns partial result before printing problems; diagnostics on stdout.
- CLI-M2 `stat` ignores `--disable-jml`; `verbose` and lint helper dead.
- CLI-M3 dead `StatMain` and duplicate legacy XML path ignores `--column`.
- CLI-M4 placeholder commands (`jml2java`, `lint`, `wd`, `xpath`) with copy-pasted wrong help.
- CLI-M5 `vcg` always exits 0 on parse errors / failing conditions; unexpected exceptions escape.
- CLI-M6 symbol-solver `JavaParserTypeSolver` roots wrong for directories/packages; no source-root option.
- CLI-M7 updater release date timezone/nanosecond ambiguity and configuration-time timestamp.
- CLI-M8 updater leaves stale versioned jars (Windows `lib\*` duplicate class risk).
- CLI-M9 updater falls back to source zipball and installs non-atomically.
- CLI-M10 updater.py non-executable, undocumented, untested.
- CLI-M11 thin unit tests; shell tester ignores exit codes; brittle goldens.
- CLI-L1 nondeterministic/symlink-following directory walk; CLI-L2 unvalidated numeric options;
  CLI-L3 dead classpath assignment/global template expand; CLI-L4 weak shell-test normalization;
  CLI-L5 docs/naming; CLI-L6 stdio probe undrained stderr.

### jml2java
- J2J-H1 `GenericVisitorAdapter` misuse drops unary/call/field/cast/conditional operators, returns null
  for multi-compare → NPE.
- J2J-H2 recursive translation creates fresh translator (counter resets) → duplicate locals/shadowing.
- J2J-H3 `translate(null)` NPE, unbounded/non-numeric/multi-variable quantifiers crash or use disabled
  `assert`; failures after partial block mutation.
- J2J-H4 multi-variable classic quantifiers silently ignore binders after the first.
- J2J-H5 unconditional hoisting breaks short-circuit/evaluation order.
- J2J-H6 `\sum`/`\product` accumulators always `int` (existing double-product test pins bug).
- J2J-H7 element-accumulate filters emitted as raw JML (`filtersOf` untranslated).
- J2J-M1 bound extraction wrong search scope/clause-shape assumptions.
- J2J-M2 range endpoint re-evaluated per iteration; parenthesized ranges misclassified.
- J2J-M3 incomplete symbol-dependent `\let`, disabled tests.
- J2J-M4 `containsJmlExpression` misses non-Expression intermediates; RANGE unhandled.
- J2J-M5 dead stub `embeddLoopInvariant`, no-op overrides, duplicated loop builders, weak counters.
- J2J-M6 AST nodes reused/reparented without consistent clone ownership.
- J2J-M7 brittle string-output tests, no assertions in `PatternTest`, disabled/wrong fixtures.
- J2J-L1 missing KDoc; L2 unused test dep/implicit API deps; L3 empty blocks/redundant clone.

### jmlstub
- JS-H1 source stubbing never strips method bodies.
- JS-H2 JML processing disabled; `preserveContracts` and other flags/keys unused; contract test vacuous.
- JS-H3 `JmlStubCombiner` does not merge (only clones last unit, empty loop).
- JS-H4 JRE stubs omit type parameters/generics, emit `$` nested names, unresolved array/import types.
- JS-H5 test creates temp file in system temp dir and attempts `delete()` on parent (`/tmp`); no
  assertions.
- JS-M6 glob `**` zero-segment/backslash handling wrong.
- JS-M7 shared static Javassist `ClassPool` leak/duplicate errors, no dependency path setup.
- JS-M8 duplicated/diverging generators (contracts/filtering/determinism/visibility).
- JS-M9 primitives/arrays/raw types built as `ClassOrInterfaceType`; generics lost.
- JS-M10 annotation conversion type/value bugs (null, char, arrays, Class, imports).
- JS-M11 golden tests write tracked `src/test/resources`, leak `Files.list` stream, brittle.
- JS-M12 unused config fields, unchecked `.first()`/`get()`/`Class.forName`/combined string.
- JS-M13 unused/duplicate `api` deps, Javassist leaked as `api`.
- JS-L14 stdout debug; L15 dead code; L16 missing KDoc; L17 minor test issues.

### lint
- LINT-H1 `message.format(args)` not spread → corrupted formatted messages.
- LINT-H2 `OverridingLocalNamesInGhost` resolves ghost locals to themselves → every local ghost flagged;
  unguarded resolution; KDoc mismatch.
- LINT-H3 `AssignableValidator` unguarded `resolve()` crashes on `\nothing`/`\everything`, aborts rule;
  missing `ThisExpr`/field/array/wildcard handling; dead domain.
- LINT-H4 `AllowedJmlClauses` omits `ASSIGNABLE_FREE`, `DECREASING_REDUNDANTLY`, inf-flow clauses;
  test pins false positive.
- LINT-H5 `PurityValidator` flags `//@ set` as impure, emits `"null"` reason, unguarded `resolve()`,
  misses signals clauses.
- LINT-M1 config flags (`checkSpecVisibility`, legacy) ignored.
- LINT-M2 `LintProblemMeta.create` swaps problem/rule IDs.
- LINT-M3 SARIF invalid kind/level, no locations, rule IDs mismatch, schema unpackaged.
- LINT-M4 facade sorting NPEs on null locations; rule failures swallowed/logged only.
- LINT-M5 `ResultVarCheck` resets return-type context before body; manual child visiting.
- LINT-M6 `SignalsExceptionTypeCheck` rejects `Throwable`/`Error` subtypes; ancestor call unguarded.
- LINT-M7 nullity rule coverage/duplicates/name-suffix matching/mutable state.
- LINT-M8 duplicate-names rule treats overloads as duplicates, misses constructors.
- LINT-M9 visibility rule false positive for implicit-public interface members, dead code, statement gaps.
- LINT-M10 `LocsetEvaluator` misses set expression AST nodes; domain join imprecision/toString.
- LINT-M11 `api(gson)` unused, SARIF model leaks implementation dep; LINT-M12 weak tests.
- LINT-L1 dead validators/constants; L2 stale service descriptor/legacy packages; L3 escaping;
  L4 `FormulaEvaluator`; L5 `LocsetDomain`; L6 docs.

### lsp
- LSP-H1 verification progress session race/stuck/leaks; capability unchecked; shutdown leaks handles.
- LSP-H2 LSP→JavaParser end-exclusive range off by one for non-empty selections.
- LSP-H3 multi-line semantic tokens invalid for KeY/JML block comments.
- LSP-H4 push parse diagnostics stale/unversioned/never cleared; report before cache write.
- LSP-M1 last `doc.md` keyword entry dropped; keys not reset.
- LSP-M2 parse-cache publication/locking races.
- LSP-M3 null/invalid ranges and lost lint severity; null location aborts lint.
- LSP-M4 declaration URI not encoded/platform-broken; link capability ignored.
- LSP-M5 snippets sent to clients without snippet support; double-space fix.
- LSP-M6 workspace-folder handling incomplete; `CreateKeyProjectFile` writes outside workspace.
- LSP-M7 KeY pulls duplicate JavaParser; `key.ui`/unused tool deps; hardcoded version override.
- LSP-M8 semanticTokens request crash robustness; `.jml` advertised but unsupported.
- LSP-M9 code actions emitted outside requested range.
- LSP-M10 brittle/print-only tests, watcher leaks, relative paths.
- LSP-M11 logging config conflict, silent no-mode invocation, TCP server leaks.
- LSP-M12 `Project.find` no root base case; `save` logs via wrong logger.
- LSP-L1 dead code/resources; L2 symbol naming/traversal; L3 ANTLR null assumptions; L4 literal
  semantic mapping; L5 quick-fix edges; L6 capabilities/stubs; L7 missing KDoc.

### prettyprinting
- PP-H1 `renderAll` strips all trailing newlines from every file.
- PP-M2 ordinary comments containing `@` misclassified as JML.
- PP-M3 multiline JML comments not reindented.
- PP-M4 label highlight misclassifies ternary/switch-case identifiers.
- PP-M5 bare `result`/`max`... highlighted as keywords while backslash names bypass keyword check.
- PP-M6 leading/trailing-dot float literals mis-lexed.
- PP-M7 reparse ignores requested snippet kind; post-format PLAIN fallback not warned.
- PP-M8 stray experimental `mlpp/FeatureExtractor.kt`, side effects, hidden `tools:utils` dep.
- PP-M9 minted TEXT spans escaped with raw-LaTeX escaping.
- PP-M10 duplicate `\usemintedstyle` for multiple inputs.
- PP-M11 CLI option no-ops (minted), unvalidated combinations/width, CSS read unconditionally.
- PP-M12 `System.console()` unreliable TTY check.
- PP-M13 coverage gaps.
- PP-L14 dead copied formatter code/Guava; L15 duplicated JJF exports/`tools:utils` dep; L16 missing
  KDoc; L17 JML prefix inconsistency; L18 LaTeX API/escaping; L19 incomplete operator table; L20 noisy
  warning/dead branch; L21 README inaccuracies; L22 fragile JJF bridge.

### redux
- RDX-H1 `LambdaReplacer` never attaches lambda body or `public`.
- RDX-H2 ignores target functional interface/primitive generic args/implicit parameter types/arity > 2.
- RDX-H3 `AddForeachCountVariable` self-replaces inside `findAndApply` → cyclic AST/infinite loop.
- RDX-H4 `\count` uninitialized and incremented before body.
- RDX-H5 `RecordClassBuilder` crashes on zero-component records.
- RDX-H6 record builder drops type parameters, interfaces, annotations.
- RDX-H7 duplicates explicit canonical constructors; copies compact constructors into class.
- RDX-H8 record builder does not traverse/replace records in parent AST.
- RDX-H9 `ReduxConfig.disable/enable` key format mismatches facade check.
- RDX-H10 no ServiceLoader providers; `LambdaReplacer` has no no-arg constructor.
- RDX-M1 no local capture/static-context handling in lambda replacer.
- RDX-M2 fragile return-type inference, swallows resolution errors.
- RDX-M3 invalid JML in generated equals contract/`id_means_equals` invariant.
- RDX-M4 `useInvariantFree` dead; always emits `invariant_free`.
- RDX-M5 generated class `extends java.lang.Record` rejected by `javac`.
- RDX-M6 constructor contracts not printed.
- RDX-M7 getter suppression matches any method with component name.
- RDX-M8 `addBodies` inconsistent / `toString` format.
- RDX-M9 no tests for foreach/config/facade; weak transformer tests; unused fixtures.
- RDX-L1 dead helpers/KDoc; L2 nullable list/mutable config set; L3 AST node reuse/cloning; L4 name
  generator collisions; L5 unused lsp dep/fixtures.

### smt
- SMT-H1 `SExprParser` misparses unary minus, int-sized numerals, bit-vector/decimal/symbol/string
  forms.
- SMT-H2 `ArrayInitializerExpr` asserts non-Boolean `store`, crashes on empty initializer.
- SMT-H3 `InstanceOfExpr` always returns `true`.
- SMT-H4 casts/double literals return null; method call hits `makeVar` TODO; dead contract code.
- SMT-H5 `SmtQuery.pop()` removes first equal frame, can underflow.
- SMT-H6 shift promotion fails for mixed int/long widths.
- SMT-H7 UNBOUNDED integer casts are no-ops; char `javaType` lost.
- SMT-M1 `realType()` emits `Int`; no `STRING` sort.
- SMT-M2 `makeIntVar` wrong sort/untyped symbol; aggregate quantifiers unconstrained.
- SMT-M3 unsynchronized `SmtType` BV cache + identity comparison.
- SMT-M4 fresh-name counters reset across calls on same query.
- SMT-M5 undeclared field/array-length function applications.
- SMT-M6 solver stderr never drained; writer failure can leave stdin open.
- SMT-M7 timeout/cancel indistinguishable from empty answer; raw answer accessor exceptions.
- SMT-M8 watchdog gets original `timeoutMillis` instead of default-resolved deadline.
- SMT-M9 `parse(Reader)` cannot be incremental; delimiter handling incomplete.
- SMT-M10 dead invalid/contradictory `preamble.smt2`.
- SMT-M11 null/this/super atoms untyped metadata.
- SMT-M12 unresolved name sort, conditional promotion, unary/shift edges, binder shadow.
- SMT-M13 duplicate translator architecture vs VCG.
- SMT-L1 EOF hack; L2 symbol quoting; L3 negative numeral syntax; L4 Z3 probe cache; L5 tests pass
  without assertions/disabled fixtures; L6 build/KDoc.

### stat
- STAT-H1 `StatVisitor`/`ExpressionComplexity` crashes on common expressions and miscomputes sums/costs.
- STAT-H2 model methods omitted from TEXT/JSON/CSV rows (class totals don't reconcile).
- STAT-H3 `SPEC_LINES` double-counts mixed-owner JML comments.
- STAT-M1 `SPEC_LINES` depends silently on `keepJmlDocs=true`; CU owner dropped.
- STAT-M2 XML emits `Optional[...]` behavior and unsafe `.get()` on storage/range.
- STAT-M3 `visit(FieldDeclaration)` skips field modifiers/traversal.
- STAT-M4 incomplete class-level JML stats (`represents`, `accessible`).
- STAT-M5 lazy global key registry/string lookup normalization/parameterized key init/thread safety.
- STAT-M6 `Statistics.plus` assumes zero default; weakly typed API; dead `DoubleSumKey`.
- STAT-M7 smoke-only/brittle tests, relative paths, debug output.
- STAT-L1 dead code/stubs; L2 polarity/depth bug; L3 XML traversal gaps; L4 output escaping/locale/state;
  L5 missing KDoc.

### utils
- UT-H1 `findAndApply` broken replacement/traversal contract, self-replacement cycle, root skip.
- UT-H2 `JMLUtils.unroll(JmlMultiCompareExpr)` calls `setParentNode` corrupting AST ownership.
- UT-H3 `JavaTemplate.replace` mutates live `childNodes` while iterating.
- UT-M4 `resolvedType2Type` deprecated constructor loses scope/generics; generic exception.
- UT-M5 destructive contract flattening drops parent metadata/stale refs.
- UT-M6 `createJointContract` stub inserts empty contract into caller AST.
- UT-M7 nullable `JavaTemplate`/`IdentifierSubstitution` APIs, aliased mutable map.
- UT-M8 `Pattern.match` compares `comment` property → comments break matches.
- UT-M9 `TestWithJavaParser` package-relative lookup fails, dead `parent`, shipped in main.
- UT-M10 brittle relative fixture paths and mismatch-skip hack in token test.
- UT-M11 very low coverage for shared utilities.
- UT-L12 mutable public `LineColumnIndex`, unsafe edges; L13 reverse/top-level-only
  `findAllJmlContainers`; L14 missing non-empty/operator validation/stale suppressions; L15 unused
  snakeyaml test dep; L16 test package/style.

### vcg
- VCG-H1 `assumeRequires` drops spec cases with empty `requires` → vacuous/unsound.
- VCG-H2 abstracted loop exits (`invariantLoop`) force flags/cond false, omit `RESULT`, drop in-loop
  returns/breaks.
- VCG-H3 `localKey` conflates locals/parameters with `this.field`.
- VCG-H4 Normalizer clones/reparses detached AST nodes defeating symbol resolution.
- VCG-H5 branch/catch local keys leak unguarded into following scope.
- VCG-H6 Java evaluation order reversed for stores/calls/compound assignments.
- VCG-H7 callee field frame entries and constructor initializer writes unchecked against caller frame.
- VCG-H8 negated pattern `while` assumes pattern after `break`.
- VCG-H9 pattern conditions/selectors re-evaluated multiple times.
- VCG-H10 `foreach` over field not captured; invalid dotted `NameExpr` keys.
- VCG-H11 `\sum` range parser strict/inclusive and swapped bound errors.
- VCG-H12 `unrollLoop` merge clobbers state on false entry guard; EXC path enters next iteration.
- VCG-H13 string literals raw undeclared/colliding SMT symbols and raw escaped text.
- VCG-H14 switch-expression arms eagerly exempt guard → unselected arms havoc/obligate.
- VCG-H15 datatypes declared before `U`/`T` sorts.
- VCG-H16 `calleeView` retains caller locals shadowing callee fields.
- VCG-M1 non-`this` array field stores silently dropped.
- VCG-M2 `fieldSelector` cache keyed only by field name.
- VCG-M3 `checkAssignable` skipped on no writes; `frameEntry` inconsistent with README.
- VCG-M4 runtime-check/variant zero wrong sort for wide operands.
- VCG-M5 loop modified-location analysis misses condition calls/aliases.
- VCG-M6 loop invariant premise omits entry guard.
- VCG-M7 refining-block validation misses constructor initializers/inlined callees.
- VCG-M8 `Normalizer` block origin overwrites child origins.
- VCG-M9 `InvariantFold` ignores cross-file ancestors/non-class declarations.
- VCG-M10 cache load stale entries/save non-atomic.
- VCG-M11 array index/dimension not promoted in BOUNDED.
- VCG-M12 conditional expression lacks numeric/FP promotion/null typing.
- VCG-M13 record pattern `instanceof` ignores components in expressions.
- VCG-M14 `callsIn` omits assignment receivers/switch selectors.
- VCG-M15 pattern rewrite cloning detaches calls.
- VCG-M16 `isStringLike` treats any `this`/StringBuilder as String.
- VCG-M17 quantifier binder type fallback/array binder sort.
- VCG-M18 model-method call arguments not converted.
- VCG-M19 reference cast elided with stale `javaType`; array cast ill-sorted.
- VCG-M20 `frameEntry` doesn't look through casts/normalize static keys.
- VCG-M21 datatype term lookup by name without arity/type validation.
- VCG-M22 call-site frame ignores default `\everything` in spec cases.
- VCG-M23 spec-expression calls use `guard=true, Mode.Real`.
- VCG-M24 FP count equality uses bitwise equality (documented limitation).
- VCG-M25 internal SMT names can collide with Java `$` identifiers.
- VCG-L: missing visitors NPE, README/KDoc drift, scratch test no assertions, test helpers swallow
  solver errors, negative tests accept UNKNOWN, coverage gaps, huge monolithic tests/goldens.

### wd
- WD-H1 `WDVisitorExpr` unhandled node types drop obligations / NPE; super overrides nullable.
- WD-H2 `ArrayCreationExpr` crashes without initializer; dimensions unvisited.
- WD-H3 quantifier body/filter values translated without binding variables; `bodyValue` always built.
- WD-H4 unresolved names `INT` vs bit-vector sorts → ill-sorted SMT for variable denominators.
- WD-H5 solver answer handling swallows errors/crashes/`unknown` = not well-defined.
- WD-H6 `\let` variable initializers ignored.
- WD-M7 `ClassExpr` always false.
- WD-M8 `SwitchExpr` ignores entries.
- WD-M9 missing receiver/index/non-null obligations; unsafe `\old`/`\fresh` arity.
- WD-M10 implication lowering mutates input AST.
- WD-M11 quantifier binder type mapping inconsistent/silently catches.
- WD-M12 element-domain null obligation missing.
- WD-M13 method calls in translated values need resolver/unhandled.
- WD-M14 `arg` dropped in helper calls.
- WD-M15 tests skipped without Z3, brittle string SMT assertions, duplicate CSV, default package.
- WD-M16 debug stdout.
- WD-L17 dead `WDVisitor`, dead branch, missing KDoc; L18 unused `api` symbol-solver dep; L19 hardcoded
  parser/solver config/string true comparison.

### web
- WEB-H1 unconditional `result.result.get()` crashes on parse failure.
- WEB-H2 appends to default `jmlKeys = [[]]` → duplicate passes.
- WEB-M1 `ESC`/`RAC` uppercase keys never match lowercase sanitizer.
- WEB-M2 Ktor 1.6.8 HTML builder mixed with Ktor 3.6.2; misspelled catalog alias.
- WEB-M3 binds all interfaces, synchronous unbounded parse/render.
- WEB-M4 form checkbox state lost.
- WEB-M5 permanently empty lint panel/commented dead code.
- WEB-M6 zero tests.
- WEB-L1 CodeMirror version mismatch/no SRI; L2 unused deps/application config; L3 default package/missing
  KDoc; L4 dead placeholders/assets; L5 inline `javascript:`/problem formatting.

### xpath
- XP-H1 `JPDocument.getNodeType()` returns `DOCUMENT_TYPE_NODE`.
- XP-H2 `JPAttr.getNodeType()` returns `0` instead of `ATTRIBUTE_NODE`.
- XP-H3 `XPathFacade.query` casts every result to `JPElement`, throws on root/attributes, prints only.
- XP-M1 `Element.hasAttributes()` always false.
- XP-M2 `NodeList`/`NamedNodeMap.item` throws out-of-range instead of null.
- XP-M3 inconsistent read-only mutation exceptions/DOMException codes.
- XP-M4 real vs pseudo attribute owner/parent metadata inconsistent.
- XP-M5 `PseudoAttributeHelper` exact-class match, nullable owner.
- XP-M6 `JPRootElement` multi-CU incomplete, empty-list crash.
- XP-M7 `getProperty` non-null type returns null.
- XP-M8 shallow tests.
- XP-L1 missing KDoc; L2 modifier string conversion/always-present; L3 null stringification/reflection;
  L4 DOM stub contract issues; L5 redundant build block/unused import.

## Additional findings from parallel review session (delta requirements)

- cli: negative `--loop-unroll` depth can make VCG vacuous (`VcgCommand.kt:54-56,177-184`); updater
  has credential redirect exposure and symlink write risks; missing-input must exit nonzero.
- examples: `tools/examples/ihm/VerifiedIdentityHashMap.java` fails `javac` with 53 errors (missing
  imports, inaccessible fields, serialization table, `+OPEN_JML` marker typo); out of Gradle build scope.
- jml2java: classic quantifiers discard residual range conjuncts and inclusive-bound overflow.
- jmlstub: `ClassStubGenerator` null bodies on constructors/concrete methods, varargs emitted as
  `transient`, generic variables emitted without declarations.
- lint: `FormulaEvaluator` FP literal comparisons can produce wrong truth values; duplicate detection
  ignores lexical scope.
- lsp: cancellation does not stop async work; CRC32 collisions can reuse stale ASTs; UTF-16 coordinate
  handling; initialize unexpectedly writes `jmlproject.json`; document contents logged to predictable
  temp files.
- prettyprinting: tagged forms such as `//+KEY@` misrecognized (semantic corruption); snippet formatting
  drops comments; `$COMPACT_CLASS` misclassified; `renderAll` alters trailing whitespace/CRLF.
- smt: solver process exit status ignored; raw/injectable atom API unsafe.
- stat: accessible/proof-script expressions and model-method usage for non-class types incomplete.
- utils: ancestor helper breaks bare-name LSP quantification (`findTopMostAncestorConsecutive` omitted
  self in consecutive range).
- vcg: negative array dimensions contradict unconditional nonnegative-length axiom causing vacuous
  proofs (`Vcg.kt:2843-2864`, `ExprTranslator.kt:1462-1467`; test `VcgSemanticsTest.kt:2557-2573`
  codifies wrong proof); inline/constructor exception paths; exceptional invariant checks; textual vs
  pre-state frame identity; contradictory datatype axioms; solver errors misaligned with VCs
  (`VcgResult.kt:108-136`).
