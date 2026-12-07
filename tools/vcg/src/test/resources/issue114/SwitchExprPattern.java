public class SwitchExprPattern {
    static final class Other { }

    static final class Cell {
        int value;
    }

    /*@ normal_behavior
      @ requires o instanceof String;
      @ ensures \result == 1;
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

    /*@ normal_behavior
      @ requires o instanceof String;
      @ ensures \result == 1;
      @*/
    int guardTrue(Object o) {
        return switch (o) {
            case String s when true -> 1;
            default -> 0;
        };
    }

    /*@ normal_behavior
      @ requires o instanceof String;
      @ ensures \result == 1;
      @*/
    int guardSelf(Object o) {
        return switch (o) {
            case String s when s == s -> 1;
            default -> 0;
        };
    }

    /*@ normal_behavior
      @ requires o instanceof String;
      @ ensures \result == 1;
      @*/
    int guardNonNull(Object o) {
        return switch (o) {
            case String s when s != null -> 1;
            default -> 0;
        };
    }

    /*@ normal_behavior
      @ requires o instanceof Cell;
      @ ensures \result == ((Cell) o).value;
      @*/
    int fieldRead(Object o) {
        return switch (o) {
            case Cell b -> b.value;
            default -> -1;
        };
    }

    /*@ normal_behavior
      @ requires o instanceof String;
      @ ensures \result >= 0;
      @*/
    int bindingCall(Object o) {
        return switch (o) {
            case String s -> s.length();
            default -> 0;
        };
    }

    /*@ normal_behavior
      @ ensures \result >= 0;
      @*/
    int noPrecondition(Object o) {
        return switch (o) {
            case String s -> s.length();
            default -> 0;
        };
    }

    record Text(String value) { }

    /*@ normal_behavior
      @ requires o instanceof Text;
      @ ensures \result >= 0;
      @*/
    int recordReference(Object o) {
        return switch (o) {
            case Text(String v) -> v.length();
            default -> 0;
        };
    }

    /*@ normal_behavior
      @ ensures \result == 5;
      @*/
    int helper() {
        return 5;
    }

    /*@ normal_behavior
      @ requires o instanceof String;
      @ ensures \result == 5;
      @*/
    int scopedHelper(Object o) {
        return switch (o) {
            case String s -> this.helper();
            default -> 0;
        };
    }
}
