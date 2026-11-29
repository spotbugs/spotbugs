package ghIssues.issue4426;

import org.jspecify.annotations.Nullable;

public class PhiWithConstantInputs {
    static int f(boolean c, @Nullable Object v) {
        Object o = v;
        while (o == null) {
            o = c ? null : "s";
        }
        return o.hashCode();
    }
}
