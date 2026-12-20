package it.condividy;

import org.junit.Test;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import static org.junit.Assert.*;

public class AudioEngineTest implements AudioEngine.Sink {
    private final LinkedBlockingQueue<byte[]> frames = new LinkedBlockingQueue<>();

    public void frame(byte[] packet) { frames.add(packet); }
    public void message(String text) { fail(text); }
    public void reset() { frames.clear(); }

    @Test public void clickAt120BpmAcrossPacketBoundaries() throws Exception {
        AudioEngine engine = new AudioEngine(null, this);
        try {
            engine.click();
            double first = 0;
            for (int i = 0; i < 26; i++) {
                byte[] packet = frames.poll(2, TimeUnit.SECONDS);
                assertNotNull(packet);
                assertEquals(7688, packet.length);
                ByteBuffer pcm = ByteBuffer.wrap(packet).order(ByteOrder.LITTLE_ENDIAN);
                double pts = pcm.getDouble();
                if (i == 0) first = pts;
                assertEquals(first + 40 * i, pts, 0.001);
                for (int j = 0; j < 1920; j++) {
                    int phase = (i * 1920 + j) % 24000;
                    short sample = pcm.getShort();
                    assertEquals(sample, pcm.getShort());
                    if (phase >= 960) assertEquals(0, sample);
                    if (phase == 12) assertTrue(sample > 20000);
                }
            }
        } finally {
            engine.stop();
        }
        assertNull(frames.poll(100, TimeUnit.MILLISECONDS));
    }

    @Test public void pauseStopsFramesAndResumeRestartsTimestamps() throws Exception {
        AudioEngine engine = new AudioEngine(null, this);
        try {
            engine.click();
            assertEquals("Metronomo", engine.nowPlaying());
            byte[] first = frames.poll(2, TimeUnit.SECONDS);
            assertNotNull(first);
            engine.pause();
            assertTrue(engine.paused());
            Thread.sleep(300);
            frames.clear();
            assertNull(frames.poll(300, TimeUnit.MILLISECONDS));
            engine.resume();
            assertFalse(engine.paused());
            byte[] after = frames.poll(2, TimeUnit.SECONDS);
            assertNotNull(after);
            double a = ByteBuffer.wrap(first).order(ByteOrder.LITTLE_ENDIAN).getDouble();
            double b = ByteBuffer.wrap(after).order(ByteOrder.LITTLE_ENDIAN).getDouble();
            assertTrue(b - a > 500);
        } finally {
            engine.stop();
        }
        assertNull(engine.nowPlaying());
    }
}
