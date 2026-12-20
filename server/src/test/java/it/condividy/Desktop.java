package it.condividy;

import javax.sound.sampled.*;
import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.util.concurrent.TimeUnit;

public final class Desktop {
    private static final AudioFormat PCM = new AudioFormat(48000, 16, 2, true, false);

    private static InputStream source(String[] args) throws Exception {
        if (args.length > 0)
            return AudioSystem.getAudioInputStream(PCM, AudioSystem.getAudioInputStream(new File(args[0])));
        ByteBuffer beat = ByteBuffer.allocate(96000).order(ByteOrder.LITTLE_ENDIAN);
        for (int i = 0; i < 960; i++)
        {
            short click = (short) (22000 * Math.sin(i * Math.PI / 24) * Math.exp(-i / 180.0));
            beat.putShort(click).putShort(click);
        }
        return new ByteArrayInputStream(beat.array());
    }

    public static void main(String[] args) throws Exception {
        LanServer server = new LanServer(path -> Files.newInputStream(Path.of("web", path)));
        server.start(0, false);
        try {
            System.out.println(server.url("127.0.0.1"));
            for (String host : server.addresses()) {
                System.out.println(server.url(host));
                boolean plain = System.getenv("NO_COLOR") != null;
                System.out.print(plain ? server.qr(host, 0).toString("  ", "##")
                    : server.qr(host, 0).toString("\033[40m  ", "\033[107m  ", "\033[0m\n"));
            }
            long next = System.nanoTime();
            String status = "";
            byte[] samples = new byte[7680];
            int used = 0;
            int frames = 0;
            while (true) {
                try (InputStream audio = source(args)) {
                    int start = used;
                    while (true) {
                        used += audio.readNBytes(samples, used, samples.length - used);
                        if (used < samples.length) {
                            if (used == start) throw new EOFException("Audio vuoto");
                            break;
                        }
                        used = 0;
                        start = -1;
                        TimeUnit.NANOSECONDS.sleep(next - System.nanoTime());
                        if (System.nanoTime() - next > 200_000_000L) {
                            server.reset();
                            next = System.nanoTime();
                        }
                        server.frame(ByteBuffer.allocate(7688).order(ByteOrder.LITTLE_ENDIAN)
                            .putDouble(next / 1e6 + 650).put(samples).array());
                        next += 40_000_000L;
                        if (frames++ % 25 == 0 && !status.equals(server.status())) {
                            status = server.status();
                            System.out.println(status);
                        }
                    }
                }
            }
        } finally {
            server.stop();
        }
    }
}
