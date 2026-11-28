public class SwitchPatternGuard {
    /*@ normal_behavior
      @ requires true;
      @ ensures \result >= 0;
      @*/
    int f(Object o) {
        int r;
        switch (o) {
            case Integer i when i.intValue() > 0: r = 1; break;
            default: r = 0;
        }
        return r;
    }
}
