/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.symbolsolver.utils;

import com.github.javaparser.StaticJavaParser;
import org.junit.jupiter.api.extension.AfterEachCallback;
import org.junit.jupiter.api.extension.BeforeEachCallback;
import org.junit.jupiter.api.extension.ExtensionContext;

/**
 * Resets StaticJavaParser to its default configuration before and after each
 * test, so tests don't leak parser state (language level, symbol resolver, etc.)
 * into each other.
 *
 * NOTE: incompatible with configuring StaticJavaParser in @BeforeAll if the test
 * class parses inside individual test methods rather than during @BeforeAll
 * itself — the resolver/config set up once will be wiped before each test runs.
 */
public class StaticJavaParserConfigResetExtension implements BeforeEachCallback, AfterEachCallback {

    @Override
    public void beforeEach(ExtensionContext context) {
        StaticJavaParser.resetConfiguration();
    }

    @Override
    public void afterEach(ExtensionContext context) {
        StaticJavaParser.resetConfiguration();
    }
}
