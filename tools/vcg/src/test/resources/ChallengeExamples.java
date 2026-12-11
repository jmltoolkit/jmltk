// Verification challenges collected while comparing JMLtk's VCG with JJBMC/JBMC/KeY.
// Each comment names the issue the original tool had; the tests pin how the VCG
// handles the same program (see the `challenge` region of VcgSemanticsTest).

import java.util.Arrays;

class ChallengeExamples {

    // JJBMC cannot express this contract: it only supports one quantified variable
    // per quantifier, and requires bounds of the exact form `i >= LOWER && i < HIGHER`
    // (the ordering may differ, but no other deviation, and no interdependencies like
    // `i < j`). The VCG models multi-variable binders with an arbitrary range guard.
    //
    // The body sorts through `java.util.Arrays.sort`, a library call without a JML
    // contract and without a body to inline, so the VCG refuses to guess its effect
    // (see `testChallengeContainsDuplicateRequiresAContractForTheSortCall`).
    /*@
      normal_behavior
        requires nums != null;
        assignable \nothing;
        ensures \result ==> (\exists int i, j; 0 <= i && i < j && j < nums.length; nums[i] == nums[j]);
        ensures !\result ==> (\forall int i, j; 0 <= i && i < j && j < nums.length; nums[i] != nums[j]);
    @*/
    public boolean containsDuplicate(int[] nums) {
        Arrays.sort(nums);
        int n = nums.length;

        for (int i = 0; i < n - 1; i++) {
            if (nums[i] == nums[i + 1]) {
                return true;
            }
        }
        return false;
    }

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

    // The quantified contract alone (no library call): the multi-variable binder and
    // the interdependent bounds `0 <= i && i < j && j < nums.length` are modeled, so
    // the false postcondition of this trivial body is refutable.
    /*@
      normal_behavior
        requires nums != null;
        assignable \nothing;
        ensures \result ==> (\exists int i, j; 0 <= i && i < j && j < nums.length; nums[i] == nums[j]);
        ensures !\result ==> (\forall int i, j; 0 <= i && i < j && j < nums.length; nums[i] != nums[j]);
    @*/
    public boolean containsDuplicateQuantified(int[] nums) {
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
        //@ loop_invariant 0 <= i && i <= x && res == i;
        for (int i = 0; i < x; i++) {
            res = res + 1;
        }
        return res;
    }
}
