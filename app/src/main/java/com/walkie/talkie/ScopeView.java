package com.walkie.talkie;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/** Scrolling signal bars on the radio's display. Flat while idle, so it costs nothing then. */
final class ScopeView extends View {
    private static final int BARS = 40;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float[] history = new float[BARS];
    private int color = Theme.OFF;
    private float level;
    private boolean live;
    private long step;

    ScopeView(Context context) {
        super(context);
    }

    void show(int color, float level, boolean live) {
        this.color = color;
        this.level = Math.max(0, Math.min(1, level));
        this.live = live;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        long now = System.currentTimeMillis() / 60;
        boolean moving = live;
        if (now != step) {
            step = now;
            System.arraycopy(history, 1, history, 0, BARS - 1);
            // A little wobble so a steady voice still reads as a waveform.
            history[BARS - 1] = live ? level * (0.55f + 0.45f * (float) Math.abs(Math.sin(now * 1.7))) : 0;
        }
        for (float h : history) moving |= h > 0.01f;

        float w = getWidth() / (float) BARS;
        float mid = getHeight() / 2f;
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(w * 0.45f);
        for (int i = 0; i < BARS; i++) {
            float half = Math.max(1f, history[i] * (mid - w));
            paint.setColor(history[i] > 0.01f ? color : Theme.alpha(color, 70));
            float x = w * i + w / 2f;
            canvas.drawLine(x, mid - half, x, mid + half, paint);
        }
        if (moving) postInvalidateDelayed(60);
    }
}
