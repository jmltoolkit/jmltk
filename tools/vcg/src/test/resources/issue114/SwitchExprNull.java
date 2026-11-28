public class SwitchExprNull {
    /*@ normal_behavior
      @ requires true;
      @ ensures \result == -1 || \result == 0;
      @*/
    int f(String s) {
        return switch (s) {
            case null -> -1;
            default -> 0;
        };
    }
}
