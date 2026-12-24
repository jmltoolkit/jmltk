/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lint

import com.github.javaparser.Position
import com.github.javaparser.ast.Node
import io.github.jmltoolkit.lint.rules.SpecVisibilityValidator
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import se.bjurr.violations.lib.model.generated.sarif.*
import java.util.Locale
import java.util.ServiceLoader
import java.util.function.Consumer
import kotlin.Exception
import kotlin.comparisons.nullsLast

/**
 * Runs all registered JML lint rules over AST nodes and converts findings to
 * [LintProblem]s or SARIF.
 *
 * Example:
 * ```kotlin
 * val facade = JmlLintingFacade(JmlLintingConfig())
 * val problems = facade.lint(listOf(compilationUnit))
 * val sarif = facade.asSarif(problems, "file:///Example.java")
 * ```
 *
 * @author Alexander Weigl
 * @version 1 (12/29/21)
 */
class JmlLintingFacade @JvmOverloads constructor(
    private val config: JmlLintingConfig,
    customLinters: List<LintRule>? = null,
) {
    val linters: List<LintRule> = customLinters ?: getLinter(config)

    fun lint(reporter: LintProblemReporter, nodes: Collection<Node>) {
        for (linter in linters) {
            try {
                linter.init(reporter, config)
            } catch (e: Exception) {
                reportInternalError(reporter, linter, null, e)
                continue
            }
            for (node in nodes) {
                try {
                    linter.accept(node)
                } catch (e: Exception) {
                    reportInternalError(reporter, linter, node, e)
                }
            }
        }
    }

    fun lint(nodes: Collection<Node>): Collection<LintProblem> {
        val problems: ArrayList<LintProblem> = ArrayList<LintProblem>(1024)
        val collector: Consumer<LintProblem> = Consumer<LintProblem> { e: LintProblem -> problems.add(e) }
        lint(LintProblemReporter(collector), nodes)
        problems.sortWith(
            compareBy<LintProblem, Position?>(nullsLast()) {
                it.location?.toRange()?.orElse(null)?.begin
            }
        )
        return problems
    }

    /**
     * Converts [problems] to a SARIF 2.1.0 log. [artifactUri] is used for locations
     * whose finding does not carry its own source URI.
     */
    fun asSarif(problems: Collection<LintProblem>, artifactUri: String? = null): SarifSchema {
        val results = problems.map { toSarifResult(it, artifactUri) }
        val runs: List<Run> = listOf(Run().withTool(sarifTool(problems)).withResults(results))
        return SarifSchema()
            .withVersion("2.1.0")
            .withRuns(runs)
    }

    private fun sarifTool(problems: Collection<LintProblem>): Tool {
        val problemRuleIds = problems.map { effectiveRuleId(it) }.distinct().sorted()
        val ruleIds = if (problemRuleIds.isEmpty()) {
            linters.map { it.javaClass.name }.distinct().sorted()
        } else {
            problemRuleIds
        }
        val descriptors = ruleIds.map { ReportingDescriptor().withId(it).withName(it) }.toSet()
        return Tool().withDriver(
            ToolComponent().withVersion(VERSION).withName(NAME)
                .withShortDescription(MultiformatMessageString().withText("Linting for the Java Modeling Language"))
                .withRules(descriptors)
                .withContents(emptySet())
        )
    }

    private fun toSarifResult(it: LintProblem, fallbackUri: String?): Result {
        val result = Result()
            .withRuleId(effectiveRuleId(it))
            .withKind("fail")
            .withLevel(sarifLevel(it.level))
            .withMessage(Message().withText(it.message))
        val range = it.location?.toRange()?.orElse(null) ?: return result
        val uri = it.artifactUri ?: fallbackUri ?: ""
        val region = Region()
            .withStartLine(range.begin.line)
            .withStartColumn(range.begin.column)
            .withEndLine(range.end.line)
            .withEndColumn(range.end.column + 1)
        val physical = PhysicalLocation()
            .withArtifactLocation(ArtifactLocation().withUri(uri))
            .withRegion(region)
        return result.withLocations(listOf(Location().withPhysicalLocation(physical)))
    }

    private fun effectiveRuleId(problem: LintProblem): String =
        problem.ruleId.ifBlank { problem.category?.takeIf { it.isNotBlank() } ?: "JML-lint" }

    private fun sarifLevel(level: String): String = when (level.uppercase(Locale.ROOT)) {
        LintRule.ERROR -> "error"
        LintRule.WARN -> "warning"
        LintRule.HINT -> "note"
        "INFO" -> "note"
        else -> "none"
    }

    private fun reportInternalError(
        reporter: LintProblemReporter,
        linter: LintRule,
        node: Node?,
        e: Exception,
    ) {
        LOGGER.error("Error in linter: {}", linter.javaClass.name, e)
        val message = "Internal error in linter ${linter.javaClass.name}: " +
            (e.message ?: e.javaClass.simpleName)
        reporter.report(
            LintProblem(
                LintRule.ERROR,
                message,
                node?.tokenRange?.orElse(null),
                e,
                "internal",
                linter.javaClass.name,
                node?.let { artifactUriOf(it) },
            )
        )
    }

    companion object {
        private val LOGGER: Logger = LoggerFactory.getLogger(JmlLintingFacade::class.java)
        private val VERSION: String = JmlLintingFacade::class.java.getPackage().implementationVersion ?: "n/a"
        private const val NAME = "JML-lint"

        private fun getLinter(config: JmlLintingConfig): List<LintRule> {
            val loader: ServiceLoader<LintRule> = ServiceLoader.load(LintRule::class.java)
            val validators: MutableList<LintRule> = ArrayList<LintRule>(64)
            for (lintRule in loader) {
                if (config.isDisabled(lintRule)) continue
                if (!config.checkSpecVisibility && lintRule is SpecVisibilityValidator) continue
                validators.add(lintRule)
            }
            return validators
        }
    }
}
