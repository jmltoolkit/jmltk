public class InstanceOfPattern {
    /*@ normal_behavior
      @ requires obj != null;
      @ ensures \result >= -1;
      @*/
    public static int getStringLength(Object obj) {
        if (obj instanceof String s) {
            //@ assert s != null;
            return s.length();
        }
        return -1;
    }
}
