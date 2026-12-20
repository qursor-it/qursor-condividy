package it.condividy;

import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Context;
import android.graphics.Bitmap;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.service.notification.NotificationListenerService;

// Empty on purpose: once the user enables it, Android lets us read other apps' media sessions (title, artist, cover).
public final class MediaListener extends NotificationListenerService {
    static final class Info { String title, artist; Bitmap art; }

    static boolean granted(Context c) {
        return c.getSystemService(NotificationManager.class)
                .isNotificationListenerAccessGranted(new ComponentName(c, MediaListener.class));
    }

    /** The first other app that is playing, or null (no access, or nothing playing). */
    static Info current(Context c) {
        if (!granted(c)) return null;
        try {
            for (MediaController m : c.getSystemService(MediaSessionManager.class)
                    .getActiveSessions(new ComponentName(c, MediaListener.class))) {
                PlaybackState s = m.getPlaybackState();
                MediaMetadata d = m.getMetadata();
                if (d == null || s == null || s.getState() != PlaybackState.STATE_PLAYING
                        || c.getPackageName().equals(m.getPackageName())) continue;
                Info i = new Info();
                i.title = text(d, MediaMetadata.METADATA_KEY_TITLE, MediaMetadata.METADATA_KEY_DISPLAY_TITLE);
                i.artist = text(d, MediaMetadata.METADATA_KEY_ARTIST, MediaMetadata.METADATA_KEY_ALBUM_ARTIST,
                        MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE);
                for (String k : new String[]{MediaMetadata.METADATA_KEY_ALBUM_ART, MediaMetadata.METADATA_KEY_ART,
                        MediaMetadata.METADATA_KEY_DISPLAY_ICON})
                    if (i.art == null) i.art = d.getBitmap(k);
                if (i.title != null) return i;
            }
        } catch (SecurityException revoked) {
            // Access was switched off while running.
        }
        return null;
    }

    private static String text(MediaMetadata d, String... keys) {
        for (String k : keys) {
            CharSequence v = d.getText(k);
            if (v != null && v.toString().trim().length() > 0) return v.toString();
        }
        return null;
    }
}
