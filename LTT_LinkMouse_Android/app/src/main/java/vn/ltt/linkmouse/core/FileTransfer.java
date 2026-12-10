package vn.ltt.linkmouse.core;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.HashMap;
import java.util.Map;

/** Gửi/nhận tệp và clipboard theo đúng giao thức của bản máy tính (FILE_BEGIN, FILE_CHUNK, FILE_END, CLIPBOARD_TEXT). */
public final class FileTransfer {
    public static final long MAX_FILE = 512L * 1024 * 1024;
    public static final int MAX_CLIP = 500000;
    private static final int CHUNK = 48 * 1024;

    private FileTransfer() { }

    /** Nơi lưu tệp nhận được. open trả null để bỏ qua tệp; finished được gọi sau khi đã đóng luồng. */
    public interface Receiver {
        OutputStream open(String name, long length) throws IOException;
        void finished(OutputStream os, String name, long length, boolean complete);
    }

    public interface Progress { void onProgress(long done, long total); }

    /** Tên tệp an toàn: bỏ đường dẫn, ký tự cấm và điều khiển. */
    public static String safeName(String raw) {
        String s = raw == null ? "" : raw;
        int cut = Math.max(s.lastIndexOf('/'), s.lastIndexOf('\\'));
        if (cut >= 0) s = s.substring(cut + 1);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length() && sb.length() < 120; i++) {
            char c = s.charAt(i);
            if (c < 32 || "\\/:*?\"<>|".indexOf(c) >= 0) c = '_';
            sb.append(c);
        }
        String r = sb.toString().trim();
        while (r.startsWith(".")) r = r.substring(1);
        return r.isEmpty() ? "tep_nhan.bin" : r;
    }

    /** Trạng thái nhận tệp của một kết nối. */
    public static final class Incoming {
        private static final class F { String name; long length, written; OutputStream os; }
        private final Receiver receiver;
        private final Map<Long, F> files = new HashMap<>();

        public Incoming(Receiver r) { receiver = r; }

        /** True nếu gói là FILE_* và đã được xử lý. */
        public boolean handle(Msg m) throws IOException {
            if (m.type == null || !m.type.startsWith("FILE_")) return false;
            if (receiver == null) return true;
            switch (m.type) {
                case "FILE_BEGIN": {
                    long len;
                    try { len = Long.parseLong(m.text == null ? "" : m.text.trim()); } catch (NumberFormatException e) { throw new IOException("Kích thước tệp không hợp lệ."); }
                    if (len < 0 || len > MAX_FILE) throw new IOException("Tệp vượt giới hạn 512 MB.");
                    F old = files.remove(m.stamp);
                    if (old != null) abort(old);
                    F f = new F();
                    f.name = safeName(m.machine); f.length = len;
                    f.os = receiver.open(f.name, len);
                    if (f.os != null) files.put(m.stamp, f);
                    return true;
                }
                case "FILE_CHUNK": {
                    F f = files.get(m.stamp);
                    if (f == null) return true;
                    byte[] d;
                    try { d = B64.decode(m.text == null ? "" : m.text); } catch (IllegalArgumentException e) { files.remove(m.stamp); abort(f); throw new IOException("Dữ liệu tệp hỏng."); }
                    if (f.written + d.length > f.length) { files.remove(m.stamp); abort(f); throw new IOException("Dữ liệu tệp vượt kích thước khai báo."); }
                    f.os.write(d); f.written += d.length;
                    return true;
                }
                case "FILE_END": {
                    F f = files.remove(m.stamp);
                    if (f == null) return true;
                    try { f.os.flush(); } finally { try { f.os.close(); } catch (IOException ignored) { } }
                    receiver.finished(f.os, f.name, f.length, f.written == f.length);
                    return true;
                }
                default: return true;
            }
        }

        private void abort(F f) {
            try { f.os.close(); } catch (IOException ignored) { }
            receiver.finished(f.os, f.name, f.length, false);
        }

        /** Gọi khi kết nối đóng: các tệp dang dở bị huỷ. */
        public void closeAll() {
            for (F f : files.values()) abort(f);
            files.clear();
        }
    }

    /** Gửi một tệp. Gọi trên luồng nền; ném IOException nếu mất kết nối hoặc đọc lỗi. */
    public static void send(OutputStream out, Crypto.FrameCipher cipher, String name, long length, InputStream in, Progress p) throws IOException {
        if (length < 0 || length > MAX_FILE) throw new IOException("Tệp vượt giới hạn 512 MB.");
        long id = Crypto.unixMillisToTicks(System.currentTimeMillis()) ^ (Thread.currentThread().getId() << 40);
        Msg begin = new Msg("FILE_BEGIN");
        begin.stamp = id; begin.machine = name; begin.text = Long.toString(length);
        Wire.write(out, begin, cipher);
        byte[] buf = new byte[CHUNK];
        long done = 0;
        int n;
        while ((n = in.read(buf)) > 0) {
            done += n;
            if (done > length) throw new IOException("Tệp thay đổi trong lúc gửi.");
            Msg c = new Msg("FILE_CHUNK");
            c.stamp = id; c.text = B64.encode(buf, 0, n);
            Wire.write(out, c, cipher);
            if (p != null) p.onProgress(done, length);
        }
        if (done != length) throw new IOException("Đọc tệp không đủ dữ liệu.");
        Msg end = new Msg("FILE_END"); end.stamp = id;
        Wire.write(out, end, cipher);
    }

    public static void sendClipboard(OutputStream out, Crypto.FrameCipher cipher, String text) throws IOException {
        if (text == null || text.isEmpty()) throw new IOException("Clipboard đang trống.");
        if (text.length() > MAX_CLIP) throw new IOException("Clipboard quá dài (tối đa " + MAX_CLIP + " ký tự).");
        Msg m = new Msg("CLIPBOARD_TEXT");
        m.text = text; m.stamp = Crypto.unixMillisToTicks(System.currentTimeMillis());
        Wire.write(out, m, cipher);
    }
}
