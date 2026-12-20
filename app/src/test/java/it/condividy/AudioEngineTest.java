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
                assertEquals(3848, packet.length);
                ByteBuffer pcm = ByteBuffer.wrap(packet).order(ByteOrder.LITTLE_ENDIAN);
                double pts = pcm.getDouble();
                if (i == 0) first = pts;
                assertEquals(first + 40 * i, pts, 0.001);
                for (int j = 0; j < 1920; j++) {
                    int phase = (i * 1920 + j) % 24000;
                    short sample = pcm.getShort();
                    if (phase >= 960) assertEquals(0, sample);
                    if (phase == 12) assertTrue(sample > 20000);
                }
            }
        } finally {
            engine.stop();
        }
        assertNull(frames.poll(100, TimeUnit.MILLISECONDS));
    }
}
