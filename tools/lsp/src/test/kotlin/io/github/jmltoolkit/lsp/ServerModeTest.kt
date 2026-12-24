/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lsp

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class ServerModeTest {
    @Test
    fun `no mode prints usage and returns nonzero`() {
        val output = StringBuilder()
        val status = runLspCli(
            emptyArray(),
            echo = { output.appendLine(it) },
            launchStdio = { _, _ -> error("must not launch") },
            launchServer = { error("must not launch") },
            launchClient = { error("must not launch") }
        )
        assertThat(status).isNotEqualTo(0)
        assertThat(output.toString()).contains("--stdio")
        assertThat(output.toString()).contains("--server")
    }

    @Test
    fun `stdio mode dispatches without a mode error`() {
        var launched = false
        val status = runLspCli(
            arrayOf("--stdio"),
            echo = {},
            launchStdio = { _, _ -> launched = true },
            launchServer = { error("must not launch") },
            launchClient = { error("must not launch") }
        )
        assertThat(status).isEqualTo(0)
        assertThat(launched).isTrue()
    }

    @Test
    fun `server and client modes pass their port`() {
        var serverPort = -1
        var clientPort = -1
        val serverStatus = runLspCli(
            arrayOf("--server", "4242"),
            echo = {},
            launchStdio = { _, _ -> error("must not launch") },
            launchServer = { serverPort = it },
            launchClient = { error("must not launch") }
        )
        val clientStatus = runLspCli(
            arrayOf("--client", "4343"),
            echo = {},
            launchStdio = { _, _ -> error("must not launch") },
            launchServer = { error("must not launch") },
            launchClient = { clientPort = it }
        )
        assertThat(serverStatus).isEqualTo(0)
        assertThat(clientStatus).isEqualTo(0)
        assertThat(serverPort).isEqualTo(4242)
        assertThat(clientPort).isEqualTo(4343)
    }

    @Test
    fun `launch failures are reported and return nonzero`() {
        val output = StringBuilder()
        val status = runLspCli(
            arrayOf("--server", "4242"),
            echo = { output.appendLine(it) },
            launchStdio = { _, _ -> error("must not launch") },
            launchServer = { throw IllegalStateException("Address already in use") },
            launchClient = { error("must not launch") }
        )
        assertThat(status).isEqualTo(1)
        assertThat(output.toString()).contains("Address already in use")
    }

    @Test
    fun `launching a closed stream closes the connection and executor`() {
        val closed = java.util.concurrent.CountDownLatch(1)
        launchLanguageServer(
            java.io.ByteArrayInputStream(ByteArray(0)),
            java.io.ByteArrayOutputStream(),
            onClose = { closed.countDown() }
        )
        assertThat(closed.await(10, java.util.concurrent.TimeUnit.SECONDS)).isTrue()
    }
}
