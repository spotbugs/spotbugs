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

    public static void freshValuePlusConstant() {
        float measurement = 0;
        while (measurement < 10) {
            measurement = readMeasurement() + 0.1f;
            System.out.println(measurement);
        }
    }

    public static void resetBeforeBreak(boolean stop) {
        float counter = 0;
        while (counter < 10) {
            counter++;
            if (stop) {
                counter = 0;
                break;
            }
            System.out.println(counter);
        }
        System.out.println(counter);
    }

    public static void resetBeforeReturn(boolean stop) {
        float counter = 0;
        while (counter < 10) {
            counter++;
            if (stop) {
                counter = 0;
                System.out.println(counter);
                return;
            }
            System.out.println(counter);
        }
    }

    public static void updateBeforeBreak(boolean stop) {
        float measurement = 0;
        while (measurement < 10) {
            if (stop) {
                measurement += 1.0f;
                break;
            }
            System.out.println(measurement);
        }
        System.out.println(measurement);
    }

    public static void overwrittenAfterUpdate() {
        float measurement = 0;
        while (measurement < 10) {
            measurement += 1.0f;
            System.out.println(measurement);
            measurement = readMeasurement();
        }
    }

    public static void incrementByTwoValues(float step) {
        float counter = 0;
        while (counter < 10) {
            counter = counter + step + 0.1f;
            System.out.println(counter);
        }
    }

    public static void addFloatCounterToStep(float step) {
        float counter = 0;
        while (counter < 10) {
            counter = step + counter;
            System.out.println(counter);
        }
    }

    public static void addDoubleCounterToStep(double step) {
        double counter = 0;
        while (counter < 10) {
            counter = step + counter;
            System.out.println(counter);
        }
    }

    public static void updateBeforeConditionalAndBreak(boolean stop, boolean log) {
        float measurement = 0;
        while (measurement < 10) {
            if (stop) {
                measurement += 1.0f;
                if (log) {
                    System.out.println(measurement);
                }
                break;
            }
            System.out.println(measurement);
        }
        System.out.println(measurement);
    }

    public static void valueComputedBeforeLoop(float start) {
        float measurement = start;
        float next = measurement + 1.0f;
        while (measurement < 10) {
            measurement = next;
            System.out.println(measurement);
        }
    }

    public static void floatCounterFromParameter(float start) {
        float counter = start;
        while (counter < 10) {
            counter++;
        }
    }

    public static void doubleCounterFromParameter(double start) {
        double counter = start;
        while (counter < 10) {
            counter++;
        }
    }

    public static void measurementFromCopy(float measurement) {
        float copy = measurement;
        while (measurement < 10) {
            measurement = copy + 1.0f;
            System.out.println(measurement);
        }
    }

    public static void incrementByConditionalValue(boolean slow) {
        float counter = 0.0f;
        while (counter < 10) {
            counter += slow ? 1.0f : 2.0f;
            System.out.println(counter);
        }
    }

    private static float readMeasurement() {
        return (float) Math.random() - 0.5f;
    }
}
