package ghIssues.issue4426;

public class ArrayLengthLoop {
    static final class Node { int v; Node(int v) { this.v = v; } }
    static int sink;

    public static void main(String[] args) {
        Node n0 = new Node(1);
        for (int t = 0; t < args.length; t++) {
            n0 = null;
        }
        sink += n0.v;
    }
}
