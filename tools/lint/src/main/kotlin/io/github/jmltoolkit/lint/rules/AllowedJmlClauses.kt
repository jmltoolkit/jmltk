/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lint.rules

import com.github.javaparser.ast.NodeList
import com.github.javaparser.ast.body.ConstructorDeclaration
import com.github.javaparser.ast.body.MethodDeclaration
import com.github.javaparser.ast.jml.NodeWithContracts
import com.github.javaparser.ast.jml.clauses.*
import com.github.javaparser.ast.jml.clauses.JmlClauseKeyword.*
import com.github.javaparser.ast.stmt.*
import com.github.javaparser.ast.visitor.VoidVisitorAdapter
import io.github.jmltoolkit.lint.LintProblemReporter
import io.github.jmltoolkit.lint.LintRuleVisitor
import java.util.*

/**
 * Checks that only JML clauses appropriate to the kind of contract are used.
 *
 * JML distinguishes several kinds of contracts, each of which admits a specific
 * set of clauses (JML Reference Manual, §3 "Expressions" and §9 "Semantics of
 * Java Methods", clause grammar). Using a clause in a context where it has no
 * meaning is either a specification error or a hint that the wrong contract
 * keyword was used, and it is rejected by most JML tools. This rule reports
 * each misplaced clause as a warning.
 *
 * ## Checked cases
 *
 * The kind of contract is determined from the annotated node (the nearest
 * ancestor carrying contracts) and, for loops, from the contract type:
 *
 *  - **Method contracts** (annotation on a method or constructor declaration):
 *    behavioral clauses such as `requires`, `ensures`, `signals`,
 *    `assignable`, `measured_by`, `diverges`, `duration`, `capturable`,
 *    `callable`, ... Loop-specific clauses like `loop_invariant` or
 *    `maintaining` are not allowed here.
 *
 *  - **Loop invariants** (`loop_invariant` / `decreases` annotation on a
 *    `for`, `foreach`, `while` or `do` statement, of contract type `LOOP_INV`):
 *    only `loop_invariant` (and its `_redundantly` / `_free` variants),
 *    `maintaining`, `decreases`/`decreasing`, the frame clauses
 *    `modifies`, `modifiable`, `assignable`, `accessible`, and the
 *    information-flow clauses `determines`, `separates` and their loop
 *    variants `loop_determines`/`loop_separates`. In particular, no
 *    `requires`/`ensures` clauses are permitted.
 *
 *  - **Loop contracts** (other annotation on a loop statement, e.g. a
 *    surrounding `requires`/`ensures` block): the union of method clauses and
 *    loop clauses, including heavy-weight clauses (`Old`, `ForAll`,
 *    `working_space`, ...).
 *
 *  - **Block contracts** (annotation on a statement block): effectively the
 *    same set as loop contracts.
 *
 * Contracts attached to other nodes are not checked by this rule.
 *
 * ## Examples
 *
 * Good &mdash; a loop invariant on a `while` loop:
 * ```java
 * //@ loop_invariant 0 <= i && i <= n;
 * //@ decreases n - i;
 * //@ assignable \nothing;
 * while (i < n) { ... }
 * ```
 *
 * Good &mdash; a method contract with `requires`/`ensures`:
 * ```java
 * //@ requires n >= 0;
 * //@ ensures \result >= 0;
 * public int count(int n) { ... }
 * ```
 *
 * Bad &mdash; `requires`/`ensures` inside a `loop_invariant` contract:
 * ```java
 * //@ loop_invariant 0 <= i && i <= n;
 * //@ requires n >= 0;        // error: REQUIRES clause not allowed in a loop_invariant contract
 * //@ ensures \result == n;   // error: ENSURES clause not allowed in a loop_invariant contract
 * while (i < n) { ... }
 * ```
 *
 * Bad &mdash; `loop_invariant` inside a method contract:
 * ```java
 * //@ requires n >= 0;
 * //@ loop_invariant i <= n;  // error: LOOP_INVARIANT clause not allowed in a method contract
 * public int count(int n) { ... }
 * ```
 *
 * @author Alexander Weigl
 * @version 1 (13.10.22)
 */
class AllowedJmlClauses : LintRuleVisitor() {
    private val LOOP_INVARIANT_CLAUSES: EnumSet<JmlClauseKeyword> =
        clausesFor(
            ContractType.LOOP_INV,
            LOOPS_INVARIANT_EXTRAS + LOOP_INF_FLOW_CLAUSES + VARIANT_FAMILY_EXTRAS,
        )

    private val LOOP_CONTRACT_CLAUSES: EnumSet<JmlClauseKeyword> = blockOrLoopClauses(ContractType.LOOP)

    private val BLOCK_CONTRACT_CLAUSES: EnumSet<JmlClauseKeyword> = blockOrLoopClauses(ContractType.BLOCK)

    override val visitor: VoidVisitorAdapter<LintProblemReporter>
        get() = object : VoidVisitorAdapter<LintProblemReporter>() {
            override fun visit(n: JmlContract, arg: LintProblemReporter) {
                val a: Optional<NodeWithContracts<*>> = n.findAncestor(NodeWithContracts::class.java)
                if (a.isPresent) {
                    val owner: NodeWithContracts<*> = a.get()
                    if (owner is ForEachStmt ||
                        owner is ForStmt ||
                        owner is WhileStmt ||
                        owner is DoStmt
                    ) {
                        if (n.type === ContractType.LOOP_INV) {
                            checkClauses(
                                arg,
                                n.clauses,
                                LOOP_INVARIANT_CLAUSES,
                                "loop_invariant"
                            )
                        } else {
                            checkClauses(arg, n.clauses, LOOP_CONTRACT_CLAUSES, "loop")
                        }
                    } else if (owner is MethodDeclaration) {
                        checkClauses(arg, n.clauses, METHOD_CONTRACT_CLAUSES, "method")
                    } else if (owner is ConstructorDeclaration) {
                        checkClauses(arg, n.clauses, METHOD_CONTRACT_CLAUSES, "constructor")
                    } else if (owner is BlockStmt) {
                        checkClauses(arg, n.clauses, BLOCK_CONTRACT_CLAUSES, "block")
                    }
                }
                super.visit(n, arg)
            }
        }

    private fun checkClauses(
        arg: LintProblemReporter, clauses: NodeList<JmlClause>,
        allowed: EnumSet<JmlClauseKeyword>, type: String
    ) {
        for (clause in clauses) {
            if (!allowed.contains(clause.kind.value)) {
                arg.warn(clause, "", "", "${clause.kind} clause not allowed in a $type contract")
            }
        }
    }

    companion object {
        /** Clause kinds valid in loop invariants beyond [ContractType.LOOP_INV]. */
        private val LOOPS_INVARIANT_EXTRAS: EnumSet<JmlClauseKeyword> = EnumSet.of(
            DECREASES,
            MAINTAINING,
            MAINTAINING_REDUNDANTLY,
            MODIFIES,
            MODIFIABLE,
            ASSIGNABLE,
            ACCESSIBLE,
        )

        /** Information-flow clauses accepted by method contracts. */
        private val INF_FLOW_CLAUSES: EnumSet<JmlClauseKeyword> = EnumSet.of(
            DETERMINES,
            SEPARATES,
        )

        /** Information-flow clauses accepted by loop and block contracts, including loop variants. */
        private val LOOP_INF_FLOW_CLAUSES: EnumSet<JmlClauseKeyword> = EnumSet.of(
            DETERMINES,
            SEPARATES,
            LOOP_DETERMINES,
            LOOP_SEPARATES,
        )

        /** Free/redundantly clauses accepted wherever their base clause is valid. */
        private val VARIANT_FAMILY_EXTRAS: Set<JmlClauseKeyword> = setOf(
            PRE_REDUNDANTLY,
            POST_REDUNDANTLY,
            SIGNALS_REDUNDANTLY,
            WORKING_SPACE_REDUNDANTLY,
            CAPTURES_REDUNDANTLY,
            CALLABLE_REDUNDANTLY,
            DIVERGES_REDUNDANTLY,
            DURATION_REDUNDANTLY,
        )

        /** Variants derived from a valid base clause kind not all present in [ContractType]. */
        private val CLAUSE_VARIANTS: Map<JmlClauseKeyword, Set<JmlClauseKeyword>> = mapOf(
            REQUIRES to setOf(REQUIRES_FREE, REQUIRES_REDUNDANTLY),
            ENSURES to setOf(ENSURES_FREE, ENSURES_REDUNDANTLY),
            ASSIGNABLE to setOf(ASSIGNABLE_FREE, ASSIGNABLE_REDUNDANTLY),
            MODIFIES to setOf(MODIFIES_REDUNDANTLY),
            MODIFIABLE to setOf(MODIFIABLE_REDUNDANTLY),
            DECREASES to setOf(DECREASES_REDUNDANTLY, DECREASING, DECREASING_REDUNDANTLY),
            DECREASING to setOf(DECREASING_REDUNDANTLY),
            PRE to setOf(PRE_REDUNDANTLY),
            POST to setOf(POST_REDUNDANTLY),
            SIGNALS to setOf(SIGNALS_REDUNDANTLY),
            WORKING_SPACE to setOf(WORKING_SPACE_REDUNDANTLY),
            CAPTURES to setOf(CAPTURES_REDUNDANTLY),
            CALLABLE to setOf(CALLABLE_REDUNDANTLY),
            DIVERGES to setOf(DIVERGES_REDUNDANTLY),
            DURATION to setOf(DURATION_REDUNDANTLY),
            MAINTAINING to setOf(MAINTAINING_REDUNDANTLY),
            LOOP_INVARIANT to setOf(LOOP_INVARIANT_FREE, LOOP_INVARIANT_REDUNDANTLY),
            RETURNS to setOf(RETURNS_REDUNDANTLY),
            BREAKS to setOf(BREAKS_REDUNDANTLY),
            CONTINUES to setOf(CONTINUES_REDUNDANTLY),
            INVARIANT to setOf(INVARIANT_REDUNDANTLY),
        )

        val METHOD_CONTRACT_CLAUSES: EnumSet<JmlClauseKeyword> = clausesFor(
            ContractType.METHOD,
            INF_FLOW_CLAUSES + setOf(MEASURED_BY) + VARIANT_FAMILY_EXTRAS,
        )

        private fun blockOrLoopClauses(type: ContractType): EnumSet<JmlClauseKeyword> = clausesFor(
            type,
            METHOD_CONTRACT_CLAUSES + LOOP_INF_FLOW_CLAUSES + LOOPS_INVARIANT_EXTRAS +
                VARIANT_FAMILY_EXTRAS + setOf(MEASURED_BY, INVARIANT, INITIALLY),
        )

        /**
         * Allowed clause kinds of a contract, derived from the parser's [ContractType]
         * metadata plus shared free/redundantly and information-flow extras.
         */
        private fun clausesFor(
            type: ContractType,
            extras: Set<JmlClauseKeyword>,
        ): EnumSet<JmlClauseKeyword> {
            val result = EnumSet.noneOf(JmlClauseKeyword::class.java)
            for (keyword in JmlClauseKeyword.values()) {
                if (keyword == NONE) continue
                if (type.isValidClauseKind(keyword) || keyword in extras) {
                    result.add(keyword)
                    CLAUSE_VARIANTS[keyword]?.let { result.addAll(it) }
                }
            }
            return result
        }
    }
}
