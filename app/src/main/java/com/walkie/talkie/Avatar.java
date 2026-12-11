package com.walkie.talkie;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;

import java.util.Locale;

/** A coloured disc with the first letter of someone's call sign. */
final class Avatar extends Drawable {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final String letter;
    private final int color;
    private final int size;

    Avatar(String name, int color, int size) {
        this.letter = name.isEmpty() ? "?"
                : name.substring(0, name.offsetByCodePoints(0, 1)).toUpperCase(Locale.getDefault());
        this.color = color;
        this.size = size;
        setBounds(0, 0, size, size);
    }

    @Override
    public void draw(Canvas canvas) {
        Rect b = getBounds();
        float r = Math.min(b.width(), b.height()) / 2f;
        paint.setColor(color);
        canvas.drawCircle(b.exactCenterX(), b.exactCenterY(), r, paint);
        paint.setColor(0xFF0A100D);
        paint.setTypeface(Typeface.DEFAULT_BOLD);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextSize(r * 1.15f);
        canvas.drawText(letter, b.exactCenterX(), b.exactCenterY() - (paint.ascent() + paint.descent()) / 2, paint);
    }

    @Override
    public int getIntrinsicWidth() {
        return size;
    }

    @Override
    public int getIntrinsicHeight() {
        return size;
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
