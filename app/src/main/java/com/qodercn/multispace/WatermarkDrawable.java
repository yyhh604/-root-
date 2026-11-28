package com.qodercn.multispace;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.util.TypedValue;

/** Draws the app background with subtle, repeated non-commercial watermarks. */
final class WatermarkDrawable extends Drawable {
    private final int backgroundColor;
    private final int watermarkColor;
    private final String nonCommercialText;
    private final String brandText;
    private final float horizontalSpacing;
    private final float verticalSpacing;
    private final float lineHeight;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bitmapPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private Bitmap watermarkCache;
    private int cacheWidth;
    private int cacheHeight;
    private int alpha = 255;

    WatermarkDrawable(Context context) {
        backgroundColor = Ui.color(context, R.color.background);
        watermarkColor = Ui.color(context, R.color.text);
        nonCommercialText = context.getString(R.string.watermark_non_commercial);
        brandText = context.getString(R.string.app_name);
        horizontalSpacing = Ui.dp(context, 232);
        verticalSpacing = Ui.dp(context, 148);
        lineHeight = Ui.dp(context, 26);
        paint.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 15,
                context.getResources().getDisplayMetrics()));
        paint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.NORMAL));
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setColor(Color.argb(0x18, Color.red(watermarkColor),
                Color.green(watermarkColor), Color.blue(watermarkColor)));
        bitmapPaint.setAlpha(alpha);
    }

    @Override
    public void draw(Canvas canvas) {
        Rect bounds = getBounds();
        if (bounds.isEmpty()) return;
        canvas.drawColor(backgroundColor);
        if (watermarkCache == null || cacheWidth != bounds.width()
                || cacheHeight != bounds.height()) {
            cacheWidth = bounds.width();
            cacheHeight = bounds.height();
            watermarkCache = Bitmap.createBitmap(cacheWidth, cacheHeight, Bitmap.Config.ARGB_8888);
            Canvas cache = new Canvas(watermarkCache);
            cache.rotate(-28f, cacheWidth / 2f, cacheHeight / 2f);
            float extent = (float) Math.hypot(cacheWidth, cacheHeight)
                    + horizontalSpacing + verticalSpacing;
            int row = 0;
            for (float y = -extent; y <= extent; y += verticalSpacing) {
                float offset = (row++ % 2) * horizontalSpacing / 2f;
                for (float x = -extent + offset; x <= extent; x += horizontalSpacing) {
                    cache.drawText(nonCommercialText, x, y, paint);
                    cache.drawText(brandText, x, y + lineHeight, paint);
                }
            }
        }
        canvas.drawBitmap(watermarkCache, bounds.left, bounds.top, bitmapPaint);
    }

    @Override
    public void setAlpha(int alpha) {
        this.alpha = clampAlpha(alpha);
        bitmapPaint.setAlpha(this.alpha);
        invalidateSelf();
    }

    @Override
    public int getAlpha() {
        return alpha;
    }

    @Override
    public void setColorFilter(ColorFilter colorFilter) {
        bitmapPaint.setColorFilter(colorFilter);
        invalidateSelf();
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }

    private static int clampAlpha(int value) {
        return Math.max(0, Math.min(255, value));
    }
}
