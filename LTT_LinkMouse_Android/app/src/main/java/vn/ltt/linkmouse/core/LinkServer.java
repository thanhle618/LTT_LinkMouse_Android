package vn.ltt.linkmouse.core;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/** Máy chủ TCP nhận kết nối điều khiển từ LTT_LinkMouse trên Windows. */
public final class LinkServer {
    public interface Logger { void log(String line); }
    public interface ScreenSize { int width(); int height(); }

    /** Nơi nhận khung ảnh màn hình để gửi đi. Ném IOException khi đường truyền hỏng. */
    public interface FrameSink {
        void frame(byte[] jpeg, int length, int w, int h) throws IOException;
        /** flags: 1 = khung chính, 2 = cấu hình SPS/PPS. */
        void video(byte[] data, int length, int w, int h, int flags) throws IOException;
    }

    /** Thu âm thanh từ micro và gửi đi (PCM 16 bit, 16000 Hz, mono). */
    public interface AudioSink { void pcm(byte[] data, int length) throws IOException; }
    public interface AudioHost { String start(AudioSink sink); void stop(); }
    /** Tiếng nói từ máy điều khiển gửi sang (chế độ Giao tiếp), máy này phát ra loa. */
    public interface VoiceIn { void pcm(byte[] data); void stop(); }

    /** Chạm hai ngón do máy điều khiển gửi: s = {x1a,y1a,x2a,y2a,x1b,y1b,x2b,y2b} trong khung w x h. */
    public interface TouchHandler { void onTouch2(int[] s, int w, int h); }

    /** Lệnh mở ứng dụng/đường dẫn do máy điều khiển gửi ("app:gói" hoặc "url:https://..."). */
    public interface CommandHandler { void onCommand(String text); }
    private volatile CommandHandler commandHandler;
    public void setCommandHandler(CommandHandler h) { commandHandler = h; }

    private volatile AudioHost audioHost;
    private volatile TouchHandler touchHandler;
    public void setAudioHost(AudioHost h) { audioHost = h; }
    private volatile VoiceIn voiceIn;
    public void setVoiceIn(VoiceIn v) { voiceIn = v; }
    public void setTouchHandler(TouchHandler h) { touchHandler = h; }

    /** Máy này chia sẻ màn hình cho máy điều khiển. start trả về null nếu thành công, ngược lại là lý do bằng tiếng Việt. */
    public interface ScreenHost {
        /** h264 = máy điều khiển giải mã được H.264. Sau khi start thành công, codec() cho biết đang dùng "h264" hay "jpeg". */
        String start(int maxWidth, int quality, boolean h264, FrameSink sink);
        String codec();
        void requestKeyFrame();
        /** Trần số khung/giây (0 = mặc định), áp dụng cho lần start kế tiếp. */
        void setMaxFps(int fps);
        void stop();
    }

    private volatile FileTransfer.Receiver fileReceiver;
    private volatile OutputStream activeOut;
    private volatile Crypto.FrameCipher activeCipher;
    public void setFileReceiver(FileTransfer.Receiver r) { fileReceiver = r; }
    public boolean connected() { return activeOut != null; }

    /** Gửi clipboard sang máy đang điều khiển. */
    public void sendClipboard(String text) throws IOException {
        OutputStream o = activeOut;
        if (o == null) throw new IOException("Chưa có máy nào đang kết nối.");
        FileTransfer.sendClipboard(o, activeCipher, text);
    }

    /** Gửi tệp sang máy đang điều khiển (chạy trên luồng nền). */
    public void sendFile(String name, long length, InputStream in, FileTransfer.Progress p) throws IOException {
        OutputStream o = activeOut;
        if (o == null) throw new IOException("Chưa có máy nào đang kết nối.");
        FileTransfer.send(o, activeCipher, name, length, in, p);
    }

    private volatile ScreenHost screenHost;
    public void setScreenHost(ScreenHost h) { screenHost = h; }

    private final int port;
    private final String pin;
    private final String deviceName;
    private final ScreenSize screen;
    private final InputSink sink;
    private final Logger logger;
    private final AtomicBoolean busy = new AtomicBoolean(false);
    private final Map<Long, Long> seenStamps = new HashMap<>();
    private volatile boolean running;
    private ServerSocket server;
    private Thread acceptThread;
    private volatile Socket active;

    public LinkServer(int port, String pin, String deviceName, ScreenSize screen, InputSink sink, Logger logger) {
        if (pin == null || pin.length() < Crypto.MIN_PIN) throw new IllegalArgumentException("Mã ghép đôi cần ít nhất " + Crypto.MIN_PIN + " ký tự.");
        this.port = port; this.pin = pin; this.deviceName = deviceName; this.screen = screen; this.sink = sink; this.logger = logger;
    }

    public int port() { return server == null ? port : server.getLocalPort(); }

    public void start() throws IOException {
        server = new ServerSocket();
        server.setReuseAddress(true);
        server.bind(new InetSocketAddress(port));
        running = true;
        acceptThread = new Thread(new Runnable() { public void run() { acceptLoop(); } }, "ltt-accept");
        acceptThread.setDaemon(true);
        acceptThread.start();
    }

    public void stop() {
        running = false;
        try { if (server != null) server.close(); } catch (IOException ignored) { }
        Socket s = active;
        if (s != null) try { s.close(); } catch (IOException ignored) { }
    }

    private void log(String s) { if (logger != null) logger.log(s); }

    private void acceptLoop() {
        while (running) {
            try {
                final Socket client = server.accept();
                client.setTcpNoDelay(true);
                client.setSoTimeout(15000);
                Thread t = new Thread(new Runnable() { public void run() { session(client); } }, "ltt-session");
                t.setDaemon(true);
                t.start();
            } catch (SocketException e) {
                if (!running) break;
            } catch (IOException e) {
                if (running) log("!Lỗi mạng: " + e.getMessage());
            }
        }
    }

    private String checkHello(Msg hello) {
        if (hello.auth == null || hello.auth.isEmpty() || hello.stamp <= 0) return "Cần mã ghép đôi. Hãy đặt cùng mã ở mục BẢO MẬT trên máy tính.";
        long skew = Math.abs(System.currentTimeMillis() - Crypto.ticksToUnixMillis(hello.stamp));
        if (skew > 10 * 60 * 1000L) return "Đồng hồ hai máy lệch quá 10 phút. Hãy chỉnh lại giờ.";
        String expected = Crypto.helloAuth(pin, hello.machine, hello.stamp);
        if (!Crypto.fixedEquals(expected.getBytes(), hello.auth.toUpperCase().getBytes())) return "Sai mã ghép đôi.";
        synchronized (seenStamps) {
            long now = System.currentTimeMillis();
            seenStamps.values().removeIf(t -> now - t > 15 * 60 * 1000L);
            if (seenStamps.put(hello.stamp, now) != null) return "Gói xác thực đã dùng rồi.";
        }
        return null;
    }

    private void session(Socket client) {
        boolean owner = false;
        String machine = null;
        InputStream in;
        OutputStream out;
        try {
            in = client.getInputStream();
            out = client.getOutputStream();
            Msg hello = Wire.read(in, null);
            if (hello == null || !"HELLO4".equals(hello.type) || hello.machine == null || hello.machine.trim().isEmpty()) throw new IOException("Gói HELLO không hợp lệ.");
            machine = hello.machine;
            String deny = checkHello(hello);
            if (deny != null) {
                try { Thread.sleep(600); } catch (InterruptedException ignored) { }
                Msg busyMsg = new Msg("BUSY4"); busyMsg.text = deny;
                Wire.write(out, busyMsg, null);
                log("!Từ chối " + machine + ": " + deny);
                return;
            }
            if (!busy.compareAndSet(false, true)) {
                Msg busyMsg = new Msg("BUSY4"); busyMsg.text = "Điện thoại này đang được máy khác điều khiển.";
                Wire.write(out, busyMsg, null);
                log("!Từ chối " + machine + ": đang bận");
                return;
            }
            owner = true;
            Msg ok = new Msg("HELLO_OK4");
            ok.down = true; // đánh dấu: máy này là điện thoại Android
            ok.text = "V4.3"; ok.machine = deviceName; ok.width = screen.width(); ok.height = screen.height(); ok.monitorCount = 1;
            ok.auth = Crypto.serverProof(pin, hello.stamp, deviceName, hello.machine);
            Wire.write(out, ok, null);
            Crypto.FrameCipher cipher = Crypto.FrameCipher.create(pin, hello.stamp, hello.machine, false);
            String ip = client.getInetAddress().getHostAddress();
            active = client;
            activeCipher = cipher; activeOut = out;
            log("Kết nối: " + machine + " (" + ip + ")");
            sink.onConnected(machine, ip);
            startKeepAlive(client);
            loop(in, out, cipher);
        } catch (IOException | RuntimeException e) {
            if (running && owner) log("Mất kết nối: " + machine);
        } finally {
            if (owner) {
                active = null; activeOut = null; activeCipher = null;
                try { sink.onReset(); sink.onDisconnected(); } catch (RuntimeException ignored) { }
                busy.set(false);
                log("Đã ngắt: " + machine);
            }
            try { client.close(); } catch (IOException ignored) { }
        }
    }

    /**
     * Gửi gói UDP rất nhỏ về máy điều khiển liên tục khi đang kết nối. Wi-Fi của điện thoại sẽ không "ngủ" giữa các gói,
     * nên con trỏ không bị khựng theo nhịp 100 ms. Máy tính bỏ qua các gói này.
     */
    private void startKeepAlive(final Socket client) {
        final java.net.InetAddress peer = client.getInetAddress();
        Thread t = new Thread(new Runnable() { public void run() {
            java.net.DatagramSocket u = null;
            try {
                u = new java.net.DatagramSocket();
                byte[] b = new byte[]{0};
                java.net.DatagramPacket p = new java.net.DatagramPacket(b, 1, peer, port);
                while (running && active == client && !client.isClosed()) {
                    try { u.send(p); } catch (IOException ignored) { }
                    try { Thread.sleep(25); } catch (InterruptedException e) { return; }
                }
            } catch (IOException ignored) {
            } finally { if (u != null) u.close(); }
        } }, "ltt-keepalive");
        t.setDaemon(true);
        t.start();
    }

    private static int[] parseInts(String s, int n) {
        if (s == null) return null;
        String[] p = s.split(",");
        if (p.length != n) return null;
        int[] r = new int[n];
        try { for (int i = 0; i < n; i++) r[i] = Integer.parseInt(p[i].trim()); } catch (NumberFormatException e) { return null; }
        return r;
    }

    private String startScreen(ScreenHost h, Msg m, final OutputStream out, final Crypto.FrameCipher cipher) {
        int maxW = m.width <= 0 ? 720 : Math.max(240, Math.min(1440, m.width));
        int q = m.code <= 0 ? 55 : Math.max(20, Math.min(90, m.code));
        boolean h264 = m.text != null && m.text.contains("h264");
        h.setMaxFps(m.height > 0 ? Math.max(5, Math.min(60, m.height)) : 0);
        return h.start(maxW, q, h264, new FrameSink() {
            @Override public void frame(byte[] jpeg, int length, int w, int h2) throws IOException { Wire.writeFrame(out, w, h2, jpeg, length, cipher); }
            @Override public void video(byte[] data, int length, int w, int h2, int flags) throws IOException { Wire.writeVideo(out, flags, w, h2, data, length, cipher); }
        });
    }

    private void loop(InputStream in, OutputStream out, Crypto.FrameCipher cipher) throws IOException {
        FileTransfer.Incoming rx = new FileTransfer.Incoming(fileReceiver);
        try { loop2(in, out, cipher, rx); }
        finally { ScreenHost h = screenHost; if (h != null) h.stop(); AudioHost a = audioHost; if (a != null) a.stop(); VoiceIn v = voiceIn; if (v != null) v.stop(); rx.closeAll(); }
    }

    private void loop2(InputStream in, OutputStream out, Crypto.FrameCipher cipher, FileTransfer.Incoming rx) throws IOException {
        while (running) {
            Msg m = Wire.read(in, cipher);
            if (m == null || m.type == null) return;
            switch (m.type) {
                case "PING": {
                    Msg pong = new Msg("PONG"); pong.stamp = m.stamp;
                    Wire.write(out, pong, cipher);
                    break;
                }
                case "INPUT_MOUSE": {
                    int wheel = 0;
                    if (m.text != null) { try { wheel = Integer.parseInt(m.text.trim()); } catch (NumberFormatException ignored) { } }
                    sink.onMouse(m.x, m.y, m.code, m.down, Math.max(1, m.width), Math.max(1, m.height), wheel);
                    break;
                }
                case "INPUT_REL": {
                    int wheel = 0;
                    if (m.text != null) { try { wheel = Integer.parseInt(m.text.trim()); } catch (NumberFormatException ignored) { } }
                    sink.onRelative(Math.max(-2000, Math.min(2000, m.x)), Math.max(-2000, Math.min(2000, m.y)), m.code, m.down, wheel);
                    break;
                }
                case "INPUT_KEY": sink.onKey(m.code, m.down); break;
                case "INPUT_TEXT": if (m.text != null && m.text.length() <= 2000) sink.onText(m.text); break;
                case "RESET_INPUT": sink.onReset(); break;
                case "SCREEN_START": {
                    ScreenHost h = screenHost;
                    String err = h == null ? "Máy này chưa hỗ trợ chia sẻ màn hình." : startScreen(h, m, out, cipher);
                    Msg r = new Msg(err == null ? "SCREEN_OK" : "SCREEN_DENIED");
                    r.text = err == null ? h.codec() : err;
                    Wire.write(out, r, cipher);
                    break;
                }
                case "SCREEN_STOP": { ScreenHost h = screenHost; if (h != null) h.stop(); break; }
                case "SCREEN_KEY": { ScreenHost h = screenHost; if (h != null) h.requestKeyFrame(); break; }
                case "AUDIO_START": {
                    AudioHost a = audioHost;
                    String err = a == null ? "Máy này chưa hỗ trợ chuyển âm thanh." : a.start(new AudioSink() {
                        @Override public void pcm(byte[] d, int len) throws IOException { Wire.writeAudio(out, d, len, cipher); }
                    });
                    Msg r = new Msg(err == null ? "AUDIO_OK" : "AUDIO_DENIED");
                    r.text = err;
                    Wire.write(out, r, cipher);
                    break;
                }
                case "AUDIO_STOP": { AudioHost a = audioHost; if (a != null) a.stop(); break; }
                case "AUDIO_FRAME": { VoiceIn v = voiceIn; if (v != null && m.data != null) v.pcm(m.data); break; }
                case "INPUT_TOUCH2": {
                    TouchHandler t = touchHandler;
                    int[] s = parseInts(m.text, 8);
                    if (t != null && s != null) t.onTouch2(s, Math.max(1, m.width), Math.max(1, m.height));
                    break;
                }
                case "CLIPBOARD_TEXT": if (m.text != null && m.text.length() <= 500000) sink.onClipboard(m.text); break;
                case "OPEN_CMD": { CommandHandler ch = commandHandler; if (ch != null && m.text != null && m.text.length() <= 1000) ch.onCommand(m.text); break; }
                case "TEXT_MSG": if (m.text != null && m.text.length() <= 500) sink.onMessage(m.text); break;
                case "STAT_REQ": case "APP_LIST_REQ": case "APP_RUN": case "POWER": {
                    Msg r = new Msg("CMD_RESULT");
                    r.stamp = m.stamp; r.machine = deviceName; r.down = false; r.text = "Điện thoại không hỗ trợ lệnh này.";
                    Wire.write(out, r, cipher);
                    break;
                }
                default: rx.handle(m); break;
            }
        }
    }
}
