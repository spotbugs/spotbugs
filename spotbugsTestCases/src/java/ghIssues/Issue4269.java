package ghIssues;

public class Issue4269 {
    void contradictoryInstanceof(Object value) {
        if (value instanceof String && !(value instanceof Object)) {
            Object object = null;
            object.toString();
        }
    }

    void contradictoryInstanceofAfterNarrowing(String value) {
        if (value instanceof String && !(value instanceof CharSequence)) {
            Object object = null;
            object.toString();
        }
    }
}