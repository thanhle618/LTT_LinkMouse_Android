package vn.ltt.linkmouse;

import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;

import java.io.IOException;

import vn.ltt.linkmouse.core.LinkClient;

/** Thu tiếng nói từ micro của máy điều khiển và gửi sang máy kia (chế độ Giao tiếp). */
final class VoiceMic {
    private volatile boolean run = true;
    private AudioRecord rec;

    VoiceMic(final LinkClient client) {
        int min = AudioRecord.getMinBufferSize(AudioStreamer.RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        int size = Math.max(min, AudioStreamer.RATE * 2 / 5);
        int[] sources = {MediaRecorder.AudioSource.VOICE_COMMUNICATION, MediaRecorder.AudioSource.MIC};
        for (int src : sources) {
            try {
                AudioRecord r = new AudioRecord(src, AudioStreamer.RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, size);
                if (r.getState() == AudioRecord.STATE_INITIALIZED) { rec = r; break; }
                r.release();
            } catch (RuntimeException ignored) { }
        }
        if (rec == null) { run = false; return; }
        try { rec.startRecording(); } catch (RuntimeException e) { try { rec.release(); } catch (RuntimeException ignored) { } rec = null; run = false; return; }
        final AudioRecord r = rec;
        Thread t = new Thread(new Runnable() { public void run() {
            byte[] buf = new byte[1280]; // 40 ms
            try {
                while (run) {
                    int n = r.read(buf, 0, buf.length);
                    if (n > 0) client.sendVoice(buf, n); else if (n < 0) break;
                }
            } catch (IOException | RuntimeException ignored) {
            } finally {
                try { r.stop(); } catch (RuntimeException ignored) { }
                try { r.release(); } catch (RuntimeException ignored) { }
            }
        } }, "ltt-voice");
        t.setDaemon(true);
        t.start();
    }

    boolean ok() { return rec != null; }

    void stop() { run = false; }
}
