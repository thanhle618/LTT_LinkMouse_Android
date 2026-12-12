package vn.ltt.linkmouse;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.util.DisplayMetrics;
import android.view.WindowManager;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import vn.ltt.linkmouse.core.Discovery;
import vn.ltt.linkmouse.core.InputSink;
import vn.ltt.linkmouse.core.LinkServer;

/** Dịch vụ nền: nghe kết nối điều khiển và trả lời tín hiệu LAN. */
public class LinkService extends Service {
    private static final String CHANNEL = "ltt_link";
    static volatile boolean running;
    static volatile String connectedMachine;
    static volatile String error;
    private static final List<String> LOG = new ArrayList<>();

    private final Handler main = new Handler(Looper.getMainLooper());
    static volatile LinkService instance;
    static volatile boolean streaming;

    /** Cách gửi tệp/clipboard sang máy đang điều khiển; null nếu chưa có máy nào kết nối. */
    static Transfers.Sender sender() {
        LinkService s = instance;
        if (s == null || s.server == null || !s.server.connected()) return null;
        final LinkServer sv = s.server;
        return new Transfers.Sender() {
            public void file(String name, long length, java.io.InputStream in, vn.ltt.linkmouse.core.FileTransfer.Progress p) throws IOException { sv.sendFile(name, length, in, p); }
            public void clip(String text) throws IOException { sv.sendClipboard(text); }
        };
    }

    static boolean hasProjection() { LinkService s = instance; return s != null && s.caster != null && s.caster.hasProjection(); }
    private ScreenCaster caster;
    static ScreenCaster casterNow() { LinkService s = instance; return s == null ? null : s.caster; }
    private AudioStreamer audio;
    private ClipboardManager.OnPrimaryClipChangedListener clipWatch;
    private LinkServer server;
    private Discovery discovery;
    private WifiManager.MulticastLock multicast;
    private WifiManager.WifiLock wifiLock;
    private PowerManager.WakeLock wakeLock;

    /** ScreenCaster báo đang/ngừng chia sẻ để đổi nội dung thông báo. */
    static void screenStateChanged(boolean on) {
        streaming = on;
        PhoneInputService pis = PhoneInputService.instance;
        if (pis != null) pis.cursorForStreaming(on);
        LinkService s = instance;
        if (s != null) s.main.post(new Runnable() { public void run() { LinkService t = instance; if (t != null) t.refreshNotice(); } });
    }

    private void refreshNotice() {
        if (connectedMachine == null) return;
        updateNotification(streaming ? "Đang chia sẻ màn hình cho " + connectedMachine : "Đang bị điều khiển bởi " + connectedMachine);
    }

    /** Android (hoặc người dùng) thu hồi quyền chia sẻ màn hình giữa chừng: làm mới thông báo để nút cấp quyền hiện lại. */
    static void projectionLost() {
        final LinkService s = instance;
        if (s == null) return;
        s.main.post(new Runnable() { public void run() {
            LinkService t = instance;
            if (t != null) t.updateNotification(t.connectedMachine == null ? "Đang chờ kết nối" : "Đang bị điều khiển bởi " + t.connectedMachine);
        } });
    }

    static synchronized List<String> logLines() { return new ArrayList<>(LOG); }

    /** Dòng bắt đầu bằng "!" là lỗi, hiển thị màu đỏ. */
    static synchronized void addLog(String s) {
        String time = new java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(new java.util.Date());
        LOG.add(time + "  " + s);
        while (LOG.size() > 12) LOG.remove(0);
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    private final LinkServer.ScreenSize screen = new LinkServer.ScreenSize() {
        @Override public int width() { return size()[0]; }
        @Override public int height() { return size()[1]; }
    };

    private int[] size() {
        DisplayMetrics dm = new DisplayMetrics();
        ((WindowManager) getSystemService(WINDOW_SERVICE)).getDefaultDisplay().getRealMetrics(dm);
        return new int[]{dm.widthPixels, dm.heightPixels};
    }

    private final InputSink sink = new InputSink() {
        @Override public void onMouse(int x, int y, int code, boolean down, int w, int h, int wheel) {
            PhoneInputService s = PhoneInputService.instance;
            if (s != null) s.onMouse(x, y, code, down, w, h, wheel);
        }
        @Override public void onRelative(int dx, int dy, int code, boolean down, int wheel) {
            PhoneInputService s = PhoneInputService.instance;
            if (s != null) s.onRelative(dx, dy, code, down, wheel);
        }
        @Override public void onKey(int vk, boolean down) { PhoneInputService s = PhoneInputService.instance; if (s != null) s.onKey(vk, down); }
        @Override public void onText(String text) { PhoneInputService s = PhoneInputService.instance; if (s != null) s.onText(text); }
        @Override public void onReset() { PhoneInputService s = PhoneInputService.instance; if (s != null) s.onReset(); }
        @Override public void onClipboard(final String text) { Transfers.setClipboard(LinkService.this, text); }
        @Override public void onMessage(final String text) { main.post(new Runnable() { public void run() { postMessageNotification(text); } }); }
        @Override public void onConnected(String machine, String ip) {
            connectedMachine = machine;
            if (PhoneInputService.instance == null) addLog("!Chưa bật Trợ năng nên chưa nhận được thao tác.");
            PhoneInputService s = PhoneInputService.instance;
            if (s != null) s.onConnected(machine, ip);
            updateNotification("Đang bị điều khiển bởi " + machine);
        }
        @Override public void onDisconnected() {
            connectedMachine = null;
            PhoneInputService s = PhoneInputService.instance;
            if (s != null) s.onDisconnected();
            updateNotification("Đang chờ kết nối");
        }
    };

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && "STOP".equals(intent.getAction())) { new Prefs(this).wantRunning(false); stopSelf(); return START_NOT_STICKY; }
        // Android 8+ bắt buộc gọi startForeground sau startForegroundService, kể cả khi sắp dừng ngay (nếu không app bị crash).
        try { startForegroundCompat(); } catch (RuntimeException e) { new Prefs(this).wantRunning(false); stopSelf(); return START_NOT_STICKY; }
        if (!AppLicense.allowed(this)) { new Prefs(this).wantRunning(false); stopSelf(); return START_NOT_STICKY; }
        if (!running) startEngine();
        if (intent != null && "PROJECTION".equals(intent.getAction())) handleProjection(intent);
        return START_STICKY;
    }

    /** Nhận kết quả hộp thoại cấp quyền chụp màn hình. Phải chuyển sang loại dịch vụ mediaProjection trước khi lấy MediaProjection. */
    private void handleProjection(Intent intent) {
        try {
            startForegroundCompat();
            // Android 14+: phải chuyển sang loại dịch vụ mediaProjection TRƯỚC khi gọi getMediaProjection, nếu không bị SecurityException.
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(1, buildNotification("Đang chờ kết nối"), fgTypes() | ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
            }
            android.media.projection.MediaProjectionManager mpm = (android.media.projection.MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);
            Intent data = intent.getParcelableExtra("data");
            android.media.projection.MediaProjection mp = mpm.getMediaProjection(intent.getIntExtra("code", 0), data);
            if (caster == null) caster = new ScreenCaster(this);
            caster.setProjection(mp);
            if (server != null) server.setScreenHost(caster);
            updateNotification(connectedMachine == null ? "Đang chờ kết nối" : "Đang bị điều khiển bởi " + connectedMachine); // ẩn nút "CHIA SẺ MÀN HÌNH"
            addLog("Đã cho phép chia sẻ màn hình");
        } catch (RuntimeException e) {
            addLog("!Không bật được chia sẻ màn hình: " + e.getMessage());
        }
    }

    private void startEngine() {
        final Prefs prefs = new Prefs(this);
        error = null;
        try {
            WifiManager wifi = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
            multicast = wifi.createMulticastLock("ltt-multicast");
            multicast.setReferenceCounted(false);
            multicast.acquire();
            wifiLock = wifi.createWifiLock(Build.VERSION.SDK_INT >= 29 ? WifiManager.WIFI_MODE_FULL_LOW_LATENCY : WifiManager.WIFI_MODE_FULL_HIGH_PERF, "ltt-wifi");
            wifiLock.setReferenceCounted(false);
            wifiLock.acquire();
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ltt:link");
            wakeLock.setReferenceCounted(false);
            wakeLock.acquire();
        } catch (RuntimeException e) {
            addLog("!Không giữ được khóa Wi-Fi: " + e.getMessage());
        }
        try {
            server = new LinkServer(prefs.port(), prefs.pin(), prefs.name(), screen, sink, new LinkServer.Logger() {
                @Override public void log(String line) { addLog(line); }
            });
            server.setFileReceiver(Transfers.receiver(this));
            // Android 9 trở xuống đọc được clipboard cả khi chạy nền; Android 10+ trả về rỗng và bị bỏ qua.
            clipWatch = new ClipboardManager.OnPrimaryClipChangedListener() {
                public void onPrimaryClipChanged() { Transfers.autoSend(LinkService.this, sender()); }
            };
            try { ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).addPrimaryClipChangedListener(clipWatch); } catch (RuntimeException ignored) { }
            audio = new AudioStreamer(this);
            server.setAudioHost(audio);
            server.setVoiceIn(new LinkServer.VoiceIn() {
                private AudioPlayer player;
                public synchronized void pcm(byte[] d) {
                    if (player == null) {
                        // Kiểu VOICE_COMMUNICATION có thể bị Android tự định tuyến ra loa nghe (tai), rất nhỏ, tưởng như không có tiếng.
                        // Ép chế độ gọi + bật loa ngoài để chắc chắn phát ra loa chính.
                        forceSpeaker(true);
                        player = new AudioPlayer(true);
                        addLog("Đang nhận giọng nói từ máy điều khiển.");
                    }
                    player.push(d);
                }
                public synchronized void stop() { if (player != null) { player.release(); player = null; forceSpeaker(false); } }
            });
            server.setTouchHandler(new LinkServer.TouchHandler() {
                public void onTouch2(int[] s, int w, int h) { PhoneInputService p = PhoneInputService.instance; if (p != null) p.onTouch2(s, w, h); }
            });
            server.setCommandHandler(new LinkServer.CommandHandler() {
                public void onCommand(String text) { PhoneInputService.open(text); }
            });
            if (caster != null && caster.hasProjection()) server.setScreenHost(caster);
            server.start();
            instance = this;
            discovery = new Discovery(prefs.port(), prefs.name(), screen);
            discovery.start();
            running = true;
            addLog("Đã bật kết nối");
            updateNotification("Đang chờ kết nối");
            LttTileService.refresh(this);
        } catch (IOException | RuntimeException e) {
            error = e.getMessage();
            addLog("!Không bật được: " + e.getMessage());
            stopEngine();
            stopSelf();
        }
    }

    /** Ép phát âm thanh "Giao tiếp" (giọng nói máy điều khiển) ra loa ngoài thay vì loa nghe/tai rất nhỏ. */
    private void forceSpeaker(boolean on) {
        try {
            android.media.AudioManager am = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
            if (am == null) return;
            if (on) { am.setMode(android.media.AudioManager.MODE_IN_COMMUNICATION); am.setSpeakerphoneOn(true); }
            else { am.setSpeakerphoneOn(false); am.setMode(android.media.AudioManager.MODE_NORMAL); }
        } catch (RuntimeException ignored) { }
    }

    private void stopEngine() {
        running = false;
        LttTileService.refresh(this);
        streaming = false; instance = null;
        if (caster != null) { caster.release(); caster = null; }
        if (audio != null) { audio.stop(); audio = null; }
        forceSpeaker(false);
        if (clipWatch != null) { try { ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).removePrimaryClipChangedListener(clipWatch); } catch (RuntimeException ignored) { } clipWatch = null; }
        connectedMachine = null;
        if (server != null) { server.stop(); server = null; }
        if (discovery != null) { discovery.stop(); discovery = null; }
        try { if (multicast != null && multicast.isHeld()) multicast.release(); } catch (RuntimeException ignored) { }
        try { if (wifiLock != null && wifiLock.isHeld()) wifiLock.release(); } catch (RuntimeException ignored) { }
        try { if (wakeLock != null && wakeLock.isHeld()) wakeLock.release(); } catch (RuntimeException ignored) { }
    }

    @Override public void onDestroy() {
        stopEngine();
        super.onDestroy();
    }

    private Notification buildNotification(String text) {
        Intent open = new Intent(this, MainActivity.class);
        PendingIntent pi = PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Intent stop = new Intent(this, LinkService.class).setAction("STOP");
        PendingIntent sp = PendingIntent.getService(this, 1, stop, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, CHANNEL) : new Notification.Builder(this);
        b.setContentTitle("LTT LinkMouse").setContentText(text).setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
                .setContentIntent(pi).setOngoing(true).addAction(new Notification.Action.Builder(android.R.drawable.ic_menu_close_clear_cancel, "TẮT", sp).build());
        // Chưa cấp quyền chia sẻ màn hình (hoặc Android/hệ thống vừa thu hồi): thêm nút cấp quyền ngay trên thông báo,
        // bấm là hiện thẳng hộp thoại hệ thống, khỏi phải mở app. Tự ẩn đi khi đã có quyền.
        if (caster == null || !caster.hasProjection()) {
            Intent grant = new Intent(this, ProjectionActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            PendingIntent gp = PendingIntent.getActivity(this, 2, grant, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            b.addAction(new Notification.Action.Builder(android.R.drawable.ic_menu_share, "CHIA SẺ MÀN HÌNH", gp).build());
        }
        return b.build();
    }

    /** Loại dịch vụ nền hợp lệ ở thời điểm này (Android 14 từ chối loại mà điều kiện chưa đủ). */
    private int fgTypes() {
        int t = 0;
        if (Build.VERSION.SDK_INT >= 29) {
            t = ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE;
            if (caster != null && caster.hasProjection()) t |= ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION;
            if (Build.VERSION.SDK_INT >= 30 && AudioStreamer.permitted(this)) t |= ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE;
        }
        return t;
    }

    private void startForegroundCompat() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "Kết nối điều khiển", NotificationManager.IMPORTANCE_LOW);
            ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).createNotificationChannel(ch);
        }
        Notification n = buildNotification("Đang khởi động…");
        if (Build.VERSION.SDK_INT >= 29) {
            // Chạy lại từ nền (Android 12+) có thể bị từ chối loại micro/chụp màn hình: lùi về loại cơ bản để dịch vụ vẫn sống.
            try { startForeground(1, n, fgTypes()); }
            catch (RuntimeException e) { startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE); }
        } else startForeground(1, n);
    }

    private void updateNotification(String text) {
        try { ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(1, buildNotification(text)); } catch (RuntimeException ignored) { }
    }

    /** Tin nhắn chữ gửi từ máy điều khiển (mục "Gửi tin" trong Thêm): hiện như một thông báo riêng, tự đóng được. */
    private void postMessageNotification(String text) {
        try {
            String from = connectedMachine == null ? "máy điều khiển" : connectedMachine;
            Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, CHANNEL) : new Notification.Builder(this);
            b.setContentTitle("Tin nhắn từ " + from).setContentText(text).setSmallIcon(android.R.drawable.ic_dialog_email)
                    .setAutoCancel(true).setOngoing(false);
            if (Build.VERSION.SDK_INT >= 24) b.setStyle(new Notification.BigTextStyle().bigText(text));
            ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(2, b.build());
            addLog("Tin nhắn từ " + from + ": " + text);
        } catch (RuntimeException ignored) { }
    }
}
