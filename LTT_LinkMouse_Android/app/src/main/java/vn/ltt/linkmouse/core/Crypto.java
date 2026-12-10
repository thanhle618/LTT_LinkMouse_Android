package vn.ltt.linkmouse.core;

import java.io.IOException;
import java.nio.charset.Charset;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/** Xác thực mã ghép đôi và mã hóa khung, khớp với FrameCipher/SecurityConfig của bản Windows. */
public final class Crypto {
    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final SecureRandom RANDOM = new SecureRandom();
    public static final int MIN_PIN = 8;
    private static String cachedPin;
    private static byte[] cachedKey;

    private Crypto() { }

    public static synchronized byte[] pinKey(String pin) {
        if (cachedKey != null && pin.equals(cachedPin)) return cachedKey;
        cachedKey = pbkdf2Sha1(pin.getBytes(UTF8), "LTT_LinkMouse.pairing.v1".getBytes(UTF8), 20000, 32);
        cachedPin = pin;
        return cachedKey;
    }

    static byte[] pbkdf2Sha1(byte[] password, byte[] salt, int iterations, int length) {
        try {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(password, "HmacSHA1"));
            int hLen = mac.getMacLength();
            int blocks = (length + hLen - 1) / hLen;
            byte[] out = new byte[length];
            for (int block = 1; block <= blocks; block++) {
                mac.update(salt);
                mac.update(new byte[]{(byte) (block >>> 24), (byte) (block >>> 16), (byte) (block >>> 8), (byte) block});
                byte[] u = mac.doFinal();
                byte[] t = u.clone();
                for (int i = 1; i < iterations; i++) {
                    u = mac.doFinal(u);
                    for (int j = 0; j < t.length; j++) t[j] ^= u[j];
                }
                System.arraycopy(t, 0, out, (block - 1) * hLen, Math.min(hLen, length - (block - 1) * hLen));
            }
            return out;
        } catch (GeneralSecurityException e) { throw new IllegalStateException(e); }
    }

    public static byte[] hmac(byte[] key, String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return mac.doFinal(data.getBytes(UTF8));
        } catch (GeneralSecurityException e) { throw new IllegalStateException(e); }
    }

    static byte[] hmacRaw(byte[] key, byte[] data, int off, int len) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            mac.update(data, off, len);
            return mac.doFinal();
        } catch (GeneralSecurityException e) { throw new IllegalStateException(e); }
    }

    public static String hex(byte[] b) {
        StringBuilder sb = new StringBuilder();
        for (byte x : b) sb.append(String.format("%02X", x & 0xFF));
        return sb.toString();
    }

    public static boolean fixedEquals(byte[] a, byte[] b) { return MessageDigest.isEqual(a, b); }

    public static String helloAuth(String pin, String machine, long stamp) { return hex(hmac(pinKey(pin), "hello|" + machine + "|" + stamp)); }

    public static String serverProof(String pin, long stamp, String serverMachine, String clientMachine) {
        return hex(hmac(pinKey(pin), "ok|" + stamp + "|" + serverMachine + "|" + clientMachine));
    }

    /** Ticks của .NET (100 ns tính từ 0001-01-01 UTC) -> mili giây Unix. */
    public static long ticksToUnixMillis(long ticks) { return (ticks - 621355968000000000L) / 10000L; }

    public static long unixMillisToTicks(long millis) { return millis * 10000L + 621355968000000000L; }

    public static String randomPin() {
        String chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 10; i++) sb.append(chars.charAt(RANDOM.nextInt(chars.length())));
        return sb.toString();
    }

    public static final class FrameCipher {
        private final byte[] sendEnc, sendMac, recvEnc, recvMac;
        private long sendSeq;
        private long recvSeq = -1;
        // Giữ sẵn bộ mã hóa/MAC để mỗi khung chuột không phải tạo lại (tạo lại rất chậm trên điện thoại, gây dồn gói và trễ).
        private final SecretKeySpec sendKey, recvKey;
        private final Cipher sendCipher, recvCipher;
        private final Mac sendHmac, recvHmac;

        private FrameCipher(byte[] se, byte[] sm, byte[] re, byte[] rm) {
            sendEnc = se; sendMac = sm; recvEnc = re; recvMac = rm;
            try {
                sendKey = new SecretKeySpec(se, "AES"); recvKey = new SecretKeySpec(re, "AES");
                sendCipher = Cipher.getInstance("AES/CBC/PKCS5Padding"); recvCipher = Cipher.getInstance("AES/CBC/PKCS5Padding");
                sendHmac = Mac.getInstance("HmacSHA256"); sendHmac.init(new SecretKeySpec(sm, "HmacSHA256"));
                recvHmac = Mac.getInstance("HmacSHA256"); recvHmac.init(new SecretKeySpec(rm, "HmacSHA256"));
            } catch (GeneralSecurityException e) { throw new IllegalStateException(e); }
        }

        /** Phía điện thoại luôn là máy chủ (asClient = false). */
        public static FrameCipher create(String pin, long stamp, String clientMachine, boolean asClient) {
            byte[] master = hmac(pinKey(pin), "key|" + stamp + "|" + clientMachine);
            byte[] c2sE = hmac(master, "c2s-enc"), c2sM = hmac(master, "c2s-mac");
            byte[] s2cE = hmac(master, "s2c-enc"), s2cM = hmac(master, "s2c-mac");
            return asClient ? new FrameCipher(c2sE, c2sM, s2cE, s2cM) : new FrameCipher(s2cE, s2cM, c2sE, c2sM);
        }

        public synchronized byte[] encrypt(byte[] data, int off, int len) {
            try {
                byte[] plain = new byte[8 + len];
                long seq = sendSeq++;
                for (int i = 0; i < 8; i++) plain[i] = (byte) (seq >>> (8 * i));
                System.arraycopy(data, off, plain, 8, len);
                byte[] iv = new byte[16];
                RANDOM.nextBytes(iv);
                sendCipher.init(Cipher.ENCRYPT_MODE, sendKey, new IvParameterSpec(iv));
                byte[] ct = sendCipher.doFinal(plain);
                byte[] result = new byte[16 + ct.length + 32];
                System.arraycopy(iv, 0, result, 0, 16);
                System.arraycopy(ct, 0, result, 16, ct.length);
                sendHmac.update(result, 0, 16 + ct.length);
                byte[] tag = sendHmac.doFinal();
                System.arraycopy(tag, 0, result, 16 + ct.length, 32);
                return result;
            } catch (GeneralSecurityException e) { throw new IllegalStateException(e); }
        }

        public synchronized byte[] decrypt(byte[] data, int len) throws IOException {
            if (len < 16 + 16 + 32) throw new IOException("Khung mã hóa quá ngắn.");
            recvHmac.update(data, 0, len - 32);
            byte[] tag = recvHmac.doFinal();
            byte[] got = Arrays.copyOfRange(data, len - 32, len);
            if (!fixedEquals(tag, got)) throw new IOException("Khung dữ liệu bị sửa hoặc sai khóa.");
            byte[] plain;
            try {
                recvCipher.init(Cipher.DECRYPT_MODE, recvKey, new IvParameterSpec(data, 0, 16));
                plain = recvCipher.doFinal(data, 16, len - 16 - 32);
            } catch (GeneralSecurityException e) { throw new IOException("Giải mã thất bại."); }
            if (plain.length < 8) throw new IOException("Khung dữ liệu không hợp lệ.");
            long seq = 0;
            for (int i = 0; i < 8; i++) seq |= (long) (plain[i] & 0xFF) << (8 * i);
            if (seq <= recvSeq) throw new IOException("Khung dữ liệu bị phát lại.");
            recvSeq = seq;
            return Arrays.copyOfRange(plain, 8, plain.length);
        }
    }
}
