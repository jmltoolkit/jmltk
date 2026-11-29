public class KeyScopes {
    public int ccatchReturnParameter() {
        exec {
            return -1;
        }
        ccatch(\Return int val) {
            return val + 1;
        }
        return 42;
    }

    public int ccatchExceptionParameter() {
        exec {
            throw new RuntimeException();
        }
        ccatch(Throwable t) {
            return t.hashCode();
        }
        return 42;
    }
}
