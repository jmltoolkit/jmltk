// ---- IEEE-754 float/double model ----
// `float`/`double` are encoded as SMT-LIB IEEE-754 binary32/binary64 with
// round-to-nearest-even (Java/JEP 306 strict semantics). `assert 0.1 + 0.2 != 0.3`
// is the discriminant against a Real model, which proves the negation.
class FpExamples {

    //@ ensures true;
    public void fpRoundingDiscriminant() {
        //@ assert 0.1 + 0.2 != 0.3;
    }

    //@ ensures true;
    public void fpRepeatedRounding() {
        // Java evaluates `1.0 / 3.0 * 3.0` to exactly `1.0` (the two roundings
        // cancel); `49.0` does not cancel and is the discriminating case.
        //@ assert 1.0 / 49.0 * 49.0 != 1.0;
    }

    //@ ensures 0.0 == -0.0;
    public void fpSignedZeroEqual() { }

    // falsifiable-by-design: IEEE-754 `+0.0 == -0.0`, so the negation is false.
    //@ ensures 0.0 != -0.0;
    public void fpSignedZeroNotEqualFalsifiable() { }

    // `fp.eq` is Java `==`: NaN is unequal to itself (a Real/`=` model would
    // wrongly make this true, and a bitwise `=` wrongly makes the negation false).
    //@ ensures Double.NaN != Double.NaN;
    public void fpNaNNotEqual() { }

    // falsifiable-by-design: Java `Double.NaN == Double.NaN` is false.
    //@ ensures Double.NaN == Double.NaN;
    public void fpNaNEqualFalsifiable() { }

    //@ ensures true;
    public void fpFloatToDouble() {
        float f = 1;
        double d = f;
        //@ assert d == 1.0;
    }

    // `0.1f` is the binary32 rounding of `0.1`; the comparison promotes it back
    // to binary64, where it is not the binary64 `0.1`.
    //@ ensures true;
    public void fpDoubleToFloatRounds() {
        //@ assert (float) 0.1 != 0.1;
    }

    // long -> double rounds (JLS 5.1.2): 2^53 + 1 is not representable in binary64.
    //@ ensures true;
    public void fpLongToDoubleRounds() {
        long l = 9007199254740993L;
        double d = l;
        //@ assert d == 9007199254740992.0;
    }

    // int -> float rounds as well (int is exact up to 2^53 for double, 2^24 for float)
    //@ ensures true;
    public void fpIntToFloatRounds() {
        int i = 16777217;
        float f = i;
        //@ assert f == 16777216.0f;
    }

    // Java FP -> int truncates toward zero (JLS 5.1.3)
    //@ ensures (int) 2.9 == 2;
    public void fpCastTruncates() { }

    //@ ensures (int) -2.9 == -2;
    public void fpCastTruncatesNegative() { }

    // ... and saturates outside the int range instead of wrapping
    //@ ensures (int) 1e30 == Integer.MAX_VALUE;
    public void fpCastSaturatesIntPositive() { }

    //@ ensures (int) -1e30 == Integer.MIN_VALUE;
    public void fpCastSaturatesIntNegative() { }

    //@ ensures (long) 1e30 == Long.MAX_VALUE;
    public void fpCastSaturatesLongPositive() { }

    // NaN maps to 0, the infinities saturate to MIN/MAX
    //@ ensures (int) Double.NaN == 0;
    public void fpCastNaN() { }

    //@ ensures (int) Double.POSITIVE_INFINITY == Integer.MAX_VALUE;
    public void fpCastPositiveInfinity() { }

    //@ ensures (int) Double.NEGATIVE_INFINITY == Integer.MIN_VALUE;
    public void fpCastNegativeInfinity() { }

    // a narrower integer target: FP -> int saturation, then the int -> byte wrap
    //@ ensures (byte) 1e30 == (byte) Integer.MAX_VALUE;
    public void fpCastNarrowByte() { }

    // pieces of the int range are in range, so they truncate instead of saturating
    //@ ensures (int) -2147483648.9 == Integer.MIN_VALUE;
    public void fpCastIntMinInRange() { }

    //@ ensures (int) 2147483647.9 == Integer.MAX_VALUE;
    public void fpCastIntMaxInRange() { }

    // Java % on float/double is the truncated remainder (`fp.rem`), not `fp.mod`
    //@ ensures 7.5 % 2.0 == 1.5;
    public void fpRemainder() { }

    //@ ensures -7.5 % 2.0 == -1.5;
    public void fpRemainderNegative() { }

    // Java `%` keeps the dividend's sign even with a negative divisor: it is
    // C's fmod, not the IEEE-754 remainder (`fp.rem`, the nearest quotient)
    //@ ensures 7.5 % -2.0 == 1.5;
    public void fpRemainderNegativeDivisor() { }

    //@ ensures -7.5 % -2.0 == -1.5;
    public void fpRemainderBothNegative() { }

    // parameters, returns, comparisons and a loop
    //@ requires x > 0.0;
    //@ ensures \result >= x;
    public double fpContractWithLoop(double x) {
        double r = x;
        int i = 0;
        while (i < 2) {
            r = r + x;
            i = i + 1;
        }
        return r;
    }

    //@ requires a > 0.0 && b > 0.0;
    //@ ensures \result >= 0.0;
    public double fpParamsAndReturn(double a, double b) {
        return a * b;
    }

    // `Float`/`Double` constants are compile-time values in both code and contracts
    //@ ensures Double.MAX_VALUE > 1.0e300;
    public void fpDoubleMaxValue() { }

    //@ ensures Double.MIN_VALUE > 0.0 && Double.MIN_NORMAL > Double.MIN_VALUE;
    public void fpDoubleSubnormals() { }

    //@ ensures Float.MAX_VALUE > 3.0e38f;
    public void fpFloatMaxValue() { }

    //@ ensures Float.MIN_VALUE > 0.0f;
    public void fpFloatSubnormals() { }

    //@ ensures Double.POSITIVE_INFINITY > Double.MAX_VALUE;
    public void fpInfinities() { }
}

class FpFieldExamples {
    double value;

    //@ ensures value == 2.5;
    public void fpInstanceField() {
        value = 2.5;
    }

    //@ requires a != null && a.length >= 2;
    //@ ensures a[0] == 1.5 && a[1] == -2.25;
    public void fpArrayStore(double[] a) {
        a[0] = 1.5;
        a[1] = -2.25;
    }

    //@ requires a != null && a.length >= 1;
    //@ ensures a[0] == 0.5f;
    public void fpFloatArrayStore(float[] a) {
        a[0] = 0.5f;
    }

    // int elements are widened to the FP element sort on initialization and store
    //@ requires a != null && a.length >= 2;
    //@ ensures a[0] == 1.0 && a[1] == 2.0;
    public void fpArrayFromInts(double[] a) {
        int i = 1;
        a[0] = 1;
        a[1] = i + 1;
    }
}

class FpToStringProbe {
    // The abstract-string model has no float/double rendering (`String.valueOf`)
    //@ ensures true;
    public String fpStringConcat(double d) {
        return "" + d;
    }
}
