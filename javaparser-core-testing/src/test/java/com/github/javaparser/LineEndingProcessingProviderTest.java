/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser;

import com.github.javaparser.utils.LineSeparator;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LineEndingProcessingProviderTest {

    @Test
    void detectsSingleLineEndings() throws IOException {
        assertEquals(LineSeparator.LF, detect("a\nb\n"));
        assertEquals(LineSeparator.CR, detect("a\rb\r"));
        assertEquals(LineSeparator.CRLF, detect("a\r\nb\r\n"));
    }

    @Test
    void detectsMixedAndMissingLineEndings() throws IOException {
        assertEquals(LineSeparator.MIXED, detect("a\r\nb\nc\r"));
        assertEquals(LineSeparator.NONE, detect("no line ending here"));
        assertEquals(LineSeparator.NONE, detect(""));
    }

    @Test
    void detectsCrLfAcrossBufferBoundariesWithoutChangingInput() throws IOException {
        String source = "xxxxxxx\r\nyyyyyyy\r\n";

        ReadResult result = read(source, 7, 8);

        assertEquals(source, result.text());
        assertEquals(LineSeparator.CRLF, result.lineSeparator());
    }

    private static LineSeparator detect(String source) throws IOException {
        return read(source, 7, 2048).lineSeparator();
    }

    private static ReadResult read(String source, int chunkSize, int providerBufferSize) throws IOException {
        LineEndingProcessingProvider provider =
                new LineEndingProcessingProvider(providerBufferSize, Providers.provider(source));
        StringBuilder text = new StringBuilder();
        char[] buffer = new char[chunkSize];
        int read;
        while ((read = provider.read(buffer, 0, buffer.length)) != -1) {
            text.append(buffer, 0, read);
        }
        return new ReadResult(text.toString(), provider.getDetectedLineEnding());
    }

    private record ReadResult(String text, LineSeparator lineSeparator) {}
}
