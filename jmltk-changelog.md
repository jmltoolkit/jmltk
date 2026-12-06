# JMLtk Release Notes

Human-readable highlights of each JMLtk release. The detailed, entry-per-change record — with commit hashes, PR numbers, the current `Unreleased` sections and the version-state history — is [`doc/jmltk-changelog.md`](doc/jmltk-changelog.md).

> This file is written only when a release is cut. Feature pull requests update `doc/jmltk-changelog.md`; see `CONTRIBUTING.md` → "Release notes".

## Combined releases (JML + KeY)

### 1.0.2 — 2026-12-06

Maintenance release on the `1.0.x` line with parser and symbol-resolution fixes.

- JML documentation comments inside enum bodies parse again, so method contracts in enums and invariants before, between or after the constants are accepted; docs before an enum constant are kept as declarations.
- Qualified `this` (`TypeName.this`) resolves the named lexically enclosing type instead of the innermost class, for the expression itself and for field/method access on it.
- Overload resolution for primitive array arguments is precise again: `int[]` no longer matches `long[]`/`double[]`, restoring `Arrays.copyOf(int[], int)`, and variadic calls check each argument against the component type.
- Simple field and method names resolve to the members actually inherited: `private` members are not inherited, package-private members only within the same package chain, and declared fields hide same-named supertype fields even when private.

### 1.0.1 — 2026-12-06

Maintenance release on the `1.0.x` line carrying the generic KeY meta-construct statement — a breaking grammar and AST change deliberately shipped as a patch on this line.

- KeY meta-construct statements collapse into one generic `#name(arg1, …, argN)` production instead of 23 name-specific ones; the reserved names are configurable via `ParserConfiguration#setKeyMetaConstructNames`.
- Construct arguments are a single ordered child list (`KeyMetaConstruct#getChildren()`), covering nested construct calls, assignments, labeled statements and control statements; the trailing `;` is optional.
- Hyphenated construct names are camelCased (`#switch-to-if` → `#switchToIf`); `#isstatic` and `KeyMetaConstructExpression` are removed, and `#staticEvaluate`/`#createObject`/`#lengthReference` are ordinary method-call syntax.
- `ObservableProperty.SCHEMAS` is replaced by `CHILDREN`, and a `#name(…)` with a non-reserved name remains an ordinary expression statement.

### 1.0.0 — 2026-10-25 (`3.28.2-J8.0-K13.6`)

First release under fork-local SemVer, with KeY K13.6 parity.

- JML contracts on lambda expressions and compact constructors, with declaration ranges that include the contract comments.
- KeY integration: ghost-syntax grammar and token handling, and the generic `#name(…)` meta-construct statements.
- Symbol resolution: method resolution for primitive array arguments, method-frame resolution, protected-visibility rules, and a parser-facade cache that no longer leaks memory.
- `jmltk stat` specification metrics, JRE stub generation and a revived language-server distribution.
- Build: Maven → Gradle, Spotless/Checkstyle, CodeQL in CI, default branch `master` → `main`.

### 3.28.2-J8.0-K13.5 — 2026-10-25

First combined JML + KeY release and the first Gradle build (base JavaParser 3.28.2).

- JML contracts on lambdas and compact constructors; quantified JML expressions use the common variable-declarator representation.
- KeY ghost-syntax integration in the grammar and token model.
- New `stat` tool, restored JRE stub generation, revived LSP distribution.
- Precise error positions for malformed variable declarations; method resolution for primitive array arguments.
- Build/CI: Gradle migration, Spotless and Checkstyle, CodeQL, `master` → `main`.

## KeY releases

### 3.28.0-K13.6 — 2026-07-20

- Fixes a `StackOverflowError` when resolving calls in nested contexts.
- Fixes a memory leak in the parser-facade cache.
- Restores missing concrete-syntax-model classes for all node types.
- Method resolution for overloaded methods with primitive array arguments.

### 3.28.0-K13.5 — 2026-07-04

- Method-frame resolution fix.

### 3.28.0-K13.4 — 2026-03-05

- Protected-visibility rules in the symbol resolver.

### 3.28.0-K13.3 — 2026-03-05

- Internal-types handling and test fix.

### 3.28.0-K13.2 — 2026-03-05

- Inner classes can resolve members of their enclosing scopes.

### 3.28.0-K13.1 — 2026-03-04

- Version bump; no user-visible changes.

### 3.28.0-K13.0 — 2026-03-04

- `KeyMarkerStatement` AST node.

### 3.28.0-K12.10 — 2026-03-04

- Method resolution considers the call context.

### 3.28.0-K12.9 — 2026-03-04

- Version bump; no user-visible changes.

### 3.28.0-K12.8 — 2026-03-04

- Version bump; no user-visible changes.

### 3.28.0-K12.7 — 2026-03-04

- Version bump; no user-visible changes.

### 3.28.0-K12.5 — 2026-03-03

- Parser handles JML comments; JMLDoc support for KeY nodes.
- Setters and pretty printing for the JML/KeY nodes.
- `KeyCatchBranch` resolution respects its parameters.

### 3.28.0-K11.1 — 2026-03-02

- `AssignableToPrimitive` interface and method-resolution fixes.
- JSpecify nullable annotations instead of `Optional` getters.
- Catch-clause groundwork ("catch is required"), grammar clean-up, base rebased to JavaParser 3.28.0.

### 3.26.3-K7 — 2024-12-23

- Upstream JavaParser 3.25.4 → 3.26.3 tracked; KeY catch-clause groundwork.

### 3.25.3-K6 — 2023-06-29

- Ghost-modifier pretty printing.

### 3.25.3-K5 — 2023-06-23

- "KeY as class types": `LogicalType` AST node and `LogicalTypes` utility.
- `javaparser-key-testing` module.
- Pretty-printer fixes for the KeY constructs.

### 3.25.2-K3 — 2023-04-17

- Java 17 sealed/non-sealed classes support.
- Empty `BlockStmt` without a range no longer errors.
- Previous iteration K2 (tag `k2`) added method-frame name resolution.

### 3.24.1-K1 — 2022-03-04

- Initial KeY fork release: KeY syntax/proof parser, KeY modifiers and `KEYIDENTIFIER`, `Key`-prefixed AST classes.

## JML releases (before the KeY merge)

### 3.26.2-b7 — 2025-01-23

- Annotated getters without `Optional`; Javadoc-error handling; printer regression fix.

### 3.26.2-b6 — 2024-11-15

- Upstream JavaParser 3.26.2 merged.

### 3.25.10-b6 — 2024-05-23

- Missing JML delimiters in pretty printing.

### 3.25.10-b3 — 2024-05-04

- Deprecated JML AST clean-up and node renames.
- Docs moved to the GitHub wiki.

### 3.25.10-b2 — 2024-05-03

- `JmlClauseIfClause` and `JmlCallableClause`.
- JML clauses in the type-casting generator; contract lists are mandatory.
