/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */

/**
 * Ghost `\seq` fields, `set` statements and the KeY sequence functions, see
 * `SeqVcgTest`: every method verifies except those named `...Wrong`, whose
 * contract is false.
 */
public class SeqBasics {
    int[] a;
    int n;
    //@ public ghost \seq elems;

    /*@ public invariant a != null && 0 <= n && n <= a.length;
      @ public invariant elems.length == n && (\forall int q; 0 <= q && q < n; (\bigint) elems[q] == a[q]);
      @*/

    /*@ requires n < a.length;
      @ ensures elems == \seq_concat(\old(elems), \seq_singleton(x));
      @ ensures \dl_seqPerm(elems, \seq_concat(\old(elems), \seq_singleton(x)));
      @ assignable a[*], n, elems;
      @*/
    void add(int x) {
        a[n] = x;
        n++;
        //@ set elems = \seq_concat(elems, \seq_singleton(x));
    }

    /*@ requires n < a.length;
      @ ensures elems == \old(elems);
      @ assignable a[*], n, elems;
      @*/
    void addWrong(int x) {
        a[n] = x;
        n++;
        //@ set elems = \seq_concat(elems, \seq_singleton(x));
    }

    /*@ requires 0 <= i && i < n && 0 <= j && j < n;
      @ ensures elems == \dl_seqSwap(\old(elems), i, j);
      @ ensures \dl_seqPerm(elems, \old(elems));
      @ ensures a[i] == \old(a[j]) && a[j] == \old(a[i]);
      @ assignable a[*], elems;
      @*/
    void swap(int i, int j) {
        int t = a[i];
        a[i] = a[j];
        a[j] = t;
        //@ set elems = \dl_seqSwap(elems, i, j);
    }

    /*@ requires 0 <= i && i < n && 0 <= j && j < n && a[i] != a[j];
      @ ensures elems == \old(elems);
      @ assignable a[*], elems;
      @*/
    void swapWrong(int i, int j) {
        int t = a[i];
        a[i] = a[j];
        a[j] = t;
        //@ set elems = \dl_seqSwap(elems, i, j);
    }

    /*@ requires 0 < n;
      @ ensures \result == elems[0];
      @ ensures elems == \seq_concat(\seq_singleton(\result), (\seq_def int q; 1; n; a[q]));
      @ assignable \nothing;
      @*/
    int peek() {
        //@ assert elems == (\seq_def int q; 0; n; a[q]);
        return a[0];
    }

    /*@ requires 0 < n;
      @ ensures elems == (\seq_def int q; 1; n; a[q]);
      @ assignable \nothing;
      @*/
    int peekWrong() {
        return a[0];
    }

    /*@ ensures \result == elems.length;
      @ assignable \nothing;
      @*/
    int size() {
        return n;
    }

    /*@ ensures \result == elems.length + 1;
      @ assignable \nothing;
      @*/
    int sizeWrong() {
        return n;
    }

    /*@ requires 0 < n;
      @ ensures \dl_seqPerm(elems, \old(elems));
      @ assignable a[*], elems;
      @*/
    void swapTwice() {
        swap(0, n - 1);
        swap(n - 1, 0);
    }

    /*@ ensures true;
      @ assignable elems;
      @*/
    private /*@ helper @*/ void touch() {
        //@ set elems = \seq_empty;
    }

    /*@ ensures elems == \old(elems);
      @ assignable elems;
      @*/
    private /*@ helper @*/ void callTouchWrong() {
        touch();
    }

    /*@ requires 0 <= m;
      @ ensures elems == \old(elems);
      @ assignable elems;
      @*/
    private /*@ helper @*/ void loopTouchWrong(int m) {
        /*@ loop_invariant 0 <= i && i <= m;
          @ assignable elems;
          @ decreases m - i;
          @*/
        for (int i = 0; i < m; i++) {
            touch();
        }
    }

    /*@ requires 0 <= m;
      @ ensures n == \old(n) && a == \old(a);
      @ assignable elems;
      @*/
    private /*@ helper @*/ void loopTouchFrame(int m) {
        /*@ loop_invariant 0 <= i && i <= m;
          @ assignable elems;
          @ decreases m - i;
          @*/
        for (int i = 0; i < m; i++) {
            touch();
        }
    }

    /*@ ensures elems == \seq_singleton(1);
      @ assignable elems;
      @*/
    private /*@ helper @*/ void touchThenSet() {
        touch();
        //@ set elems = \seq_singleton(1);
    }

    /*@ ensures elems == \seq_empty;
      @ assignable elems;
      @*/
    private /*@ helper @*/ void touchThenSetWrong() {
        touch();
        //@ set elems = \seq_singleton(1);
    }
}
