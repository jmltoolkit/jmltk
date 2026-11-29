/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.stat

import com.github.javaparser.ast.CompilationUnit
import com.github.javaparser.ast.DataKey
import com.github.javaparser.ast.Modifier
import com.github.javaparser.ast.Node
import com.github.javaparser.ast.Modifier.DefaultKeyword.JML_GHOST
import com.github.javaparser.ast.body.ClassOrInterfaceDeclaration
import com.github.javaparser.ast.body.ConstructorDeclaration
import com.github.javaparser.ast.body.FieldDeclaration
import com.github.javaparser.ast.body.AnnotationDeclaration
import com.github.javaparser.ast.body.EnumDeclaration
import com.github.javaparser.ast.body.MethodDeclaration
import com.github.javaparser.ast.body.RecordDeclaration
import com.github.javaparser.ast.body.TypeDeclaration
import com.github.javaparser.ast.jml.body.JmlClassAccessibleDeclaration
import com.github.javaparser.ast.jml.body.JmlClassExprDeclaration
import com.github.javaparser.ast.jml.body.JmlLemmaDeclaration
import com.github.javaparser.ast.jml.body.JmlPredicateDeclaration
import com.github.javaparser.ast.jml.body.JmlMethodDeclaration
import com.github.javaparser.ast.jml.body.JmlRepresentsDeclaration
import com.github.javaparser.ast.jml.clauses.*
import com.github.javaparser.ast.jml.expr.JmlLetExpr
import com.github.javaparser.ast.jml.expr.JmlQuantifiedExpr
import com.github.javaparser.ast.jml.stmt.JmlExpressionStmt
import com.github.javaparser.ast.jml.proof.JmlProofArg
import com.github.javaparser.ast.jml.proof.JmlProofCmdStmt
import com.github.javaparser.ast.jml.proof.JmlProofObtainStmt
import com.github.javaparser.jml.JmlQuantifierDesugarer
import com.github.javaparser.ast.visitor.VoidVisitorAdapter

/** AST data key under which a node's own [Statistics] are stored, e.g. `node.getData(DATA_KEY_STATISTICS)`. */
val DATA_KEY_STATISTICS = object : DataKey<Statistics>() {}

/**
 * Computes specification statistics recursively for each node of interest and attaches a
 * [Statistics] object to the visited declarations via [DATA_KEY_STATISTICS]. For example:
 * ```
 * val stats = Statistics()
 * JmlStatisticsReporter().visit(compilationUnit, stats)
 * val totalMethods: Int = stats.summary()[StatisticKey.TOTAL_METHODS]
 * ```
 * Model-method wrappers (`JmlMethodDeclaration`) delegate their statistics to the inner
 * `MethodDeclaration`; [SpecLinesAnalyzer] reads JML comment tokens directly, so results do not
 * require `ParserConfiguration.keepJmlDocs=true`.
 *
 * @author Alexander Weigl
 * @version 1 (7/19/26)
 */
class JmlStatisticsReporter : VoidVisitorAdapter<Statistics>() {
    private var specLines: Map<Node, Int> = emptyMap()

    override fun visit(n: CompilationUnit, arg: Statistics) {
        val s = arg.subStat(n)
        specLines = SpecLinesAnalyzer.analyze(n)
        specLines[n]?.let { s[StatisticKey.SPEC_LINES] = it }
        super.visit(n, s)
    }

    override fun visit(n: ClassOrInterfaceDeclaration, arg: Statistics) {
        super.visit(n, prepareType(n, arg))
    }

    override fun visit(n: EnumDeclaration, arg: Statistics) {
        super.visit(n, prepareType(n, arg))
    }

    override fun visit(n: AnnotationDeclaration, arg: Statistics) {
        super.visit(n, prepareType(n, arg))
    }

    override fun visit(n: RecordDeclaration, arg: Statistics) {
        super.visit(n, prepareType(n, arg))
    }

    private fun prepareType(n: TypeDeclaration<*>, arg: Statistics): Statistics {
        val s = arg.subStat(n)
        s.inc(StatisticKey.TOTALCLASSES)
        specLines[n]?.let { s[StatisticKey.SPEC_LINES] = it }
        val usage = ModelMethodUsageAnalyzer.analyze(n)
        s[StatisticKey.MODEL_METHOD_USAGES] = usage.usages
        s[StatisticKey.UNUSED_MODEL_METHODS] = usage.unused
        return s
    }

    override fun visit(n: MethodDeclaration, arg: Statistics) {
        val s = arg.subStat(n)
        s.inc(StatisticKey.TOTAL_METHODS)
        specLines[n]?.let { s[StatisticKey.SPEC_LINES] = it }

        if (n.hasModifier(Modifier.DefaultKeyword.JML_MODEL)) {
            s.inc(StatisticKey.totalModelMethods)
        }

        if (n.hasModifier(Modifier.DefaultKeyword.JML_PURE)) {
            s.inc(StatisticKey.pureMethods)
        }

        if (n.contracts.isNotEmpty()) {
            s.inc(StatisticKey.SPECIFIED_METHODS)
        }

        super.visit(n, s)
    }

    override fun visit(n: ConstructorDeclaration, arg: Statistics) {
        val s = arg.subStat(n)
        specLines[n]?.let { s[StatisticKey.SPEC_LINES] = it }
        super.visit(n, s)
    }

    override fun visit(n: FieldDeclaration, arg: Statistics) {
        val s = arg.subStat(n)
        val ghost = n.hasModifier(JML_GHOST)
        n.variables().forEach {
            s.inc(StatisticKey.TOTAL_FIELDS)
            if (ghost) {
                s.inc(StatisticKey.GHOST_FIELDS)
            }
        }
        super.visit(n, s)
    }

    override fun visit(n: Modifier, arg: Statistics) {
        arg.inc(n)
    }

    override fun visit(n: JmlContract, arg: Statistics) {
        val s = arg.subStat(n)
        when (n.type) {
            ContractType.METHOD -> s.inc(StatisticKey.CONTRACT_METHOD)
            ContractType.LOOP -> s.inc(StatisticKey.CONTRACT_LOOP)
            ContractType.LOOP_INV -> s.inc(StatisticKey.CONTRACT_LOOPINV)
            ContractType.BLOCK -> s.inc(StatisticKey.CONTRACT_BLOCK)
            ContractType.STATEMENT -> s.inc(StatisticKey.CONTRACT_STATEMENT)
            ContractType.LAMBDA -> s.inc(StatisticKey.CONTRACT_LAMBDA)
        }
        n.behavior()?.let { s.inc(it) }

        super.visit(n, s)
    }

    override fun visit(n: JmlLabeledClause, arg: Statistics) {
        arg.inc(n)
        arg.addComplexity(SpecComplexityAnalyzer.analyze(n.expr))
        super.visit(n, arg)
    }

    override fun visit(n: JmlSimpleExprClause, arg: Statistics) {
        arg.inc(n)
        arg.addComplexity(SpecComplexityAnalyzer.analyze(n.expression))
        arg.addDisjuncts(n.kind.value, n.expression)
        super.visit(n, arg)
    }

    override fun visit(n: JmlSignalsClause, arg: Statistics) {
        arg.inc(n)
        arg.addComplexity(SpecComplexityAnalyzer.analyze(n.expression))
        super.visit(n, arg)
    }

    override fun visit(n: JmlSignalsOnlyClause, arg: Statistics) {
        arg.inc(n)
        super.visit(n, arg)
    }

    override fun visit(n: JmlCallableClause, arg: Statistics) {
        arg.inc(n)
        super.visit(n, arg)
    }

    override fun visit(n: JmlForallClause, arg: Statistics) {
        arg.inc(n)
        super.visit(n, arg)
    }

    override fun visit(n: JmlConditionalClause, arg: Statistics) {
        arg.inc(n)
        arg.addComplexity(SpecComplexityAnalyzer.analyze(n.condition))
        arg.addComplexity(SpecComplexityAnalyzer.analyze(n.then))
        super.visit(n, arg)
    }

    override fun visit(n: JmlMultiExprClause, arg: Statistics) {
        arg.inc(n)
        for (expression in n.expressions) {
            arg.addComplexity(SpecComplexityAnalyzer.analyze(expression))
            arg.addDisjuncts(n.kind.value, expression)
        }

        super.visit(n, arg)
    }

    override fun visit(n: JmlOldClause, arg: Statistics) {
        arg.inc(n)
        arg.addComplexity(SpecComplexityAnalyzer.analyze(n.declarations))
        super.visit(n, arg)
    }

    override fun visit(n: JmlInfFlowClause, arg: Statistics) {
        arg.inc(n)
        listOf(n.expressions, n.by, n.declassifies, n.erases, n.newObjects)
            .flatten()
            .forEach { arg.addComplexity(SpecComplexityAnalyzer.analyze(it)) }
        super.visit(n, arg)
    }

    override fun visit(n: JmlMethodDeclaration, arg: Statistics) {
        // The wrapper must not own a separate empty statistic row: the inner method owns the
        // totals, and the wrapper's contract/tags/annotations are attributed to that method.
        n.methodDeclaration.accept(this, arg)
        val methodStats = n.methodDeclaration.getData(DATA_KEY_STATISTICS)
        n.setData(DATA_KEY_STATISTICS, methodStats)
        n.contract.ifPresent { it.accept(this, methodStats) }
        n.jmlTags.forEach { it.accept(this, methodStats) }
        n.annotations.forEach { it.accept(this, methodStats) }
    }

    override fun visit(n: JmlClassExprDeclaration, arg: Statistics) {
        arg.inc(n)
        arg.addComplexity(SpecComplexityAnalyzer.analyze(n.invariant))
        super.visit(n, arg)
    }

    override fun visit(n: JmlRepresentsDeclaration, arg: Statistics) {
        arg.inc(StatisticKey.JML_BODY_DECLARATION)
        arg.addComplexity(SpecComplexityAnalyzer.analyze(n.expr))
        super.visit(n, arg)
    }

    override fun visit(n: JmlExpressionStmt, arg: Statistics) {
        arg.addComplexity(SpecComplexityAnalyzer.analyze(n.expression))
        super.visit(n, arg)
    }

    override fun visit(n: JmlProofArg, arg: Statistics) {
        arg.addComplexity(SpecComplexityAnalyzer.analyze(n.expr))
        super.visit(n, arg)
    }

    override fun visit(n: JmlProofObtainStmt, arg: Statistics) {
        n.value.ifPresent { arg.addComplexity(SpecComplexityAnalyzer.analyze(it)) }
        super.visit(n, arg)
    }

    override fun visit(n: JmlLemmaDeclaration, arg: Statistics) {
        arg.inc(StatisticKey.totalLemmas)
        arg.inc(StatisticKeys.lemma(n.name.asString()))
        super.visit(n, arg)
    }

    override fun visit(n: JmlProofCmdStmt, arg: Statistics) {
        if (n.name.asString() == "use_lemma") {
            arg.inc(StatisticKey.useLemmaCommands)
        }
        super.visit(n, arg)
    }

    override fun visit(n: JmlPredicateDeclaration, arg: Statistics) {
        arg.inc(StatisticKey.totalPredicates)
        super.visit(n, arg)
    }

    override fun visit(n: JmlClassAccessibleDeclaration, arg: Statistics) {
        arg.inc(n)
        arg.addComplexity(SpecComplexityAnalyzer.analyze(n.variable))
        n.expressions.forEach { arg.addComplexity(SpecComplexityAnalyzer.analyze(it)) }
        n.measuredBy.ifPresent { arg.addComplexity(SpecComplexityAnalyzer.analyze(it)) }
        super.visit(n, arg)
    }

    override fun visit(n: JmlQuantifiedExpr, arg: Statistics) {
        arg.inc(n.binder)
        if (JmlQuantifierDesugarer.isElementQuantifier(n)) {
            arg.inc(StatisticKey.totalElementQuantifiers)
            arg.inc(StatisticKeys.binder("ELEMENT_" + n.binder.jmlSymbol()))
        }
        super.visit(n, arg)
    }

    override fun visit(n: JmlLetExpr, arg: Statistics) {
        arg.inc(StatisticKey.LET)
        super.visit(n, arg)
    }
}
