package ghIssues;

public class Issue4271 {

    static final class Box {
        boolean reachable;
    }

    public void freshBoxFieldAssignedFalse() {
        Box box = new Box();
        box.reachable = false;
        if (box.reachable) {
            Object object = null;
            object.toString();
        }
    }
}