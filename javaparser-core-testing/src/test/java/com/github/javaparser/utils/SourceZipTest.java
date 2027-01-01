/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.utils;

import com.github.javaparser.ParseResult;
import com.github.javaparser.ast.CompilationUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class SourceZipTest {

    @TempDir
    Path tempDir;

    private final Path testDir = CodeGenerationUtils.mavenModuleRoot(SourceZipTest.class)
            .resolve(Paths.get(
                    "..",
                    "javaparser-core-testing",
                    "src",
                    "test",
                    "resources",
                    "com",
                    "github",
                    "javaparser",
                    "source_zip"))
            .normalize();

    @Test
    void parseTestDirectory() throws IOException {
        SourceZip sourceZip = new SourceZip(testDir.resolve("test.zip"));
        List<Pair<Path, ParseResult<CompilationUnit>>> results = sourceZip.parse();
        assertEquals(3, results.size());
        List<CompilationUnit> units = new ArrayList<>();
        for (Pair<Path, ParseResult<CompilationUnit>> pr : results) {
            units.add(pr.b.getResult().get());
        }
        assertTrue(units.stream().noneMatch(unit -> unit.getTypes().isEmpty()));
    }

    @Test
    void parseTestDirectoryWithCallback() throws IOException {
        SourceZip sourceZip = new SourceZip(testDir.resolve("test.zip"));
        List<Pair<Path, ParseResult<CompilationUnit>>> results = new ArrayList<>();

        sourceZip.parse((path, result) -> results.add(new Pair<>(path, result)));

        assertEquals(3, results.size());
        List<CompilationUnit> units = new ArrayList<>();
        for (Pair<Path, ParseResult<CompilationUnit>> pr : results) {
            units.add(pr.b.getResult().get());
        }
        assertTrue(units.stream().noneMatch(unit -> unit.getTypes().isEmpty()));
    }

    @Test
    void dirAsZipIsNotAllowed() {
        assertThrows(IOException.class, () -> new SourceZip(testDir.resolve("test")).parse());
    }

    @Test
    void fileAsZipIsNotAllowed() {
        assertThrows(IOException.class, () -> new SourceZip(testDir.resolve("test.txt")).parse());
    }

    @ParameterizedTest
    @ValueSource(strings = {"../../Evil.java", "a/../../Evil.java", "/tmp/Evil.java"})
    void entryThatIsNotARelativePathInsideTheZipIsNotAllowed(String entryName) throws IOException {
        Path zip = zipWithEntries(entryName);
        List<Path> paths = new ArrayList<>();

        assertThrows(IOException.class, () -> new SourceZip(zip).parse((path, result) -> paths.add(path)));
        assertTrue(paths.isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"..foo/X.java", "a/../b/X.java", "a/b/X.java"})
    void entryThatIsARelativePathInsideTheZipIsStillParsed(String entryName) throws IOException {
        Path zip = zipWithEntries(entryName);
        List<Path> paths = new ArrayList<>();

        new SourceZip(zip).parse((path, result) -> {
            assertTrue(result.isSuccessful());
            paths.add(path);
        });

        assertEquals(Collections.singletonList(Paths.get(entryName)), paths);
    }

    @Test
    void aBadEntryIsRejectedBeforeAnyEntryIsPassedToTheCallback() throws IOException {
        Path zip = zipWithEntries("good/A.java", "good/B.java", "../Evil.java", "good/C.java");
        List<Path> paths = new ArrayList<>();

        assertThrows(IOException.class, () -> new SourceZip(zip).parse((path, result) -> paths.add(path)));
        assertTrue(paths.isEmpty());
    }

    private Path zipWithEntries(String... entryNames) throws IOException {
        Path zip = tempDir.resolve("entries.zip");
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(zip))) {
            for (String entryName : entryNames) {
                out.putNextEntry(new ZipEntry(entryName));
                out.write("class X {}".getBytes(StandardCharsets.UTF_8));
                out.closeEntry();
            }
        }
        return zip;
    }
}
