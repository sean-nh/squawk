package com.walkie.talkie;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.View;

/** The round push-to-talk key: dial ticks, a raised bezel, a domed cap and rings while on air. */
final class TalkButton extends View {
    private static final int TICKS = 60;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private Shader bezel;
    private Shader glow;
    private Shader cap;
    private int color = Theme.OFF;
    private String label = "";
    private String sub = "";
    private float target;
    private float level;
    private boolean live;

    TalkButton(Context context) {
        super(context);
        setClickable(true);
    }

    /** @param live true while sound is moving, which animates the rings and the dial. */
    void show(String label, String sub, int color, float level, boolean live) {
        if (color != this.color) {
            this.color = color;
            buildShaders();
        }
        this.label = label;
        this.sub = sub;
        this.target = Math.max(0, Math.min(1, level));
        this.live = live;
        setContentDescription(label + " " + sub);
        invalidate();
    }

    /** True if the point is on the round key, not in the empty corners of the view. */
    boolean hits(float x, float y) {
        float r = radius();
        float dx = x - getWidth() / 2f;
        float dy = y - getHeight() / 2f;
        return dx * dx + dy * dy <= r * r;
    }

    @Override
    public void setPressed(boolean pressed) {
        boolean was = isPressed();
        super.setPressed(pressed);
        if (was != pressed) {
            buildShaders();
            invalidate();
        }
    }

    private float radius() {
        return Math.min(getWidth(), getHeight()) / 2f;
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        buildShaders();
    }

    private void buildShaders() {
        float r = radius();
        if (r <= 0) return;
        float cx = getWidth() / 2f;
        float cy = getHeight() / 2f;
        glow = new RadialGradient(cx, cy, r,
                new int[]{Theme.alpha(color, 110), Theme.alpha(color, 0)},
                new float[]{0.68f, 1f}, Shader.TileMode.CLAMP);
        bezel = new LinearGradient(cx - r, cy - r, cx + r, cy + r,
                new int[]{0xFF5B6662, 0xFF20262A, 0xFF0A0C0D, 0xFF3A4346},
                new float[]{0f, 0.4f, 0.75f, 1f}, Shader.TileMode.CLAMP);
        // Pressing moves the light from above the cap to below it, so it looks pushed in.
        float light = isPressed() ? cy + r * 0.25f : cy - r * 0.30f;
        cap = new RadialGradient(cx, light, r * 0.95f,
                new int[]{Theme.mix(0xFF1B1F21, color, isPressed() ? 0.55f : 0.34f),
                        Theme.mix(0xFF0C0E0F, color, 0.12f)},
                null, Shader.TileMode.CLAMP);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float cx = getWidth() / 2f;
        float cy = getHeight() / 2f;
        float r = radius();
        if (r <= 0 || cap == null) return;
        level += (target - level) * 0.25f;

        paint.setStyle(Paint.Style.FILL);
        paint.setShader(glow);
        paint.setAlpha(live ? 150 + Math.round(105 * level) : 130);
        canvas.drawCircle(cx, cy, r, paint);
        paint.setShader(null);
        paint.setAlpha(255);

        if (live) {
            float phase = (System.currentTimeMillis() % 1200) / 1200f;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(r * 0.012f);
            for (int i = 0; i < 2; i++) {
                float p = (phase + i * 0.5f) % 1f;
                paint.setColor(Theme.alpha(color, Math.round(150 * (1 - p))));
                canvas.drawCircle(cx, cy, r * (0.80f + 0.19f * p), paint);
            }
        }

        // Dial ticks around the key; they light up with the voice level.
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(r * 0.014f);
        int lit = live ? Math.round(level * TICKS) : 0;
        for (int i = 0; i < TICKS; i++) {
            double a = Math.PI * 2 * i / TICKS - Math.PI / 2;
            float cos = (float) Math.cos(a);
            float sin = (float) Math.sin(a);
            float inner = r * (i % 5 == 0 ? 0.855f : 0.885f);
            paint.setColor(i < lit ? color : Theme.alpha(color, i % 5 == 0 ? 120 : 60));
            canvas.drawLine(cx + cos * inner, cy + sin * inner,
                    cx + cos * r * 0.925f, cy + sin * r * 0.925f, paint);
        }

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFF000000);
        paint.setShader(bezel);
        canvas.drawCircle(cx, cy, r * 0.80f, paint);
        paint.setShader(null);
        paint.setColor(0xFF050606);
        canvas.drawCircle(cx, cy, r * 0.725f, paint);

        float face = r * (isPressed() ? 0.680f : 0.695f);
        paint.setShader(cap);
        canvas.drawCircle(cx, cy, face, paint);
        paint.setShader(null);

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(r * 0.026f);
        paint.setColor(color);
        canvas.drawCircle(cx, cy, face - r * 0.02f, paint);

        drawMic(canvas, cx, cy - r * 0.30f, r * 0.15f);

        paint.setStyle(Paint.Style.FILL);
        paint.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setColor(Theme.TEXT);
        fit(label, r * 0.21f, r * 1.15f);
        canvas.drawText(label, cx, cy + (sub.isEmpty() ? r * 0.16f : r * 0.13f), paint);
        if (!sub.isEmpty()) {
            paint.setColor(color);
            fit(sub, r * 0.105f, r * 1.0f);
            canvas.drawText(sub, cx, cy + r * 0.32f, paint);
        }

        if (live || Math.abs(target - level) > 0.01f) postInvalidateDelayed(33);
    }

    private void drawMic(Canvas canvas, float cx, float cy, float s) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        box.set(cx - s * 0.34f, cy - s, cx + s * 0.34f, cy + s * 0.25f);
        canvas.drawRoundRect(box, s * 0.34f, s * 0.34f, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(s * 0.14f);
        box.set(cx - s * 0.62f, cy - s * 0.65f, cx + s * 0.62f, cy + s * 0.55f);
        canvas.drawArc(box, 0, 180, false, paint);
        canvas.drawLine(cx, cy + s * 0.55f, cx, cy + s * 0.88f, paint);
        canvas.drawLine(cx - s * 0.32f, cy + s * 0.9f, cx + s * 0.32f, cy + s * 0.9f, paint);
    }

    private void fit(String text, float size, float maxWidth) {
        paint.setTextSize(size);
        float width = paint.measureText(text);
        if (width > maxWidth) paint.setTextSize(size * maxWidth / width);
    }
}
