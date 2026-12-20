package it.condividy;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.media.AudioManager;
import android.media.projection.MediaProjectionManager;
import android.os.Bundle;
import android.view.*;
import android.webkit.WebView;
import android.widget.*;
import com.google.zxing.common.BitMatrix;
import java.util.List;

public final class MainActivity extends Activity implements AudioEngine.Sink {
    private static final int FILE = 1, LIVE = 2, CALIBRATE = 3, MINT = 0xff78f3c1, DARK = 0xff081a1d, PANEL = 0xff122c30;
    private Thread calibration;
    private LinearLayout pane;
    private TextView notice, listeners, address;
    private ImageView qr;
    private WebView monitor;
    private LanServer server;
    private AudioEngine audio;
    private volatile AlarmPlayer local;
    private int network;

    private int dp(int size) { return Math.round(size * getResources().getDisplayMetrics().density); }

    private GradientDrawable surface(int color) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(14));
        return bg;
    }

    private TextView label(LinearLayout parent, String value, int size) {
        TextView t = new TextView(this);
        t.setText(value);
        t.setTextSize(size);
        t.setTextColor(size >= 18 ? Color.WHITE : 0xffaec6c5);
        if (size >= 18) {
            t.setTypeface(Typeface.DEFAULT_BOLD);
            t.setLetterSpacing(-.03f);
        }
        t.setLineSpacing(dp(2), 1);
        t.setPadding(0, dp(6), 0, dp(6));
        parent.addView(t);
        return t;
    }

    private void button(LinearLayout row, String title, int icon, Runnable action) {
        boolean primary = icon == R.drawable.mic;
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setText(title);
        b.setTextSize(primary ? 16 : 14);
        b.setTextColor(primary ? DARK : icon == R.drawable.stop ? 0xffffad99 : Color.WHITE);
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x3378f3c1), surface(primary ? MINT : PANEL), null));
        b.setStateListAnimator(null);
        b.setCompoundDrawablePadding(dp(6));
        if (primary) {
            b.setCompoundDrawablesRelativeWithIntrinsicBounds(icon,0,0,0);
            b.setPadding(dp(18),dp(10),dp(18),dp(10));
        } else {
            b.setCompoundDrawablesWithIntrinsicBounds(0,icon,0,0);
            b.setPadding(dp(2),dp(12),dp(2),dp(12));
        }
        b.setOnClickListener(v -> {
            cancelCalibration();
            action.run();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
        if (row.getChildCount() > 0) lp.setMarginStart(dp(8));
        b.setMinHeight(dp(primary ? 56 : 76));
        row.addView(b, lp);
    }

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(DARK);
        scroll.setKeepScreenOn(true);
        scroll.setFitsSystemWindows(true);
        pane = new LinearLayout(this);
        pane.setOrientation(LinearLayout.VERTICAL);
        pane.setPadding(dp(20),dp(16),dp(20),dp(32));
        scroll.addView(pane);
        setContentView(scroll);
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(0,0,0,dp(15));
        pane.addView(header);
        TextView brand = label(header,"Condividy",24);
        brand.setCompoundDrawablesWithIntrinsicBounds(R.drawable.mark,0,0,0);
        brand.setCompoundDrawablePadding(dp(10));
        brand.setLayoutParams(new LinearLayout.LayoutParams(0,-2,1));
        label(header,"Master",15).setTextColor(MINT);
        server = new LanServer(getAssets()::open);
        try {
            server.start(15000, true);
        } catch (Exception e) {
            label(pane,"Server non disponibile · " + e, 16);
            return;
        }
        audio = new AudioEngine(this, this);
        LinearLayout invite = new LinearLayout(this);
        invite.setBackground(surface(PANEL));
        invite.setGravity(Gravity.CENTER_VERTICAL);
        invite.setPadding(dp(16),dp(14),dp(14),dp(14));
        pane.addView(invite);
        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setPadding(0,0,dp(10),0);
        invite.addView(info,new LinearLayout.LayoutParams(0,-2,1));
        label(info,"Invita chi è con te",20);
        label(info,"Sullo stesso Wi-Fi, inquadra il QR e tocca Attiva audio.",14);
        qr = new ImageView(this);
        qr.setContentDescription("Ingrandisci QR e copia link");
        int side = dp(getResources().getConfiguration().screenWidthDp < 360 ? 112 : 144);
        invite.addView(qr, side, side);
        address = label(pane,"", 14);
        address.setTextColor(MINT);
        address.setMinHeight(dp(48));
        address.setGravity(Gravity.CENTER);
        address.setOnClickListener(v -> { network++; showNetwork(); });
        showNetwork();
        label(pane,"Sorgente audio",20);
        LinearLayout row = new LinearLayout(this);
        row.setPadding(0,dp(6),0,0);
        pane.addView(row);
        button(row, "Click", R.drawable.click, () -> { enableMonitor(); notice.setText("Metronomo attivo · 120 BPM"); audio.click(); });
        button(row, "File", R.drawable.file, () -> startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("audio/*"), FILE));
        button(row, "Live", R.drawable.live, this::requestLive);
        button(row, "Stop", R.drawable.stop, () -> { audio.stop(); notice.setText("Riproduzione interrotta"); });
        notice = label(pane,"Prova il ritmo con Click o scegli un file audio.", 14);
        notice.setPadding(0,dp(12),0,dp(17));
        notice.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        LinearLayout tools = new LinearLayout(this);
        tools.setPadding(0,0,0,dp(14));
        pane.addView(tools);
        button(tools, "Calibra con il microfono", R.drawable.mic, this::calibrate);
        label(pane,"Dispositivi", 19);
        listeners = label(pane,"", 14);
        listeners.setPadding(0,0,0,dp(16));
        monitor = new WebView(this);
        monitor.setBackgroundColor(DARK);
        monitor.getSettings().setJavaScriptEnabled(true);
        monitor.getSettings().setMediaPlaybackRequiresUserGesture(false);
        monitor.getSettings().setAllowFileAccess(false);
        pane.addView(monitor, -1, dp(205));
        monitor.setVisibility(View.GONE);
        enableMonitor();
        listeners.post(new Runnable() {
            public void run() {
                if (isDestroyed()) return;
                listeners.setText(server.status());
                listeners.postDelayed(this, 1000);
            }
        });
    }

    private void enableMonitor() {
        if (monitor.getVisibility() == View.VISIBLE) return;
        monitor.setVisibility(View.VISIBLE);
        monitor.loadUrl(server.url("127.0.0.1") + "&monitor=1");
    }

    private void showNetwork() {
        try {
            List<String> hosts = server.addresses();
            if (hosts.isEmpty()) throw new IllegalStateException();
            String host = hosts.get(network % hosts.size());
            BitMatrix bits = server.qr(host, 512);
            Bitmap image = Bitmap.createBitmap(512,512,Bitmap.Config.ARGB_8888);
            for (int y=0; y<512; y++) for (int x=0; x<512; x++)
                image.setPixel(x,y,bits.get(x,y) ? Color.BLACK : Color.WHITE);
            qr.setImageBitmap(image);
            qr.setVisibility(View.VISIBLE);
            qr.setOnClickListener(v -> {
                ImageView large = new ImageView(this);
                large.setAdjustViewBounds(true);
                large.setImageBitmap(image);
                new android.app.AlertDialog.Builder(this).setView(large)
                        .setPositiveButton("Chiudi", null)
                        .setNeutralButton("Copia link", (dialog, which) ->
                                getSystemService(android.content.ClipboardManager.class).setPrimaryClip(
                                        android.content.ClipData.newPlainText("Condividy",server.url(host))))
                        .show();
            });
            address.setText(host + "   ·   Cambia IP");
        } catch (Exception e) {
            qr.setVisibility(View.GONE);
            address.setText("Attiva Wi-Fi o hotspot e tocca qui per aggiornare.");
        }
    }

    private void cancelCalibration() {
        if (calibration == null) return;
        calibration.interrupt();
        calibration = null;
        server.reset();
        notice.setText("Calibrazione interrotta");
    }

    @Override protected void onPause() {
        cancelCalibration();
        super.onPause();
    }

    private void calibrate() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, CALIBRATE);
            return;
        }
        List<LanServer.Peer> clients = server.readyPeers();
        LanServer.Peer master = null;
        for (LanServer.Peer p : clients) if ("Master".equals(p.host)) master = p;
        if (master == null || clients.size() < 2) {
            notice.setText("Avvia Click, attiva un altro telefono e riprova dopo qualche secondo.");
            return;
        }
        clients.remove(master);
        audio.stop();
        LanServer.Peer reference = master;
        calibration = new Thread(() -> runCalibration(reference, clients), "Calibrazione");
        calibration.start();
    }

    private void runCalibration(LanServer.Peer master, List<LanServer.Peer> clients) {
        Thread task = Thread.currentThread();
        StringBuilder results = new StringBuilder();
        try {
            for (LanServer.Peer peer : clients) {
                if (task.isInterrupted()) return;
                runOnUiThread(() -> {
                    if (calibration == task) notice.setText("Misuro " + peer.host + " · Mantieni il silenzio");
                });
                double original = peer.trim;
                double error = Calibration.measure(master, peer);
                if (task.isInterrupted()) return;
                results.append(peer.host).append(" · ");
                if (!Double.isFinite(error) || Math.abs(original-error) > 200 || original != peer.trim) {
                    results.append("Misura incerta, trim invariato. Riprova.\n");
                    continue;
                }
                results.append(String.format("Scarto %+.1f ms", error));
                double bestTrim = original;
                for (int attempt = 0; attempt < 2 && Math.abs(error) >= .5; attempt++) {
                    double proposed = Math.round((bestTrim-error)*10)/10.0;
                    if (Math.abs(proposed) > 200 || task.isInterrupted()) break;
                    boolean improved = false;
                    peer.setTrim(proposed);
                    try {
                        Thread.sleep(400);
                        double after = Calibration.measure(master, peer);
                        if (!Double.isFinite(after) || Math.abs(after) >= Math.abs(error)
                                || peer.trim != proposed) {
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
            notice.setText(results);
        });
    }

    private void requestLive() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, LIVE);
        else startActivityForResult(getSystemService(MediaProjectionManager.class).createScreenCaptureIntent(), LIVE);
    }

    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] grants) {
        if (code == CALIBRATE && grants.length > 0 && grants[0] == PackageManager.PERMISSION_GRANTED) calibrate();
        else if (code == LIVE && grants.length > 0 && grants[0] == PackageManager.PERMISSION_GRANTED) requestLive();
        else notice.setText("Permesso negato. Usa File o Click.");
    }

    @Override protected void onActivityResult(int code, int result, Intent data) {
        if (result != RESULT_OK || data == null) return;
        if (code == FILE && data.getData() != null) {
            enableMonitor();
            notice.setText("File locale");
            audio.file(data.getData());
        } else if (code == LIVE) {
            monitor.loadUrl("about:blank");
            monitor.setVisibility(View.GONE);
            notice.setText("Live · Abbassa a zero il volume Media: il master suona in sincrono sul volume Sveglia (tasti volume). Alcune app bloccano la cattura.");
            audio.capture(data);
            // After capture(): it calls stop(), whose reset() closes any previous local player.
            if (audio.pending()) {
                local = new AlarmPlayer();
                setVolumeControlStream(AudioManager.STREAM_ALARM);
            }
        }
    }

    public void frame(byte[] packet) {
        server.frame(packet);
        AlarmPlayer player = local;
        if (player != null) player.frame(packet);
    }

    public void reset() {
        server.reset();
        AlarmPlayer player = local;
        local = null;
        if (player != null) player.close();
        runOnUiThread(() -> setVolumeControlStream(AudioManager.USE_DEFAULT_STREAM_TYPE));
    }
    public void message(String text) { runOnUiThread(() -> notice.setText(text)); }

    @Override protected void onDestroy() {
        if (audio != null) audio.stop();
        if (monitor != null) {
            pane.removeView(monitor);
            monitor.destroy();
        }
        if (server != null) server.stop();
        super.onDestroy();
    }
}
