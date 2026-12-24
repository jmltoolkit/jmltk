/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.cli

import com.github.ajalt.clikt.core.CliktError
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.UsageError
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.multiple
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.choice
import com.github.ajalt.clikt.parameters.types.file
import com.github.ajalt.clikt.parameters.types.int
import com.github.ajalt.clikt.parameters.types.path
import com.github.javaparser.ParserConfiguration
import com.github.javaparser.resolution.TypeSolver
import com.github.javaparser.symbolsolver.JavaSymbolSolver
import com.github.javaparser.symbolsolver.resolution.typesolvers.CombinedTypeSolver
import com.github.javaparser.symbolsolver.resolution.typesolvers.JarTypeSolver
import com.github.javaparser.symbolsolver.resolution.typesolvers.JavaParserTypeSolver
import com.github.javaparser.symbolsolver.resolution.typesolvers.ReflectionTypeSolver
import io.github.jmltoolkit.vcg.CallStrategy
import io.github.jmltoolkit.vcg.FileVcgCache
import io.github.jmltoolkit.vcg.InMemoryVcgCache
import io.github.jmltoolkit.vcg.LoopStrategy
import io.github.jmltoolkit.vcg.VcgFacade
import io.github.jmltoolkit.vcg.VcgOptions
import io.github.jmltoolkit.vcg.VcgResult
import io.github.jmltoolkit.vcg.VerificationMode
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.ForkJoinPool
import java.util.regex.Pattern

/**
 * Verification condition generation for Java + JML.
 *
 * Parses the given source files, runs the verification condition generator over
 * every method/constructor that carries a JML contract, and prints per-condition
 * results (PROVEN / FAILED / UNKNOWN), keyed by the condition's unique id of the
 * form `<class>#<method>(<params>)#<kind>-<n>@<line>:<column>`.
 *
 * Generation and solving go through [VcgFacade]: each callable runs as an
 * independent task on the common [ForkJoinPool], and its conditions are printed
 * as soon as it is solved, so a slow callable does not delay the report of the
 * already-finished ones. With `--vcg-cache <file>` solver answers are reused
 * (keyed by the *content* sent to the SMT solver, not by condition names).
 * `--vcg-include`/`--vcg-exclude` filter the report by glob expressions on the
 * condition id.
 *
 * A run exits with status 1 when parsing fails or when any included condition is
 * `FAILED`. `UNKNOWN` conditions (solver timeout or documented solver limitation)
 * do not fail the run unless `--fail-on-unknown` is given.
 *
 * @author Alexander Weigl
 * @version 1 (26.09.26)
 */
class VcgCommand : FileBasedCommand(name = "vcg") {
    private val unbounded by option(
        "--unbounded", help = "use unbounded mathematical integers instead of bounded bit-vectors"
    ).flag()
    private val unroll by option(
        "--loop-unroll", help = "unroll loops this many times (instead of invariant-based reasoning)"
    ).int().default(10)
    private val invariant by option(
        "--loop-invariant", help = "handle loops via their loop invariants instead of unrolling"
    ).flag()
    private val checkDivision by option(
        "--check-division", help = "emit VCs asserting no division/modulo by zero"
    ).flag()
    private val checkOverflow by option(
        "--check-overflow", help = "emit VCs asserting no signed arithmetic overflow (BOUNDED mode)"
    ).flag()
    private val checkIndex by option(
        "--check-index", help = "emit VCs asserting array indices are within bounds"
    ).flag()
    private val checkNull by option(
        "--check-null", help = "emit VCs asserting no null-pointer dereference"
    ).flag()
    private val checkCast by option(
        "--check-cast", help = "emit VCs asserting reference casts are type-correct"
    ).flag()
    private val checkNegativeArraySize by option(
        "--check-negative-array-size", help = "emit VCs asserting no negative array sizes"
    ).flag()
    private val checkStringIndex by option(
        "--check-string-index", help = "emit VCs asserting string indices are in bounds"
    ).flag()
    private val checksPolicy by option(
        "--checks",
        help = "runtime-check policy: all | none | default (the six exception checks). " +
            "Individual --check-* flags enable a check on top of the policy."
    ).choice("all", "none", "default").default("default")
    private val allowUnrefinedCalls by option(
        "--allow-unrefined-calls",
        help = "havoc the caller-visible frame for calls whose callee has no JML contract " +
            "and no body, instead of rejecting them"
    ).flag()
    private val noUnwindingCheck by option(
        "--no-unwinding-check",
        help = "do not check that unrolled loops exit within their unrolling depth " +
            "(executions that iterate longer are then silently ignored)"
    ).flag()
    private val vcgInclude by option(
        "--vcg-include", help = "only report VCs whose id matches this glob (repeatable)"
    ).multiple()
    private val vcgExclude by option(
        "--vcg-exclude", help = "suppress VCs whose id matches this glob (repeatable)"
    ).multiple()
    private val cacheFile by option(
        "--vcg-cache", help = "persist and reuse solver answers in the given file"
    ).file()
    private val vcgTimeout by option(
        "--vcg-timeout",
        help = "per-callable solver timeout in seconds (default: 60)"
    ).int().default(60)
    private val failOnUnknown by option(
        "--fail-on-unknown",
        help = "exit nonzero when any included condition is UNKNOWN (by default only FAILED conditions fail the run)"
    ).flag()
    private val sourceRootOptions by option(
        "--source-root",
        help = "additional source root for symbol resolution (repeatable)"
    ).path(mustExist = true, canBeFile = false, canBeDir = true).multiple()
    private val classPathOptions by option(
        "--class-path",
        help = "jar or class-directory entry for symbol resolution (repeatable)"
    ).path(mustExist = true).multiple()

    override fun help(context: Context): String =
        "Verification condition generation for Java + JML (SMT backend, experimental)."

    override fun run() {
        if (unroll <= 0) {
            throw UsageError("--loop-unroll must be a positive integer (got $unroll)")
        }
        if (vcgTimeout <= 0) {
            throw UsageError("--vcg-timeout must be a positive integer (got $vcgTimeout)")
        }
        if (files.isEmpty()) {
            throw CliktError("no input files", statusCode = 1)
        }
        val expanded = expandFiles(files)
        val config = createParserConfiguration(activeJmlKeys, disableJml)
            .setSymbolResolver(
                JavaSymbolSolver(
                    combinedTypeSolvers(
                        expandedFiles = expanded,
                        directoryInputs = files,
                        explicitRoots = sourceRootOptions,
                        classPath = classPathOptions,
                    )
                )
            )
        val cus = parseExpanded(expanded, config)
        throwIfParseFailed()
        val cache = cacheFile?.let {
            FileVcgCache(it.toPath()).also { c -> c.load() }
        } ?: InMemoryVcgCache()
        val facade = VcgFacade(
            options = vcgOptions(),
            pool = ForkJoinPool.commonPool(),
            cache = cache,
            timeoutMillis = vcgTimeout * 1000L,
        )
        val includes = vcgInclude.map { glob(it) }
        val excludes = vcgExclude.map { glob(it) }
        fun included(id: String): Boolean =
            (includes.isEmpty() || includes.any { it.matcher(id).matches() }) &&
                excludes.none { it.matcher(id).matches() }
        val outputLock = Object()
        var total = 0
        var failed = 0
        var unknown = 0
        // Verify and solve each callable in parallel and print its conditions as soon
        // as it is done; the per-callable block keeps the lines of one callable
        // contiguous and the guarded counters make the summary exact.
        facade.verifyAndCheckAll(cus) { outcome ->
            val lines = StringBuilder()
            var localTotal = 0
            var localFailed = 0
            var localUnknown = 0
            for (vc in outcome.result.conditions) {
                if (!included(vc.id)) continue
                localTotal++
                val status = outcome.statuses[vc.id] ?: VcgResult.Status.UNKNOWN
                when (status) {
                    VcgResult.Status.PROVEN -> lines.append("  ok   ${vc.id}  ${vc.description}\n")

                    VcgResult.Status.FAILED -> {
                        lines.append("  FAIL ${vc.id}  ${vc.description}\n")
                        localFailed++
                    }

                    VcgResult.Status.UNKNOWN -> {
                        lines.append("  ???? ${vc.id}  ${vc.description}\n")
                        localUnknown++
                    }
                }
            }
            if (lines.isNotEmpty()) {
                synchronized(outputLock) {
                    echo(lines.toString().removeSuffix("\n"))
                    total += localTotal
                    failed += localFailed
                    unknown += localUnknown
                }
            }
        }
        cache.save()
        echo("$total conditions, $failed failing")
        verificationFailureMessage(failed, unknown, failOnUnknown)?.let {
            throw CliktError(it, statusCode = 1)
        }
    }

    private fun vcgOptions(): VcgOptions = mapVcgOptions(
        unbounded = unbounded,
        invariant = invariant,
        unroll = unroll,
        checksPolicy = checksPolicy,
        allowUnrefinedCalls = allowUnrefinedCalls,
        noUnwindingCheck = noUnwindingCheck,
        checkOverflow = checkOverflow,
        checkDivision = checkDivision,
        checkIndex = checkIndex,
        checkNull = checkNull,
        checkCast = checkCast,
        checkNegativeArraySize = checkNegativeArraySize,
        checkStringIndex = checkStringIndex,
    )

    /** Converts a glob (`*` matches any run of characters, `?` any single one) to a regex. */
    private fun glob(pattern: String): Pattern {
        val sb = StringBuilder("^")
        for (c in pattern) {
            when (c) {
                '*' -> sb.append(".*")
                '?' -> sb.append('.')
                else -> sb.append(Pattern.quote(c.toString()))
            }
        }
        return Pattern.compile(sb.append('$').toString())
    }

    companion object {
        private val PACKAGE_PATTERN =
            Regex("""(?m)^\s*package\s+([A-Za-z_$][\w$]*(?:\.[A-Za-z_$][\w$]*)*)\s*;""")

        /**
         * Decides whether a run fails based on the condition counters: any FAILED
         * condition fails the run; UNKNOWN conditions only fail it when
         * [failOnUnknown] is set.
         */
        internal fun verificationFailureMessage(
            failed: Int,
            unknown: Int,
            failOnUnknown: Boolean
        ): String? = when {
            failed > 0 -> "verification failed: $failed failing condition(s)"
            failOnUnknown && unknown > 0 -> "verification failed: $unknown unknown condition(s)"
            else -> null
        }

        /** Maps the CLI options of `vcg` onto the VCG engine options. */
        internal fun mapVcgOptions(
            unbounded: Boolean = false,
            invariant: Boolean = false,
            unroll: Int = 10,
            checksPolicy: String = "default",
            allowUnrefinedCalls: Boolean = false,
            noUnwindingCheck: Boolean = false,
            checkOverflow: Boolean = false,
            checkDivision: Boolean = false,
            checkIndex: Boolean = false,
            checkNull: Boolean = false,
            checkCast: Boolean = false,
            checkNegativeArraySize: Boolean = false,
            checkStringIndex: Boolean = false
        ): VcgOptions {
            val all = checksPolicy == "all"
            val none = checksPolicy == "none"
            // the VcgOptions defaults are the documented default policy: the six
            // runtime-exception checks on, overflow off (BOUNDED wrap-around already
            // matches Java; the overflow check only *flags* wraparounds)
            val base = VcgOptions(
                mode = if (unbounded) VerificationMode.UNBOUNDED else VerificationMode.BOUNDED,
                defaultLoopStrategy = if (invariant) LoopStrategy.INVARIANT else LoopStrategy.UNROLL,
                defaultUnrollDepth = unroll,
                defaultCallStrategy = CallStrategy.CONTRACT,
                allowUnrefinedCalls = allowUnrefinedCalls,
                checkUnwinding = !noUnwindingCheck
            )
            // `--checks=all|none` sets the whole set; `--checks=default` (and no
            // --checks) keeps the library defaults; individual --check-* flags only
            // ever enable a check on top of the chosen policy.
            fun pick(policyBase: Boolean, flag: Boolean): Boolean = when {
                all -> true
                none -> flag
                else -> policyBase || flag
            }
            return base.copy(
                checkOverflow = pick(base.checkOverflow, checkOverflow),
                checkDivision = pick(base.checkDivision, checkDivision),
                checkIndex = pick(base.checkIndex, checkIndex),
                checkNull = pick(base.checkNull, checkNull),
                checkCast = pick(base.checkCast, checkCast),
                checkNegativeArraySize = pick(base.checkNegativeArraySize, checkNegativeArraySize),
                checkStringIndex = pick(base.checkStringIndex, checkStringIndex)
            )
        }

        /**
         * Derives symbol-solver source roots from explicit roots, directory inputs and the
         * package declarations of the expanded source files.
         */
        internal fun sourceRoots(
            expandedFiles: List<File>,
            directoryInputs: List<File>,
            explicitRoots: List<Path>
        ): List<Path> {
            val roots = linkedSetOf<Path>()
            explicitRoots.forEach { roots.add(it.toAbsolutePath().normalize()) }
            directoryInputs.filter { it.isDirectory }.forEach {
                roots.add(it.toPath().toAbsolutePath().normalize())
            }
            for (file in expandedFiles) {
                val abs = file.toPath().toAbsolutePath().normalize()
                if (!Files.isRegularFile(abs)) continue
                val parent = abs.parent ?: continue
                val packageName = readPackageName(abs)
                if (packageName.isNullOrBlank()) {
                    roots.add(parent)
                    continue
                }
                var current: Path? = parent
                var matched = true
                for (segment in packageName.split('.').reversed()) {
                    if (current != null && current.fileName?.toString() == segment) {
                        current = current.parent
                    } else {
                        matched = false
                        break
                    }
                }
                roots.add(if (matched && current != null) current else parent)
            }
            return roots.filter { Files.isDirectory(it) }
        }

        private fun readPackageName(file: Path): String? = try {
            PACKAGE_PATTERN.find(Files.readString(file))?.groupValues?.get(1)
        } catch (_: Exception) {
            null
        }

        /** Builds the combined type solver used by `vcg` for the given inputs and options. */
        internal fun combinedTypeSolvers(
            expandedFiles: List<File>,
            directoryInputs: List<File>,
            explicitRoots: List<Path>,
            classPath: List<Path>
        ): CombinedTypeSolver {
            val solvers = mutableListOf<TypeSolver>()
            solvers.add(ReflectionTypeSolver())
            sourceRoots(expandedFiles, directoryInputs, explicitRoots)
                .forEach { solvers.add(JavaParserTypeSolver(it)) }
            for (entry in classPath) {
                val abs = entry.toAbsolutePath().normalize()
                if (Files.exists(abs)) {
                    solvers.add(JarTypeSolver(abs))
                }
            }
            return CombinedTypeSolver(solvers)
        }
    }
}
