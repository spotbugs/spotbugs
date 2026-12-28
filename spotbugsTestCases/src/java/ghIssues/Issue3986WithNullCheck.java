package ghIssues;

public class Issue3986WithNullCheck {

    Object data = new Object();

    public Object getData() {
        return data;
    }

    public void setData(Object data) {
        this.data = data;
    }

    public synchronized int getHash() {
        if (data != null) {
            return data.hashCode();
        }
        return 0;
    }
}