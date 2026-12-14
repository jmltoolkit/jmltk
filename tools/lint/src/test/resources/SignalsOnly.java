public class SignalsOnly {
    //@ signals_only IllegalArgumentException;
    public void single() {
    }

    //@ signals_only IllegalArgumentException;
    //@ signals_only IllegalStateException;
    public void two() {
    }

    //@ signals_only IllegalArgumentException;
    //@ signals_only IllegalStateException;
    //@ signals_only RuntimeException;
    public void three() {
    }
}
