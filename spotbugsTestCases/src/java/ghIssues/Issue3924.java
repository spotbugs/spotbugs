package ghIssues;

public class Issue3924 {
    private String name = "name";

    void checkNonNull() {
        int count = 5;
        if (count <= 2) {
            Object o = new Object();
            if (o != null) {
                use(o);
            }
        }
    }

    void compareNonNullToNull() {
        int count = 5;
        if (count <= 2) {
            Object o = new Object();
            Object n = null;
            if (o == n) {
                use(o);
            }
        }
    }

    void compareTwoNulls() {
        int count = 5;
        if (count <= 2) {
            Object o = null;
            Object n = null;
            if (o == n) {
                use(o);
            }
        }
    }

    void checkNonNullInReachableCode(int count) {
        if (count <= 2) {
            Object o = new Object();
            if (o != null) {
                use(o);
            }
        }
    }

    void checkNonNullInsideExpression() {
        int count = 5;
        use(name, count <= 2 ? (new Object() != null ? 1 : 2) : 3);
    }

    private static void use(Object o) {
        System.out.println(o);
    }

    private static void use(Object o, int i) {
        System.out.println(o + " " + i);
    }
}
