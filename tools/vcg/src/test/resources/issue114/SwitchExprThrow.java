public class SwitchExprThrow {
    /*@ normal_behavior
      @ ensures \result >= 0;
      @*/
    int f(int x) {
        return switch (x) {
            case 1 -> throw new IllegalArgumentException();
            default -> 0;
        };
    }
}
