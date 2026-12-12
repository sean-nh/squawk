package com.walkie.talkie;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.View;

/** Title art: a handheld radio sending out waves, which settle after a few seconds. */
final class HeroView extends View {
    private static final long ANIMATE_MS = 3600;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private long started;
    private Shader body;

    HeroView(Context context) {
        super(context);
        setContentDescription(L.t("Squawk. Push to talk, any distance"));
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        started = SystemClock.uptimeMillis();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        body = new LinearGradient(0, 0, 0, h, Theme.mix(Theme.ACCENT, 0xFFFFFFFF, 0.25f),
                Theme.mix(Theme.ACCENT, 0xFF000000, 0.30f), Shader.TileMode.CLAMP);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float h = getHeight();
        float u = h / 100f; // the art is laid out on a 100-unit-high grid
        // Centre what is really drawn: from the radio's left edge to the end of the title.
        paint.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
        paint.setLetterSpacing(0.12f);
        paint.setTextSize(40 * u);
        float art = (72 - 14 - 4.8f) * u + paint.measureText("SQUAWK"); // 4.8: trailing letter gap
        float across = getWidth() / 0.92f; // width available once the canvas is scaled
        float left = Math.max(0, (across - art) / 2 - 14 * u);
        paint.setLetterSpacing(0);
        long age = SystemClock.uptimeMillis() - started;
        float phase = age < ANIMATE_MS ? (age % 1200) / 1200f : 1f;

        canvas.translate(0, 8 * u); // headroom for the highest wave
        canvas.scale(0.92f, 0.92f);

        // Waves from the antenna tip.
        float ax = left + 26 * u;
        float ay = 14 * u;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(2.6f * u);
        for (int i = 0; i < 3; i++) {
            float rad = (12 + 9 * i) * u;
            float lit = phase >= 1 ? 1f - i * 0.28f : Math.max(0.15f, 1f - Math.abs(phase * 4 - i - 0.5f));
            paint.setColor(Theme.alpha(Theme.ACCENT, Math.round(220 * lit)));
            box.set(ax - rad, ay - rad, ax + rad, ay + rad);
            canvas.drawArc(box, -42, 62, false, paint);
        }

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFF000000);
        paint.setShader(body);
        box.set(left + 23 * u, 12 * u, left + 29 * u, 40 * u);
        canvas.drawRoundRect(box, 3 * u, 3 * u, paint);
        box.set(left + 14 * u, 32 * u, left + 56 * u, 96 * u);
        canvas.drawRoundRect(box, 8 * u, 8 * u, paint);
        paint.setShader(null);
        paint.setColor(Theme.BACKGROUND);
        box.set(left + 21 * u, 39 * u, left + 49 * u, 58 * u);
        canvas.drawRoundRect(box, 3 * u, 3 * u, paint);
        for (int i = 0; i < 3; i++) {
            box.set(left + 21 * u, (66 + 8 * i) * u, left + 49 * u, (69.5f + 8 * i) * u);
            canvas.drawRoundRect(box, 2 * u, 2 * u, paint);
        }
        paint.setColor(Theme.GREEN);
        canvas.drawCircle(left + 28 * u, 48.5f * u, 3 * u, paint);

        paint.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
        paint.setTextAlign(Paint.Align.LEFT);
        paint.setColor(Theme.ACCENT);
        paint.setLetterSpacing(0.12f);
        paint.setTextSize(40 * u);
        float width = paint.measureText("SQUAWK");
        float room = across - left - 72 * u;
        if (width > room) paint.setTextSize(40 * u * room / width);
        canvas.drawText("SQUAWK", left + 72 * u, 62 * u, paint);
        paint.setLetterSpacing(0);
        paint.setTypeface(Typeface.DEFAULT);
        paint.setColor(Theme.MUTED);
        paint.setTextSize(13.5f * u);
        canvas.drawText(L.t("Push to talk, any distance"), left + 73 * u, 84 * u, paint);

        if (age < ANIMATE_MS) postInvalidateDelayed(33);
    }
}
