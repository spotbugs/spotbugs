package ghIssues;

public class Issue3668 {
    private volatile String field = Issue3668.class.getCanonicalName();
    private boolean ready;

    public void guardedNotify(String value) {
        synchronized (field) {
            if (value != null) {
                field.notify();
            }
        }
    }

    public void guardedNotifyAll(String value) {
        synchronized (field) {
            if (value == null) {
                field.notifyAll();
            }
        }
    }

    public void guardedUpdate(String value) {
        synchronized (field) {
            if (value != null) {
                ready = true;
                field.notifyAll();
            }
        }
    }
}
