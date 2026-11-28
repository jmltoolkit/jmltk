# JMLtk Release Notes

Human-readable highlights of each JMLtk release, newest first. The detailed, entry-per-change record — with
commit hashes, PR numbers, the current `Unreleased` sections and the version-state history — is
[`doc/jmltk-changelog.md`](doc/jmltk-changelog.md).

> This file is written only when a release is cut. Feature pull requests update `doc/jmltk-changelog.md`;
> see `CONTRIBUTING.md` → "Release notes".

## Combined releases (JML + KeY)

### 1.0.0 — 2026-10-25 (`3.28.2-J8.0-K13.6`)

First release under fork-local SemVer, with KeY K13.6 parity.

- JML contracts on lambda expressions and compact constructors, with declaration ranges that include the contract comments.
- KeY integration: ghost-syntax grammar and token handling, and the generic `#name(…)` meta-construct statements.
- Symbol resolution: method resolution for primitive array arguments, method-frame resolution, protected-visibility rules, and a weak `JavaParserFacade` cache that fixes the memory leak.
- `jmltk stat` specification metrics, JRE stub generation and a revived language-server distribution.
- Build: Maven → Gradle, Spotless/Checkstyle, CodeQL in CI, default branch `master` → `main`.

### 3.28.2-J8.0-K13.5 — 2026-10-25

First combined JML + KeY release and the first Gradle build (base JavaParser 3.28.2).

- JML contracts on lambdas and compact constructors; `JmlQuantifiedExpr` uses the common `VariableDeclarator`.
- KeY ghost-syntax integration in the grammar and token model.
- New `stat` tool, restored JRE stub generation, revived LSP distribution.
- Precise error positions for malformed variable declarations; method resolution for primitive array arguments.
- Build/CI: Gradle migration, Spotless and Checkstyle, CodeQL, `master` → `main`.

## KeY releases

### 3.28.0-K13.6 — 2026-07-20

- Fixes `StackOverflowError` by threading the call context through `solveMethodAsUsage`.
- `JavaParserFacade` cache holds its values weakly, fixing a memory leak.
- Restores missing `ConcreteSyntaxModel` classes.
- Method resolution for overloaded methods with primitive array arguments.

### 3.28.0-K13.5 — 2026-07-04

- Method-frame resolution fix.

### 3.28.0-K13.4 — 2026-03-05

- Protected-visibility rules in the symbol resolver.

### 3.28.0-K13.0–K13.3 — 2026-03-04/05

- K13.0: `KeyMarkerStatement` AST node.
- K13.2: inner classes can resolve members of their enclosing scopes.
- K13.3: internal-types handling and test fix.

### 3.28.0-K12.5–K12.10 — 2026-03-03/04

- K12.10: method resolution considers the call context.
- K12.5: parser handles JML comments; JMLDoc support for KeY nodes; setters and pretty printing for the JML/KeY nodes; `KeyCatchBranch` resolution respects its parameters.

### 3.28.0-K11.1 — 2026-03-02

- `AssignableToPrimitive` interface and method-resolution fixes.
- JSpecify nullable annotations instead of `Optional` getters.
- Catch-clause groundwork ("catch is required"), grammar clean-up, base rebased to JavaParser 3.28.0.

### Earlier KeY releases

| Version | Date | Highlights |
| ------- | ---- | ---------- |
| `3.26.3-K7` | 2024-12-23 | Upstream JavaParser 3.25.4 → 3.26.3 tracked; KeY catch-clause groundwork. |
| `3.25.3-K6` | 2023-06-29 | Ghost-modifier pretty printing. |
| `3.25.3-K5` | 2023-06-23 | "KeY as class types": `LogicalType` AST node; `javaparser-key-testing` module; pretty-printer fixes. |
| `3.25.2-K3` | 2023-04-17 | Java 17 sealed/non-sealed classes; empty `BlockStmt` without range accepted. (K2: method-frame name resolution.) |
| `3.24.1-K1` | 2022-03-04 | Initial KeY fork release: KeY syntax/proof parser, KeY modifiers and `KEYIDENTIFIER`, `Key`-prefixed AST classes. |

## JML releases (before the KeY merge)

| Version | Date | Highlights |
| ------- | ---- | ---------- |
| `3.26.2-b7` | 2025-01-23 | Annotated getters without `Optional`; Javadoc-error handling; printer regression fix. |
| `3.26.2-b6` | 2024-11-15 | Upstream JavaParser 3.26.2 merged. |
| `3.25.10-b6` | 2024-05-23 | Missing JML delimiters in pretty printing. |
| `3.25.10-b3` | 2024-05-04 | Deprecated JML AST clean-up and node renames; docs moved to the GitHub wiki. |
| `3.25.10-b2` | 2024-05-03 | `JmlClauseIfClause`/`JmlCallableClause`; JML clauses in the type-casting generator; mandatory contract lists. |
