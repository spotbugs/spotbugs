package ghIssues.issue4426;

import java.util.concurrent.ThreadLocalRandom;

public class StaticConditionLoop {
    private static final class Node {
        int v = 1;
    }

    private static boolean cond() {
        return ThreadLocalRandom.current().nextBoolean();
    }

    int f() {
        Node n0 = new Node();
        while (cond()) {
            n0 = null;
        }
        return n0.v;
    }
}
