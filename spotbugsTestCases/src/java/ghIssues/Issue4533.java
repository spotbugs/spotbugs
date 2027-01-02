package ghIssues;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;

/**
 * <a href="https://github.com/spotbugs/spotbugs/issues/4533">#4533</a>.
 *
 * <p>{@code EI_EXPOSE_REP} must not be reported for a getter returning a field initialized
 * with {@code Collections.unmodifiableCollection(...)}, just as it is not reported for
 * {@code unmodifiableList(...)}. A plain mutable collection must still be reported.
 */
public class Issue4533 {
    private final Collection<String> names;
    private final Collection<String> mutableNames = new ArrayList<>();

    public Issue4533(Collection<String> input) {
        names = Collections.unmodifiableCollection(new ArrayList<>(input));
    }

    public Collection<String> getNames() {
        return names;
    }

    public Collection<String> getMutableNames() {
        return mutableNames;
    }
}
