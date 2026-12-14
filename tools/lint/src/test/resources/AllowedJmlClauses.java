public class AllowedJmlClauses {
    /*@ assignable_free this; @*/
    public AllowedJmlClauses() {
    }

    /*@ requires true;
      @ {|
      @   assignable_free this;
      @ |}
      @*/
    public void nested() {
    }
}
