package ghIssues;

import java.util.Collections;
import java.util.List;

public class Issue4437 {
    private int[] data = new int[4];
    private int[] stored;
    private List<int[]> others;
    private static int[] staticData = new int[4];

    public int[] getData() {
        return Collections.singletonList(data).get(0); // EI_EXPOSE_REP
    }

    public int[] getDataListOf() {
        return List.of(data).get(0); // EI_EXPOSE_REP
    }

    public static int[] getStaticData() {
        return Collections.singletonList(staticData).get(0); // MS_EXPOSE_REP
    }

    public void setData(int[] a) {
        this.stored = Collections.singletonList(a).get(0); // EI_EXPOSE_REP2
    }

    public void setDataListOf(int[] a) {
        this.stored = List.of(a).get(0); // EI_EXPOSE_REP2
    }

    public static void setStaticData(int[] a) {
        staticData = Collections.singletonList(a).get(0); // EI_EXPOSE_STATIC_REP2
    }

    public int[] getCopy() {
        return Collections.singletonList(data.clone()).get(0);
    }

    public void setCopy(int[] a) {
        this.stored = Collections.singletonList(a.clone()).get(0);
    }

    public int[] getFromOtherList() {
        int length = Collections.singletonList(data).get(0).length;
        return length > 0 ? others.get(0) : null;
    }

    public int[] getNewArray() {
        int size = Collections.singletonList(data).size();
        return Collections.singletonList(new int[size]).get(0);
    }

    public void setNewArray(int[] a) {
        int size = Collections.singletonList(a).size();
        this.stored = Collections.singletonList(new int[size]).get(0);
    }

    public void setOthers(List<int[]> list) {
        this.others = Collections.unmodifiableList(list);
    }

    public int storedLength() {
        return stored == null ? 0 : stored.length;
    }
}
