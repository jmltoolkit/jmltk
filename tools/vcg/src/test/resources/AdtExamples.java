class AdtExamples {
    /*@ \datatype List {
      @   nil();
      @   cons(int head, List tail);
      @
      @   int length(List xs) =
      @     \match xs {
      @       case nil()      => 0;
      @       case cons(h, t) => 1 + length(t);
      @     };
      @
      @   List append(List xs, List ys);
      @   append(nil(), ys)      = ys;
      @   append(cons(h, t), ys) = cons(h, append(t, ys));
      @ };
      @*/
    //@ requires true;
    //@ ensures length(append(xs, nil())) == length(xs);
    public void adtLengthAppend(List xs) {}
}
