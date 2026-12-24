package exposemutable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;

public class UnmodifiableCollection {
    private static final Collection<String> TAGS = Collections.unmodifiableCollection(new ArrayList<>());
    private static final Collection<String> MUTABLE_TAGS = new ArrayList<>();

    private final Collection<String> names;
    private final Collection<String> conditional;
    private final Collection<String> reversed;
    private final Collection<String> loaded;
    private final Collection<String> bySize;
    private Collection<String> editable;

    public UnmodifiableCollection(Collection<String> input, boolean readOnly, Path file) {
        names = Collections.unmodifiableCollection(new ArrayList<>(input));
        Collection<String> copy = new ArrayList<>(input);
        conditional = readOnly ? Collections.unmodifiableCollection(copy) : copy;
        reversed = readOnly ? copy : Collections.unmodifiableCollection(copy);
        editable = Collections.unmodifiableCollection(new ArrayList<>(input));

        Collection<String> values = new ArrayList<>();
        try {
            values = Collections.unmodifiableCollection(Files.readAllLines(file));
        } catch (IOException ignored) {
            // Keep the mutable fallback.
        }
        loaded = values;

        if (readOnly) {
            bySize = Collections.unmodifiableCollection(copy);
        } else {
            bySize = switch (input.size()) {
            case 0 -> new ArrayList<>();
            default -> new LinkedHashSet<>(input);
            };
        }
    }

    public static Collection<String> getTags() {
        return TAGS;
    }

    public static Collection<String> getMutableTags() {
        return MUTABLE_TAGS;
    }

    public Collection<String> getNames() {
        return names;
    }

    public Collection<String> getConditional() {
        return conditional;
    }

    public Collection<String> getReversed() {
        return reversed;
    }

    public Collection<String> getBySize() {
        return bySize;
    }

    public Collection<String> getLoaded() {
        return loaded;
    }

    public Collection<String> getEditable() {
        return editable;
    }

    public class CollectionEditor {
        public void startEditing() {
            editable = new ArrayList<>(editable);
        }
    }

    public static class MixedAssignments {
        private final Collection<String> names;
        private final Collection<String> wrapped;

        public MixedAssignments(Collection<String> input, String mode) {
            names = switch (mode) {
            case "unique" -> new LinkedHashSet<>(input);
            default -> new ArrayList<>(input);
            };
            wrapped = Collections.unmodifiableCollection(new LinkedHashSet<>(input));
        }

        // A later read-only assignment must not hide the mutable one above.
        public MixedAssignments(Collection<String> input) {
            names = Collections.unmodifiableCollection(new ArrayList<>(input));
            wrapped = Collections.unmodifiableCollection(new ArrayList<>(input));
        }

        public Collection<String> getNames() {
            return names;
        }

        public Collection<String> getWrapped() {
            return wrapped;
        }
    }
}
