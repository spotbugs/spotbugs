package ghIssues.issue4427;

public class Seed {
    static int sink = 0;

    public static void main(String[] args) {
        StringBuilder b0 = new StringBuilder();
        if (args.length == 0) {
            b0 = null;
        }
        for (int t = 0; t < 4; t++) {
            sink += t;
        }
        b0.append(sink); // NP_NULL_ON_SOME_PATH
        System.out.println(sink);
    }
}
