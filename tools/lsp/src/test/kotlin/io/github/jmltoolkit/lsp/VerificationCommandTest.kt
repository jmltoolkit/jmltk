/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lsp

import com.github.javaparser.ast.jml.clauses.JmlContract
import com.google.common.truth.Truth.assertThat
import com.google.gson.Gson
import com.google.gson.JsonElement
import com.google.gson.JsonPrimitive
import com.google.gson.reflect.TypeToken
import io.github.jmltoolkit.lsp.actions.VerifyAgainstParent
import io.github.jmltoolkit.smt.Z3
import org.eclipse.lsp4j.*
import org.junit.jupiter.api.Assumptions
import org.junit.jupiter.api.Test
import java.io.File

/**
 * Drives the verification commands the way a client does: the arguments of the
 * command/code lens survive a JSON round trip, so `execute` must re-resolve the
 * node from the document instead of relying on an in-memory cache.
 */
class VerificationCommandTest : TestUtilities() {
    private fun roundTripped(arguments: List<Any>?): List<Any> =
        Gson().fromJson(Gson().toJson(arguments), object : TypeToken<List<Any>>() {}.type)

    /** What LSP4J actually hands to `executeCommand`: every argument is a Gson [JsonElement]. */
    private fun asJsonElements(arguments: List<Any>?): List<Any> =
        arguments.orEmpty().map { Gson().toJsonTree(it) as JsonElement }

    private fun enableWorkDoneProgress() {
        languageServer.capabilities = ClientCapabilities().apply {
            window = WindowClientCapabilities().apply { workDoneProgress = true }
        }
    }

    private fun firstContractCommand(): Command {
        val stack = File(workspace, "Stack.java")
        val cu = languageServer.jmlTextDocumentService.repo
            .getParseResult(Uri(stack.toUri)).get().result.get()
        val contract = cu.findAll(JmlContract::class.java).first()
        return VerifyAgainstParent().createCodeAction(stack.toUri, contract)!!.left!!
    }

    @Test
    fun `liskov command accepts JsonElement arguments`() {
        val command = firstContractCommand()
        val arguments = asJsonElements(command.arguments)
        assertThat(arguments[0]).isInstanceOf(JsonPrimitive::class.java)

        val client = RecordingClient()
        languageServer.client = client
        languageServer.config.update(emptyList())
        languageServer.jmlWorkspaceService.executeCommand(ExecuteCommandParams(command.command, arguments)).get()

        assertThat(client.messages.map { it.message }).contains("Prove is not implemented yet.")
    }

    @Test
    fun `disabled check is not bypassed by JsonElement arguments`() {
        // The workspace fixture disables the liskov action.
        val command = firstContractCommand()
        val client = RecordingClient()
        languageServer.client = client

        val result = languageServer.jmlWorkspaceService
            .executeCommand(ExecuteCommandParams(command.command, asJsonElements(command.arguments))).get()

        assertThat(result).isEqualTo("Action jml.verify.liskov is disabled by jmlproject.json")
        assertThat(client.messages).isEmpty()
    }

    @Test
    fun `verify lens resolves the method from JsonElement arguments`() {
        Assumptions.assumeTrue(Z3.z3Installed(), "z3 required for the VCG")
        val file = TextDocumentIdentifier(File(workspace, "Stack.java").toUri)
        val lens = docService.codeLens(CodeLensParams(file)).get()
            .first { it.command.command == "jml.verify.vcg" }

        val client = RecordingClient()
        languageServer.client = client
        enableWorkDoneProgress()
        languageServer.jmlWorkspaceService
            .executeCommand(ExecuteCommandParams(lens.command.command, asJsonElements(lens.command.arguments))).get()

        assertThat(client.messages.map { it.message }).doesNotContain(
            "Method not available for verification (already collected)."
        )
        assertThat(client.tokens).hasSize(1)
    }

    @Test
    fun `liskov command survives the JSON round trip`() {
        val stack = File(workspace, "Stack.java")
        val cu = languageServer.jmlTextDocumentService.repo
            .getParseResult(Uri(stack.toUri)).get().result.get()
        val contract = cu.findAll(JmlContract::class.java).first()
        val command = VerifyAgainstParent().createCodeAction(stack.toUri, contract)!!.left!!

        val client = RecordingClient()
        languageServer.client = client
        // The workspace fixture disables the liskov action by default; this test is about the wire path.
        languageServer.config.update(emptyList())
        languageServer.jmlWorkspaceService
            .executeCommand(ExecuteCommandParams(command.command, roundTripped(command.arguments))).get()

        assertThat(client.messages.map { it.message }).contains("Prove is not implemented yet.")
    }

    @Test
    fun `verify lens starts a VCG run after the JSON round trip`() {
        Assumptions.assumeTrue(Z3.z3Installed(), "z3 required for the VCG")
        val file = TextDocumentIdentifier(File(workspace, "Stack.java").toUri)
        val lens = docService.codeLens(CodeLensParams(file)).get()
            .first { it.command.command == "jml.verify.vcg" }

        val client = RecordingClient()
        languageServer.client = client
        enableWorkDoneProgress()
        languageServer.jmlWorkspaceService
            .executeCommand(ExecuteCommandParams(lens.command.command, roundTripped(lens.command.arguments))).get()

        assertThat(client.tokens).hasSize(1)
    }
}
