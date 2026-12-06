public class SwitchExprPattern {
    static final class Other { }

    /*@ normal_behavior
      @ ensures \result >= 0;
      @*/
    int typePattern(Object o) {
        return switch (o) {
            case String s -> 1;
            case Other other -> 2;
            default -> 0;
        };
    }

    /*@ normal_behavior
      @ requires o instanceof String;
      @ ensures \result == 2;
      @*/
    int guard(Object o) {
        return switch (o) {
            case String s when s == null -> 1;
            case String s -> 2;
            default -> 0;
        };
    }
}
