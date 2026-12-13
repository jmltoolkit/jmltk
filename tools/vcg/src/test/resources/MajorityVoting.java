// KeY heap/voting: the classic `MajorityVoting` challenge (majority election over a
// votes array) plus the count-style `\sum` sanity cases. The contract and both loop
// invariants are the KeY ones; only the `(at)` markers are written as `@`. The
// counting sums `\sum int b; 0 <= b && b < n; votes[b] == a ? 1 : 0` are the
// standard JML idiom and are modeled as the recursive SMT function `jmlCount`
// (see tools/vcg/README.md).

class MajorityVoting {
    /**
     * number of voters
     */
    int V;

    /**
     * number of candidates
     */
    int C;

    /**
     * Vorbedingungen: - es wird mind. 1 Stimme abgegeben
     * - die Stimmen werden für gueltige Kandidaten abgegeben
     * - V passt zum übergebenen Array
     *
     * Nachbedingungen: - das Ergebnis beschreibt einen gueltigen Kandidaten
     * - jeder Kandidat vereint hoechstens so viele Stimmen auf sich wie der Gewinner
     */
    /*@ public normal_behaviour
      @      requires (votes != null);
      @      requires (1 <= votes.length);
      @      requires (votes.length == V);
      @      requires (C >= 1);
      @      requires (\forall int a; 0 <= a && a < votes.length; 1 <= votes[a] && votes[a] <= C);
      @      assignable \nothing;
      @      ensures (1 <= \result && \result <= C);
      @      ensures (\forall int a; 1 <= a && a <= C; ((\sum int b; 0 <= b && b < votes.length; votes[b] == a ? 1 : 0) <= (\sum int c; 0 <= c && c < votes.length ; votes[c] == \result ? 1 : 0)));
      @*/
    int majorityVoting(int[] votes) {
        int[] res = new int[C + 1];
        int i = 0;

        /**
         * Schleifeninvariante: - i liegt im gueltigen Bereich
         *                      - res enthaelt für jeden Kandidaten die Zahl an bisher ausgezaehlten Stimmen, die dieser Kandidaten auf sich vereint
         */
        /*@ loop_invariant
          @      0 <= i && i <= V && (\forall int a; 0 <= a && a < res.length; (\sum int b; 0 <= b && b < i ; votes[b] == a ? 1:0) == res[a]);
          @      assignable res[*];
          @      decreases V - i;
          @*/
        while (i < V) {
            res[votes[i]]++;
            i++;
        }

        //Vereinfachung: elect soll zwischen 1 und C liegen; initialisiere max mit res[i] (und nicht mit 0) um Invariante res[elect] = max zu garantieren
        //int max = 0;
        //int elect = 0;
        int max = res[1];
        int elect = 1;
        i = 1;

        /**
         * Schleifeninvariante: - i liegt im gueltigen Bereich
         *                      - max ist groeßer gleich jedem bisher betrachteten res-Eintrag
         *                      - es existiert ein res-Eintrag der max annimmt (und zwar gerade res[elect])
         *                      - elect liegt im bisher betrachteten Bereich
         */
        /*@ loop_invariant
          @      1 <= i && i <= (C+1) && (\forall int a; 1 <= a && a < i; res[a] <= max) && max == res[elect] && 1 <= elect && (elect < i || elect == 1);
          @      assignable elect, max;
          @      decreases (C - i + 1);
          @*/
        while (i <= C) {
            if (max < res[i]) {
                max = res[i];
                elect = i;
                //} else if(max == res[i]) {
                //    elect = 0;
            }
            i++;
        }
        return elect;
    }
}

// Count-style `\sum` sanity cases: the indicator idiom over a literal array in both
// operand orders, a zero count, and a symbolic loop invariant. The literal-bound
// cases keep the count upper bound independent of the array-length model, so they
// prove in both verification modes; the `a.length` case documents the BOUNDED
// folded-length limitation (see README).
final class CountSumExamples {

    //@ ensures \result == 2;
    static int countLiteral() {
        int[] a = {1, 2, 1};
        //@ assert (\sum int i; 0 <= i && i < 3; a[i] == 1 ? 1 : 0) == 2;
        return 2;
    }

    //@ ensures \result == 2;
    static int countLiteralSymmetric() {
        int[] a = {1, 2, 1};
        //@ assert (\sum int i; 0 <= i && i < 3; (1 == a[i]) ? 1 : 0) == 2;
        return 2;
    }

    //@ ensures \result == 0;
    static int countLiteralAbsent() {
        int[] a = {1, 2, 1};
        //@ assert (\sum int i; 0 <= i && i < 3; a[i] == 7 ? 1 : 0) == 0;
        return 0;
    }

    // the same count over the array length instead of a literal bound; proves in
    // UNBOUNDED, while BOUNDED folds `a.length` to an implicit `$len_a` that an
    // array copy does not tie to the initializer (pre-existing limitation)
    //@ ensures \result == 2;
    static int countLiteralLength() {
        int[] a = {1, 2, 1};
        //@ assert (\sum int i; 0 <= i && i < a.length; a[i] == 1 ? 1 : 0) == 2;
        return 2;
    }

    // a probe proving that the count axiom stays sound: a wrong count must be
    // falsifiable (in both modes), i.e. the model is not vacuously unsat
    //@ ensures true;
    static int countWrongCountFalsifiable() {
        int[] a = {1, 2, 1};
        //@ assert (\sum int i; 0 <= i && i < 3; a[i] == 1 ? 1 : 0) == 3;
        return 0;
    }

    // the count invariant is preserved by an element store/guard and established
    // at exit: `c` is the number of ones in the prefix `[0, i)`
    //@ requires a != null;
    //@ ensures \result == (\sum int j; 0 <= j && j < a.length; a[j] == 1 ? 1 : 0);
    static int countOnes(int[] a) {
        int c = 0;
        int i = 0;
        /*@ maintaining 0 <= i && i <= a.length;
          @ maintaining c == (\sum int j; 0 <= j && j < i; a[j] == 1 ? 1 : 0);
          @ decreasing a.length - i;
          @ assignable \strictly_nothing;
          @*/
        while (i < a.length) {
            if (a[i] == 1) {
                c++;
            }
            i++;
        }
        return c;
    }
}
