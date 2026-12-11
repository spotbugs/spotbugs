package ghIssues.issue4212;

/**
 * Double-checked locking on a non-volatile field where the re-read inside the
 * synchronized block is routed through an identity call instead of a plain
 * assignment. The locking idiom and the unsafe publication are unchanged, so
 * both methods must trigger DC_DOUBLECHECK.
 *
 * Companion to <a href="https://github.com/spotbugs/spotbugs/issues/4212">#4212</a>.
 */
public class DoubleCheckThroughIdentityCall {

    private Object direct;

    private Object wrapped;

    private Object twiceWrapped;

    public Object getDirect() {
        Object z = direct;
        if (z == null) {
            synchronized (this) {
                z = direct;
                if (z == null) {
                    direct = z = new Object();
                }
            }
        }
        return z;
    }

    public Object getWrapped() {
        Object z = wrapped;
        if (z == null) {
            synchronized (this) {
                z = java.util.Collections.singletonList(wrapped).get(0);
                if (z == null) {
                    wrapped = z = new Object();
                }
            }
        }
        return z;
    }

    public Object getTwiceWrapped() {
        Object z = twiceWrapped;
        if (z == null) {
            synchronized (this) {
                z = java.util.Collections.singletonList(java.util.Collections.singletonList(twiceWrapped).get(0)).get(0);
                if (z == null) {
                    twiceWrapped = z = new Object();
                }
            }
        }
        return z;
    }
}
