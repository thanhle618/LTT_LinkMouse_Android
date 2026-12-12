package vn.ltt.linkmouse;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.media.projection.MediaProjection;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.Surface;
import android.view.WindowManager;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;

import vn.ltt.linkmouse.core.LinkServer;
import vn.ltt.linkmouse.core.Wire;

/**
 * Chụp màn hình bằng MediaProjection và gửi cho máy điều khiển.
 * Ưu tiên video H.264 phần cứng (MediaCodec); nếu máy không mã hóa được thì tự chuyển sang ảnh JPEG.
 * Android 14 trở lên chỉ cho tạo VirtualDisplay một lần mỗi lần cấp quyền, nên VirtualDisplay được giữ lại
 * và chỉ đổi Surface (bộ mã hóa hoặc ImageReader) khi bắt đầu/dừng xem.
 */
final class ScreenCaster implements LinkServer.ScreenHost {
    private final Context ctx;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Object lock = new Object();
    private MediaProjection projection;
    private VirtualDisplay display;
    private ImageReader reader;
    private MediaCodec encoder;
    private Surface encSurface;
    private int capW, capH, dpi;
    private volatile boolean active;
    private volatile int quality = 55, maxW = 720;
    private volatile String codec = "jpeg";
    private Thread worker;
    private LinkServer.FrameSink sink;
    private byte[] lastJpeg;
    private int lastLen, lastW, lastH;

    ScreenCaster(Context c) { ctx = c.getApplicationContext(); }

    boolean hasProjection() { synchronized (lock) { return projection != null; } }

    MediaProjection projection() { synchronized (lock) { return projection; } }
    boolean streaming() { return active; }

    void setProjection(MediaProjection p) {
        synchronized (lock) {
            releaseLocked();
            projection = p;
        }
        // Android 14 bắt buộc đăng ký callback trước khi tạo VirtualDisplay.
        p.registerCallback(new MediaProjection.Callback() {
            @Override public void onStop() { release(); LinkService.projectionLost(); }
        }, main);
    }

    void release() {
        stopStreaming();
        synchronized (lock) { releaseLocked(); }
    }

    private void releaseLocked() {
        closeSourcesLocked();
        try { if (display != null) display.release(); } catch (RuntimeException ignored) { }
        try { if (projection != null) projection.stop(); } catch (RuntimeException ignored) { }
        display = null; projection = null;
        lastJpeg = null;
    }

    private void closeSourcesLocked() {
        try { if (display != null) display.setSurface(null); } catch (RuntimeException ignored) { }
        try { if (reader != null) reader.close(); } catch (RuntimeException ignored) { }
        reader = null;
        try { if (encoder != null) { encoder.stop(); } } catch (RuntimeException ignored) { }
        try { if (encoder != null) encoder.release(); } catch (RuntimeException ignored) { }
        try { if (encSurface != null) encSurface.release(); } catch (RuntimeException ignored) { }
        encoder = null; encSurface = null;
    }

    private int[] realSize() {
        DisplayMetrics dm = new DisplayMetrics();
        ((WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE)).getDefaultDisplay().getRealMetrics(dm);
        dpi = dm.densityDpi;
        return new int[]{dm.widthPixels, dm.heightPixels};
    }

    /** Chọn kích thước ảnh: chiều rộng không quá maxW; bội số của align (H.264 cần 16 cho an toàn). */
    private void pickSize(int align) {
        int[] s = realSize();
        int w = Math.min(maxW, s[0]);
        int h = (int) ((long) s[1] * w / Math.max(1, s[0]));
        capW = Math.max(align, w / align * align); capH = Math.max(align, h / align * align);
    }

    private void attachSurfaceLocked(Surface surface) {
        if (display == null) {
            display = projection.createVirtualDisplay("ltt-screen", capW, capH, dpi,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR | DisplayManager.VIRTUAL_DISPLAY_FLAG_PUBLIC,
                    surface, null, null);
        } else {
            display.setSurface(surface);
            display.resize(capW, capH, dpi);
        }
    }

    private void openJpegLocked() {
        closeSourcesLocked();
        pickSize(2);
        ImageReader r = ImageReader.newInstance(capW, capH, PixelFormat.RGBA_8888, 2);
        attachSurfaceLocked(r.getSurface());
        reader = r;
        codec = "jpeg";
    }

    private void openH264Locked() throws IOException {
        closeSourcesLocked();
        pickSize(16);
        MediaFormat f = MediaFormat.createVideoFormat("video/avc", capW, capH);
        f.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
        long bits = (long) (capW * (double) capH * (quality / 90.0) * 3);
        f.setInteger(MediaFormat.KEY_BIT_RATE, (int) Math.max(500000, Math.min(12000000, bits)));
        int cap = fpsCap;
        f.setInteger(MediaFormat.KEY_FRAME_RATE, cap > 0 ? cap : 30);
        if (cap > 0 && Build.VERSION.SDK_INT >= 29) f.setFloat("max-fps-to-encoder", cap); // trần khung/giây cho đầu vào Surface (tùy máy có hỗ trợ)
        f.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1);
        f.setLong(MediaFormat.KEY_REPEAT_PREVIOUS_FRAME_AFTER, 500000L); // màn hình đứng yên vẫn có khung để máy kia không "đơ"
        f.setInteger(MediaFormat.KEY_PROFILE, MediaCodecInfo.CodecProfileLevel.AVCProfileBaseline);
        if (Build.VERSION.SDK_INT >= 23) f.setInteger(MediaFormat.KEY_PRIORITY, 0);
        if (Build.VERSION.SDK_INT >= 30) f.setInteger(MediaFormat.KEY_LOW_LATENCY, 1);
        MediaCodec enc = MediaCodec.createEncoderByType("video/avc");
        try {
            enc.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            Surface s = enc.createInputSurface();
            enc.start();
            encoder = enc; encSurface = s;
            attachSurfaceLocked(s);
            codec = "h264";
        } catch (RuntimeException e) {
            try { enc.release(); } catch (RuntimeException ignored) { }
            encoder = null; encSurface = null;
            throw new IOException(e.getMessage());
        }
    }

    @Override public String codec() { return codec; }

    @Override public void requestKeyFrame() {
        MediaCodec e;
        synchronized (lock) { e = encoder; }
        if (e == null) return;
        try { Bundle b = new Bundle(); b.putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0); e.setParameters(b); } catch (RuntimeException ignored) { }
    }

    @Override public String start(int maxWidth, int q, boolean h264, LinkServer.FrameSink s) {
        synchronized (lock) {
            if (projection == null) return "Chủ máy chưa bấm CHO PHÉP CHIA SẺ MÀN HÌNH trên điện thoại bị điều khiển.";
            stopWorkerLocked();
            maxW = maxWidth; quality = q; sink = s;
            try {
                boolean ok = false;
                if (h264) { try { openH264Locked(); ok = true; } catch (IOException ignored) { } }
                if (!ok) openJpegLocked();
            } catch (RuntimeException e) { return "Không chụp được màn hình: " + e.getMessage(); }
            active = true;
            final boolean video = "h264".equals(codec);
            worker = new Thread(new Runnable() { public void run() { if (video) videoLoop(); else jpegLoop(); } }, "ltt-capture");
            worker.setDaemon(true);
            worker.start();
            LinkService.screenStateChanged(true);
        }
        if ("h264".equals(codec)) requestKeyFrame();
        return null;
    }

    private volatile int fpsCap;

    @Override public void setMaxFps(int fps) { fpsCap = fps; }

    @Override public void stop() { stopStreaming(); }

    private void stopStreaming() {
        synchronized (lock) { stopWorkerLocked(); closeSourcesLocked(); }
        LinkService.screenStateChanged(false);
    }

    private void stopWorkerLocked() {
        active = false;
        Thread t = worker;
        worker = null;
        if (t != null) t.interrupt();
    }

    // ---- H.264 ----

    private void videoLoop() {
        LinkServer.FrameSink out = sink;
        MediaCodec enc;
        synchronized (lock) { enc = encoder; }
        if (enc == null) return;
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        byte[] csd = null;
        long lastCheck = 0;
        try {
            while (active) {
                long now = System.currentTimeMillis();
                if (now - lastCheck > 1000) { lastCheck = now; if (rotated()) { reopenH264(); synchronized (lock) { enc = encoder; } if (enc == null) return; } }
                int i = enc.dequeueOutputBuffer(info, 20000);
                if (i < 0) continue; // hết thời gian chờ hoặc đổi định dạng
                try {
                    if (info.size <= 0) continue;
                    ByteBuffer b = enc.getOutputBuffer(i);
                    if (b == null) continue;
                    b.position(info.offset); b.limit(info.offset + info.size);
                    byte[] data = new byte[info.size];
                    b.get(data);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) { csd = data; out.video(data, data.length, capW, capH, 2); continue; }
                    boolean key = (info.flags & MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0;
                    if (key && csd != null) out.video(csd, csd.length, capW, capH, 2); // gửi lại cấu hình trước mỗi khung chính để máy vào sau vẫn giải mã được
                    out.video(data, data.length, capW, capH, key ? 1 : 0);
                } finally { enc.releaseOutputBuffer(i, false); }
            }
        } catch (IOException e) {
            active = false;
        } catch (RuntimeException e) {
            active = false;
        }
    }

    private boolean rotated() {
        int[] s = realSize();
        return Math.abs((double) s[1] / s[0] - (double) capH / capW) > 0.04;
    }

    private void reopenH264() {
        synchronized (lock) {
            try { openH264Locked(); } catch (IOException | RuntimeException e) { active = false; }
        }
        requestKeyFrame();
    }

    // ---- JPEG (dự phòng) ----

    private void jpegLoop() {
        long lastSent = 0, lastCheck = 0;
        LinkServer.FrameSink out = sink;
        try {
            // Màn hình đứng yên thì ImageReader không có khung mới: gửi lại khung cuối để máy điều khiển thấy ngay.
            byte[] cached; int cl, cw, ch;
            synchronized (lock) { cached = lastJpeg; cl = lastLen; cw = lastW; ch = lastH; }
            if (cached != null && cl > 0) { out.frame(cached, cl, cw, ch); lastSent = System.currentTimeMillis(); }
            while (active) {
                long now = System.currentTimeMillis();
                if (now - lastCheck > 1000) {
                    lastCheck = now;
                    if (rotated()) synchronized (lock) { if (display != null) openJpegLocked(); }
                }
                ImageReader r;
                synchronized (lock) { r = reader; }
                Image img = null;
                try { img = r == null ? null : r.acquireLatestImage(); } catch (RuntimeException ignored) { }
                if (img == null) {
                    if (lastJpeg != null && now - lastSent > 1500) {
                        byte[] j; int l, w, h;
                        synchronized (lock) { j = lastJpeg; l = lastLen; w = lastW; h = lastH; }
                        if (j != null) { out.frame(j, l, w, h); lastSent = now; }
                    }
                    Thread.sleep(12);
                    continue;
                }
                try {
                    long gap = fpsCap > 0 ? Math.max(60L, 1000L / fpsCap) : 60L;
                    if (now - lastSent < gap) { Thread.sleep(gap - (now - lastSent)); }
                    encode(img, out);
                    lastSent = System.currentTimeMillis();
                } finally { img.close(); }
            }
        } catch (IOException e) {
            active = false;
        } catch (InterruptedException ignored) {
        } catch (RuntimeException e) {
            active = false;
        }
    }

    private void encode(Image img, LinkServer.FrameSink out) throws IOException {
        Image.Plane p = img.getPlanes()[0];
        ByteBuffer buf = p.getBuffer();
        int pixel = p.getPixelStride(), row = p.getRowStride();
        int w = img.getWidth(), h = img.getHeight();
        int paddedW = row / pixel;
        Bitmap full = Bitmap.createBitmap(paddedW, h, Bitmap.Config.ARGB_8888);
        full.copyPixelsFromBuffer(buf);
        Bitmap bmp = paddedW == w ? full : Bitmap.createBitmap(full, 0, 0, w, h);
        ByteArrayOutputStream bo = new ByteArrayOutputStream(64 * 1024);
        int q = quality;
        bmp.compress(Bitmap.CompressFormat.JPEG, q, bo);
        while (bo.size() > Wire.MAX_JPEG && q > 25) { q -= 15; bo.reset(); bmp.compress(Bitmap.CompressFormat.JPEG, q, bo); }
        if (bmp != full) bmp.recycle();
        full.recycle();
        byte[] jpeg = bo.toByteArray();
        synchronized (lock) { lastJpeg = jpeg; lastLen = jpeg.length; lastW = w; lastH = h; }
        out.frame(jpeg, jpeg.length, w, h);
    }
}
