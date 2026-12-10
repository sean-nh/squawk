package com.walkie.talkie;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.View;

/** The big round push-to-talk key: a glow that follows the voice level, a bezel and a label. */
final class TalkButton extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int color = Theme.OFF;
    private String label = "";
    private String sub = "";
    private float level;

    TalkButton(Context context) {
        super(context);
        setClickable(true);
    }

    void show(String label, String sub, int color, float level) {
        this.label = label;
        this.sub = sub;
        this.color = color;
        this.level = Math.max(0, Math.min(1, level));
        setContentDescription(label + " " + sub);
        invalidate();
    }

    /** True if the point is on the round key, not in the empty corners of the view. */
    boolean hits(float x, float y) {
        float r = Math.min(getWidth(), getHeight()) / 2f;
        float dx = x - getWidth() / 2f;
        float dy = y - getHeight() / 2f;
        return dx * dx + dy * dy <= r * r;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float cx = getWidth() / 2f;
        float cy = getHeight() / 2f;
        float r = Math.min(getWidth(), getHeight()) / 2f;
        if (r <= 0) return;

        float glow = r * (0.82f + 0.18f * level);
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new RadialGradient(cx, cy, glow,
                new int[]{Theme.alpha(color, 120), Theme.alpha(color, 0)},
                new float[]{0.7f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawCircle(cx, cy, glow, paint);
        paint.setShader(null);

        paint.setColor(Theme.PANEL);
        canvas.drawCircle(cx, cy, r * 0.80f, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(r * 0.045f);
        paint.setColor(color);
        canvas.drawCircle(cx, cy, r * 0.74f, paint);

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Theme.alpha(color, isPressed() ? 80 : 40));
        canvas.drawCircle(cx, cy, r * 0.69f, paint);

        // Speaker grille above and below the label.
        paint.setColor(Theme.alpha(color, 150));
        for (int row = -1; row <= 1; row += 2) {
            for (int i = -3; i <= 3; i++) {
                canvas.drawCircle(cx + i * r * 0.085f, cy + row * r * 0.43f, r * 0.018f, paint);
            }
        }

        paint.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setColor(Theme.TEXT);
        fit(label, r * 0.20f, r * 1.2f);
        canvas.drawText(label, cx, cy + (sub.isEmpty() ? r * 0.07f : -r * 0.01f), paint);
        if (!sub.isEmpty()) {
            paint.setColor(color);
            fit(sub, r * 0.12f, r * 1.1f);
            canvas.drawText(sub, cx, cy + r * 0.19f, paint);
        }
    }

    private void fit(String text, float size, float maxWidth) {
        paint.setTextSize(size);
        float width = paint.measureText(text);
        if (width > maxWidth) paint.setTextSize(size * maxWidth / width);
    }
}
