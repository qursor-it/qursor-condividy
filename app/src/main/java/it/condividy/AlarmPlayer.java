package it.condividy;

import android.media.*;
import android.util.Log;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.concurrent.*;

// The master always plays here, on the alarm stream (USAGE_ALARM), so volume keys control it
// and Live capture can silence the original app with Media volume 0.
final class AlarmPlayer implements LanServer.Target {
    private final BlockingQueue<byte[]> queue = new ArrayBlockingQueue<>(64);
    private final Thread thread = new Thread(this::run, "Condividy master");
    private final java.util.function.Consumer<String> onError;
    private volatile boolean open = true, flushed;
    private volatile double trim, volume = 1;
    private volatile char channel = 'S';

    AlarmPlayer(java.util.function.Consumer<String> onError) {
        this.onError = onError;
        thread.start();
    }

    /** Stereo internal frame (7688 bytes). */
    void frame(byte[] packet) { offer(packet); }

    /** Mono calibration packet (3848 bytes), played on both channels. */
    @Override public void enqueue(byte[] monoPcm) { offer(monoPcm); }

    private void offer(byte[] packet) {
        while (!queue.offer(packet)) queue.poll();
    }

    void flush() {
        queue.clear();
        flushed = true;
    }

    void close() {
        open = false;
        thread.interrupt();
    }

    void setTrim(double ms) { trim = ms; }
    void setVolume(double v) { volume = Math.max(0, Math.min(1, v)); }
    void setChannel(char c) { if (c == 'L' || c == 'R' || c == 'S') channel = c; }

    /** Converts a stereo (7688 B) or mono (3848 B) packet to 1920 interleaved stereo frames; returns its pts. */
    static double mix(byte[] packet, char channel, double volume, short[] out) {
        ByteBuffer in = ByteBuffer.wrap(packet).order(ByteOrder.LITTLE_ENDIAN);
        double pts = in.getDouble();
        boolean stereo = packet.length >= 7688;
        for (int i = 0; i < 1920; i++) {
            int l = in.getShort(), r = stereo ? in.getShort() : l;
            int v = !stereo ? l : channel == 'L' ? l : channel == 'R' ? r : (l + r) / 2;
            short o = (short) Math.round(v * (stereo ? volume : 1));
            out[2 * i] = out[2 * i + 1] = o;
        }
        return pts;
    }

    // Sample rate that pulls a small error back without cutting the waveform: late (> 0) plays faster.
    static int rate(double lateMs) {
        return 48000 + (int) Math.round(Math.max(-48, Math.min(48, lateMs * 4)));
    }

    private void run() {
        AudioTrack track = null;
        try {
            int min = AudioTrack.getMinBufferSize(48000, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT);
            track = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                    .setAudioFormat(new AudioFormat.Builder().setSampleRate(48000)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                    .setBufferSizeInBytes(Math.max(min, 19200))
                    .setTransferMode(AudioTrack.MODE_STREAM).build();
            short[] silence = new short[960], pcm = new short[3840];
            AudioTimestamp stamp = new AudioTimestamp();
            long written = 0;
            boolean locked = false;
            byte[] held = null;
            track.play();
            while (open) {
                if (flushed) {
                    // Keep the track running: flushing it may not reset AudioTimestamp.framePosition
                    // on every device, which would break the written/framePosition mapping.
                    flushed = false;
                    held = null;
                    locked = false;
                }
                if (held == null) held = queue.poll(5, TimeUnit.MILLISECONDS);
                if (held == null || !track.getTimestamp(stamp)) {
                    // Never underrun: a running track keeps its frame/time mapping valid between packets.
                    written += write(track, silence, 0, silence.length) / 2;
                    locked = false;
                    continue;
                }
                byte[] packet = held;
                held = null;
                double pts = mix(packet, channel, volume, pcm) + trim;
                // AudioTimestamp.nanoTime and the packet pts share the System.nanoTime clock.
                double late = stamp.nanoTime / 1e6 + (written - stamp.framePosition) / 48.0 - pts;
                int skip = 0;
                if (!locked || Math.abs(late) > 20) {
                    // Hard align only at start or after a gap; afterwards packets are written back to back.
                    if (late >= 40 || late < -2000) continue;
                    for (int left = (int) Math.round(-late * 48); left > 0; ) {
                        int n = write(track, silence, 0, Math.min(left * 2, silence.length)) / 2;
                        left -= n;
                        written += n;
                    }
                    skip = (int) Math.max(0, Math.round(late * 48));
                    track.setPlaybackRate(48000);
                    locked = true;
                } else {
                    track.setPlaybackRate(rate(late));
                }
                written += write(track, pcm, skip * 2, pcm.length - skip * 2) / 2;
            }
        } catch (InterruptedException stopped) {
            // close()
        } catch (RuntimeException e) {
            Log.w("Condividy", "Riproduzione locale non disponibile", e);
            if (open) onError.accept("Audio del master non disponibile");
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
