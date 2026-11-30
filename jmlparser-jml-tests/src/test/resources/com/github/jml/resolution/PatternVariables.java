package com.github.jml.resolution;

class A {}

class B extends A {
    int test() {
        return 1;
    }
}

class PatternVariables {
    // simple conjunction
    //@ requires x instanceof B y && y.test() > 0;
    void simple(A x) {}

    // duplicate pattern variable with a use
    //@ requires x instanceof B y && z instanceof B y && y.test() > 0;
    void duplicate(A x, A z) {}

    // chained uses
    //@ requires x instanceof B y && y.test() > 0 && y.test() < 10;
    void chained(A x) {}

    // JML implication
    //@ requires x instanceof B y ==> y.test() > 0;
    void implication(A x) {}

    // backward implication: b <== a means a ==> b
    //@ requires y.test() > 0 <== x instanceof B y;
    void backwardImplication(A x) {}

    // chained implication (right associative)
    //@ requires x instanceof B y ==> y.test() > 0 ==> y.test() < 10;
    void chainedImplication(A x) {}

    // duplicate pattern binding in plain Java
    void plainDuplicate(A x, A z) {
        if (x instanceof B y && z instanceof B y) {
            y.test();
        }
    }

    // parenthesised pattern
    //@ requires (x instanceof B y) && y.test() > 0;
    void parenthesised(A x) {}

    // ensures
    //@ ensures x instanceof B y && y.test() > 0;
    void ensuresCase(A x) {}

    // JML assert statement
    void assertCase(A x) {
        //@ assert x instanceof B y && y.test() > 0;
    }

    // loop invariant
    void loopCase(A x, int n) {
        /*@ maintaining x instanceof B y && y.test() > 0;
          @ decreasing n;
          @*/
        while (n > 0) {
            n--;
        }
    }

    // pattern inside a quantified expression
    //@ requires (\forall int i; 0 <= i && i < 3; x instanceof B y && y.test() > 0);
    void quantified(A x) {}

    // plain Java control
    void plainJava(A x) {
        if (x instanceof B y && y.test() > 0) {
            y.test();
        }
        while (x instanceof B y && y.test() > 0) {
            y.test();
        }
    }
}
