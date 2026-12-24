public class AllowedJmlClauses {
    int x;
    int y;

    /*@ assignable_free this; @*/
    public AllowedJmlClauses() {
    }

    /*@ assignable_free this; @*/
    public void methodFree() {
    }

    /*@ requires true;
      @ determines x \by y;
      @ also normal_behavior
      @   requires true;
      @   determines x \by y;
      @*/
    public void infFlow() {
    }

    public void loop() {
        /*@ loop_invariant x >= 0;
          @ decreasing_redundantly x;
          @ loop_determines x \by y;
          @ loop_separates x \by y;
          @*/
        while (x > 0) {
            x--;
        }
    }

    public void misplaced() {
        /*@ loop_invariant x >= 0;
          @ requires true;
          @*/
        while (x > 0) {
            x--;
        }
    }
}
