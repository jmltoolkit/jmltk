// VCG-adapted copy of the KeY-verified ClassicQuickHeap (quickheap-java,
// edu.kit.quickheap.ClassicQuickHeap): every callable below verifies with the
// jmltk VCG in UNBOUNDED mode (mathematical integers, KeY's default integer
// semantics) with loop invariants and contract calls, see
// `ClassicQuickHeapVcgTest`. The code is the original's; the specification is
// adapted where the VCG does not model a KeY construct yet:
//  - the ghost sequence `elems`, its `set` updates and the permutation
//    postconditions (`\dl_seqPerm`, `\dl_seqSwap`, `\seq_def`, `\seq_concat`)
//    are dropped, so push/pop state size and ordering facts but not multiset
//    preservation; `contentsAsSeq` (a pure sequence lemma) is gone;
//  - the model methods `coupled()`/`siftInv(k, pos, x)` are inlined;
//  - assignable ranges `a[first .. last - 1]` are widened to `a[*]` and the
//    elements outside the range are framed by explicit `\old` postconditions
//    (swap, lomuto);
//  - `\fresh`, `accessible \inv`, the no-argument constructor and the
//    exceptional case's `signals (...) elems == \old(elems)` are dropped;
//  - `Math.floorMod(r, len)` is written out as `r % len` plus a sign fix (the
//    VCG has no library model for it).
public final class ClassicQuickHeap {

    /** Initial capacity of the element array. */
    static final int INIT_CAP = 16;

    private static final long RNG_MULT = 6364136223846793005L;
    private static final long RNG_ADD = 1442695040888963407L;

    /*@ spec_public @*/ private int[] a;
    /*@ spec_public @*/ private int first;
    /*@ spec_public @*/ private int last;
    /*@ spec_public @*/ private int[] s;
    /*@ spec_public @*/ private int ns;
    /*@ spec_public @*/ private long state;

    /*@ public invariant a != null && s != null && a != s;
      @ public invariant 0 <= first && first <= last && last <= a.length;
      @ public invariant s.length == a.length && 0 <= ns && ns <= last - first;
      @ public invariant (\forall int k; 0 <= k && k < ns; first <= s[k] && s[k] < last);
      @ public invariant (\forall int k, l; 0 <= k && k < l && l < ns; s[l] + (l - k) <= s[k]);
      @ public invariant (\forall int k; 0 <= k && k < ns;
      @     (\forall int i; first <= i && i < last;
      @         (i < s[k] ==> a[i] <= a[s[k]]) && (s[k] < i ==> a[s[k]] <= a[i])));
      @*/

    /*@ public normal_behavior
      @   ensures first == 0 && last == 0 && ns == 0;
      @*/
    public ClassicQuickHeap(long seed) {
        a = new int[INIT_CAP];
        s = new int[INIT_CAP];
        first = 0;
        last = 0;
        ns = 0;
        state = seed;
    }

    /*@ public normal_behavior
      @   ensures \result == last - first;
      @   assignable \strictly_nothing;
      @*/
    public int size() {
        return last - first;
    }

    /*@ public normal_behavior
      @   ensures \result <==> last - first == 0;
      @   assignable \strictly_nothing;
      @*/
    public boolean isEmpty() {
        return first == last;
    }

    /*@ public normal_behavior
      @   requires last - first < Integer.MAX_VALUE / 4;
      @   ensures last - first == \old(last - first) + 1;
      @   assignable a, a[*], first, last, s, s[*];
      @*/
    public void push(int x) {
        if (last == a.length) {
            grow();
        }
        a[last] = x;
        last++;
        sift(x);
    }

    /*@ private normal_behavior
      @   requires a != null && s != null && a != s && s.length == a.length;
      @   requires 0 <= first && first < last && last <= a.length;
      @   requires 0 <= ns && ns < last - first && a[last - 1] == x;
      @   requires (\forall int j; 0 <= j && j < ns; first <= s[j] && s[j] < last);
      @   requires (\forall int j, l; 0 <= j && j < l && l < ns; s[l] + (l - j) <= s[j]);
      @   requires (\forall int j; 0 <= j && j < ns; s[j] < last - 1);
      @   requires (\forall int j; 0 <= j && j < ns;
      @              (\forall int i; first <= i && i < last && i != last - 1;
      @                  (i < s[j] ==> a[i] <= a[s[j]]) && (s[j] < i ==> a[s[j]] <= a[i])));
      @   ensures \invariant_for(this);
      @   ensures first == \old(first) && last == \old(last) && ns == \old(ns);
      @   assignable a[*], s[*];
      @*/
    private /*@ helper @*/ void sift(int x) {
        int pos = last - 1;
        int k = 0;
        /*@ loop_invariant 0 <= k && k <= ns && first <= pos && pos < last && a[pos] == x;
          @ loop_invariant (\forall int j; 0 <= j && j < ns; first <= s[j] && s[j] < last);
          @ loop_invariant (\forall int j, l; 0 <= j && j < l && l < ns; s[l] + (l - j) <= s[j]);
          @ loop_invariant (\forall int j; 0 <= j && j < k; pos < s[j] && x < a[s[j]]);
          @ loop_invariant (\forall int j; k <= j && j < ns; s[j] < pos);
          @ loop_invariant (\forall int j; 0 <= j && j < ns;
          @              (\forall int i; first <= i && i < last && i != pos;
          @                  (i < s[j] ==> a[i] <= a[s[j]]) && (s[j] < i ==> a[s[j]] <= a[i])));
          @ assignable a[*], s[*];
          @ decreases ns - k;
          @*/
        while (k < ns && a[s[k]] > x) {
            int k1 = k + 1;
            pos = siftStep(k, k1, pos, x);
            k = k1;
        }
        siftDone(k, pos, x);
    }

    /*@ private normal_behavior
      @   requires a != null && s != null && a != s && s.length == a.length;
      @   requires 0 <= first && first <= last && last <= a.length;
      @   requires 0 <= k && k <= ns && ns <= last - first && first <= pos && pos < last && a[pos] == x;
      @   requires k == ns || a[s[k]] <= x;
      @   requires (\forall int j; 0 <= j && j < ns; first <= s[j] && s[j] < last);
      @   requires (\forall int j, l; 0 <= j && j < l && l < ns; s[l] + (l - j) <= s[j]);
      @   requires (\forall int j; 0 <= j && j < k; pos < s[j] && x < a[s[j]]);
      @   requires (\forall int j; k <= j && j < ns; s[j] < pos);
      @   requires (\forall int j; 0 <= j && j < ns;
      @              (\forall int i; first <= i && i < last && i != pos;
      @                  (i < s[j] ==> a[i] <= a[s[j]]) && (s[j] < i ==> a[s[j]] <= a[i])));
      @   ensures \invariant_for(this);
      @   assignable \strictly_nothing;
      @*/
    private /*@ helper @*/ void siftDone(int k, int pos, int x) {
        if (k < ns) {
            orderAt(s[k], pos);
        }
        //@ assert (\forall int j; k <= j && j < ns; a[s[j]] <= x);
    }

    /*@ private normal_behavior
      @   requires a != null && s != null && a != s && s.length == a.length;
      @   requires 0 <= first && first <= last && last <= a.length;
      @   requires 0 <= k && k < ns && ns <= last - first && first <= pos && pos < last && a[pos] == x;
      @   requires a[s[k]] > x && k1 == k + 1;
      @   requires (\forall int j; 0 <= j && j < ns; first <= s[j] && s[j] < last);
      @   requires (\forall int j, l; 0 <= j && j < l && l < ns; s[l] + (l - j) <= s[j]);
      @   requires (\forall int j; 0 <= j && j < k; pos < s[j] && x < a[s[j]]);
      @   requires (\forall int j; k <= j && j < ns; s[j] < pos);
      @   requires (\forall int j; 0 <= j && j < ns;
      @              (\forall int i; first <= i && i < last && i != pos;
      @                  (i < s[j] ==> a[i] <= a[s[j]]) && (s[j] < i ==> a[s[j]] <= a[i])));
      @   ensures \result == \old(s[k]) && first <= \result && \result < last && a[\result] == x;
      @   ensures (\forall int j; 0 <= j && j < ns; first <= s[j] && s[j] < last);
      @   ensures (\forall int j, l; 0 <= j && j < l && l < ns; s[l] + (l - j) <= s[j]);
      @   ensures (\forall int j; 0 <= j && j < k1; \result < s[j] && x < a[s[j]]);
      @   ensures (\forall int j; k1 <= j && j < ns; s[j] < \result);
      @   ensures (\forall int j; 0 <= j && j < ns;
      @              (\forall int i; first <= i && i < last && i != \result;
      @                  (i < s[j] ==> a[i] <= a[s[j]]) && (s[j] < i ==> a[s[j]] <= a[i])));
      @   assignable a[*], s[*];
      @*/
    private /*@ helper @*/ int siftStep(int k, int k1, int pos, int x) {
        int sp = s[k];
        //@ assert (\forall int i; first <= i && i < last && i != pos; (i < sp ==> a[i] <= a[sp]) && (sp < i ==> a[sp] <= a[i]));
        if (sp + 1 != pos) {
            orderAt(sp + 1, pos);
        }
        pivotsDistinct(k);
        //@ assert 0 < k ==> sp + 2 <= s[k - 1];
        //@ assert (\forall int j; 0 <= j && j < k; sp + 1 + (k - j) <= s[j]);
        swap(pos, sp + 1);
        swap(sp, sp + 1);
        s[k] = sp + 1;
        return sp;
    }

    /*@ public normal_behavior
      @   requires first < last;
      @   ensures last - first == \old(last - first) - 1;
      @   ensures (\forall int i; first <= i && i < last; \result <= a[i]);
      @   assignable a[*], first, s[*], ns, state;
      @ also
      @ public exceptional_behavior
      @   requires first == last;
      @   signals_only IllegalArgumentException;
      @   assignable \nothing;
      @*/
    public int pop() {
        if (first == last) {
            throw new IllegalArgumentException("empty");
        }
        /*@ loop_invariant \invariant_for(this);
          @ loop_invariant first < last && last == \old(last) && first == \old(first);
          @ assignable a[*], s[*], ns, state;
          @ decreases (ns == 0 ? last : s[ns - 1]) - first;
          @*/
        while (ns == 0 || s[ns - 1] != first) {
            int hi = ns == 0 ? last : s[ns - 1];
            int pidx = first + randomIndex(hi - first);
            pivotFacts();
            int p = partition(hi, pidx);
            pushPivot(p);
        }
        return removeMin();
    }

    /*@ private normal_behavior
      @   requires 0 < ns && s[ns - 1] == first;
      @   ensures first == \old(first) + 1 && last == \old(last);
      @   ensures (\forall int i; first <= i && i < last; \result <= a[i]);
      @   assignable first, ns;
      @*/
    private int removeMin() {
        pivotFacts();
        int x = a[first];
        //@ assert (\forall int i; first < i && i < last; x <= a[i]);
        first++;
        ns--;
        return x;
    }

    /*@ private normal_behavior
      @   ensures 0 < ns ==> (\forall int k; 0 <= k && k < ns;
      @       s[ns - 1] <= s[k] && a[s[ns - 1]] <= a[s[k]]);
      @   ensures 0 < ns ==> (\forall int k; 0 <= k && k < ns - 1; s[ns - 1] < s[k]);
      @   ensures 0 < ns ==> (\forall int i; first <= i && i < s[ns - 1]; a[i] <= a[s[ns - 1]]);
      @   ensures 0 < ns ==> (\forall int i; s[ns - 1] < i && i < last; a[s[ns - 1]] <= a[i]);
      @   assignable \strictly_nothing;
      @*/
    private void pivotFacts() {
    }

    /*@ private normal_behavior
      @   requires s != null && a != null && 0 <= ns && ns <= s.length;
      @   requires (\forall int j; 0 <= j && j < ns; 0 <= s[j] && s[j] < a.length);
      @   requires first <= i && i < last && last <= a.length && i != pos;
      @   requires (\forall int j; 0 <= j && j < ns;
      @     (\forall int i0; first <= i0 && i0 < last && i0 != pos;
      @         (i0 < s[j] ==> a[i0] <= a[s[j]]) && (s[j] < i0 ==> a[s[j]] <= a[i0])));
      @   ensures (\forall int j; 0 <= j && j < ns; (i < s[j] ==> a[i] <= a[s[j]]) && (s[j] < i ==> a[s[j]] <= a[i]));
      @   assignable \strictly_nothing;
      @*/
    private /*@ helper @*/ void orderAt(int i, int pos) {
    }

    /*@ private normal_behavior
      @   requires s != null && 0 <= k && k < ns && ns <= s.length;
      @   requires (\forall int j, l; 0 <= j && j < l && l < ns; s[l] + (l - j) <= s[j]);
      @   ensures (\forall int j; 0 <= j && j < k; s[k] + (k - j) <= s[j]);
      @   ensures (\forall int j; k < j && j < ns; s[j] + (j - k) <= s[k]);
      @   ensures (\forall int j; 0 <= j && j < ns && j != k; s[j] != s[k]);
      @   assignable \strictly_nothing;
      @*/
    private /*@ helper @*/ void pivotsDistinct(int k) {
    }

    /*@ private normal_behavior
      @   requires first <= pidx && pidx < hi && hi <= last;
      @   requires hi == (ns == 0 ? last : s[ns - 1]);
      @   requires (\forall int k; 0 <= k && k < ns; hi <= s[k] && a[hi] <= a[s[k]]);
      @   requires ns > 0 ==> (\forall int i; first <= i && i < hi; a[i] <= a[hi]);
      @   requires ns > 0 ==> (\forall int i; hi < i && i < last; a[hi] <= a[i]);
      @   ensures first <= \result && \result < hi;
      @   ensures (\forall int i; first <= i && i < \result; a[i] <= a[\result]);
      @   ensures (\forall int i; \result < i && i < last; a[\result] <= a[i]);
      @   assignable a[*];
      @*/
    private int partition(int hi, int pidx) {
        swap(pidx, hi - 1);
        int store = lomuto(hi);
        swap(store, hi - 1);
        return store;
    }

    /*@ private normal_behavior
      @   requires a != null && 0 <= first && first < hi && hi <= last && last <= a.length;
      @   requires hi < last ==> (\forall int i; first <= i && i < hi; a[i] <= a[hi]);
      @   ensures first <= \result && \result < hi;
      @   ensures (\forall int i; first <= i && i < \result; a[i] < a[hi - 1]);
      @   ensures (\forall int i; \result <= i && i < hi - 1; a[hi - 1] <= a[i]);
      @   ensures hi < last ==> (\forall int i; first <= i && i < hi; a[i] <= a[hi]);
      @   ensures (\forall int q; 0 <= q && q < a.length && (q < first || hi - 1 <= q); a[q] == \old(a[q]));
      @   assignable a[*];
      @*/
    private /*@ helper @*/ int lomuto(int hi) {
        int pv = a[hi - 1];
        int store = first;
        /*@ loop_invariant first <= store && store <= j && j <= hi - 1;
          @ loop_invariant (\forall int i; first <= i && i < store; a[i] < pv);
          @ loop_invariant (\forall int i; store <= i && i < j; pv <= a[i]);
          @ loop_invariant hi < last ==> (\forall int i; first <= i && i < hi; a[i] <= a[hi]);
          @ loop_invariant (\forall int q; 0 <= q && q < a.length && (q < first || hi - 1 <= q); a[q] == \old(a[q]));
          @ assignable a[*];
          @ decreases hi - 1 - j;
          @*/
        for (int j = first; j < hi - 1; j++) {
            if (a[j] < pv) {
                swap(store, j);
                store++;
            }
        }
        return store;
    }

    /*@ private normal_behavior
      @   requires first <= p && p < (ns == 0 ? last : s[ns - 1]);
      @   requires (\forall int i; first <= i && i < p; a[i] <= a[p]);
      @   requires (\forall int i; p < i && i < last; a[p] <= a[i]);
      @   ensures ns == \old(ns) + 1 && s[ns - 1] == p;
      @   ensures (\forall int k; 0 <= k && k < \old(ns); s[k] == \old(s[k]));
      @   assignable s[*], ns;
      @*/
    private void pushPivot(int p) {
        //@ assert 0 < ns ==> s[ns - 1] + (ns - 1) <= s[0];
        //@ assert 0 < ns ==> (\forall int k; 0 <= k && k < ns; s[ns - 1] + (ns - 1 - k) <= s[k]);
        s[ns] = p;
        ns++;
    }

    /*@ private normal_behavior
      @   requires last == a.length && last - first < Integer.MAX_VALUE / 4;
      @   ensures last < a.length && last - first == \old(last - first);
      @   assignable a, s, first, last;
      @*/
    private void grow() {
        int n = last - first;
        int[] b = new int[2 * n + INIT_CAP];
        int[] t = new int[2 * n + INIT_CAP];
        /*@ loop_invariant 0 <= i && i <= n && b.length == 2 * n + INIT_CAP
          @   && (\forall int q; 0 <= q && q < i; b[q] == a[first + q]);
          @ assignable b[*];
          @ decreases n - i;
          @*/
        for (int i = 0; i < n; i++) {
            b[i] = a[first + i];
        }
        /*@ loop_invariant 0 <= k && k <= ns && t.length == 2 * n + INIT_CAP
          @   && (\forall int j; 0 <= j && j < k; t[j] == s[j] - first);
          @ assignable t[*];
          @ decreases ns - k;
          @*/
        for (int k = 0; k < ns; k++) {
            t[k] = s[k] - first;
        }
        a = b;
        s = t;
        last = n;
        first = 0;
    }

    /*@ private normal_behavior
      @   requires a != null && 0 <= first && first <= last && last <= a.length;
      @   requires first <= i && i < last && first <= j && j < last;
      @   ensures a[i] == \old(a[j]) && a[j] == \old(a[i]);
      @   ensures (\forall int q; 0 <= q && q < a.length && q != i && q != j; a[q] == \old(a[q]));
      @   assignable a[i], a[j];
      @*/
    private /*@ helper @*/ void swap(int i, int j) {
        int t = a[i];
        a[i] = a[j];
        a[j] = t;
    }

    /*@ private normal_behavior
      @   requires 1 <= len;
      @   ensures 0 <= \result && \result < len;
      @   assignable state;
      @*/
    private int randomIndex(int len) {
        state = state * RNG_MULT + RNG_ADD;
        int r = (int) (state >>> 33);
        int m = r % len;
        if (m < 0) {
            m = m + len;
        }
        return m;
    }
}
