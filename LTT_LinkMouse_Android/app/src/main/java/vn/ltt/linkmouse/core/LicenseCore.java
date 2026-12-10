package vn.ltt.linkmouse.core;

import java.math.BigInteger;
import java.nio.charset.Charset;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.Signature;
import java.security.spec.RSAPublicKeySpec;
import java.util.List;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Bản quyền cho ứng dụng Android, dùng chung định dạng key RSA-2048 với bản máy tính.
 * Dùng thử 7 ngày, key được ký số và kiểm tra ngay trên máy.
 */
public final class LicenseCore {
    public static final int TRIAL_DAYS = 7;
    private static final long TOLERANCE_MS = 10L * 60 * 1000;
    private static final String MODULUS = "n/Fx7Gw8rz3hMXGxD44XkRCZvteJtzxFeClkJqaiDxRAoLQu8tQ/sGsBqzxipOWctwP/ODXysnV9aKa1R4vagwWj3fAtFXWqEi0je94IvM/5A3L1QKFZKq33BACRsC/V+IUbdCKvLAMh/U6rMot+VtYYL5ywwSCmDHfGv1zRogps1u5MzXT952nliIHU14z7mOm/Ac6XXcFF6SoBOArn0UdqO/3uU7rVpbVlRX/YrC+Q1ERtjYspgShoSCV3FHI3nm2T3AHQUZ3DKdt4hz/55C6s+5yzUNsrZn3D1NpcL4dicxUwOeNQhpyHn/pY3ulX3eDEAu3UaW6LYVCONI/t/Q==";
    private static final String EXPONENT = "AQAB";
    private static final Charset UTF8 = Charset.forName("UTF-8");

    private LicenseCore() { }

    public interface Store { String read(String slot); void write(String slot, String value); }

    public enum State { TRIAL, LICENSED, TRIAL_EXPIRED, TRIAL_TAMPERED, CLOCK_ROLLBACK, KEY_INVALID, KEY_EXPIRED, KEY_WRONG_DEVICE }

    public static final class Payload {
        public byte[] keyId = new byte[8];
        public int edition;
        public boolean requireOnline;
        public long issuedUnix, expiryDay, features;
        public long[] hardware = new long[0];
        public String licensee = "";
        public boolean bound() { return hardware.length > 0; }
        public boolean perpetual() { return expiryDay == 0; }
        public long expiryMillis() { return expiryDay * 86400000L; }
        public String keyIdHex() { StringBuilder sb = new StringBuilder(); for (byte b : keyId) sb.append(String.format("%02X", b & 0xFF)); return sb.toString(); }
        public String editionName() { return edition == 1 ? "Standard" : edition == 2 ? "Pro" : edition == 3 ? "Enterprise" : "Gói " + edition; }
    }

    public static final class Status {
        public State state;
        public String message = "";
        public double daysLeft;
        public Payload payload;
        public boolean allowed() { return state == State.TRIAL || state == State.LICENSED; }
    }

    // ---- Mã thiết bị ----

    public static String formatHardware(long[] c) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < c.length; i++) { if (i > 0) sb.append('-'); sb.append(String.format("%08X", c[i] & 0xFFFFFFFFL)); }
        return sb.toString();
    }

    public static long hash32(String s) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(("LTT4.android|" + s).getBytes(UTF8));
            return ((d[0] & 0xFFL) << 24) | ((d[1] & 0xFFL) << 16) | ((d[2] & 0xFFL) << 8) | (d[3] & 0xFFL);
        } catch (Exception e) { throw new IllegalStateException(e); }
    }

    static int match(long[] bound, long[] local) {
        int n = 0;
        for (int i = 0; i < bound.length && i < local.length; i++) if (bound[i] == local[i]) n++;
        return n;
    }

    // ---- Giải mã key ----

    private static byte[] b64(String s) {
        String alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        int buf = 0, bits = 0;
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == '=') break;
            int v = alphabet.indexOf(ch);
            if (v < 0) throw new IllegalArgumentException("Key chứa ký tự không hợp lệ.");
            buf = (buf << 6) | v; bits += 6;
            if (bits >= 8) { bits -= 8; out.write((buf >> bits) & 0xFF); }
        }
        return out.toByteArray();
    }

    public static String normalize(String text) {
        StringBuilder sb = new StringBuilder();
        for (String line : (text == null ? "" : text).split("\\n")) {
            String t = line.trim();
            if (t.length() == 0 || t.startsWith("-----")) continue;
            sb.append(t);
        }
        return sb.toString();
    }

    private static long u32(byte[] d, int o) { return (d[o] & 0xFFL) | ((d[o + 1] & 0xFFL) << 8) | ((d[o + 2] & 0xFFL) << 16) | ((d[o + 3] & 0xFFL) << 24); }

    /** Trả về null nếu hợp lệ (payload nằm trong out[0]), ngược lại là thông báo lỗi. */
    public static String decode(String text, Payload[] out) { return decode(text, MODULUS, EXPONENT, out); }

    public static String decode(String text, String modulusB64, String exponentB64, Payload[] out) {
        try {
            byte[] blob = b64(normalize(text));
            if (blob.length < 2 + 20 + 128) return "Key quá ngắn hoặc bị cắt.";
            int len = (blob[0] & 0xFF) | ((blob[1] & 0xFF) << 8);
            if (len < 20 || len + 2 >= blob.length) return "Key không hợp lệ.";
            byte[] data = new byte[len], sig = new byte[blob.length - 2 - len];
            System.arraycopy(blob, 2, data, 0, len);
            System.arraycopy(blob, 2 + len, sig, 0, sig.length);
            RSAPublicKeySpec spec = new RSAPublicKeySpec(new BigInteger(1, b64(modulusB64)), new BigInteger(1, b64(exponentB64)));
            Signature v = Signature.getInstance("SHA256withRSA");
            v.initVerify(KeyFactory.getInstance("RSA").generatePublic(spec));
            v.update(data);
            if (!v.verify(sig)) return "Chữ ký key không hợp lệ (key giả hoặc đã bị sửa).";
            out[0] = parse(data);
            return null;
        } catch (IllegalArgumentException e) {
            return e.getMessage();
        } catch (Exception e) {
            return "Key không hợp lệ.";
        }
    }

    private static Payload parse(byte[] d) {
        if (d.length < 4 || d[0] != 'L' || d[1] != 'T' || d[2] != '4' || d[3] != 1) throw new IllegalArgumentException("Định dạng key không đúng.");
        Payload p = new Payload();
        int o = 4;
        System.arraycopy(d, o, p.keyId, 0, 8); o += 8;
        p.edition = d[o++] & 0xFF;
        p.requireOnline = d[o++] == 1;
        p.issuedUnix = u32(d, o) | (u32(d, o + 4) << 32); o += 8;
        p.expiryDay = u32(d, o); o += 4;
        p.features = u32(d, o); o += 4;
        int n = d[o++] & 0xFF;
        if (n > 3) throw new IllegalArgumentException("Key không hợp lệ.");
        p.hardware = new long[n];
        for (int i = 0; i < n; i++) { p.hardware[i] = u32(d, o); o += 4; }
        int nl = d[o++] & 0xFF;
        p.licensee = new String(d, o, nl, UTF8);
        return p;
    }

    // ---- Bản ghi dùng thử (lưu ở nhiều nơi, có chữ ký HMAC) ----

    private static String hmac(byte[] secret, String data) {
        try {
            Mac m = Mac.getInstance("HmacSHA256");
            m.init(new SecretKeySpec(secret, "HmacSHA256"));
            byte[] t = m.doFinal(data.getBytes(UTF8));
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 12; i++) sb.append(String.format("%02x", t[i] & 0xFF));
            return sb.toString();
        } catch (Exception e) { throw new IllegalStateException(e); }
    }

    private static String pack(byte[] secret, long first, long last) { String b = first + ":" + last; return b + ":" + hmac(secret, b); }

    private static long[] unpack(byte[] secret, String raw) {
        try {
            String[] p = raw.trim().split(":");
            if (p.length != 3 || !hmac(secret, p[0] + ":" + p[1]).equals(p[2])) return null;
            return new long[]{Long.parseLong(p[0]), Long.parseLong(p[1])};
        } catch (RuntimeException e) { return null; }
    }

    private static String firstNonEmpty(List<Store> stores, String slot) {
        for (Store s : stores) { String v = s.read(slot); if (v != null && v.trim().length() > 0) return v; }
        return null;
    }

    private static void writeAll(List<Store> stores, String slot, String v) { for (Store s : stores) s.write(slot, v); }

    public static Status evaluate(List<Store> stores, byte[] secret, long nowMs, long[] hardware) {
        long first = 0, last = 0;
        boolean anyValid = false, tamper = false;
        for (Store s : stores) {
            String raw = s.read("state");
            if (raw == null || raw.trim().length() == 0) continue;
            long[] r = unpack(secret, raw);
            if (r == null) { tamper = true; continue; }
            anyValid = true;
            if (r[0] > 0 && (first == 0 || r[0] < first)) first = r[0];
            last = Math.max(last, r[1]);
        }
        String keyText = firstNonEmpty(stores, "key");
        Payload[] kp = new Payload[1];
        String keyError = keyText == null ? null : decode(keyText, kp);
        if (keyError != null) kp[0] = null;

        if (anyValid && nowMs < last - TOLERANCE_MS) {
            Status s = new Status();
            s.state = State.CLOCK_ROLLBACK;
            s.message = "Đồng hồ máy bị chỉnh lùi. Hãy đặt lại đúng ngày giờ.";
            return s;
        }
        if (!anyValid && !tamper) { first = nowMs; last = nowMs; }
        else if (!anyValid) first = 0;

        Status st = new Status();
        if (keyText != null) {
            Payload k = kp[0];
            st.payload = k;
            if (k == null) { st.state = State.KEY_INVALID; st.message = keyError != null ? keyError : "Key đã lưu không hợp lệ."; }
            else if (k.bound() && match(k.hardware, hardware) < 2) { st.state = State.KEY_WRONG_DEVICE; st.message = "Key này được cấp cho thiết bị khác."; }
            else if (!k.perpetual() && nowMs > k.expiryMillis()) { st.state = State.KEY_EXPIRED; st.message = "Key đã hết hạn ngày " + date(k.expiryMillis()) + "."; }
            else {
                st.state = State.LICENSED;
                st.daysLeft = k.perpetual() ? Double.POSITIVE_INFINITY : (k.expiryMillis() - nowMs) / 86400000.0;
                st.message = "Đã kích hoạt bản quyền" + (k.licensee.length() > 0 ? " cho " + k.licensee : "") + (k.perpetual() ? " (vĩnh viễn)." : ", hết hạn " + date(k.expiryMillis()) + ".");
            }
        } else if (!anyValid && tamper) {
            st.state = State.TRIAL_TAMPERED;
            st.message = "Dữ liệu dùng thử bị can thiệp. Hãy nhập key để tiếp tục.";
        } else {
            double left = TRIAL_DAYS - (nowMs - first) / 86400000.0;
            if (left > 0) { st.state = State.TRIAL; st.daysLeft = left; st.message = "Dùng thử miễn phí, còn " + left(left) + "."; }
            else { st.state = State.TRIAL_EXPIRED; st.message = "Đã hết " + TRIAL_DAYS + " ngày dùng thử. Hãy nhập key để tiếp tục."; }
        }

        if (st.state != State.TRIAL_TAMPERED && (first > 0 || keyText != null)) {
            if (first == 0) first = nowMs;
            if (!anyValid || tamper || nowMs - last >= 60000 || last == 0) {
                last = Math.max(last, nowMs);
                writeAll(stores, "state", pack(secret, first, last));
            } else {
                for (Store s : stores) { String v = s.read("state"); if (v == null || v.trim().length() == 0 || unpack(secret, v) == null) { writeAll(stores, "state", pack(secret, first, last)); break; } }
            }
        }
        return st;
    }

    /** Trả về null nếu thành công, ngược lại là lý do thất bại. */
    public static String activate(List<Store> stores, String text, long[] hardware) {
        Payload[] kp = new Payload[1];
        String err = decode(text, kp);
        if (err != null) return err;
        Payload k = kp[0];
        if (k.bound() && match(k.hardware, hardware) < 2) return "Key này được cấp cho thiết bị khác. Hãy gửi MÃ CỦA BẠN cho tác giả để nhận key mới.";
        if (!k.perpetual() && System.currentTimeMillis() > k.expiryMillis()) return "Key đã hết hạn ngày " + date(k.expiryMillis()) + ".";
        writeAll(stores, "key", normalize(text));
        return null;
    }

    private static String date(long ms) {
        java.util.Calendar c = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")); c.setTimeInMillis(ms);
        return String.format("%02d/%02d/%04d", c.get(java.util.Calendar.DAY_OF_MONTH), c.get(java.util.Calendar.MONTH) + 1, c.get(java.util.Calendar.YEAR));
    }

    private static String left(double days) {
        if (days >= 1) return (long) Math.floor(days) + " ngày " + (long) Math.floor((days - Math.floor(days)) * 24) + " giờ";
        return (long) Math.max(0, Math.floor(days * 24)) + " giờ " + (long) Math.floor((days * 24 - Math.floor(days * 24)) * 60) + " phút";
    }

    public static void clearKey(List<Store> stores) { writeAll(stores, "key", ""); }
}
