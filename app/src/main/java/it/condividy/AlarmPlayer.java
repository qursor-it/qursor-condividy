package it.condividy;

import android.media.*;
import android.util.Log;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.concurrent.*;

// Live mode: the master plays its own delayed copy on the alarm stream, so media volume 0
// silences the captured app (capture is fixed-volume) while the master stays in sync.
final class AlarmPlayer {
    private final BlockingQueue<byte[]> queue = new ArrayBlockingQueue<>(64);
    private final Thread thread = new Thread(this::run, "Condividy master");
    private volatile boolean open = true;

    AlarmPlayer() { thread.start(); }

    void frame(byte[] packet) {
        while (!queue.offer(packet)) queue.poll();
    }

    void close() {
        open = false;
        thread.interrupt();
    }

    // Sample rate that pulls a small error back without cutting the waveform: late (> 0) plays faster.
    static int rate(double lateMs) {
        return 48000 + (int) Math.round(Math.max(-48, Math.min(48, lateMs * 4)));
    }

    private void run() {
        AudioTrack track = null;
        try {
            int min = AudioTrack.getMinBufferSize(48000, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
            track = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                    .setAudioFormat(new AudioFormat.Builder().setSampleRate(48000)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                    .setBufferSizeInBytes(Math.max(min, 9600))
                    .setTransferMode(AudioTrack.MODE_STREAM).build();
            short[] silence = new short[480], pcm = new short[1920];
            AudioTimestamp stamp = new AudioTimestamp();
            long written = 0;
            boolean locked = false;
            byte[] held = null;
            track.play();
            while (open) {
                if (held == null) held = queue.poll(5, TimeUnit.MILLISECONDS);
                if (held == null || !track.getTimestamp(stamp)) {
                    // Never underrun: a running track keeps its frame/time mapping valid between packets.
                    written += write(track, silence, 0, silence.length);
                    locked = false;
                    continue;
                }
                ByteBuffer in = ByteBuffer.wrap(held).order(ByteOrder.LITTLE_ENDIAN);
                held = null;
                double pts = in.getDouble();
                // AudioTimestamp.nanoTime and the packet pts share the System.nanoTime clock.
                double late = stamp.nanoTime / 1e6 + (written - stamp.framePosition) / 48.0 - pts;
                int skip = 0;
                if (!locked || Math.abs(late) > 20) {
                    // Hard align only at start or after a gap; afterwards packets are written back to back.
                    if (late >= 40 || late < -2000) continue;
                    for (int left = (int) Math.round(-late * 48); left > 0; ) {
                        int n = write(track, silence, 0, Math.min(left, silence.length));
                        left -= n;
                        written += n;
                    }
                    skip = (int) Math.max(0, Math.round(late * 48));
                    track.setPlaybackRate(48000);
                    locked = true;
                } else {
                    track.setPlaybackRate(rate(late));
                }
                in.asShortBuffer().get(pcm);
                written += write(track, pcm, skip, pcm.length - skip);
            }
        } catch (InterruptedException stopped) {
            // close()
        } catch (RuntimeException e) {
            Log.w("Condividy", "Riproduzione locale non disponibile", e);
        } finally {
            if (track != null) track.release();
        }
    }

    private static int write(AudioTrack track, short[] samples, int offset, int length) {
        int n = track.write(samples, offset, length);
        if (n < 0) throw new IllegalStateException("AudioTrack " + n);
        return n;
    }
}
