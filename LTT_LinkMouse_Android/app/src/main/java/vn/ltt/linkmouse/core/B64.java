package vn.ltt.linkmouse.core;

/** Base64 chuẩn (có đệm =) viết tay để chạy được trên mọi phiên bản Android và trong bài thử JVM. */
public final class B64 {
    private static final char[] ENC = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/".toCharArray();
    private static final int[] DEC = new int[128];
    static { java.util.Arrays.fill(DEC, -1); for (int i = 0; i < ENC.length; i++) DEC[ENC[i]] = i; }

    private B64() { }

    public static String encode(byte[] b, int off, int len) {
        StringBuilder sb = new StringBuilder((len + 2) / 3 * 4);
        int i = off, end = off + len;
        while (i + 2 < end) {
            int v = (b[i] & 0xFF) << 16 | (b[i + 1] & 0xFF) << 8 | (b[i + 2] & 0xFF);
            sb.append(ENC[v >> 18 & 63]).append(ENC[v >> 12 & 63]).append(ENC[v >> 6 & 63]).append(ENC[v & 63]);
            i += 3;
        }
        int rest = end - i;
        if (rest == 1) {
            int v = (b[i] & 0xFF) << 16;
            sb.append(ENC[v >> 18 & 63]).append(ENC[v >> 12 & 63]).append("==");
        } else if (rest == 2) {
            int v = (b[i] & 0xFF) << 16 | (b[i + 1] & 0xFF) << 8;
            sb.append(ENC[v >> 18 & 63]).append(ENC[v >> 12 & 63]).append(ENC[v >> 6 & 63]).append('=');
        }
        return sb.toString();
    }

    /** Bỏ qua khoảng trắng; ném IllegalArgumentException nếu có ký tự lạ. */
    public static byte[] decode(String s) {
        int n = s.length();
        byte[] out = new byte[n / 4 * 3 + 3];
        int o = 0, acc = 0, bits = 0;
        for (int i = 0; i < n; i++) {
            char c = s.charAt(i);
            if (c == '=' || c == '\r' || c == '\n' || c == ' ') continue;
            if (c >= 128 || DEC[c] < 0) throw new IllegalArgumentException("Base64 không hợp lệ.");
            acc = acc << 6 | DEC[c]; bits += 6;
            if (bits >= 8) { bits -= 8; out[o++] = (byte) (acc >> bits & 0xFF); }
        }
        return java.util.Arrays.copyOf(out, o);
    }
}
