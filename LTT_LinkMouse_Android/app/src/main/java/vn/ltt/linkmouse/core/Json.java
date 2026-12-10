package vn.ltt.linkmouse.core;

import java.nio.charset.Charset;

/** Bộ mã hóa/giải mã JSON phẳng tương thích DataContractJsonSerializer của bản Windows. */
public final class Json {
    private static final Charset UTF8 = Charset.forName("UTF-8");

    private Json() { }

    public static byte[] encode(Msg m) {
        StringBuilder sb = new StringBuilder(160);
        sb.append('{');
        str(sb, "Type", m.type); sb.append(',');
        str(sb, "Machine", m.machine); sb.append(',');
        str(sb, "Ip", m.ip); sb.append(',');
        str(sb, "Text", m.text); sb.append(',');
        num(sb, "X", m.x); sb.append(',');
        num(sb, "Y", m.y); sb.append(',');
        num(sb, "Code", m.code); sb.append(',');
        num(sb, "Width", m.width); sb.append(',');
        num(sb, "Height", m.height); sb.append(',');
        sb.append("\"Down\":").append(m.down ? "true" : "false").append(',');
        sb.append("\"Stamp\":").append(m.stamp).append(',');
        num(sb, "MonitorCount", m.monitorCount); sb.append(',');
        str(sb, "Auth", m.auth);
        sb.append('}');
        return sb.toString().getBytes(UTF8);
    }

    private static void num(StringBuilder sb, String k, int v) { sb.append('"').append(k).append("\":").append(v); }

    private static void str(StringBuilder sb, String k, String v) {
        sb.append('"').append(k).append("\":");
        if (v == null) { sb.append("null"); return; }
        sb.append('"');
        for (int i = 0; i < v.length(); i++) {
            char c = v.charAt(i);
            switch (c) {
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                default:
                    if (c < 0x20) sb.append(String.format("\\u%04x", (int) c)); else sb.append(c);
            }
        }
        sb.append('"');
    }

    public static Msg decode(byte[] data, int offset, int length) {
        return new Parser(new String(data, offset, length, UTF8)).parse();
    }

    private static final class Parser {
        private final String s;
        private int i;

        Parser(String s) { this.s = s; }

        Msg parse() {
            Msg m = new Msg();
            skip();
            expect('{');
            skip();
            if (peek() == '}') { i++; return m; }
            while (true) {
                skip();
                String key = readString();
                skip();
                expect(':');
                skip();
                char c = peek();
                if (c == '"') assign(m, key, readString(), 0, false, true);
                else if (c == 't' || c == 'f' || c == 'n') {
                    if (s.startsWith("true", i)) { i += 4; assign(m, key, null, 1, true, false); }
                    else if (s.startsWith("false", i)) { i += 5; assign(m, key, null, 0, false, false); }
                    else if (s.startsWith("null", i)) { i += 4; assign(m, key, null, 0, false, true); }
                    else throw new IllegalArgumentException("JSON không hợp lệ");
                } else {
                    int start = i;
                    while (i < s.length() && "+-0123456789.eE".indexOf(s.charAt(i)) >= 0) i++;
                    String n = s.substring(start, i);
                    long v;
                    try { v = Long.parseLong(n); } catch (NumberFormatException ex) { v = (long) Double.parseDouble(n); }
                    assign(m, key, null, v, false, false);
                }
                skip();
                char d = peek();
                i++;
                if (d == '}') break;
                if (d != ',') throw new IllegalArgumentException("JSON không hợp lệ");
            }
            return m;
        }

        private void assign(Msg m, String key, String sv, long nv, boolean bv, boolean isString) {
            switch (key) {
                case "Type": m.type = sv; break;
                case "Machine": m.machine = sv; break;
                case "Ip": m.ip = sv; break;
                case "Text": m.text = sv; break;
                case "Auth": m.auth = sv; break;
                case "X": m.x = (int) nv; break;
                case "Y": m.y = (int) nv; break;
                case "Code": m.code = (int) nv; break;
                case "Width": m.width = (int) nv; break;
                case "Height": m.height = (int) nv; break;
                case "MonitorCount": m.monitorCount = (int) nv; break;
                case "Stamp": m.stamp = nv; break;
                case "Down": m.down = bv; break;
                default: break;
            }
        }

        private char peek() { if (i >= s.length()) throw new IllegalArgumentException("JSON bị cắt"); return s.charAt(i); }
        private void expect(char c) { if (peek() != c) throw new IllegalArgumentException("JSON không hợp lệ"); i++; }
        private void skip() { while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++; }

        private String readString() {
            expect('"');
            StringBuilder sb = new StringBuilder();
            while (true) {
                char c = peek(); i++;
                if (c == '"') break;
                if (c != '\\') { sb.append(c); continue; }
                char e = peek(); i++;
                switch (e) {
                    case 'n': sb.append('\n'); break;
                    case 'r': sb.append('\r'); break;
                    case 't': sb.append('\t'); break;
                    case 'b': sb.append('\b'); break;
                    case 'f': sb.append('\f'); break;
                    case 'u': sb.append((char) Integer.parseInt(s.substring(i, i + 4), 16)); i += 4; break;
                    default: sb.append(e);
                }
            }
            return sb.toString();
        }
    }
}
