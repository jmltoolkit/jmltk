/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package fixture;

import java.io.File;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

@FixtureAnnotation(
        letter = 'z',
        numbers = {1, 2, 3},
        type = String.class,
        unit = TimeUnit.SECONDS,
        text = "hello")
public class AnnotatedSample {
    @FixtureAnnotation(
            letter = 'a',
            numbers = {4},
            type = int[].class,
            unit = TimeUnit.MILLISECONDS,
            text = "field")
    private File[] files;

    private Map<String, List<Integer>> lookup;

    @FixtureAnnotation(
            letter = 'b',
            numbers = {5, 6},
            type = File.class,
            unit = TimeUnit.MINUTES,
            text = "method")
    public <T> List<T> process(
            @FixtureAnnotation(
                            letter = 'c',
                            numbers = {7, 8, 9},
                            type = Object[].class,
                            unit = TimeUnit.HOURS,
                            text = "param")
                    Map<String, T> input,
            String... rest) {
        return null;
    }
}
