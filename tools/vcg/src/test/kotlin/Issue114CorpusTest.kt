/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.vcg

import com.github.javaparser.JavaParser
import com.github.javaparser.ParserConfiguration
import com.github.javaparser.ast.CompilationUnit
import com.github.javaparser.ast.body.MethodDeclaration
import com.github.javaparser.symbolsolver.JavaSymbolSolver
import com.github.javaparser.symbolsolver.resolution.typesolvers.CombinedTypeSolver
import com.github.javaparser.symbolsolver.resolution.typesolvers.JavaParserTypeSolver
import com.github.javaparser.symbolsolver.resolution.typesolvers.ReflectionTypeSolver
import io.github.jmltoolkit.smt.Z3
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.Timeout.ThreadMode
import java.nio.file.Path

/**
 * Corpus from jmltoolkit/jmltk#114 (KeY stack #4055). Each fixture is a passing VCG
 * case, a parse-only coverage fixture, or a generation-only case for constructs whose
 * JDK calls are deliberately left unrefined.
 */
@Timeout(value = 300, threadMode = ThreadMode.SEPARATE_THREAD)
class Issue114CorpusTest {
    private val resourceDir = Path.of("src/test/resources/issue114")
    private val parser =
        JavaParser(
            ParserConfiguration()
                .setProcessJml(true)
                .setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_21)
                .setSymbolResolver(
                    JavaSymbolSolver(
                        CombinedTypeSolver(
                            JavaParserTypeSolver(resourceDir),
                            ReflectionTypeSolver()
                        )
                    )
                )
        )

    @Test
    fun `IfAssert is proven`() {
        prove("IfAssert.java", "m")
    }

    @Test
    fun `switch expression with arrow arms is proven`() {
        prove("SwitchExprArrow.java", "f")
    }

    @Test
    fun `switch expression with null arm is proven`() {
        prove("SwitchExprNull.java", "f")
    }

    @Test
    fun `switch expression constant arm resolves a method call`() {
        // the default/constant arm must not be cloned: a cloned call node loses
        // its parent and cannot be resolved, so `this.helper()` would be treated
        // as an unrefined call instead of the in-CU method it is
        prove("SwitchExprMethodArm.java", "f")
    }

    @Test
    fun `switch expression constant multi-label arm is translated once`() {
        // `case 1, 2 -> this.helper()` is a single constant group: one OR-ed match
        // condition and one arm translation (one call-result temp), not one helper
        // call per label.
        val result = vcg("SwitchExprMultiLabel.java", "f")
        val query = result.query.toString()
        val evaluations = query.lines().count { it.startsWith("(declare-const ${'$'}t") }
        assertEquals(1, evaluations, "constant multi-label arm must be translated once\n$query")
        assertProven(result, "SwitchExprMultiLabel.java#f")
    }

    @Test
    fun `inlined callee does not capture caller pattern bindings`() {
        // The callee's `FIELD` is its own static final field, not the caller's
        // pattern binding of the same name: the transient bindings installed for
        // the receiver translation must be stripped from the inlined callee view.
        prove(
            "SwitchExprInlineShadow.java",
            "f",
            VcgOptions(mode = VerificationMode.UNBOUNDED, defaultCallStrategy = CallStrategy.INLINE)
        )
    }

    @Test
    fun `switch expression selector is evaluated once`() {
        // A method-call selector must be translated exactly once. The pattern
        // condition and every binding rewrite refer to the synthetic selector
        // binding, not to a re-evaluated (and re-cloned) selector expression.
        val result = vcg("SwitchExprSelector.java", "f")
        val query = result.query.toString()
        val evaluations = query.lines().count { it.startsWith("(declare-const ${'$'}t") }
        assertEquals(1, evaluations, "selector must be evaluated once\n$query")
    }

    @Test
    fun `switch expression with type pattern arms is proven`() {
        prove("SwitchExprPattern.java", "typePattern")
    }

    @Test
    fun `switch expression pattern guards are lowered and proven`() {
        // `s == null` is impossible after a non-null `String` pattern matched, so the
        // guarded arm is dead and the second arm must win: if the guard were dropped
        // the first arm would produce 1 and the `\result == 2` postcondition would fail.
        prove("SwitchExprPattern.java", "guard")
    }

    @Test
    fun `switch expression true guards select the arm`() {
        prove("SwitchExprPattern.java", "guardTrue")
        prove("SwitchExprPattern.java", "guardSelf")
        prove("SwitchExprPattern.java", "guardNonNull")
    }

    @Test
    fun `switch expression pattern binding is usable in the arm`() {
        prove("SwitchExprPattern.java", "fieldRead")
        prove("SwitchExprPattern.java", "scopedHelper")
        // stock options: the `requires o instanceof String` assertion and the ground
        // pattern-match fact discharge the receiver nullcheck on the binding
        prove("SwitchExprPattern.java", "bindingCall")
    }

    @Test
    fun `switch expression binding call without precondition documents the arm-guard gap`() {
        // Known limitation: call obligations are emitted with the engine's top-level
        // guard, not the switch arm's match condition. Without `requires o instanceof
        // String`, the receiver nullcheck on the binding cannot be discharged even
        // though the arm only runs after the pattern matched.
        Assumptions.assumeTrue(Z3.z3Installed(), "z3 not installed")
        val result = vcg("SwitchExprPattern.java", "noPrecondition")
        assertTrue(result.conditions.isNotEmpty(), "no VCs generated for SwitchExprPattern.java#noPrecondition")
        val answer = SolverTimeouts.runQuery(result)
        var unproven = 0
        for (vc in result.conditions) {
            answer.consumeErrors()
            if (!answer.isSymbol("unsat")) unproven++
            answer.consume()
        }
        assertTrue(
            unproven > 0,
            "expected at least one unproven arm-local call obligation\n${result.query}"
        )
    }

    @Test
    fun `record pattern switch expression with a reference component is proven`() {
        // The component accessor is cast to the record type before the field read, so
        // `v` has the String sort (not an Int fallback). Component non-nullness is not
        // part of the record-pattern condition yet, so disable the unrelated receiver
        // nullcheck to isolate the accessor-sort behaviour.
        prove(
            "SwitchExprPattern.java",
            "recordReference",
            VcgOptions(mode = VerificationMode.UNBOUNDED, checkNull = false)
        )
    }

    @Test
    fun `switch expression case null default arm is accepted`() {
        // `case null, default ->` has a non-empty label list but is the default arm;
        // it must be detected as the fallback entry and its (redundant) labels skipped.
        prove("SwitchExprNull.java", "g")
    }

    @Test
    fun `switch expression yield arm is rejected with a structured diagnostic`() {
        val ex = assertThrows(UnsupportedFeatureException::class.java) {
            vcg("SwitchExprYield.java", "f")
        }
        assertTrue(ex.message!!.contains("yield"), ex.message)
        assertTrue(ex.message!!.contains("switch expression"), ex.message)
        assertNotNull(ex.range, "diagnostic must carry the source range: ${ex.message}")
    }

    @Test
    fun `switch expression throw arm is rejected with a structured diagnostic`() {
        val ex = assertThrows(UnsupportedFeatureException::class.java) {
            vcg("SwitchExprThrow.java", "f")
        }
        assertTrue(ex.message!!.contains("throw"), ex.message)
        assertTrue(ex.message!!.contains("switch expression"), ex.message)
        assertNotNull(ex.range, "diagnostic must carry the source range: ${ex.message}")
    }

    @Test
    fun `text blocks are supported`() {
        prove("TextBlockSimple.java", "m")
        prove("TextBlockLiterals.java", "m")
    }

    @Test
    fun `instanceof type patterns are supported`() {
        prove("InstanceOfPattern.java", "getStringLength")
    }

    @Test
    fun `switch type patterns are supported`() {
        // `Integer.intValue` is a JDK method without a JML contract; this test
        // exercises pattern lowering and opts into the documented havoc fallback.
        val options = VcgOptions(mode = VerificationMode.UNBOUNDED, allowUnrefinedCalls = true)
        generate("SwitchPatternType.java", "f", options)
        generate("SwitchPatternStatement.java", "f", options)
    }

    @Test
    fun `switch pattern guards are supported`() {
        val options = VcgOptions(mode = VerificationMode.UNBOUNDED, allowUnrefinedCalls = true)
        generate("SwitchPatternGuard.java", "f", options)
    }

    @Test
    fun `record patterns are supported`() {
        prove("RecordPatternExample.java", "sum")
        prove("RecordPatternExample.java", "nested")
        prove("SwitchPatternRecord.java", "f")
    }

    @Test
    fun `record pattern components are matched and bindings are non-null`() {
        // A reference component pattern does not match `null`, so the arm must not
        // select when the component is null; the binding carries a non-null fact.
        prove("RecordPatternComponents.java", "nullComponent")
        prove("RecordPatternComponents.java", "nullComponent", VcgOptions(mode = VerificationMode.BOUNDED))
        // The arm-local receiver nullcheck is still emitted under the top-level guard
        // (documented limitation), so disable it to isolate the component binding.
        prove("RecordPatternComponents.java", "nonNullComponent", VcgOptions(mode = VerificationMode.UNBOUNDED, checkNull = false))
        prove("RecordPatternComponents.java", "nestedNullComponent")
        prove("RecordPatternComponents.java", "nestedNullInner")
        // The pattern-statement lowering shares `PatternSupport` with switch
        // expressions, so the same discriminator must hold for an `if` pattern.
        prove("RecordPatternComponents.java", "statementNullComponent")
    }

    @Test
    fun `full instance pattern example is supported`() {
        prove("InstanceOfPatternFull.java", "testForNull")
        generate("InstanceOfPatternFull.java", "isString")
        prove("InstanceOfPatternFull.java", "checkNotString")
        val loopOptions = VcgOptions(mode = VerificationMode.UNBOUNDED, allowUnrefinedCalls = true)
        generate("InstanceOfPatternFull.java", "whilePattern", loopOptions)
        generate("InstanceOfPatternFull.java", "afterLoopPattern", loopOptions)
        generate(
            "InstanceOfPatternFull.java",
            "processNumber",
            VcgOptions(mode = VerificationMode.UNBOUNDED, allowUnrefinedCalls = true)
        )
    }

    @Test
    fun `full record pattern example is supported`() {
        prove("RecordPatternFull.java", "conditional")
        prove("RecordPatternFull.java", "compound")
        generate("RecordPatternFull.java", "nullMatchingComponent")
        generate("RecordPatternFull.java", "nullMatchingVar")
    }

    private fun prove(
        file: String,
        methodName: String,
        options: VcgOptions = VcgOptions(mode = VerificationMode.UNBOUNDED),
    ) {
        Assumptions.assumeTrue(Z3.z3Installed(), "z3 not installed")
        assertProven(vcg(file, methodName, options), "$file#$methodName")
    }

    private fun assertProven(result: VcgResult, label: String) {
        Assumptions.assumeTrue(Z3.z3Installed(), "z3 not installed")
        assertTrue(result.conditions.isNotEmpty(), "no VCs generated for $label")
        val answer = SolverTimeouts.runQuery(result)
        for (vc in result.conditions) {
            answer.consumeErrors()
            assertTrue(answer.isSymbol("unsat"), "VC ${vc.id} (${vc.description}) not proven\n${result.query}")
            answer.consume()
        }
    }

    @Test
    fun `plain coverage fixtures parse`() {
        for (file in listOf("InstPattern.java", "RecordPattern.java")) {
            val cu = parse(file)
            assertTrue(cu.findAll(MethodDeclaration::class.java).isNotEmpty(), "$file has no methods")
        }
    }

    private fun generate(
        file: String,
        methodName: String,
        options: VcgOptions = VcgOptions(mode = VerificationMode.UNBOUNDED),
    ) {
        val result = vcg(file, methodName, options)
        assertTrue(result.conditions.isNotEmpty(), "no VCs generated for $file#$methodName")
    }

    private fun vcg(
        file: String,
        methodName: String,
        options: VcgOptions = VcgOptions(mode = VerificationMode.UNBOUNDED),
    ): VcgResult {
        val declaration = method(file, methodName)
        return Vcg(VcgContext.of(declaration), options).verify()
    }

    private fun method(file: String, methodName: String): MethodDeclaration =
        parse(file).findAll(MethodDeclaration::class.java).first { it.nameAsString == methodName }

    private fun parse(file: String): CompilationUnit {
        val result = parser.parse(resourceDir.resolve(file))
        assertTrue(result.isSuccessful, "$file: ${result.problems}")
        return result.result.orElseThrow()
    }
}
