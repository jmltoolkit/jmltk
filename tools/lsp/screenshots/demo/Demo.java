public class Demo {
    //@ public model int size;
    private int[] elements;
    private int top;

    /*@ requires capacity > 0;
      @ ensures size == 0;
      @ ensures elements.length == capacity;
      @ assignable elements, top;
      @*/
    public Demo(int capacity) {
        elements = new int[capacity];
        top = 0;
    }

    /*@ requires !isFull();
      @ ensures size == \old(size) + 1;
      @ ensures elements[\old(size)] == value;
      @ assignable elements, top;
      @*/
    public void push(int value) {
        elements[top] = value;
        top++;
    }

    /*@ requires !isEmpty();
      @ ensures \result == elements[\old(size) - 1];
      @ ensures size == \old(size) - 1;
      @ assignable top;
      @*/
    public /*@ pure @*/ int pop() {
        top--;
        return elements[top];
    }

    //@ ensures \result == (top == elements.length);
    public /*@ pure @*/ boolean isFull() {
        return top == elements.length;
    }

    //@ ensures \result == (top == 0);
    public /*@ pure @*/ boolean isEmpty() {
        return top == 0;
    }

    /*@ ensures \result > 0; @*/
    public void broken() {
    }
}
