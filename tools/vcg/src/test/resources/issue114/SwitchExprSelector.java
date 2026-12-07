public class SwitchExprSelector {
    /*@ normal_behavior
      @ ensures \result != null;
      @*/
    String selector() {
        return "x";
    }

    /*@ normal_behavior
      @ ensures \result == 0 || \result == 1;
      @*/
    int f() {
        return switch (selector()) {
            case String s -> 1;
            default -> 0;
        };
    }
}
