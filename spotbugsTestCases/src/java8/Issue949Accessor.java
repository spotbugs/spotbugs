import java.util.List;
import java.util.function.Supplier;

/**
 * Issue 949 compiled for Java 8: the inner class writes the private field of the outer class through a synthetic
 * access$NNN accessor, which writes a raw parameter. The field is therefore not stable and the warning is kept.
 */
public class Issue949Accessor {
    private List<String> list;

    void log(Supplier<Object> s) {
        System.out.println(s.get());
    }

    protected void set(List<String> l) {
        this.list = l;
        log(() -> this.list.size());
    }

    class Clearer {
        void clear() {
            list = null;
        }
    }
}
