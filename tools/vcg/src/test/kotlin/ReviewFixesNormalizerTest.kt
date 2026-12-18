/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.vcg

import com.github.javaparser.JavaParser
import com.github.javaparser.ParserConfiguration
import com.github.javaparser.ast.CompilationUnit
import com.github.javaparser.ast.NodeList
import com.github.javaparser.ast.body.MethodDeclaration
import com.github.javaparser.ast.expr.BinaryExpr
import com.github.javaparser.ast.expr.SimpleName
import com.github.javaparser.ast.expr.TypePatternExpr
import com.github.javaparser.ast.jml.stmt.JmlExpressionStmt
import com.github.javaparser.ast.stmt.SwitchEntry
import com.github.javaparser.ast.type.ClassOrInterfaceType
import com.github.javaparser.symbolsolver.JavaSymbolSolver
import com.github.javaparser.symbolsolver.resolution.typesolvers.CombinedTypeSolver
import com.github.javaparser.symbolsolver.resolution.typesolvers.JavaParserTypeSolver
import com.github.javaparser.symbolsolver.resolution.typesolvers.ReflectionTypeSolver
import io.github.jmltoolkit.vcg.ir.NfAssign
import io.github.jmltoolkit.vcg.ir.NfBreak
import io.github.jmltoolkit.vcg.ir.NfIf
import io.github.jmltoolkit.vcg.ir.NfLocal
import io.github.jmltoolkit.vcg.ir.NfSwitch
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import java.nio.file.Path

/**
 * Review fixes in [Normalizer] for constructs that were lowered wrongly or dropped
 * silently:
 *
 *  * JML `set`/`hence_by` statements used to normalize to an empty statement list,
 *    so `//@ set a = 5;` vanished and the following assertions were proved about the
 *    pre-`set` state. They are rejected with their source range instead.
 *  * An arrow-form `switch` entry (`case 1 -> a = 1;`) used to be lowered exactly like
 *    a colon group, i.e. with fall-through, so `b = 2` of `case 2` was stored under
 *    `s == 1` as well. An arrow entry now ends with an implicit switch break.
 *  * A multi-pattern case group (`case P p, Q q:`) used to keep only its first pattern
 *    label, so a `Q` selector never reached the arm. Every label now contributes its
 *    own match condition (disjunction).
 *  * The `default` group of a pattern switch was exempt from the fall-through check:
 *    a `default` that is not the last group was silently truncated. It is rejected.
 *
 * The assertions inspect the generated query (`VcgResult.query`) and the normal-form
 * IR, never a solver verdict: Z3 is not required to run these tests.
 */
@Timeout(120)
class ReviewFixesNormalizerTest {
    private val parser =
        JavaParser(
            ParserConfiguration()
                .setProcessJml(true)
                .setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_21)
                .setSymbolResolver(
                    JavaSymbolSolver(
                        CombinedTypeSolver(
                            JavaParserTypeSolver(Path.of("src/test/resources")),
                            ReflectionTypeSolver()
                        )
                    )
                )
        )

    //region helpers
    private fun parse(source: String): CompilationUnit {
        val result = parser.parse(source)
        assertTrue(result.isSuccessful, result.problems.toString())
        return result.result.get()
    }

    /** Parses [source] and returns its method [name]. */
    private fun methodFrom(source: String, name: String = "m"): MethodDeclaration =
        parse(source).findAll(MethodDeclaration::class.java).first { it.nameAsString == name }

    private fun verify(method: MethodDeclaration): VcgResult =
        Vcg(VcgContext.of(method), VcgOptions(mode = VerificationMode.UNBOUNDED)).verify()

    /** The `(assert (= <variable>$n (ite <guard> …)))` line of the store to [variable]. */
    private fun storeLine(query: String, variable: String): String {
        val line = query.lines().firstOrNull {
            Regex("""^\(assert \(= """ + Regex.escape(variable) + """\$\d+ \(ite """).containsMatchIn(it)
        }
        assertNotNull(line, "no store to `$variable` in\n$query")
        return line!!
    }

    /** The single `switch` of [method]'s body in normal form. */
    private fun normalizedSwitch(method: MethodDeclaration): NfSwitch =
        Normalizer().normalize(method.body.get()).filterIsInstance<NfSwitch>().single()
    //endregion

    //region item 3: JML `set` on a non-ghost and `hence_by` are rejected instead of dropped
    @Test
    fun testJmlSetStatementIsRejected() {
        val method = methodFrom(
            """
            class SetStatementProbe {
                int a;
                /*@ requires true;
                  @*/
                void m() {
                    a = 0;
                    //@ set a = 5;
                    //@ assert a == 0;
                }
            }
            """.trimIndent()
        )
        val set = method.findAll(JmlExpressionStmt::class.java)
            .single { it.kind == JmlExpressionStmt.JmlStmtKind.SET }
        val e = assertThrows(UnsupportedFeatureException::class.java) { verify(method) }
        // `a` is a Java field: `set` may only assign ghost variables, so the
        // statement is rejected instead of changing program state
        assertTrue(e.message!!.contains("set"), "unexpected message: ${e.message}")
        assertTrue(e.message!!.contains("not a ghost field"), "unexpected message: ${e.message}")
        assertEquals(set.range.orElse(null), e.range, "diagnostic must point at the `set` statement")
    }

    @Test
    fun testJmlHenceByStatementIsRejected() {
        val method = methodFrom(
            """
            class HenceByProbe {
                /*@ requires true;
                  @*/
                void m(int x) {
                    //@ hence_by x > 0;
                }
            }
            """.trimIndent()
        )
        val henceBy = method.findAll(JmlExpressionStmt::class.java)
            .single { it.kind == JmlExpressionStmt.JmlStmtKind.HENCE_BY }
        val e = assertThrows(UnsupportedFeatureException::class.java) { verify(method) }
        assertTrue(e.message!!.contains("hence_by"), "unexpected message: ${e.message}")
        assertEquals(henceBy.range.orElse(null), e.range, "diagnostic must point at the `hence_by` statement")
    }
    //endregion

    //region item 4a: an arrow switch entry does not fall through
    @Test
    fun testArrowSwitchEntryDoesNotFallThrough() {
        val method = methodFrom(
            """
            class ArrowSwitchProbe {
                /*@ requires true;
                  @*/
                void m(int s) {
                    int a = 0;
                    int b = 0;
                    switch (s) {
                        case 1 -> a = 1;
                        case 2 -> b = 2;
                        default -> { }
                    }
                    //@ assert s != 1 || b == 0;
                }
            }
            """.trimIndent()
        )
        val query = verify(method).query.toString()
        // `b` is stored only by `case 2`, so its store must be gated by the switch break
        // that `case 1`'s arrow arm sets; without the implicit break the store is
        // reachable for `s == 1` (it used to be guarded by `(or s==1 s==2)`).
        assertTrue(
            storeLine(query, "b").contains("(not \$break_"),
            "the store of `b` must be excluded on the `case 1` path:\n${storeLine(query, "b")}"
        )
        // control: the first group's own store is not break-gated
        assertFalse(
            storeLine(query, "a").contains("(not \$break_"),
            "the store of `a` must stay reachable:\n${storeLine(query, "a")}"
        )
    }

    @Test
    fun testEveryArrowEntryEndsWithTheImplicitSwitchBreak() {
        val method = methodFrom(
            """
            class ArrowFormsProbe {
                /*@ requires true;
                  @*/
                void m(int s) {
                    int a = 0;
                    switch (s) {
                        case 1 -> a = 1;
                        case 2 -> { a = 2; }
                        case 3 -> throw new IllegalStateException();
                        default -> { }
                    }
                }
            }
            """.trimIndent()
        )
        val switch = normalizedSwitch(method)
        for (case in switch.cases) {
            val last = case.body.last()
            assertTrue(
                last is NfBreak && last.loopId == switch.switchId,
                "arrow case ${case.labels} must end with the switch break, got ${case.body}"
            )
        }
    }

    @Test
    fun testColonSwitchGroupKeepsFallThrough() {
        val method = methodFrom(
            """
            class ColonSwitchProbe {
                /*@ requires true;
                  @*/
                void m(int s) {
                    int a = 0;
                    switch (s) {
                        case 1: a = 1;
                        case 2: a = 2;
                    }
                }
            }
            """.trimIndent()
        )
        val switch = normalizedSwitch(method)
        // statement groups keep Java's fall-through: no break is injected
        assertTrue(switch.cases[0].body.none { it is NfBreak }, "no implicit break for a colon group")
    }
    //endregion

    //region item 4b: every pattern label of a multi-label case is matched
    /**
     * Parses a single-label pattern switch and adds a second pattern label. The source
     * form `case String p, Integer q:` cannot be produced by the parser: Java 21 rejects
     * multi-pattern labels and Java 22+ rejects the bindings they declare. The lowering
     * must nevertheless honour every label of such an (AST-constructed) group.
     */
    private fun multiPatternMethod(body: String): MethodDeclaration {
        val method = methodFrom(
            """
            class MultiPatternProbe {
                /*@ requires true;
                  @*/
                void m(Object o) {
                    int r = 0;
                    switch (o) {
                        case String p: $body break;
                        default: r = 0;
                    }
                    //@ assert true;
                }
            }
            """.trimIndent()
        )
        val entry = method.findAll(SwitchEntry::class.java).single { it.labels.size == 1 }
        entry.labels.add(TypePatternExpr(NodeList(), ClassOrInterfaceType("Integer"), SimpleName("q")))
        return method
    }

    @Test
    fun testMultiLabelPatternCaseMatchesEveryLabel() {
        val method = multiPatternMethod("r = 1;")
        val condition = patternChain(Normalizer().normalize(method.body.get())).single().cond
        assertTrue(
            condition is BinaryExpr && condition.operator == BinaryExpr.Operator.OR,
            "a multi-label case must match on a disjunction, got $condition"
        )
        condition as BinaryExpr
        assertTrue(condition.left.toString().contains("String"), "first label missing: $condition")
        assertTrue(condition.right.toString().contains("Integer"), "second label missing: $condition")
        // end-to-end: the second label's type reaches the generated query
        val query = verify(multiPatternMethod("r = 1;")).query.toString()
        assertTrue(
            query.contains("sort_java_lang_integer"),
            "the `Integer` label must reach the generated query:\n$query"
        )
    }

    @Test
    fun testMultiLabelPatternCaseRejectsUseOfAPatternVariable() {
        // a multi-pattern label binds nothing (JLS 21 §14.11.1), so a group that
        // mentions one of its variables is rejected instead of read unbound
        val method = multiPatternMethod("r = q;")
        val e = assertThrows(UnsupportedFeatureException::class.java) { verify(method) }
        assertTrue(e.message!!.contains("multi-pattern"), "unexpected message: ${e.message}")
        assertNotNull(e.range, "diagnostic must carry the source range: ${e.message}")
    }
    //endregion

    //region item 11: the `default` group of a pattern switch
    @Test
    fun testPatternSwitchDefaultNotLastIsRejected() {
        val method = methodFrom(
            """
            class DefaultNotLastProbe {
                /*@ requires true;
                  @*/
                void m(Object o) {
                    int r = 0;
                    switch (o) {
                        default: r = 2;
                        case String p: r = 1; break;
                    }
                    //@ assert true;
                }
            }
            """.trimIndent()
        )
        val defaultEntry = method.findAll(SwitchEntry::class.java).single { it.isDefault }
        val e = assertThrows(UnsupportedFeatureException::class.java) { verify(method) }
        assertTrue(e.message!!.contains("`default`"), "unexpected message: ${e.message}")
        assertTrue(e.message!!.contains("not the last"), "unexpected message: ${e.message}")
        assertEquals(defaultEntry.range.orElse(null), e.range, "diagnostic must point at the `default` group")
    }

    @Test
    fun testPatternSwitchDefaultLastIsLowered() {
        // a trailing `default` without `break` is exact: nothing follows it
        val colonForm = methodFrom(
            """
            class DefaultLastColonProbe {
                /*@ requires true;
                  @*/
                void m(Object o) {
                    int r = 0;
                    switch (o) {
                        case String p: r = 1; break;
                        default: r = 0;
                    }
                }
            }
            """.trimIndent()
        )
        val chain = patternChain(Normalizer().normalize(colonForm.body.get())).single()
        assertTrue(
            chain.elseStmts.any { it is NfAssign && (it.target as? NfLocal)?.key == "r" },
            "the `default` group must lower into the else branch, got ${chain.elseStmts}"
        )
        // an arrow-form pattern switch needs no trailing `break` and must not be
        // rejected as fall-through
        val arrowForm = methodFrom(
            """
            class DefaultLastArrowProbe {
                /*@ requires true;
                  @*/
                void m(Object o) {
                    int r = 0;
                    switch (o) {
                        case String p -> r = 1;
                        default -> r = 2;
                    }
                    //@ assert true;
                }
            }
            """.trimIndent()
        )
        val query = verify(arrowForm).query.toString()
        val stores = query.lines().filter { Regex("""^\(assert \(= r\$\d+ \(ite """).containsMatchIn(it) }
        assertTrue(stores.size >= 2, "both arms must store into `r`:\n$query")
    }
    //endregion

    /** The if/else chain of a lowered pattern switch: the single `default` group of
     *  the switch node that makes a nested `break` target the switch. */
    private fun patternChain(nf: List<io.github.jmltoolkit.vcg.ir.NfStmt>): List<NfIf> =
        nf.filterIsInstance<io.github.jmltoolkit.vcg.ir.NfSwitch>().single().cases.single().body.filterIsInstance<NfIf>()
}
