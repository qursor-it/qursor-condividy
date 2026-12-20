package it.condividy;

import org.junit.Test;
import static org.junit.Assert.*;

public class AlarmPlayerTest {
    @Test public void rateCorrectsSmoothlyAndIsBounded() {
        assertEquals(48000, AlarmPlayer.rate(0));
        assertEquals(48004, AlarmPlayer.rate(1));
        assertEquals(47992, AlarmPlayer.rate(-2));
        assertEquals(48048, AlarmPlayer.rate(500));
        assertEquals(47952, AlarmPlayer.rate(-500));
    }

    private static byte[] stereo(int l, int r) {
        java.nio.ByteBuffer b = java.nio.ByteBuffer.allocate(7688).order(java.nio.ByteOrder.LITTLE_ENDIAN).putDouble(5);
        for (int i = 0; i < 1920; i++) b.putShort((short) l).putShort((short) r);
        return b.array();
    }

    @Test public void mixSelectsChannelAppliesVolumeAndDuplicatesMono() {
        short[] out = new short[3840];
        assertEquals(5, AlarmPlayer.mix(stereo(1000, -3000), 'L', 1, out), 0);
        assertEquals(1000, out[0]); assertEquals(1000, out[1]);
        AlarmPlayer.mix(stereo(1000, -3000), 'R', .5, out);
        assertEquals(-1500, out[3838]); assertEquals(-1500, out[3839]);
        AlarmPlayer.mix(stereo(1000, -3000), 'S', 1, out);
        assertEquals(-1000, out[10]);
        byte[] mono = java.nio.ByteBuffer.allocate(3848).order(java.nio.ByteOrder.LITTLE_ENDIAN).putDouble(1).putShort((short) 7).array();
        AlarmPlayer.mix(mono, 'R', .1, out);
        assertEquals(7, out[0]); assertEquals(7, out[1]);
    }

    @Test public void rmsIsScaledClampedAndSkipsCutSamples() {
        short[] pcm = new short[3840];
        assertEquals(0, AlarmPlayer.rms(pcm, 0), 0);
        java.util.Arrays.fill(pcm, 1920, 3840, (short) 4096);
        assertEquals(.5, AlarmPlayer.rms(pcm, 1920), 1e-9); // 4096/32768 * 4
        java.util.Arrays.fill(pcm, (short) 32767);
        assertEquals(1, AlarmPlayer.rms(pcm, 0), 0);
    }

    @Test public void toneKeepsBassTamesHighsAndSoftensPeaks() {
        assertEquals(.3, AlarmPlayer.soft(.3), 0);
        assertTrue(AlarmPlayer.soft(2) < 1 && AlarmPlayer.soft(2) > .9);
        assertEquals(-AlarmPlayer.soft(.8), AlarmPlayer.soft(-.8), 0);
        assertTrue(peak(20) < peak(100) / 3);      // sub-bass protection
        assertTrue(peak(100) > peak(1000));        // bass is lifted, not cut
        assertTrue(peak(8000) < peak(1000) * .85); // highs are tamed
    }

    private static int peak(double hz) {
        AlarmPlayer.Tone t = new AlarmPlayer.Tone();
        int max = 0;
        for (int i = 0; i < 48000; i++) {
            int v = t.apply((short) (10000 * Math.sin(2 * Math.PI * hz * i / 48000)));
            if (i > 24000) max = Math.max(max, Math.abs(v));
        }
        return max;
    }
}
