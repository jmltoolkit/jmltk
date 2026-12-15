/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.vcg

import com.github.javaparser.JavaParser
import com.github.javaparser.ParserConfiguration
import com.github.javaparser.ast.CompilationUnit
import com.github.javaparser.ast.body.MethodDeclaration
import com.github.javaparser.ast.expr.MethodCallExpr
import com.github.javaparser.symbolsolver.JavaSymbolSolver
import com.github.javaparser.symbolsolver.resolution.typesolvers.CombinedTypeSolver
import com.github.javaparser.symbolsolver.resolution.typesolvers.JavaParserTypeSolver
import com.github.javaparser.symbolsolver.resolution.typesolvers.ReflectionTypeSolver
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import java.nio.file.Files
import java.nio.file.Path

/**
 * Regression tests for the VCG defects found in the `tools/vcg` code review (the
 * `Vcg.kt` share of them). Every case inspects the *generated* query — `VcgResult.query`
 * text or `VcgResult.conditions` — so Z3 is not needed and a verdict is never asserted.
 *
 * The fixtures are inline sources parsed from a temp directory instead of additions to
 * `src/test/resources/VcgExamples.java`: the review fixes must not perturb the shared
 * fixture file (other reviews touch it) and the golden snapshots are keyed off it.
 */
@Timeout(180)
class ReviewFixesVcgTest {
    private val unbounded = VcgOptions(mode = VerificationMode.UNBOUNDED)
    private val bounded = VcgOptions(mode = VerificationMode.BOUNDED)

    /**
     * Field-map fixtures (items 1 and 2): reads/writes of `Box.value` through `this`,
     * a parameter, an array element, and a catch body.
     */
    private val fixtures = """
        class ReviewFixtures {
            static class Box {
                int value;
            }

            // `\old(b.value)` must read the pre-state: the field map is declared by the
            // requires clause, every later version is created by the body write
            //@ requires b != null && b.value == 0;
            //@ ensures b.value == \old(b.value);
            static void oldClaimUnchanged(Box b) {
                b.value = 5;
            }

            // the genuine `\old` case: the body never writes the field
            //@ requires b != null && b.value == 0;
            //@ ensures b.value == 0 && b.value == \old(b.value);
            static void readUnchanged(Box b) {
                int x = b.value;
            }

            // a store through a receiver that is not an environment key
            //@ requires pts != null && pts.length >= 1 && pts[0] != null;
            //@ ensures pts[0].value == 5;
            static void storeThroughElement(Box[] pts) {
                pts[0].value = 5;
            }

            //@ requires pts != null && pts.length >= 1 && pts[0] != null && pts[0].value == 0;
            //@ ensures pts[0].value == \old(pts[0].value);
            static void storeThroughElementClaimUnchanged(Box[] pts) {
                pts[0].value = 5;
            }

            // a heap write that only a catch body performs
            //@ requires b != null;
            //@ ensures b.value == \old(b.value);
            static void catchWrite(Box b) {
                try {
                    throw new IllegalStateException();
                } catch (IllegalStateException e) {
                    b.value = 5;
                }
            }

            //@ requires b != null;
            //@ ensures b.value == 5;
            static void catchWriteValue(Box b) {
                try {
                    throw new IllegalStateException();
                } catch (IllegalStateException e) {
                    b.value = 5;
                }
            }
        }
    """.trimIndent()

    private val fixtureCu: CompilationUnit by lazy { parseSource(fixtures, "ReviewFixtures.java") }

    /** Constructor-frame fixtures (item 11): the `\everything`/`\nothing` predicates,
     *  a field whose name merely contains "everything", and a conditional frame. */
    private val ctorFrames = """
        class EverythingFieldCtor {
            int everythingValue;

            //@ assignable this.everythingValue;
            //@ ensures true;
            EverythingFieldCtor(int v) {
                this.everythingValue = v;
            }
        }

        class EverythingCtor {
            //@ assignable \everything;
            //@ ensures true;
            EverythingCtor(int v) {
            }
        }

        class ConditionalCtor {
            int value;

            //@ assignable (value > 0 ? this.value : this.value);
            //@ ensures true;
            ConditionalCtor(int v) {
                this.value = v;
            }
        }

        class CtorCaller {
            int value;

            // the entry only *contains* the word "everything": it is not \everything
            //@ requires this.value == 0;
            //@ ensures this.value == 0;
            void makeField() {
                EverythingFieldCtor c = new EverythingFieldCtor(1);
            }

            //@ requires this.value == 0;
            //@ ensures this.value == 0;
            void makeEverything() {
                EverythingCtor c = new EverythingCtor(1);
            }

            //@ ensures true;
            void makeConditional() {
                ConditionalCtor c = new ConditionalCtor(1);
            }
        }
    """.trimIndent()

    /** Receiver-bound `\everything` havoc sort (I3): the callee's `this.value` is
     *  `Distant`'s `int` (BV32), not the enclosing class's `long` of the same name. */
    private val havocSort = """
        class Distant {
            int value;

            //@ assignable \everything;
            //@ ensures true;
            void havocAll() {
            }
        }

        class SortCaller {
            long value;

            // the write creates the caller's own long field map; the callee's
            // `\everything` frame entry must map the receiver's `int` field instead
            //@ requires d != null && this.value == 0;
            //@ ensures true;
            void callHavocAll(Distant d) {
                this.value = 1;
                d.havocAll();
            }
        }
    """.trimIndent()

    /** Abstracted-loop exception fixtures (item 11): a body that can throw and one that cannot. */
    private val loopExc = """
        class LoopExc {
            //@ requires n >= 0;
            //@ ensures \result >= 0;
            static int sum(int n) {
                int i = 0;
                //@ maintaining 0 <= i && i <= n;
                //@ decreasing n - i;
                while (i < n) {
                    if (i == 5) throw new RuntimeException();
                    i = i + 1;
                }
                return i;
            }

            //@ requires n >= 0;
            //@ ensures \result >= 0;
            static int sumNoThrow(int n) {
                int i = 0;
                //@ maintaining 0 <= i && i <= n;
                //@ decreasing n - i;
                while (i < n) {
                    i = i + 1;
                }
                return i;
            }
        }
    """.trimIndent()

    /** Callee-binding fixtures (item 8): the callee's parameter name differs from the
     *  caller's argument, and a same-named unrelated caller variable exists. */
    private val calleeBinding = """
        class CalleeBinding {
            static class Box {
                int value;
            }

            //@ assignable q.value;
            //@ ensures q.value == 7;
            static void setSeven(Box q) {
                q.value = 7;
            }

            //@ assignable q[*];
            //@ ensures q[0] == 7;
            static void fillSeven(int[] q) {
                q[0] = 7;
            }

            // the argument variable is `b`, the parameter is `q`
            //@ requires b != null;
            //@ ensures b.value == 7;
            static void objectDifferentName(Box b) {
                setSeven(b);
            }

            // the caller has a local `q` that is not the argument
            //@ requires b != null && q != null;
            //@ ensures b.value == 7;
            static void objectNameCollision(Box b, Box q) {
                setSeven(b);
            }

            // the argument variable is `a`, the parameter is `q`
            //@ requires a != null && a.length >= 1;
            //@ ensures a[0] == 7;
            static void arrayDifferentName(int[] a) {
                fillSeven(a);
            }
        }
    """.trimIndent()

    /** Void-postcondition fixtures (item 7): a void method that can throw, and one
     *  that cannot. */
    private val postFixtures = """
        class Post {
            static class E extends RuntimeException {
            }

            //@ signals_only E;
            //@ ensures x == 1;
            static void throwsThenAsserts(int x) {
                if (x == 0) {
                    throw new E();
                }
                x = 1;
            }

            //@ ensures x == 1;
            static void noThrow(int x) {
                x = 1;
            }
        }
    """.trimIndent()

    /**
     * Overload fixtures (item 5): two same-arity overloads of `f` with different
     * postconditions, an unambiguous and an unresolvable call site.
     */
    private val overloads = """
        class Overloads {
            //@ ensures \result == 1;
            static int f(int x) {
                return 1;
            }

            //@ ensures \result == 2;
            static int f(String s) {
                return 2;
            }

            //@ ensures \result == 2;
            static int usesString(String s) {
                return f(s);
            }

            static void g(String s) {
            }

            static void g(Integer i) {
            }

            // the symbol solver cannot decide `g(null)`: two same-arity candidates
            //@ ensures true;
            static void ambiguous() {
                g(null);
            }
        }
    """.trimIndent()

    /** Varargs fixture (I1): a call to a varargs callee must bind its contract. */
    private val varargsContract = """
        class VarargsContract {
            //@ requires xs.length >= 1;
            //@ assignable \nothing;
            //@ ensures \result == 1;
            static int one(int... xs) {
                return 1;
            }

            //@ ensures \result == 1;
            static int caller() {
                return one(7);
            }
        }
    """.trimIndent()

    /** Varargs binding, white-box fixture (item 3): two same-arity varargs overloads
     *  make the name+arity fallback in `findDeclarationInCu` ambiguous, so only the
     *  varargs-aware parameter comparison can bind `one(7)` to the `int...` one. */
    private val varargsOverload = """
        class VarargsOverload {
            //@ requires xs.length >= 1;
            //@ assignable \nothing;
            //@ ensures \result == 1;
            static int one(int... xs) {
                return 1;
            }

            //@ assignable \nothing;
            //@ ensures \result == 2;
            static int one(String... xs) {
                return 2;
            }

            //@ ensures \result == 1;
            static int caller() {
                return one(7);
            }
        }
    """.trimIndent()

    /** Caller/receiver sort mismatch (item 1): the caller's `String value` and the
     *  receiver's `int value` share a name but have different SMT sorts. The map is
     *  declared from the receiver's type, so anchoring it at the caller's flat
     *  `this.value` slot would be ill-sorted (and Z3 would reject the whole query). */
    private val sortMismatchAnchor = """
        class SortMismatchReceiver {
            int value;

            //@ assignable \everything;
            //@ ensures true;
            void havocAll() {
            }
        }

        class SortMismatchCaller {
            String value;

            //@ requires d != null;
            //@ ensures true;
            void callHavocAll(SortMismatchReceiver d) {
                this.value = "x";
                d.havocAll();
            }
        }
    """.trimIndent()

    /** Constructor frame on an untouched receiver field (item 2): the frame `o.f`
     *  must havoc the post-state map entry even though the caller never read the
     *  field; otherwise `\old(o.f)` and `o.f` read the same base map version. */
    private val ctorFrameEntry = """
        class Obj {
            int f;
        }

        class Made {
            //@ assignable o.f;
            //@ ensures true;
            Made(Obj o) {
            }
        }

        class Caller {
            //@ requires o != null;
            //@ ensures o.f == \old(o.f);
            void m(Obj o) {
                Made made = new Made(o);
            }
        }
    """.trimIndent()

    /** Frame-havoc fixture (I2): a receiver field whose map the caller never read
     *  must still be havocked by the callee's `assignable this.score`. */
    private val frameHavocFixtures = """
        class Board {
            int score;

            //@ assignable this.score;
            //@ ensures this.score == 9;
            private native void boost(Board other);

            //@ requires b != null;
            //@ ensures b.score == \old(b.score);
            void m(Board b) {
                boost(b);
            }
        }
    """.trimIndent()

    /** Loop-merge fixture (M6): a store through an array element inside an
     *  abstracted loop must reach the field map's continuation version. */
    private val loopFieldStore = """
        class LoopFieldStore {
            static class Box {
                int value;
            }

            //@ requires pts != null && pts.length >= 1 && pts[0] != null;
            //@ ensures pts[0].value == \old(pts[0].value);
            static void loopStore(Box[] pts) {
                int i = 0;
                //@ maintaining 0 <= i && i <= 1;
                //@ decreasing 1 - i;
                while (i < 1) {
                    pts[0].value = 5;
                    i = i + 1;
                }
            }
        }
    """.trimIndent()

    //region harness
    private fun newParser(root: Path): JavaParser =
        JavaParser(
            ParserConfiguration()
                .setProcessJml(true)
                .setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_21)
                .setSymbolResolver(
                    JavaSymbolSolver(
                        CombinedTypeSolver(
                            JavaParserTypeSolver(root),
                            ReflectionTypeSolver()
                        )
                    )
                )
        )

    /** Parses [source] as `dir/<fileName>`, with a type solver rooted at the temp dir. */
    private fun parseSource(source: String, fileName: String): CompilationUnit {
        val dir = Files.createTempDirectory("vcg-review-fixes")
        val file = dir.resolve(fileName)
        Files.writeString(file, source)
        val result = newParser(dir).parse(file)
        assertTrue(result.isSuccessful, "$fileName: ${result.problems}")
        return result.result.orElseThrow()
    }

    private fun verify(cu: CompilationUnit, methodName: String, options: VcgOptions): VcgResult {
        val found = cu.findAll(MethodDeclaration::class.java).filter { it.nameAsString == methodName }
        assertEquals(1, found.size, "expected exactly one method $methodName in the fixture")
        val res = Vcg(VcgContext.of(found[0]), options).verify()
        assertTrue(res.conditions.isNotEmpty(), "no VCs generated for $methodName")
        return res
    }

    private fun vcgFor(name: String, options: VcgOptions = unbounded): VcgResult =
        verify(fixtureCu, name, options)

    private fun vcgForSource(
        source: String,
        methodName: String,
        fileName: String,
        options: VcgOptions = unbounded,
    ): VcgResult = verify(parseSource(source, fileName), methodName, options)

    private fun postcondition(result: VcgResult): String =
        result.conditions.single { it.kind == "postcondition" }.obligation.toString()

    /** A `$<n>` SSA version suffix on a symbol name. */
    private val version = Regex("\\\$\\d+$")

    /** The `declare-const` commands of every identity-keyed field map for [field]. */
    private fun fieldMapDeclarations(result: VcgResult, field: String): List<String> =
        result.query.toString().lines().filter {
            it.startsWith("(declare-const fld\$") && it.contains(".$field ")
        }
    //endregion

    //region 1. `\old(o.f)` on a receiver field reads the pre-state

    @Test
    fun `old of a written receiver field reads the pre state map`() {
        for (options in listOf(unbounded, bounded)) {
            val post = postcondition(vcgFor("oldClaimUnchanged", options))
            val eq = Regex("\\(= \\(select (fld\\\$\\S+) b\\) \\(select (fld\\\$\\S+) b\\)\\)").find(post)
            assertNotNull(eq, "expected the postcondition to compare two field-map reads (${options.mode}):\n$post")
            val current = eq!!.groupValues[1]
            val old = eq.groupValues[2]
            assertTrue(
                version.containsMatchIn(current),
                "the live side must be a `\$n` map version (${options.mode}):\n$post"
            )
            assertFalse(
                version.containsMatchIn(old),
                "the \\old side must be the base (un-versioned) map (${options.mode}):\n$post"
            )
        }
    }

    @Test
    fun `old of an unwritten receiver field keeps reading the base map`() {
        val result = vcgFor("readUnchanged")
        val post = postcondition(result)
        val reads = Regex("\\(select (fld\\\$[^\\s()]+) b\\)").findAll(post)
            .map { it.groupValues[1] }
            .toSet()
        assertEquals(1, reads.size, "both views must read the same (base) map:\n$post")
        assertFalse(version.containsMatchIn(reads.single()), "no write, so no version may exist:\n$post")
        assertEquals(
            1, fieldMapDeclarations(result, "value").size,
            "the field map must be declared exactly once:\n${result.query}"
        )
    }

    //endregion

    //region 2. heap writes are never dropped

    @Test
    fun `a field store through an array element reaches the field map`() {
        val result = vcgFor("storeThroughElement")
        assertEquals(
            1, fieldMapDeclarations(result, "value").size,
            "the field map must be declared exactly once:\n${result.query}"
        )
        val query = result.query.toString()
        val store = Regex(
            "\\(= (fld\\\$[^\\s()]+) \\(store (fld\\\$[^\\s()]+) \\(select pts 0\\) [^\\s()]+\\)\\)"
        ).find(query)
        assertNotNull(store, "the store must target the field map with receiver `(select pts 0)`:\n$query")
        assertTrue(
            store!!.groupValues[1].startsWith(store.groupValues[2] + "\$"),
            "the store must advance the same field map: ${store.groupValues[1]} vs ${store.groupValues[2]}\n$query"
        )
        val post = postcondition(result)
        assertTrue(
            Regex("\\(= \\(select fld\\\$\\S+ \\(select pts 0\\)\\) 5\\)").containsMatchIn(post),
            "the postcondition must read the stored value through the same map:\n$post"
        )
    }

    @Test
    fun `a field store through an array element inside an abstracted loop is merged`() {
        val result = vcgForSource(loopFieldStore, "loopStore", "LoopFieldStore.java")
        val post = postcondition(result)
        val reads = Regex("\\(select (\\S+) \\(select pts 0\\)\\)").findAll(post)
            .map { it.groupValues[1] }.toSet()
        assertEquals(2, reads.size, "the \\old and the post-loop read must not collapse:\n$post")
        assertTrue("fld\$int.value" in reads, "one side must be the base field map:\n$post")
        val current = reads.single { it != "fld\$int.value" }
        assertTrue(
            current.startsWith("\$havoc_") || version.containsMatchIn(current),
            "the post-loop read must use the loop-havoced map version, not the base:\n$post"
        )
    }

    @Test
    fun `a field store through an array element is not a tautology`() {
        val post = postcondition(vcgFor("storeThroughElementClaimUnchanged"))
        val reads = Regex("\\(select (fld\\\$[^\\s()]+) \\(select pts 0\\)\\)").findAll(post)
            .map { it.groupValues[1] }
            .toSet()
        assertEquals(2, reads.size, "the \\old and the current read must differ:\n$post")
        assertTrue(reads.any { version.containsMatchIn(it) }, "one side must be a map version:\n$post")
        assertTrue(reads.any { !version.containsMatchIn(it) }, "one side must be the base map:\n$post")
    }

    @Test
    fun `a heap write performed only by a catch body survives the merge`() {
        val result = vcgFor("catchWrite")
        assertEquals(
            1, fieldMapDeclarations(result, "value").size,
            "the field map must not be declared twice:\n${result.query}"
        )
        val post = postcondition(result)
        val reads = Regex("\\(select (fld\\\$[^\\s()]+) b\\$?\\d*\\)").findAll(post)
            .map { it.groupValues[1] }
            .toSet()
        assertEquals(2, reads.size, "the \\old and the current read must differ:\n$post")
        assertTrue(reads.any { version.containsMatchIn(it) }, "the catch write must version the map:\n$post")

        val valueResult = vcgFor("catchWriteValue")
        val valuePost = postcondition(valueResult)
        assertTrue(
            Regex("\\(= \\(select fld\\\$\\S+ b\\$?\\d*\\) 5\\)").containsMatchIn(valuePost),
            "the catch write must be visible after the try:\n$valuePost"
        )
    }

    //endregion

    //region 5. the callee contract binds the resolved overload

    @Test
    fun `a contract call binds the overload Java selects`() {
        val result = vcgForSource(overloads, "usesString", "Overloads.java")
        val query = result.query.toString()
        // `f(String)` guarantees result == 2; `f(int)` (the first same-arity
        // declaration in the CU) guarantees 1 and must not be assumed
        assertTrue(
            Regex("\\(assert \\(= \\\$\\S+ 2\\)\\)").containsMatchIn(query),
            "the string overload's ensures must be assumed:\n$query"
        )
        assertFalse(
            Regex("\\(assert \\(= \\\$\\S+ 1\\)\\)").containsMatchIn(query),
            "the int overload's ensures must not be assumed:\n$query"
        )
    }

    @Test
    fun `an unresolvable call with several same-arity candidates is rejected`() {
        val ex = assertThrows(UnsupportedFeatureException::class.java) {
            vcgForSource(overloads, "ambiguous", "Overloads.java")
        }
        assertTrue(ex.message!!.contains("ambiguous"), ex.message)
        assertNotNull(ex.range, "diagnostic must carry the source range: ${ex.message}")
    }

    @Test
    fun `findDeclarationInCu binds a varargs call to the in-CU declaration`() {
        val cu = parseSource(varargsOverload, "VarargsOverload.java")
        val caller = cu.findAll(MethodDeclaration::class.java).single { it.nameAsString == "caller" }
        val callee = cu.findAll(MethodDeclaration::class.java).single {
            it.nameAsString == "one" && it.parameters.single().isVarArgs &&
                it.parameters.single().type.asString() == "int"
        }
        val call = caller.findFirst(MethodCallExpr::class.java) { it.nameAsString == "one" }.orElseThrow()
        assertSame(
            callee,
            Vcg(VcgContext.of(caller), unbounded).findDeclarationInCu(call),
            "the varargs call must bind the in-CU `int...` declaration (the arity " +
                "fallback is ambiguous between `one(int...)` and `one(String...)`)"
        )
    }

    @Test
    fun `a varargs callee keeps its contract`() {
        val result = vcgForSource(varargsContract, "caller", "VarargsContract.java")
        val query = result.query.toString()
        assertTrue(
            result.conditions.any { it.kind == "precondition" && it.description == "precondition of one" },
            "the varargs callee's precondition must be discharged at the call:\n" +
                result.conditions.joinToString("\n") { "${it.kind}: ${it.description} -> ${it.obligation}" }
        )
        // the contract's `ensures \result == 1` is assumed at the call (an unrefined
        // call would havoc instead, and the JML-less re-parse has no clause to assume)
        val calleeEnsuresAssumed = query.lines().any {
            it.startsWith("(assert (=> (>= (int\$length 7) 1) (= \$t") && it.endsWith(" 1)))")
        }
        assertTrue(
            calleeEnsuresAssumed,
            "the varargs callee's ensures must be assumed:\n$query"
        )
        assertFalse(query.contains("${'$'}havoc_"), "the call must not be unrefined:\n$query")
    }

    //endregion

    //region 7. a void method's `ensures` is a normal-completion postcondition

    /** The balanced S-expression that starts at [start] (the index of its `(`). */
    private fun sExprAt(text: String, start: Int): String {
        var depth = 0
        for (i in start until text.length) {
            when (text[i]) {
                '(' -> depth++

                ')' -> {
                    depth--
                    if (depth == 0) return text.substring(start, i + 1)
                }
            }
        }
        return text.substring(start)
    }

    @Test
    fun `a void postcondition is guarded by normal completion`() {
        val dollar = '$'
        val post = postcondition(vcgForSource(postFixtures, "throwsThenAsserts", "Post.java"))
        assertTrue(post.startsWith("(=> "), "expected an implication obligation:\n$post")
        val antecedent = sExprAt(post, "(=> ".length)
        assertTrue(
            antecedent.contains("(not ${dollar}exc"),
            "`!${dollar}exc` must guard the normal-completion postcondition:\n$post"
        )
        val consequent = post.substring("(=> ".length + antecedent.length)
        assertTrue(
            consequent.contains("(= x${dollar}1 1)") || consequent.contains("(= x 1)"),
            "the ensures must stay the consequent:\n$post"
        )
    }

    @Test
    fun `a signals-free void postcondition keeps its normal shape`() {
        // nothing in this body throws, so `$exc` is the literal `false` flag: the
        // `(not false)` conjunct folds away and the obligation is exactly the one
        // from before the fix
        val dollar = '$'
        val post = postcondition(vcgForSource(postFixtures, "noThrow", "Post.java"))
        assertTrue(post.startsWith("(=> "), "expected an implication obligation:\n$post")
        assertFalse(
            post.contains("${dollar}exc"),
            "no exceptional exit, so no `!${dollar}exc` conjunct is needed:\n$post"
        )
        assertTrue(
            post.contains("(= x${dollar}1 1)") || post.contains("(= x 1)"),
            "the ensures must stay the consequent:\n$post"
        )
    }

    //endregion

    //region 8. callee parameters bind the argument's location

    @Test
    fun `a callee reference parameter binds the caller's argument, not its own name`() {
        // the array parameter `q` is the argument `a`: after the `q[*]` assignable
        // havoc, the callee's `ensures q[0] == 7` must be assumed about the caller's
        // (havoced) array, not about the pre-call value of `a`
        val query = vcgForSource(calleeBinding, "arrayDifferentName", "CalleeBinding.java").query.toString()
        assertTrue(
            Regex("\\(assert \\(= \\(select \\\$havoc_\\d+ 0\\) 7\\)\\)").containsMatchIn(query),
            "the callee's ensures must be assumed about the caller's (havoced) argument:\n$query"
        )
        assertFalse(
            Regex("\\(assert \\(= \\(select a 0\\) 7\\)\\)").containsMatchIn(query),
            "the callee's ensures must not use the pre-call argument value:\n$query"
        )
    }

    @Test
    fun `a callee parameter does not capture a same-named caller variable`() {
        val query = vcgForSource(calleeBinding, "objectNameCollision", "CalleeBinding.java").query.toString()
        assertTrue(
            Regex("\\(assert \\(= \\(select fld\\\$\\S+ b\\) 7\\)\\)").containsMatchIn(query),
            "the callee's ensures must be about the argument `b`:\n$query"
        )
        assertFalse(
            Regex("\\(assert \\(= \\(select fld\\\$\\S+ q\\) 7\\)\\)").containsMatchIn(query),
            "the callee's ensures must not be about the caller's unrelated `q`:\n$query"
        )
    }

    @Test
    fun `a callee reference parameter binds a differently named argument`() {
        val query = vcgForSource(calleeBinding, "objectDifferentName", "CalleeBinding.java").query.toString()
        assertTrue(
            Regex("\\(assert \\(= \\(select fld\\\$\\S+ b\\) 7\\)\\)").containsMatchIn(query),
            "the callee's ensures must be about the argument `b`:\n$query"
        )
    }

    //endregion

    //region 11. smaller defects (Vcg share)

    @Test
    fun `a constructor frame entry is not read as everything by substring`() {
        // the frame names `this.everythingValue`; a substring test for "everything"
        // havoced the caller's whole visible state
        val query = vcgForSource(ctorFrames, "makeField", "CtorFrames.java").query.toString()
        assertFalse(
            query.contains("${'$'}havoc_"),
            "a field frame entry is not \\everything, so nothing may be havoced:\n$query"
        )
    }

    @Test
    fun `a constructor everything frame havocs the caller state`() {
        val query = vcgForSource(ctorFrames, "makeEverything", "CtorFrames.java").query.toString()
        assertTrue(
            query.contains("${'$'}havoc_"),
            "\\everything must havoc the caller-visible frame:\n$query"
        )
    }

    @Test
    fun `an unmodelled constructor frame shape is rejected`() {
        val ex = assertThrows(UnsupportedFeatureException::class.java) {
            vcgForSource(ctorFrames, "makeConditional", "CtorFrames.java")
        }
        assertTrue(ex.message!!.contains("assignable frame expression"), ex.message)
        assertNotNull(ex.range, "diagnostic must carry the source range: ${ex.message}")
    }

    @Test
    fun `a receiver-bound everything havoc takes the field sort from the receiver`() {
        val query = vcgForSource(havocSort, "callHavocAll", "HavocSort.java", bounded).query.toString()
        assertTrue(
            Regex("\\(store fld\\\$bv32\\.value d ").containsMatchIn(query),
            "the callee's receiver-bound `\\everything` must store the receiver's BV32 `int` field:\n$query"
        )
        assertFalse(
            Regex("\\(store fld\\\$t_BitVec64\\.value d ").containsMatchIn(query),
            "the receiver-bound havoc must not use the enclosing class's BV64 `long` field map:\n$query"
        )
    }

    @Test
    fun `a receiver-derived field map does not anchor an ill-sorted flat slot`() {
        for (options in listOf(unbounded, bounded)) {
            val query = vcgForSource(sortMismatchAnchor, "callHavocAll", "SortMismatchAnchor.java", options)
                .query.toString()
            // the receiver-derived map: `int` is `Int` in UNBOUNDED, `(_ BitVec 32)` in BOUNDED
            val map = if (options.mode == VerificationMode.BOUNDED) "fld\$bv32.value" else "fld\$int.value"
            // the scenario is exercised: the receiver's `int value` map is declared and
            // its entry havocked, even though the caller's own `value` is a String
            assertTrue(
                query.lines().any { it.startsWith("(declare-const $map (Array U ") },
                "the receiver's `value` map must be declared (${options.mode}):\n$query"
            )
            assertTrue(
                query.contains("(store $map d "),
                "the frame must havoc the receiver's `value` entry (${options.mode}):\n$query"
            )
            // `this.value` is a `U`-sorted String, not the receiver map's int element
            // sort, so such an anchor would be ill-sorted and Z3 would reject the query
            assertFalse(
                query.lines().any { it.startsWith("(assert (= (select $map this) ") },
                "the receiver-derived declaration must not anchor `this.value` (${options.mode}):\n$query"
            )
        }
    }

    @Test
    fun `a callee frame havocs a receiver field the caller never read`() {
        val result = vcgForSource(frameHavocFixtures, "m", "FrameHavoc.java")
        val post = postcondition(result)
        val eq = Regex("\\(= \\(select (fld\\\$\\S+) b\\) \\(select (fld\\\$\\S+) b\\)\\)").find(post)
        assertNotNull(
            eq,
            "the postcondition must compare two field-map reads of `b.score`:\n$post"
        )
        val current = eq!!.groupValues[1]
        val old = eq.groupValues[2]
        assertNotEquals(
            current, old,
            "`\\old(b.score)` must not reuse the post-state map version:\n$post"
        )
        assertTrue(
            version.containsMatchIn(current),
            "the live side must be the havocked map version:\n$post"
        )
        assertFalse(
            version.containsMatchIn(old),
            "the `\\old` side must be the base (pre-state) map:\n$post"
        )
        // the callee's `ensures this.score == 9` must constrain the receiver's
        // (havocked) map entry, not a stale flat slot
        assertTrue(
            result.query.toString().lines().any { it == "(assert (= (select $current this) 9))" },
            "the callee's ensures must constrain the receiver's field-map entry:\n${result.query}"
        )
    }

    @Test
    fun `a constructor frame havocs a receiver field the caller never touched`() {
        val post = postcondition(vcgForSource(ctorFrameEntry, "m", "CtorFrameEntry.java"))
        val eq = Regex("\\(= \\(select (fld\\\$\\S+) o\\) \\(select (fld\\\$\\S+) o\\)\\)").find(post)
        assertNotNull(eq, "the postcondition must compare two field-map reads of `o.f`:\n$post")
        val current = eq!!.groupValues[1]
        val old = eq.groupValues[2]
        assertNotEquals(
            current, old,
            "`\\old(o.f)` must not reuse the post-state map version:\n$post"
        )
        assertTrue(
            version.containsMatchIn(current),
            "the live side must be the havocked map version:\n$post"
        )
        assertFalse(
            version.containsMatchIn(old),
            "the `\\old` side must be the base (pre-state) map:\n$post"
        )
    }

    @Test
    fun `an abstracted loop keeps its exceptional exit`() {
        val result = vcgForSource(loopExc, "sum", "LoopExc.java")
        val post = postcondition(result)
        val antecedent = sExprAt(post, "(=> ".length)
        val notHavoc = Regex("\\(not (\\\$havoc_\\d+)\\)").find(antecedent)?.groupValues?.get(1)
        assertNotNull(
            notHavoc,
            "the continuation after an abstracted loop whose body may throw must guard on " +
                "the loop's exceptional exit:\n$post"
        )
        assertTrue(
            result.query.toString().lines().any { it.startsWith("(declare-const $notHavoc Bool)") },
            "the loop-exit exception flag must be a havocked Bool:\n${result.query}"
        )
        // A loop whose body cannot throw keeps the continuation's `$exc` unchanged: no
        // free exception flag is introduced into every later obligation's guard.
        val plain = vcgForSource(loopExc, "sumNoThrow", "LoopExc.java")
        val plainAntecedent = sExprAt(postcondition(plain), "(=> ".length)
        assertFalse(
            Regex("\\(not (\\\$havoc_\\d+)\\)").containsMatchIn(plainAntecedent),
            "a loop whose body cannot throw must not havoc the exception state:\n$plainAntecedent"
        )
    }

    //endregion
}
