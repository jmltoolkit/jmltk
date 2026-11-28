public class RecordPatternFull {
    record Point(int x, int y) { }
    record Box(Object value) { }

    /*@ normal_behavior
      @ requires true;
      @ ensures true;
      @*/
    public static int conditional(Object o) {
        if (o instanceof Box(String value)) {
            return 1;
        }
        return 0;
    }

    /*@ normal_behavior
      @ requires true;
      @ ensures true;
      @*/
    public static int compound(Object o) {
        boolean positive;
        positive = o instanceof Point(int x, int y) && x > 0 && y > 0;
        return positive ? 1 : 0;
    }

    /*@ normal_behavior
      @ requires true;
      @ ensures \result == true;
      @*/
    public static boolean nullMatchingComponent() {
        return (new Box(null)) instanceof Box(Object value);
    }

    /*@ normal_behavior
      @ requires true;
      @ ensures \result == true;
      @*/
    public static boolean nullMatchingVar() {
        return (new Box(null)) instanceof Box(var value);
    }
}
