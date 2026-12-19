package ghIssues;

public class Issue2241 {
    public static void decrementFloat() {
        float counter = 10.1f;
        while (counter > 0) {
            System.out.println(counter);
            counter--;
        }
    }

    public static void incrementBeforePrint() {
        float counter = 0.1f;
        while (counter < 10) {
            counter++;
            System.out.println(counter);
        }
    }

    public static void decrementDoubleBeforePrint() {
        double counter = 10.1;
        while (counter > 0) {
            counter--;
            System.out.println(counter);
        }
    }

    public static void incrementInHigherLocalSlot(int first, int second, int third, int fourth) {
        float counter = 0.1f;
        while (counter < 10) {
            counter++;
            System.out.println(counter);
        }
    }

    public static void unrelatedFloatUpdate(float measurement) {
        float total = 0;
        while (measurement > 0) {
            measurement = readMeasurement();
            total += 1.0f;
        }
        System.out.println(total);
    }

    private static float readMeasurement() {
        return (float) Math.random() - 0.5f;
    }
}
