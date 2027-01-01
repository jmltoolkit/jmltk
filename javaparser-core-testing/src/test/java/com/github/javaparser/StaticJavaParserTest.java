/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser;

import org.junit.jupiter.api.Test;

import static com.github.javaparser.ParserConfiguration.LanguageLevel.JAVA_17;
import static com.github.javaparser.ParserConfiguration.LanguageLevel.POPULAR;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;

class StaticJavaParserTest {

    @Test
    void resetConfigurationCreatesFreshDefaultConfiguration() {
        ParserConfiguration customConfiguration = new ParserConfiguration().setLanguageLevel(JAVA_17);
        StaticJavaParser.setConfiguration(customConfiguration);

        StaticJavaParser.resetConfiguration();

        assertNotSame(customConfiguration, StaticJavaParser.getParserConfiguration());
        assertEquals(POPULAR, StaticJavaParser.getParserConfiguration().getLanguageLevel());
    }
}
