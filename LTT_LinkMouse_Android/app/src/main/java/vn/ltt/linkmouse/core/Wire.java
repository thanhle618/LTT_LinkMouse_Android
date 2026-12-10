package vn.ltt.linkmouse.core;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/** Khung TCP: 4 byte độ dài (little-endian, bit 31 = đã mã hóa) + nội dung JSON hoặc gói chuột nhị phân 17 byte. */
public final class Wire {
    private static final int BINARY_MOVE_LENGTH = 17;
    private static final int MAX_FRAME = 1024 * 1024 + 256;
    /** Khung ảnh màn hình: [2][rộng int32][cao int32][JPEG...]. JSON luôn bắt đầu bằng '{' nên không nhầm. */
    public static final int MAX_JPEG = 900 * 1024;

    private Wire() { }

    private static void readFully(InputStream in, byte[] buf, int len) throws IOException {
        int off = 0;
        while (off < len) {
            int n = in.read(buf, off, len - off);
            if (n < 0) throw new EOFException();
            off += n;
        }
    }

    private static int le(byte[] b, int o) { return (b[o] & 0xFF) | (b[o + 1] & 0xFF) << 8 | (b[o + 2] & 0xFF) << 16 | (b[o + 3] & 0xFF) << 24; }

    private static void putLe(byte[] b, int o, int v) { b[o] = (byte) v; b[o + 1] = (byte) (v >>> 8); b[o + 2] = (byte) (v >>> 16); b[o + 3] = (byte) (v >>> 24); }

    /** Trả về null khi đầu bên kia đóng kết nối. */
    public static Msg read(InputStream in, Crypto.FrameCipher cipher) throws IOException {
        byte[] head = new byte[4];
        try { readFully(in, head, 4); } catch (EOFException e) { return null; }
        int raw = le(head, 0);
        boolean encrypted = raw < 0;
        int length = raw & Integer.MAX_VALUE;
        if (length <= 0 || length > MAX_FRAME) throw new IOException("Kích thước gói tin không hợp lệ.");
        if (encrypted != (cipher != null)) throw new IOException("Kiểu mã hóa của gói tin không khớp.");
        byte[] body = new byte[length];
        try { readFully(in, body, length); } catch (EOFException e) { return null; }
        if (encrypted) { body = cipher.decrypt(body, length); length = body.length; }
        if (length == BINARY_MOVE_LENGTH && body[0] == 1) {
            Msg m = new Msg("INPUT_MOUSE");
            m.x = le(body, 1); m.y = le(body, 5); m.width = le(body, 9); m.height = le(body, 13);
            return m;
        }
        if (length > 10 && body[0] == 3) { // video H.264: [3][cờ][rộng][cao][dữ liệu]; cờ bit0 = khung chính, bit1 = cấu hình SPS/PPS
            Msg m = new Msg("VIDEO_FRAME");
            m.code = body[1] & 0xFF; m.x = le(body, 2); m.y = le(body, 6);
            m.data = new byte[length - 10];
            System.arraycopy(body, 10, m.data, 0, m.data.length);
            return m;
        }
        if (length > 1 && body[0] == 4) { // âm thanh PCM 16 bit mono: [4][dữ liệu]
            Msg m = new Msg("AUDIO_FRAME");
            m.data = new byte[length - 1];
            System.arraycopy(body, 1, m.data, 0, m.data.length);
            return m;
        }
        if (length > 9 && body[0] == 2) {
            Msg m = new Msg("SCREEN_FRAME");
            m.x = le(body, 1); m.y = le(body, 5);
            m.data = new byte[length - 9];
            System.arraycopy(body, 9, m.data, 0, m.data.length);
            return m;
        }
        return Json.decode(body, 0, length);
    }

    private static void writeBody(OutputStream out, byte[] body, Crypto.FrameCipher cipher) throws IOException {
        synchronized (out) {
            if (cipher == null) {
                byte[] frame = new byte[4 + body.length];
                putLe(frame, 0, body.length);
                System.arraycopy(body, 0, frame, 4, body.length);
                out.write(frame);
            } else {
                byte[] enc = cipher.encrypt(body, 0, body.length);
                byte[] frame = new byte[4 + enc.length];
                putLe(frame, 0, enc.length | Integer.MIN_VALUE);
                System.arraycopy(enc, 0, frame, 4, enc.length);
                out.write(frame);
            }
            out.flush();
        }
    }

    /** Gửi một khung video H.264. flags: 1 = khung chính, 2 = cấu hình SPS/PPS. */
    public static void writeVideo(OutputStream out, int flags, int w, int h, byte[] data, int len, Crypto.FrameCipher cipher) throws IOException {
        if (len <= 0 || len > MAX_JPEG) throw new IOException("Khung video quá lớn.");
        byte[] body = new byte[10 + len];
        body[0] = 3; body[1] = (byte) flags;
        putLe(body, 2, w); putLe(body, 6, h);
        System.arraycopy(data, 0, body, 10, len);
        writeBody(out, body, cipher);
    }

    /** Gửi một đoạn âm thanh PCM 16 bit mono. */
    public static void writeAudio(OutputStream out, byte[] pcm, int len, Crypto.FrameCipher cipher) throws IOException {
        if (len <= 0 || len > 64 * 1024) throw new IOException("Đoạn âm thanh không hợp lệ.");
        byte[] body = new byte[1 + len];
        body[0] = 4;
        System.arraycopy(pcm, 0, body, 1, len);
        writeBody(out, body, cipher);
    }

    /** Gửi một khung ảnh màn hình (nhị phân, không qua Base64). */
    public static void writeFrame(OutputStream out, int w, int h, byte[] jpeg, int len, Crypto.FrameCipher cipher) throws IOException {
        if (len <= 0 || len > MAX_JPEG) throw new IOException("Khung ảnh quá lớn.");
        byte[] body = new byte[9 + len];
        body[0] = 2;
        putLe(body, 1, w); putLe(body, 5, h);
        System.arraycopy(jpeg, 0, body, 9, len);
        synchronized (out) {
            if (cipher == null) {
                byte[] frame = new byte[4 + body.length];
                putLe(frame, 0, body.length);
                System.arraycopy(body, 0, frame, 4, body.length);
                out.write(frame);
            } else {
                byte[] enc = cipher.encrypt(body, 0, body.length);
                byte[] frame = new byte[4 + enc.length];
                putLe(frame, 0, enc.length | Integer.MIN_VALUE);
                System.arraycopy(enc, 0, frame, 4, enc.length);
                out.write(frame);
            }
            out.flush();
        }
    }

    public static void write(OutputStream out, Msg msg, Crypto.FrameCipher cipher) throws IOException {
        byte[] json = Json.encode(msg);
        synchronized (out) {
            if (cipher == null) {
                byte[] frame = new byte[4 + json.length];
                putLe(frame, 0, json.length);
                System.arraycopy(json, 0, frame, 4, json.length);
                out.write(frame);
            } else {
                byte[] enc = cipher.encrypt(json, 0, json.length);
                byte[] frame = new byte[4 + enc.length];
                putLe(frame, 0, enc.length | Integer.MIN_VALUE);
                System.arraycopy(enc, 0, frame, 4, enc.length);
                out.write(frame);
            }
            out.flush();
        }
    }
}
