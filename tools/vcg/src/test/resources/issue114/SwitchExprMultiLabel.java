public class SwitchExprMultiLabel {
    /*@ normal_behavior
      @ ensures \result == 5;
      @*/
    int helper() {
        return 5;
    }

    /*@ normal_behavior
      @ requires x == 1 || x == 2;
      @ ensures \result == 5;
      @*/
    int f(int x) {
        return switch (x) {
            case 1, 2 -> this.helper();
            default -> 0;
        };
    }
}
