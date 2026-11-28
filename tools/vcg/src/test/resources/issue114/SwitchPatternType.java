public class SwitchPatternType {
    /*@ normal_behavior
      @ requires true;
      @ ensures \result >= 0;
      @*/
    int f(Object o) {
        int r;
        switch (o) {
            case Integer i: r = i.intValue(); break;
            default: r = 0;
        }
        return r;
    }
}
