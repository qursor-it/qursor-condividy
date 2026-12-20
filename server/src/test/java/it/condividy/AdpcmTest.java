package it.condividy;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.junit.Test;
import static org.junit.Assert.*;

public class AdpcmTest {
    private static final int[] STEPS = {7,8,9,10,11,12,13,14,16,17,19,21,23,25,28,31,34,37,41,45,50,55,60,66,73,80,88,97,107,118,130,143,157,173,190,209,230,253,279,307,337,371,408,449,494,544,598,658,724,796,876,963,1060,1166,1282,1411,1552,1707,1878,2066,2272,2499,2749,3024,3327,3660,4026,4428,4871,5358,5894,6484,7132,7845,8630,9493,10442,11487,12635,13899,15289,16818,18500,20350,22385,24623,27086,29794,32767};
    private static final int[] ADJUST = {-1, -1, -1, -1, 2, 4, 6, 8};

    // Decoder written straight from the contract.
    private static short[] decode(byte[] p) {
        assertEquals(972, p.length);
        ByteBuffer b = ByteBuffer.wrap(p).order(ByteOrder.LITTLE_ENDIAN);
        int pred = b.getShort(8), index = p[10] & 255;
        assertEquals(0, p[11]);
        short[] out = new short[1920];
        for (int i = 0; i < 1920; i++) {
            int code = (p[12 + i / 2] >> ((i & 1) * 4)) & 15, step = STEPS[index], diff = step >> 3;
            if ((code & 4) != 0) diff += step;
            if ((code & 2) != 0) diff += step >> 1;
            if ((code & 1) != 0) diff += step >> 2;
            pred = Math.max(-32768, Math.min(32767, (code & 8) != 0 ? pred - diff : pred + diff));
            index = Math.max(0, Math.min(88, index + ADJUST[code & 7]));
            out[i] = (short) pred;
        }
        return out;
    }

    private static double snr(short[] a, short[] b) {
        double s = 0, e = 0;
        for (int i = 0; i < a.length; i++) { s += (double) a[i] * a[i]; e += (double) (a[i] - b[i]) * (a[i] - b[i]); }
        return 10 * Math.log10(s / Math.max(e, 1e-9));
    }

    @Test public void sineRoundTripsWithLowErrorAcrossPackets() {
        int[] state = new int[1];
        for (int n = 0; n < 5; n++) {
            short[] in = new short[1920];
            for (int i = 0; i < in.length; i++) in[i] = (short) (12000 * Math.sin(2 * Math.PI * 440 * (n * 1920 + i) / 48000.0));
            byte[] p = LanServer.adpcm(123.5 + 40 * n, in, state);
            assertEquals(123.5 + 40 * n, ByteBuffer.wrap(p).order(ByteOrder.LITTLE_ENDIAN).getDouble(), 0);
            assertTrue(snr(in, decode(p)) > 20);
        }
    }

    @Test public void silenceAndSquareStayBounded() {
        int[] state = new int[1];
        short[] silence = new short[1920];
        for (short s : decode(LanServer.adpcm(0, silence, new int[1]))) assertTrue(Math.abs(s) <= 1);
        short[] square = new short[1920];
        for (int i = 0; i < square.length; i++) square[i] = (i / 24) % 2 == 0 ? Short.MAX_VALUE : Short.MIN_VALUE;
        short[] out = decode(LanServer.adpcm(0, square, state));
        assertEquals(1920, out.length);
        // After the step index ramps up, the decoder tracks full-scale edges.
        assertTrue(out[1000] > 20000 || out[1000 + 24] > 20000);
    }
}
