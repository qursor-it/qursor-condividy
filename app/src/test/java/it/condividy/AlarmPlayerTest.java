package it.condividy;

import org.junit.Test;
import static org.junit.Assert.*;

public class AlarmPlayerTest {
    @Test public void correctionInsertsSkipsOrIgnoresJitter() {
        assertEquals(0, AlarmPlayer.correction(1000, 998.5));
        assertEquals(0, AlarmPlayer.correction(1000, 1001.9));
        assertEquals(650 * 48, AlarmPlayer.correction(1650, 1000));
        assertEquals(-5 * 48, AlarmPlayer.correction(1000, 1005));
    }
}
