package vn.ltt.linkmouse;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;

import java.util.concurrent.atomic.AtomicReference;

import vn.ltt.linkmouse.core.LinkClient;

/**
 * Lớp phủ trong suốt phía trên video: nhận chạm, hiện thông báo, và vẽ ảnh JPEG khi máy kia không dùng H.264.
 * Một ngón = nút trái chuột trên máy kia (chạm là nhấp, giữ, kéo là vuốt theo thời gian thực).
 * Hai ngón = hai nét cảm ứng gửi theo từng đoạn ngắn: chụm/mở để phóng to/thu nhỏ, vuốt song song để cuộn.
 */
final class RemoteScreenView extends View {
    interface Events { void onDenied(String reason); void onFirstFrame(); void onNotice(String text); }

    /** Nơi nhận video/âm thanh để giải mã (RemoteScreen). Được gọi trên luồng mạng. */
    interface MediaOut { void video(byte[] d, int w, int h, int flags); void audio(byte[] pcm); void codec(String c); }

    private volatile LinkClient client;
    private final Events events;
    private final MediaOut media;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG), text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF dst = new RectF();
    private final AtomicReference<byte[]> pending = new AtomicReference<>();
    private final Object decodeLock = new Object();
    private Bitmap bmp;
    private int fw, fh;
    private volatile boolean videoMode;
    private String message = "Đang chờ hình từ điện thoại kia…";
    private boolean gotFrame, running = true;

    // ---- Chất lượng: 480/720/1080 tự nhảy theo mạng; 1440 chỉ dùng khi người dùng tự chọn (không tự nhảy lên tới đó) ----
    static final int[] TIER_W = {480, 720, 1080, 1440}, TIER_Q = {45, 55, 65, 70};
    static final int MAX_AUTO_TIER = 2; // 1080: trần cao nhất khi để tự động, không tính 1440
    private int tier = 2; // mặc định 1080 (chất lượng cao)
    private int pinnedTier = MAX_AUTO_TIER; // bậc trần khi mạng tốt: bằng tier đã ghim nếu người dùng chọn, MAX_AUTO_TIER nếu để tự động
    private boolean pinned; // người dùng đã bấm một hàng chất lượng cụ thể (giữ cố định, chỉ hạ khi bắt buộc)
    private int maxWidth = TIER_W[tier], quality = TIER_Q[tier];
    private boolean allowH264 = !new Prefs(getContext()).bool("jpegOnly", false);
    private boolean audioOn;
    private int weakStreak, goodStreak;
    private final Runnable netCheck = new Runnable() { public void run() { checkNetwork(); if (running) ui.postDelayed(this, 3000); } };

    // trạng thái chạm
    private boolean touching, downSent, two, ignoring;
    private float downX, downY;
    private final int[] pt = new int[2];
    private float s1x, s1y, s2x, s2y; // vị trí hai ngón ở lần gửi gần nhất (toạ độ View)
    private long lastSeg;
    private int slop;

    private final Runnable flushDown = new Runnable() { public void run() { flushDown(); } };

    interface TierListener { void onAutoTier(int tier); }
    private TierListener tierListener;
    void setTierListener(TierListener l) { tierListener = l; }

    private int fps; // 0 = mặc định của máy kia (30); 15 khi mạng giật
    private volatile boolean paused;

    /** Tạm dừng nhận hình (máy kia ngừng chụp/mã hóa). */
    void pause() { paused = true; LinkClient c = client; if (c != null) c.stopScreen(); }

    /** Nhận hình lại, máy kia gửi ngay khung chính mới. */
    void resume() { paused = false; LinkClient c = client; if (c != null) c.startScreen(maxWidth, quality, allowH264, fps); }

    RemoteScreenView(Context c, LinkClient client, Events events, MediaOut media, int startTier, boolean pin) {
        super(c);
        this.events = events;
        this.media = media;
        if (startTier >= 0) {
            tier = Math.min(startTier, pin ? TIER_W.length - 1 : MAX_AUTO_TIER);
            maxWidth = TIER_W[tier]; quality = TIER_Q[tier];
            if (pin) { pinned = true; pinnedTier = tier; }
        }
        slop = Ui.dp(c, 8);
        text.setColor(Color.rgb(150, 160, 175));
        text.setTextAlign(Paint.Align.CENTER);
        text.setTextSize(Ui.dp(c, 15));
        Thread t = new Thread(new Runnable() { public void run() { decodeLoop(); } }, "ltt-decode");
        t.setDaemon(true);
        t.start();
        attach(client);
        ui.postDelayed(netCheck, 4000);
    }

    /** Thông báo ngắn cho người dùng (dùng cho cảnh báo màn đen từ RemoteScreen). */
    void notice(final String text) { ui.post(new Runnable() { public void run() { if (events != null) events.onNotice(text); } }); }

    /** Gắn (hoặc gắn lại sau khi nối lại mạng) kết nối và xin máy kia gửi hình. */
    void attach(LinkClient c) {
        client = c;
        gotFrame = false;
        c.setScreenListener(new LinkClient.ScreenListener() {
            @Override public void onFrame(byte[] jpeg, int w, int h) { jpegCount++; byteCount += jpeg.length; pending.set(jpeg); synchronized (decodeLock) { decodeLock.notifyAll(); } }
            @Override public void onVideo(byte[] d, int w, int h, int flags) {
                videoMode = true; videoCount++; byteCount += d.length;
                boolean changed = fw != w || fh != h;
                fw = w; fh = h;
                media.video(d, w, h, flags);
                if (!gotFrame || changed) ui.post(new Runnable() { public void run() { markFrame(); } });
            }
            @Override public void onAudio(byte[] pcm) { media.audio(pcm); }
            @Override public void onDenied(final String reason) {
                ui.post(new Runnable() { public void run() { message = reason; invalidate(); if (events != null) events.onDenied(reason); } });
            }
            @Override public void onAudioDenied(final String reason) {
                audioOn = false;
                ui.post(new Runnable() { public void run() { if (events != null) events.onNotice(reason); } });
            }
            @Override public void onStarted(String codec) { videoMode = "h264".equals(codec); media.codec(codec); }
        });
        c.startScreen(maxWidth, quality, allowH264, fps);
        if (audioOn) c.startAudio();
    }

    private void markFrame() {
        if (!gotFrame) { gotFrame = true; if (events != null) events.onFirstFrame(); }
        invalidate();
        View p = (View) getParent();
        if (p != null) p.requestLayout();
    }

    /** Người dùng bấm hẳn một hàng chất lượng cụ thể (vd "Video 720"): ghim lại, mạng tốt sẽ không tự vượt lên trên mức này. */
    void choosePreset(int tierIndex, boolean h264) {
        pinned = true; pinnedTier = tierIndex;
        applyTier(tierIndex, h264);
    }

    /** Người dùng chỉ đổi kiểu (video/ảnh) ở dòng "Chế độ": bỏ ghim, độ phân giải lại tự nhảy theo mạng (tối đa 1080; 1440 chỉ dùng khi tự chọn hẳn). */
    void chooseMode(boolean h264) {
        pinned = false; pinnedTier = MAX_AUTO_TIER;
        applyTier(Math.min(tier, MAX_AUTO_TIER), h264);
    }

    private void applyTier(int tierIndex, boolean h264) {
        tier = Math.max(0, Math.min(TIER_W.length - 1, tierIndex));
        maxWidth = TIER_W[tier]; quality = TIER_Q[tier]; allowH264 = h264;
        weakStreak = 0; goodStreak = 0;
        LinkClient c = client;
        if (c != null) c.startScreen(maxWidth, quality, allowH264, fps);
    }

    /** Giữ cho các lời gọi cũ (tương thích): đặt thẳng độ phân giải/chất lượng mà không đổi cờ ghim. */
    void setQuality(int maxW, int q) {
        maxWidth = maxW; quality = q;
        LinkClient c = client;
        if (c != null) c.startScreen(maxW, q, allowH264, fps);
    }

    /** Mức tín hiệu 1 (yếu nhất, đỏ) .. 5 (tốt nhất), ước lượng từ độ trễ khứ hồi PING/PONG gần nhất. -1 nếu chưa đo được. */
    int signalLevel() {
        LinkClient c = client;
        int rtt = c == null ? -1 : c.rttMs();
        if (rtt < 0) return -1;
        if (rtt < 80) return 5;
        if (rtt < 160) return 4;
        if (rtt < 320) return 3;
        if (rtt < 600) return 2;
        return 1;
    }

    /** Gọi mỗi ~3 giây: tự giảm bậc khi mạng yếu liên tục, tự tăng lại (tối đa tới mức đã ghim, hoặc 1080 nếu để tự động) khi mạng tốt liên tục. */
    private void checkNetwork() {
        if (paused) return;
        if (!videoMode) return; // chế độ ảnh JPEG tự co chất lượng riêng theo kích thước gói, không cần bậc này
        int lvl = signalLevel();
        if (lvl < 0) return;
        if (lvl <= 2) {
            goodStreak = 0;
            weakStreak++;
            if (weakStreak >= 2) {
                weakStreak = 0;
                if (fps == 0 || fps > 15) {
                    // Bước nhẹ trước: giảm số khung/giây, giữ nguyên độ nét.
                    fps = 15;
                    LinkClient c = client;
                    if (c != null) c.startScreen(maxWidth, quality, allowH264, fps);
                    notice("Mạng giật, tạm giảm còn 15 khung/giây.");
                } else if (tier > 0) {
                    int newTier = tier - 1;
                    applyTierKeepPin(newTier);
                    notice("Mạng yếu, tạm giảm xuống " + tierName(newTier) + " cho mượt.");
                }
            }
        } else if (lvl >= 4) {
            weakStreak = 0;
            goodStreak++;
            int ceiling = pinned ? pinnedTier : MAX_AUTO_TIER; // đã ghim 1440 thì mạng tốt trở lại sẽ hồi về đúng mức đã chọn; để tự động thì trần vẫn là 1080
            if (goodStreak >= 4 && fps != 0) {
                goodStreak = 0;
                fps = 0;
                LinkClient c = client;
                if (c != null) c.startScreen(maxWidth, quality, allowH264, fps);
                notice("Mạng ổn định, trả lại 30 khung/giây.");
            } else if (goodStreak >= 4 && tier < ceiling) {
                goodStreak = 0;
                int newTier = tier + 1;
                applyTierKeepPin(newTier);
                notice("Mạng ổn định, tăng lại lên " + tierName(newTier) + ".");
            }
        } else { weakStreak = 0; goodStreak = 0; }
    }

    /** Như applyTier nhưng giữ nguyên cờ pinned/pinnedTier (dùng cho bước tự nhảy, không phải người dùng chọn tay). */
    private void applyTierKeepPin(int tierIndex) {
        tier = Math.max(0, Math.min(TIER_W.length - 1, tierIndex));
        TierListener tl = tierListener;
        if (tl != null && !pinned) tl.onAutoTier(tier);
        maxWidth = TIER_W[tier]; quality = TIER_Q[tier];
        LinkClient c = client;
        if (c != null) c.startScreen(maxWidth, quality, allowH264, fps);
    }

    private static String tierName(int t) { return t == 0 ? "480" : t == 1 ? "720" : t == 2 ? "1080" : "1440"; }
    int tier() { return tier; }
    boolean pinned() { return pinned; }
    boolean allowH264() { return allowH264; }

    /** Bộ giải mã H.264 lỗi: xin máy kia chuyển sang ảnh JPEG. */
    void fallbackToJpeg() { fallbackToJpeg("Máy này không giải mã được video, chuyển sang ảnh."); }

    void fallbackToJpeg(final String notice) {
        allowH264 = false; videoMode = false;
        LinkClient c = client;
        if (c != null) c.startScreen(maxWidth, quality, false, fps);
        ui.post(new Runnable() { public void run() { if (events != null) events.onNotice(notice); } });
    }

    /** Quay lại video H.264 sau khi đã tắt chế độ ảnh (áp dụng từ lần kết nối sau). */
    void restoreVideo() { allowH264 = true; ui.post(new Runnable() { public void run() { if (events != null) events.onNotice("Sẽ dùng video ở lần kết nối sau."); } }); }

    /** Bộ giải mã cần khung chính mới. */
    void requestKey() { LinkClient c = client; if (c != null) c.requestKeyFrame(); }

    private volatile int jpegCount, videoCount;
    private volatile long byteCount;

    long frames() { return (long) videoCount + jpegCount; }
    long bytes() { return byteCount; }
    int rtt() { LinkClient c = client; return c == null ? -1 : c.rttMs(); }
    String tierLabel() { return tierName(tier) + (videoMode ? "" : " ảnh"); }

    /** Ảnh JPEG hiện tại (chế độ ảnh), null nếu đang ở chế độ video. */
    Bitmap currentBitmap() { return bmp; }

    String info() {
        int lvl = signalLevel();
        LinkClient c = client;
        return "Chế độ: " + (videoMode ? "video H.264" : "ảnh JPEG") + " (" + tierName(tier) + (pinned ? ", đã ghim" : ", tự động") + ")"
                + "\nKích thước hình máy kia: " + fw + " x " + fh
                + "\nĐã nhận: " + videoCount + " khung video, " + jpegCount + " ảnh JPEG"
                + "\nĐộ trễ mạng: " + (c == null || c.rttMs() < 0 ? "chưa đo được" : c.rttMs() + " ms") + (lvl > 0 ? ", mức tín hiệu " + lvl + "/5" : "");
    }

    private VoiceMic voice;

    /** Bật/tắt Giao tiếp: nghe âm thanh máy kia, và nếu đã có quyền micro thì nói được sang máy kia. */
    void setAudio(boolean on) {
        audioOn = on;
        LinkClient c = client;
        if (c == null) return;
        if (on) c.startAudio(); else c.stopAudio();
        stopVoice();
        if (on && AudioStreamer.permitted(getContext())) { VoiceMic v = new VoiceMic(c); if (v.ok()) voice = v; }
    }

    private void stopVoice() { VoiceMic v = voice; voice = null; if (v != null) v.stop(); }

    boolean talkOn() { return voice != null; }

    boolean audioOn() { return audioOn; }
    boolean videoMode() { return videoMode; }

    void release() {
        running = false;
        ui.removeCallbacks(flushDown);
        ui.removeCallbacks(netCheck);
        synchronized (decodeLock) { decodeLock.notifyAll(); }
        stopVoice();
        LinkClient c = client;
        if (c != null) { c.setScreenListener(null); c.stopScreen(); if (audioOn) c.stopAudio(); }
    }

    /** Vùng trên View mà hình máy kia chiếm (giữ đúng tỉ lệ, canh giữa). */
    RectF contentRect() { layoutRect(); return new RectF(dst); }

    int frameW() { return fw; }
    int frameH() { return fh; }

    private void decodeLoop() {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inPreferredConfig = Bitmap.Config.RGB_565;
        while (running) {
            byte[] j = pending.getAndSet(null);
            if (j == null) {
                synchronized (decodeLock) { try { decodeLock.wait(500); } catch (InterruptedException e) { return; } }
                continue;
            }
            Bitmap b = null;
            try { b = BitmapFactory.decodeByteArray(j, 0, j.length, o); } catch (RuntimeException ignored) { }
            if (b == null) continue;
            final Bitmap nb = b;
            post(new Runnable() {
                public void run() {
                    Bitmap old = bmp;
                    bmp = nb; fw = nb.getWidth(); fh = nb.getHeight();
                    if (old != null && old != nb) old.recycle();
                    markFrame();
                }
            });
        }
    }

    private void layoutRect() {
        float vw = getWidth(), vh = getHeight();
        if (fw == 0 || fh == 0) { dst.set(0, 0, vw, vh); return; }
        float s = Math.min(vw / fw, vh / fh);
        float w = fw * s, h = fh * s;
        dst.set((vw - w) / 2f, (vh - h) / 2f, (vw + w) / 2f, (vh + h) / 2f);
    }

    @Override protected void onDraw(Canvas canvas) {
        // Chế độ video: không vẽ gì để thấy video bên dưới. Không dùng PorterDuff.CLEAR vì trên giao diện tăng tốc phần cứng
        // nó xóa luôn cả khung video đã vẽ bên dưới, làm hình đen dù thao tác chạm vẫn chạy.
        if (videoMode && gotFrame) return;
        if (bmp == null) {
            canvas.drawColor(Color.BLACK);
            float y = getHeight() / 2f - Ui.dp(getContext(), 20);
            for (String line : wrap(message, getWidth() - Ui.dp(getContext(), 40))) { canvas.drawText(line, getWidth() / 2f, y, text); y += text.getTextSize() * 1.4f; }
            return;
        }
        canvas.drawColor(Color.BLACK);
        layoutRect();
        canvas.drawBitmap(bmp, null, dst, paint);
    }

    private java.util.List<String> wrap(String s, float width) {
        java.util.List<String> out = new java.util.ArrayList<>();
        for (String para : s.split("\n")) {
            StringBuilder cur = new StringBuilder();
            for (String word : para.split(" ")) {
                String t = cur.length() == 0 ? word : cur + " " + word;
                if (text.measureText(t) > width && cur.length() > 0) { out.add(cur.toString()); cur = new StringBuilder(word); }
                else { cur = new StringBuilder(t); }
            }
            out.add(cur.toString());
        }
        return out;
    }

    /** Đổi toạ độ trên View thành toạ độ trong khung hình của máy kia, ghi vào pt. */
    private void map(float x, float y) {
        float px = (x - dst.left) / Math.max(1f, dst.width()) * fw;
        float py = (y - dst.top) / Math.max(1f, dst.height()) * fh;
        pt[0] = Math.max(0, Math.min(fw - 1, (int) px));
        pt[1] = Math.max(0, Math.min(fh - 1, (int) py));
    }

    private void flushDown() {
        LinkClient c = client;
        if (c == null || !touching || downSent || two) return;
        downSent = true;
        map(downX, downY);
        c.touchButton(pt[0], pt[1], fw, fh, true);
    }

    /** Gửi đoạn chuyển động của hai ngón từ vị trí gửi lần trước tới vị trí hiện tại. */
    private void sendSegment(float x1, float y1, float x2, float y2) {
        LinkClient c = client;
        if (c == null) return;
        double moved = Math.max(Math.hypot(x1 - s1x, y1 - s1y), Math.hypot(x2 - s2x, y2 - s2y));
        if (moved < slop) return;
        map(s1x, s1y); int a1x = pt[0], a1y = pt[1];
        map(s2x, s2y); int a2x = pt[0], a2y = pt[1];
        map(x1, y1); int b1x = pt[0], b1y = pt[1];
        map(x2, y2); int b2x = pt[0], b2y = pt[1];
        c.touch2(a1x, a1y, a2x, a2y, b1x, b1y, b2x, b2y, fw, fh);
        s1x = x1; s1y = y1; s2x = x2; s2y = y2;
        lastSeg = System.currentTimeMillis();
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        LinkClient c = client;
        if (c == null || fw == 0 || fh == 0) return true;
        layoutRect();
        int action = e.getActionMasked();
        switch (action) {
            case MotionEvent.ACTION_DOWN:
                touching = true; downSent = false; two = false; ignoring = false;
                downX = e.getX(); downY = e.getY();
                // Chờ một chút để biết có phải hai ngón không; nếu có thì không gửi cú nhấp thừa.
                ui.postDelayed(flushDown, 70);
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                if (e.getPointerCount() == 2 && !ignoring) {
                    ui.removeCallbacks(flushDown);
                    if (downSent) { map(e.getX(0), e.getY(0)); c.touchButton(pt[0], pt[1], fw, fh, false); }
                    downSent = false; two = true;
                    s1x = e.getX(0); s1y = e.getY(0); s2x = e.getX(1); s2y = e.getY(1);
                    lastSeg = System.currentTimeMillis();
                } else ignoring = true;
                break;
            case MotionEvent.ACTION_MOVE:
                if (two && e.getPointerCount() >= 2) {
                    if (System.currentTimeMillis() - lastSeg >= 240) sendSegment(e.getX(0), e.getY(0), e.getX(1), e.getY(1));
                } else if (touching && !two && !ignoring) {
                    if (!downSent) {
                        if (Math.hypot(e.getX() - downX, e.getY() - downY) < slop) break;
                        ui.removeCallbacks(flushDown);
                        flushDown();
                    }
                    map(e.getX(0), e.getY(0));
                    c.touchMove(pt[0], pt[1], fw, fh);
                }
                break;
            case MotionEvent.ACTION_POINTER_UP:
                if (two && e.getPointerCount() == 2) {
                    // Gửi nốt đoạn cuối rồi bỏ qua ngón còn lại để không bị nhấp nhầm.
                    sendSegment(e.getX(0), e.getY(0), e.getX(1), e.getY(1));
                    two = false; ignoring = true; touching = false;
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                ui.removeCallbacks(flushDown);
                if (touching && !two && !ignoring) {
                    if (!downSent) flushDown();
                    map(e.getX(), e.getY());
                    c.touchButton(pt[0], pt[1], fw, fh, false);
                }
                touching = false; downSent = false; two = false; ignoring = false;
                break;
            default: break;
        }
        return true;
    }
}
