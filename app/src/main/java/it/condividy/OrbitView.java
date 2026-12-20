package it.condividy;

import android.animation.ValueAnimator;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.*;
import android.os.Bundle;
import android.text.*;
import android.util.TypedValue;
import android.view.*;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.*;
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
    }

    static final int BG = 0xff050506, FG = 0xfff5f5f7, MUTED = 0xff77777f, MINT = 0xff78f3c1, VIOLET = 0xff8f7bff, CYAN = 0xff5fd6ff;
    private static final float MAXD = 1.35f, MIND = .55f;
    private static final int NONE = 0, DOT = 1, CORE = 2, SWIPE = 3, ARC = 4, MULTI = 5, DONE = 6, HELP = 7;
    private static final int A_QR = 0x01000001, A_MUSIC = 0x01000002, A_CAL = 0x01000003, A_HELP = 0x01000004, A_SAT = 0x01000100;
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
    private final RectF rect = new RectF(), ipRect = new RectF(), playRect = new RectF(), nextRect = new RectF(), stopRect = new RectF();
    private final Path path = new Path();
    private final int slop;
    private float cx, cy, R, qrT, arcT;
    private ValueAnimator qrAnim, arcAnim;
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
        if (mode == DOT && s != null) { mode = DONE; performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); adjust(s); }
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
    }

    private static Shader halo(int c) { return new RadialGradient(0, 0, 1, c, c & 0xffffff, Shader.TileMode.CLAMP); }

    float cx() { return cx; }
    float cy() { return cy; }
    float ring() { return R; }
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
        if (arcT > 0) drawArc(c, w, h);
    }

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
            if (now != null && !paused) {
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

    private void drawHud(Canvas c, float x, float y, float w) {
        float avail = w - 2 * x;
        ipRect.setEmpty();
        playRect.setEmpty();
        nextRect.setEmpty();
        stopRect.setEmpty();
        int n = sats.size() - 1;
        if (qrT > .5f) {
            text(c, "Inquadra per ascoltare", x, y, 18, FG, 1, Paint.Align.LEFT, -.02f);
            y += dp * 24;
        } else {
            text(c, n == 0 ? "Nessun satellite. Tocca il centro per invitare." : n + (n == 1 ? " satellite" : " satelliti") + ", in sync",
                    x, y, 18, FG, 1, Paint.Align.LEFT, -.02f);
            y += dp * 24;
            if (n == 0) y += dp * 20;
        }
        if (qrT > .5f || qr == null && n == 0) {
            text(c, ip == null ? "Attiva Wi-Fi o hotspot e tocca qui" : ip + "  ·  cambia", x, y, 12, MINT, 2, Paint.Align.LEFT, 0);
            ipRect.set(0, y - dp * 26, w, y + dp * 18);
            y += dp * 28;
        }
        if (now != null && qrT <= .5f) {
            tp.setTextSize(13 * sp);
            tp.setTypeface(Typeface.DEFAULT);
            text(c, TextUtils.ellipsize("♪ " + now, tp, avail, TextUtils.TruncateAt.END).toString(), x, y, 13, 0xffc9c9d0, 0, Paint.Align.LEFT, 0);
            y += dp * 28;
            String a = paused ? "▶ Riprendi" : "❚❚ Pausa", b = "⏭ Avanti";
            text(c, a, x, y, 13, MINT, 0, Paint.Align.LEFT, 0);
            float aw = tp.measureText(a);
            playRect.set(x - dp * 8, y - dp * 28, x + aw + dp * 12, y + dp * 16);
            if (canNext) {
                float bx = x + aw + dp * 28;
                text(c, b, bx, y, 13, MINT, 0, Paint.Align.LEFT, 0);
                nextRect.set(bx - dp * 12, y - dp * 28, bx + tp.measureText(b) + dp * 12, y + dp * 16);
            }
            float sx = (canNext ? nextRect.right : playRect.right) + dp * 16;
            text(c, "■ Stop", sx, y, 13, MUTED, 0, Paint.Align.LEFT, 0);
            stopRect.set(sx - dp * 12, y - dp * 28, sx + tp.measureText("■ Stop") + dp * 12, y + dp * 16);
            y += dp * 14;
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
        if (arcT > .5f) { mode = ARC; return; }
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
        else if (m == CORE && !moved) animQr(qrT < .5f ? 1 : 0);
        else if (m == HELP && !moved) host.help();
        else if (m == SWIPE) animArc(arcT > .3f ? 1 : 0);
        else if (m == ARC && !moved) {
            int o = -1;
            for (int i = 0; i < 4; i++) { float[] q = option(i); if (Math.hypot(x - q[0], y - q[1]) < dp * 40) o = i; }
            animArc(0);
            if (o >= 0) host.source(o);
        } else if (m == NONE && !moved) {
            if (ipRect.contains(x, y)) host.cycleNetwork();
            else if (playRect.contains(x, y)) host.playPause();
            else if (nextRect.contains(x, y)) host.next();
            else if (stopRect.contains(x, y)) host.stop();
        }
    }

    private void push(Sat s) { host.sat(s.key, channelOf(s.pos[0]), volumeOf(s.pos[1])); }

    // Accessible alternative to dragging.
    private void adjust(Sat s) {
        Context ctx = getContext();
        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding((int) (dp * 24), (int) (dp * 12), (int) (dp * 24), 0);
        RadioGroup g = new RadioGroup(ctx);
        String[] names = {"Sinistra", "Stereo", "Destra"};
        char[] ch = {'L', 'S', 'R'};
        for (int i = 0; i < 3; i++) {
            RadioButton r = new RadioButton(ctx);
            r.setId(i + 1);
            r.setText(names[i]);
            g.addView(r);
        }
        g.check(new String(ch).indexOf(channelOf(s.pos[0])) + 1);
        SeekBar b = new SeekBar(ctx);
        b.setMax(100);
        b.setProgress((int) Math.round(volumeOf(s.pos[1]) * 100));
        b.setContentDescription("Volume");
        col.addView(g);
        col.addView(b);
        g.setOnCheckedChangeListener((gr, id) -> set(s, ch[id - 1], b.getProgress() / 100.0));
        b.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar bar, int v, boolean user) {
                if (user) set(s, channelOf(s.pos[0]), v / 100.0);
            }
            public void onStartTrackingTouch(SeekBar bar) {}
            public void onStopTrackingTouch(SeekBar bar) {}
        });
        new AlertDialog.Builder(ctx).setTitle(s.label).setView(col).setPositiveButton("Chiudi", null).show();
    }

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
        info.addAction(new AccessibilityNodeInfo.AccessibilityAction(A_MUSIC, "Scegli la musica"));
        info.addAction(new AccessibilityNodeInfo.AccessibilityAction(A_CAL, "Calibra con il microfono"));
        info.addAction(new AccessibilityNodeInfo.AccessibilityAction(A_HELP, "Guida"));
        for (int i = 0; i < sats.size(); i++)
            info.addAction(new AccessibilityNodeInfo.AccessibilityAction(A_SAT + i, "Regola " + sats.get(i).label));
    }

    @Override public boolean performAccessibilityAction(int action, Bundle args) {
        if (action == A_QR) animQr(qrT < .5f ? 1 : 0);
        else if (action == A_MUSIC) animArc(1);
        else if (action == A_CAL) host.calibrate();
        else if (action == A_HELP) host.help();
        else if (action >= A_SAT && action - A_SAT < sats.size()) adjust(sats.get(action - A_SAT));
        else return super.performAccessibilityAction(action, args);
        return true;
    }
}
