// Verification challenges collected while comparing JMLtk's VCG with JJBMC/JBMC/KeY.
// Each comment names the issue the original tool had; the tests pin how the VCG
// handles the same program (see the `challenge` region of VcgSemanticsTest).

class ChallengeExamples {

    // JJBMC cannot express this contract: it only supports one quantified variable
    // per quantifier, and requires bounds of the exact form `i >= LOWER && i < HIGHER`
    // (the ordering may differ, but no other deviation, and no interdependencies like
    // `i < j`). The VCG models multi-variable binders with an arbitrary range guard.
    //
    // `java.util.Arrays.sort` has no JML contract and no body, so the body calls the
    // local bodyless `sort` below instead: its contract is what the VCG refines the
    // call with (see `testChallengeContainsDuplicateUsesTheLocalSortContract`).
    /*@
      normal_behavior
        requires nums != null;
        assignable nums[*];
        ensures \result ==> (\exists int i, j; 0 <= i && i < j && j < nums.length; nums[i] == nums[j]);
        ensures !\result ==> (\forall int i, j; 0 <= i && i < j && j < nums.length; nums[i] != nums[j]);
    @*/
    public boolean containsDuplicate(int[] nums) {
        sort(nums);
        int n = nums.length;

        for (int i = 0; i < n - 1; i++) {
            if (nums[i] == nums[i + 1]) {
                return true;
            }
        }
        return false;
    }

    // The sorting contract `java.util.Arrays.sort` cannot provide. A local bodyless
    // method models it: the array is sorted, and the duplicate-existence predicate is
    // preserved (`\old` is the call-site state), which is exactly what the sorted
    // adjacent-pair scan above relies on.
    /*@
      normal_behavior
        requires nums != null;
        assignable nums[*];
        ensures (\forall int i; 0 <= i && i < nums.length - 1; nums[i] <= nums[i + 1]);
        ensures (\exists int i, j; 0 <= i && i < j && j < nums.length; nums[i] == nums[j])
              == (\exists int i, j; 0 <= i && i < j && j < \old(nums.length); \old(nums[i]) == \old(nums[j]));
    @*/
    private native void sort(int[] nums);

    // JBMC loses assumptions about array lengths when the array is created
    // nondeterministically, so it fails to prove that `\result[0]` is a valid access.
    // The VCG binds the length and every element of the literal array initializer.
    //
    // `requires celsius == celsius` excludes NaN: Java/JML `==` on floating point is
    // IEEE equality, so the element postconditions would be false for a NaN input
    // (NaN != NaN), even though the value stored in the result is the same NaN.
    /*@  normal_behavior
        requires celsius == celsius;
        assignable  \nothing;
        ensures \result != null;
        ensures \result.length == 2;
        ensures \result[0] == celsius + 273.15;
        ensures \result[1] == celsius * 1.8 + 32.0;
        */
    public double[] convertTemperature(double celsius) {
        return new double[] { celsius + 273.15, celsius * 1.80 + 32.00 };
    }

    // The quantified contract with a direct implementation: the nested loops realize
    // the `\exists`/`\forall` binders without a sort or library call, and the VCG
    // models the multi-variable binder with the interdependent bounds
    // `0 <= i && i < j && j < nums.length`.
    /*@
      normal_behavior
        requires nums != null;
        assignable \nothing;
        ensures \result ==> (\exists int i, j; 0 <= i && i < j && j < nums.length; nums[i] == nums[j]);
        ensures !\result ==> (\forall int i, j; 0 <= i && i < j && j < nums.length; nums[i] != nums[j]);
    @*/
    public boolean containsDuplicateQuantified(int[] nums) {
        int n = nums.length;
        for (int i = 0; i < n; i++) {
            for (int j = i + 1; j < n; j++) {
                if (nums[i] == nums[j]) {
                    return true;
                }
            }
        }
        return false;
    }

    // There is no upper bound on the number of loop iterations; for arrays this only
    // works in bounded model checking because the maximum length of a nondeterministic
    // array can be configured below the maximum iteration count. In the VCG the plain
    // loop is only bounded by the unrolling depth, so the postcondition needs an
    // invariant (the method below) to hold for every `x`.
    /*@
      normal_behavior
        requires true;
        assignable \nothing;
        ensures (x <= 0 ==> \result == 0) && (x > 0 ==> \result == x);
    @*/
    public static int echo(int x) {
        int res = 0;
        for (int i = 0; i < x; i++) {
            res = res + 1;
        }
        return res;
    }

    // The same loop with the invariant the unrolling cannot synthesize; an annotated
    // loop is abstracted by its invariant, so this holds for an unbounded `x`.
    /*@
      normal_behavior
        requires true;
        assignable \nothing;
        ensures (x <= 0 ==> \result == 0) && (x > 0 ==> \result == x);
    @*/
    public static int echoWithInvariant(int x) {
        int res = 0;
        //@ loop_invariant 0 <= i && (x >= 0 ==> i <= x) && (x < 0 ==> i == 0) && res == i;
        for (int i = 0; i < x; i++) {
            res = res + 1;
        }
        return res;
    }
}
