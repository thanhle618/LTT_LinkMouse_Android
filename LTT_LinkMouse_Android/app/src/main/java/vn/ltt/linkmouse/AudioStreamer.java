package vn.ltt.linkmouse;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.media.projection.MediaProjection;
import android.os.Build;

import java.io.IOException;

import vn.ltt.linkmouse.core.LinkServer;

/**
 * Gửi âm thanh của máy này sang máy điều khiển (PCM 16 bit, 16000 Hz, mono).
 * - Android 10 trở lên và đã cho phép chia sẻ màn hình: lấy thẳng âm thanh đang phát trong máy (nhạc, video, game),
 *   cộng thêm micro để nghe tiếng nói quanh máy.
 * - Android 9 trở xuống: Android không cho lấy âm thanh trong máy, chỉ còn micro (nghe cả tiếng loa).
 */
final class AudioStreamer implements LinkServer.AudioHost {
    static final int RATE = 16000;
    private final Context ctx;
    private final Object lock = new Object();
    private AudioRecord mic, sys;
    private Thread worker;
    private volatile boolean on;

    AudioStreamer(Context c) { ctx = c.getApplicationContext(); }

    private static ScreenCaster caster() { return LinkService.casterNow(); }

    static boolean permitted(Context c) {
        return Build.VERSION.SDK_INT < 23 || c.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    /** Có lấy được âm thanh trong máy không (cần Android 10+ và quyền chia sẻ màn hình). */
    boolean canCaptureSystem() { ScreenCaster c = caster(); return Build.VERSION.SDK_INT >= 29 && c != null && c.hasProjection(); }

    private AudioRecord openMic(int size) {
        int[] sources = {MediaRecorder.AudioSource.VOICE_COMMUNICATION, MediaRecorder.AudioSource.MIC};
        for (int src : sources) {
            try {
                AudioRecord r = new AudioRecord(src, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, size);
                if (r.getState() == AudioRecord.STATE_INITIALIZED) return r;
                r.release();
            } catch (RuntimeException ignored) { }
        }
        return null;
    }

    private AudioRecord openSystem(int size) {
        if (!canCaptureSystem()) return null;
        try {
            ScreenCaster c = caster();
            MediaProjection mp = c == null ? null : c.projection();
            if (mp == null) return null;
            android.media.AudioPlaybackCaptureConfiguration cfg = new android.media.AudioPlaybackCaptureConfiguration.Builder(mp)
                    .addMatchingUsage(android.media.AudioAttributes.USAGE_MEDIA)
                    .addMatchingUsage(android.media.AudioAttributes.USAGE_GAME)
                    .addMatchingUsage(android.media.AudioAttributes.USAGE_UNKNOWN).build();
            AudioRecord r = new AudioRecord.Builder()
                    .setAudioFormat(new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_IN_MONO).build())
                    .setBufferSizeInBytes(size).setAudioPlaybackCaptureConfig(cfg).build();
            if (r.getState() == AudioRecord.STATE_INITIALIZED) return r;
            r.release();
        } catch (RuntimeException ignored) { }
        return null;
    }

    @Override public String start(final LinkServer.AudioSink sink) {
        synchronized (lock) {
            stopLocked();
            if (!permitted(ctx)) return "Chủ máy chưa cho phép dùng micro. Bấm CHO PHÉP GIAO TIẾP trên điện thoại bị điều khiển.";
            int min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
            int size = Math.max(min, RATE * 2 / 5);
            AudioRecord m = openMic(size), s = openSystem(size);
            if (m == null && s == null) return "Không mở được micro (máy khác đang dùng?).";
            try {
                if (m != null) m.startRecording();
                if (s != null) s.startRecording();
            } catch (RuntimeException e) {
                if (m != null) m.release();
                if (s != null) s.release();
                return "Không bật được âm thanh: " + e.getMessage();
            }
            mic = m; sys = s;
            on = true;
            final AudioRecord rm = m, rs = s;
            worker = new Thread(new Runnable() { public void run() {
                byte[] a = new byte[1280], b = new byte[1280]; // 40 ms
                try {
                    while (on) {
                        int na = rm == null ? 0 : rm.read(a, 0, a.length);
                        int nb = rs == null ? 0 : rs.read(b, 0, b.length);
                        if (na < 0 || nb < 0) break;
                        if (rm != null && rs != null) { int n = mix(a, na, b, nb); if (n > 0) sink.pcm(a, n); }
                        else if (rm != null) { if (na > 0) sink.pcm(a, na); }
                        else if (nb > 0) sink.pcm(b, nb);
                    }
                } catch (IOException | RuntimeException ignored) { }
                finally { on = false; }
            } }, "ltt-audio");
            worker.setDaemon(true);
            worker.start();
        }
        return null;
    }

    /** Cộng hai luồng PCM 16 bit (little endian) vào a, chặn tràn. Trả về số byte hợp lệ. */
    private static int mix(byte[] a, int na, byte[] b, int nb) {
        int n = Math.max(na, nb);
        for (int i = 0; i + 1 < n; i += 2) {
            int x = i + 1 < na ? (short) ((a[i] & 0xFF) | (a[i + 1] << 8)) : 0;
            int y = i + 1 < nb ? (short) ((b[i] & 0xFF) | (b[i + 1] << 8)) : 0;
            int v = x + y;
            if (v > 32767) v = 32767; else if (v < -32768) v = -32768;
            a[i] = (byte) (v & 0xFF); a[i + 1] = (byte) ((v >> 8) & 0xFF);
        }
        return n & ~1;
    }

    @Override public void stop() { synchronized (lock) { stopLocked(); } }

    private void stopLocked() {
        on = false;
        Thread t = worker;
        worker = null;
        if (t != null) t.interrupt();
        AudioRecord[] rs = {mic, sys};
        mic = null; sys = null;
        for (AudioRecord r : rs) {
            if (r == null) continue;
            try { r.stop(); } catch (RuntimeException ignored) { }
            try { r.release(); } catch (RuntimeException ignored) { }
        }
    }
}
