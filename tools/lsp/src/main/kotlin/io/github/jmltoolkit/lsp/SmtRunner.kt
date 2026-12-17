/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lsp

import java.io.File
import java.util.concurrent.CompletableFuture

/**
 *
 * @author Alexander Weigl
 * @version 1 (12.10.22)
 */
data class SmtResult(val out: String, val err: String, val exitCode: Int)
class SmtRunner(val z3Path: String) {
    constructor() : this(findZ3())

    fun retrieveVersion(): CompletableFuture<SmtResult> =
        CompletableFuture.supplyAsync {
            // z3 --version
            run("--version")
        }

    private fun run(vararg args: String): SmtResult {
        val seq = args.toMutableList()
        seq.add(0, z3Path)
        val process = ProcessBuilder(seq)
            .start()
        // Drain stdout and stderr while z3 runs: waiting for the exit first
        // deadlocks as soon as an output exceeds the pipe buffer (4 KiB on
        // Windows), because z3 then blocks writing it and never exits.
        // (a dedicated thread, not the common pool this method already runs on)
        var stderr = ""
        val stderrReader = Thread({ stderr = process.errorReader().readText() }, "z3-stderr").apply {
            isDaemon = true
            start()
        }
        val stdout = process.inputReader().readText()
        process.waitFor()
        stderrReader.join()
        return SmtResult(stdout, stderr, process.exitValue())
    }

    fun executeSmt(smt: File): CompletableFuture<SmtResult> =
        CompletableFuture.supplyAsync {
            run("--smt2", smt.absolutePath)
        }

    fun executeSmt(smt: String): CompletableFuture<SmtResult> =
        CompletableFuture.supplyAsync {
            val f = File.createTempFile("jml-lsp", ".smt2")
            f.writeText(smt)
            f
        }.thenApply { executeSmt(it).get() }
}

private fun findZ3() = "z3"
