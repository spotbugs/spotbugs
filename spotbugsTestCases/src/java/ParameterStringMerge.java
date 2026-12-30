public class ParameterStringMerge {

    public boolean control(String s) {
        return s == "x";
    }

    public boolean defaultLiteral(String s) {
        if (s == null) {
            s = "";
        }
        return s == "x";
    }

    public boolean assignNull(String s, boolean b) {
        if (b) {
            s = null;
        }
        return s == "x";
    }

    public boolean trimmed(String s, boolean b) {
        if (b) {
            s = s.trim();
        }
        return s == "x";
    }

    public boolean ternary(String s, String t, boolean b) {
        String u = b ? s : "y";
        return u == t;
    }
}