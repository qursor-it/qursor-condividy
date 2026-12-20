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
}
