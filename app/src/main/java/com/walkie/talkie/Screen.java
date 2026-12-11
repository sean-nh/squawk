package com.walkie.talkie;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/** Background of the radio's display: a backlit glass with faint scan lines. */
final class Screen extends Drawable {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final float density;
    private Shader backlight;

    Screen(float density) {
        this.density = density;
    }

    @Override
    protected void onBoundsChange(Rect b) {
        backlight = new LinearGradient(0, b.top, 0, b.bottom,
                Theme.mix(Theme.PANEL, Theme.ACCENT, 0.13f), Theme.mix(Theme.BACKGROUND, Theme.ACCENT, 0.03f),
                Shader.TileMode.CLAMP);
    }

    @Override
    public void draw(Canvas canvas) {
        float radius = 14 * density;
        box.set(getBounds());
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFF000000);
        paint.setShader(backlight);
        canvas.drawRoundRect(box, radius, radius, paint);
        paint.setShader(null);

        paint.setColor(0x22000000);
        for (float y = box.top + radius / 2; y < box.bottom - radius / 2; y += 3 * density) {
            canvas.drawRect(box.left + 2 * density, y, box.right - 2 * density, y + density, paint);
        }

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.5f * density);
        paint.setColor(Theme.alpha(Theme.ACCENT, 90));
        box.inset(density, density);
        canvas.drawRoundRect(box, radius, radius, paint);
    }

    @Override
    public void setAlpha(int alpha) {
    }

    @Override
    public void setColorFilter(ColorFilter filter) {
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
