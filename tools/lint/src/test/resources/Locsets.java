public class Locsets {
    int[] a;
    int x;
    Box box;
    int n;

    //@ assignable \nothing;
    void empty() {
    }

    //@ assignable \strictly_nothing;
    void strictlyEmpty() {
    }

    //@ assignable x;
    void single() {
    }

    //@ assignable a[0];
    void cell() {
    }

    //@ assignable a[*];
    void array() {
    }

    //@ assignable \everything;
    void vacuous() {
    }

    //@ assignable x, \everything;
    void vacuousUnion() {
    }

    //@ assignable this;
    void thisReference() {
    }

    //@ assignable this.x;
    void thisField() {
    }

    //@ assignable box.value;
    void qualifiedField() {
    }

    //@ assignable x[0];
    void nonArrayIndex() {
    }

    //@ assignable a[0..n];
    void rangeIndex() {
    }

    static class Box {
        int value;
    }
}
