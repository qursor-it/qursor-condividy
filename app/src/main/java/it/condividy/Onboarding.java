package it.condividy;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.*;
import android.text.*;
import android.util.TypedValue;
import android.view.*;

// First-launch intro: 4 full-screen pages, swipe or tap the round button.
final class Onboarding extends View {
    private static final String[] WORD = {"UNO", "QR", "LUCE", "SVEGLIA"},
            TEXT = {"Tutti i telefoni suonano come uno solo.", "Gli altri lo inquadrano. Niente da installare.",
                    "Gli schermi restano accesi e si illuminano a tempo.", "Il volume si regola da lì."};
    private static final int[] COL = {0xff78f3c1, 0xff5fd6ff, 0xff8f7bff, 0xffff8fb8};

    private final Runnable done;
    private final float dp, sp;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Path[] icon = new Path[4];
    private final Shader[] glow = new Shader[4], grad = new Shader[4];
    private final float[] size = new float[4];
    private final StaticLayout[] line = new StaticLayout[4];
    private final Path arrow = new Path();
    private ValueAnimator anim;
    private float pos, downX, startPos;
    private boolean drag;

    Onboarding(Context c, Runnable done) {
        super(c);
        this.done = done;
        dp = c.getResources().getDisplayMetrics().density;
        sp = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 1, c.getResources().getDisplayMetrics());
        icons();
        setOnClickListener(v -> next());
        describe();
    }

    private void describe() {
        int i = Math.round(pos);
        setContentDescription(WORD[i] + ". " + TEXT[i] + " Pagina " + (i + 1) + " di 4. Tocca per continuare.");
    }

    private void icons() {
        for (int i = 0; i < 4; i++) icon[i] = new Path();
        Path a = icon[0], b = icon[1], s = icon[2], k = icon[3];
        a.addRoundRect(3, 6, 10, 18, 1.6f, 1.6f, Path.Direction.CW);
        a.addRoundRect(14, 6, 21, 18, 1.6f, 1.6f, Path.Direction.CW);
        a.moveTo(11.2f, 10.5f); a.rCubicTo(.6f, .9f, .6f, 2.1f, 0, 3);
        a.moveTo(12.8f, 9); a.rCubicTo(1.2f, 1.8f, 1.2f, 4.2f, 0, 6);
        b.addRoundRect(3, 3, 10, 10, 1.5f, 1.5f, Path.Direction.CW);
        b.addRoundRect(14, 3, 21, 10, 1.5f, 1.5f, Path.Direction.CW);
        b.addRoundRect(3, 14, 10, 21, 1.5f, 1.5f, Path.Direction.CW);
        b.addRect(14, 14, 17, 17, Path.Direction.CW);
        b.moveTo(20, 20); b.rLineTo(-3, 0); b.rLineTo(0, -1);
        s.addCircle(12, 12, 4, Path.Direction.CW);
        float[][] rays = {{12, 2, 0, 2}, {12, 20, 0, 2}, {2, 12, 2, 0}, {20, 12, 2, 0}, {4.9f, 4.9f, 1.4f, 1.4f},
                {17.7f, 17.7f, 1.4f, 1.4f}, {4.9f, 19.1f, 1.4f, -1.4f}, {17.7f, 6.3f, 1.4f, -1.4f}};
        for (float[] r : rays) { s.moveTo(r[0], r[1]); s.rLineTo(r[2], r[3]); }
        k.addCircle(12, 13, 7, Path.Direction.CW);
        k.moveTo(12, 9.5f); k.lineTo(12, 13); k.rLineTo(2.2f, 1.6f);
        k.moveTo(4, 5); k.rLineTo(3, -2);
        k.moveTo(20, 5); k.rLineTo(-3, -2);
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        float pad = dp * 20;
        for (int i = 0; i < 4; i++) {
            glow[i] = new RadialGradient(w * .5f, h * .82f, w * .95f, COL[i], COL[i] & 0xffffff, Shader.TileMode.CLAMP);
            tp.setTypeface(Typeface.DEFAULT_BOLD);
            tp.setLetterSpacing(-.05f);
            float sz = w * .3f;
            tp.setTextSize(sz);
            float tw = tp.measureText(WORD[i]), max = w - 2 * pad;
            if (tw > max) { sz *= max / tw; tp.setTextSize(sz); tw = tp.measureText(WORD[i]); }
            size[i] = sz;
            grad[i] = new LinearGradient(pad * .7f, 0, pad * .7f + tw, 0, 0xff78f3c1, 0xff8f7bff, Shader.TileMode.CLAMP);
            TextPaint lp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
            lp.setTextSize(20 * sp);
            lp.setColor(0xffc9c9d0);
            line[i] = StaticLayout.Builder.obtain(TEXT[i], 0, TEXT[i].length(), lp, (int) max).setLineSpacing(0, 1.1f).build();
        }
    }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), pad = dp * 20;
        c.drawColor(0xff050506);
        for (int i = 0; i < 4; i++) {
            float d = i - pos, a = 1 - Math.abs(d);
            if (a <= 0) continue;
            float tx = d * w * .35f;
            c.save();
            c.translate(tx, 0);
            p.setShader(glow[i]);
            p.setAlpha((int) (90 * a));
            c.drawRect(-w, 0, 2 * w, h, p);
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.3f * dp * 1.5f);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setColor(0xfff5f5f7);
            p.setAlpha((int) (230 * a));
            c.save();
            c.translate(pad, h * .1f);
            float k = dp * 36 / 24;
            c.scale(k, k);
            p.setStrokeWidth(1.3f);
            c.drawPath(icon[i], p);
            c.restore();
            p.setStyle(Paint.Style.FILL);
            tp.setTypeface(Typeface.DEFAULT_BOLD);
            tp.setLetterSpacing(-.05f);
            tp.setTextSize(size[i]);
            tp.setShader(grad[i]);
            tp.setAlpha((int) (255 * a));
            c.drawText(WORD[i], pad * .7f, h * .33f + size[i] * .85f, tp);
            tp.setShader(null);
            c.save();
            c.translate(pad, h * .66f);
            line[i].getPaint().setAlpha((int) (255 * a));
            line[i].draw(c);
            c.restore();
            c.restore();
        }
        int cur = Math.round(pos);
        tp.setTypeface(Typeface.MONOSPACE);
        tp.setLetterSpacing(0);
        tp.setTextSize(11 * sp);
        tp.setColor(0xff77777f);
        tp.setTextAlign(Paint.Align.LEFT);
        c.drawText("0" + (cur + 1) + "/04", pad, h - pad - dp * 24, tp);
        tp.setTextAlign(Paint.Align.LEFT);
        float bx = w - pad - dp * 28, by = h - pad - dp * 28;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(dp * 1.5f);
        p.setColor(0xfff5f5f7);
        c.drawCircle(bx, by, dp * 28, p);
        arrow.rewind();
        float s = dp * 7;
        if (cur == 3) {
            p.setStyle(Paint.Style.FILL);
            arrow.moveTo(bx - s * .6f, by - s);
            arrow.lineTo(bx + s, by);
            arrow.lineTo(bx - s * .6f, by + s);
            arrow.close();
        } else {
            arrow.moveTo(bx - s, by);
            arrow.lineTo(bx + s, by);
            arrow.moveTo(bx + s * .3f, by - s * .7f);
            arrow.lineTo(bx + s, by);
            arrow.lineTo(bx + s * .3f, by + s * .7f);
        }
        c.drawPath(arrow, p);
        p.setStyle(Paint.Style.FILL);
    }

    private void go(float to) {
        if (anim != null) anim.cancel();
        anim = ValueAnimator.ofFloat(pos, to);
        anim.setDuration(260);
        anim.addUpdateListener(u -> { pos = (Float) u.getAnimatedValue(); invalidate(); });
        anim.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator a) { describe(); }
        });
        anim.start();
    }

    private void next() {
        int i = Math.round(pos);
        if (i >= 3) done.run();
        else go(i + 1);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = x;
                startPos = pos;
                drag = false;
                if (anim != null) anim.cancel();
                return true;
            case MotionEvent.ACTION_MOVE:
                if (Math.abs(x - downX) > dp * 8) drag = true;
                if (drag) { pos = Math.max(0, Math.min(3, startPos - (x - downX) / getWidth())); invalidate(); }
                return true;
            case MotionEvent.ACTION_UP:
                if (!drag) {
                    // Only the round button advances by touch; TalkBack double-tap clicks the whole view.
                    if (Math.hypot(x - (getWidth() - dp * 48), e.getY() - (getHeight() - dp * 48)) < dp * 44) next();
                    return true;
                }
                float d = (downX - x) / getWidth();
                go(Math.max(0, Math.min(3, startPos + (d > .12f ? 1 : d < -.12f ? -1 : 0))));
                return true;
            case MotionEvent.ACTION_CANCEL:
                go(Math.round(pos));
        }
        return true;
    }
}
