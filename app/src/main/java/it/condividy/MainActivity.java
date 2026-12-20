package it.condividy;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.media.AudioManager;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Bundle;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import com.google.zxing.common.BitMatrix;
import java.util.*;

public final class MainActivity extends Activity implements AudioEngine.Sink, OrbitView.Host {
    private static final int FILE = 1, LIVE = 2, CALIBRATE = 3;
    private Thread calibration;
    private FrameLayout root;
    private OrbitView orbit;
    private Onboarding onboarding;
    private Guide guide;
    private LanServer server;
    private AudioEngine audio;
    private AlarmPlayer alarm;
    private NowPlaying nowPlaying;
    private Bitmap qrImage;
    private String qrHost;
    private boolean queue;
    private int network;
    private final Set<LanServer.Peer> pushed = Collections.newSetFromMap(new IdentityHashMap<>());

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        setVolumeControlStream(AudioManager.STREAM_ALARM);
        getWindow().setStatusBarColor(Color.BLACK);
        getWindow().setNavigationBarColor(Color.BLACK);
        root = new FrameLayout(this);
        root.setBackgroundColor(OrbitView.BG);
        root.setKeepScreenOn(true);
        root.setFitsSystemWindows(true);
        setContentView(root);
        server = new LanServer(getAssets()::open);
        try {
            server.start(15000, true);
        } catch (Exception e) {
            TextView t = new TextView(this);
            t.setTextColor(OrbitView.FG);
            t.setPadding(48, 48, 48, 48);
            t.setText("Server non disponibile · " + e);
            root.addView(t);
            return;
        }
        orbit = new OrbitView(this, this);
        root.addView(orbit, -1, -1);
        alarm = new AlarmPlayer(m -> runOnUiThread(() -> orbit.setMessage(m)));
        audio = new AudioEngine(this, this);
        nowPlaying = new NowPlaying(this, audio, server);
        showNetwork();
        orbit.post(this::tick);
        if (getSharedPreferences("condividy", 0).getBoolean("onboarded", false)) return;
        onboarding = new Onboarding(this, () -> {
            getSharedPreferences("condividy", 0).edit().putBoolean("onboarded", true).apply();
            root.removeView(onboarding);
            onboarding = null;
            help();
        });
        root.addView(onboarding, -1, -1);
    }

    private void tick() {
        if (isDestroyed()) return;
        List<LanServer.Peer> peers = server.peers();
        pushed.retainAll(peers);
        // A reconnected phone comes back with default channel/volume: restore what the user set.
        for (LanServer.Peer p : peers)
            if (pushed.add(p) && orbit.known(p.host)) {
                p.setChannel(orbit.channel(p.host));
                p.setVolume(orbit.volume(p.host));
            }
        nowPlaying.poll();
        refresh();
        orbit.postDelayed(this::tick, 1000);
    }

    // ---- OrbitView.Host
    public void sat(String key, char channel, double volume) {
        if ("tu".equals(key)) {
            alarm.setChannel(channel);
            alarm.setVolume(volume);
            return;
        }
        for (LanServer.Peer p : server.peers())
            if (p.host.equals(key)) {
                p.setChannel(channel);
                p.setVolume(volume);
            }
    }

    public void source(int which) {
        cancelCalibration();
        queue = false;
        orbit.setMessage(null);
        if (which == 0) {
            orbit.setMessage("Abbassa a zero il volume Media.");
            requestLive();
        } else if (which == 1) {
            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("audio/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true), FILE);
        } else if (which == 2) {
            EditText url = new EditText(this);
            url.setHint("https://…");
            url.setSingleLine();
            new AlertDialog.Builder(this).setTitle("Link audio").setView(url)
                    .setPositiveButton("Riproduci", (d, b) -> {
                        String u = url.getText().toString().trim();
                        if (!u.isEmpty()) audio.link(u);
                    }).setNegativeButton("Annulla", null).show();
        } else audio.click();
    }

    public void playPause() {
        if (audio.paused()) audio.resume();
        else audio.pause();
        refresh();
    }

    public void next() { audio.next(); }

    public void stop() {
        audio.stop();
        refresh();
    }

    // Show a tap's effect at once instead of at the next tick.
    private void refresh() { orbit.update(server.peers(), audio.nowPlaying(), audio.paused(), queue); }

    public void cycleNetwork() {
        network++;
        showNetwork();
    }

    public double level() { return alarm == null ? 0 : alarm.level(); }

    public void help() {
        if (guide != null) return;
        guide = new Guide(this, orbit, () -> {
            root.removeView(guide);
            guide = null;
            orbit.setGuide(false);
        });
        orbit.setGuide(true);
        root.addView(guide, -1, -1);
    }

    private void showNetwork() {
        try {
            List<String> hosts = server.addresses();
            if (hosts.isEmpty()) throw new IllegalStateException();
            qrHost = hosts.get(network % hosts.size());
            BitMatrix bits = server.qr(qrHost, 512);
            qrImage = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888);
            for (int y = 0; y < 512; y++) for (int x = 0; x < 512; x++)
                qrImage.setPixel(x, y, bits.get(x, y) ? Color.BLACK : Color.WHITE);
            orbit.setQr(qrImage, qrHost);
        } catch (Exception e) {
            qrImage = null;
            qrHost = null;
            orbit.setQr(null, null);
        }
    }

    public void shareQr() {
        if (qrImage == null) return;
        ImageView large = new ImageView(this);
        large.setAdjustViewBounds(true);
        large.setImageBitmap(qrImage);
        String link = server.url(qrHost);
        new AlertDialog.Builder(this).setView(large).setPositiveButton("Chiudi", null)
                .setNeutralButton("Copia link", (d, w) -> getSystemService(ClipboardManager.class)
                        .setPrimaryClip(ClipData.newPlainText("Condividy", link))).show();
    }

    // ---- calibration
    private void cancelCalibration() {
        if (calibration == null) return;
        calibration.interrupt();
        calibration = null;
        server.reset();
        alarm.flush();
        orbit.setMessage("Calibrazione interrotta");
    }

    @Override protected void onPause() {
        if (server != null) cancelCalibration();
        super.onPause();
    }

    public void calibrate() {
        if (calibration != null) return;
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, CALIBRATE);
            return;
        }
        List<LanServer.Peer> clients = server.readyPeers();
        if (clients.isEmpty()) {
            orbit.setMessage("Serve almeno un satellite collegato. Poi riprova.");
            return;
        }
        audio.stop();
        calibration = new Thread(() -> runCalibration(alarm, clients), "Calibrazione");
        calibration.start();
    }

    private void runCalibration(LanServer.Target master, List<LanServer.Peer> clients) {
        Thread task = Thread.currentThread();
        StringBuilder results = new StringBuilder();
        try {
            for (LanServer.Peer peer : clients) {
                if (task.isInterrupted()) return;
                String who = peer.name == null ? peer.host : peer.name;
                runOnUiThread(() -> {
                    if (calibration == task) orbit.setMessage("Misuro " + who + " · Mantieni il silenzio");
                });
                double original = peer.trim;
                double error = Calibration.measure(master, peer);
                if (task.isInterrupted()) return;
                results.append(who).append(" · ");
                if (!Double.isFinite(error) || Math.abs(original - error) > 200 || original != peer.trim) {
                    results.append("Misura incerta, trim invariato. Riprova.\n");
                    continue;
                }
                results.append(String.format("Scarto %+.1f ms", error));
                double bestTrim = original;
                for (int attempt = 0; attempt < 2 && Math.abs(error) >= .5; attempt++) {
                    double proposed = Math.round((bestTrim - error) * 10) / 10.0;
                    if (Math.abs(proposed) > 200 || task.isInterrupted()) break;
                    boolean improved = false;
                    peer.setTrim(proposed);
                    try {
                        Thread.sleep(400);
                        double after = Calibration.measure(master, peer);
                        if (!Double.isFinite(after) || Math.abs(after) >= Math.abs(error) || peer.trim != proposed) {
                            results.append(" · correzione annullata");
                            break;
                        }
                        improved = true;
                        bestTrim = proposed;
                        error = after;
                        results.append(String.format(" → %+.1f ms", after));
                    } finally {
                        if (!improved) peer.setTrim(bestTrim);
                    }
                }
                results.append("\n");
            }
        } catch (InterruptedException stopped) {
            return;
        } catch (RuntimeException failure) {
            results.append("Microfono non disponibile. Usa Click e regola a mano.");
        }
        runOnUiThread(() -> {
            if (calibration != task) return;
            calibration = null;
            orbit.setMessage(results.toString().trim());
        });
    }

    // ---- sources
    private void requestLive() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, LIVE);
        else startActivityForResult(getSystemService(MediaProjectionManager.class).createScreenCaptureIntent(), LIVE);
    }

    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] grants) {
        boolean ok = grants.length > 0 && grants[0] == PackageManager.PERMISSION_GRANTED;
        if (code == CALIBRATE && ok) calibrate();
        else if (code == LIVE && ok) requestLive();
        else orbit.setMessage("Permesso negato. Usa File o Click.");
    }

    @Override protected void onActivityResult(int code, int result, Intent data) {
        if (result != RESULT_OK || data == null) return;
        if (code == FILE) {
            List<Uri> uris = new ArrayList<>();
            if (data.getClipData() != null)
                for (int i = 0; i < data.getClipData().getItemCount(); i++) uris.add(data.getClipData().getItemAt(i).getUri());
            else if (data.getData() != null) uris.add(data.getData());
            if (uris.isEmpty()) return;
            queue = uris.size() > 1;
            audio.files(uris);
        } else if (code == LIVE) {
            orbit.setMessage("Abbassa a zero il volume Media. Alcune app bloccano la cattura.");
            audio.capture(data);
            askNotificationAccess();
        }
    }

    // Android shows other apps' track info only to an enabled notification listener. Ask once.
    private void askNotificationAccess() {
        android.content.SharedPreferences prefs = getSharedPreferences("condividy", 0);
        if (MediaListener.granted(this) || prefs.getBoolean("askedNotif", false)) return;
        prefs.edit().putBoolean("askedNotif", true).apply();
        new AlertDialog.Builder(this).setTitle("Titolo e copertina sui satelliti?")
                .setMessage("Serve l’accesso alle notifiche. Condividy legge solo titolo, artista e copertina della musica in riproduzione.")
                .setPositiveButton("Attiva", (d, b) -> startActivity(new Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)))
                .setNegativeButton("Non ora", null).show();
    }

    // ---- AudioEngine.Sink (engine thread)
    public void frame(byte[] packet) {
        server.frame(packet);
        alarm.frame(packet);
    }

    public void reset() {
        server.reset();
        alarm.flush();
    }

    public void message(String text) { runOnUiThread(() -> orbit.setMessage(text)); }

    @Override protected void onDestroy() {
        if (audio != null) audio.stop();
        if (alarm != null) alarm.close();
        if (server != null) server.stop();
        super.onDestroy();
    }
}
