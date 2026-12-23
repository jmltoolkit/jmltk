/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.web

import io.ktor.utils.io.jvm.javaio.toByteReadChannel
import kotlinx.coroutines.runBlocking
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.io.ByteArrayInputStream
import java.io.InputStream

class RequestLimitTest {
    private class CountingInputStream(
        private val delegate: InputStream,
    ) : InputStream() {
        var bytesRead: Int = 0
            private set

        override fun read(): Int =
            delegate.read().also {
                if (it >= 0) bytesRead++
            }

        override fun read(
            b: ByteArray,
            off: Int,
            len: Int,
        ): Int =
            delegate.read(b, off, len).also {
                if (it > 0) bytesRead += it
            }

        override fun close() = delegate.close()
    }

    @Test
    fun `oversized chunked form body is rejected without reading it all`(): Unit =
        runBlocking {
            val total = 4 * MAX_INPUT_BYTES
            val stream =
                CountingInputStream(
                    object : InputStream() {
                        private var remaining = total

                        override fun read(): Int {
                            if (remaining <= 0) return -1
                            remaining--
                            return 'x'.code
                        }

                        override fun read(
                            b: ByteArray,
                            off: Int,
                            len: Int,
                        ): Int {
                            if (remaining <= 0) return -1
                            val n = minOf(len, remaining)
                            b.fill('x'.code.toByte(), off, off + n)
                            remaining -= n
                            return n
                        }
                    },
                )

            val result = readLimitedFormBody(stream.toByteReadChannel(), MAX_INPUT_BYTES)

            assertThat(result).isEqualTo(FormBodyResult.TooLarge)
            assertThat(stream.bytesRead).isLessThan(total)
        }

    @Test
    fun `form body at the limit decodes parameters`(): Unit =
        runBlocking {
            val body = "input=class+A%7B%7D&key=on&disableJml=on"
            val bytes = body.toByteArray()

            val result =
                readLimitedFormBody(
                    ByteArrayInputStream(bytes).toByteReadChannel(),
                    maxBytes = bytes.size,
                )

            assertThat(result).isInstanceOf(FormBodyResult.Accepted::class.java)
            val params = (result as FormBodyResult.Accepted).params
            assertThat(params["input"]).isEqualTo("class A{}")
            assertThat(params["key"]).isEqualTo("on")
            assertThat(params["disableJml"]).isEqualTo("on")
        }

    @Test
    fun `form body one byte over the limit is rejected`(): Unit =
        runBlocking {
            val body = "a=" + "x".repeat(16)
            val bytes = body.toByteArray()

            val result =
                readLimitedFormBody(
                    ByteArrayInputStream(bytes).toByteReadChannel(),
                    maxBytes = bytes.size - 1,
                )

            assertThat(result).isEqualTo(FormBodyResult.TooLarge)
        }
}
