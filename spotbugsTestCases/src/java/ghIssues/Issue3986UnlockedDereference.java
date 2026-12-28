package ghIssues;

public class Issue3986UnlockedDereference {

    private Object data = new Object();

    public synchronized Object getData() {
        return data;
    }

    public synchronized void setData(Object data) {
        this.data = data;
    }

    public void clearData() {
        this.data = null;
    }

    public int getHash() {
        return data.hashCode();
    }
}