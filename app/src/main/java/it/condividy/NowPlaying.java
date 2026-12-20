package it.condividy;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import java.io.ByteArrayOutputStream;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

// Tells the satellites what is playing. Polled once a second from the UI thread.
final class NowPlaying {
    private final Context ctx;
    private final AudioEngine audio;
    private final LanServer server;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private volatile String key = "";

    NowPlaying(Context ctx, AudioEngine audio, LanServer server) {
        this.ctx = ctx;
        this.audio = audio;
        this.server = server;
    }

    void poll() {
        String label = audio.nowPlaying();
        Uri uri = audio.nowUri();
        MediaListener.Info live = AudioEngine.LIVE.equals(label) ? MediaListener.current(ctx) : null;
        String k = label == null ? null : live != null ? "live|" + live.title + "|" + live.artist
                : uri != null ? uri.toString() : label;
        if (Objects.equals(k, key)) return;
        key = k;
        io.execute(() -> {
            String title = label, artist = null;
            byte[] cover = null;
            if (live != null) {
                title = live.title;
                artist = live.artist;
                cover = jpeg(live.art);
            } else if (uri != null) {
                MediaMetadataRetriever r = new MediaMetadataRetriever();
                try {
                    r.setDataSource(ctx, uri);
                    String t = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE);
                    if (t != null && !t.trim().isEmpty()) title = t;
                    artist = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST);
                    byte[] pic = r.getEmbeddedPicture();
                    if (pic != null) cover = jpeg(BitmapFactory.decodeByteArray(pic, 0, pic.length));
                } catch (RuntimeException unreadable) {
                    // No tags: the file name is still shown.
                } finally {
                    try { r.release(); } catch (java.io.IOException ignored) { /* nothing left to free */ }
                }
            }
            if (Objects.equals(k, key)) server.now(title, artist, cover);
        });
    }

    /** Small JPEG: it travels in one WebSocket message to every satellite. */
    static byte[] jpeg(Bitmap b) {
        if (b == null) return null;
        float s = Math.min(1f, 320f / Math.max(b.getWidth(), b.getHeight()));
        Bitmap t = s < 1 ? Bitmap.createScaledBitmap(b, Math.round(b.getWidth() * s), Math.round(b.getHeight() * s), true) : b;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        t.compress(Bitmap.CompressFormat.JPEG, 80, out);
        return out.toByteArray();
    }
}
