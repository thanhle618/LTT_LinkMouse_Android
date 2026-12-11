package vn.ltt.linkmouse;

import android.media.MediaCodec;
import android.media.MediaFormat;
import android.os.Build;
import android.view.Surface;

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/** Giải mã H.264 bằng phần cứng rồi vẽ thẳng lên Surface. Nhận khung từ luồng mạng, giải mã trên luồng riêng. */
final class VideoDecoder {
    interface Callback { void failed(String why); void needKeyFrame(); void shown(); }

    private static final class Frame { byte[] d; int w, h, flags; }

    private final Callback cb;
    /** Hàng đợi khung cố tình để NGẮN: đầy nhanh hơn thì bỏ bớt khung cũ sớm hơn, tránh dồn ứ làm trễ hình
     * (trước đây 10 khung ~ có thể trễ tới hơn 300ms ở 30fps mới xả; nay tối đa chỉ còn khoảng 3 khung ~100ms). */
    private final LinkedBlockingQueue<Frame> queue = new LinkedBlockingQueue<>(3);
    private volatile Surface surface;
    private volatile boolean run = true;
    private MediaCodec codec;
    private int cw, ch;
    private boolean waitKey = true;
    private byte[] lastCsd;
    private long pts, lastKeyReq;
    private boolean reported;

    VideoDecoder(Callback cb) {
        this.cb = cb;
        Thread t = new Thread(new Runnable() { public void run() { loop(); } }, "ltt-video");
        t.setDaemon(true);
        t.start();
    }

    void setSurface(Surface s) { surface = s; }

    void feed(byte[] d, int w, int h, int flags) {
        Frame f = new Frame();
        f.d = d; f.w = w; f.h = h; f.flags = flags;
        if (!queue.offer(f)) { queue.clear(); waitKey = true; cb.needKeyFrame(); } // quá tải: bỏ hết, chờ khung chính mới
    }

    void release() { run = false; }

    private void loop() {
        try {
            while (run) {
                Frame f = queue.poll(30, TimeUnit.MILLISECONDS);
                if (f != null) process(f);
                drain();
            }
        } catch (InterruptedException ignored) {
        } catch (RuntimeException e) {
            if (run) cb.failed(e.getMessage() == null ? e.toString() : e.getMessage());
        } finally { closeCodec(); }
    }

    private void closeCodec() {
        try { if (codec != null) codec.stop(); } catch (RuntimeException ignored) { }
        try { if (codec != null) codec.release(); } catch (RuntimeException ignored) { }
        codec = null;
    }

    private void requestKey() {
        long now = System.currentTimeMillis();
        if (now - lastKeyReq > 1000) { lastKeyReq = now; cb.needKeyFrame(); }
    }

    private void create(int w, int h) {
        closeCodec();
        Surface s = surface;
        if (s == null || !s.isValid()) return;
        MediaFormat fmt = MediaFormat.createVideoFormat("video/avc", w, h);
        if (Build.VERSION.SDK_INT >= 30) fmt.setInteger("low-latency", 1);
        try {
            MediaCodec c = MediaCodec.createDecoderByType("video/avc");
            c.configure(fmt, s, null, 0);
            c.start();
            codec = c; cw = w; ch = h; lastCsd = null; waitKey = true;
        } catch (java.io.IOException e) { throw new RuntimeException(e.getMessage()); }
    }

    private void process(Frame f) {
        if ((f.flags & 2) != 0) { // cấu hình SPS/PPS
            if (codec == null || f.w != cw || f.h != ch) create(f.w, f.h);
            if (codec == null) return;
            if (lastCsd != null && Arrays.equals(lastCsd, f.d)) return; // trùng, không cần nạp lại
            lastCsd = f.d;
            submit(f.d, MediaCodec.BUFFER_FLAG_CODEC_CONFIG);
            return;
        }
        if (codec == null) { requestKey(); return; }
        boolean key = (f.flags & 1) != 0;
        if (waitKey && !key) { requestKey(); return; }
        if (key) waitKey = false;
        submit(f.d, key ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0);
    }

    private void submit(byte[] d, int flags) {
        int i = codec.dequeueInputBuffer(20000);
        if (i < 0) { waitKey = true; requestKey(); return; }
        ByteBuffer b = codec.getInputBuffer(i);
        if (b == null || b.capacity() < d.length) { codec.queueInputBuffer(i, 0, 0, pts, 0); waitKey = true; requestKey(); return; }
        b.clear(); b.put(d);
        codec.queueInputBuffer(i, 0, d.length, pts, flags);
        pts += 33333;
    }

    private void drain() {
        if (codec == null) return;
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        for (int n = 0; n < 8; n++) {
            int i = codec.dequeueOutputBuffer(info, 0);
            if (i >= 0) { codec.releaseOutputBuffer(i, true); if (!reported) { reported = true; cb.shown(); } }
            else if (i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED || i == MediaCodec.INFO_OUTPUT_BUFFERS_CHANGED) continue;
            else break;
        }
    }
}
