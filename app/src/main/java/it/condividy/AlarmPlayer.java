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
    // {pts ms, rms 0..1} of written packets, so the UI can follow what is heard right now.
    private final ConcurrentLinkedQueue<double[]> levels = new ConcurrentLinkedQueue<>();
    private double heard, heardAt;
    private final Tone toneL = new Tone(), toneR = new Tone(); // player thread only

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
        levels.clear();
        flushed = true;
    }

    void close() {
        open = false;
        thread.interrupt();
    }

    /** Loudness (0..1) of the audio playing now; 0 after 100 ms without audio. Call from one thread. */
    double level() {
        double now = System.nanoTime() / 1e6;
        for (double[] l; (l = levels.peek()) != null && l[0] <= now; levels.poll()) { heard = l[1]; heardAt = l[0]; }
        return now - heardAt > 100 ? 0 : heard;
    }

    static double rms(short[] pcm, int from) {
        double sum = 0;
        for (int i = from; i < pcm.length; i++) sum += (double) pcm[i] * pcm[i];
        return Math.min(1, Math.sqrt(sum / Math.max(1, pcm.length - from)) / 32768 * 4);
    }

    void setTrim(double ms) { trim = ms; }
    void setVolume(double v) { volume = Math.max(0, Math.min(1, v)); }
    void setChannel(char c) { if (c == 'L' || c == 'R' || c == 'S') channel = c; }

    // Phone speakers distort on deep bass and on full-scale peaks. Same chain as speaker() in web/client.js:
    // 120 Hz Butterworth high-pass, -2 dB, soft knee above half scale. No look-ahead, so no added latency.
    static final class Tone {
        private static final double W = 2 * Math.PI * 120 / 48000, COS = Math.cos(W), AL = Math.sin(W) / (2 * Math.sqrt(.5)),
                A0 = 1 + AL, B0 = (1 + COS) / 2 / A0, B1 = -(1 + COS) / A0, A1 = -2 * COS / A0, A2 = (1 - AL) / A0;
        private double x1, x2, y1, y2;

        short apply(short in) {
            double x = in / 32768.0, y = B0 * x + B1 * x1 + B0 * x2 - A1 * y1 - A2 * y2;
            x2 = x1; x1 = x; y2 = y1; y1 = y;
            return (short) Math.round(soft(y * .8) * 32767);
        }
    }

    static double soft(double v) {
        double a = Math.abs(v);
        return a <= .5 ? v : Math.signum(v) * (.5 + .5 * Math.tanh((a - .5) / .5));
    }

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
                for (int i = 0; i < pcm.length; i += 2) { pcm[i] = toneL.apply(pcm[i]); pcm[i + 1] = toneR.apply(pcm[i + 1]); }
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
                levels.add(new double[]{pts, rms(pcm, skip * 2)});
                if (levels.size() > 64) levels.poll();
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
