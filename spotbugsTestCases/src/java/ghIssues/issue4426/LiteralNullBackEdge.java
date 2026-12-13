package ghIssues.issue4426;

import org.jspecify.annotations.Nullable;

public class LiteralNullBackEdge {
    public static int dereferenceAfterLoop(@Nullable Object value) {
        while (value == null) {
            value = null;
        }
        return value.hashCode();
    }
}
