// Fixtures for the VCG `assignable`-frame semantics at contract call sites and
// in loop contracts. Kept in a separate resource: adding a top-level class to
// VcgExamples.java would change every golden query.

class FrameExamples {
    static int counter;
    int field;

    static class Box {
        int value;
        Box next;
        int[] data;

        //@ assignable this;
        //@ ensures true;
        void reset() {
            this.value = 7;
        }

        //@ assignable \nothing;
        //@ ensures true;
        void resetNothing() {
            this.value = 8;
        }
    }

    // ---- 1. callee parameter receiver field (`assignable b.value`) ----

    //@ requires b != null;
    //@ assignable b.value;
    //@ ensures true;
    static void setValue(Box b) {
        b.value = 7;
    }

    // CONTRACT does not inline the callee body, so only the frame havoc decides
    // whether the caller keeps the stale `b.value == 1`. It must be falsifiable.
    //@ ensures true;
    void callParamReceiverField() {
        Box b = new Box();
        b.value = 1;
        setValue(b);
        //@ assert b.value == 1;
    }

    // ---- 2. array parameter (`assignable a[*]`) and a `\nothing` control ----

    //@ requires a != null && a.length >= 1;
    //@ assignable a[*];
    //@ ensures true;
    static void zeroArray(int[] a) {
        a[0] = 0;
    }

    //@ ensures true;
    void callArrayParam() {
        int[] x = new int[]{1};
        zeroArray(x);
        //@ assert x[0] == 1;
    }

    //@ requires a != null && a.length >= 1;
    //@ assignable \nothing;
    //@ ensures true;
    static void zeroArrayNothing(int[] a) {
        a[0] = 0;
    }

    //@ ensures true;
    void callArrayParamNothing() {
        int[] x = new int[]{1};
        zeroArrayNothing(x);
        //@ assert x[0] == 1;
    }

    // ---- 3. `assignable this` on the receiver ----

    //@ ensures true;
    void callThisFrame() {
        Box b = new Box();
        b.value = 1;
        b.reset();
        //@ assert b.value == 1;
    }

    // `\nothing` control: the callee body is not inlined, so the caller keeps
    // its value and the assertion proves.
    //@ ensures true;
    void callThisNothingFrame() {
        Box b = new Box();
        b.value = 1;
        b.resetNothing();
        //@ assert b.value == 1;
    }

    // ---- 4. static field frame of the enclosing type ----

    //@ assignable FrameExamples.counter;
    //@ ensures true;
    static void bumpCounterFrame() {
        counter = counter + 1;
    }

    //@ ensures true;
    void callStaticFrame() {
        counter = 0;
        bumpCounterFrame();
        //@ assert counter == 0;
    }

    //@ assignable \nothing;
    //@ ensures true;
    static void bumpCounterNothing() {
        counter = counter + 1;
    }

    //@ ensures true;
    void callStaticNothingFrame() {
        counter = 0;
        bumpCounterNothing();
        //@ assert counter == 0;
    }

    // ---- assignable_free is in the assignable kind set ----

    //@ assignable_free \nothing;
    //@ ensures true;
    static void touchNothingFree(Box b) {
        b.value = 5;
    }

    //@ ensures true;
    void callFreeNothingFrame() {
        Box b = new Box();
        b.value = 1;
        touchNothingFree(b);
        //@ assert b.value == 1;
    }

    // ---- 5. only the named object is havoced ----

    //@ requires other != null;
    //@ assignable other.value;
    //@ ensures true;
    static void touchOther(Box other) {
        other.value = 9;
    }

    //@ requires b != null && o != null && b != o;
    //@ ensures true;
    void callOtherOnly(Box b, Box o) {
        b.value = 1;
        touchOther(o);
        //@ assert b.value == 1;
    }

    // ---- 6. unsupported frame shapes reject loudly at the caller ----

    //@ requires b != null;
    //@ assignable b.next.value;
    //@ ensures true;
    static void touchNested(Box b) {
    }

    //@ ensures true;
    void callUnsupportedNestedFrame() {
        Box b = new Box();
        touchNested(b);
    }

    //@ requires b != null;
    //@ assignable b.data[0];
    //@ ensures true;
    static void touchArrayFieldEntry(Box b) {
    }

    //@ ensures true;
    void callUnsupportedArrayFieldFrame() {
        Box b = new Box();
        touchArrayFieldEntry(b);
    }

    //@ requires b != null;
    //@ assignable b;
    //@ ensures true;
    static void touchObjectParam(Box b) {
    }

    //@ ensures true;
    void callUnsupportedObjectParamFrame() {
        Box b = new Box();
        touchObjectParam(b);
    }

    // ---- 7. loop frames (LOOP_CONTRACT only) ----

    //@ requires n >= 0;
    //@ ensures true;
    void loopFrameNothing(int n) {
        int i = 0;
        //@ loop_invariant 0 <= i && i <= n;
        //@ assignable \nothing;
        while (i < n) {
            this.field = 1;
            i = i + 1;
        }
    }

    //@ requires n >= 0;
    //@ ensures true;
    void loopFrameThisField(int n) {
        int i = 0;
        //@ loop_invariant 0 <= i && i <= n;
        //@ assignable this.field;
        while (i < n) {
            this.field = 1;
            i = i + 1;
        }
    }

    //@ requires n >= 0;
    //@ ensures true;
    void loopFrameLocalOnly(int n) {
        int i = 0;
        //@ loop_invariant 0 <= i && i <= n;
        //@ assignable \nothing;
        while (i < n) {
            int y = i;
            y = y + 1;
            i = i + 1;
        }
    }

    //@ requires n >= 0 && a != null && a.length >= n;
    //@ ensures true;
    void loopFrameArray(int[] a, int n) {
        int i = 0;
        //@ loop_invariant 0 <= i && i <= n && a != null && a.length >= n;
        //@ assignable a[*];
        while (i < n) {
            a[i] = 1;
            i = i + 1;
        }
    }

    //@ requires n >= 0 && a != null && a.length >= n;
    //@ ensures true;
    void loopFrameArrayNothing(int[] a, int n) {
        int i = 0;
        //@ loop_invariant 0 <= i && i <= n && a != null && a.length >= n;
        //@ assignable \nothing;
        while (i < n) {
            a[i] = 1;
            i = i + 1;
        }
    }

    // ---- 8. unmodeled loop clause kinds reject loudly ----

    //@ requires n >= 0;
    //@ ensures true;
    void loopRejectsEnsures(int n) {
        int i = 0;
        //@ loop_invariant 0 <= i && i <= n;
        //@ ensures true;
        while (i < n) {
            i = i + 1;
        }
    }
}
