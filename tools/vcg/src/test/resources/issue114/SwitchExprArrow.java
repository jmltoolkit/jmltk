public class SwitchExprArrow {
    /*@ normal_behavior
      @ requires true;
      @ ensures \result >= 0;
      @*/
    int f(int x) {
        return switch (x) {
            case 1 -> 10;
            default -> 0;
        };
    }
}
