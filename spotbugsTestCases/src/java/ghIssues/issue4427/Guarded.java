package ghIssues.issue4427;

public class Guarded {
    static int sink = 0;

    public static void main(String[] args) {
        StringBuilder b0 = new StringBuilder();
        if (args.length == 0) {
            b0 = null;
        }
        for (int t = 0; t < 4; t++) {
            StringBuilder b1 = b0; // a copy of b0 inside the loop body
        }
        if (b0 != null) {
            b0.append(sink); // safe: guarded by the null check
        }
        System.out.println(sink);
    }

    static int reassigned(String[] args) {
        Object o0 = new Object();
        if (args.length == 0) {
            o0 = null;
        }
        for (int t = 0; t < 4; t++) {
            Object o1 = o0; // a copy of o0 inside the loop body
        }
        o0 = "s";
        return o0.hashCode(); // safe: o0 is reassigned after the loop
    }
}
