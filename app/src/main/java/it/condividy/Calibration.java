package it.condividy;

import android.media.*;
import java.nio.*;
import java.util.Arrays;

final class Calibration {
    private static final int RATE = 48000, GAP = 600, LEAD = 650;
    static final int LENGTH = (LEAD + 5 * GAP + 400) * 48;

    static short[] sweep(boolean remote) {
        short[] wave = new short[960];
        for (int i = 0; i < wave.length; i++) {
            double t = i / (double) RATE;
            double phase = remote ? 4000*t - 75000*t*t : 1000*t + 75000*t*t;
            wave[i] = (short)(9000 * Math.sin(2*Math.PI*phase) * Math.sin(Math.PI*i/wave.length));
        }
        return wave;
    }

    // Normalized correlation rejects volume changes and silence. Search at 1/48 ms resolution.
    private static int detect(short[] recording, short[] wave, int expected) {
        double energy = 0;
        for (int i = 0; i < wave.length; i += 4) energy += wave[i]*wave[i];
        double best = .16;
        int peak = -1;
        for (int pos = expected - 240*48; pos < expected + 350*48; pos++) {
            double dot = 0, power = 0;
            for (int i = 0; i < wave.length; i += 4) {
                int sample = recording[pos+i];
                dot += sample*wave[i];
                power += sample*sample;
            }
            if (power < 240*25) continue;
            double score = dot*dot / (energy*power);
            if (score > best) {
                peak = pos;
                best = score;
            }
        }
        return peak;
    }

    static double residual(short[] recording) {
        double[] delays = new double[3];
        short[] master = sweep(false), client = sweep(true);
        for (int i = 0; i < delays.length; i++) {
            int expected = (LEAD + 2*i*GAP)*48;
            int a = detect(recording, master, expected);
            int b = detect(recording, client, expected + GAP*48);
            if (a < 0 || b < 0) return Double.NaN;
            delays[i] = (b-a)/48.0 - GAP;
        }
        Arrays.sort(delays);
        return delays[2]-delays[0] <= 2 ? delays[1] : Double.NaN;
    }

    static double measure(LanServer.Target master, LanServer.Target client) throws InterruptedException {
        int min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        AudioRecord mic = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(min, 48000));
        short[] recording = new short[LENGTH];
        try {
            mic.startRecording();
            read(mic, recording, 0, 4800);
            double first = System.nanoTime()/1e6 + LEAD;
            int cursor = 0;
            for (int i = 0; i < 6; i++) {
                if (Thread.interrupted()) throw new InterruptedException();
                boolean remote = i%2 == 1;
                ByteBuffer packet = ByteBuffer.allocate(3848).order(ByteOrder.LITTLE_ENDIAN);
                packet.putDouble(first + i*GAP).asShortBuffer().put(sweep(remote));
                (remote ? client : master).enqueue(packet.array());
                int end = i == 5 ? LENGTH : (i+1)*GAP*48;
                read(mic, recording, cursor, end);
                cursor = end;
            }
        } finally {
            mic.release();
        }
        return residual(recording);
    }

    private static void read(AudioRecord mic, short[] samples, int from, int end) throws InterruptedException {
        while (from < end) {
            if (Thread.interrupted()) throw new InterruptedException();
            int n = mic.read(samples, from, Math.min(1920, end-from));
            if (n <= 0) throw new IllegalStateException("Microfono non disponibile");
            from += n;
        }
    }
}
