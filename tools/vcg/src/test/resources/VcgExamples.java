public class VcgExamples {

    //@ requires x >= 0;
    //@ ensures \result >= 0;
    public int abs(int x) {
        if (x >= 0) {
            return x;
        } else {
            return -x;
        }
    }

    //@ requires x >= 0;
    //@ ensures \result >= x + 2;
    public int buggy(int x) {
        return x + 1;
    }

    // regression: when a loop is handled via its invariant, the return/break/continue
    // flags are havoced on the loop-exit path; they must be tied to "the body did
    // not return" — otherwise the post-loop `return -1` is treated as optional and
    // `\result` stays at its pre-loop value (`ensures \result == -1` → falsifiable)
    //@ requires n >= 0;
    //@ ensures \result == -1;
    public int loopNoReturn(int n) {
        int i = 0;
        //@ maintaining 0 <= i && i <= n;
        //@ decreasing n - i;
        while (i < n) {
            i = i + 1;
        }
        return -1;
    }

    //@ requires n >= 0 && n <= 5;
    //@ ensures \result >= 0;
    public int sumBounded(int n) {
        int s = 0;
        int i = 0;
        while (i < n) {
            s = s + i;
            i = i + 1;
        }
        return s;
    }

    //@ requires n >= 0;
    //@ ensures \result >= 0;
    public int sumInvariant(int n) {
        int s = 0;
        int i = 0;
        //@ maintaining 0 <= i && i <= n && s >= 0;
        //@ decreasing n - i;
        while (i < n) {
            s = s + i;
            i = i + 1;
        }
        return s;
    }

    //@ requires n >= 0;
    //@ ensures \result == 0 || \result == 1;
    public int loopContractBreak(int n) {
        int i = 0;
        int r = 0;
        //@ maintaining 0 <= i && i <= n && r == 0;
        //@ decreasing n - i;
        //@ breaks () r == 1;
        while (i < n) {
            if (i == n - 1) {
                r = 1;
                break;
            }
            i = i + 1;
        }
        return r;
    }

    //@ requires x >= 0;
    //@ ensures \result >= 1;
    public int useInc(int x) {
        return inc(x);
    }

    //@ requires x >= 0;
    //@ ensures \result > x;
    public int inc(int x) {
        return x + 1;
    }

    //@ requires x >= 0 && x <= 100;
    //@ ensures \result == x + 1;
    public int useIncInline(int x) {
        return inc(x);
    }

    int counter;

    //@ requires n >= 0;
    //@ ensures counter == n;
    public int countUp(int n) {
        counter = 0;
        int i = 0;
        //@ maintaining 0 <= i && i <= n && counter == i;
        //@ decreasing n - i;
        while (i < n) {
            counter = counter + 1;
            i = i + 1;
        }
        return counter;
    }

    //@ requires x != 0;
    //@ ensures \result == 1;
    public int divideByItselfWithTry(int x) {
        int r = 0;
        try {
            r = x / x;
        } catch (ArithmeticException e) {
            r = 0;
        }
        if (r == 1) {
            return 1;
        } else {
            return 0;
        }
    }

    //@ requires a != null && a.length >= 1;
    //@ ensures a[0] == 7;
    public int storeFirst(int[] a, int v) {
        a[0] = 7;
        return a[0];
    }

    static class Box {
        int value;

        //@ assigns value;
        //@ ensures value == 42;
        public void bumpBoxValue() {
            this.value = 42;
        }
    }

    //@ requires b != null;
    //@ ensures \result == 5 && b.value == 5;
    public int setBox(Box b) {
        b.value = 5;
        return b.value;
    }

    // `\old(b.value)` must read the *pre*-state: the field map is declared lazily by
    // the requires clause, every later version is created by the body write, so the
    // pre-state is the base (un-versioned) map. Dropping it from the `\old` view made
    // the postcondition a tautology and silently proved the false claim.
    //@ requires b != null && b.value == 0;
    //@ ensures b.value == \old(b.value);
    public void oldReceiverFieldClaimUnchanged(Box b) {
        b.value = 5;
    }

    // the genuine `\old` case: the body never writes the field, so both views read
    // the same (base) map and the claim is satisfied
    //@ requires b != null && b.value == 0;
    //@ ensures b.value == 0 && b.value == \old(b.value);
    public void readReceiverFieldUnchanged(Box b) {
        int x = b.value;
    }

    // a field write through a receiver that is not an environment key: the store
    // must land in the same identity-keyed field map the read selects from
    //@ requires pts != null && pts.length >= 1 && pts[0] != null;
    //@ ensures pts[0].value == 5;
    public void storeThroughArrayElement(Box[] pts) {
        pts[0].value = 5;
    }

    // ... and the postcondition must not degenerate into a tautology
    //@ requires pts != null && pts.length >= 1 && pts[0] != null && pts[0].value == 0;
    //@ ensures pts[0].value == \old(pts[0].value);
    public void storeThroughArrayElementClaimUnchanged(Box[] pts) {
        pts[0].value = 5;
    }

    // a heap write that only a catch body performs must survive the post-try merge
    //@ requires b != null;
    //@ ensures b.value == \old(b.value);
    public void writeInCatch(Box b) {
        try {
            throw new IllegalStateException();
        } catch (IllegalStateException e) {
            b.value = 5;
        }
    }

    //@ requires b != null;
    //@ ensures b.value == 5;
    public void writeInCatchValue(Box b) {
        try {
            throw new IllegalStateException();
        } catch (IllegalStateException e) {
            b.value = 5;
        }
    }

    //@ requires a != null && a.length >= 3 && i >= 0 && i < a.length;
    public void fillFrom(int[] a, int i, int value) {
        while (i < a.length) {
            a[i] = value;
            i = i + 1;
        }
    }

    //@ requires a != null && (\forall int j; 0 <= j && j < a.length; a[j] >= 0);
    //@ ensures \result >= 0;
    public int sumArray(int[] a) {
        int s = 0;
        int i = 0;
        //@ maintaining 0 <= i && i <= a.length && s >= 0;
        //@ decreasing a.length - i;
        while (i < a.length) {
            s = s + a[i];
            i = i + 1;
        }
        return s;
    }

    //@ requires a != null && a.length <= 4 && (\forall int i; 0 <= i && i < a.length - 1; a[i] <= a[i + 1]);
    //@ ensures \result == -1 || (0 <= \result && \result < a.length && a[\result] == key);
    public int binarySearch(int[] a, int key) {
        int lo = 0;
        int hi = a.length - 1;
        while (lo <= hi) {
            int mid = lo + (hi - lo) / 2;
            if (a[mid] == key) {
                return mid;
            } else if (a[mid] < key) {
                lo = mid + 1;
            } else {
                hi = mid - 1;
            }
        }
        return -1;
    }

    // KeY's classic binary search (key.core.testgen/.../BinarySearch.java), verified
    // through the loop's invariant: a `return` inside the loop body plus post-loop
    // `return -1` is the exact shape that exposed the loop-exit return-flag bug
    //@ requires a != null &&
    //@     (\forall int x; (\forall int y; 0 <= x && x < y && y < a.length; a[x] <= a[y]));
    //@ ensures ((\exists int x; 0 <= x && x < a.length; a[x] == v) ? a[\result] == v : \result == -1);
    static int binarySearchInv(int[] a, int v) {
        int l = 0;
        int r = a.length - 1;
        if (a.length == 0) return -1;
        if (a.length == 1) return a[0] == v ? 0 : -1;
        //@ maintaining 0 <= l && l < r && r < a.length
        //@           && (\forall int x; 0 <= x && x < l; a[x] < v)
        //@           && (\forall int x; r < x && x < a.length; v < a[x]);
        //@ decreasing r - l;
        while (r > l + 1) {
            int mid = (l + r) / 2;
            if (a[mid] == v) {
                return mid;
            } else if (a[mid] > v) {
                r = mid;
            } else {
                l = mid;
            }
        }
        if (a[l] == v) return l;
        if (a[r] == v) return r;
        return -1;
    }

    int sumResult;
    int maxResult;

    //@ requires a != null && a.length >= 1 && (\forall int i; 0 <= i && i < a.length; a[i] >= 0);
    //@ ensures sumResult >= 0 && maxResult >= 0;
    public void sumAndMax(int[] a) {
        int s = 0;
        int m = 0;
        int i = 0;
        //@ maintaining 0 <= i && i <= a.length && s >= 0 && m >= 0;
        //@ decreasing a.length - i;
        while (i < a.length) {
            s = s + a[i];
            if (a[i] > m) {
                m = a[i];
            }
            i = i + 1;
        }
        sumResult = s;
        maxResult = m;
    }

    //@ ensures counter == 1;
    public void callIncCounter() {
        counter = 0;
        incCounter();
    }

    public void incCounter() {
        counter = counter + 1;
    }

    int fieldV;

    //@ requires fieldV == 0;
    //@ ensures fieldV == 42;
    public void callBumpFieldTo42() {
        fieldV = 0;
        bumpFieldTo42();
    }

    //@ assigns fieldV;
    //@ ensures fieldV == 42;
    public void bumpFieldTo42() {
        fieldV = 42;
    }

    //@ requires true;
    //@ ensures fieldV == 5;
    public void callBumpFieldThenCheck() {
        fieldV = 1;
        bumpField();
    }

    //@ assigns fieldV;
    //@ ensures fieldV == 7;
    public void bumpField() {
        fieldV = 7;
    }

    Box box;

    //@ requires box != null;
    //@ ensures box.value == 42;
    public void callBumpBoxValue() {
        box.value = 1;
        box.bumpBoxValue();
    }

    //@ requires box != null;
    //@ ensures box.value == 42;
    public void callBumpBoxValueInline() {
        box.value = 1;
        box.bumpBoxValue();
    }

    //@ requires a != null;
    public int storeUnchecked(int[] a, int i, int v) {
        a[i] = v;
        return a[0];
    }

    //@ requires true;
    public int divUnsafe(int x, int y) {
        return x / y;
    }

    //@ requires counter == 5;
    //@ ensures counter == \old(counter);
    public void bumpButClaimUnchanged() {
        counter = counter + 1;
    }

    //@ requires n >= 10;
    //@ ensures \result >= 0;
    public int unmaintainedInvariant(int n) {
        int s = 1;
        int i = 0;
        //@ maintaining s == 1 && 0 <= i && i <= n;
        //@ decreasing n - i;
        while (i < n) {
            s = s + 1;
            i = i + 1;
        }
        return s;
    }

    //@ requires a != null && a.length >= 1 && (\forall int j; 0 <= j && j < a.length; a[j] >= 0);
    //@ ensures \result >= a[0] + 2;
    public int buggyQuantifiedPost(int[] a) {
        return 0;
    }

    // ---- beyond: unit-test fixtures for the VC generation stage ----

    int ctorField;

    //@ requires v > 0;
    //@ ensures ctorField == v;
    public VcgExamples(int v) {
        this.ctorField = v;
    }

    static int staticCounter;

    //@ requires staticCounter == 0;
    //@ ensures staticCounter == 1;
    public void bumpStatic() {
        staticCounter = staticCounter + 1;
        return;
    }

    //@ requires true;
    //@ ensures \result == 0;
    public int usesUnknownType(NoSuchType t) {
        return 0;
    }

    int val;

    //@ requires this.val == 0;
    //@ ensures this.val == 9;
    public void setThisField() {
        this.val = this.val + 9;
    }

    // aliasing through the enclosing instance: a local that provably denotes `this`
    // (`VcgExamples alias = this`) carries its field writes into `this.val`
    //@ requires this.val == 0;
    //@ ensures this.val == 9;
    public void aliasThisViaLocal() {
        VcgExamples alias = this;
        alias.val = 9;
    }

    // the same via a parameter whose aliasing of `this` is assumed by contract
    //@ requires alias == this && this.val == 0;
    //@ ensures this.val == 7;
    public void aliasThisViaParam(VcgExamples alias) {
        alias.val = 7;
    }

    // bare-name counterpart: the write through the alias of `this` mutates `val`,
    // observable under its bare name in the postcondition
    //@ requires this.val == 0;
    //@ ensures val == 9;
    public void setValViaAlias() {
        VcgExamples alias = this;
        alias.val = 9;
    }

    //@ requires true;
    //@ ensures \result == x;
    public int probeGhostField(int x) {
        int y = this.ghostValue + 1;
        return x;
    }

    static class Counter {
        int n;

        //@ assignable this.n;
        //@ ensures this.n == 6;
        public void setSix() {
            this.n = 6;
        }
    }

    //@ requires c != null;
    //@ ensures \result == c.n;
    public int readCounter(Counter c) {
        return c.n;
    }

    //@ requires c != null;
    //@ ensures c.n == 7 && \result == 7;
    public int writeReadCounter(Counter c) {
        c.n = 7;
        return c.n;
    }

    //@ requires greatestSoFar >= 0;
    //@ ensures \result == 0;
    public int unknownContractName(int x) {
        return 0;
    }

    //@ requires true;
    //@ ensures \result == 0;
    public int unknownBodyName(int x) {
        int q = mysteryScalar;
        return 0;
    }

    //@ requires n >= 0;
    //@ ensures \result == n;
    public int havocAndNestedLoops(int n) {
        int i = 0;
        while (i < n) {
            int scratch;
            scratch = i + 1;
            int j = 0;
            while (j < scratch) {
                j = j + 1;
            }
            i = i + 1;
        }
        return n;
    }

    public int switchNotSupported(int x) {
        switch (x) {
            case 1:
                return 1;
            default:
                return 0;
        }
    }

    //@ requires x >= 0;
    //@ ensures \result == (x == 1 ? 10 : 20);
    public int switchBasic(int x) {
        int r;
        switch (x) {
            case 1:
                r = 10;
                break;
            default:
                r = 20;
        }
        return r;
    }

    //@ requires x >= 0;
    //@ ensures \result == 10;
    public int switchWrong(int x) {
        int r;
        switch (x) {
            case 1:
                r = 10;
                break;
            default:
                r = 20;
        }
        return r;
    }

    //@ requires x >= 0;
    //@ ensures \result == (x == 1 || x == 2 ? 42 : 0);
    public int switchFallThrough(int x) {
        int r = 0;
        switch (x) {
            case 1:
            case 2:
                r = 42;
                break;
            default:
                r = 0;
        }
        return r;
    }

    //@ requires x >= 0;
    //@ ensures \result == (x == 1 ? 1 : (x == 2 ? 2 : 3));
    public int switchBreakStops(int x) {
        int r = 0;
        switch (x) {
            case 1:
                r = 1;
                break;
            case 2:
                r = 2;
                break;
            default:
                r = 3;
        }
        return r;
    }

    // switch inside a loop: a `continue` inside a case must target the loop (not the
    // switch), a `break` inside a case must exit only the switch.
    //@ requires n >= 0;
    //@ ensures \result == (n == 0 ? 0 : 2 * n - 1);
    public int switchBreakStaysInLoop(int n) {
        int i = 0;
        int s = 0;
        while (i < n) {
            switch (i) {
                case 0:
                    s = s + 1;
                    break;
                default:
                    s = s + 2;
            }
            i = i + 1;
        }
        return s;
    }

    //@ requires n >= 0;
    //@ ensures \result == n / 2;
    public int switchContinueInLoop(int n) {
        int i = 0;
        int s = 0;
        while (i < n) {
            switch (i % 2) {
                case 0:
                    i = i + 1;
                    continue;
                default:
                    i = i + 1;
            }
            s = s + 1;
        }
        return s;
    }

    //@ requires n > 1;
    //@ ensures \result == 0;
    public int breakAndContinue(int n) {
        int i = 0;
        int s = 0;
        //@ maintaining 0 <= i && i <= n && s == 0;
        //@ decreasing n - i;
        //@ breaks () s == 0;
        //@ continues () s == 0;
        while (i < n) {
            if (i == 2) {
                i = i + 1;
                continue;
            }
            if (i == 3) {
                i = i + 1;
                break;
            }
            i = i + 1;
        }
        return s;
    }

    //@ requires true;
    //@ ensures \result == 5;
    public int tryFinallyOnly(int x) {
        try {
            return 5;
        } finally {
            int z = x + 1;
        }
    }

    //@ requires x >= 2;
    //@ ensures \result >= 0;
    public int multiCatchFinally(int x) {
        int r = 0;
        try {
            r = 100 / (x - 1);
        } catch (ArithmeticException e) {
            r = 1;
        } catch (RuntimeException e) {
            r = 2;
        } finally {
            r = r + 1;
        }
        return r;
    }

    // multi-catch: the union `ArithmeticException | IndexOutOfBoundsException` must be
    // modeled as a disjunction of type matches, not a single (invalid) union sort.
    // `IndexOutOfBoundsException` is not in the eagerly declared hierarchy set, so this
    // also exercises the lazy `ensureTypeSort` declaration.
    // `proven()` is only a regression guard; the query assertions in
    // `testMultiCatchUnionIsDisjunctionOfTypeMatches` are the real proof.
    //@ ensures \result >= 1;
    public int multiCatchUnion(int x) {
        try {
            if (x < 0) throw new ArithmeticException();
            return 1;
        } catch (ArithmeticException | IndexOutOfBoundsException e) {
            return 2;
        }
    }

    // The post-try merge must use the *matching* catch clause's post-body values,
    // not only the last clause's. Here the thrown ArithmeticException matches the
    // first clause (r = 2) even though a later RuntimeException clause would also
    // match; r is 2, not the second clause's 3.
    //@ ensures \result == 2;
    public int multiCatchFirstClause() {
        int r = 0;
        try {
            throw new ArithmeticException();
        } catch (ArithmeticException e) {
            r = 2;
        } catch (RuntimeException e) {
            r = 3;
        }
        return r;
    }

    // wrong version of the first-clause case: the handler stores 2, so claiming 3
    // (the last clause's value) must be falsifiable, not vacuously proven
    //@ ensures \result == 3;
    public int multiCatchFirstClauseWrong() {
        int r = 0;
        try {
            throw new ArithmeticException();
        } catch (ArithmeticException e) {
            r = 2;
        } catch (RuntimeException e) {
            r = 3;
        }
        return r;
    }

    // the second clause matches (NullPointerException is a RuntimeException) and
    // stores 3. The first clause rethrows: the `instanceof` hierarchy edges are not
    // axiomatized, so a spurious first-clause match must stay an exceptional path
    // (rethrown) rather than yield a bogus value past the try.
    //@ ensures \result == 3;
    public int multiCatchSecondClause() {
        int r = 0;
        try {
            throw new NullPointerException();
        } catch (ArithmeticException e) {
            throw e;
        } catch (RuntimeException e) {
            r = 3;
        }
        return r;
    }

    // wrong version of the second-clause case: claiming the first clause's 2 fails
    //@ ensures \result == 2;
    public int multiCatchSecondClauseWrong() {
        int r = 0;
        try {
            throw new NullPointerException();
        } catch (ArithmeticException e) {
            throw e;
        } catch (RuntimeException e) {
            r = 3;
        }
        return r;
    }

    // a finally block must see the merged first-clause value (2) and add 1 -> 3
    //@ ensures \result == 3;
    public int multiCatchFirstClauseFinally() {
        int r = 0;
        try {
            throw new ArithmeticException();
        } catch (ArithmeticException e) {
            r = 2;
        } catch (RuntimeException e) {
            r = 3;
        } finally {
            r = r + 1;
        }
        return r;
    }

    // wrong finally case: taking the last clause's value (3) would yield 4
    //@ ensures \result == 4;
    public int multiCatchFirstClauseFinallyWrong() {
        int r = 0;
        try {
            throw new ArithmeticException();
        } catch (ArithmeticException e) {
            r = 2;
        } catch (RuntimeException e) {
            r = 3;
        } finally {
            r = r + 1;
        }
        return r;
    }

    // an exception matching no clause leaves the post-try path dead (`resumeGuard`
    // is false). The catch `instanceof` predicates are uninterpreted over the
    // exception hierarchy, so the handlers are kept empty: every (possibly
    // over-approximated matching) branch leaves `r` untouched, and the postcondition
    // holds vacuously on the genuinely unhandled path.
    //@ ensures \result == 0;
    public int multiCatchUnhandled() {
        int r = 0;
        try {
            throw new Error();
        } catch (ArithmeticException e) {
        } catch (RuntimeException e) {
        }
        return r;
    }

    //@ requires x >= -100 && x <= 100 && y >= -100 && y <= 100;
    //@ ensures \result == x * y;
    public int boundedMul(int x, int y) {
        return x * y;
    }

    //@ requires x >= -1000 && x <= 1000 && y >= -1000 && y <= 1000;
    //@ ensures \result == x + y;
    public int boundedAdd(int x, int y) {
        return x + y;
    }

    //@ requires a != null && a.length >= 1;
    //@ ensures a[0] == 1;
    public void boundedStore(int[] a) {
        a[0] = 1;
    }

    //@ ensures \result == 2147483647 + 1;
    public int overflowDetected() {
        return 2147483647 + 1;
    }

    //@ requires x > 0;
    //@ ensures \result == x;
    public int bodyAssert(int x) {
        //@ assume 1 < 2;
        //@ assert x > 0;
        return x;
    }

    //@ requires a != null;
    //@ ensures \result == 2;
    public int arrayNullInStmt(int[] a) {
        boolean l = a == null;
        boolean r = a != null;
        int s = 0;
        if (l) {
            s = s + 1;
        }
        if (r) {
            s = s + 2;
        }
        return s;
    }

    //@ requires 0 <= x && x <= 10;
    //@ ensures \result >= 1;
    public int miscExprs(int x, int c) {
        int a = c > 0 ? x : x + 1;
        int b = (int) (a);
        int d = (x);
        return d + b - d + 1;
    }
    //@ requires true;
    //@ ensures true;
    public int callUnresolved(int x) {
        int v = mysteryHelper(x);
        return v;
    }

    // P1.3: an unrefined call (unresolvable callee) is rejected by default; with
    // allowUnrefinedCalls the caller-visible frame is havoced, so a caller that
    // observes a field after the call cannot assume it is untouched. `this.val`
    // must be read before the call so the havoc has a slot to refresh.
    //@ requires true;
    //@ ensures this.val == 0;
    public int callUnresolvedPreservesVal(int x) {
        int before = this.val;
        mysteryHelper(x);
        return this.val;
    }

    // the sound counterpart under the flag: returning the post-call field reads the
    // havoced value, so `\result == this.val` stays provable.
    //@ requires true;
    //@ ensures \result == this.val;
    public int callUnresolvedRereads(int x) {
        mysteryHelper(x);
        return this.val;
    }

    //@ requires true;
    //@ ensures \result == 1;
    public int declareInThen(int c, int x) {
        if (c > 0) {
            int z = x;
        }
        return 1;
    }

    //@ ensures \result == 0;
    public int loopWithoutInvariant(int n) {
        int i = 0;
        while (i < n) {
            i = i + 1;
        }
        return 0;
    }

    //@ requires n >= 3;
    //@ ensures \result == 3;
    public int unrolledLoopWithBreak(int n) {
        int i = 0;
        int acc = 0;
        while (i < n) {
            if (i == 3) {
                break;
            }
            acc = acc + 1;
            i = i + 1;
        }
        return acc;
    }

    //@ requires x >= 0;
    //@ ensures \result >= 0;
    public int level0(int x) {
        return level1(x + 1);
    }

    //@ requires x >= 0;
    //@ ensures \result > x;
    public int level1(int x) {
        return level2(x + 1);
    }

    //@ requires x >= 0;
    //@ ensures \result > x;
    public int level2(int x) {
        return x + 1;
    }

    //@ requires y != 0;
    //@ ensures \result == x / y;
    public int boundedDiv(int x, int y) {
        return x / y;
    }

    //@ requires b != null && a != null && a.length >= 1 && b.n >= 0 && a[0] >= 0;
    //@ ensures \result >= 0;
    public int callInlineMixedArgs(Counter b, int[] a) {
        int v = incScalar(b.n);
        int w = incScalar(a[0]);
        int u = incScalar(0);
        return v + w + u;
    }

    public int incScalar(int x) {
        return x + 1;
    }

    //@ requires true;
    //@ ensures fieldV == 7;
    public void callBumpEverything() {
        bumpEverything();
    }

    //@ assignable \everything;
    //@ ensures fieldV == 7;
    public void bumpEverything() {
        fieldV = 7;
    }

    //@ requires true;
    //@ ensures fieldV == 11;
    public void callAssignableField() {
        bumpViaFieldClause();
    }

    //@ assignable this.fieldV;
    //@ ensures fieldV == 11;
    public void bumpViaFieldClause() {
        fieldV = 11;
    }

    //@ requires a != null && a.length >= 1;
    //@ ensures a[0] == 3;
    public void callAssignableArray(int[] a) {
        setFirstP(a);
    }

    //@ requires a != null && a.length >= 1;
    //@ assignable a[0];
    //@ ensures a[0] == 3;
    public void setFirstP(int[] a) {
        a[0] = 3;
    }

    //@ requires a != null;
    //@ ensures true;
    public void callAssignableCast(int[] a) {
        bumpCastA(a);
    }

    //@ requires a != null;
    //@ assignable (int[]) a;
    //@ ensures true;
    public void bumpCastA(int[] a) {
    }

    //@ requires true;
    //@ ensures true;
    public void callAssignableNothing(int[] a) {
        bumpNothingA(a);
    }

    //@ assignable \nothing;
    //@ ensures a[0] == a[0];
    public void bumpNothingA(int[] a) {
    }

    // ---- assignable self-check: the verified body's own direct heap writes ----

    // a direct field write with an empty frame is a violation
    //@ assignable \nothing;
    //@ ensures true;
    public void assignableNothingWritesField() {
        this.fieldV = 1;
    }

    // only a local is written, so \nothing is satisfied
    //@ assignable \nothing;
    //@ ensures true;
    public void assignableNothingLocalOnly() {
        int x = 1;
        x = x + 1;
    }

    // a field listed in the frame covers the write
    //@ assignable this.fieldV;
    //@ ensures true;
    public void assignableThisFieldCovered() {
        this.fieldV = 1;
    }

    // a bare field entry is normalized to this.fieldV
    //@ assignable fieldV;
    //@ ensures true;
    public void assignableBareFieldCovered() {
        fieldV = 1;
    }

    // a write to an unlisted field violates the frame
    //@ assignable this.fieldV;
    //@ ensures true;
    public void assignableThisFieldUncovered() {
        this.sumResult = 1;
    }

    // no assignable clause (JML default \everything): no self-check obligation
    //@ ensures true;
    public void assignableAbsentNoCheck() {
        this.fieldV = 1;
    }

    // a wildcard element frame covers every index
    //@ requires a != null && a.length >= 2 && i >= 0 && i < a.length;
    //@ assignable a[*];
    //@ ensures true;
    public void assignableArrayWildcard(int[] a, int i) {
        a[i] = 1;
    }

    // a concrete index frame covers the same index ...
    //@ requires a != null && a.length >= 2;
    //@ assignable a[0];
    //@ ensures true;
    public void assignableArrayIndexCovered(int[] a) {
        a[0] = 1;
    }

    // ... but not a different one
    //@ requires a != null && a.length >= 2;
    //@ assignable a[0];
    //@ ensures true;
    public void assignableArrayIndexUncovered(int[] a) {
        a[1] = 1;
    }

    // a static field frame keeps the bare key
    //@ assignable staticCounter;
    //@ ensures true;
    public void assignableStaticFieldCovered() {
        staticCounter = 1;
    }

    // an unsupported frame shape is rejected, never read as \everything
    //@ assignable (fieldV > 0 ? this.fieldV : this.sumResult);
    //@ ensures true;
    public void assignableUnsupportedFrame(int fieldV) {
        this.fieldV = 1;
    }

    // Two spec cases with disjoint requires — the JML disjunctive semantics. The
    // correct body satisfies both; call sites may pick either case.
    //@ requires x >= 0;
    //@ ensures \result == x;
    //@ also
    //@ requires x < 0;
    //@ ensures \result == -x;
    public int twoCaseAbs(int x) {
        return x < 0 ? -x : x;
    }

    //@ requires true;
    //@ ensures \result == 6;
    public int callTwoCaseAbs() {
        return twoCaseAbs(-6);
    }

    // This body is wrong for the second case (and for x == 0 the two cases
    // overlap): self-verification must expose a failing postcondition.
    //@ requires x >= 0;
    //@ ensures \result == x;
    //@ also
    //@ requires x < 0;
    //@ ensures \result == -x;
    public int twoCaseAbsWrong(int x) {
        return x;
    }

    // Neither spec case applies to `x` in the gap (-100 ... 100): no legal caller
    // may enter here, so nothing may be proven from a contradictory merged requires
    // — this must fail after the disjunctive-semantics fix.
    //@ requires x > 100;
    //@ ensures \result == 1;
    //@ also
    //@ requires x < -100;
    //@ ensures \result == 2;
    public int unreachableGap(int x) {
        return 0;
    }

    // byte/short/char arithmetic runs at int precision after binary numeric
    // promotion (JLS 5.6): a byte sum can reach 128 without wrapping at 8 bits.
    //@ requires true;
    //@ ensures \result == 128;
    public int bytePlus() {
        byte a = 127;
        byte b = 1;
        return a + b;
    }

    // byte multiply would wrap at 8 bits (500 mod 256 == 244) but not at the
    // promoted int width.
    //@ requires true;
    //@ ensures \result == 500;
    public int byteMultiply() {
        byte a = 100;
        byte b = 5;
        return a * b;
    }

    // compound assignment truncates the int result back to byte: 10 + 300 == 310
    // wraps to 54 on the store (JLS 5.1.3).
    //@ requires true;
    //@ ensures \result == 54;
    public int byteCompoundAssign() {
        byte b = 10;
        b += 300;
        return b;
    }

    // the explicit cast wraps (300 -> 44), and the promoted sum is then 45.
    //@ requires true;
    //@ ensures \result == 45;
    public int byteCastArith() {
        return (byte) 300 + 1;
    }

    // char values are unsigned: '\uFFFF' zero-extends to 65535 when promoted.
    //@ requires true;
    //@ ensures \result == 65535;
    public int charArith() {
        return '\uFFFF' + 0;
    }

    // a char[] element read is a char, so promoting it zero-extends:
    // a[0] (0xFFFF) is 65535, not -1.
    //@ requires true;
    //@ ensures \result == 65535;
    public int charArrayZeroExtend() {
        char[] a = new char[1];
        a[0] = '\uFFFF';
        return a[0];
    }

    // the element type also survives a copy through a char local.
    //@ requires true;
    //@ ensures \result == 65535;
    public int charArrayZeroExtendFromLocal() {
        char c = '\uFFFF';
        char[] a = new char[1];
        a[0] = c;
        return a[0];
    }

    // the clause/expression path (ExprTranslator) must also see the char element
    // type: reading a[0] in the postcondition zero-extends 0xFFFF to 65535.
    //@ requires a != null && a.length >= 1;
    //@ ensures a[0] == 65535;
    public void charArrayClauseZeroExtend(char[] a) {
        a[0] = '\uFFFF';
    }

    // byte elements stay signed: promoting a[0] sign-extends -1.
    //@ requires true;
    //@ ensures \result == -1;
    public int byteArraySignExtend() {
        byte[] a = new byte[1];
        a[0] = -1;
        return a[0];
    }

    // A compound assignment normalizes to `a[0] = a[0] / 2` over a *cloned*
    // array read that is detached from the compilation unit. The element type
    // must survive that clone: the char read still zero-extends, so
    // 0xFFFF / 2 == 32767 (a sign-extending read would compute 0xFFFF >> 1
    // arithmetically as -1 and store 65535 back into the char cell).
    //@ requires true;
    //@ ensures \result == 32767;
    public int charArrayCompoundDivide() {
        char[] a = new char[1];
        a[0] = '\uFFFF';
        a[0] /= 2;
        return a[0];
    }

    // the same through the right shift: the promoted char is positive, so signed
    // and unsigned shifts agree and 0xFFFF >> 1 == 32767
    //@ requires true;
    //@ ensures \result == 32767;
    public int charArrayCompoundShift() {
        char[] a = new char[1];
        a[0] = '\uFFFF';
        a[0] >>= 1;
        return a[0];
    }

    // byte elements stay signed under a compound read too: promoting -1 gives
    // -1, and Java's truncating -1 / 2 == 0 (an unsigned 255 / 2 would be 127).
    // Asserted in BOUNDED mode only: SMT `div` is Euclidean, so UNBOUNDED mode has
    // no exact model for a negative division.
    //@ requires true;
    //@ ensures \result == 0;
    public int byteArrayCompoundDivide() {
        byte[] a = {-1};
        a[0] /= 2;
        return a[0];
    }

    // the same sign-extension check with a negative division that agrees in both
    // models: -2 / 2 == -1 (an unsigned 254 / 2 would be 127).
    //@ requires true;
    //@ ensures \result == -1;
    public int byteArrayCompoundDivideNegative() {
        byte[] a = {-2};
        a[0] /= 2;
        return a[0];
    }

    // the explicit cast form keeps its (already correct) behavior
    //@ requires true;
    //@ ensures \result == 32767;
    public int charArrayExplicitCastDivide() {
        char[] a = new char[1];
        a[0] = '\uFFFF';
        a[0] = (char) (a[0] / 2);
        return a[0];
    }

    // a byte variable mixed with int literals arithmetic is well-sorted and
    // correct after promotion.
    //@ requires x >= 0 && x <= 127;
    //@ ensures \result == x + 300;
    public int mixedIntByte(int x) {
        byte b = 100;
        return b + x + 200;
    }

    //@ requires true;
    //@ ensures \result == 0;
    public int newObject(int x) {
        Foo f = new Foo();
        return 0;
    }

    static class Foo {
    }

    //@ requires x > 0;
    //@ ensures \result == 1;
    public int throwNew(int x) {
        if (x == 0) {
            throw new RuntimeException("zero");
        }
        return 1;
    }

    //@ requires true;
    //@ ensures true;
    public int boundedOverflow(int x) {
        return x + 1;
    }

    //@ requires true;
    //@ ensures true;
    public int boundedOob(int[] a) {
        return a[5];
    }

    //@ requires true;
    //@ ensures \result >= 0;
    public int ifThenPhi(int c) {
        int x = 0;
        if (c > 0) {
            x = c;
        }
        return x;
    }

    //@ requires x >= 0;
    //@ ensures \result >= 0;
    public int doubleReturn(int x) {
        if (x == 0) {
            return 1;
        }
        return x;
    }

    //@ requires n >= 1 && n <= 10;
    //@ ensures \result == n;
    public int doWhileCount(int n) {
        int i = 0;
        do {
            i = i + 1;
        } while (i < n);
        return i;
    }

    //@ requires n >= 1 && n <= 10;
    //@ ensures \result == n;
    public int unrolledContinue(int n) {
        int i = 0;
        int s = 0;
        while (i < n) {
            i = i + 1;
            if (i == 2) {
                continue;
            }
            s = s + i;
        }
        return i;
    }

    //@ requires n >= 0 && n <= 10;
    //@ ensures \result == n;
    public int linearCount(int n) {
        int i = 0;
        while (i < n) {
            i = i + 1;
        }
        return i;
    }

    //@ requires a != null && a.length >= 1 && a.length <= 5
    //@     && (\forall int j; 0 <= j && j < a.length; 0 <= a[j] && a[j] <= 1000);
    //@ ensures \result >= 0;
    public int sumBoundedArr(int[] a) {
        int s = 0;
        int i = 0;
        while (i < a.length) {
            s = s + a[i];
            i = i + 1;
        }
        return s;
    }

    // ---- corner cases (open user questions) ----

    //@ requires x == -2147483647 - 1;
    //@ ensures \result == -2147483646 - 1;
    public int minUnderflow(int x) {
        return x - 1;
    }

    // bounded arithmetic wraps MIN_VALUE - 1 around to MAX_VALUE
    //@ requires x == -2147483647 - 1;
    //@ ensures \result == 2147483647;
    public int minUnderflowWrap(int x) {
        return x - 1;
    }

    //@ requires x == 2147483646;
    //@ ensures \result == 2147483646 + 1;
    public int maxOverflow(int x) {
        return x + 1;
    }

    //@ requires true;
    //@ ensures \result == -2147483647 - 1;
    public int intMinLiteral() {
        return -2147483647 - 1;
    }

    //@ requires true;
    //@ ensures \result >= 2147483647 - 1;
    public int intMaxLiteral() {
        return 2147483647;
    }

    //@ requires true;
    //@ ensures \result == 2147483646;
    public int nearMax(int x) {
        return 2147483647 - 1;
    }

    //@ requires x >= -2147483647 && x <= 2147483646;
    //@ ensures \result == x + 1;
    public int boundedIncrement(int x) {
        return x + 1;
    }

    //@ requires o != null;
    //@ ensures \result == 0 || \result == 1;
    public int stmtInstanceof(Object o) {
        boolean isStr = o instanceof String;
        if (isStr) {
            return 1;
        } else {
            return 0;
        }
    }

    //@ requires o != null;
    //@ ensures \result >= 0;
    public int stmtInstanceofCount(Object o) {
        boolean a = o instanceof String;
        boolean b = o instanceof Object;
        int n = 0;
        if (a) {
            n = n + 1;
        }
        if (b) {
            n = n + 1;
        }
        return n;
    }

    //@ requires x <= 2147483646;
    //@ ensures \result == x + 1;
    public int unboxedIncrement(Integer x) {
        return x.intValue() + 1;
    }

    //@ requires x >= 0 && x <= 100;
    //@ ensures \result == x;
    public Integer boxedIdentity(int x) {
        return x;
    }

    //@ requires n >= 1 && n <= 10;
    //@ ensures \result == 1;
    public int tryBreakContinue(int n) {
        int i = 0;
        int acc = 0;
        while (i < n) {
            i = i + 1;
            if (i == 2) {
                continue;
            }
            try {
                if (i == 3) {
                    break;
                }
                acc = acc + 1;
            } catch (RuntimeException e) {
                acc = 0;
            }
        }
        return acc;
    }

    //@ requires n >= 1 && n <= 10;
    //@ ensures \result == 1;
    public int loopContinueNoTry(int n) {
        int i = 0;
        int acc = 0;
        while (i < n) {
            i = i + 1;
            if (i == 2) {
                continue;
            }
            if (i == 3) {
                continue;
            }
            acc = acc + 1;
        }
        return acc;
    }

    //@ requires n >= 1 && n <= 10;
    //@ ensures \result == 1;
    public int loopBreakNoTry(int n) {
        int i = 0;
        int acc = 0;
        while (i < n) {
            i = i + 1;
            if (i == 3) {
                break;
            }
            acc = acc + 1;
        }
        return acc;
    }

    //@ requires x != 0;
    //@ ensures \result == 2;
    public int nestedTry(int x) {
        int r = 0;
        try {
            try {
                r = x / x;
            } finally {
                r = r + 1;
            }
        } catch (ArithmeticException e) {
            r = 0;
        }
        return r;
    }

    //@ requires n >= 4 && n <= 10;
    //@ ensures \result == 2;
    public int returnInsideLoop(int n) {
        int i = 0;
        int s = 0;
        while (i < n) {
            i = i + 1;
            if (i == 2) {
                continue;
            }
            if (i == 4) {
                return s;
            }
            s = s + 1;
        }
        return s;
    }

    //@ requires n >= 4 && n <= 10;
    //@ ensures \result == 2;
    public int returnEarlyNoContinue(int n) {
        int i = 0;
        int s = 0;
        while (i < n) {
            i = i + 1;
            if (i == 4) {
                return s;
            }
            s = s + 1;
        }
        return s;
    }

    //@ requires n >= 4 && n <= 10;
    //@ ensures \result == 3;
    public int plainReturnInLoop(int n) {
        int i = 0;
        while (i < n) {
            if (i == 3) {
                return i;
            }
            i = i + 1;
        }
        return -1;
    }

    // isolation: break inside try, no continue
    //@ requires n >= 1 && n <= 10;
    //@ ensures \result == 1;
    public int tryBreakOnly(int n) {
        int i = 0;
        int acc = 0;
        while (i < n) {
            i = i + 1;
            try {
                if (i == 3) {
                    break;
                }
                acc = acc + 1;
            } catch (RuntimeException e) {
                acc = 0;
            }
        }
        return acc;
    }

    // isolation: continue then return on a later click, no try
    //@ requires n >= 1 && n <= 10;
    //@ ensures \result == 1;
    public int continueThenReturn(int n) {
        int i = 0;
        while (i < n) {
            i = i + 1;
            if (i == 2) {
                continue;
            }
            if (i == 4) {
                return 1;
            }
        }
        return 0;
    }

    // isolation: accumulate then continue, return loop counter only
    //@ requires n >= 1 && n <= 10;
    //@ ensures \result == n;
    public int continueCountOnly(int n) {
        int i = 0;
        int s = 0;
        while (i < n) {
            i = i + 1;
            if (i == 2) {
                continue;
            }
            s = s + i;
        }
        return i;
    }

    //@ requires n >= 3 && n <= 10;
    //@ ensures \result == 3;
    public int nonNormalLoopExit(int n) {
        int i = 0;
        int s = 0;
        while (i < n) {
            i = i + 1;
            if (i == 3) {
                break;
            }
            s = s + i;
        }
        return s;
    }

    //@ requires n >= 0 && n <= 10;
    //@ ensures \result == 0 || \result == 1;
    public int tryReturnFinally(int n) {
        int r = 0;
        try {
            return n == 0 ? 1 : 0;
        } finally {
            r = 1;
        }
    }

    //@ requires x >= 0;
    //@ ensures \result == 0;
    public int nestedCatchFinally(int x) {
        int r = 0;
        try {
            try {
                r = 10 / (x + 1);
            } catch (ArithmeticException e) {
                r = -1;
            } finally {
                r = r + 1;
            }
        } finally {
            r = r + 1;
        }
        return r - 2;
    }

    // the last catch clause's handled path must reach the post-try merge: the
    // caught path falls through with r == 2, violating the postcondition
    //@ requires x < 0;
    //@ ensures \result == 1;
    public int lastCatchViolates(int x) {
        int r = 0;
        try {
            if (x < 0) {
                throw new ArithmeticException();
            }
            r = 1;
        } catch (ArithmeticException e) {
            r = 2;
        }
        return r;
    }

    // positive version: the caught path's r == 2 satisfies the postcondition
    //@ requires x < 0;
    //@ ensures \result == 2;
    public int lastCatchPositive(int x) {
        int r = 0;
        try {
            if (x < 0) {
                throw new ArithmeticException();
            }
            r = 1;
        } catch (ArithmeticException e) {
            r = 2;
        }
        return r;
    }

    // the normal (no exception) path must still prove with the same shape
    //@ requires x >= 0;
    //@ ensures \result == 1;
    public int lastCatchNormalPath(int x) {
        int r = 0;
        try {
            if (x < 0) {
                throw new ArithmeticException();
            }
            r = 1;
        } catch (ArithmeticException e) {
            r = 2;
        }
        return r;
    }

    // a try in dead code after a matching throw must not be resurrected by the
    // catch clause's `handled` match: the post-try path is unreachable
    //@ requires x == 0;
    //@ ensures \result == 1;
    public int deadTryAfterThrow(int x) {
        int r = 0;
        if (x == 0) {
            throw new RuntimeException();
        }
        try {
            r = 1;
        } catch (RuntimeException e) {
            r = 2;
        }
        return r;
    }

    // a catch body that rethrows must not resume as a normal path
    //@ requires true;
    //@ ensures \result == 1;
    public int catchRethrow(int x) {
        int r = 0;
        try {
            throw new RuntimeException();
        } catch (RuntimeException e) {
            throw e;
        }
        return r;
    }

    // a rethrowing catch with a finally block: the finally may run, but the
    // outstanding exception must not resume as a normal path
    //@ requires true;
    //@ ensures \result == 1;
    public int catchRethrowFinally(int x) {
        int r = 0;
        try {
            throw new RuntimeException();
        } catch (RuntimeException e) {
            throw e;
        } finally {
            r = 5;
        }
        return r;
    }

    // finally runs on the caught path and its modification continues
    //@ requires x == 0;
    //@ ensures \result == 3;
    public int finallyOnCaughtPath(int x) {
        int r = 0;
        try {
            if (x == 0) {
                throw new RuntimeException();
            }
            r = 1;
        } catch (RuntimeException e) {
            r = 2;
        } finally {
            r = r + 1;
        }
        return r;
    }

    // ---- coverage-batch: targeted engine branches (Vcg.kt) ----

    static class MyErr extends RuntimeException {
    }

    // catch of a custom (unqualified) exception type -> qualifyType fallback
    //@ requires x != 0;
    //@ ensures \result == 1;
    public int customExceptionCatch(int x) {
        int r = 0;
        try {
            r = 10 / x;
        } catch (MyErr e) {
            r = 0;
        }
        return 1;
    }

    // catch type given in fully qualified form -> qualifyType dot-preserving branch
    //@ requires x != 0;
    //@ ensures \result >= 1;
    public int qualifiedCatch(int x) {
        try {
            int q = 10 / x;
            return 2;
        } catch (java.lang.ArithmeticException e) {
            return 1;
        }
    }

    // an unqualified catch type outside the old java.lang whitelist: the catch must
    // resolve to `java.lang.IllegalStateException`, the same sort constant the
    // `new IllegalStateException()` allocation binds. The outer catch of a
    // whitelisted supertype is only reachable when the inner catch does *not*
    // match, so the postcondition (result == 1) forces the inner match.
    //@ requires true;
    //@ ensures \result == 1;
    public int catchNonWhitelistedException() {
        try {
            try {
                throw new IllegalStateException();
            } catch (IllegalStateException e) {
                return 1;
            }
        } catch (RuntimeException e) {
            return 2;
        }
    }

    // custom in-CU exception caught unqualified: the catch and the allocation must
    // share the resolved `VcgExamples.MyErr` sort constant for the same reason
    //@ requires true;
    //@ ensures \result == 1;
    public int catchCustomExceptionAllocation() {
        try {
            try {
                throw new MyErr();
            } catch (MyErr e) {
                return 1;
            }
        } catch (RuntimeException e) {
            return 2;
        }
    }

    // regression guard: a fully qualified catch type keeps matching its allocation
    //@ requires true;
    //@ ensures \result == 3;
    public int catchFullyQualifiedMatch() {
        try {
            throw new java.lang.IllegalStateException();
        } catch (java.lang.IllegalStateException e) {
            return 3;
        }
    }

    // regression guard: a java.lang.Exception subtype caught by its (whitelisted)
    // unqualified name keeps matching its allocation
    //@ requires true;
    //@ ensures \result == 4;
    public int catchRuntimeExceptionMatch() {
        try {
            throw new RuntimeException();
        } catch (RuntimeException e) {
            return 4;
        }
    }

    //@ requires true;
    //@ ensures \result == 5;
    public int catchArithmeticExceptionMatch() {
        try {
            throw new ArithmeticException();
        } catch (ArithmeticException e) {
            return 5;
        }
    }

    // array store inside an unrolled loop -> locationKey(NfArray) in modifiedLocations
    // (the loop index reaches 2 for n == 3, so the array must hold three elements:
    // default-on index checks (P3.3) otherwise flag the third iteration's store)
    //@ requires a != null && a.length >= 3 && n >= 0 && n <= 3;
    //@ ensures a[0] == 1 && a[1] == 2;
    public void arrayStoreInLoop(int[] a, int n, int v) {
        int i = 0;
        //@ assert i >= 0;
        while (i < n) {
            a[i] = v;
            i = i + 1;
        }
        a[0] = 1;
        a[1] = 2;
    }

    // array/null comparisons with the array on the right and the null on the left
    //@ requires a != null;
    //@ ensures \result == 0;
    public int arrayNullInStmt2(int[] a) {
        boolean l = null == a;
        boolean r = a == null;
        int s = 0;
        if (l) {
            s = s + 1;
        }
        if (r) {
            s = s + 10;
        }
        return s;
    }

    // bounded subtraction with overflow checks -> widened sign-extended bvsub
    //@ requires x >= -100 && x <= 100 && y >= -100 && y <= 100;
    //@ ensures \result == x - y;
    public int boundedSub(int x, int y) {
        return x - y;
    }

    // remainder with division-by-zero checks -> checkDivision REMAINDER branch
    //@ requires y != 0;
    //@ ensures \result == x % y;
    public int boundedRem(int x, int y) {
        return x % y;
    }

    // loop contract with a continues-only contract: LOOP_CONTRACT, empty breaks list
    //@ requires n >= 0;
    //@ ensures \result == 0;
    public int loopContractContinueOnly(int n) {
        int i = 0;
        //@ maintaining 0 <= i && i <= n;
        //@ decreasing n - i;
        //@ continues () true;
        while (i < n) {
            i = i + 1;
            if (i == 3) {
                continue;
            }
        }
        return 0;
    }

    // continue statement in a loop whose contract declares only a breaks clause:
    // the continues-clause obligation must be skipped, the invariant one emitted
    //@ requires n >= 2 && n <= 10;
    //@ ensures \result == 0;
    public int loopContractContinueNoClause(int n) {
        int i = 0;
        int s = 0;
        //@ maintaining 0 <= i && i <= n && s == 0;
        //@ decreasing n - i;
        //@ breaks () s == 0;
        while (i < n) {
            i = i + 1;
            if (i == 2) {
                continue;
            }
            if (i == 3) {
                break;
            }
        }
        return s;
    }

    // break statement in a loop whose contract declares only a continues clause:
    // the breaks-clause obligation must be skipped
    //@ requires n >= 2 && n <= 10;
    //@ ensures \result == 0;
    public int loopContractBreakNoClause(int n) {
        int i = 0;
        int s = 0;
        //@ maintaining 0 <= i && i <= n && s == 0;
        //@ decreasing n - i;
        //@ continues () s == 0;
        while (i < n) {
            i = i + 1;
            if (i == 2) {
                break;
            }
        }
        return s;
    }

    // assignable clause naming a field by bare name -> NameExpr location key
    //@ requires true;
    //@ ensures fieldV == 13;
    public void callAssignableName() {
        bumpViaNameClause();
    }

    //@ assignable fieldV;
    //@ ensures fieldV == 13;
    public void bumpViaNameClause() {
        fieldV = 13;
    }

    // assignable clause naming something that is neither a field nor a parameter
    //@ requires true;
    //@ ensures true;
    public void callAssignableLocal() {
        bumpLocalClause();
    }

    //@ assignable mysteryScalar;
    //@ ensures true;
    public void bumpLocalClause() {
    }

    int[] dataField;

    // \everything havoc over fields incl. an array-typed field -> array branch
    //@ requires true;
    //@ ensures fieldV == 7;
    public void callBumpEverythingArr() {
        bumpEverything();
    }

    // static callee invoked through its class name under CONTRACT strategy
    //@ requires x >= 0 && x <= 100;
    //@ ensures \result == x + 1;
    public int callStaticContract(int x) {
        return VcgExamples.statInc(x);
    }

    //@ requires x >= 0;
    //@ ensures \result == x + 1;
    public static int statInc(int x) {
        return x + 1;
    }

    // non-static callee invoked through an explicit `this.` scope under CONTRACT
    //@ requires true;
    //@ ensures fieldV == 42;
    public void callThisShorthand() {
        this.bumpFieldTo42();
    }

    // static callee invoked through its class name under INLINE strategy
    //@ requires x >= 0;
    //@ ensures \result >= 0;
    public int callStaticInline(int x) {
        return VcgExamples.doubleIt(x);
    }

    public static int doubleIt(int x) {
        return x + x;
    }

    // callee with an object (non-array) reference parameter under CONTRACT
    //@ requires b != null;
    //@ ensures \result == 0;
    public int callObjParam(Box b) {
        return boxInfo(b);
    }

    //@ requires b != null;
    //@ ensures \result == 0 && b.value >= 0;
    public int boxInfo(Box b) {
        return 0;
    }

    // inlined callee with if/loop/try bodies and callee-local declarations
    //@ requires x >= 0;
    //@ ensures \result >= 0;
    public int inlineNested(int x) {
        return helperInline(x);
    }

    public int helperInline(int x) {
        int acc = x;
        if (x > 100) {
            acc = acc - 100;
        } else {
            acc = acc + 1;
        }
        int i = 0;
        while (i < 2) {
            int t = acc + 1;
            acc = t;
            i = i + 1;
        }
        try {
            acc = acc / 1;
        } catch (ArithmeticException e) {
            acc = 0;
        } finally {
            acc = acc + 1;
        }
        return acc;
    }

    // inlined callee whose array parameter aliases a caller location
    //@ requires a != null && a.length >= 1 && a[0] == 5;
    //@ ensures a[0] == 6;
    public int inlineArrayParam(int[] a) {
        bumpFirst(a);
        return a[0];
    }

    public void bumpFirst(int[] p) {
        p[0] = p[0] + 1;
    }

    // inlined call on a fresh receiver whose field is untracked by the caller
    //@ requires true;
    //@ ensures \result == 0;
    public int callNewBox() {
        new Box().bumpBoxValue();
        return 0;
    }

    static class Holder {
        int[] vals;
        Box box;
    }

    // write into an array field of an arbitrary receiver (untyped slot -> fallback)
    //@ requires h != null && h.vals != null && h.vals.length >= 1;
    //@ ensures h.vals[0] == 5;
    public void writeHolderArray(Holder h) {
        h.vals[0] = 5;
    }

    // read of an array-typed receiver field -> array field-selector
    //@ requires h != null && h.vals != null && h.vals.length >= 1;
    //@ ensures h.vals[0] == h.vals[0];
    public void readHolderArray(Holder h) {
        int v = h.vals[0];
    }

    // read of an object-typed receiver field -> JAVA_OBJECT field-selector
    //@ requires h != null && h.box != null;
    //@ ensures h.box != null;
    public void readBoxField(Holder h) {
        Box fresh = h.box;
    }

    // read of a field that does not exist on a resolved receiver type ->
    // scalar fallback sort in fieldSelectorType
    //@ requires b != null;
    //@ ensures \result == 0;
    public int readUnknownField(Box b) {
        int v = b.someField;
        return 0;
    }

    // ---- variable aliasing: a write through one reference must be visible
    // ---- through every other reference that provably denotes the same object
    // ---- or array (see aliasArrayParams / aliasArrayLocal / aliasObjectLocal)

    // a and b may be the same array; the assertion captures that with `==>`.
    // Before the reference-identity model this proves *vacuously* (array values
    // are compared extensionally by content, and the mutated contents differ at
    // index 0); afterwards it proves because `a == b` is reference equality.
    //@ requires a != null && a.length >= 1 && b != null && b.length >= 1;
    //@ ensures true;
    public void aliasArrayParams(int[] a, int[] b) {
        a[0] = 1;
        b[0] = 2;
        //@ assert a == b ==> a[0] == 2;
    }

    // the precondition pins the two parameters to denote the same array object:
    // the two stores hit one shared array, so the last one wins and `a[0]` is 2.
    // This can only be discharged once `==` on arrays means reference identity.
    //@ requires a != null && a.length >= 1 && b != null && b.length >= 1 && a == b;
    //@ ensures a[0] == 2;
    public void aliasArrayParamAliased(int[] a, int[] b) {
        a[0] = 1;
        b[0] = 2;
    }

    // a local that aliases the parameter: the store through the alias is a store to `a`
    //@ requires a != null && a.length >= 1;
    //@ ensures a[0] == 5;
    public void aliasArrayLocal(int[] a) {
        int[] a2 = a;
        a2[0] = 5;
    }

    // two aliases of the same array, each writing a different cell through its own name
    //@ requires a != null && a.length >= 2;
    //@ ensures a[0] == 7 && a[1] == 4;
    public void aliasArrayTwoLocals(int[] a) {
        int[] x = a;
        int[] y = a;
        x[0] = 7;
        y[1] = 4;
    }

    // ---- P4.2: arrays are ordinary (nullable) references ------------------
    // Unannotated array parameters/fields/locals may be null unless declared
    // `non_null`; `arr == null`/`arr != null` are real predicates; derefs carry
    // nullchecks; object-array elements are non-null by default (`nonnullelements`
    // states that default explicitly). `new T[...]` results are never null.

    // `a == null` is a real predicate: both branches are reachable and the
    // specification speaks about the null path (impossible under the legacy
    // never-null encoding — `a == null` was always false).
    //@ ensures \result == 2 || a == null;
    public int nullableArrayBranch(int[] a) {
        return (a == null) ? 1 : 2;
    }

    // a deref of a (possibly) null array guarded by an explicit null test: the
    // nullcheck on `a[0]` discharges from `a != null` on the reachable branch
    //@ requires a == null || a.length >= 1;
    //@ ensures \result == (a == null ? 0 : 1);
    public int nullableArrayGuard(int[] a) {
        if (a == null) {
            return 0;
        }
        int v = a[0];
        return 1;
    }

    // `non_null`-declared parameter: the array can never be null (the caller's
    // implicit `requires a != null`), so it derefs without nullchecks and the
    // comparison folds — the spec still needs the explicit length bound.
    //@ requires a.length >= 1;
    //@ ensures \result == a[0];
    public int nonNullParamArray(/*@ non_null @*/ int[] a) {
        return a[0];
    }

    // `new T[...]` never returns null (Java): the nullcheck discharges
    //@ ensures \result == 0;
    public int freshArrayNonNull() {
        int[] a = new int[5];
        //@ assert a != null;
        return 0;
    }

    // object-array elements are non-null by default: storing a provably non-null
    // reference passes the element-store obligation
    //@ requires arr != null && arr.length >= 1 && b != null;
    //@ ensures arr[0] == b;
    public void storeNonNullElement(Box[] arr, Box b) {
        arr[0] = b;
    }

    // `nonnullelements` states the default element nullability explicitly
    //@ requires a != null && a.length >= 1 && b != null;
    //@ ensures a[0] == b;
    public void storeElemNonNullElements(/*@ nonnullelements @*/ Box[] a, Box b) {
        a[0] = b;
    }

    // a deref of a nullable array without any guarantee: the default nullcheck
    // obligation cannot be discharged from the (empty) state
    //@ ensures true;
    public void derefNullableArray(int[] a) {
        int v = a[0];
    }

    // elements are non-null by default: storing null into an object array is
    // rejected (the element-store obligation `b != null` is falsifiable)
    //@ requires arr != null && arr.length >= 1;
    //@ ensures true;
    public void storeNullElementFalsifiable(Box[] arr) {
        arr[0] = null;
    }

    // Java array covariance: the allocated `Object[] a = new String[1]` has runtime
    // component type String, so storing an Object throws ArrayStoreException — the
    // array-store type-match obligation is falsifiable (previously the store was
    // assumed to succeed).
    //@ ensures true;
    public void arrayStoreCovariantObject() {
        Object[] a = new String[1];
        a[0] = new Object();
    }

    // a direct String[] allocation with a statically String value: provably storable,
    // so no array-store type-match obligation is emitted
    //@ ensures true;
    public void arrayStoreKnownComponentProvable() {
        String[] a = new String[1];
        a[0] = new String();
    }

    // the declared array type is Object[] but the runtime component type is String;
    // a String value is statically assignable to it and proves without an obligation
    //@ ensures true;
    public void arrayStoreCovariantStringValue() {
        Object[] a = new String[1];
        a[0] = "s";
    }

    // null is storable into every reference-component array: no array-store
    // type-match obligation (the separate element non-null check is disabled in the
    // test, because object-array elements are non-null by default in this engine)
    //@ ensures true;
    public void arrayStoreCovariantNull() {
        Object[] a = new String[1];
        a[0] = null;
    }

    // primitive component types never get an array-store type-match obligation
    //@ ensures true;
    public void arrayStorePrimitiveNoObligation() {
        int[] a = new int[1];
        a[0] = 1;
    }

    // an array parameter has an unknown runtime component type: the residual model
    // keeps today's behavior (no array-store type-match obligation)
    //@ requires a != null && a.length >= 1;
    //@ ensures true;
    public void arrayStoreUnknownComponent(Object[] a) {
        a[0] = new Object();
    }

    // known String component with an Object-typed value: the obligation emitted for
    // the store is discharged by the typeof/instanceof fact of the `new String()`
    // allocation bound to `o`
    //@ ensures true;
    public void arrayStoreKnownComponentObjectStaticType() {
        String[] a = new String[1];
        Object o = new String();
        a[0] = o;
    }

    // object aliasing: `b2 = b` then a write through `b2` mutates `b.value`
    //@ requires b != null;
    //@ ensures b.value == 5;
    public void aliasObjectLocal(Box b) {
        Box b2 = b;
        b2.value = 5;
    }

    // same aliased object reached through two references; the last write wins
    //@ requires b != null;
    //@ ensures b.value == 6;
    public void aliasObjectTwice(Box b) {
        Box b1 = b;
        Box b2 = b;
        b1.value = 5;
        b2.value = 6;
    }

    // inlined callee invoked with the same array as both arguments; each increment
    // in the callee applies to the single shared array object
    //@ requires a != null && a.length >= 1 && a[0] == 1;
    //@ ensures a[0] == 3;
    public int inlineAliasedTwoArgs(int[] a) {
        bumpBoth(a, a);
        return a[0];
    }

    public void bumpBoth(int[] p, int[] q) {
        p[0] = p[0] + 1;
        q[0] = q[0] + 1;
    }

    // self-recursive call under INLINE: findDeclarationInCu skips the callable itself
    //@ requires true;
    //@ ensures true;
    public int selfRecInline(int n) {
        return selfRecInline(n - 1);
    }

    // overloaded callees: arity mismatch in findDeclarationInCu
    //@ requires x >= 0;
    //@ ensures \result >= 0;
    public int overloadCaller(int x) {
        return overloaded(x);
    }

    //@ requires x >= 0;
    //@ ensures \result >= 0;
    public int overloaded(int x) {
        return x + 1;
    }

    public int overloaded(int x, int y) {
        return x + y + 1;
    }

    // create an array with a symbolic length -> ArrayCreationExpr visit (anon name).
    // The expression in a `return` stays attached to the AST (declarator
    // initializers are cloned by the normalizer, which would detach it).
    //@ requires n >= 0 && n <= 5;
    //@ ensures \result.length == n;
    public int[] makeArray(int n) {
        return new int[n];
    }

    // ---- one-dimensional array initializers bind every element store ----

    // constant initializer in a local declaration
    //@ ensures \result == 6;
    public int arrayInitializerConstant() {
        int[] a = {1, 2, 3};
        //@ assert a.length == 3 && a[0] == 1 && a[2] == 3;
        return a[0] + a[1] + a[2];
    }

    // `new T[]{...}` in return position
    //@ requires n >= 0;
    //@ ensures \result.length == 3 && \result[0] == n && \result[2] == n + 2;
    public int[] arrayInitializerNew(int n) {
        return new int[]{n, n + 1, n + 2};
    }

    // symbolic element expressions
    //@ ensures \result.length == 2 && \result[0] == x && \result[1] == x + 1;
    public int[] arrayInitializerSymbolic(int x) {
        int[] a = {x, x + 1};
        return a;
    }

    // object array: the element non-null store obligation proves from `b != null`
    //@ requires b != null;
    //@ ensures \result.length == 1 && \result[0] == b;
    public Box[] arrayInitializerObject(Box b) {
        return new Box[]{b};
    }

    // object array with a null element: the non-null element store obligation
    // is falsifiable
    //@ ensures true;
    public Box[] arrayInitializerNull() {
        return new Box[]{null};
    }

    // declaration form (rewritten by the normalizer to `new Box[]{b}`): the element
    // non-null store proves from `b != null`
    //@ requires b != null;
    //@ ensures \result.length == 1 && \result[0] == b;
    public Box[] arrayInitializerObjectDecl(Box b) {
        Box[] a = {b};
        return a;
    }

    // declaration form with a null element: the element-store obligation must be
    // falsifiable and keep a source location despite the synthesized creation
    //@ ensures true;
    public Box[] arrayInitializerNullDecl() {
        Box[] a = {null};
        return a;
    }

    // narrow primitive element sorts: the promoted int initializer values are
    // narrowed to the array's element width on each store
    //@ ensures \result.length == 2 && \result[0] == 1 && \result[1] == -1;
    public byte[] arrayInitializerByte() {
        byte[] a = {1, -1};
        return a;
    }

    //@ ensures \result.length == 2 && \result[0] == 1 && \result[1] == -1;
    public short[] arrayInitializerShort() {
        short[] a = {1, -1};
        return a;
    }

    // narrowing int literals into char elements exercises the same extract path
    // as byte/short (`\result` elements are compared at promoted int width)
    //@ ensures \result.length == 2 && \result[0] == 1 && \result[1] == 2;
    public char[] arrayInitializerChar() {
        char[] a = {1, 2};
        return a;
    }

    // empty declaration-form initializer: a fresh array of length zero and no stores
    //@ ensures \result != null && \result.length == 0;
    public int[] arrayInitializerEmptyDecl() {
        int[] a = {};
        return a;
    }

    // a multi-dimensional *initializer* (no `new`) is rejected, like its
    // multi-dimensional creation counterpart
    public int multiDimInitializer() {
        int[][] a = {{1}, {2}};
        return a.length;
    }

    // a method whose return type cannot be resolved -> returnTypeOf fallback
    //@ requires true;
    //@ ensures true;
    public NoSuchType returnsUnknown(int x) {
        return null;
    }

    // local declarator whose declared type cannot be resolved -> tryResolve
    // fallback (assignment target sort defaults to int)
    //@ requires true;
    //@ ensures true;
    public void catchUnknownType(int x) {
        NoSuchType t = 42;
    }

    // inlining a callee that contains a switch: rejected by the engine, but the
    // declared-local collection still walks the switch (reached before the check)
    //@ requires true;
    //@ ensures true;
    public int callInlineSwitch(int x) {
        helperSwitch(x);
        return 0;
    }

    public void helperSwitch(int x) {
        switch (x) {
            case 1:
                x = 2;
                break;
            default:
                x = 3;
        }
    }

    // ---- implicit runtime-exception checks (opt-in via checkNull / checkCast /
    // ---- checkNegativeArraySize / checkStringIndex)

    //@ requires s != null;
    //@ ensures true;
    public int derefOk(String s) {
        return s.length();
    }

    //@ ensures true;
    public int derefUnchecked(String s) {
        return s.length();
    }

    //@ requires b != null;
    //@ ensures true;
    public int fieldDerefOk(Box b) {
        return b.value;
    }

    //@ ensures true;
    public int fieldDerefUnchecked(Box b) {
        return b.value;
    }

    //@ requires o instanceof String;
    //@ ensures true;
    public int castOk(Object o) {
        Object v = (String) o;
        return 0;
    }

    //@ ensures true;
    public int castWrongM(Object o) {
        Object v = (String) o;
        return 0;
    }

    //@ requires n >= 0;
    //@ ensures \result.length == n;
    public int[] newArrayOk(int n) {
        return new int[n];
    }

    //@ ensures true;
    public int[] newArrayNeg(int n) {
        return new int[n];
    }

    //@ requires i >= 0 && i < 2;
    //@ ensures true;
    public char charAtOk(int i) {
        return "ab".charAt(i);
    }

    //@ ensures true;
    public char charAtUnchecked(int i) {
        return "ab".charAt(i);
    }

    //@ requires i >= 0 && i <= j && j <= 2;
    //@ ensures true;
    public String subOk(int i, int j) {
        return "ab".substring(i, j);
    }

    // ---- P4.3: the abstract-string model (equals/charAt/concat/indexOf) ----

    // reflexivity and the null contract: s.equals(s) is provable and
    // s.equals(null) is false — both from the modeled extensional equality
    //@ requires s != null;
    //@ ensures true;
    public boolean stringSelfEquals(String s) {
        //@ assert s.equals(s);
        //@ assert !s.equals(null);
        return true;
    }

    // a non-negative indexOf result pinpoints a content position holding the
    // character, so s.charAt(k) (and its bounds obligation) discharges
    //@ requires s != null;
    //@ ensures true;
    public boolean stringCharAtIndexOf(String s) {
        int k = s.indexOf('x');
        if (k >= 0) {
            char c = s.charAt(k);
            //@ assert c == 'x';
            return true;
        }
        return true;
    }

    // the concatenation's runtime length is the sum of the parts, so the
    // chained length reads compose
    //@ requires s != null && t != null;
    //@ ensures \result == s.length() + t.length();
    public int stringConcatLen(String s, String t) {
        return s.concat(t).length();
    }

    // a search report of -1 means no position holds the character: the absent
    // axiom discharges a concrete charAt read against the reported index
    //@ requires s != null && s.indexOf('q') == -1;
    //@ ensures true;
    public boolean stringIndexOfAbsent(String s) {
        if (s.length() > 0) {
            char c = s.charAt(0);
            //@ assert c != 'q';
            return true;
        }
        return true;
    }

    // without a length guard even a first-position read is unprovable: the
    // bounds obligation and the content claim both stay falsifiable
    //@ requires s != null;
    //@ ensures true;
    public boolean stringCharAtUnknown(String s) {
        //@ assert s.charAt(0) == 'x';
        return true;
    }

    // ---- P4.3 extension: substring / startsWith / replace ----

    // substring's runtime length is the slice width, so suffix-length proofs
    // discharge through the strsub length axiom; the requires bounds the start
    // index so the string-index obligation also proves
    //@ requires s != null && 0 <= i && i <= s.length();
    //@ ensures \result == s.length() - i;
    public int substringLen(String s, int i) {
        return s.substring(i).length();
    }

    // the two-argument overload's length is the slice width (the bounds come
    // from the requires, checked by the string-index obligation)
    //@ requires s != null && 0 <= i && i <= j && j <= s.length();
    //@ ensures \result == j - i;
    public int substringLen2(String s, int i, int j) {
        return s.substring(i, j).length();
    }

    // a literal-startsWith claim: the prefix axiom plus the literal's bound
    // content prove the char-read consequences
    //@ requires s != null && s.length() >= 2 && s.charAt(0) == 'a' && s.charAt(1) == 'b';
    //@ ensures true;
    public boolean literalStartsWith(String s) {
        //@ assert s.startsWith("ab");
        return true;
    }

    // a broken literal-startsWith claim stays falsifiable: content alone is
    // not enough when the prefix length is longer than the receiver
    //@ requires s != null && s.length() == 1 && s.charAt(0) == 'a';
    //@ ensures true;
    public boolean literalStartsWithBroken(String s) {
        //@ assert s.startsWith("ab");
        return true;
    }

    // startsWith against a parameter: an assumed prefix yields the length bound
    //@ requires s != null && p != null && s.startsWith(p);
    //@ ensures p.length() <= s.length();
    public boolean startsWithLengthBound(String s, String p) {
        return true;
    }

    // replace(char, char) preserves the runtime length
    //@ requires s != null;
    //@ ensures \result == s.length();
    public int replaceLen(String s) {
        return s.replace('a', 'b').length();
    }

    // replace maps the replaced character: a content read at a position where
    // the receiver held 'a' reads back 'b'
    //@ requires s != null && s.length() > 0 && s.charAt(0) == 'a';
    //@ ensures \result;
    public boolean replaceContentAt0(String s) {
        char c = s.replace('a', 'b').charAt(0);
        //@ assert c == 'b';
        return true;
    }

    // ---- P4.3 indexOf(String): substring search via strfind ----

    // the result domain axiom: a search report is the first in-range position
    // where the needle fits, so a found result leaves room for the needle
    //@ requires s != null && t != null && k >= 0 && k == s.indexOf(t);
    //@ ensures k + t.length() <= s.length();
    public boolean stringIndexOfLen(String s, String t, int k) {
        return true;
    }

    // the empty needle always matches at position 0
    //@ requires s != null;
    //@ ensures true;
    public boolean stringIndexOfEmpty(String s) {
        //@ assert s.indexOf("") == 0;
        return true;
    }

    // a non-negative result pins the match: the suffix from the reported
    // position starts with the needle (strpre through strsub)
    //@ requires s != null && s.indexOf("ab") == 2;
    //@ ensures true;
    public boolean stringIndexOfFoundSuffix(String s) {
        //@ assert s.substring(2).startsWith("ab");
        return true;
    }

    // a -1 result means no in-range position starts with the needle: the
    // absence axiom discharges a concrete suffix-prefix claim
    //@ requires s != null && s.length() >= 2 && s.indexOf("ab") == -1;
    //@ ensures true;
    public boolean stringIndexOfAbsentSuffix(String s) {
        //@ assert !s.substring(0).startsWith("ab");
        return true;
    }

    // minimality is not derivable without a ground non-match check at an
    // earlier position: the searched needle occurs at 0 but a later-occurrence
    // model keeps the claim satisfiable (real Java: indexOf("ab") == 0)
    //@ requires s != null && s.length() >= 2 && s.charAt(0) == 'a' && s.charAt(1) == 'b';
    //@ ensures true;
    public boolean stringIndexOfWrong(String s) {
        //@ assert s.indexOf("ab") == 1;
        return true;
    }

    // the search result is never below -1, whichever overload (smoke for the
    // strfind dispatch + result-domain axiom)
    //@ requires s != null;
    //@ ensures \result >= -1;
    public int stringIndexOfString(String s) {
        return s.indexOf("ab");
    }

    // ---- P4.3 extension: String + concatenation and read-only methods ----

    // `"a" + "b"`: both operands are string literals; the concatenation's length
    // and per-position content come from the strcat model
    //@ ensures true;
    public boolean stringPlusLiterals() {
        String s = "a" + "b";
        //@ assert s.length() == 2;
        //@ assert s.charAt(0) == 'a';
        //@ assert s.charAt(1) == 'b';
        return true;
    }

    // the concatenation also equals the equivalent literal (UNBOUNDED-native
    // content equality; kept separate from the structural reads above)
    //@ ensures true;
    public boolean stringPlusLiteralsEquals() {
        String s = "a" + "b";
        //@ assert s.equals("ab");
        return true;
    }

    // a wrong length on the same concatenation stays falsifiable
    //@ ensures true;
    public boolean stringPlusWrongLen() {
        String s = "a" + "b";
        //@ assert s.length() == 3;
        return true;
    }

    // parameter operands: the assumed contents pin the concatenation's content
    //@ requires a != null && b != null && a.equals("a") && b.equals("b");
    //@ ensures true;
    public String stringPlusParamsEquals(String a, String b) {
        String r = a + b;
        //@ assert r.equals("ab");
        return r;
    }

    // the concatenation's length is the sum of the parts (BOUNDED-friendly)
    //@ requires a != null && b != null;
    //@ ensures true;
    public String stringPlusParamsLen(String a, String b) {
        String r = a + b;
        //@ assert r.length() == a.length() + b.length();
        return r;
    }

    // String + char: a fresh one-character string is appended
    //@ requires s != null && s.length() == 1 && s.charAt(0) == 'a';
    //@ ensures true;
    public boolean stringPlusChar(String s) {
        String r = s + 'b';
        //@ assert r.length() == 2;
        //@ assert r.charAt(0) == 'a';
        //@ assert r.charAt(1) == 'b';
        return true;
    }

    // char + String: the character is prepended
    //@ requires s != null && s.equals("b");
    //@ ensures true;
    public boolean stringPlusCharLeft(String s) {
        String r = 'a' + s;
        //@ assert r.charAt(0) == 'a';
        //@ assert r.charAt(1) == 'b';
        return true;
    }

    // String + null renders the literal "null" (Java's String.valueOf(null))
    //@ ensures true;
    public boolean stringPlusNull() {
        String r = "a" + null;
        //@ assert r.equals("anull");
        //@ assert r.length() == 5;
        return true;
    }

    // isEmpty: length 0 is exactly empty, from either direction
    //@ requires s != null && s.length() == 0;
    //@ ensures \result;
    public boolean stringIsEmpty(String s) {
        return s.isEmpty();
    }

    //@ requires s != null && s.length() > 0;
    //@ ensures !\result;
    public boolean stringNonEmpty(String s) {
        return s.isEmpty();
    }

    // contains is substring search: found implies a non-negative indexOf
    //@ requires s != null && s.indexOf("ab") >= 0;
    //@ ensures \result;
    public boolean stringContainsFound(String s) {
        return s.contains("ab");
    }

    // ... and an absent needle is exactly a -1 indexOf
    //@ requires s != null && s.indexOf("ab") == -1;
    //@ ensures !\result;
    public boolean stringContainsAbsent(String s) {
        return s.contains("ab");
    }

    // int operands need a decimal/String.valueOf conversion the model lacks: the
    // node is rejected with a structured diagnostic rather than an ill-sorted query
    //@ ensures true;
    public String stringPlusInt(int x) {
        return "x" + x;
    }

    // ---- P2.1: constructor contracts at creation sites ----
    // note: named Counted (not Counter), because `Counter` is already a distinct
    // nested fixture type used by readCounter/writeReadCounter/... — a same-name
    // nested class would confuse the type solver's lookup of `VcgExamples.Counter`

    // a contracted constructor: the creation site must establish the requires,
    // may assume the ensures, and may assume the class invariant (count >= 0)
    // once construction finished
    static class Counted {
        private int count;

        //@ invariant count >= 0;

        //@ requires n >= 0;
        //@ assignable this.count;
        //@ ensures count == n;
        public Counted(int n) {
            this.count = n;
        }

        //@ assignable \nothing;
        //@ ensures \result == count;
        public int get() {
            return count;
        }
    }

    // `new Counted(5)` satisfies the constructor's requires; the caller may then
    // assume `count == 5` (ensures) through the later `get()` contract call
    //@ ensures \result == 5;
    public int useCountedCtor() {
        Counted c = new Counted(5);
        return c.get();
    }

    // the constructor's requires (n >= 0) are violated at the creation site, so
    // the precondition obligation is falsifiable
    //@ ensures true;
    public int ctorRequiresViolated() {
        Counted c = new Counted(-1);
        return c.get();
    }

    // the constructor-established invariant is usable by the caller: the contract
    // pins nothing via ensures (count is fresh/unconstrained), so the assert only
    // discharges through the assumed `\invariant_for(c)` (P2.1, step 2)
    //@ ensures \result == true;
    public boolean ctorInvariantUsable() {
        Counted c = new Counted(3);
        //@ assert c.count >= 0;
        return true;
    }

    // ---- P2.2: constant field initializers ----
    //
    // `static final` constants fold into the entry state of every callable; the
    // binder also folds arithmetic *through* the constants (BLOCK -> TWO_BLOCKS),
    // so the ensures below was previously unprovable and now discharges

    private static final int P22_BLOCK = 1024;
    private static final int P22_TWO_BLOCKS = P22_BLOCK * 2;

    //@ ensures \result == 2048;
    public int p22StaticFinalBlocks() {
        return P22_TWO_BLOCKS;
    }

    // boolean constant expressions (logical ops + comparisons on constants)
    private static final boolean P22_DEBUG = true;

    //@ ensures \result == true;
    public boolean p22StaticFinalBool() {
        //@ assert P22_DEBUG;
        return true;
    }

    // deeper constant-expression shapes: unary minus, hex digits, char literals,
    // long arithmetic and comparisons — all folded into the entry state
    private static final int P22_NEG = -7;
    private static final int P22_HEX = 0x400;
    private static final char P22_CHAR = 'z';
    private static final long P22_SMALL_LONG = 2L * 3L;
    private static final boolean P22_CMP = P22_BLOCK > 512;

    //@ ensures \result == true;
    public boolean p22ConstantShapes() {
        //@ assert P22_NEG == -7;
        //@ assert P22_HEX == 1024;
        //@ assert P22_CHAR == 'z';
        //@ assert P22_SMALL_LONG == 6;
        //@ assert P22_CMP == true;
        return true;
    }

    // non-constant initializers stay unconstrained: `p22Dynamic` is initialized by
    // a method call, which the folder refuses, so the postcondition remains
    // falsifiable exactly like before P2.2 (the field is havoced, not pinned)
    private static final int P22_DYNAMIC = p22Assign();

    private static int p22Assign() {
        return 7;
    }

    //@ ensures \result == 7;
    public int p22NonConstInit() {
        return P22_DYNAMIC;
    }

    // forward references (JLS 8.3.3 textual order) are NOT folded: when this
    // initializer runs, the later field is still at its default. The folder only
    // sees earlier-declared constants, so the field stays unconstrained (sound)
    private final int p22FwdInstance = p22LaterField;
    private final int p22LaterField = 3;

    //@ ensures \result == 3;
    public int p22ForwardRefInstance() {
        return p22FwdInstance;
    }

    // ---- P3.1: multi-dimensional array creation would be silently mis-modeled
    // ---- (only the first dimension is encoded), so it is rejected loudly ----

    public int multiDim(int n) {
        int[][] a = new int[n][n];
        return a.length;
    }

    // a jagged multi-dim array (empty trailing dimension) hits the same rejection
    public int multiDimJagged(int n) {
        int[][] a = new int[n][];
        return a.length;
    }

    // ---- P3.2: unsupported constructs raise a structured
    // ---- UnsupportedFeatureException naming the construct at its source range

    // lambdas are not modeled
    public int lambdaUse(int x) {
        java.util.function.Function<Integer, Integer> f = y -> y + 1;
        return f.apply(x);
    }

    // method references are not modeled
    public int methodRef() {
        java.util.function.IntSupplier s = VcgExamples::answer;
        return s.getAsInt();
    }

    public static int answer() {
        return 42;
    }

    // anonymous classes are not modeled
    public int anonClass() {
        Runnable r = new Runnable() {
            public void run() {
            }
        };
        return 0;
    }

    // a plain Java `assert` (with or without a message) is not a JML assert
    public int javaAssert(int x) {
        assert x >= 0 : "negative";
        return x;
    }

    // the JML \fresh keyword is not modeled
    //@ ensures \fresh(\result);
    public Object freshObj() {
        return new Object();
    }

    // the JML \reach keyword is not modeled
    //@ ensures \reach(\result).isEmpty();
    public Object reachObj() {
        return new Object();
    }

    // ---- P4.1: visible-state invariants for explicit receivers ----

    // the invariant of the *receiver's* class must hold at `o.m(...)`: here it
    // discharges through the constructor-established invariant (P2.1 assumes
    // `\invariant_for(r)` once construction finished)
    //@ ensures true;
    public void receiverInvariantHeld() {
        InvariantReceiver r = new InvariantReceiver(4);
        r.setCounter(6);
    }

    // breaking the receiver's invariant between two calls falsifies the second
    // call's pre-call check
    //@ ensures true;
    public void receiverInvariantBroken() {
        InvariantReceiver r = new InvariantReceiver(4);
        r.counter = -1;
        r.setCounter(6);
    }

    // ---- arithmetic coverage batch (bounded + unbounded + the constant folder) ----
    // The `static final` initializers exercise `foldFieldConst`/`intLiteralConst`/
    // `longLiteralConst`/`foldUnaryConst`/`foldBinaryConst`/`shiftConst` (radix
    // variants, every binary/unary operator, bit ranges, shift masking); the
    // body arithmetic exercises the real `ArithmeticTranslator` paths in both
    // modes. Nothing here is ever javac-compiled, so Java-constant-value edge
    // cases (leading-zero octal, `1 << 31`, `5 / (1 - 1)`) stay parseable.

    // int literal radix variants: decimal, hex, binary, octal
    private static final int AR_DEC = 42;
    private static final int AR_HEX = 0x1F;       // 31
    private static final int AR_BIN = 0b1010;     // 10
    private static final int AR_OCT = 010;        // 8 (JLS 3.10.1 leading zero)
    // long literal radix variants
    private static final long AR_L_DEC = 42L;
    private static final long AR_L_HEX = 0xFFFFL;   // 65535
    private static final long AR_L_BIN = 0b1111L;   // 15
    private static final long AR_L_OCT = 077L;      // 63

    //@ ensures \result == 42 + 31 + 10 + 8 + 42 + 65535 + 15 + 63;
    public int foldIntRadixes() {
        return (int) (AR_DEC + AR_HEX + AR_BIN + AR_OCT + AR_L_DEC + AR_L_HEX + AR_L_BIN + AR_L_OCT);
    }

    // every binary operator folds through `foldBinaryConst`/`num`
    private static final int AR_A = 7;
    private static final int AR_B = 3;
    private static final int AR_SUM = AR_A + AR_B;          // 10
    private static final int AR_DIFF = AR_A - AR_B;         // 4
    private static final int AR_PROD = AR_A * AR_B;         // 21
    private static final int AR_DIV = AR_A / AR_B;          // 2
    private static final int AR_REM = AR_A % AR_B;          // 1
    private static final int AR_AND = AR_A & AR_B;          // 3
    private static final int AR_OR = AR_A | AR_B;           // 7
    private static final int AR_XOR = AR_A ^ AR_B;          // 4
    private static final boolean AR_LT = AR_A < AR_B;       // false
    private static final boolean AR_LE = AR_A <= AR_B;      // false
    private static final boolean AR_GT = AR_A > AR_B;       // true
    private static final boolean AR_GE = AR_A >= AR_B;      // true
    private static final boolean AR_EQ = AR_A == AR_B;      // false
    private static final boolean AR_NE = AR_A != AR_B;      // true

    public void foldArithOps() {
        //@ assert AR_SUM == 10;
        //@ assert AR_DIFF == 4;
        //@ assert AR_PROD == 21;
        //@ assert AR_DIV == 2;
        //@ assert AR_REM == 1;
        //@ assert AR_AND == 3;
        //@ assert AR_OR == 7;
        //@ assert AR_XOR == 4;
        //@ assert AR_LT == false;
        //@ assert AR_LE == false;
        //@ assert AR_GT == true;
        //@ assert AR_GE == true;
        //@ assert AR_EQ == false;
        //@ assert AR_NE == true;
    }

    // boolean operators fold through `foldBinaryConst`'s boolean branch
    private static final boolean AR_T = true;
    private static final boolean AR_F = false;
    private static final boolean AR_BAND = AR_T && AR_F;   // false
    private static final boolean AR_BOR = AR_T || AR_F;    // true
    private static final boolean AR_BEQ = AR_T == AR_F;    // false
    private static final boolean AR_BNE = AR_T != AR_F;    // true

    public void foldBoolOps() {
        //@ assert AR_BAND == false;
        //@ assert AR_BOR == true;
        //@ assert AR_BEQ == false;
        //@ assert AR_BNE == true;
    }

    // unary operators fold through `foldUnaryConst` (plus/minus, complements)
    private static final int AR_PLUS = +7;           // 7
    private static final int AR_NEG = -AR_A;         // -7
    private static final int AR_COMP = ~AR_A;        // -8
    private static final boolean AR_LCOMP = !AR_F;   // true

    public void foldUnaryOps() {
        //@ assert AR_PLUS == 7;
        //@ assert AR_NEG == -7;
        //@ assert AR_COMP == -8;
        //@ assert AR_LCOMP == true;
    }

    // shifts fold through `shiftConst`, which masks the distance (JLS 15.19):
    // int masks to the low 5 bits, long to the low 6
    private static final int AR_SHL = 1 << 5;              // 32
    private static final int AR_SHR = -8 >> 2;             // -2
    private static final int AR_MASKED = 1 << 40;          // 1 << (40 & 31) = 256
    private static final long AR_LSHL = 1L << 40;          // 2^40
    private static final long AR_LSHR = -16L >> 3;         // -2

    public void foldShiftOps() {
        //@ assert AR_SHL == 32;
        //@ assert AR_SHR == -2;
        //@ assert AR_MASKED == 256;
        //@ assert AR_LSHL == 1099511627776L;
        //@ assert AR_LSHR == -2L;
    }

    // a folded value that does not fit the declared 32-bit slot is *not* bound
    // (`intLiteralConst` produces the long value, `fieldNumTerm` rejects it)
    private static final int AR_INT_OVER32 = 3000000000;      // folds-as-long, then dropped
    private static final int AR_LIT_OVER64 = 10000000000000000000; // > 2^63: never folds
    private static final int AR_SHIFT_OVERFLOW = 1 << 31;     // 2^31: not representable in 32 bits
    private static final int AR_DIV_ZERO = 5 / (1 - 1);       // divisor folds to 0: no fold
    private static final int AR_REM_ZERO = 5 % (1 - 1);       // divisor folds to 0: no fold

    //@ ensures \result == 5;   // AR_DIV_ZERO stays unconstrained -> falsifiable
    public int foldDivZero() {
        return AR_DIV_ZERO;
    }

    // folded byte/short/char/long constants hit the per-type range gates in
    // `fieldNumTerm` and bind as the field's exact sort
    private static final byte AR_BYTE = 5;
    private static final short AR_SHORT = 300;
    private static final char AR_CHAR = 'z';
    private static final long AR_LONG = 3000000000L;   // decimal long literal > 2^31

    public void foldFieldSorts() {
        //@ assert AR_BYTE == 5;
        //@ assert AR_SHORT == 300;
        //@ assert AR_CHAR == 'z';
        //@ assert AR_LONG == 3000000000L;
    }

    // body-level arithmetic through the real translators (both modes): binary
    // numeric promotion, division/remainder under `checkDivision` (y >= 1), and
    // every arithmetic/comparison/boolean operator the translator must encode.
    // (Bitwise `& | ^ ~` live in `bitwiseOps`: mathematical integers in UNBOUNDED
    // mode have no bit width, so they are BOUNDED-mode-only and rejected loudly.)
    //@ requires x >= 0 && y >= 1 && x <= 20 && y <= 20;
    //@ ensures s == x + y && d == x - y && p == x * y && q == x / y && r == x % y;
    //@ ensures ng == -x && lc == !(x > 0);
    //@ ensures lt == (x < y) && le == (x <= y) && gt == (x > y) && ge == (x >= y) && eq == (x == y) && ne == (x != y);
    public void arithOps(int x, int y) {
        int s = x + y;
        int d = x - y;
        int p = x * y;
        int q = x / y;
        int r = x % y;
        int ng = -x;
        boolean lc = !(x > 0);
        boolean lt = x < y;
        boolean le = x <= y;
        boolean gt = x > y;
        boolean ge = x >= y;
        boolean eq = x == y;
        boolean ne = x != y;
    }

    // bitwise operators at the body level: BOUNDED mode only (UNBOUNDED rejects
    // them with a structured diagnostic, see unsupportedConstructs)
    //@ requires x >= 0 && y >= 0 && x <= 20 && y <= 20;
    //@ ensures b == (x & y) && o == (x | y) && e == (x ^ y) && cp == ~x;
    public void bitwiseOps(int x, int y) {
        int b = x & y;
        int o = x | y;
        int e = x ^ y;
        int cp = ~x;
    }

    // the *body-level* `~` alone (no binary bitwise op to reject first): this is
    // the only fixture that reaches the UNBOUNDED UnaryExpr rejection in `atom()`
    public void bitCompOnly(int x) {
        int r = ~x;
    }

    // shift operators at the body level: BOUNDED mode only (UNBOUNDED rejects
    // them with a structured diagnostic, see unsupportedConstructs). The distance
    // is masked to the low 5 bits exactly like Java (JLS 15.19) and `>>>` is the
    // logical shift.
    //@ requires x >= 0 && x <= 100;
    //@ ensures sl == x * 4 && sr == x / 4 && ur == x / 4;
    //@ ensures slm == (x * 4) && srm == (x / 4) && urm == (x / 4);
    public void shiftOps(int x) {
        int sl = x << 2;
        int sr = x >> 2;
        int ur = x >>> 2;
        int slm = x << 34;   // 34 & 31 = 2
        int srm = x >> 34;
        int urm = x >>> 34;
    }

    // regression: `-8 >>> 2` must be the logical shift result 1073741822,
    // not the arithmetic `-2` (bvshr, not bvashr)
    //@ ensures \result == 1073741822;
    public int unsignedShiftNegative() {
        return -8 >>> 2;
    }

    // shift-distance masking regression: `x << 33 == x << 1` (JLS 15.19)
    //@ requires x >= 0 && x <= 100;
    //@ ensures (x << 33) == (x << 1) && (x >> 33) == (x >> 1) && (x >>> 33) == (x >>> 1);
    public void shiftDistanceMasking(int x) {
        //@ assert (x << 33) == (x << 1);
        //@ assert (x >> 33) == (x >> 1);
        //@ assert (x >>> 33) == (x >>> 1);
    }

    // ---- loop contracts: `\returns` abrupt-completion clauses ----
    // the in-loop `return -1` must satisfy the loop contract's `\returns` clause;
    // a wrong clause is caught by the falsifiable variant

    //@ requires n >= 0;
    //@ ensures \result == 0 || \result == -1;
    public int loopContractReturns(int n) {
        int i = 0;
        //@ maintaining 0 <= i && i <= n;
        //@ decreasing n - i;
        //@ returns \result == -1;
        while (i < n) {
            i = i + 1;
            if (i >= n) {
                return -1;
            }
        }
        return 0;
    }

    //@ requires n > 0;
    //@ ensures \result == -1;
    public int loopContractReturnsWrong(int n) {
        int i = 0;
        //@ maintaining 0 <= i && i <= n;
        //@ decreasing n - i;
        //@ returns \result > 0;   // false at `return -1` -> falsifiable
        while (i < n) {
            i = i + 1;
            if (i >= n) {
                return -1;
            }
        }
        return 0;
    }

    // ---- abnormal loop termination: a `while (true)` loop that leaves only
    // ---- through `break` keeps the post-loop statements enabled
    //@ requires n >= 0 && n <= 3;
    //@ ensures \result == n;
    public int loopExitsOnlyViaBreak(int n) {
        int i = 0;
        while (true) {
            if (i == n) {
                break;
            }
            i = i + 1;
        }
        return i;
    }

    // ---- method calls: the abstract-string model's codePointAt read ----

    //@ requires i >= 0 && i < 2;
    //@ ensures \result == "ab".codePointAt(i);
    public int stringCodePointAt(int i) {
        return "ab".codePointAt(i);
    }

    //@ requires true;
    //@ ensures true;
    public int refiningBlockProven() {
        int y = 0;
        //@ refining
        //@ ensures y == 42;
        //@ begin
        y = 42;
        //@ end
        return y;
    }

    //@ requires true;
    //@ ensures true;
    public int refiningBlockFalsifiable() {
        int y = 0;
        //@ refining
        //@ ensures y == 43;
        //@ begin
        y = 42;
        //@ end
        return y;
    }

    // ---- JML `signals` / `signals_only` self-verification ----
    //
    // The verified method's *own* exceptional postconditions are checked at exit,
    // guarded by the abrupt-completion flag `$exc` (never by `$ret`). Assuming a
    // *callee's* signals clauses at a call site is not implemented: the contract-call
    // encoding does not model callee exceptions yet.

    // exact-type signals; the exception parameter is bound to the thrown value
    //@ requires x < 0;
    //@ ensures true;
    //@ signals (ArithmeticException e) x < 0 && e != null;
    public int signalsExactType(int x) {
        if (x < 0) {
            throw new ArithmeticException();
        }
        return x;
    }

    // the exceptional postcondition is wrong: the `signals` obligation is falsifiable
    //@ requires x < 0;
    //@ ensures true;
    //@ signals (ArithmeticException e) x > 0;
    public int signalsWrongCondition(int x) {
        if (x < 0) {
            throw new ArithmeticException();
        }
        return x;
    }

    // a union parameter matches either thrown alternative
    //@ requires x < 0;
    //@ ensures true;
    //@ signals (ArithmeticException | NullPointerException e) e != null;
    public int signalsUnion(int x) {
        if (x == -1) {
            throw new ArithmeticException();
        }
        if (x == -2) {
            throw new NullPointerException();
        }
        return x;
    }

    // `signals (\everything e)` places no restriction on the exception's type
    //@ requires x < 0;
    //@ ensures true;
    //@ signals (\everything e) e != null;
    public int signalsEverything(int x) {
        if (x < 0) {
            throw new ArithmeticException();
        }
        return x;
    }

    // no exception is thrown: the signals clause is vacuous but still emitted
    //@ ensures \result == x + 1;
    //@ signals (ArithmeticException e) false;
    public int signalsVacuous(int x) {
        return x + 1;
    }

    // per spec case: case 1 constrains the exceptional exit, case 2 the normal one
    //@ requires x < 0;
    //@ signals (ArithmeticException e) e != null;
    //@ also
    //@ requires x >= 0;
    //@ ensures \result == x;
    public int signalsTwoCases(int x) {
        if (x < 0) {
            throw new ArithmeticException();
        }
        return x;
    }

    // `signals_only` permits exactly the listed exception type
    //@ requires x < 0;
    //@ ensures true;
    //@ signals_only ArithmeticException;
    public int signalsOnlyMatch(int x) {
        if (x < 0) {
            throw new ArithmeticException();
        }
        return x;
    }

    // a `signals_only` naming a different exception type is falsifiable
    //@ requires x < 0;
    //@ ensures true;
    //@ signals_only NullPointerException;
    public int signalsOnlyMismatch(int x) {
        if (x < 0) {
            throw new ArithmeticException();
        }
        return x;
    }

    // `signals_only \nothing`: a non-throwing method proves ...
    //@ requires x >= 0;
    //@ ensures \result == x;
    //@ signals_only \nothing;
    public int signalsNothingNonThrowing(int x) {
        return x;
    }

    // ... while a throwing method violates it
    //@ requires x < 0;
    //@ ensures true;
    //@ signals_only \nothing;
    public int signalsNothingThrowing(int x) {
        if (x < 0) {
            throw new ArithmeticException();
        }
        return x;
    }

    // `signals_only \everything` restricts nothing: no obligation is emitted
    //@ requires x < 0;
    //@ ensures true;
    //@ signals_only \everything;
    public int signalsOnlyEverything(int x) {
        if (x < 0) {
            throw new ArithmeticException();
        }
        return x;
    }

    // ---- callee `signals` / `signals_only` assumptions at contract call sites ----

    // `signals_only \nothing` lets the caller treat the call as non-throwing, so
    // the callee's normal `ensures` is usable without an exception guard.
    //@ ensures fieldV == 42;
    //@ signals_only \nothing;
    public void setFieldVSignalsNothing() {
        fieldV = 42;
    }

    //@ requires true;
    //@ ensures true;
    public void callSignalsOnlyNothing() {
        setFieldVSignalsNothing();
        //@ assert fieldV == 42;
    }

    // `signals_only ArithmeticException` makes an exceptional call outcome
    // possible: the caller's catch clause is live and both paths establish the
    // postcondition.
    //@ requires x >= 0;
    //@ ensures \result == x;
    //@ signals_only ArithmeticException;
    public int signalsOnlyCallee(int x) {
        if (x < 0) {
            throw new ArithmeticException();
        }
        return x;
    }

    //@ requires x >= 0;
    //@ ensures \result == 0;
    public int callSignalsOnlyCatch(int x) {
        try {
            int y = signalsOnlyCallee(x);
            return y - y;
        } catch (ArithmeticException e) {
            return 0;
        }
    }

    // `signals (ArithmeticException e) e != null` is assumed on the catch path:
    // without the assumption `e` is an unconstrained value and the postcondition
    // `\result == 0` would be falsifiable. The `signals_only` keeps the exceptional
    // path on the caught type, so the catch is the only way an exception escapes.
    //@ requires x >= 0;
    //@ ensures \result == x;
    //@ signals (ArithmeticException e) e != null;
    //@ signals_only ArithmeticException;
    public int signalsCallee(int x) {
        if (x < 0) {
            throw new ArithmeticException();
        }
        return x;
    }

    //@ requires x >= 0;
    //@ ensures \result == 0;
    public int callSignalsCatchAssumes(int x) {
        try {
            int y = signalsCallee(x);
            return y - y;
        } catch (ArithmeticException e) {
            return e != null ? 0 : 1;
        }
    }

    // The callee's `ensures` holds only on normal exit: `setOrThrowSignals(false)`
    // throws. Assuming the ensures on the exceptional path would wrongly prove the
    // caller's postcondition; a discriminating caller must stay falsifiable.
    //@ assignable this.fieldV;
    //@ ensures fieldV == 123;
    //@ signals_only ArithmeticException;
    //@ signals (ArithmeticException e) true;
    public void setOrThrowSignals(boolean b) {
        if (b) {
            fieldV = 123;
        } else {
            throw new ArithmeticException();
        }
    }

    //@ requires true;
    //@ ensures fieldV == 123;
    public void callSignalsEnsuresNotOnThrow() {
        setOrThrowSignals(false);
    }

    // Per spec case: case 1 permits normal completion only, case 2 the exceptional
    // one. The caller's catch can rely on the second case's signals clause.
    //@ requires x >= 0;
    //@ ensures \result == x;
    //@ signals_only \nothing;
    //@ also
    //@ requires x < 0;
    //@ ensures \result == x;
    //@ signals (ArithmeticException e) e != null;
    //@ signals_only ArithmeticException;
    public int signalsTwoCaseCallee(int x) {
        if (x < 0) {
            throw new ArithmeticException();
        }
        return x;
    }

    //@ requires x < 0;
    //@ ensures \result == 0;
    public int callSignalsTwoCaseCatch(int x) {
        try {
            int y = signalsTwoCaseCallee(x);
            return y - y;
        } catch (ArithmeticException e) {
            return e != null ? 0 : 2;
        }
    }
}

// ---- \invariant_for fixtures: separate top-level types so the class-level
// ---- invariants only constrain the methods that are meant to observe them ----

// the base type contributes its invariants to the statically-visible set of a
// child that extends it (gathered from the context)

class InvariantExamplesBase {
    int limit;

    //@ invariant this.limit > 0;
}

class InvariantExamples extends InvariantExamplesBase {
    int counter;
    static int staticCount;

    //@ invariant counter >= 0;
    //@ invariant this.counter <= 10;
    //@ invariant staticCount >= 0;

    // `counter` is unconstrained at entry (no requires clause): the postcondition
    // is only provable because the class invariants are assumed for `this`
    //@ ensures this.counter >= 0 && this.counter <= 10;
    public int readCounterInv() {
        return this.counter;
    }

    // a method that preserves the invariants verifies
    //@ ensures this.counter == 5;
    public void setCounter5() {
        this.counter = 5;
    }

    // preserving the invariants is part of the postcondition: writing -1 violates
    // `invariant counter >= 0`
    //@ ensures true;
    public void setCounterNeg() {
        this.counter = -1;
    }

    // a `helper` method is exempt from the invariant on entry and exit
    //@ ensures true;
    //@ helper
    public void helperBreaksInvariant() {
        this.counter = -1;
    }

    // the literal \invariant_for spelling expands to the same folded conjunction
    //@ requires \invariant_for(this);
    //@ ensures \invariant_for(this);
    public int explicitInvariantFor(int x) {
        return x;
    }

    // \static_invariant_for(T.class) is recognized (a static method has no
    // enclosing instance, so the instance invariants stay satisfiable and the
    // static-field fact does flow through the folded conjunction)
    //@ requires \static_invariant_for(InvariantExamples.class);
    //@ ensures \result == staticCount + 1;
    public static int staticInvariantDoubles() {
        return staticCount + 1;
    }

    // static methods have no enclosing instance: the instance-method invariant
    // machinery is not in play, so this proves despite violating `staticCount >= 0`
    //@ ensures true;
    public static void staticBreaksCount() {
        staticCount = -1;
    }

    // ---- P4.1: visible-state class invariants at method calls ----
    // A call to a non-helper instance method is a *visible state*:
    // `\invariant_for(this)` must hold before the call (pre-call check) and may
    // be assumed again after it (post-call assume — the callee's own exit
    // discipline re-establishes it, mirrored by `checkPostcondition`).

    // a contract callee that keeps `counter` in bounds. `counter` is assignable,
    // so the post-call state stays consistent even when the callee is invoked
    // from a state that violates the invariant — the pre-call check, not a
    // post-state ex-falso, is what catches such callers (`\nothing` here would
    // make the unconditional `ensures` contradict the pre-state and poison every
    // subsequent obligation).
    //@ assignable this.counter;
    //@ ensures this.counter >= 0 && this.counter <= 10;
    public void resetCounter() {
        this.counter = 3;
    }

    // a contract callee with an uninformative postcondition: `counter` is
    // assignable, so after the call it is fresh — only the post-call assume of
    // the class invariant re-establishes its bounds
    //@ assignable this.counter;
    //@ ensures true;
    public void reassignCounter() {
        this.counter = 3;
    }

    // the invariant holds at the call site (established by the body), so the
    // pre-call check discharges and the method verifies
    //@ ensures true;
    public void callWithInvariantHeld() {
        this.counter = 3;
        this.resetCounter();
        this.counter = 5;
    }

    // the guardrail: breaking the invariant mid-method and only restoring it
    // *after* the call leaves the pre-call check falsifiable
    //@ ensures true;
    public void breakInvariantBeforeCall() {
        this.counter = -1;
        this.resetCounter();
        this.counter = 0;
    }

    // the post-call assume is load-bearing: after `reassignCounter()` the callee's
    // ensures says nothing about `counter`, yet the caller may still prove the
    // explicit assert (and the exit obligation) from the re-assumed invariant
    //@ ensures true;
    public int relyOnInvariantAfterCall() {
        this.counter = 5;
        this.reassignCounter();
        //@ assert this.counter <= 10 && this.counter >= 0;
        return this.counter;
    }

    // a `\helper` callee (P4.1): exempt from the visible-state discipline at the
    // call site, so the invariant may be broken across it and restored afterwards
    //@ assignable this.counter;
    //@ ensures true;
    //@ helper
    public void helperReassignCounter() {
        this.counter = -1;
    }

    //@ ensures true;
    public void helperCallExempt() {
        this.counter = -1;
        this.helperReassignCounter();
        this.counter = 7;
    }

    // the literal `\invariant_for(this)` in the *body* (an explicit assert, not a
    // contract clause) exercises the `handleCall` statement-position expansion:
    // the receiver is atomized and the folded conjunction is asserted here
    //@ ensures true;
    public void invariantForInBody() {
        this.counter = 5;
        //@ assert \invariant_for(this);
    }
}

// an inherited invariant (`this.limit > 0`) is assumed for a subclass method
class InvariantChild extends InvariantExamplesBase {
    //@ ensures this.limit > 0;
    public int readBaseInv() {
        return this.limit;
    }
}

// constructors must *establish* the class invariants: no `\invariant_for(this)`
// is assumed at entry (fields are uninitialized), but the exit obligation holds
class InvariantCtorExamples {
    int counter;

    //@ invariant this.counter >= 0;

    //@ requires c >= 0;
    //@ ensures this.counter == c;
    public InvariantCtorExamples(int c) {
        this.counter = c;
    }
}

// this constructor cannot establish the invariant, so its postcondition must fail
class InvariantCtorBad {
    int counter;

    //@ invariant this.counter >= 0;

    //@ ensures true;
    public InvariantCtorBad(int c) {
        this.counter = -1;
    }
}

// P2.2: constant instance-field initializers meet constructors. The initializer
// (`count = 0`) runs before the constructor body (JLS 12.5), so a constructor
// that never writes `count` still establishes `count == 0` and the class
// invariant: the value now comes from executing the initializer (P2.3), not from
// an entry pin. A constructor that does write the field overrides it through the
// normal SSA store. A `final` instance constant (`cap`) can never be rewritten, so
// an instance method reads its initializer value even though this class has a
// competing constructor.
class ConstantInitCtor {
    private int count = 0;
    private final int cap = 5;

    //@ invariant count >= 0;

    //@ assignable this.count;
    //@ ensures count == 0;
    public ConstantInitCtor() {
        // intentionally empty: the constant initializer establishes the state
    }

    //@ assignable this.count;
    //@ requires n >= 0;
    //@ ensures count == n;
    public ConstantInitCtor(int n) {
        this.count = n;
    }

    // a `final` instance constant can never be rewritten, so an instance method
    // reads its initializer value even though a competing constructor exists
    //@ ensures \result == 5;
    public int capacity() {
        return cap;
    }

    // soundness boundary: `count` is *mutable* instance state, so a method entry
    // state may have been reached through a constructor that overwrote the field
    // (`constInitCtor(int)` stores `count = n`). The initializer is NOT folded
    // into methods here, so `\result == 0` stays unprovable (falsifiable).
    //@ ensures \result == 0;
    public int countAfterAnyCtor() {
        return count;
    }

    // Soundness probes for the direct `\sum` model: a sum over an array with known
    // contents must refute a wrong total. Before the recurrence step was guarded the
    // axiom was inconsistent (it forced `a[lo-1] == 0` for every array), so every
    // query containing a direct `\sum` was unsat and *both* totals were "proven".

    //@ ensures true;
    static int sumLiteralRightTotal() {
        int[] a = {1, 2, 3};
        //@ assert (\sum int i; 0 <= i && i < 3; a[i]) == 6;
        return 0;
    }

    //@ ensures true;
    static int sumLiteralWrongTotal() {
        int[] a = {1, 2, 3};
        //@ assert (\sum int i; 0 <= i && i < 3; a[i]) == 5;
        return 0;
    }

    // an `a.length`-bounded sum over a parameter: the length is pinned by the
    // requires clause, so the concrete total must be provable (and a wrong total
    // refutable) in both verification modes.
    //@ requires a != null && a.length == 3 && a[0] == 1 && a[1] == 2 && a[2] == 3;
    //@ ensures true;
    static int sumLengthBoundRightTotal(int[] a) {
        //@ assert (\sum int i; 0 <= i && i < a.length; a[i]) == 6;
        return 0;
    }

    //@ requires a != null && a.length == 3 && a[0] == 1 && a[1] == 2 && a[2] == 3;
    //@ ensures true;
    static int sumLengthBoundWrongTotal(int[] a) {
        //@ assert (\sum int i; 0 <= i && i < a.length; a[i]) == 5;
        return 0;
    }

    // the same over a local array initializer, i.e. an array copy symbol: this
    // exercises the BOUNDED length model (the copy keeps the real `bv$length`
    // relationship instead of an untied `$len_<symbol>` constant).
    //@ ensures true;
    static int sumInitializerLengthRightTotal() {
        int[] a = {1, 2, 3};
        //@ assert (\sum int i; 0 <= i && i < a.length; a[i]) == 6;
        return 0;
    }

    //@ ensures true;
    static int sumInitializerLengthWrongTotal() {
        int[] a = {1, 2, 3};
        //@ assert (\sum int i; 0 <= i && i < a.length; a[i]) == 5;
        return 0;
    }
}

// P3.2: verification of enum members is rejected up front — enumerations would
// need an ordinal/constant model the VCG does not have
enum Color {
    RED,
    GREEN;

    public int rgb() {
        return 3;
    }
}

// P4.2: a `non_null`-declared array field is the type invariant — assumed at
// method entry (not in constructors), so it derefs without nullchecks and the
// spec still bounds the deref explicitly.
class NonNullHolder {
    /*@ non_null @*/ int[] data;

    //@ requires data.length >= 1;
    //@ ensures data[0] == 5;
    public void storeNonNullField() {
        this.data[0] = 5;
    }

    // A `null` store into a `non_null` array location maps the `null` literal to
    // the per-sort null-array value: the obligation becomes a real (falsifiable)
    // `store non-null into …` nullcheck and the SSA equality stays well-sorted.
    //@ ensures true;
    public NonNullHolder() {
        data = null;
    }

    // the same store through a non-constructor body
    //@ ensures true;
    public void storeNullField() {
        this.data = null;
    }

    // a provably non-null store into the same location still discharges
    //@ ensures data != null;
    public void storeFreshField() {
        data = new int[0];
    }

    // A non-array-sorted RHS stored into an array location is unsupported: the
    // cast `(int[]) o` is a `U`-sorted reference, which the flat model cannot
    // relate to its SMT array slot without an unsound bridge. Generation rejects
    // the store with a source-anchored diagnostic instead of emitting an
    // ill-sorted equality plus a vacuous non-null check.
    //@ ensures true;
    public void storeNonArrayToNonNullField(Object o) {
        data = (int[]) o;
    }
}

// P4.1: the visible-state invariant check extends to an explicit receiver: the
// statically-visible invariants of the *receiver's* class must hold at a call
// `o.m(...)` — checked before and re-assumed after, exactly like `this`.
class InvariantReceiver {
    public int counter;

    //@ invariant counter >= 0;

    //@ requires n >= 0;
    //@ assignable this.counter;
    //@ ensures this.counter == n;
    public InvariantReceiver(int n) {
        this.counter = n;
    }

    //@ requires n >= 0;
    //@ assignable this.counter;
    //@ ensures this.counter == n;
    public void setCounter(int n) {
        this.counter = n;
    }
}

// ---- KeY firstTouch examples (key.ui/examples/firstTouch) — real teaching
// ---- material verified through the VCG. Each class mirrors the corresponding
// ---- KeY example file; only deviations required by the harness are made and
// ---- documented (KeY assumes non-null parameters through its proof config,
// ---- the VCG needs an explicit `a != null` requires; `05-ReverseArray`'s
// ---- `main` driver and `08-Java5`'s Iterable machinery are dropped).

// KeY firstTouch 05-ReverseArray: in-place reversal with a quantified `\old`
// content invariant. Generation is exact (pinned by golden snapshots); the
// content-level `\old` reasoning exceeds the solver budget, so no Z3 verdict
// is asserted — both methods are exercised as generation-only fixtures.
class KeyReverseArray {

    public int[] a;

    public KeyReverseArray() {
    }

    // A plain (nullable) `int[]` field rejects the same unsupported non-array
    // store: `(int[]) o` is `U`-sorted, not an SMT array.
    //@ requires true;
    //@ ensures true;
    public void storeNonArrayToPlainField(Object o) {
        a = (int[]) o;
    }

    /*@ public normal_behavior
      @ requires a != null && a.length >= 0;
      @ ensures (\forall int j; j >= 0 && j < a.length; a[j] == \old(a[a.length - (j+1)]));
      @ assignable a[*];
      @*/
    public void reverse() {
        int i = 0;

        final int length = (a.length / 2);
        /*@
          @ loop_invariant
          @   (\forall int j; j >= 0 && j < i; \old(a[a.length - (j+1)]) == a[j] && \old(a[j]) == a[a.length - (j+1)])
          @   && (\forall int j; j >= i && j < length; \old(a[a.length - (j+1)]) == a[a.length - (j+1)] && \old(a[j]) == a[j])
          @   && (a.length % 2 != 0 ==> \old(a[a.length / 2]) == a[length])
          @   && i >= 0 && i <= length;
          @ assignable a[*];
          @ decreases a.length - i;
          @*/
        while (i < length) {
            int tmp = a[i];
            a[i] = a[a.length - (i+1)];
            a[a.length - (i+1)] = tmp;
            i++;
        }
    }

    /*@ public normal_behavior
      @ requires p_a != null && p_a.length >= 0;
      @ ensures (\forall int j; j >= 0 && j < \old(p_a.length); \result[j] == \old(p_a[p_a.length - (j+1)])) &&
      @\result.length == \old(p_a.length);
      @ diverges true;
      @*/
    public int[] reverse2(int[] p_a) {
        int[] b = new int[p_a.length];
        int i = 0;
        /*@
          @ loop_invariant (\forall int j; j >= 0 && j < i; b[j] == p_a[p_a.length - (j+1)]) && i >= 0 && i <= p_a.length;
          @ assignable b[*];
          @*/
        while (i < p_a.length) {
            b[i] = p_a[p_a.length - (i+1)];
            i++;
        }
        return b;
    }
}

// KeY firstTouch 06-BinarySearch: the classic search, verified through its loop
// invariant. The only deviation from the example is the explicit `a != null`
// requires (KeY assumes non-null parameters, the VCG requires the clause).
class KeyBinarySearch {

    /*@ public normal_behaviour
      @   requires a != null &&
      @     (\forall int x; (\forall int y; 0 <= x && x < y && y < a.length; a[x] <= a[y]));
      @   ensures ((\exists int x; 0 <= x && x < a.length; a[x] == v) ? a[\result] == v : \result == -1);
      @*/
    static /*@pure@*/ int search(int[] a, int v) {
        int l = 0;
        int r = a.length - 1;

        if(a.length == 0) return -1;
        if(a.length == 1) return a[0] == v ? 0 : -1;

        /*@ loop_invariant 0 <= l && l < r && r < a.length
          @                && (\forall int x; 0 <= x && x < l; a[x] < v)
          @                && (\forall int x; r < x && x < a.length; v < a[x]);
          @ assignable \nothing;
          @ decreases r - l;
          @*/
        while(r > l + 1) {
            int mid = l + (r - l) / 2;
            if(a[mid] == v) {
                return mid;
            } else if(a[mid] > v) {
                r = mid;
            } else {
                l = mid;
            }
        }

        if(a[l] == v) return l;
        if(a[r] == v) return r;
        return -1;
    }
}

// KeY firstTouch 08-Java5: a for-each sum whose contract uses the JML `\sum`
// generalized quantifier over a symbolic range (the KeY-specific `\index` loop
// variable bounds the version inside the loop; `a.length` bounds the version in
// the postcondition). The VCG models `\sum int j; lo <= j && j < hi; a[j]` as a
// recursive SMT summation (see ExprTranslator.translateSum), so the example
// verifies in UNBOUNDED mode (see the `proven` list; BOUNDED is a documented
// solver limitation, see `testSumLoopInvariantBoundedLimitation`). Deviations
// from the example: an
// explicit `a != null` requires (KeY assumes non-null fields through its proof
// config; the VCG needs the clause), and the `implements Iterable`/`Trivial`
// machinery is dropped.
final class KeyFor {

    int[] a;

    //@ requires a != null;
    int sum() {
        int s = 0;
        int z = a.length;

        /*@ maintaining s == (\sum int j; 0 <= j && j < \index; a[j]);
          @ maintaining 0 <= \index && \index <= a.length;
          @ decreasing a.length - \index;
          @ assignable \strictly_nothing;
          @*/
        for (int i : a) s += i;
        return s;
    }
}

// P3.2 rejection shapes for the `\sum` model (P6.1): only bounded single-variable
// ranges with a direct array-read term are modeled; every other shape must abort
// with a structured diagnostic (see testUnsupportedConstructsRejected).
final class KeySumBadShapes {

    int[] a;

    //@ requires a != null;
    //@ ensures \result == (\sum int j; 0 <= j && j < a.length; j);
    int sumNoArrayTerm() {
        return 5;
    }

    //@ requires a != null;
    //@ ensures \result == (\sum int j; 0 <= j; a[j]);
    int sumNoUpperBound() {
        return 0;
    }

    //@ requires a != null;
    //@ ensures \result == (\sum int j; 0 <= j && j < a.length && j != 3; a[j]);
    int sumExtraRangeConjunct() {
        return 0;
    }

    //@ requires a != null;
    //@ ensures \result == (\sum int j; 0 <= j && j < a.length; a[j] + 1);
    int sumNonArrayTerm() {
        return 0;
    }

    // a conditional sum term that is not the count/indicator idiom must stay
    // rejected instead of being widened to arbitrary `? :` terms
    //@ requires a != null;
    //@ ensures \result == (\sum int j; 0 <= j && j < a.length; a[j] > 0 ? a[j] : 0);
    int sumNonIndicatorConditional() {
        return 0;
    }

    // core #83 element/range-domain bindings have no VCG encoding (the domain is
    // a property of the binding node, not of the range clause): must be rejected
    // loudly instead of expanding the body over the whole index type
    //@ requires a != null && (\forall int e : a; e > 0);
    //@ ensures true;
    void quantIterableDomain(int[] a) {}

    //@ requires a != null && (\sum int e : a; e) == 3;
    //@ ensures true;
    void sumIterableDomain(int[] a) {}
}

// KeY firstTouch 10-SITA: SITA3 — the first common entry search (loop with a
// break, verified through its invariant), the element swap, and the rearrange
// driver that composes them. Deviations from the example: explicit non-null
// requires for the array parameters.
class KeySITA3 {
    public int[] a1;
    public int[] a2;
    int i, j;

    /*@ public normal_behaviour
      @  requires a1 != null && a2 != null && 0 <= l && l < r &&
      @    r <= a1.length && r <= a2.length;
      @  assignable \nothing;
      @  ensures (l <= \result && \result < r &&
      @       a1[\result] == a2[\result])
      @    || \result == r;
      @  ensures (\forall int j; l <= j && j < \result;
      @    a1[j] != a2[j]);
      @*/
    public int commonEntry(int l, int r) {
        int k = l;

        /*@ loop_invariant
          @   l <= k && k <= r
          @   && (\forall int i; l <= i && i < k; a1[i] != a2[i]);
          @
          @  assignable \nothing;
          @  decreases a1.length - k;
          @*/
        while(k < r) {
            if(a1[k] == a2[k]) {
                break;
            }
            k++;
        }
        return k;
    }

    /*@ public normal_behaviour
      @  requires a != null && 0 <= pos1 && 0 <= pos2 &&
      @    pos1 < a.length && pos2 < a.length;
      @  ensures
      @    a[pos1] == \old(a[pos2]) &&
      @    a[pos2] == \old(a[pos1]);
      @  assignable a[pos1], a[pos2];
      @*/
    public void swap(int[] a, int pos1, int pos2) {
        int temp;
        temp = a[pos1];
        a[pos1] = a[pos2];
        a[pos2] = temp;
    }

    /*@ public normal_behaviour
      @  requires a1.length == a2.length;
      @  ensures  (\forall int i; 0 <= i && i < a1.length;
      @      a1[i] == a2[i] ==>
      @    (\forall int j;0 <= j && j < i; a1[j] == a2[j]));
      @  assignable a1[*],a2[*];
      @*/
    public void rearrange() {
        int m = 0;
        int k = 0;

        /*@ maintaining
          @ 0 <= m && m <= a1.length && k <= m && 0 <= k &&
          @ (\forall int i;0<= i && i < k;
          @      a1[i] == a2[i]) &&
          @  (\forall int j; k <= j && j < m;
          @    a1[j] != a2[j]);
          @
          @  assignable a1[*],a2[*];
          @  decreases a1.length - m;
          @*/
        while (m < a1.length) {
            m = commonEntry(m, a1.length);
            if (m < a1.length) {
                swap(a1, m, k);
                if (a1 != a2) {
                    swap(a2, m, k);
                }
                k = k + 1;
                m = m + 1;
            }
        }
    }
}
