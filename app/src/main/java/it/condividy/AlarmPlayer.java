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

    // Samples to insert (> 0) or skip (< 0) so a packet starts at pts. Timestamp jitter under 2 ms is ignored.
    static int correction(double pts, double playAt) {
        double ms = pts - playAt;
        return Math.abs(ms) < 2 ? 0 : (int) Math.round(ms * 48);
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
            byte[] held = null;
            track.play();
            while (open) {
                if (held == null) held = queue.poll(5, TimeUnit.MILLISECONDS);
                if (held == null || !track.getTimestamp(stamp)) {
                    // Never underrun: a running track keeps its frame/time mapping valid between packets.
                    written += write(track, silence, 0, silence.length);
                    continue;
                }
                ByteBuffer in = ByteBuffer.wrap(held).order(ByteOrder.LITTLE_ENDIAN);
                held = null;
                double pts = in.getDouble();
                // AudioTimestamp.nanoTime and the packet pts share the System.nanoTime clock.
                double playAt = stamp.nanoTime / 1e6 + (written - stamp.framePosition) / 48.0;
                int shift = correction(pts, playAt);
                if (shift <= -pcm.length || shift > 96000) continue; // already late, or implausibly far
                in.asShortBuffer().get(pcm);
                // shortcut: drift is fixed with silence/skips (rare clicks), upgrade to rate control like web/sync.js if audible.
                for (int left = shift; left > 0; ) {
                    int n = write(track, silence, 0, Math.min(left, silence.length));
                    left -= n;
                    written += n;
                }
                int skip = Math.max(0, -shift);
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
