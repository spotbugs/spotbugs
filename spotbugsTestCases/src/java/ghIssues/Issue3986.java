package ghIssues;

public class Issue3986 {

    Object data = new Object();

    public Object getData() {
        return data;
    }

    public void setData(Object data) {
        this.data = data;
    }

    public synchronized int getHash() {
        return data.hashCode();
    }
}