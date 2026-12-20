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
import java.util.*;
import java.util.concurrent.*;

public final class LanServer extends NanoWSD {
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
    public void frame(byte[] packet) { for (Peer p : peers) p.enqueue(packet); }
    public void reset() { for (Peer p : peers) p.enqueue(null); }

    public String status() {
        StringBuilder text = new StringBuilder();
        for (Peer p : peers) text.append(p.host).append("  ·  ").append(p.status).append("\n");
        return text.length() == 0 ? "In attesa di connessioni" : text.toString();
    }

    public List<Peer> readyPeers() {
        List<Peer> ready = new ArrayList<>();
        for (Peer p : peers) if (p.ready) ready.add(p);
        return ready;
    }

    public final class Peer extends WebSocket {
        public final String host;
        volatile boolean ready;
        public volatile double trim;
        volatile String status = "Connessione";
        // Keep slow receivers off the audio thread and discard stale audio.
        final ThreadPoolExecutor writer = new ThreadPoolExecutor(1,1,0,TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(10), new ThreadPoolExecutor.DiscardOldestPolicy());

        Peer(IHTTPSession s) {
            super(s);
            host = s.getRemoteIpAddress().equals("127.0.0.1") ? "Master" : s.getRemoteIpAddress();
        }

        protected void onOpen() { peers.add(this); }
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
