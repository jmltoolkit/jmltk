public class InstanceOfPatternFull {
    /*@ normal_behavior
      @ requires obj != null;
      @ ensures true;
      @*/
    public static boolean testForNull(Object obj) {
        if (obj instanceof Object o) {
            //@ assert o != null;
            return true;
        }
        return false;
    }

    /*@ normal_behavior
      @ requires obj != null;
      @ ensures \result;
      @*/
    public static boolean isString(Object obj) {
        return getString(obj) instanceof String id && id.length() >= 0;
    }

    /*@ normal_behavior
      @ requires true;
      @ ensures true;
      @*/
    public static int checkNotString(Object obj) {
        if (!(obj instanceof String s)) {
            return 0;
        } else {
            //@ assert s != null;
            return s.length();
        }
    }

    /*@ normal_behavior
      @ requires true;
      @ ensures true;
      @*/
    public static int processNumber(Object obj) {
        if (obj instanceof Integer i) {
            return i.intValue();
        } else if (obj instanceof Double d) {
            //@ assert d != null;
            return 1;
        }
        return -1;
    }

    /*@ normal_behavior
      @ requires true;
      @ ensures true;
      @*/
    public static int whilePattern(Object obj) {
        int n = 0;
        /*@ loop_invariant n >= 0; @*/
        while (obj instanceof String s) {
            n += s.length();
            obj = null;
        }
        return n;
    }

    /*@ normal_behavior
      @ requires true;
      @ ensures true;
      @*/
    public static int afterLoopPattern() {
        Object obj = new String("x");
        /*@ loop_invariant true; @*/
        while (!(obj instanceof String s)) {
            obj = null;
        }
        return s.length();
    }

    private static Object getString(Object obj) {
        return "ha";
    }
}
