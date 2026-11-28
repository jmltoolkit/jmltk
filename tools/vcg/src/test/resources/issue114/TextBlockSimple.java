public final class TextBlockSimple {
    /*@ ensures true; requires true; */
    public void m() {
        String textBlock = """
                line 1
                line 2
                line 3
                """;
        //@ assert textBlock.length() > 0;
    }
}
