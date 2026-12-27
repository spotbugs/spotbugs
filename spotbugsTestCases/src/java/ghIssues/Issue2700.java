package ghIssues;

public class Issue2700 {
    protected final Object created = new Object();
    protected final Object fromFactory = create();
    protected final Object alwaysNull = null;
    protected final String argument;

    protected Issue2700(String argument) {
        this.argument = argument;
    }

    private static Object create() {
        return new Object();
    }

    public static class Child extends Issue2700 {
        public Child() {
            super(null);
        }

        public int readInitialized() {
            return created.hashCode() + fromFactory.hashCode();
        }

        public int readNull() {
            return alwaysNull.hashCode();
        }

        public int readArgument() {
            return argument.length();
        }
    }
}
