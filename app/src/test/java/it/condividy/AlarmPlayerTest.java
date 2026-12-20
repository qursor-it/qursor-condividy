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
}
