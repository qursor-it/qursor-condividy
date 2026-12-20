package it.condividy;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.*;
import android.os.Bundle;
import android.text.*;
import android.util.TypedValue;
import android.view.*;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.*;
import java.util.function.Consumer;

// The whole main screen: core, orbiting satellites, HUD, source arc.
final class OrbitView extends View {
    interface Host {
        void sat(String key, char channel, double volume); // key "tu" = this phone
        void source(int which); // 0 App, 1 File, 2 Link, 3 Click
        void calibrate();
        void playPause();
        void next();
        void stop();
        void cycleNetwork();
        void shareQr();
        void help();
        double level(); // loudness heard on this phone now, 0..1
    }

    static final int BG = 0xff050506, FG = 0xfff5f5f7, MUTED = 0xff77777f, MINT = 0xff78f3c1, VIOLET = 0xff8f7bff, CYAN = 0xff5fd6ff;
    private static final float MAXD = 1.35f, MIND = .55f;
    private static final int NONE = 0, DOT = 1, CORE = 2, SWIPE = 3, ARC = 4, MULTI = 5, DONE = 6, HELP = 7, PANEL = 8, VOL = 9, INVITE = 10;
    private static final int A_QR = 0x01000001, A_MUSIC = 0x01000002, A_CAL = 0x01000003, A_HELP = 0x01000004, A_SAT = 0x01000100,
            A_CH = 0x01000200, A_UP = 0x01000210, A_DOWN = 0x01000211, A_CLOSE = 0x01000212, A_PLAY = 0x01000005, A_STOP = 0x01000006;
    private static final String[] CH_NAME = {"Sinistra", "Stereo", "Destra"};
    private static final char[] CH = {'L', 'S', 'R'};
    private static final String[] SRC = {"App", "File", "Link", "Click"};

    private static final class Sat { String key, label; boolean me; float[] pos; } // pos = {angle deg from top, distance / ring}

    private final Host host;
    private final float dp, sp;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Shader haloW = halo(FG), haloM = halo(MINT), haloV = halo(VIOLET), haloC = halo(CYAN),
            coreG = new RadialGradient(-.3f, -.4f, 1.5f, MINT, VIOLET, Shader.TileMode.CLAMP);
    private final Map<String, float[]> mem = new LinkedHashMap<>(); // remembered per host
    private final List<Sat> sats = new ArrayList<>();
    private final RectF rect = new RectF(), ipRect = new RectF(), inviteRect = new RectF(), nextRect = new RectF(), stopRect = new RectF();
    private final Path path = new Path();
    private final int slop;
    private float cx, cy, R, qrT, arcT, panelT, lvl;
    private ValueAnimator qrAnim, arcAnim, panelAnim;
    private Sat panel; // satellite being edited in the bottom panel
    private final int[] waveColor = new int[32];
    private final RectF volRect = new RectF();
    private final RectF[] chRect = {new RectF(), new RectF(), new RectF()};
    private Bitmap qr;
    private String ip, now, message;
    private boolean paused, canNext, hudHidden;
    private int mode;
    private float dx0, dy0, mx0, my0;
    private boolean moved;
    private Sat drag;
    private long lastPush;
    private final Runnable longTap = () -> {
        Sat s = drag;
        if (moved) return;
        if (mode == DOT && s != null) { mode = DONE; performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); open(s); }
        else if (mode == CORE) { mode = DONE; performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); OrbitView.this.host.shareQr(); }
    };
    private final Runnable longTwo = () -> {
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        OrbitView.this.host.calibrate();
    };

    OrbitView(Context c, Host host) {
        super(c);
        this.host = host;
        dp = c.getResources().getDisplayMetrics().density;
        sp = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 1, c.getResources().getDisplayMetrics());
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
        setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        setContentDescription("Condividy");
        for (int i = 0; i < 32; i++) waveColor[i] = hsl(154 + 33 * i / 31f, .8f, .73f - .32f * i / 31f);
    }

    private static int hsl(float h, float s, float l) {
        float c = (1 - Math.abs(2 * l - 1)) * s, x = c * (1 - Math.abs(h / 60 % 2 - 1)), m = l - c / 2;
        float[] rgb = h < 60 ? new float[]{c, x, 0} : h < 120 ? new float[]{x, c, 0} : h < 180 ? new float[]{0, c, x}
                : h < 240 ? new float[]{0, x, c} : h < 300 ? new float[]{x, 0, c} : new float[]{c, 0, x};
        return Color.rgb(Math.round((rgb[0] + m) * 255), Math.round((rgb[1] + m) * 255), Math.round((rgb[2] + m) * 255));
    }

    private static Shader halo(int c) { return new RadialGradient(0, 0, 1, c, c & 0xffffff, Shader.TileMode.CLAMP); }

    float cx() { return cx; }
    float cy() { return cy; }
    float ring() { return R; }
    RectF invite() { return inviteRect; }
    void setGuide(boolean on) { hudHidden = on; invalidate(); }
    void setMessage(String m) { message = m; invalidate(); }
    void setQr(Bitmap b, String address) { qr = b; ip = address; invalidate(); }
    boolean known(String key) { return mem.containsKey(key); }
    char channel(String key) { float[] q = mem.get(key); return q == null ? 'S' : channelOf(q[0]); }
    double volume(String key) { float[] q = mem.get(key); return q == null ? 1 : volumeOf(q[1]); }

    private static char channelOf(float angle) {
        float a = ((angle % 360) + 540) % 360 - 180, s = Math.abs(a);
        return s <= 30 || s >= 150 ? 'S' : a < 0 ? 'L' : 'R';
    }

    private static double volumeOf(float d) { return d <= 1 ? 1 : Math.max(0, 1 - (d - 1) / (MAXD - 1)); }

    private Sat sat(String key, String label, boolean me) {
        float[] pos = mem.get(key);
        if (pos == null) {
            int i = mem.size(), k = i == 0 ? 0 : ((i + 1) / 2 - 1) % 2 + 1;
            pos = new float[]{i % 2 == 1 ? 14 * k : -14 * k, 1 - .15f * (i == 0 ? 0 : (i - 1) / 4)};
            mem.put(key, pos);
        }
        Sat s = new Sat();
        s.key = key;
        s.label = label;
        s.me = me;
        s.pos = pos;
        return s;
    }

    void update(List<LanServer.Peer> peers, String playing, boolean isPaused, boolean next) {
        now = playing;
        paused = isPaused;
        canNext = next;
        sats.clear();
        sats.add(sat("tu", "tu", true));
        for (LanServer.Peer q : peers) sats.add(sat(q.host, q.name == null || q.name.isEmpty() ? q.host : q.name, false));
        refreshDescription();
        invalidate();
    }

    private void refreshDescription() {
        int n = sats.size() - 1;
        setContentDescription("Condividy. " + (n == 0 ? "Nessun satellite." : n + (n == 1 ? " satellite" : " satelliti") + ", in sync.")
                + (now == null ? "" : " In riproduzione: " + now + ".") + (message == null ? "" : " " + message));
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        cx = w / 2f;
        R = Math.min(w * .3f, h * .19f);
        cy = Math.max(h * .31f, MAXD * R + dp * 24);
    }

    private float[] xy(Sat s) {
        double a = Math.toRadians(s.pos[0]);
        return new float[]{(float) (cx + Math.sin(a) * s.pos[1] * R), (float) (cy - Math.cos(a) * s.pos[1] * R)};
    }

    private float coreR() { return R * (.44f + .32f * qrT); }

    private void glow(Canvas c, Shader s, float x, float y, float r, int alpha) {
        if (alpha <= 0) return;
        c.save();
        c.translate(x, y);
        c.scale(r, r);
        p.setShader(s);
        p.setAlpha(alpha);
        c.drawCircle(0, 0, 1, p);
        p.setShader(null);
        c.restore();
    }

    private void text(Canvas c, String s, float x, float y, float size, int color, int style, Paint.Align al, float spacing) {
        tp.setTypeface(style == 2 ? Typeface.MONOSPACE : style == 1 ? Typeface.create(Typeface.DEFAULT, 500, false) : Typeface.DEFAULT);
        tp.setTextSize(size * sp);
        tp.setColor(color);
        tp.setTextAlign(al);
        tp.setLetterSpacing(spacing);
        c.drawText(s, x, y, tp);
    }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        c.drawColor(BG);
        glow(c, haloV, cx, cy, R * 1.8f, (int) (46 * (1 - qrT)));
        glow(c, haloC, cx, cy, R * 1.8f, (int) (52 * qrT));
        boolean playing = now != null && !paused;
        lvl = Math.max((float) host.level(), lvl * .86f);
        drawWave(c, w, playing ? .18f + 1.05f * lvl : .45f);
        if (mode == DOT && moved && drag != null) drawZones(c);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(dp);
        int[] rc = {0xff2a2a30, 0xff1a1a1f, 0xff121216};
        float[] rr = {1, 1.155f, 1.33f};
        for (int i = 0; i < 3; i++) { p.setColor(rc[i]); c.drawCircle(cx, cy, rr[i] * R, p); }
        p.setStyle(Paint.Style.FILL);
        for (Sat s : sats) drawSat(c, s);
        drawCore(c);
        float side = dp * 20, ly = cy + MAXD * R + dp * 34;
        text(c, "SINISTRA", side, ly, 9, MUTED, 2, Paint.Align.LEFT, .2f);
        text(c, "DESTRA", w - side, ly, 9, MUTED, 2, Paint.Align.RIGHT, .2f);
        if (!hudHidden) drawHud(c, side, ly + dp * 36, w);
        float hint = 1 - arcT;
        p.setColor(0xff3a3a40);
        p.setAlpha((int) (255 * hint));
        c.drawRoundRect(w / 2 - dp * 22, h - dp * 14, w / 2 + dp * 22, h - dp * 10, dp * 2, dp * 2, p);
        text(c, "SCORRI PER LA MUSICA", w / 2, h - dp * 26, 9, (int) (255 * hint) << 24 | (MUTED & 0xffffff), 2, Paint.Align.CENTER, .15f);
        if (arcT < .5f) {
            p.setColor(0xff34343b);
            p.setStyle(Paint.Style.STROKE);
            c.drawCircle(w - dp * 28, dp * 28, dp * 11, p);
            p.setStyle(Paint.Style.FILL);
            text(c, "?", w - dp * 28, dp * 28 + 4 * sp, 12, MUTED, 2, Paint.Align.CENTER, 0);
        }
        pill(c, inviteRect, qrT < .5f ? "Invita" : "Chiudi", dp * 16, dp * 8);
        if (arcT > 0) drawArc(c, w, h);
        if (panelT > 0) drawPanel(c, w, h);
        if (playing || lvl > .01f) postInvalidateOnAnimation();
    }

    // The Condividy logo: 32 curves crossing at the core, as on the satellites; height follows the music.
    private void drawWave(Canvas c, float w, float amp) {
        float k = w / 360, a = amp * k;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(dp * .9f);
        for (int i = 0; i < 32; i++) {
            float t = i / 31f, b = -150 + 350 * t;
            path.rewind();
            path.moveTo(2 * k, cy + (3 - 14 * t) * a);
            path.cubicTo(74 * k, cy + (2 + 80 * t) * a, 95 * k, cy + (b - 101) * a, 180 * k, cy);
            path.cubicTo(265 * k, cy + (101 - b) * a, 286 * k, cy + (-146 + 285 * t) * a, 358 * k, cy + (-6 + 18 * t) * a);
            p.setColor(waveColor[i]);
            p.setAlpha((int) ((90 + 120 * lvl) * (1 - qrT) * (1 - .7f * panelT)));
            c.drawPath(path, p);
        }
        p.setStyle(Paint.Style.FILL);
        p.setStrokeWidth(dp);
    }

    // While dragging: show where Sinistra / Stereo / Destra are and how far is silence.
    private void drawZones(Canvas c) {
        float r = MAXD * R + dp * 18;
        rect.set(cx - r, cy - r, cx + r, cy + r);
        char cur = channelOf(drag.pos[0]);
        float[][] arcs = {{120, 120}, {-120, 60}, {60, 60}, {-60, 120}}; // L, S top, S bottom, R (android degrees)
        char[] of = {'L', 'S', 'S', 'R'};
        int[] col = {MINT, FG, FG, VIOLET};
        for (int i = 0; i < 4; i++) {
            p.setColor(col[i]);
            p.setAlpha(of[i] == cur ? 34 : 10);
            c.drawArc(rect, arcs[i][0], arcs[i][1], true, p);
        }
        p.setStyle(Paint.Style.STROKE);
        p.setColor(0x33ffffff);
        p.setPathEffect(new DashPathEffect(new float[]{dp * 3, dp * 4}, 0));
        c.drawCircle(cx, cy, MAXD * R, p);
        p.setPathEffect(null);
        p.setStyle(Paint.Style.FILL);
        text(c, "STEREO", cx, cy - r - dp * 6, 9, cur == 'S' ? FG : MUTED, 2, Paint.Align.CENTER, .2f);
        float[] q = xy(drag);
        text(c, describe(drag), q[0], q[1] - dp * 20, 12, FG, 1, Paint.Align.CENTER, 0);
    }

    private static String describe(char ch, double v) {
        return (ch == 'L' ? "Sinistra" : ch == 'R' ? "Destra" : "Stereo") + " · " + Math.round(v * 100) + "%";
    }

    private String describe(Sat s) { return describe(channelOf(s.pos[0]), volumeOf(s.pos[1])); }

    private void drawSat(Canvas c, Sat s) {
        float[] q = xy(s);
        float r = dp * (s.me ? 7 : 6);
        glow(c, s.me ? haloM : haloW, q[0], q[1], r * 3.2f, 90);
        p.setColor(s.me ? MINT : FG);
        c.drawCircle(q[0], q[1], r, p);
        if (s == drag && mode == DOT) {
            p.setStyle(Paint.Style.STROKE);
            p.setColor(0x88ffffff);
            c.drawCircle(q[0], q[1], r + dp * 5, p);
            p.setStyle(Paint.Style.FILL);
        }
        String l = s.label.length() > 12 ? s.label.substring(0, 11) + "…" : s.label;
        text(c, l, q[0], q[1] + r + dp * 13, 10, s.me ? MINT : MUTED, 0, Paint.Align.CENTER, 0);
        char ch = channelOf(s.pos[0]);
        long v = Math.round(volumeOf(s.pos[1]) * 100);
        text(c, (ch == 'L' ? "SX" : ch == 'R' ? "DX" : "ST") + (v < 100 ? " " + v + "%" : ""), q[0], q[1] + r + dp * 25, 8, 0xff55555c, 2, Paint.Align.CENTER, .1f);
    }

    private void drawCore(Canvas c) {
        float r = coreR();
        glow(c, haloV, cx, cy, r * 2.1f, 115);
        c.save();
        c.translate(cx, cy);
        c.scale(r, r);
        p.setShader(coreG);
        c.drawCircle(0, 0, 1, p);
        p.setShader(null);
        c.restore();
        if (qrT > 0) {
            p.setColor(Color.WHITE);
            p.setAlpha((int) (255 * qrT));
            c.drawCircle(cx, cy, r, p);
            if (qr != null) {
                float q = r * .73f;
                rect.set(cx - q, cy - q, cx + q, cy + q);
                p.setFilterBitmap(true);
                c.drawBitmap(qr, null, rect, p);
                p.setFilterBitmap(false);
            }
        }
        if (qrT < .5f) {
            p.setColor(BG);
            p.setAlpha((int) (255 * (1 - qrT * 2)));
            float s = r * .42f;
            if (now == null) { // nothing loaded: the centre picks the music
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(dp * 2.5f);
                drawGlyph(c, 1, cx, cy, s);
                p.setStyle(Paint.Style.FILL);
                p.setStrokeWidth(dp);
            } else if (!paused) {
                c.drawRoundRect(cx - s * .75f, cy - s, cx - s * .2f, cy + s, dp * 2, dp * 2, p);
                c.drawRoundRect(cx + s * .2f, cy - s, cx + s * .75f, cy + s, dp * 2, dp * 2, p);
            } else {
                path.rewind();
                path.moveTo(cx - s * .55f, cy - s);
                path.lineTo(cx + s * .95f, cy);
                path.lineTo(cx - s * .55f, cy + s);
                path.close();
                c.drawPath(path, p);
            }
        }
        p.setAlpha(255);
    }

    // Rounded 48 dp button; returns its right edge.
    private float pill(Canvas c, RectF hit, String label, float x, float y) {
        tp.setTypeface(Typeface.DEFAULT);
        tp.setTextSize(14 * sp);
        tp.setLetterSpacing(0);
        hit.set(x, y, x + tp.measureText(label) + dp * 36, y + dp * 48);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xff1c1c22);
        c.drawRoundRect(hit, dp * 24, dp * 24, p);
        text(c, label, hit.centerX(), hit.centerY() + 5 * sp, 14, FG, 0, Paint.Align.CENTER, 0);
        return hit.right;
    }

    private void drawHud(Canvas c, float x, float y, float w) {
        float avail = w - 2 * x;
        ipRect.setEmpty();
        nextRect.setEmpty();
        stopRect.setEmpty();
        int n = sats.size() - 1;
        if (qrT > .5f) {
            text(c, "Inquadra per ascoltare", x, y, 18, FG, 1, Paint.Align.LEFT, -.02f);
            y += dp * 24;
        } else {
            text(c, n == 0 ? "Nessun satellite. Tocca Invita." : n + (n == 1 ? " satellite" : " satelliti") + ", in sync",
                    x, y, 18, FG, 1, Paint.Align.LEFT, -.02f);
            y += dp * 24;
            if (n == 0) y += dp * 20;
            else {
                text(c, "Tocca un satellite per regolarlo", x, y - dp * 4, 11, MUTED, 2, Paint.Align.LEFT, 0);
                y += dp * 18;
            }
        }
        if (qrT > .5f || qr == null && n == 0) {
            text(c, ip == null ? "Attiva Wi-Fi o hotspot e tocca qui" : ip + "  ·  cambia", x, y, 12, MINT, 2, Paint.Align.LEFT, 0);
            ipRect.set(0, y - dp * 26, w, y + dp * 18);
            y += dp * 28;
        }
        if (now != null) {
            tp.setTextSize(13 * sp);
            tp.setTypeface(Typeface.DEFAULT);
            text(c, TextUtils.ellipsize("♪ " + now, tp, avail, TextUtils.TruncateAt.END).toString(), x, y, 13, 0xffc9c9d0, 0, Paint.Align.LEFT, 0);
            y += dp * 14;
            float bx = pill(c, stopRect, "■  Stop", x, y) + dp * 10;
            if (canNext) pill(c, nextRect, "Avanti  ⏭", bx, y);
            y += dp * 62;
        }
        if (message != null && !message.isEmpty()) {
            tp.setTypeface(Typeface.MONOSPACE);
            tp.setTextSize(11 * sp);
            tp.setColor(MUTED);
            tp.setLetterSpacing(0);
            tp.setTextAlign(Paint.Align.LEFT);
            StaticLayout l = StaticLayout.Builder.obtain(message, 0, message.length(), tp, (int) avail).build();
            c.save();
            c.translate(x, y + dp * 4);
            l.draw(c);
            c.restore();
        }
    }

    private float arcH() { return getHeight() * .55f; }

    private float[] option(int i) {
        float w = getWidth(), top = getHeight() - arcH(), a = arcH();
        float[][] f = {{.2f, .48f}, {.5f, .33f}, {.8f, .48f}, {.5f, .77f}};
        return new float[]{w * f[i][0], top + a * f[i][1] + (1 - arcT) * a};
    }

    private void drawArc(Canvas c, float w, float h) {
        p.setColor(0xff000000);
        p.setAlpha((int) (150 * arcT));
        c.drawRect(0, 0, w, h, p);
        float a = arcH(), ty = (1 - arcT) * a;
        p.setColor(0xff15151a);
        rect.set(-.2f * w, h - a + ty, 1.2f * w, h + a + ty);
        c.drawOval(rect, p);
        float r = dp * 26;
        for (int i = 0; i < 4; i++) {
            float[] o = option(i);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp * 1.2f);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(0xff34343b);
            c.drawCircle(o[0], o[1], r, p);
            p.setColor(0xffe0e0e6);
            drawGlyph(c, i, o[0], o[1], dp * 9);
            p.setStyle(Paint.Style.FILL);
            text(c, SRC[i], o[0], o[1] + r + dp * 18, 12, 0xffcfcfd6, 0, Paint.Align.CENTER, 0);
        }
        p.setStyle(Paint.Style.FILL);
        p.setStrokeWidth(dp);
    }

    // Line icons drawn by hand: no font or asset dependency.
    private void drawGlyph(Canvas c, int i, float x, float y, float s) {
        if (i == 0) {
            c.drawCircle(x, y, s, p);
            p.setStyle(Paint.Style.FILL);
            c.drawCircle(x, y, s * .38f, p);
            p.setStyle(Paint.Style.STROKE);
        } else if (i == 1) {
            c.drawCircle(x - s * .45f, y + s * .6f, s * .4f, p);
            c.drawLine(x - s * .05f, y + s * .6f, x - s * .05f, y - s, p);
            c.drawLine(x - s * .05f, y - s, x + s * .7f, y - s * .5f, p);
        } else if (i == 2) {
            rect.set(x - s * 1.1f, y - s * .45f, x + s * .15f, y + s * .45f);
            c.drawRoundRect(rect, s * .45f, s * .45f, p);
            rect.offset(s * .95f, 0);
            c.drawRoundRect(rect, s * .45f, s * .45f, p);
        } else {
            path.rewind();
            path.moveTo(x - s * .7f, y + s);
            path.lineTo(x - s * .35f, y - s);
            path.lineTo(x + s * .35f, y - s);
            path.lineTo(x + s * .7f, y + s);
            path.close();
            c.drawPath(path, p);
            c.drawLine(x, y + s * .6f, x + s * .5f, y - s * .6f, p);
        }
    }

    // Bottom panel to set one satellite: same look as the music arc, no system dialog.
    private float panelH() { return dp * 270; }

    private void drawPanel(Canvas c, float w, float h) {
        p.setColor(0xff000000);
        p.setAlpha((int) (150 * panelT));
        c.drawRect(0, 0, w, h, p);
        float top = h - panelH() * panelT, pad = dp * 24;
        p.setColor(0xff15151a);
        rect.set(0, top, w, h + dp * 40);
        c.drawRoundRect(rect, dp * 28, dp * 28, p);
        p.setColor(0xff3a3a40);
        c.drawRoundRect(w / 2 - dp * 18, top + dp * 10, w / 2 + dp * 18, top + dp * 14, dp * 2, dp * 2, p);
        Sat s = panel;
        if (s == null) return;
        text(c, s.me ? "QUESTO TELEFONO" : "SATELLITE", pad, top + dp * 40, 9, MINT, 2, Paint.Align.LEFT, .15f);
        text(c, s.label, pad, top + dp * 66, 22, FG, 1, Paint.Align.LEFT, -.02f);
        char cur = channelOf(s.pos[0]);
        float cr = dp * 26, cy0 = top + dp * 122;
        for (int i = 0; i < 3; i++) {
            float x = w * (.22f + .28f * i);
            boolean on = CH[i] == cur;
            chRect[i].set(x - cr * 1.6f, cy0 - cr * 1.3f, x + cr * 1.6f, cy0 + cr + dp * 26);
            p.setColor(on ? FG : 0xff34343b);
            p.setStyle(on ? Paint.Style.FILL : Paint.Style.STROKE);
            p.setStrokeWidth(dp * 1.2f);
            c.drawCircle(x, cy0, cr, p);
            // glyph: the half of the circle that sounds
            p.setStyle(Paint.Style.FILL);
            p.setColor(on ? BG : 0xffe0e0e6);
            float g = cr * .42f;
            rect.set(x - g, cy0 - g, x + g, cy0 + g);
            if (CH[i] == 'S') c.drawCircle(x, cy0, g, p);
            else c.drawArc(rect, CH[i] == 'L' ? 90 : -90, 180, true, p);
            text(c, CH_NAME[i], x, cy0 + cr + dp * 20, 12, on ? FG : 0xffcfcfd6, 0, Paint.Align.CENTER, 0);
        }
        double v = volumeOf(s.pos[1]);
        float vy = top + dp * 222;
        text(c, "Volume", pad, vy - dp * 16, 12, 0xffcfcfd6, 0, Paint.Align.LEFT, 0);
        text(c, Math.round(v * 100) + "%", w - pad, vy - dp * 16, 12, FG, 2, Paint.Align.RIGHT, 0);
        volRect.set(pad, vy - dp * 14, w - pad, vy + dp * 22);
        float x0 = pad, x1 = w - pad, kx = x0 + (float) v * (x1 - x0);
        p.setColor(0xff2a2a30);
        c.drawRoundRect(x0, vy + dp * 2, x1, vy + dp * 6, dp * 2, dp * 2, p);
        p.setShader(new LinearGradient(x0, 0, x1, 0, MINT, VIOLET, Shader.TileMode.CLAMP));
        c.drawRoundRect(x0, vy + dp * 2, Math.max(x0 + dp * 4, kx), vy + dp * 6, dp * 2, dp * 2, p);
        p.setShader(null);
        p.setColor(FG);
        c.drawCircle(kx, vy + dp * 4, dp * 10, p);
    }

    private void open(Sat s) {
        panel = s;
        panelAnim = anim(panelAnim, panelT, 1, v -> panelT = v);
        announceForAccessibility(s.label + ": " + describe(s));
    }

    private void close() { panelAnim = anim(panelAnim, panelT, 0, v -> panelT = v); }

    private void volumeAt(float x) {
        double v = Math.max(0, Math.min(1, (x - volRect.left) / volRect.width()));
        set(panel, channelOf(panel.pos[0]), v);
    }

    // ---- animation
    private ValueAnimator anim(ValueAnimator old, float from, float to, Consumer<Float> set) {
        if (old != null) old.cancel();
        ValueAnimator a = ValueAnimator.ofFloat(from, to);
        a.setDuration(240);
        a.addUpdateListener(u -> { set.accept((Float) u.getAnimatedValue()); invalidate(); });
        a.start();
        return a;
    }

    private void animQr(float to) { qrAnim = anim(qrAnim, qrT, to, v -> qrT = v); }
    private void animArc(float to) { arcAnim = anim(arcAnim, arcT, to, v -> arcT = v); }

    // ---- touch
    private Sat hit(float x, float y) {
        for (int i = sats.size() - 1; i >= 0; i--) {
            float[] q = xy(sats.get(i));
            if (Math.hypot(x - q[0], y - q[1]) < dp * 28) return sats.get(i);
        }
        return null;
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: down(e.getX(), e.getY()); break;
            case MotionEvent.ACTION_POINTER_DOWN: second(e); break;
            case MotionEvent.ACTION_MOVE: move(e); break;
            case MotionEvent.ACTION_POINTER_UP: removeCallbacks(longTwo); break;
            case MotionEvent.ACTION_UP: up(e.getX(), e.getY()); break;
            case MotionEvent.ACTION_CANCEL:
                removeCallbacks(longTap);
                removeCallbacks(longTwo);
                if (mode == SWIPE) animArc(0);
                drag = null;
                mode = NONE;
        }
        return true;
    }

    private void down(float x, float y) {
        dx0 = x;
        dy0 = y;
        moved = false;
        drag = null;
        mode = NONE;
        if (panelT > .5f) {
            mode = volRect.contains(x, y) ? VOL : PANEL;
            if (mode == VOL) volumeAt(x);
            return;
        }
        if (arcT > .5f) { mode = ARC; return; }
        if (inviteRect.contains(x, y)) { mode = INVITE; return; }
        // Buttons win over the swipe area, which can overlap them on short screens.
        if (stopRect.contains(x, y) || nextRect.contains(x, y)) return;
        if (Math.hypot(x - (getWidth() - dp * 28), y - dp * 28) < dp * 26) { mode = HELP; return; }
        Sat s = hit(x, y);
        if (s != null) {
            mode = DOT;
            drag = s;
            postDelayed(longTap, 600);
        } else if (Math.hypot(x - cx, y - cy) < coreR()) {
            mode = CORE;
            if (qrT > .5f) postDelayed(longTap, 600);
        } else if (y > getHeight() - dp * 150) mode = SWIPE;
    }

    private void second(MotionEvent e) {
        if (mode == ARC || mode == DONE || e.getPointerCount() != 2) return;
        removeCallbacks(longTap);
        if (mode == SWIPE) animArc(0);
        drag = null;
        mode = MULTI;
        mx0 = (e.getX(0) + e.getX(1)) / 2;
        my0 = (e.getY(0) + e.getY(1)) / 2;
        if (Math.hypot(mx0 - cx, my0 - cy) < R * 1.3f) postDelayed(longTwo, 700);
    }

    private void move(MotionEvent e) {
        if (e.getPointerCount() > 1) {
            if (mode == MULTI && Math.hypot((e.getX(0) + e.getX(1)) / 2 - mx0, (e.getY(0) + e.getY(1)) / 2 - my0) > dp * 20)
                removeCallbacks(longTwo);
            return;
        }
        float x = e.getX(), y = e.getY();
        if (!moved && Math.hypot(x - dx0, y - dy0) > slop) { moved = true; removeCallbacks(longTap); }
        if (!moved) return;
        if (mode == DOT && drag != null) {
            float dx = x - cx, dy = y - cy;
            drag.pos[0] = (float) Math.toDegrees(Math.atan2(dx, -dy));
            drag.pos[1] = Math.max(MIND, Math.min(MAXD, (float) Math.hypot(dx, dy) / R));
            long t = e.getEventTime();
            if (t - lastPush > 120) { lastPush = t; push(drag); }
            invalidate();
        } else if (mode == SWIPE) {
            arcT = Math.max(0, Math.min(1, (dy0 - y) / (getHeight() * .4f)));
            invalidate();
        } else if (mode == VOL && panel != null) {
            volumeAt(x);
        } else if (mode == PANEL && y - dy0 > dp * 60) {
            mode = DONE;
            close();
        } else if (mode == ARC && y - dy0 > dp * 60) {
            mode = DONE;
            animArc(0);
        }
    }

    private void up(float x, float y) {
        removeCallbacks(longTap);
        removeCallbacks(longTwo);
        int m = mode;
        Sat d = drag;
        mode = NONE;
        drag = null;
        if (m == DOT && moved && d != null) { push(d); invalidate(); }
        else if (m == DOT && d != null) open(d);
        else if (m == PANEL && !moved) {
            if (y < getHeight() - panelH()) close();
            else for (int i = 0; i < 3; i++) if (chRect[i].contains(x, y)) set(panel, CH[i], volumeOf(panel.pos[1]));
        }
        else if (m == CORE && !moved) core();
        else if (m == INVITE && !moved) animQr(qrT < .5f ? 1 : 0);
        else if (m == HELP && !moved) host.help();
        else if (m == SWIPE) animArc(arcT > .3f ? 1 : 0);
        else if (m == ARC && !moved) {
            int o = -1;
            for (int i = 0; i < 4; i++) { float[] q = option(i); if (Math.hypot(x - q[0], y - q[1]) < dp * 40) o = i; }
            animArc(0);
            if (o >= 0) host.source(o);
        } else if (m == NONE && !moved) {
            if (ipRect.contains(x, y)) host.cycleNetwork();
            else if (nextRect.contains(x, y)) host.next();
            else if (stopRect.contains(x, y)) host.stop();
        }
    }

    // The centre does what its icon shows: close the QR, pick music, or play/pause.
    private void core() {
        if (qrT > .5f) animQr(0);
        else if (now == null) animArc(1);
        else host.playPause();
    }

    private void push(Sat s) { host.sat(s.key, channelOf(s.pos[0]), volumeOf(s.pos[1])); }

    private void set(Sat s, char c, double v) {
        if (channelOf(s.pos[0]) != c) s.pos[0] = c == 'L' ? -90 : c == 'R' ? 90 : 0;
        s.pos[1] = v >= 1 ? 1 : (float) (1 + (1 - v) * (MAXD - 1));
        push(s);
        invalidate();
    }

    // ---- accessibility
    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.addAction(new AccessibilityNodeInfo.AccessibilityAction(A_QR, "Mostra o nascondi il QR"));
        if (now != null) {
            info.addAction(new AccessibilityNodeInfo.AccessibilityAction(A_PLAY, paused ? "Riprendi" : "Pausa"));
            info.addAction(new AccessibilityNodeInfo.AccessibilityAction(A_STOP, "Stop"));
        }
        info.addAction(new AccessibilityNodeInfo.AccessibilityAction(A_MUSIC, "Scegli la musica"));
        info.addAction(new AccessibilityNodeInfo.AccessibilityAction(A_CAL, "Calibra con il microfono"));
        info.addAction(new AccessibilityNodeInfo.AccessibilityAction(A_HELP, "Guida"));
        for (int i = 0; i < sats.size(); i++)
            info.addAction(new AccessibilityNodeInfo.AccessibilityAction(A_SAT + i, "Regola " + sats.get(i).label));
        if (panelT > .5f && panel != null) {
            for (int i = 0; i < 3; i++) info.addAction(new AccessibilityNodeInfo.AccessibilityAction(A_CH + i, CH_NAME[i]));
            info.addAction(new AccessibilityNodeInfo.AccessibilityAction(A_UP, "Alza volume"));
            info.addAction(new AccessibilityNodeInfo.AccessibilityAction(A_DOWN, "Abbassa volume"));
            info.addAction(new AccessibilityNodeInfo.AccessibilityAction(A_CLOSE, "Chiudi"));
        }
    }

    @Override public boolean performAccessibilityAction(int action, Bundle args) {
        if (action == A_QR) animQr(qrT < .5f ? 1 : 0);
        else if (action == A_PLAY) host.playPause();
        else if (action == A_STOP) host.stop();
        else if (action == A_MUSIC) animArc(1);
        else if (action == A_CAL) host.calibrate();
        else if (action == A_HELP) host.help();
        else if (action >= A_SAT && action - A_SAT < sats.size()) open(sats.get(action - A_SAT));
        else if (panel != null && action >= A_CH && action < A_CH + 3) set(panel, CH[action - A_CH], volumeOf(panel.pos[1]));
        else if (panel != null && (action == A_UP || action == A_DOWN))
            set(panel, channelOf(panel.pos[0]), Math.max(0, Math.min(1, volumeOf(panel.pos[1]) + (action == A_UP ? .1 : -.1))));
        else if (action == A_CLOSE) close();
        else return super.performAccessibilityAction(action, args);
        return true;
    }
}
