/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.vcg

import com.github.javaparser.ast.CompilationUnit
import com.github.javaparser.ast.body.CallableDeclaration
import com.github.javaparser.ast.body.ConstructorDeclaration
import com.github.javaparser.ast.body.MethodDeclaration
import io.github.jmltoolkit.smt.solver.Solver
import java.io.PrintWriter
import java.io.StringWriter
import java.security.MessageDigest
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.ExecutionException
import java.util.concurrent.ForkJoinPool
import java.util.concurrent.ForkJoinTask
import java.util.concurrent.atomic.AtomicReference

/**
 * Facade around the VCG engine and the SMT solvers.
 *
 * Given [CompilationUnit]s (or the callables selected from them) it produces the
 * corresponding verification conditions ([VcgResult]) and dispatches them to the
 * SMT solver — synchronously ([check]) or asynchronously on a [ForkJoinPool]
 * ([checkAsync]). The collection-returning batch operations run the independent
 * per-callable tasks on the pool and join them in submission order, so callers
 * observe deterministic results; the callback overload of [verifyAndCheckAll]
 * instead delivers each outcome from the worker thread as soon as it is solved.
 *
 * A [VcgCache] may be attached to reuse earlier solver answers: a verification
 * condition whose *content* was already solved before (see [contentKey]) is not
 * sent to the solver again. The human-readable condition name is deliberately not
 * part of the identity.
 *
 * @param options engine options used for every generated [VcgResult].
 * @param pool the pool used for [verifyAll]/[checkAsync]/[verifyAndCheckAll].
 * @param solver provider of fresh solver instances (thread-confined; default spawns
 *   a fresh `z3` process per [Solver]).
 * @param cache shared between all checks of this facade (in-memory by default).
 * @param timeoutMillis per-instance solver budget in milliseconds applied to every
 *   callable's query (`0` = the solver's configured default, 60 s).
 */
class VcgFacade(
    val options: VcgOptions = VcgOptions(),
    val pool: ForkJoinPool = ForkJoinPool.commonPool(),
    private val solver: () -> Solver = { Solver() },
    private val cache: VcgCache = InMemoryVcgCache(),
    val timeoutMillis: Long = 0,
) {
    //region selection & generation

    /** The callables of [cu] that carry a JML contract and a method body. */
    fun targets(cu: CompilationUnit): List<CallableDeclaration<*>> =
        cu.findAll(CallableDeclaration::class.java).filter { it.contracts.isNotEmpty() && hasBody(it) }

    /** The callables of all given compilation units that should be verified. */
    fun targets(cus: Iterable<CompilationUnit>): List<CallableDeclaration<*>> =
        cus.flatMap { targets(it) }

    /** Generates the verification conditions of a single callable. */
    fun verify(callable: CallableDeclaration<*>): VcgResult = Vcg(VcgContext.of(callable), options).verify()

    /** Generates the verification conditions of the given callables in parallel. */
    fun verifyAll(callables: Collection<CallableDeclaration<*>>): List<VcgResult> =
        awaitAll(callables.map { c -> pool.submit<VcgResult> { verify(c) } })

    /** Generates the verification conditions of the given compilation units in parallel. */
    fun verifyAll(cus: Iterable<CompilationUnit>): List<VcgResult> = verifyAll(targets(cus))

    //endregion
    //region solving

    /**
     * Checks [result] against the SMT solver and returns a per-condition status map.
     *
     * When this facade holds a [VcgCache] the [contentKey] of [result] is consulted
     * first; a hit with a matching number of conditions avoids the solver entirely.
     * Otherwise the solver runs once ([VcgResult.check] memoises) and the outcome is
     * stored in the cache.
     */
    fun check(result: VcgResult): Map<String, VcgResult.Status> {
        val key = contentKey(result)
        val cached = cache.get(key)
        if (cached != null && cached.size == result.conditions.size) {
            val map = LinkedHashMap<String, VcgResult.Status>()
            result.conditions.forEachIndexed { i, vc -> map[vc.id] = cached[i] }
            return map
        }
        val computed = result.check(solver(), timeoutMillis)
        val statuses = result.conditions.map { computed[it.id] ?: VcgResult.Status.UNKNOWN }
        // UNKNOWN is a transient outcome (timeout, missing or crashed solver):
        // caching it would pin the failure, also across runs with a FileVcgCache
        if (VcgResult.Status.UNKNOWN !in statuses) cache.put(key, statuses)
        return computed
    }

    /** Asynchronously checks [result] on [pool]; the returned task carries the status map. */
    fun checkAsync(result: VcgResult): ForkJoinTask<Map<String, VcgResult.Status>> =
        pool.submit<Map<String, VcgResult.Status>> { check(result) }

    /**
     * Checks all given results in parallel on [pool]; the returned list mirrors the
     * input order (submission order is preserved by joining in order).
     */
    fun checkAll(results: Collection<VcgResult>): List<VcgOutcome> =
        awaitAll(results.map { r -> pool.submit<VcgOutcome> { VcgOutcome(r, check(r)) } })

    /** Convenience: [verify] + [check] for a single callable. */
    fun verifyAndCheck(callable: CallableDeclaration<*>): VcgOutcome {
        val result = verify(callable)
        return VcgOutcome(result, check(result))
    }

    /** Convenience: [verifyAndCheck] for many callables, run in parallel on [pool]. */
    fun verifyAndCheckAll(callables: Collection<CallableDeclaration<*>>): List<VcgOutcome> {
        if (callables.isEmpty()) return emptyList()
        return awaitAll(
            callables.map { c ->
                pool.submit<VcgOutcome> {
                    val result = verify(c)
                    VcgOutcome(result, check(result))
                }
            }
        )
    }

    /** Convenience: [verifyAndCheck] for the targets of the given compilation units. */
    fun verifyAndCheckAll(cus: Iterable<CompilationUnit>): List<VcgOutcome> =
        verifyAndCheckAll(targets(cus))

    /**
     * Verifies and checks all callables in parallel, invoking [onOutcome] from the
     * worker thread as soon as that callable's conditions have been solved. Outcomes
     * are therefore delivered in *completion* order, not submission order. The call
     * blocks until every callable is done, so [onOutcome] has been invoked exactly
     * once per callable when it returns.
     */
    fun verifyAndCheckAll(
        callables: Collection<CallableDeclaration<*>>,
        onOutcome: (VcgOutcome) -> Unit,
    ) {
        if (callables.isEmpty()) return
        val workFailure = AtomicReference<Throwable?>(null)
        val callbackFailures = ConcurrentLinkedQueue<Throwable>()
        val tasks = callables.map { c ->
            pool.submit<Unit> {
                if (workFailure.get() != null) return@submit
                val outcome = try {
                    val result = verify(c)
                    VcgOutcome(result, check(result))
                } catch (t: Throwable) {
                    workFailure.compareAndSet(null, t)
                    return@submit
                }
                if (workFailure.get() == null) {
                    try {
                        onOutcome(outcome)
                    } catch (t: Throwable) {
                        callbackFailures.add(t)
                    }
                }
            }
        }
        var taskFailure: Throwable? = null
        for (task in tasks) {
            try {
                task.get()
            } catch (e: ExecutionException) {
                if (taskFailure == null) taskFailure = e.cause ?: e
                break
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                if (taskFailure == null) taskFailure = e
                break
            } catch (e: java.util.concurrent.CancellationException) {
                // another task already failed and cancelled the batch
            }
            if (workFailure.get() != null) break
        }
        val work = taskFailure ?: workFailure.get()
        if (work != null) {
            tasks.forEach { it.cancel(true) }
            val primary = batchCause(work)
            val all = callbackFailures.toList()
            for (other in all) {
                if (other !== primary) primary.addSuppressed(other)
            }
            throwBatch(primary)
        }
        if (callbackFailures.isNotEmpty()) {
            val all = callbackFailures.toList()
            val primary = batchCause(all.first())
            for (other in all.drop(1)) {
                if (other !== primary) primary.addSuppressed(other)
            }
            throwBatch(primary)
        }
    }

    /** Convenience: [verifyAndCheckAll] with an outcome callback for the given compilation units. */
    fun verifyAndCheckAll(cus: Iterable<CompilationUnit>, onOutcome: (VcgOutcome) -> Unit): Unit =
        verifyAndCheckAll(targets(cus), onOutcome)

    //endregion

    /**
     * The outcome of verifying one callable: the generated conditions plus the
     * solver verdict per condition (keyed by [VerificationCondition.id]).
     */
    data class VcgOutcome(
        val result: VcgResult,
        val statuses: Map<String, VcgResult.Status>,
    )

    /** Awaits every submitted task in submission order. On the first failure the
     * remaining tasks are cancelled and the underlying cause (not the
     * [ExecutionException] wrapper) is rethrown, preserving structured exceptions
     * such as [UnsupportedFeatureException] with their source range. */
    private fun <T> awaitAll(tasks: List<ForkJoinTask<T>>): List<T> {
        val results = ArrayList<T>(tasks.size)
        try {
            for (task in tasks) results.add(task.get())
            return results
        } catch (e: Throwable) {
            tasks.forEach { it.cancel(true) }
            when (e) {
                is ExecutionException -> throwBatch(batchCause(e.cause ?: e))

                is InterruptedException -> {
                    Thread.currentThread().interrupt()
                    throw e
                }

                else -> throw e
            }
        }
    }

    private fun batchCause(t: Throwable): Throwable {
        var cur: Throwable = t
        while (true) {
            val cause = cur.cause
            if (cause != null && cur.message == cause.toString()) {
                // ForkJoinTask reconstructs a thrown exception through its
                // (Throwable) constructor when read from another thread, which
                // replaces the message with the original exception's toString();
                // unwrap back to the original structured exception.
                cur = cause
                continue
            }
            if (cur is ExecutionException) {
                cur = cause ?: return cur
                continue
            }
            return cur
        }
    }

    private fun throwBatch(t: Throwable): Nothing = when (t) {
        is RuntimeException -> throw t
        is Error -> throw t
        else -> throw RuntimeException(t)
    }

    companion object {
        /**
         * Identity of a verification-condition query used by [VcgCache].
         *
         * Only the content that is sent to the SMT solver matters: comments,
         * newlines/tabs and doubled spaces are normalised away and the `:named`
         * symbols (the condition *names*) are replaced by a fixed placeholder, so
         * renaming a condition never invalidates cached answers.
         */
        fun contentKey(result: VcgResult): String {
            val writer = StringWriter()
            result.query.appendTo(PrintWriter(writer))
            val digest = MessageDigest.getInstance("SHA-256")
            return digest.digest(normalize(writer.toString()).toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
        }

        /** Strips comments and normalizes whitespace between tokens, replacing
         *  the `:named` symbol with a fixed placeholder. String literals and quoted
         *  symbols are copied verbatim (including whitespace, `;` and `:named`
         *  text), and doubled quotes `""` inside strings are handled per SMT-LIB. */
        fun normalize(content: String): String {
            val out = StringBuilder(content.length)
            var pendingSpace = false
            var i = 0
            fun spaceIfNeeded() {
                if (pendingSpace && out.isNotEmpty()) out.append(' ')
                pendingSpace = false
            }
            fun skipString() {
                // i points at the opening quote
                i++
                while (i < content.length) {
                    if (content[i] == '"') {
                        if (i + 1 < content.length && content[i + 1] == '"') {
                            i += 2
                        } else {
                            i++
                            break
                        }
                    } else {
                        i++
                    }
                }
            }
            fun skipQuotedSymbol() {
                // i points at the opening '|'
                i++
                while (i < content.length) {
                    val ch = content[i]
                    if (ch == '\\' && i + 1 < content.length) {
                        i += 2
                        continue
                    }
                    i++
                    if (ch == '|') break
                }
            }
            while (i < content.length) {
                val c = content[i]
                when {
                    c.isWhitespace() -> {
                        if (out.isNotEmpty()) pendingSpace = true
                        i++
                    }

                    c == ';' -> {
                        i++
                        while (i < content.length && content[i] != '\n' && content[i] != '\r') i++
                        if (out.isNotEmpty()) pendingSpace = true
                    }

                    c == '"' -> {
                        val start = i
                        skipString()
                        spaceIfNeeded()
                        out.append(content, start, i)
                    }

                    c == '|' -> {
                        val start = i
                        skipQuotedSymbol()
                        spaceIfNeeded()
                        out.append(content, start, i)
                    }

                    else -> {
                        if (c == ':' && content.regionMatches(i, ":named", 0, 6)) {
                            val beforeOk = i == 0 ||
                                content[i - 1].let { it.isWhitespace() || it == '(' || it == ')' || it == ';' }
                            val end = i + 6
                            val afterOk = end >= content.length ||
                                content[end].let { it.isWhitespace() || it == '(' || it == ')' || it == ';' }
                            if (beforeOk && afterOk) {
                                spaceIfNeeded()
                                out.append(":named vc")
                                i = end
                                while (i < content.length && content[i].isWhitespace()) i++
                                if (i < content.length) {
                                    when (val next = content[i]) {
                                        '"' -> skipString()

                                        '|' -> skipQuotedSymbol()

                                        '(', ')' -> {}

                                        ';' -> {}

                                        else ->
                                            while (i < content.length &&
                                            !content[i].isWhitespace() &&
                                            content[i] != '(' && content[i] != ')' && content[i] != ';'
                                        ) {
                                            i++
                                        }
                                    }
                                }
                                if (i < content.length && content[i].isWhitespace()) pendingSpace = true
                                continue
                            }
                        }
                        spaceIfNeeded()
                        out.append(c)
                        i++
                    }
                }
            }
            return out.toString()
        }

        private fun hasBody(callable: CallableDeclaration<*>): Boolean = when (callable) {
            is MethodDeclaration -> callable.body.isPresent
            is ConstructorDeclaration -> callable.body.isPresent
            else -> false
        }
    }
}
