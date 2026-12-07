public class SwitchExprYield {
    /*@ normal_behavior
      @ ensures \result >= 0;
      @*/
    int f(int x) {
        return switch (x) {
            case 1 -> {
                yield 10;
            }
            default -> 0;
        };
    }
}
