/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package fixture;

import java.util.List;
import java.util.Map;

public class GenericFixture<T extends Comparable<T>> {
    private int count;
    private List<T> items;
    private String[] names;

    public GenericFixture(List<T> items) {
        this.items = items;
    }

    public T first() {
        return items.get(0);
    }

    public <R> Map<T, R> map(T value, R result, String... labels) {
        return null;
    }

    private void hidden() {
    }
}
