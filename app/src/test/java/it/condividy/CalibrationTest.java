package it.condividy;

import java.util.Random;
import org.junit.Test;
import static org.junit.Assert.*;

public class CalibrationTest {
    private short[] room(double delay, boolean missing, boolean unstable) {
        short[] mic = new short[Calibration.LENGTH];
        Random noise = new Random(7);
        for (int i=0; i<mic.length; i++) mic[i] = (short)(noise.nextInt(501)-250);
        for (int i=0; i<6; i++) {
            boolean remote = i%2 == 1;
            if (missing && remote) continue;
            short[] wave = Calibration.sweep(remote);
            int start = (650 + i*600 + 53)*48 + (remote ? (int)Math.round(delay*48) : 0);
            if (unstable && i == 3) start += 10*48;
            for (int k=0; k<wave.length; k++) {
                int sample = remote ? -wave[k]/5 : wave[k];
                mic[start+k] += sample;
                mic[start+k+311] += sample/3;
            }
        }
        return mic;
    }

    @Test public void estimatesAndCorrectsBothDirections() {
        for (double d : new double[]{-178.4, 0, 3.75, 141.23}) {
            double estimate = Calibration.residual(room(d, false, false));
            assertEquals(d, estimate, .05);
            double trim = Math.round(-estimate*10)/10.0;
            assertEquals(0, Calibration.residual(room(d+trim, false, false)), .1);
        }
    }

    @Test public void rejectsInconsistentOrMissingPulses() {
        assertTrue(Double.isNaN(Calibration.residual(room(20, false, true))));
        assertTrue(Double.isNaN(Calibration.residual(room(20, true, false))));
        assertTrue(Double.isNaN(Calibration.residual(new short[Calibration.LENGTH])));
    }
}
