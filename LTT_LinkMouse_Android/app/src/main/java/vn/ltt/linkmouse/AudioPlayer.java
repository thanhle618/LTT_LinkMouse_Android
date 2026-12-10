package vn.ltt.linkmouse;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;

import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/** Phát âm thanh PCM 16 bit mono 16000 Hz nhận từ máy kia. Bỏ phần tồn đọng khi mạng chậm để không bị trễ dần. */
final class AudioPlayer {
    private final LinkedBlockingQueue<byte[]> queue = new LinkedBlockingQueue<>(12);
    private volatile boolean run = true;
    private AudioTrack track;

    AudioPlayer() { this(false); }

    /** voice = true: phát như tiếng gọi (không bị thu lại bởi chế độ ghi âm hệ thống của Android 10+). */
    AudioPlayer(boolean voice) {
        try {
            int min = AudioTrack.getMinBufferSize(AudioStreamer.RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
            track = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(voice && android.os.Build.VERSION.SDK_INT >= 29 ? AudioAttributes.USAGE_VOICE_COMMUNICATION : AudioAttributes.USAGE_MEDIA)
                            .setContentType(voice ? AudioAttributes.CONTENT_TYPE_SPEECH : AudioAttributes.CONTENT_TYPE_MUSIC).build())
                    .setAudioFormat(new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(AudioStreamer.RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setBufferSizeInBytes(Math.max(min, AudioStreamer.RATE * 2 / 5))
                    .setTransferMode(AudioTrack.MODE_STREAM).build();
            track.play();
        } catch (RuntimeException e) { track = null; run = false; return; }
        Thread t = new Thread(new Runnable() { public void run() { loop(); } }, "ltt-audio-play");
        t.setDaemon(true);
        t.start();
    }

    void push(byte[] pcm) {
        if (!run) return;
        if (!queue.offer(pcm)) { queue.clear(); queue.offer(pcm); }
    }

    void release() { run = false; }

    private void loop() {
        try {
            while (run) {
                byte[] b = queue.poll(200, TimeUnit.MILLISECONDS);
                if (b != null) track.write(b, 0, b.length);
            }
        } catch (InterruptedException ignored) {
        } catch (RuntimeException ignored) {
        } finally {
            try { track.stop(); } catch (RuntimeException ignored) { }
            try { track.release(); } catch (RuntimeException ignored) { }
        }
    }
}
