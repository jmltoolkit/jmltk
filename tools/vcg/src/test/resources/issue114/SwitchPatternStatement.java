public class SwitchPatternStatement {
    /*@ normal_behavior
      @ requires true;
      @ ensures \result >= 0;
      @*/
    int f(Object o) {
        int r;
        switch (o) {
            case String s: r = 1; break;
            default: r = 0;
        }
        return r;
    }
}
