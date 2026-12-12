package vn.ltt.linkmouse.core;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;

/** Kết nối điện thoại tới máy tính (chế độ chuột cảm ứng): gửi di chuyển tương đối, nhấp và cuộn. */
public final class LinkClient {
    public interface Listener { void onClosed(String reason); }

    /** Nhận ảnh màn hình từ điện thoại bị điều khiển (gọi trên luồng đọc, không chạy việc nặng ở đây). */
    public interface ScreenListener {
        void onFrame(byte[] jpeg, int w, int h);
        /** flags: 1 = khung chính, 2 = cấu hình SPS/PPS. */
        void onVideo(byte[] data, int w, int h, int flags);
        void onAudio(byte[] pcm);
        void onDenied(String reason);
        void onAudioDenied(String reason);
        /** codec = "h264" hoặc "jpeg": kiểu hình máy kia chọn. */
        void onStarted(String codec);
    }
    public interface ClipListener { void onClipboard(String text); }
    private volatile ClipListener clipListener;
    private volatile FileTransfer.Receiver fileReceiver;
    public void setTransferHandlers(FileTransfer.Receiver r, ClipListener c) { fileReceiver = r; clipListener = c; }

    public void sendClipboard(String text) throws IOException {
        if (!open) throw new IOException("Chưa kết nối.");
        FileTransfer.sendClipboard(out, cipher, text);
    }

    public void sendFile(String name, long length, InputStream in, FileTransfer.Progress p) throws IOException {
        if (!open) throw new IOException("Chưa kết nối.");
        FileTransfer.send(out, cipher, name, length, in, p);
    }

    private volatile ScreenListener screenListener;
    public void setScreenListener(ScreenListener l) { screenListener = l; }

    private final Object lock = new Object();
    private final List<Msg> queue = new ArrayList<>();
    private int accX, accY;
    private volatile boolean open;
    private Socket socket;
    private OutputStream out;
    private Crypto.FrameCipher cipher;
    private Listener listener;
    private String machine = "";
    private boolean encrypted, peerPhone;
    private volatile int rttMs = -1;

    /** Độ trễ khứ hồi (mili giây) đo được từ gói PING/PONG gần nhất, -1 nếu chưa đo được. Dùng để ước lượng chất lượng mạng. */
    public int rttMs() { return rttMs; }

    public String machine() { return machine; }
    public boolean encrypted() { return encrypted; }
    /** True nếu máy đang điều khiển là điện thoại Android (cần bộ nút Remote), false nếu là máy tính. */
    public boolean peerIsPhone() { return peerPhone; }
    public boolean isOpen() { return open; }

    /** Chạy trên luồng nền. Ném IOException với thông báo tiếng Việt khi thất bại. */
    public void connect(String host, int port, String pin, String deviceName, int width, int height, Listener l) throws IOException {
        this.listener = l;
        String me = deviceName == null || deviceName.trim().isEmpty() ? "Android" : deviceName.replace("|", " ").trim();
        Socket s = new Socket();
        try {
            s.connect(new InetSocketAddress(host, port), 5000);
            s.setTcpNoDelay(true);
            s.setSoTimeout(10000);
            InputStream in = s.getInputStream();
            OutputStream o = s.getOutputStream();
            boolean usePin = pin != null && !pin.isEmpty();
            long stamp = usePin ? Crypto.unixMillisToTicks(System.currentTimeMillis()) : 0;
            Msg hello = new Msg("HELLO4");
            hello.text = "V4.4"; hello.machine = me; hello.width = Math.max(1, width); hello.height = Math.max(1, height); hello.monitorCount = 1; hello.stamp = stamp;
            if (usePin) hello.auth = Crypto.helloAuth(pin, me, stamp);
            Wire.write(o, hello, null);
            Msg r = Wire.read(in, null);
            if (r == null) throw new IOException("Máy tính đóng kết nối. Kiểm tra mã ghép đôi và quyền cho phép điều khiển.");
            if ("BUSY4".equals(r.type)) throw new IOException(r.text == null ? "Máy tính từ chối kết nối." : r.text);
            if (!"HELLO_OK4".equals(r.type)) throw new IOException("Máy tính không xác nhận kết nối.");
            Crypto.FrameCipher c = null;
            if (usePin && r.auth != null && !r.auth.isEmpty()) {
                String proof = Crypto.serverProof(pin, stamp, r.machine == null ? "" : r.machine, me);
                if (!Crypto.fixedEquals(proof.getBytes(), r.auth.toUpperCase().getBytes())) throw new IOException("Máy tính không chứng minh được mã ghép đôi.");
                c = Crypto.FrameCipher.create(pin, stamp, me, true);
            }
            s.setSoTimeout(0);
            socket = s; out = o; cipher = c; encrypted = c != null; peerPhone = r.down; machine = r.machine == null ? host : r.machine;
            open = true;
            startThreads(in);
        } catch (IOException e) {
            try { s.close(); } catch (IOException ignored) { }
            throw e;
        }
    }

    private void startThreads(final InputStream in) {
        Thread reader = new Thread(new Runnable() {
            public void run() {
                // Bộ nhận được đặt sau khi kết nối xong, nên đọc giá trị hiện tại mỗi lần.
                FileTransfer.Incoming rx = new FileTransfer.Incoming(new FileTransfer.Receiver() {
                    public java.io.OutputStream open(String name, long length) throws IOException { FileTransfer.Receiver r = fileReceiver; return r == null ? null : r.open(name, length); }
                    public void finished(java.io.OutputStream os, String name, long length, boolean complete) { FileTransfer.Receiver r = fileReceiver; if (r != null) r.finished(os, name, length, complete); }
                });
                try {
                    while (open) {
                        Msg m = Wire.read(in, cipher);
                        if (m == null) break;
                        if ("CLIPBOARD_TEXT".equals(m.type)) { ClipListener cl = clipListener; if (cl != null && m.text != null && m.text.length() <= FileTransfer.MAX_CLIP) cl.onClipboard(m.text); continue; }
                        if (rx.handle(m)) continue;
                        if ("PONG".equals(m.type)) { long rt = System.currentTimeMillis() - Crypto.ticksToUnixMillis(m.stamp); if (rt >= 0 && rt < 60000) rttMs = (int) rt; continue; }
                        ScreenListener sl = screenListener;
                        if (sl == null || m.type == null) continue;
                        if ("SCREEN_FRAME".equals(m.type)) sl.onFrame(m.data, m.x, m.y);
                        else if ("SCREEN_DENIED".equals(m.type)) sl.onDenied(m.text == null ? "Máy kia từ chối chia sẻ màn hình." : m.text);
                        else if ("VIDEO_FRAME".equals(m.type)) sl.onVideo(m.data, m.x, m.y, m.code);
                        else if ("AUDIO_FRAME".equals(m.type)) sl.onAudio(m.data);
                        else if ("AUDIO_DENIED".equals(m.type)) sl.onAudioDenied(m.text == null ? "Máy kia không bật được âm thanh." : m.text);
                        else if ("SCREEN_OK".equals(m.type)) sl.onStarted(m.text == null ? "jpeg" : m.text);
                    }
                }
                catch (IOException ignored) { }
                finally { rx.closeAll(); }
                close("Mất kết nối với máy tính.");
            }
        }, "ltt-client-read");
        reader.setDaemon(true);
        reader.start();
        Thread sender = new Thread(new Runnable() { public void run() { sendLoop(); } }, "ltt-client-send");
        sender.setDaemon(true);
        sender.start();
    }

    private void takeMove() {
        if (absPending) { queue.add(absMsg(absX, absY, absW, absH, 0, false)); absPending = false; }
        if (accX == 0 && accY == 0) return;
        int dx = accX, dy = accY;
        accX = 0; accY = 0;
        while (dx != 0 || dy != 0) {
            int sx = Math.max(-1500, Math.min(1500, dx)), sy = Math.max(-1500, Math.min(1500, dy));
            queue.add(rel(sx, sy, 0, false, 0));
            dx -= sx; dy -= sy;
        }
    }

    private static Msg rel(int x, int y, int code, boolean down, int wheel) {
        Msg m = new Msg("INPUT_REL");
        m.x = x; m.y = y; m.code = code; m.down = down;
        if (wheel != 0) m.text = String.valueOf(wheel);
        return m;
    }

    public void move(int dx, int dy) {
        if (!open || (dx == 0 && dy == 0)) return;
        synchronized (lock) { accX += dx; accY += dy; lock.notifyAll(); }
    }

    public void button(int code, boolean down) {
        if (!open) return;
        synchronized (lock) { takeMove(); queue.add(rel(0, 0, code, down, 0)); lock.notifyAll(); }
    }

    /** Nhấn rồi thả một phím (mã phím ảo Windows hoặc phím riêng trong KeyMap). */
    public void tapKey(int vk) { keyEvent(vk, true); keyEvent(vk, false); }

    public void keyEvent(int vk, boolean down) {
        if (!open) return;
        Msg m = new Msg("INPUT_KEY");
        m.code = vk; m.down = down;
        synchronized (lock) { takeMove(); queue.add(m); lock.notifyAll(); }
    }

    /** Gõ nguyên đoạn chữ vào ô nhập đang chọn trên máy kia. */
    public void text(String s) {
        if (!open || s == null || s.length() == 0) return;
        Msg m = new Msg("INPUT_TEXT");
        m.text = s.length() > 2000 ? s.substring(0, 2000) : s;
        synchronized (lock) { takeMove(); queue.add(m); lock.notifyAll(); }
    }

    /** Xin xem màn hình máy kia: maxWidth = chiều rộng ảnh tối đa (điểm ảnh), quality = chất lượng JPEG 20..90. */
    public void startScreen(int maxWidth, int quality) { startScreen(maxWidth, quality, true); }

    public void startScreen(int maxWidth, int quality, boolean allowH264) { startScreen(maxWidth, quality, allowH264, 0); }

    /** fps = số khung/giây tối đa xin máy kia gửi (0 = mặc định của máy kia). Máy kia đời cũ bỏ qua trường này. */
    public void startScreen(int maxWidth, int quality, boolean allowH264, int fps) {
        if (!open) return;
        Msg m = new Msg("SCREEN_START"); m.width = maxWidth; m.code = quality; m.height = fps; m.text = allowH264 ? "h264" : "jpeg";
        synchronized (lock) { takeMove(); queue.add(m); lock.notifyAll(); }
    }

    public void stopScreen() {
        if (!open) return;
        synchronized (lock) { queue.add(new Msg("SCREEN_STOP")); lock.notifyAll(); }
    }

    /** Xin máy kia gửi ngay một khung chính (khi bộ giải mã mất đồng bộ). */
    public void requestKeyFrame() {
        if (!open) return;
        synchronized (lock) { queue.add(new Msg("SCREEN_KEY")); lock.notifyAll(); }
    }

    /** Gửi một đoạn tiếng nói (PCM 16 bit mono 16000 Hz) sang máy kia. Gọi từ luồng thu âm. */
    public void sendVoice(byte[] pcm, int len) throws IOException {
        OutputStream o = out;
        if (!open || o == null) return;
        Wire.writeAudio(o, pcm, len, cipher);
    }

    /** Gửi một tin nhắn chữ ngắn để hiện trong thông báo của máy kia (không liên quan tới gõ chữ vào ô nhập). */
    public void sendMessage(String text) {
        if (!open || text == null || text.trim().length() == 0) return;
        Msg m = new Msg("TEXT_MSG");
        m.text = text.length() > 500 ? text.substring(0, 500) : text;
        synchronized (lock) { queue.add(m); lock.notifyAll(); }
    }

    /** Lệnh mở ứng dụng/đường dẫn trên máy kia: "app:gói" hoặc "url:https://...". */
    public void sendOpen(String text) {
        if (!open || text == null || text.length() == 0 || text.length() > 1000) return;
        Msg m = new Msg("OPEN_CMD");
        m.text = text;
        synchronized (lock) { queue.add(m); lock.notifyAll(); }
    }

    public void startAudio() { if (open) synchronized (lock) { queue.add(new Msg("AUDIO_START")); lock.notifyAll(); } }
    public void stopAudio() { if (open) synchronized (lock) { queue.add(new Msg("AUDIO_STOP")); lock.notifyAll(); } }

    /** Hai ngón: mỗi ngón đi từ vị trí a tới b trong khung w x h (dùng cho phóng to/thu nhỏ và vuốt hai ngón). */
    public void touch2(int x1a, int y1a, int x2a, int y2a, int x1b, int y1b, int x2b, int y2b, int w, int h) {
        if (!open) return;
        Msg m = new Msg("INPUT_TOUCH2");
        m.width = w; m.height = h;
        m.text = x1a + "," + y1a + "," + x2a + "," + y2a + "," + x1b + "," + y1b + "," + x2b + "," + y2b;
        synchronized (lock) { takeMove(); queue.add(m); lock.notifyAll(); }
    }

    private int absX, absY, absW, absH;
    private boolean absPending;

    /** Chạm tuyệt đối trên ảnh màn hình (toạ độ trong khung w x h). Chỉ giữ vị trí mới nhất khi mạng chậm. */
    public void touchMove(int x, int y, int w, int h) {
        if (!open) return;
        synchronized (lock) { absX = x; absY = y; absW = w; absH = h; absPending = true; lock.notifyAll(); }
    }

    /** Chạm xuống/nhấc lên tại vị trí trong khung w x h (ngón tay = nút trái của chuột trên máy kia). */
    public void touchButton(int x, int y, int w, int h, boolean down) {
        if (!open) return;
        synchronized (lock) {
            takeMove();
            queue.add(absMsg(x, y, w, h, 0, false));
            queue.add(absMsg(x, y, w, h, 1, down));
            absPending = false;
            lock.notifyAll();
        }
    }

    private static Msg absMsg(int x, int y, int w, int h, int code, boolean down) {
        Msg m = new Msg("INPUT_MOUSE");
        m.x = x; m.y = y; m.width = w; m.height = h; m.code = code; m.down = down;
        return m;
    }

    public void wheel(int code, int delta) {
        if (!open || delta == 0) return;
        synchronized (lock) { takeMove(); queue.add(rel(0, 0, code, false, delta)); lock.notifyAll(); }
    }

    private void sendLoop() {
        long lastPing = System.currentTimeMillis();
        try {
            while (open) {
                List<Msg> batch;
                synchronized (lock) {
                    if (queue.isEmpty() && accX == 0 && accY == 0 && !absPending) lock.wait(1000);
                    takeMove();
                    batch = new ArrayList<>(queue);
                    queue.clear();
                }
                for (Msg m : batch) Wire.write(out, m, cipher);
                long now = System.currentTimeMillis();
                if (now - lastPing >= 1000) {
                    Msg ping = new Msg("PING"); ping.stamp = Crypto.unixMillisToTicks(now);
                    Wire.write(out, ping, cipher);
                    lastPing = now;
                }
                if (!batch.isEmpty()) Thread.sleep(6);
            }
        } catch (IOException e) {
            close("Gửi dữ liệu thất bại: " + e.getMessage());
        } catch (InterruptedException ignored) { }
    }

    public void close() { close(null); }

    private void close(String reason) {
        boolean was;
        synchronized (lock) { was = open; open = false; lock.notifyAll(); }
        try { if (socket != null) socket.close(); } catch (IOException ignored) { }
        if (was && reason != null && listener != null) listener.onClosed(reason);
    }
}
