public class RecordPatternExample {
    record Point(int x, int y) { }
    record Line(Point start, int length) { }
    record Box(Object value) { }

    /*@ normal_behavior
      @ requires true;
      @ ensures \result >= 0;
      @*/
    public static int sum(Object o) {
        if (o instanceof Point(int x, int y)) {
            if (x >= 0 && y >= 0) {
                return x + y;
            }
        }
        return 0;
    }

    /*@ normal_behavior
      @ requires true;
      @ ensures \result >= 0;
      @*/
    public static int nested(Object o) {
        if (o instanceof Line(Point(int x, int y), int length)) {
            if (x >= 0 && y >= 0 && length >= 0) {
                return x + y + length;
            }
        }
        return 0;
    }
}
