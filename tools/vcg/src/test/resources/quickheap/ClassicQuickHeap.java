// VCG-adapted copy of the KeY-verified ClassicQuickHeap (quickheap-java,
// edu.kit.quickheap.ClassicQuickHeap): every callable below verifies with the
// jmltk VCG in UNBOUNDED mode (mathematical integers, KeY's default integer
// semantics) with loop invariants and contract calls, see
// `ClassicQuickHeapVcgTest`. The code and the specification are the original's
// (ghost sequence, model methods, assignable ranges, permutation contracts),
// except where the VCG does not model a KeY construct yet:
//  - `\fresh`, `accessible \inv` and the no-argument constructor
//    (`this(DEFAULT_SEED)`) are dropped;
//  - `Math.floorMod(r, len)` is written out as `r % len` plus a sign fix (the
//    VCG has no library model for it).
public final class ClassicQuickHeap {

    /** Initial capacity of the element array. */
    static final int INIT_CAP = 16;

    private static final long RNG_MULT = 6364136223846793005L;
    private static final long RNG_ADD = 1442695040888963407L;

    /** Element storage; the live elements are {@code a[first..last)}. */
    /*@ spec_public @*/ private int[] a;
    /*@ spec_public @*/ private int first;
    /*@ spec_public @*/ private int last;
    /** Pivot positions; {@code s[0..ns)} is live and strictly decreasing. */
    /*@ spec_public @*/ private int[] s;
    /*@ spec_public @*/ private int ns;
    /** State of the seeded LCG pivot source. */
    /*@ spec_public @*/ private long state;
    /** Abstract contents (verification only): the live elements in array order. */
    //@ public ghost \seq elems;

    /*@ public invariant a != null && s != null && a != s;
      @ public invariant 0 <= first && first <= last && last <= a.length;
      @ public invariant s.length == a.length && 0 <= ns && ns <= last - first;
      @ public invariant (\forall int k; 0 <= k && k < ns; first <= s[k] && s[k] < last);
      @ public invariant (\forall int k, l; 0 <= k && k < l && l < ns; s[l] + (l - k) <= s[k]);
      @ public invariant (\forall int k; 0 <= k && k < ns;
      @     (\forall int i; first <= i && i < last;
      @         (i < s[k] ==> a[i] <= a[s[k]]) && (s[k] < i ==> a[s[k]] <= a[i])));
      @ public invariant elems.length == last - first && (\forall int q; first <= q && q < last; (\bigint) elems[q - first] == a[q] && elems[q - first] == a[q]);
      @*/

    /** Constructs an empty heap whose pivot sequence is seeded with {@code seed}. */
    /*@ public normal_behavior
      @   ensures elems == \seq_empty;
      @*/
    public ClassicQuickHeap(long seed) {
        a = new int[INIT_CAP];
        s = new int[INIT_CAP];
        first = 0;
        last = 0;
        ns = 0;
        state = seed;
        //@ set elems = \seq_empty;
    }

    /** Returns the number of stored elements. */
    /*@ public normal_behavior
      @   ensures \result == elems.length;
      @   assignable \strictly_nothing;
      @*/
    public int size() {
        return last - first;
    }

    /** Returns {@code true} iff the heap holds no elements. */
    /*@ public normal_behavior
      @   ensures \result <==> elems.length == 0;
      @   assignable \strictly_nothing;
      @*/
    public boolean isEmpty() {
        return first == last;
    }

    /** Inserts {@code x}. */
    /*@ public normal_behavior
      @   requires elems.length < Integer.MAX_VALUE / 4;
      @   ensures \dl_seqPerm(elems, \seq_concat(\old(elems), \seq_singleton(x)));
      @   assignable a, a[*], first, last, s, s[*], elems;
      @*/
    public void push(int x) {
        if (last == a.length) {
            grow();
        }
        a[last] = x;
        last++;
        //@ set elems = \seq_concat(elems, \seq_singleton(x));
        sift(x);
    }

    /*@ // Verification-only predicates. Opaque atoms across heap changes (siftStep's
      @ // post matches the sift loop invariant syntactically); unfolded where needed.
      @
      @ // The ghost sequence is the live region, element by element.
      @ private model boolean coupled() {
      @   return elems.length == last - first
      @       && (\forall int q; first <= q && q < last;
      @              (\bigint) elems[q - first] == a[q] && elems[q - first] == a[q]);
      @ }
      @
      @ // Sift loop state: x sits at pos and has passed pivots 0..k-1; the pivot ordering
      @ // holds for every slot except pos.
      @ private model boolean siftInv(\bigint k, \bigint pos, int x) {
      @   return (\forall int j; 0 <= j && j < ns; first <= s[j] && s[j] < last)
      @       && (\forall int j, l; 0 <= j && j < l && l < ns; s[l] + (l - j) <= s[j])
      @       && (\forall int j; 0 <= j && j < k; pos < s[j] && x < a[s[j]])
      @       && (\forall int j; k <= j && j < ns; s[j] < pos)
      @       && (\forall int j; 0 <= j && j < ns;
      @              (\forall int i; first <= i && i < last && i != pos;
      @                  (i < s[j] ==> a[i] <= a[s[j]]) && (s[j] < i ==> a[s[j]] <= a[i])));
      @ }
      @*/

    /**
     * Restores the pivot ordering after {@code x} was appended at {@code last - 1}: moves
     * {@code x} left past every pivot greater than it (see {@link #siftStep}).
     */
    /*@ private normal_behavior
      @   requires a != null && s != null && a != s && s.length == a.length;
      @   requires 0 <= first && first < last && last <= a.length;
      @   requires 0 <= ns && ns < last - first && a[last - 1] == x;
      @   requires coupled() && siftInv(0, last - 1, x);
      @   ensures \invariant_for(this);
      @   ensures \dl_seqPerm(elems, \old(elems));
      @   assignable a[first .. last - 1], s[0 .. ns - 1], elems;
      @*/
    private /*@ helper @*/ void sift(int x) {
        int pos = last - 1;
        int k = 0;
        /*@ loop_invariant 0 <= k && k <= ns && first <= pos && pos < last && a[pos] == x;
          @ loop_invariant coupled() && siftInv(k, pos, x);
          @ loop_invariant \dl_seqPerm(elems, \old(elems));
          @ assignable a[first .. last - 1], s[0 .. ns - 1], elems;
          @ decreases ns - k;
          @*/
        while (k < ns && a[s[k]] > x) {
            int k1 = k + 1;
            pos = siftStep(k, k1, pos, x);
            k = k1;
        }
        siftDone(k, pos, x);
    }

    /** Verification lemma (no code): the sift loop's exit state is a fully ordered heap. */
    /*@ private normal_behavior
      @   requires a != null && s != null && a != s && s.length == a.length;
      @   requires 0 <= first && first <= last && last <= a.length;
      @   requires 0 <= k && k <= ns && ns <= last - first && first <= pos && pos < last && a[pos] == x;
      @   requires k == ns || a[s[k]] <= x;
      @   requires coupled() && siftInv(k, pos, x);
      @   ensures \invariant_for(this);
      @   assignable \strictly_nothing;
      @*/
    private /*@ helper @*/ void siftDone(int k, int pos, int x) {
        if (k < ns) {
            orderAt(s[k], pos);
        }
        //@ assert (\forall int j; k <= j && j < ns; a[s[j]] <= x);
    }

    /**
     * One step of {@link #push}: {@code x} (at {@code pos}) is smaller than pivot {@code k}
     * (at {@code sp = s[k]}, left of {@code pos}), so the pivot moves one slot right and
     * {@code x} takes its old slot.
     */
    /*@ private normal_behavior
      @   requires a != null && s != null && a != s && s.length == a.length;
      @   requires 0 <= first && first <= last && last <= a.length;
      @   requires 0 <= k && k < ns && ns <= last - first && first <= pos && pos < last && a[pos] == x;
      @   requires a[s[k]] > x && k1 == k + 1;
      @   requires coupled() && siftInv(k, pos, x);
      @   ensures \result == \old(s[k]) && first <= \result && \result < last && a[\result] == x;
      @   ensures coupled() && siftInv(k1, \result, x);
      @   ensures elems == \dl_seqSwap(\dl_seqSwap(\old(elems), pos - first, \result + 1 - first), \result - first, \result + 1 - first);
      @   assignable a[first .. last - 1], s[k], elems;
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

    /**
     * Removes and returns a minimal element.
     *
     * @throws IllegalArgumentException if the heap is empty
     */
    /*@ public normal_behavior
      @   requires elems.length > 0;
      @   requires first < last; // implied by the invariant; closes the empty branch at once
      @   ensures \dl_seqPerm(\old(elems), \seq_concat(\seq_singleton(\result), elems));
      @   ensures (\forall int i; 0 <= i && i < elems.length; \result <= (\bigint) elems[i]);
      @   assignable a[*], first, s[*], ns, state, elems;
      @ also
      @ public exceptional_behavior
      @   requires elems.length == 0;
      @   signals_only IllegalArgumentException;
      @   signals (IllegalArgumentException e) elems == \old(elems);
      @   assignable \nothing;
      @*/
    public int pop() {
        if (first == last) {
            throw new IllegalArgumentException("empty");
        }
        /*@ loop_invariant \invariant_for(this);
          @ loop_invariant first < last && last == \old(last) && first == \old(first);
          @ loop_invariant \dl_seqPerm(\old(elems), elems);
          @ assignable a[*], s[*], ns, state, elems;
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

    /** Removes the pivot at {@code first}, which is a minimum, and returns it. */
    /*@ private normal_behavior
      @   requires 0 < ns && s[ns - 1] == first;
      @   ensures \old(elems) == \seq_concat(\seq_singleton(\result), elems);
      @   ensures (\forall int i; 0 <= i && i < elems.length; \result <= (\bigint) elems[i]);
      @   assignable first, ns, elems;
      @*/
    private int removeMin() {
        pivotFacts();
        contentsAsSeq();
        int x = a[first];
        //@ assert (\forall int i; first < i && i < last; x <= a[i]);
        //@ assert elems == \seq_concat(\seq_singleton(x), (\seq_def int q; first + 1; last; a[q]));
        //@ set elems = (\seq_def int q; first + 1; last; a[q]);
        first++;
        ns--;
        return x;
    }

    /**
     * Verification lemma (no code): consequences of the class invariant about the leftmost
     * pivot {@code s[ns-1]}, each a single instance of an invariant quantifier.
     */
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

    /** Verification lemma (no code): {@code push}'s ordering, instantiated at index {@code i}. */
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

    /** Verification lemma (no code): pivots left of {@code k} lie right of it and vice versa. */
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

    /** Verification lemma (no code): the coupling invariant as one sequence equation. */
    /*@ private normal_behavior
      @   ensures elems == (\seq_def int q; first; last; a[q]);
      @   assignable \strictly_nothing;
      @*/
    private void contentsAsSeq() {
    }

    /**
     * Partitions the bottom segment {@code a[first..hi)} around {@code a[pidx]} and returns the
     * pivot's final position {@code p}: afterwards {@code a[first..p) <= a[p] <= a(p..last)}.
     */
    /*@ private normal_behavior
      @   requires first <= pidx && pidx < hi && hi <= last;
      @   requires hi == (ns == 0 ? last : s[ns - 1]);
      @   requires (\forall int k; 0 <= k && k < ns; hi <= s[k] && a[hi] <= a[s[k]]);
      @   requires ns > 0 ==> (\forall int i; first <= i && i < hi; a[i] <= a[hi]);
      @   requires ns > 0 ==> (\forall int i; hi < i && i < last; a[hi] <= a[i]);
      @   ensures first <= \result && \result < hi;
      @   ensures (\forall int i; first <= i && i < \result; a[i] <= a[\result]);
      @   ensures (\forall int i; \result < i && i < last; a[\result] <= a[i]);
      @   ensures \dl_seqPerm(\old(elems), elems);
      @   assignable a[first .. hi - 1], elems;
      @*/
    private int partition(int hi, int pidx) {
        swap(pidx, hi - 1);
        int store = lomuto(hi);
        swap(store, hi - 1);
        return store;
    }

    /**
     * Lomuto scan of {@code a[first..hi-1)} against the pivot value parked at {@code a[hi-1]}:
     * returns {@code store} with {@code a[first..store) < pivot <= a[store..hi-1)}. Local
     * reasoning only ({@code helper}): the class invariant is re-established by
     * {@link #partition}.
     */
    /*@ private normal_behavior
      @   requires a != null && 0 <= first && first < hi && hi <= last && last <= a.length;
      @   requires elems.length == last - first && (\forall int q; first <= q && q < last; (\bigint) elems[q - first] == a[q] && elems[q - first] == a[q]);
      @   requires hi < last ==> (\forall int i; first <= i && i < hi; a[i] <= a[hi]);
      @   ensures first <= \result && \result < hi;
      @   ensures (\forall int i; first <= i && i < \result; a[i] < a[hi - 1]);
      @   ensures (\forall int i; \result <= i && i < hi - 1; a[hi - 1] <= a[i]);
      @   ensures hi < last ==> (\forall int i; first <= i && i < hi; a[i] <= a[hi]);
      @   ensures (\forall int q; hi - 1 <= q && q < last; (\bigint) elems[q - first] == \old(a[q]));
      @   ensures elems.length == last - first && (\forall int q; first <= q && q < last; (\bigint) elems[q - first] == a[q] && elems[q - first] == a[q]);
      @   ensures \dl_seqPerm(\old(elems), elems);
      @   assignable a[first .. hi - 2], elems;
      @*/
    private /*@ helper @*/ int lomuto(int hi) {
        int pv = a[hi - 1];
        int store = first;
        /*@ loop_invariant first <= store && store <= j && j <= hi - 1;
          @ loop_invariant (\forall int i; first <= i && i < store; a[i] < pv);
          @ loop_invariant (\forall int i; store <= i && i < j; pv <= a[i]);
          @ loop_invariant hi < last ==> (\forall int i; first <= i && i < hi; a[i] <= a[hi]);
          @ loop_invariant elems.length == last - first && (\forall int q; first <= q && q < last; (\bigint) elems[q - first] == a[q] && elems[q - first] == a[q]);
          @ loop_invariant \dl_seqPerm(\old(elems), elems);
          @ assignable a[first .. hi - 2], elems;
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

    /** Pushes a new leftmost pivot position {@code p}. */
    /*@ private normal_behavior
      @   requires first <= p && p < (ns == 0 ? last : s[ns - 1]);
      @   requires (\forall int i; first <= i && i < p; a[i] <= a[p]);
      @   requires (\forall int i; p < i && i < last; a[p] <= a[i]);
      @   ensures ns == \old(ns) + 1 && s[ns - 1] == p;
      @   ensures (\forall int k; 0 <= k && k < \old(ns); s[k] == \old(s[k]));
      @   assignable s[ns], ns;
      @*/
    private void pushPivot(int p) {
        //@ assert 0 < ns ==> s[ns - 1] + (ns - 1) <= s[0];
        //@ assert 0 < ns ==> (\forall int k; 0 <= k && k < ns; s[ns - 1] + (ns - 1 - k) <= s[k]);
        s[ns] = p;
        ns++;
    }

    /**
     * Moves the live elements to the front of larger arrays, shifting the pivot positions by
     * {@code -first}.
     */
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

    /** Swaps two live elements. */
    /*@ private normal_behavior
      @   requires a != null && 0 <= first && first <= last && last <= a.length;
      @   requires first <= i && i < last && first <= j && j < last;
      @   requires elems.length == last - first && (\forall int q; first <= q && q < last; (\bigint) elems[q - first] == a[q] && elems[q - first] == a[q]);
      @   ensures a[i] == \old(a[j]) && a[j] == \old(a[i]);
      @   ensures elems == \dl_seqSwap(\old(elems), i - first, j - first);
      @   ensures elems.length == last - first && (\forall int q; first <= q && q < last; (\bigint) elems[q - first] == a[q] && elems[q - first] == a[q]);
      @   assignable a[i], a[j], elems;
      @*/
    private /*@ helper @*/ void swap(int i, int j) {
        int t = a[i];
        a[i] = a[j];
        a[j] = t;
        //@ set elems = \dl_seqSwap(elems, i - first, j - first);
    }

    /**
     * Random index in {@code [0, len)}: an LCG step on {@link #state}, then the upper 31 bits
     * reduced into range.
     */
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
