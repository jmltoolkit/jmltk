/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package fixture;

public abstract class AbstractFixture {
    public abstract void work(int value);

    protected native void nativeCall();

    public int concrete() {
        return 1;
    }
}
