package it.condividy;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.*;
import android.text.*;
import android.util.TypedValue;
import android.view.View;

// Dimmed overlay that demonstrates one gesture at a time; tap advances.
final class Guide extends View {
    private static final String[] TEXT = {"Tocca Invita e fai inquadrare il QR.", "Scorri in su, o tocca il centro, e scegli la musica.",
            "I tasti volume regolano la Sveglia.", "Tieni premuto il centro con due dita: allinea con il microfono.",
            "Trascina un satellite: sinistra, destra o più lontano per abbassarlo."};

    private final OrbitView orbit;
    private final float dp, sp;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final ValueAnimator loop = ValueAnimator.ofFloat(0, 1);
    private final RectF rect = new RectF();
    private float t;
    private int step;

    Guide(Context c, OrbitView orbit, Runnable done) {
        super(c);
        this.orbit = orbit;
        dp = c.getResources().getDisplayMetrics().density;
        sp = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 1, c.getResources().getDisplayMetrics());
        loop.setDuration(1600);
        loop.setRepeatCount(ValueAnimator.INFINITE);
        loop.addUpdateListener(a -> { t = (Float) a.getAnimatedValue(); invalidate(); });
        setOnClickListener(v -> {
            if (++step >= TEXT.length) done.run();
            else describe();
        });
        describe();
    }

    private void describe() { setContentDescription("Gesto " + (step + 1) + " di 5. " + TEXT[step] + " Tocca per continuare."); }

    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); loop.start(); }
    @Override protected void onDetachedFromWindow() { loop.cancel(); super.onDetachedFromWindow(); }

    private void finger(Canvas c, float x, float y, float scale, float alpha) {
        float r = dp * 17 * scale;
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xffffffff);
        p.setAlpha((int) (46 * alpha));
        c.drawCircle(x, y, r, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(dp * 1.5f);
        p.setAlpha((int) (217 * alpha));
        c.drawCircle(x, y, r, p);
        p.setStyle(Paint.Style.FILL);
    }

    private void trail(Canvas c, float x0, float y0, float x1, float y1) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(dp * 1.5f);
        p.setColor(0x99ffffff);
        p.setPathEffect(new DashPathEffect(new float[]{dp * 4, dp * 4}, 0));
        c.drawLine(x0, y0, x1, y1, p);
        p.setPathEffect(null);
        p.setStyle(Paint.Style.FILL);
    }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), cx = orbit.cx(), cy = orbit.cy(), R = orbit.ring();
        c.drawColor(0x8c050506);
        float pulse = (float) Math.sin(Math.PI * t);
        switch (step) {
            case 0: {
                float ix = orbit.invite().centerX(), iy = orbit.invite().centerY();
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(dp * 1.5f);
                p.setColor(0xffffffff);
                p.setAlpha((int) (140 * (1 - t)));
                c.drawCircle(ix, iy, dp * 17 + t * dp * 40, p);
                p.setStyle(Paint.Style.FILL);
                finger(c, ix, iy, 1 - .15f * pulse, 1);
                break;
            }
            case 1: {
                float y0 = h - dp * 70, y = y0 - t * dp * 190;
                trail(c, cx, y0, cx, y);
                finger(c, cx, y, 1, Math.min(1, (1 - t) * 4));
                break;
            }
            case 2:
                p.setColor(OrbitView.MINT);
                for (int i = 0; i < 2; i++) {
                    p.setAlpha((int) (255 * (i == 0 ? .55f + .45f * pulse : .3f + .3f * pulse)));
                    float top = cy - R * .8f + i * dp * 40;
                    rect.set(w - dp * 5, top, w + dp * 2, top + dp * 32);
                    c.drawRoundRect(rect, dp * 3, dp * 3, p);
                }
                break;
            case 3:
                for (int i = 0; i < 2; i++) {
                    float y = cy + (i == 0 ? -.85f : .85f) * R;
                    finger(c, cx, y, 1, 1);
                    p.setStyle(Paint.Style.STROKE);
                    p.setColor(OrbitView.MINT);
                    rect.set(cx - dp * 24, y - dp * 24, cx + dp * 24, y + dp * 24);
                    c.drawArc(rect, -90, 360 * t, false, p);
                    p.setStyle(Paint.Style.FILL);
                }
                break;
            default: {
                double a = Math.toRadians(-62);
                float sx = cx + (float) Math.sin(a) * R, sy = cy - (float) Math.cos(a) * R, x = sx + t * R * .5f;
                trail(c, sx, sy, x, sy);
                finger(c, x, sy, 1, Math.min(1, (1 - t) * 4));
            }
        }
        float pad = dp * 20, bottom = h - dp * 60;
        tp.setTypeface(Typeface.create(Typeface.DEFAULT, 500, false));
        tp.setTextSize(17 * sp);
        tp.setColor(0xfff5f5f7);
        tp.setLetterSpacing(-.02f);
        StaticLayout l = StaticLayout.Builder.obtain(TEXT[step], 0, TEXT[step].length(), tp, (int) (w - 2 * pad)).build();
        c.save();
        c.translate(pad, bottom - l.getHeight());
        l.draw(c);
        c.restore();
        tp.setTypeface(Typeface.MONOSPACE);
        tp.setTextSize(9 * sp);
        tp.setColor(OrbitView.MINT);
        tp.setLetterSpacing(.1f);
        c.drawText("GESTO " + (step + 1) + "/5", pad, bottom - l.getHeight() - dp * 8, tp);
    }
}
