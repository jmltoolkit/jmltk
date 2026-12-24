# JML lint (`tools/lint`)

Static analysis rules for Java Modeling Language (JML) specifications. The module exposes a `ServiceLoader`-based rule API (`io.github.jmltoolkit.lint.LintRule`), a facade that runs all registered rules, and a SARIF 2.1.0 conversion for findings. All bundled rule classes live in `io.github.jmltoolkit.lint.rules`; the old `com.github.jmlparser.lint.rules` service descriptor was removed. See Migration below for the compatibility aliases.

## Usage

```kotlin
val facade = JmlLintingFacade(JmlLintingConfig(checkSpecVisibility = true))
val problems = facade.lint(listOf(compilationUnit))
val sarif = facade.asSarif(problems, "file:///Example.java")
```

`LintProblem` carries the severity (`ERROR`, `WARN`, `HINT`), rendered message, optional token range, optional cause, optional category, stable rule id and optional artifact URI. `LintProblemReporter` formats message arguments with `String.format(Locale.ROOT, message, *args)` at the single reporting point. Internal rule exceptions are returned as `ERROR` problems with category `internal` and the exception as `cause`, in addition to being logged.

## Configuration

`JmlLintingConfig` options:

| Option | Default | Meaning |
| --- | --- | --- |
| `topLevelNullity` | `DefaultNullity.NON_NULL` | Default nullity for top-level classes. |
| `checkJspecifyNullness` | `false` | Enable JSpecify `@NullMarked`, `@NonNullApi`, `@NonNullFields` and `@NullUnmarked` handling. |
| `checkSpecVisibility` | `true` | Enable `SpecVisibilityValidator`; set to `false` to disable it. |
| `disabledRules` | empty | Fully qualified `LintRule` class names to skip; legacy `com.github.jmlparser.lint.rules` names of moved rules are accepted as aliases. |

Legacy unused flags `checkNameClashes` and `checkMissingNames` are retained as deprecated no-ops for source compatibility; new code should omit them.

## Migration and breaking changes

`AllowedJmlClauses` and `PurityValidator` moved from `com.github.jmlparser.lint.rules` to `io.github.jmltoolkit.lint.rules`. Existing `disabledRules`/`jmlproject.json` entries naming `com.github.jmlparser.lint.rules.AllowedJmlClauses` or `com.github.jmlparser.lint.rules.PurityValidator` are still honored through compatibility aliases, but Kotlin/Java code importing the old package must update its imports. The stale `com.github.jmlparser.lint.rules` service descriptor was removed; rule discovery uses `META-INF/services/io.github.jmltoolkit.lint.LintRule`.

## Rules and diagnostics

| Rule | Diagnostics |
| --- | --- |
| `AllowedJmlClauses` | Warns on clauses misplaced in a contract context. |
| `AssignableLocsetValidator` | `JML-LOCSET-1` (HINT, provably empty frame), `JML-LOCSET-2` (WARN, vacuous `\everything` frame), `JML-LOCSET-3` (ERROR, contradictory frame). |
| `AssignableValidator` | Checks assignable store-ref expressions, frame literals (`\nothing`, `\strictly_nothing`, `\everything`), receiver/field/array forms and final/enum targets. |
| `ContextSensitiveForbiddenFunctionsValidator` | Warns on multiple `signals_only` clauses in one contract. |
| `DefaultNullityValidator` | `JML-NULLITY-1` (conflicting default nullity), `JML-NULLITY-2` (default nullity modifier on a member), `JML-NULLITY-3` (not inherited hint). Covers classes, enums, records, annotations, constructors and members with exact annotation-name matching. |
| `ExceptionVarCheck` | `JML-EXCEPTION-1` (ERROR, `\exception` outside `signals`), `JML-EXCEPTION-2` (WARN, `\exception` shadowed by an explicit signals identifier). |
| `JmlDuplicateNamesValidator` | `JML-DUP-1` (ERROR, JML member duplicates Java member; compares full parameter types), `JML-DUP-2` (ERROR, Java local duplicates a lexically visible ghost variable; covers methods and constructors). |
| `OverridingLocalNamesInGhost` | `JML-GHOST-1` (ERROR, ghost variable shadows a visible Java parameter or local; fresh ghost locals are accepted). |
| `PurityValidator` | Checks purity of clauses, invariants, `signals` clauses and JML statements; `set` statements check only the right-hand side and unresolved calls are conservatively reported. |
| `ResultVarCheck` | Reports `\result` outside postconditions and in methods/constructors without a return value, tracking return-type context across the whole method tree. |
| `SignalsExceptionTypeCheck` | `JML-SIGNALS-1` (ERROR, parameter is not a `Throwable` subtype), `JML-SIGNALS-2` (ERROR, unresolved exception type). |
| `SpecVisibilityValidator` | `JML-VISIBILITY-1` (ERROR, name used in a specification is less visible than the specification context; interface and annotation members are implicitly public; JML statements are checked). |
| `TrivialFormulaValidator` | `trivial-formula` (HINT, trivially true/vacuous formula; WARN, trivially false formula), including Java-accurate floating-point literal comparisons. |

The `locset` package provides the abstract domain (`AbsLoc`, emptiness/universality/shape) and evaluator for frame clauses. The rule documentation exporter (`tools/build-helpers`) generates `META-INF/docs/<qualified-rule-name>.md` from the KDoc of every concrete `LintRule`.

## Tests and verification

```bash
./gradlew :tools:lint:test :tools:lint:spotlessCheck
./gradlew :tools:lint:test --tests "*LintProblemReporterTest*"
```
