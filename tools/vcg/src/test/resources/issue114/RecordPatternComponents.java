public class RecordPatternComponents {
    record Box(String value) { }
    record Inner(String value) { }
    record Outer(Inner inner) { }

    /*@ normal_behavior
      @ requires box != null && box.value == null;
      @ ensures \result == 2;
      @*/
    int nullComponent(Box box) {
        return switch (box) {
            case Box(String s) -> 1;   // must not match: value is null
            default -> 2;
        };
    }

    /*@ normal_behavior
      @ requires box != null && box.value != null;
      @ ensures \result >= 0;
      @*/
    int nonNullComponent(Box box) {
        return switch (box) {
            case Box(String s) -> s.length();
            default -> 0;
        };
    }

    /*@ normal_behavior
      @ requires outer != null && outer.inner != null && outer.inner.value == null;
      @ ensures \result == 2;
      @*/
    int nestedNullComponent(Outer outer) {
        return switch (outer) {
            case Outer(Inner(String s)) -> 1;   // must not match: inner.value is null
            default -> 2;
        };
    }

    /*@ normal_behavior
      @ requires outer != null && outer.inner == null;
      @ ensures \result == 2;
      @*/
    int nestedNullInner(Outer outer) {
        return switch (outer) {
            case Outer(Inner(String s)) -> 1;   // must not match: inner is null
            default -> 2;
        };
    }

    /*@ normal_behavior
      @ requires box != null && box.value == null;
      @ ensures \result == 2;
      @*/
    int statementNullComponent(Box box) {
        if (box instanceof Box(String s)) {
            return 1;   // must not be reached: value is null
        }
        return 2;
    }
}
