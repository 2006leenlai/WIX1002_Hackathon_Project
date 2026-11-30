package campusevent;

/**
 * Small hand-written JSON string builder (no external libraries allowed in FOP).
 * Escapes quotes, backslashes, newlines and control characters.
 */
public class Json {
    public static String esc(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"':  sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n");  break;
                case '\r': sb.append("\\r");  break;
                case '\t': sb.append("\\t");  break;
                default:
                    if (c < 0x20) sb.append(' ');
                    else sb.append(c);
            }
        }
        return sb.toString();
    }

    public static String str(String s) { return "\"" + esc(s) + "\""; }
    public static String num(long n)   { return String.valueOf(n); }
    public static String bool(boolean b) { return b ? "true" : "false"; }
}
