/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */

/**
 * JML model methods in specifications and `a[lo .. hi]` assignable ranges, see
 * `ModelRangeVcgTest`: every method verifies except those named `...Wrong`, whose
 * contract is false.
 */
public class ModelRange {
    int[] a;

    /*@ private model boolean sortedIn(int lo, int hi) {
      @   return (\forall int i; lo <= i && i < hi - 1; a[i] <= a[i + 1]);
      @ }
      @ private model boolean big() {
      @   return a != null && a.length >= 4;
      @ }
      @*/

    /*@ requires big() && sortedIn(0, 4);
      @ ensures a[0] <= a[3];
      @ assignable \nothing;
      @*/
    void useModel() {
    }

    /*@ requires big() && sortedIn(0, 3);
      @ ensures a[0] <= a[3];
      @ assignable \nothing;
      @*/
    void useModelWrong() {
    }

    /*@ requires big();
      @ ensures sortedIn(0, 2);
      @ assignable a[0 .. 1];
      @*/
    void establish() {
        a[1] = a[0];
    }

    /*@ requires big() && 0 <= i && i + 1 < a.length;
      @ ensures a[i] == 0 && a[i + 1] == 0;
      @ assignable a[i .. i + 1];
      @*/
    void setTwo(int i) {
        a[i] = 0;
        a[i + 1] = 0;
    }

    /*@ requires big() && 0 <= i && i + 2 < a.length;
      @ ensures a[i] == 0;
      @ assignable a[i .. i + 1];
      @*/
    void setTwoWrong(int i) {
        a[i] = 0;
        a[i + 2] = 0;
    }

    /*@ requires big();
      @ ensures a[0] == 0 && a[1] == 0 && a[2] == \old(a[2]) && a[3] == \old(a[3]);
      @ assignable a[*];
      @*/
    void callRange() {
        setTwo(0);
    }

    /*@ requires big();
      @ ensures a[1] == \old(a[1]);
      @ assignable a[*];
      @*/
    void callRangeWrong() {
        setTwo(0);
    }

    /*@ requires big() && 0 <= i && i < a.length;
      @ ensures a[i] == 7;
      @ assignable a[i];
      @*/
    void setOne(int i) {
        a[i] = 7;
    }

    /*@ requires big();
      @ ensures a[1] == 7 && a[2] == 7 && a[0] == \old(a[0]) && a[3] == \old(a[3]);
      @ assignable a[*];
      @*/
    void callElements() {
        setOne(1);
        setOne(2);
    }

    /*@ requires big();
      @ ensures a[2] == \old(a[2]);
      @ assignable a[*];
      @*/
    void callElementsWrong() {
        setOne(1);
        setOne(2);
    }

    /*@ requires big();
      @ ensures a[0] == 0;
      @ assignable a[3 .. 2];
      @*/
    void emptyRangeWrong() {
        a[0] = 0;
    }

    /*@ requires big();
      @ ensures a[0] == 0;
      @ assignable a[0];
      @*/
    void narrowFrameWrong() {
        setTwo(0);
    }

    /*@ requires big();
      @ ensures a[0] == 0;
      @ assignable a[0 .. 2];
      @*/
    void wideFrame() {
        setTwo(0);
    }

    /*@ requires big();
      @ ensures a[3] == \old(a[3]);
      @ assignable a[0 .. 2];
      @*/
    void loopFrame() {
        /*@ loop_invariant 0 <= i && i <= 3;
          @ assignable a[0 .. 2];
          @ decreases 3 - i;
          @*/
        for (int i = 0; i < 3; i++) {
            a[i] = 0;
        }
    }

    /*@ requires big();
      @ ensures a[3] == \old(a[3]);
      @ assignable a[*];
      @*/
    void loopFrameWrong() {
        /*@ loop_invariant 0 <= i && i <= 3;
          @ assignable a[0 .. 2];
          @ decreases 3 - i;
          @*/
        for (int i = 0; i < 3; i++) {
            a[i + 1] = 0;
        }
    }

    /*@ requires big();
      @ ensures a[3] == \old(a[3]);
      @ assignable a[*];
      @*/
    void loopFrameCallWrong() {
        /*@ loop_invariant 0 <= i && i <= 3;
          @ assignable a[0 .. 2];
          @ decreases 3 - i;
          @*/
        for (int i = 0; i < 3; i++) {
            setOne(i + 1);
        }
    }
}
