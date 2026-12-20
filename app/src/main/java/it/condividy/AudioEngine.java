package it.condividy;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.media.*;
import android.media.projection.*;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import java.util.concurrent.TimeUnit;

final class AudioEngine {
    interface Sink {
        void frame(byte[] stereoPacket);
        void reset();
        void message(String text);
    }

    private final Context context;
    private final Sink sink;
    private Handler main() { return new Handler(Looper.getMainLooper()); }
    private Thread worker;
    private Intent consent;
    private MediaProjection projection;
    private boolean paused;
    private int pauses;
    private volatile boolean skip;
    static final String LIVE = "Da un’app";
    private volatile String label;
    private volatile Uri track; // file being played, for its tags

    AudioEngine(Context context, Sink sink) {
        this.context = context;
        this.sink = sink;
    }

    synchronized void stop() {
        if (worker != null) worker.interrupt();
        worker = null;
        consent = null;
        if (projection != null) projection.stop();
        projection = null;
        paused = false;
        label = null;
        track = null;
        if (CaptureService.owner == this) {
            CaptureService.owner = null;
            context.stopService(new Intent(context, CaptureService.class));
        }
        sink.reset();
    }

    private interface Source { void play(Stream stream) throws Exception; }

    private void start(String name, Source source) {
        label = name;
        worker = new Thread(() -> {
            try {
                source.play(new Stream());
                synchronized (this) { if (worker == Thread.currentThread()) { label = null; track = null; } }
                report("Fine traccia");
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
            } catch (Exception e) {
                Thread failed = Thread.currentThread();
                main().post(() -> {
                    if (worker == failed) captureFailed(e);
                });
            }
        }, "Condividy PCM");
        worker.start();
    }

    private synchronized void report(String text) {
        if (worker == Thread.currentThread()) sink.message(text);
    }

    void click() {
        stop();
        start("Metronomo", stream -> {
            int phase = 0;
            while (true) {
                short sample = phase < 960 ? (short) (22000 * Math.sin(phase * Math.PI / 24)
                        * Math.exp(-phase / 180.0)) : 0;
                stream.write(sample, sample);
                phase = (phase + 1) % 24000;
            }
        });
    }

    void file(Uri uri) { files(List.of(uri)); }

    void files(List<Uri> uris) {
        stop();
        List<Uri> queue = List.copyOf(uris);
        start(null, stream -> {
            for (Uri uri : queue) {
                skip = false;
                setLabel(displayName(uri), uri);
                decode(uri, stream);
                if (skip) stream.restart();
            }
        });
    }

    void link(String url) {
        stop();
        Uri uri = Uri.parse(url);
        start(uri.getHost() != null ? uri.getHost() : url, stream -> decode(uri, stream));
    }

    synchronized void pause() {
        if (worker == null || paused) return;
        paused = true;
        pauses++;
        sink.reset();
    }

    synchronized void resume() {
        paused = false;
        notifyAll();
    }

    synchronized boolean paused() { return paused; }

    void next() { skip = true; }

    String nowPlaying() { return label; }

    Uri nowUri() { return track; }

    private synchronized void setLabel(String text, Uri uri) {
        if (worker == Thread.currentThread()) { label = text; track = uri; }
    }

    private String displayName(Uri uri) {
        try (android.database.Cursor c = context.getContentResolver().query(uri,
                new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst() && c.getString(0) != null) return c.getString(0);
        } catch (RuntimeException unavailable) {
            // Fall back to the path.
        }
        String last = uri.getLastPathSegment();
        return last != null ? last : "Brano";
    }

    void capture(Intent data) {
        stop();
        consent = data;
        CaptureService.owner = this;
        try {
            context.startForegroundService(new Intent(context, CaptureService.class));
        } catch (RuntimeException e) {
            captureFailed(e);
        }
    }

    boolean pending() { return consent != null; }

    void captureFailed(Exception e) {
        stop();
        sink.message("Audio non disponibile (" + e + "). Prova un file locale o il metronomo.");
    }

    void beginCapture() {
        if (!pending()) return;
        MediaProjection session = context.getSystemService(MediaProjectionManager.class)
                .getMediaProjection(Activity.RESULT_OK, consent);
        consent = null;
        projection = session;
        session.registerCallback(new MediaProjection.Callback() {
            @Override public void onStop() {
                if (projection == session) {
                    stop();
                    sink.message("Condivisione terminata");
                }
            }
        }, main());
        start(LIVE, stream -> record(session, stream));
    }

    private void record(MediaProjection session, Stream stream) throws Exception {
        AudioPlaybackCaptureConfiguration config =
                new AudioPlaybackCaptureConfiguration.Builder(session)
                        .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                        .addMatchingUsage(AudioAttributes.USAGE_GAME)
                        .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                        .excludeUid(android.os.Process.myUid()).build();
        AudioFormat format = new AudioFormat.Builder().setSampleRate(48000)
                .setChannelMask(AudioFormat.CHANNEL_IN_STEREO)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build();
        AudioRecord recorder = new AudioRecord.Builder().setAudioPlaybackCaptureConfig(config)
                .setAudioFormat(format).setBufferSizeInBytes(38400).build();
        try {
            recorder.startRecording();
            short[] samples = new short[3840];
            AudioTimestamp ts = new AudioTimestamp();
            int silent = 0;
            long frames = 0;
            double origin = Double.NaN;
            while (!Thread.currentThread().isInterrupted()) {
                for (int got = 0; got < samples.length; ) {
                    int count = recorder.read(samples, got, samples.length - got);
                    if (count <= 0) throw new IllegalStateException("AudioRecord " + count);
                    got += count;
                }
                boolean quiet = true;
                for (short v : samples) if (v != 0) { quiet = false; break; }
                if (!quiet) {
                    if (silent >= 144000) report("Cattura attiva");
                    silent = 0;
                } else if ((silent += 1920) >= 144000 && silent < 144000 + 1920) {
                    report("Silenzio da 3 s. L’app potrebbe vietare la cattura. Prova un file locale.");
                }
                // Time packets from the capture clock, not from sleeping on System.nanoTime: the two
                // clocks drift apart over hours, which caused 220 ms resets and queue overflow.
                // origin = nanoTime (ms) of capture frame 0, low-passed to reject timestamp jitter.
                if (recorder.getTimestamp(ts, AudioTimestamp.TIMEBASE_MONOTONIC) == AudioRecord.SUCCESS) {
                    double o = ts.nanoTime / 1e6 - ts.framePosition / 48.0;
                    origin = Double.isNaN(origin) ? o : origin + 0.1 * (o - origin);
                }
                // NaN origin (no timestamp yet): Stream falls back to wall-clock pacing.
                double pts = Double.isNaN(origin) ? Double.NaN : origin + frames / 48.0 + 650;
                frames += 1920;
                if (stream.emit(samples, pts)) {
                    // Paused: the recorder overflowed, so drop stale audio and restart the clock mapping.
                    recorder.stop();
                    recorder.startRecording();
                    frames = 0;
                    origin = Double.NaN;
                }
            }
        } finally {
            recorder.release();
        }
    }

    private void decode(Uri uri, Stream stream) throws Exception {
        MediaExtractor extractor = new MediaExtractor();
        MediaCodec decoder = null;
        try {
            if ("http".equals(uri.getScheme()) || "https".equals(uri.getScheme()))
                extractor.setDataSource(uri.toString());
            else extractor.setDataSource(context, uri, null);
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                MediaFormat format = extractor.getTrackFormat(i);
                String mime = format.getString(MediaFormat.KEY_MIME);
                if (mime == null || !mime.startsWith("audio/")) continue;
                extractor.selectTrack(i);
                decoder = MediaCodec.createDecoderByType(mime);
                decoder.configure(format, null, null, 0);
                decoder.start();
                pump(extractor, decoder, stream);
                return;
            }
            throw new IllegalArgumentException("Nessuna traccia audio");
        } finally {
            if (decoder != null) decoder.release();
            extractor.release();
        }
    }

    private void pump(MediaExtractor input, MediaCodec codec, Stream stream) throws Exception {
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        boolean ended = false;
        int phase = 0;
        short lastL = 0, lastR = 0;
        while (!Thread.currentThread().isInterrupted() && !skip) {
            int index = ended ? -1 : codec.dequeueInputBuffer(5000);
            if (index >= 0) {
                int size = input.readSampleData(codec.getInputBuffer(index), 0);
                ended = size < 0;
                codec.queueInputBuffer(index, 0, Math.max(0, size), ended ? 0 : input.getSampleTime(),
                        ended ? MediaCodec.BUFFER_FLAG_END_OF_STREAM : 0);
                if (!ended) input.advance();
            }
            int output = codec.dequeueOutputBuffer(info, 5000);
            if (output < 0) continue;
            if (info.size > 0) {
                MediaFormat fmt = codec.getOutputFormat(output);
                int rate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                int channels = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                int encoding = fmt.getInteger(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT);
                if (channels < 1 || channels > 32 || rate < 8000 || rate > 384000
                        || encoding != AudioFormat.ENCODING_PCM_16BIT)
                    throw new IllegalArgumentException("Formato PCM non supportato");
                ByteBuffer pcm = codec.getOutputBuffer(output).order(ByteOrder.LITTLE_ENDIAN);
                while (pcm.remaining() >= channels * 2) {
                    // Mono is duplicated; with more channels only the first two are used.
                    short l = pcm.getShort(), r = channels > 1 ? pcm.getShort() : l;
                    pcm.position(pcm.position() + Math.max(0, channels - 2) * 2);
                    // Preserve fractional phase across decoder buffers.
                    while (phase < 48000) {
                        double f = phase / 48000.0;
                        stream.write((short) (lastL + (l - lastL) * f), (short) (lastR + (r - lastR) * f));
                        phase += rate;
                    }
                    phase -= 48000;
                    lastL = l;
                    lastR = r;
                }
            }
            codec.releaseOutputBuffer(output, false);
            if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                while (stream.pending()) stream.write((short) 0, (short) 0);
                return;
            }
        }
    }

    private class Stream {
        private final short[] buffer = new short[3840];
        private int fill, seenPauses;
        private long next;

        void write(short left, short right) throws InterruptedException {
            buffer[fill++] = left;
            buffer[fill++] = right;
            if (fill == buffer.length) {
                fill = 0;
                emit(buffer, Double.NaN);
            }
        }

        boolean pending() { return fill > 0; }

        void restart() {
            fill = 0;
            next = 0;
            synchronized (AudioEngine.this) {
                if (Thread.currentThread() == worker) sink.reset();
            }
        }

        /** Sends one packet; NaN pts = pace on System.nanoTime. Blocks while paused. Returns true after a pause. */
        boolean emit(short[] pcm, double pts) throws InterruptedException {
            boolean resumed = false;
            synchronized (AudioEngine.this) {
                while (paused && worker == Thread.currentThread()) AudioEngine.this.wait();
                if (worker != Thread.currentThread()) throw new InterruptedException();
                if (seenPauses != pauses) {
                    seenPauses = pauses;
                    next = 0; // fresh timestamps after resume
                    resumed = true;
                }
            }
            if (Double.isNaN(pts)) {
                long now = System.nanoTime();
                if (next == 0 || now - next > 220_000_000L) next = now;
                TimeUnit.NANOSECONDS.sleep(next - now);
                pts = next / 1e6 + 650;
                next += 40_000_000L;
            }
            ByteBuffer packet = ByteBuffer.allocate(7688).order(ByteOrder.LITTLE_ENDIAN).putDouble(pts);
            packet.asShortBuffer().put(pcm);
            synchronized (AudioEngine.this) {
                if (Thread.currentThread() != worker) throw new InterruptedException();
                if (!paused) sink.frame(packet.array());
            }
            return resumed;
        }
    }
}
