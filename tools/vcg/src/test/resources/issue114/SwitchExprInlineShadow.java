public class SwitchExprInlineShadow {
    static final int FIELD = 7;

    /*@ normal_behavior
      @ ensures \result == 7;
      @*/
    int readField() {
        return FIELD;
    }

    /*@ normal_behavior
      @ requires o instanceof String;
      @ ensures \result == 7;
      @*/
    int f(Object o) {
        return switch (o) {
            case String FIELD -> this.readField();
            default -> 0;
        };
    }
}
