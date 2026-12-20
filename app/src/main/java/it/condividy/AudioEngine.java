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
import java.util.concurrent.TimeUnit;

final class AudioEngine {
    interface Sink {
        void frame(byte[] packet);
        void reset();
        void message(String text);
    }

    private final Context context;
    private final Sink sink;
    private Handler main() { return new Handler(Looper.getMainLooper()); }
    private Thread worker;
    private Intent consent;
    private MediaProjection projection;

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
        if (CaptureService.owner == this) {
            CaptureService.owner = null;
            context.stopService(new Intent(context, CaptureService.class));
        }
        sink.reset();
    }

    private interface Source { void play(Stream stream) throws Exception; }

    private void start(Source source) {
        worker = new Thread(() -> {
            try {
                source.play(new Stream());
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
        start(stream -> {
            int phase = 0;
            while (true) {
                short sample = phase < 960 ? (short) (22000 * Math.sin(phase * Math.PI / 24)
                        * Math.exp(-phase / 180.0)) : 0;
                stream.write(sample);
                phase = (phase + 1) % 24000;
            }
        });
    }

    void file(Uri uri) {
        stop();
        start(stream -> decode(uri, stream));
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
        start(stream -> record(session, stream));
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
            int silent = 0;
            while (!Thread.currentThread().isInterrupted()) {
                int count = recorder.read(samples, 0, samples.length);
                if (count <= 0) throw new IllegalStateException("AudioRecord " + count);
                for (int i = 0; i + 1 < count; i += 2) {
                    short sample = (short) ((samples[i] + samples[i + 1]) / 2);
                    if (sample != 0) {
                        if (silent >= 144000) report("Cattura attiva");
                        silent = 0;
                    } else if (++silent == 144000) {
                        report("Silenzio da 3 s. L’app potrebbe vietare la cattura. Prova un file locale.");
                    }
                    stream.write(sample);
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
            extractor.setDataSource(context, uri, null);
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
        short last = 0;
        while (!Thread.currentThread().isInterrupted()) {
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
                    int sum = 0;
                    for (int ch = 0; ch < channels; ch++) sum += pcm.getShort();
                    short sample = (short) (sum / channels);
                    // Preserve fractional phase across decoder buffers.
                    while (phase < 48000) {
                        stream.write((short) (last + (sample - last) * (phase / 48000.0)));
                        phase += rate;
                    }
                    phase -= 48000;
                    last = sample;
                }
            }
            codec.releaseOutputBuffer(output, false);
            if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                while (stream.packet.position() > 8) stream.write((short) 0);
                return;
            }
        }
    }

    private class Stream {
        private ByteBuffer packet = createPacket();
        private long next;

        private ByteBuffer createPacket() {
            return ByteBuffer.allocate(3848).order(ByteOrder.LITTLE_ENDIAN).putDouble(0);
        }

        void write(short sample) throws InterruptedException {
            packet.putShort(sample);
            if (packet.hasRemaining()) return;
            long now = System.nanoTime();
            if (next == 0 || now - next > 220_000_000L) next = now;
            TimeUnit.NANOSECONDS.sleep(next - now);
            packet.putDouble(0, next / 1e6 + 650);
            synchronized (AudioEngine.this) {
                if (Thread.currentThread() != worker) throw new InterruptedException();
                sink.frame(packet.array());
            }
            next += 40_000_000L;
            packet = createPacket();
        }
    }
}
