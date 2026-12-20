package it.condividy;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import fi.iki.elonen.NanoWSD;
import java.io.*;
import java.net.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.*;
import java.util.concurrent.*;

public final class LanServer extends NanoWSD {
    public interface Target { void enqueue(byte[] monoPcmPacket); }
    public interface Assets { InputStream open(String path) throws IOException; }
    private final Assets assets;
    private final String token = UUID.randomUUID().toString();
    private final Set<Peer> peers = ConcurrentHashMap.newKeySet();

    public LanServer(Assets assets) {
        super(8787);
        this.assets = assets;
    }

    public String url(String host) { return "http://" + host + ":8787/?token=" + token; }

    public List<String> addresses() throws SocketException {
        List<String> hosts = new ArrayList<>();
        for (NetworkInterface nic : Collections.list(NetworkInterface.getNetworkInterfaces())) {
            for (InetAddress ip : Collections.list(nic.getInetAddresses())) {
                if (ip instanceof Inet4Address && ip.isSiteLocalAddress())
                    hosts.add(ip.getHostAddress());
            }
        }
        hosts.sort(Comparator.comparing(host -> !host.startsWith("192.168.")));
        return hosts;
    }

    public BitMatrix qr(String host, int size) throws WriterException {
        return new QRCodeWriter().encode(url(host), BarcodeFormat.QR_CODE, size, size);
    }

    @Override public Response serve(IHTTPSession s) {
        if (isWebsocketRequested(s) || s.getUri().equals("/")) {
            if (!token.equals(s.getParms().get("token")) ||
                    (isWebsocketRequested(s) && !s.getUri().equals("/ws")))
                return newFixedLengthResponse(Response.Status.FORBIDDEN, MIME_PLAINTEXT, "Sessione non valida");
        }
        return super.serve(s);
    }

    @Override protected Response serveHttp(IHTTPSession s) {
        String path = s.getUri();
        String mime;
        switch (path) {
            case "/": path = "/index.html"; mime = "text/html"; break;
            case "/client.js": case "/sync.js": mime = "text/javascript"; break;
            case "/style.css": mime = "text/css"; break;
            default: return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "404");
        }
        try {
            Response r = newChunkedResponse(Response.Status.OK, mime + "; charset=utf-8", assets.open(path.substring(1)));
            r.addHeader("Cache-Control", "no-store");
            r.addHeader("Referrer-Policy", "no-referrer");
            return r;
        } catch (IOException e) {
            return newFixedLengthResponse(Response.Status.INTERNAL_ERROR, MIME_PLAINTEXT, "Risorsa mancante");
        }
    }

    @Override protected WebSocket openWebSocket(IHTTPSession s) { return new Peer(s); }
    /** Stereo internal frame (7688 bytes) -> one ADPCM packet per peer, using its channel. */
    public void frame(byte[] stereo) {
        ByteBuffer in = ByteBuffer.wrap(stereo).order(ByteOrder.LITTLE_ENDIAN);
        double pts = in.getDouble();
        short[] l = new short[1920], r = new short[1920];
        for (int i = 0; i < 1920; i++) { l[i] = in.getShort(); r[i] = in.getShort(); }
        // ADPCM noise is audible on music: send clean PCM unless many satellites need the bandwidth.
        boolean clean = peers.size() <= CLEAN_PEERS;
        for (Peer p : peers) {
            char c = p.channel;
            short[] mono = c == 'L' ? l : c == 'R' ? r : new short[1920];
            if (mono != l && mono != r) for (int i = 0; i < 1920; i++) mono[i] = (short) ((l[i] + r[i]) >> 1);
            p.enqueue(clean ? pcm(pts, mono) : adpcm(pts, mono, p.index));
        }
    }

    private static final int[] STEPS = {7,8,9,10,11,12,13,14,16,17,19,21,23,25,28,31,34,37,41,45,50,55,60,66,73,80,88,97,107,118,130,143,157,173,190,209,230,253,279,307,337,371,408,449,494,544,598,658,724,796,876,963,1060,1166,1282,1411,1552,1707,1878,2066,2272,2499,2749,3024,3327,3660,4026,4428,4871,5358,5894,6484,7132,7845,8630,9493,10442,11487,12635,13899,15289,16818,18500,20350,22385,24623,27086,29794,32767};
    private static final int[] ADJUST = {-1, -1, -1, -1, 2, 4, 6, 8};

    static final int CLEAN_PEERS = 8;

    private volatile String nowJson = nowJson(null, null), coverJson = coverJson(null);

    /** What is playing, for the satellites: title (null = nothing), artist and a small JPEG cover. */
    public void now(String title, String artist, byte[] cover) {
        nowJson = nowJson(title, artist);
        coverJson = coverJson(title == null ? null : cover);
        for (Peer p : peers) p.sendNow();
    }

    static String nowJson(String title, String artist) {
        JsonObject o = new JsonObject();
        o.addProperty("type", "now");
        if (title != null && !title.isBlank()) o.addProperty("title", cap(title, 120));
        if (title != null && !title.isBlank() && artist != null && !artist.isBlank()) o.addProperty("artist", cap(artist, 120));
        return o.toString();
    }

    static String coverJson(byte[] jpeg) {
        JsonObject o = new JsonObject();
        o.addProperty("type", "cover");
        if (jpeg != null && jpeg.length > 0 && jpeg.length <= 150_000) o.addProperty("data", Base64.getEncoder().encodeToString(jpeg));
        return o.toString();
    }

    private static String cap(String s, int n) { s = s.trim(); return s.length() > n ? s.substring(0, n - 1) + "…" : s; }

    /** Uncompressed mono wire packet (3848 bytes), same layout as calibration packets. */
    public static byte[] pcm(double pts, short[] mono) {
        ByteBuffer out = ByteBuffer.allocate(3848).order(ByteOrder.LITTLE_ENDIAN).putDouble(pts);
        out.asShortBuffer().put(mono);
        return out.array();
    }

    /** IMA ADPCM wire packet (972 bytes). indexState[0] is the step index carried between packets. */
    public static byte[] adpcm(double pts, short[] mono, int[] indexState) {
        ByteBuffer out = ByteBuffer.allocate(972).order(ByteOrder.LITTLE_ENDIAN);
        int pred = mono[0], index = indexState[0];
        out.putDouble(pts).putShort((short) pred).put((byte) index).put((byte) 0);
        for (int i = 0; i < 1920; i++) {
            int step = STEPS[index], delta = mono[i] - pred, code = 0;
            if (delta < 0) { code = 8; delta = -delta; }
            if (delta >= step) { code |= 4; delta -= step; }
            if (delta >= step >> 1) { code |= 2; delta -= step >> 1; }
            if (delta >= step >> 2) code |= 1;
            // Same formula as the decoder, so both states stay identical.
            int diff = step >> 3;
            if ((code & 4) != 0) diff += step;
            if ((code & 2) != 0) diff += step >> 1;
            if ((code & 1) != 0) diff += step >> 2;
            pred = Math.max(-32768, Math.min(32767, (code & 8) != 0 ? pred - diff : pred + diff));
            index = Math.max(0, Math.min(88, index + ADJUST[code & 7]));
            int at = 12 + i / 2;
            out.put(at, (byte) ((i & 1) == 0 ? code : out.get(at) | code << 4));
        }
        indexState[0] = index;
        return out.array();
    }
    public void reset() { for (Peer p : peers) p.enqueue(null); }

    public String status() {
        StringBuilder text = new StringBuilder();
        for (Peer p : peers) text.append(p.name).append("  ·  ").append(p.status).append("\n");
        return text.length() == 0 ? "In attesa di connessioni" : text.toString();
    }

    public List<Peer> peers() { return new ArrayList<>(peers); }

    public List<Peer> readyPeers() {
        List<Peer> ready = new ArrayList<>();
        for (Peer p : peers) if (p.ready) ready.add(p);
        return ready;
    }

    public final class Peer extends WebSocket implements Target {
        public final String host;
        volatile boolean ready;
        public volatile double trim;
        public volatile String name;
        public volatile double volume = 1;
        public volatile char channel = 'S';
        final int[] index = new int[1];
        volatile String status = "Connessione";
        // Keep slow receivers off the audio thread and discard stale audio.
        final ThreadPoolExecutor writer = new ThreadPoolExecutor(1,1,0,TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(10), new ThreadPoolExecutor.DiscardOldestPolicy());

        Peer(IHTTPSession s) {
            super(s);
            host = s.getRemoteIpAddress().equals("127.0.0.1") ? "Master" : s.getRemoteIpAddress();
            name = host;
        }

        protected void onOpen() {
            peers.add(this);
            sendNow();
        }

        void sendNow() {
            writer.execute(() -> {
                try {
                    send(nowJson);
                    send(coverJson);
                } catch (IOException e) { onException(e); }
            });
        }

        protected void onClose(WebSocketFrame.CloseCode code, String reason, boolean remote) {
            peers.remove(this);
            writer.shutdownNow();
        }
        protected void onPong(WebSocketFrame f) {}
        protected void onException(IOException e) { onClose(null, "", false); }

        public void setTrim(double value) {
            if (!Double.isFinite(value) || Math.abs(value) > 200) return;
            writer.execute(() -> {
                try { send("{\"type\":\"adjust\",\"trim\":" + value + "}"); }
                catch (IOException e) { onException(e); }
            });
        }

        public void setVolume(double v) {
            if (!Double.isFinite(v)) return;
            double value = Math.max(0, Math.min(1, v));
            writer.execute(() -> {
                try { send("{\"type\":\"volume\",\"value\":" + value + "}"); }
                catch (IOException e) { onException(e); }
            });
        }

        public void setChannel(char c) { if (c == 'L' || c == 'R' || c == 'S') channel = c; }

        public void enqueue(byte[] packet) {
            if (packet == null) writer.getQueue().clear();
            writer.execute(() -> {
                try {
                    if (packet == null) send("{\"type\":\"reset\"}");
                    else send(packet);
                } catch (IOException e) { onException(e); }
            });
        }

        protected void onMessage(WebSocketFrame f) {
            double t1 = System.nanoTime()/1e6;
            if (f.getBinaryPayload().length > 1024) return;
            try {
                JsonObject m = JsonParser.parseString(f.getTextPayload()).getAsJsonObject();
                switch (m.get("type").getAsString()) {
                    case "ping":
                        double t0 = m.get("t0").getAsDouble();
                        if (Double.isFinite(t0))
                            send("{\"type\":\"pong\",\"t0\":" + t0 + ",\"t1\":" + t1 + ",\"t2\":" + System.nanoTime()/1e6 + "}");
                        break;
                    case "status":
                        try {
                            double v = m.get("volume").getAsDouble();
                            if (Double.isFinite(v)) volume = Math.max(0, Math.min(1, v));
                            String n = m.get("name").getAsString().trim();
                            if (!n.isEmpty()) name = n.length() > 24 ? n.substring(0, 24) : n;
                        } catch (RuntimeException optional) {
                            // Older clients omit these fields.
                        }
                        double reported = m.get("trim").getAsDouble();
                        if (!Double.isFinite(reported) || Math.abs(reported) > 200) return;
                        trim = reported;
                        ready = "playing".equals(m.get("state").getAsString()) ||
                                "waiting".equals(m.get("state").getAsString());
                        status = String.format(Locale.ITALY, "%.24s\nRete %.1f ms · Uscita ~%.0f ms · Trim %+.1f ms",
                            "playing".equals(m.get("state").getAsString()) ? "In ascolto" : ready ? "In attesa" : "In pausa",
                            m.get("rtt").getAsDouble(), m.get("latency").getAsDouble(), m.get("trim").getAsDouble());
                }
            } catch (RuntimeException invalid) {
                // Incomplete telemetry has no effect on streaming.
            } catch (IOException e) { onException(e); }
        }
    }
}
