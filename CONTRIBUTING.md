# Contributing to JMLtk

## Getting started

Here is some information that's good to know when contributing to JMLtk:

- JMLtk is a fork of JavaParser that adds first-class support for the Java Modeling Language (JML). The parser,
  the AST and the symbol solver from JavaParser are extended with JML constructs, and the repository also contains a
  `tools` directory with command-line utilities (for example `cli`, `stat`, `lint`, `smt`, `prettyprinting`, and
  `lsp`).
    - The AST nodes live in `javaparser-core/src/main/java/com/github/javaparser/ast/`, with the JML-specific nodes in
      `com.github.javaparser.ast.jml` and its subpackages (`body`, `clauses`, `doc`, `expr`, `stmt`, `type`).
    - The grammar used to generate the parser lives in `javaparser-core/src/main/javacc/java.jj`.
    - The symbol solver lives in `javaparser-symbol-solver-core` and the code generators in
      `javaparser-core-metamodel-generator` and `javaparser-core-generators`.
- Be sure to check the [Coding Guidelines](#coding-guidelines) below. The corresponding formatting rules are in
  `dev-files/` and can be imported into your IDE as described there.
- If you start working on an issue, please say so with a comment in the issue.
- If you know how to fix a problem, please fix it and open a pull request instead of opening an issue.
- If you would like to add new nodes, or new fields to existing nodes, check out the
  [Guide to Adding New Nodes and Fields](#guide-to-adding-new-nodes-and-fields) below.

Thanks for helping!

## Contribution Workflow

Our development workflow is based on pull requests. 

### Remember:

- A pull request should include tests. You can either use BDD or JUnit.
- Every pull request will automatically be checked by GitHub Actions. Make sure the `Tests` and
  `Check codegen and formatting` workflows are green.
- Pull requests often stay open for at least a few days to give people a chance to review it.
- A pull request is merged when all comments on it have been resolved.
- If you create a pull request for an issue, mention the issue in the format #123 to make GitHub link it automatically.
- Before creating a commit (or at least before submitting a pull request), please reformat the project with the
  instructions given below to avoid any formatting-related issues during the review.

### Changelog entries

Every user-visible change gets one nested bullet in `doc/jmltk-changelog.md`, in the current `## Unreleased — <version>` section, under the sub-list of the module it touches:

```text
## Unreleased — 1.2.1-SNAPSHOT

* Area `core`
  * [Added] parser: … (`<hash>`, PR #<n>)
* Area `tools/vcg`
  * [Fixed] vcg: … (`<hash>`, PR #<n>)
```

1. Edit only the current `Unreleased` section. Released sections are frozen: do not edit them in a feature pull request; their area lists are the historical record.
2. Use the existing `* Area ...` sub-list of the module you changed; if the area is not present yet, add it at its canonical position. The canonical order is `core`, `symbol-solver`, `cli`, `support/bench`, `tools`, `tools/vcg`, `tools/lsp`, `tools/lint`, `tools/smt`, `tools/wd`, `tools/stat`, `tools/jml2java`, `tools/jmlstub`, `tools/prettyprinting`, `docs`, `build`. Never rename, duplicate or reorder areas, and omit areas without entries.
3. Bullet shape: `  * [<CATEGORY>] <area>: <one sentence> (<hash>, PR #<n>)`, nested with two spaces under the area. `<CATEGORY>` is `Added`, `Changed`, `Fixed`, `Removed`, `Deferred` or `Breaking`.
4. One bullet per logical change, on a single physical line. Do not hard-wrap: long lines are fine and keep a conflict to whole bullets.
5. Prepend new bullets at the top of the area sub-list (newest first) and keep the bullets of one pull request contiguous.
6. Never edit, delete, reflow or reorder existing `Unreleased` bullets in a feature pull request. Corrections are a separate changelog-only commit.
7. Do not share a lead-in line or a nested list across bullets: every bullet must be self-contained so it can be merged alone.
8. Tests, CI and internal refactors need no entry; features, bug fixes, behaviour changes, new tools and parser/AST changes do.

Every section in `doc/jmltk-changelog.md`, including the released versions, uses this area layout; release prose and the version-history table stay as prose. Only the current `Unreleased` section accepts new entries.

Because each area is a separate anchor, pull requests that touch different modules merge without a conflict. When two pull requests add to the same area, the conflict looks like this:

```text
<<<<<<< HEAD
  * [Changed] stat: … (`932c913`, PR #110)
=======
  * [Fixed] core: … (`7587ff1ab`, PR #111)
>>>>>>> your-branch
```

Resolve it by keeping both bullets, in PR-number order, and deleting the markers:

```text
  * [Changed] stat: … (`932c913`, PR #110)
  * [Fixed] core: … (`7587ff1ab`, PR #111)
```

After every merge or rebase of `main`, run `git diff origin/main -- doc/jmltk-changelog.md` and check that the `Unreleased` block has no duplicated bullets and no conflict markers; the CI checks do not inspect the changelog.

### Release notes (`jmltk-changelog.md`)

`jmltk-changelog.md` in the repository root is the short, human-readable release-note file. It is written **only when a release is cut**, never in a feature pull request:

1. Add one `### <version> — <date>` section for the release under the matching product-line `##` heading (`Combined releases`, `KeY releases`, `JML releases`), newest first within its group, using the version from `gradle.properties` (or the composite `3.28.x-J…-K…` for historical releases). Every released version gets exactly one section: do not group several versions in one section or table.
2. Condense, do not copy: one to three sentences and at most eight highlight bullets, in user-facing language. No commit hashes, PR numbers, condition counts or internal class names unless they are the user-visible feature.
3. `doc/jmltk-changelog.md` remains the source of truth: in the same release commit, rename its `Unreleased` section to the released version and add the date, keeping the area bullets untouched.
4. Do not rewrite released sections; a release pull request may only add the new section and fix typos.
5. The version, date and tag must agree with `gradle.properties`, the Git tag and the GitHub release.

Feature pull requests only touch `doc/jmltk-changelog.md`; a pull request whose only changelog change is in the root release notes is rejected.

### Note on formatting the project:

- If you are developing on a machine with bash installed, execute `./scripts/run-generators.sh`. This will re-run
  all of the code generators, reformat the whole project and then check that the resulting diff is empty. This
  ensures that:
    - All the code that needs to be generated has been generated correctly.
    - None of the changes you've added will be overwritten by code generation in the future.
    - All of your changes are correctly formatted (including changes made during code generation, for example
      whitespace changes).

  The script is equivalent to running the following commands by hand:

  ```
  ./gradlew :jmlparser-core-metamodel-generator:run
  ./gradlew :jmlparser-core-generators:run
  ./gradlew spotlessApply
  git diff --exit-code
  ```

  The PR check for style runs these generators and checks that the diff after doing so is empty, so if you've run
  this on your machine, then that check should not fail.

## Coding Guidelines

This project is formatted with Spotless using the palantir-java-format style, and it is enforced in CI by
`./gradlew spotlessCheck`. In addition to the automated checks, please follow the style rules below.

### Coding style

- palantir-java-format is used on Java, and ktlint on Kotlin code.
- follow `gradle spotlessApply`
  
### License headers for new files

Newly added files must contain the correct copyright and license header comment (this is enforced by Spotless, which
uses the header file `gradle/header`):

```
/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
```

## Guide to Adding New Nodes and Fields

This guide walks through all the places that need to change when adding a new AST node. It is long, but most steps
are small. The same process is used for JML nodes (in the `com.github.javaparser.ast.jml` packages) and for pure
JavaParser nodes.

1. Add the node outline

Add a skeleton for the new node in `javaparser-core/src/main/java/com/github/javaparser/ast/`, with stubs for the
inherited interface/abstract class methods that have to be implemented, along with a constructor annotated with
`@AllFieldsConstructor`. As the annotation suggests, this constructor should have parameters for all the fields of
the class.

There are some field annotations that affect code generation. In particular, `@DerivedProperty` and
`@OptionalProperty` could be useful.

2. Add the new class to the MetaModelGenerator

In
`javaparser-core-metamodel-generator/src/main/java/com/github/javaparser/generator/metamodel/MetaModelGenerator.java`,
there is an `ALL_NODE_CLASSES` list to which the new class must be added. Note that the new class must be added after
any parent classes (for example, `RecordPatternExpr` must be added after `PatternExpr` which, in turn, must be added
after `Expression`).

3. Run the core metamodel generator

```bash 
./scripts/run-generators.sh
```

This will most likely fail due to compilation errors caused by missing visit methods in the
`DefaultPrettyPrinterVisitor`.

4. Fix PrettyPrinting compilation errors

For this step, `visit` methods for the new node type need to be added to the `DefaultPrettyPrinterVisitor` in
`javaparser-core/src/main/java/com/github/javaparser/printer/`. These can either be the final implementations, or just
stubs to fix compilation errors for now.

5. Repeat with (3)

6. Add a placeholder for the new node in `ConcreteSyntaxModel.java`

This means adding a line like `concreteSyntaxModelByClass.put(NewNodeClassName.class, sequence())` in
`javaparser-core/src/main/java/com/github/javaparser/printer/ConcreteSyntaxModel.java`.

This step is technically optional, but without this a lot of unit tests for unrelated components will fail due to
concrete syntax model verification failing. Doing this step makes it easier to verify that smaller changes are
working as expected without having to implement the concrete syntax model for the new class first.

7. Add AST tests for the new node

Add some tests to `javaparser-core-testing/src/test/java/com/github/javaparser/ast/...` that describe what the AST for
the new node should look like. This will help verify that the grammar changes in the next step work, although at this
point these tests will still fail. There are many existing tests to look at for examples of how this is done.

8. Add parser support by adding rules to `java.jj`

The grammar in `javaparser-core/src/main/javacc/java.jj` is used to generate the `GeneratedJavaParser` class used for
all the parsing. It is necessary to do the above steps first since instantiating the new class would lead to
compilation errors if it does not exist yet. This guide won't go into detail about how the grammar productions work,
but looking at how rules for other classes are written is useful, along with reading the JavaCC (or parser-generator-cc)
documentation. In particular, understanding how `LOOKAHEAD` works can help avoid some sneaky bugs later. A `LOOKAHEAD`
is required whenever a choice point in the grammar is ambiguous, for example when two rules can both match the same
input.

Once all the rules are added, regenerate the parser with:

```
./gradlew :javaparser-core:compileJavacc
```

and verify that the command succeeded. In particular, look for `Warning: Choice conflict in ...` messages. This
suggests that a `LOOKAHEAD` is required to disambiguate the grammar. Note that the absence of such a message does not
mean that the lookaheads that are in place are correct. It is still possible for the parser to make an incorrect
decision at these decision points if a lookahead is wrong, but this won't display a warning.

Run the tests from step 9 (you can select them with `./gradlew test --tests "..."`) and, if they succeed, proceed to
the next step.

9. Add symbol solver tests and support for the new node

The details of this step depend a lot on the specific node type being added, so not much can be said here that's
generally useful. The best advice is to look at tests for similar nodes in `javaparser-symbol-solver-testing` and to
use those as a guide for what to test for the new node. Once tests are in place, finding out where changes are needed
in the symbol solver can take some work, but looking at what's done for other nodes could again be useful.

#### Step 12: Add PrettyPrinter support

Add some pretty printer tests to
`javaparser-core-testing/src/test/java/com/github/javaparser/printer/PrettyPrinterTest.java` and, if it wasn't done in
step 5, add the final implementation for the `DefaultPrettyPrinterVisitor`.

#### Step 13: Add concrete syntax model support and `LexicalPreservingPrinter` tests

Start by adding some `LexicalPreservingPrinter` tests to
`javaparser-core-testing/src/test/java/com/github/javaparser/printer/lexicalpreservation/transformations/ast/body/StatementTransformationsTest.java`
(or the most similar test class for the node type you are adding). There are many examples in those files of how to
implement this.

Then, go back to the stub added in step 8 and expand on it. The general structure should be similar to the grammar
added in `java.jj`, but for details see how this was implemented for similar nodes.

#### Step 14: Add validators with tests

Validator tests are in
`javaparser-core-testing/src/test/java/com/github/javaparser/ast/validator/JavaXValidatorTest.java`.

For adding the validators themselves, add a negative validator to
`javaparser-core/src/main/java/com/github/javaparser/ast/validator/language_level_validations/Java1_0Validator.java`
(that is, a validator that checks that the new node type is NOT being used) and then remove that condition in the
validator for the relevant Java version.

#### Step 15: Final checks before PR

As a last verification step, run `./gradlew test` again, along with `./gradlew checkstyleMain`. If both of these run
successfully, then the change is ready for review!
