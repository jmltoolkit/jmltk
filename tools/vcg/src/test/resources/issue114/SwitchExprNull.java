public class SwitchExprNull {
    /*@ normal_behavior
      @ requires s == null;
      @ ensures \result == -1;
      @*/
    int f(String s) {
        return switch (s) {
            case null -> -1;
            default -> 0;
        };
    }

    /*@ normal_behavior
      @ ensures \result == -1;
      @*/
    int g(String s) {
        return switch (s) {
            case null, default -> -1;
        };
    }
}
