package exposemutable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * <code>Stream.toList()</code> and <code>Map.ofEntries()</code> return unmodifiable collections.
 */
public class UnmodifiableFactories {
    private static final Map<String, Integer> STATIC_MAP = Map.ofEntries(Map.entry("a", 1), Map.entry("b", 2));

    private final List<String> streamList;
    private final List<String> streamListOrEmpty;
    private final Map<String, Integer> entries;

    private final List<String> collectedList;
    private final List<String> copiedList;
    private final List<String> streamListOrArrayList;

    public UnmodifiableFactories(List<String> list, Map.Entry<String, Integer> entry) {
        this.streamList = list.stream().map(String::trim).toList();
        this.streamListOrEmpty = list.isEmpty() ? List.of() : list.stream().toList();
        this.entries = Map.ofEntries(entry);

        this.collectedList = list.stream().collect(Collectors.toList());
        this.copiedList = new ArrayList<>(list.stream().toList());
        this.streamListOrArrayList = list.isEmpty() ? new ArrayList<>() : list.stream().toList();
    }

    public static Map<String, Integer> getStaticMap() {
        return STATIC_MAP;
    }

    public List<String> getStreamList() {
        return streamList;
    }

    public List<String> getStreamListOrEmpty() {
        return streamListOrEmpty;
    }

    public Map<String, Integer> getEntries() {
        return entries;
    }

    public List<String> getCollectedList() {
        return collectedList;
    }

    public List<String> getCopiedList() {
        return copiedList;
    }

    public List<String> getStreamListOrArrayList() {
        return streamListOrArrayList;
    }
}
