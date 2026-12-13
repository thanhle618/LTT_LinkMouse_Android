package vn.ltt.linkmouse;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.SurfaceTexture;
import android.os.Handler;
import android.os.Looper;
import android.view.Surface;
import android.view.TextureView;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import vn.ltt.linkmouse.core.LinkClient;

/** Màn hình máy kia: video H.264 (TextureView) bên dưới, lớp chạm trong suốt bên trên. Tự chuyển sang ảnh JPEG nếu giải mã lỗi. */
final class RemoteScreen extends FrameLayout implements RemoteScreenView.MediaOut {
    /** Màu viền theo mức tín hiệu 1 (yếu nhất, đỏ) .. 5 (tốt nhất, xanh lá đậm), như người dùng quy ước. */
    private static final int[] SIGNAL_COLOR = {
            0, Color.parseColor("#D32F2F"), Color.parseColor("#EF6C00"), Color.parseColor("#FBC02D"),
            Color.parseColor("#66BB6A"), Color.parseColor("#2E7D32")
    };
    private final TextureView tv;
    private final RemoteScreenView overlay;
    private final Matrix matrix = new Matrix();
    private final Paint signalPaint = new Paint();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private volatile Surface surface;
    private VideoDecoder decoder;
    private AudioPlayer player;
    private boolean jpegOnly;
    private volatile boolean shownFrame;
    private boolean signalBorderOn;
    private boolean hudOn;
    private boolean dropHL;
    private final Paint dropPaint = new Paint();
    private final Paint hudText = new Paint(Paint.ANTI_ALIAS_FLAG), hudBg = new Paint();
    private long hudFrames, hudBytes, hudT;
    private int hudFps;
    private float hudMbps;
    private final Runnable hudTick = new Runnable() { public void run() {
        long now = android.os.SystemClock.elapsedRealtime();
        long f = overlay.frames(), by = overlay.bytes();
        if (hudT > 0 && now > hudT) {
            float s = (now - hudT) / 1000f;
            hudFps = Math.round((f - hudFrames) / s);
            hudMbps = (by - hudBytes) * 8f / 1000000f / s;
        }
        hudFrames = f; hudBytes = by; hudT = now;
        invalidate();
        if (hudOn) ui.postDelayed(this, 1000);
    } };
    private final Runnable signalTick = new Runnable() { public void run() { invalidate(); ui.postDelayed(this, 1500); } };

    RemoteScreen(Context c, LinkClient client, RemoteScreenView.Events events, int startTier, boolean pin) {
        super(c);
        setWillNotDraw(false);
        signalPaint.setStyle(Paint.Style.STROKE);
        signalPaint.setStrokeWidth(Math.max(1f, c.getResources().getDisplayMetrics().density));
        setBackgroundColor(Color.BLACK);
        tv = new TextureView(c);
        tv.setOpaque(false);
        tv.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            @Override public void onSurfaceTextureAvailable(SurfaceTexture st, int w, int h) { surface = new Surface(st); VideoDecoder d = decoder; if (d != null) d.setSurface(surface); }
            @Override public void onSurfaceTextureSizeChanged(SurfaceTexture st, int w, int h) { fit(); }
            @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture st) {
                VideoDecoder d = decoder; if (d != null) d.setSurface(null);
                Surface s = surface; surface = null; if (s != null) s.release();
                return true;
            }
            @Override public void onSurfaceTextureUpdated(SurfaceTexture st) { }
        });
        addView(tv, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        overlay = new RemoteScreenView(c, client, events, this, startTier, pin);
        addView(overlay, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        fit();
    }

    /** Bật/tắt khung 1px quanh phần hiển thị đổi màu theo mức tín hiệu mạng (cài đặt CHUỘT CẢM ỨNG). */
    void setSignalBorderEnabled(boolean on) {
        if (signalBorderOn == on) return;
        signalBorderOn = on;
        ui.removeCallbacks(signalTick);
        if (on) ui.post(signalTick); else invalidate();
    }

    /** Bật/tắt dòng chữ nhỏ: độ trễ (ms), số khung/giây, băng thông và mức chất lượng, góc trên trái phần hiển thị. */
    void setHudEnabled(boolean on) {
        if (hudOn == on) return;
        hudOn = on;
        ui.removeCallbacks(hudTick);
        hudT = 0;
        if (on) ui.post(hudTick); else invalidate();
    }

    /** Viền cam dày khi đang kéo tệp qua nửa màn hình này. */
    void setDropHighlight(boolean on) { if (dropHL != on) { dropHL = on; invalidate(); } }

    private void drawHud(Canvas canvas) {
        float d = getResources().getDisplayMetrics().density;
        int rtt = overlay.rtt();
        int lvl = overlay.signalLevel();
        StringBuilder sb = new StringBuilder();
        sb.append(rtt < 0 ? "-- ms" : rtt + " ms").append(" · ").append(hudFps).append(" fps · ")
                .append(String.format(java.util.Locale.US, "%.1f", hudMbps)).append(" Mb/s · ").append(overlay.tierLabel());
        if (lvl >= 1 && lvl <= 2) sb.append(" · mạng yếu, nên hạ chất lượng");
        else if (lvl == 3) sb.append(" · mạng trung bình");
        hudText.setTextSize(11 * d);
        hudText.setColor(lvl >= 1 && lvl <= 5 ? SIGNAL_COLOR[lvl] : Color.LTGRAY);
        hudBg.setColor(Color.argb(150, 0, 0, 0));
        RectF r = overlay.contentRect();
        String s = sb.toString();
        float x = r.left + 4 * d, y = r.top + 4 * d;
        float w = hudText.measureText(s) + 8 * d, h = 11 * d + 8 * d;
        canvas.drawRect(x, y, x + w, y + h, hudBg);
        canvas.drawText(s, x + 4 * d, y + 4 * d + 10 * d, hudText);
    }

    @Override protected void dispatchDraw(Canvas canvas) {
        super.dispatchDraw(canvas);
        if (hudOn && overlay.frameW() > 0) drawHud(canvas);
        if (dropHL) {
            float d = getResources().getDisplayMetrics().density;
            dropPaint.setStyle(Paint.Style.STROKE);
            dropPaint.setStrokeWidth(4 * d);
            dropPaint.setColor(Color.rgb(255, 145, 0));
            canvas.drawRect(2 * d, 2 * d, getWidth() - 2 * d, getHeight() - 2 * d, dropPaint);
        }
        if (!signalBorderOn) return;
        int lvl = overlay.signalLevel();
        if (lvl < 1 || lvl > 5) return;
        signalPaint.setColor(SIGNAL_COLOR[lvl]);
        RectF r = overlay.contentRect();
        float half = signalPaint.getStrokeWidth() / 2f;
        canvas.drawRect(r.left + half, r.top + half, r.right - half, r.bottom - half, signalPaint);
    }

    /** Co giãn video cho vừa khung đúng tỉ lệ, trùng với vùng mà lớp chạm đang dùng để quy đổi toạ độ. */
    private void fit() {
        int vw = tv.getWidth(), vh = tv.getHeight();
        if (vw == 0 || vh == 0 || overlay.frameW() == 0) return;
        RectF r = overlay.contentRect();
        matrix.reset();
        matrix.setScale(r.width() / vw, r.height() / vh, 0, 0);
        matrix.postTranslate(r.left, r.top);
        tv.setTransform(matrix);
    }

    // ---- MediaOut (luồng mạng) ----

    @Override public void video(byte[] d, int w, int h, int flags) {
        if (jpegOnly) return;
        VideoDecoder dec = decoder;
        if (dec == null) {
            dec = new VideoDecoder(new VideoDecoder.Callback() {
                @Override public void failed(String why) { post(new Runnable() { public void run() { switchToJpeg(); } }); }
                @Override public void needKeyFrame() { overlayClient(); }
                @Override public void shown() { shownFrame = true; }
            });
            dec.setSurface(surface);
            decoder = dec;
        }
        dec.feed(d, w, h, flags);
    }

    private void overlayClient() { post(new Runnable() { public void run() { overlay.requestKey(); } }); }

    @Override public void audio(byte[] pcm) {
        AudioPlayer p = player;
        if (p == null) { p = new AudioPlayer(); player = p; }
        p.push(pcm);
    }

    @Override public void codec(final String c) {
        post(new Runnable() { public void run() {
            tv.setVisibility("h264".equals(c) ? VISIBLE : INVISIBLE);
            if ("h264".equals(c)) {
                // Một số máy (Exynos đời cũ như J7 Prime) ra video toàn màu đen dù vẫn có khung hình.
                // Không còn tự chuyển sang ảnh: chỉ báo chữ để người dùng tự bấm ★ đổi chế độ nếu muốn.
                armWatchdog();
            }
        } });
    }

    private int blackTicks, tickCount;
    private boolean watching, wasBlack;

    /**
     * Kiểm tra mỗi 2 giây: chưa vẽ được khung nào, hoặc hình đen liên tiếp thì chỉ báo chữ (không tự đổi chế độ nữa,
     * vì mặc định ưu tiên video chất lượng cao). Báo lại mỗi khi chuyển từ bình thường sang đen (không báo liên tục).
     */
    private void armWatchdog() {
        if (watching) return;
        watching = true; blackTicks = 0; tickCount = 0; wasBlack = false;
        postDelayed(new Runnable() { public void run() {
            if (jpegOnly || !isAttachedToWindow()) { watching = false; return; }
            tickCount++;
            boolean black = allBlack();
            blackTicks = black ? blackTicks + 1 : 0;
            boolean nowBlack = (!shownFrame && tickCount >= 2) || blackTicks >= 2;
            if (nowBlack && !wasBlack) overlay.notice("Màn đen, đổi chế độ ấn \"★\".");
            wasBlack = nowBlack;
            postDelayed(this, 5000);
        } }, 3000);
    }

    private boolean allBlack() {
        try {
            android.graphics.Bitmap bm = tv.getBitmap(24, 40);
            if (bm == null) return true; // chưa có bề mặt vẽ
            boolean black = true;
            for (int y = 0; y < bm.getHeight() && black; y++)
                for (int x = 0; x < bm.getWidth(); x++) {
                    int p = bm.getPixel(x, y);
                    if (Color.red(p) + Color.green(p) + Color.blue(p) > 60) { black = false; break; }
                }
            bm.recycle();
            return black;
        } catch (RuntimeException e) { return false; }
    }

    /** Người dùng chọn hẳn chế độ ảnh JPEG (tương thích) hoặc quay lại video. */
    void setJpegMode(boolean jpeg) {
        new Prefs(getContext()).setBool("jpegOnly", jpeg);
        if (jpeg) post(new Runnable() { public void run() { switchToJpeg(); } });
        else overlay.restoreVideo();
    }

    private void switchToJpeg() { switchToJpeg(false); }

    private void switchToJpeg(boolean autoBlack) {
        if (jpegOnly) return;
        jpegOnly = true;
        if (autoBlack) new Prefs(getContext()).setBool("jpegOnly", true);
        VideoDecoder d = decoder; decoder = null;
        if (d != null) d.release();
        tv.setVisibility(INVISIBLE);
        if (autoBlack) overlay.fallbackToJpeg("Hình video bị đen, đã tự chuyển sang chế độ ảnh."); else overlay.fallbackToJpeg();
    }

    // ---- Điều khiển từ Activity ----

    void attach(LinkClient c) { overlay.attach(c); }
    void pauseStream() { overlay.pause(); }
    void resumeStream() { overlay.resume(); }
    void setTierListener(RemoteScreenView.TierListener l) { overlay.setTierListener(l); }
    void setQuality(int maxW, int q) { overlay.setQuality(maxW, q); }
    void choosePreset(int tier, boolean h264) { overlay.choosePreset(tier, h264); }
    void chooseMode(boolean h264) { overlay.chooseMode(h264); }
    int tier() { return overlay.tier(); }
    boolean pinnedQuality() { return overlay.pinned(); }
    boolean allowH264() { return overlay.allowH264(); }
    /** 1 (tốt) .. 5 (yếu), -1 nếu chưa đo được. */
    int signalLevel() { return overlay.signalLevel(); }
    boolean audioOn() { return overlay.audioOn(); }

    interface SnapshotCallback { void done(android.graphics.Bitmap bm); }

    /** Chụp hình màn hình máy kia đang hiển thị trên máy này. */
    void snapshot(android.view.Window w, final SnapshotCallback cb) {
        android.graphics.Bitmap jb = overlay.currentBitmap();
        if ((jpegOnly || tv.getVisibility() != VISIBLE) && jb != null) { cb.done(jb.copy(android.graphics.Bitmap.Config.ARGB_8888, false)); return; }
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            RectF r = overlay.contentRect();
            int[] loc = new int[2];
            getLocationInWindow(loc);
            android.graphics.Rect src = new android.graphics.Rect(loc[0] + (int) r.left, loc[1] + (int) r.top, loc[0] + (int) r.right, loc[1] + (int) r.bottom);
            if (src.width() < 2 || src.height() < 2) { cb.done(null); return; }
            final android.graphics.Bitmap out = android.graphics.Bitmap.createBitmap(src.width(), src.height(), android.graphics.Bitmap.Config.ARGB_8888);
            try {
                android.view.PixelCopy.request(w, src, out, new android.view.PixelCopy.OnPixelCopyFinishedListener() {
                    @Override public void onPixelCopyFinished(int result) { cb.done(result == android.view.PixelCopy.SUCCESS ? out : null); }
                }, new android.os.Handler(android.os.Looper.getMainLooper()));
            } catch (RuntimeException e) { cb.done(null); }
        } else {
            cb.done(tv.getBitmap());
        }
    }

    /** Thông tin chẩn đoán hình ảnh, để báo lỗi khi hình bị đen. */
    String info() {
        return overlay.info() + "\nBộ giải mã đã vẽ khung: " + (shownFrame ? "có" : "chưa") + "\nVideo đang hiển thị: "
                + (tv.getVisibility() == VISIBLE ? "có" : "không") + (allBlack() ? " (toàn đen)" : "")
                + "\nMáy này: " + android.os.Build.MODEL + ", Android " + android.os.Build.VERSION.RELEASE;
    }
    boolean talkOn() { return overlay.talkOn(); }

    void setAudio(boolean on) {
        overlay.setAudio(on);
        if (!on) { AudioPlayer p = player; player = null; if (p != null) p.release(); }
    }

    void release() {
        ui.removeCallbacks(signalTick);
        ui.removeCallbacks(hudTick);
        overlay.release();
        VideoDecoder d = decoder; decoder = null;
        if (d != null) d.release();
        AudioPlayer p = player; player = null;
        if (p != null) p.release();
    }
}
