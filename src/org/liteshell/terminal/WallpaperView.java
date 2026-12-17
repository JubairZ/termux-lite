package org.liteshell.terminal;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

/** Draws a wallpaper with fit modes, opacity and a dark terminal scrim. */
final class WallpaperView extends View {
    static final int FIT_COVER = 0;
    static final int FIT_CONTAIN = 1;
    static final int FIT_STRETCH = 2;
    static final int FIT_TILE = 3;
    static final int FIT_CENTER = 4;

    static final String[] FIT_NAMES = {"Cover", "Contain", "Stretch", "Tile", "Center"};

    private Bitmap bitmap;
    private int sourceWidth;
    private int sourceHeight;
    private int fit = FIT_COVER;
    private int opacityPercent = 100;
    private int dimPercent = 35;
    private int overlayColor = 0xff0b1016;

    private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint tilePaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint overlayPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF destination = new RectF();
    private final Matrix tileMatrix = new Matrix();

    WallpaperView(Context context) {
        super(context);
        setWillNotDraw(false);
    }

    void setBitmap(Bitmap value, int logicalWidth, int logicalHeight) {
        if (value != null && !value.isRecycled() && logicalWidth > 0 && logicalHeight > 0) {
            sourceWidth = logicalWidth;
            sourceHeight = logicalHeight;
        } else if (value == null || value.isRecycled()) {
            sourceWidth = 0;
            sourceHeight = 0;
        }
        if (bitmap == value && (value == null || sourceWidth > 0)) {
            updateTileShader();
            invalidate();
            return;
        }
        bitmap = value;
        updateTileShader();
        invalidate();
    }

    void setBitmap(Bitmap value) {
        if (value == null || value.isRecycled()) {
            setBitmap(null, 0, 0);
        } else {
            setBitmap(value, value.getWidth(), value.getHeight());
        }
    }

    private void updateTileShader() {
        Bitmap current = bitmap;
        if (current == null || current.isRecycled() || sourceWidth <= 0 || sourceHeight <= 0) {
            tilePaint.setShader(null);
            return;
        }
        BitmapShader shader = new BitmapShader(current, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
        float scaleX = (float) sourceWidth / current.getWidth();
        float scaleY = (float) sourceHeight / current.getHeight();
        tileMatrix.reset();
        tileMatrix.setScale(scaleX, scaleY);
        shader.setLocalMatrix(tileMatrix);
        tilePaint.setShader(shader);
    }

    void setConfig(int fitMode, int opacity, int dim, int backgroundOverlay) {
        fit = clampFit(fitMode);
        opacityPercent = Math.max(0, Math.min(100, opacity));
        dimPercent = Math.max(0, Math.min(95, dim));
        overlayColor = backgroundOverlay;
        invalidate();
    }

    private static int clampFit(int value) {
        return value < FIT_COVER || value > FIT_CENTER ? FIT_COVER : value;
    }

    @Override protected void onDraw(Canvas canvas) {
        int width = getWidth();
        int height = getHeight();
        if (width <= 0 || height <= 0) return;

        Bitmap current = bitmap;
        if (current != null && !current.isRecycled()) {
            int alpha = Math.round(opacityPercent * 2.55f);
            bitmapPaint.setAlpha(alpha);
            tilePaint.setAlpha(alpha);
            float logicalWidth = sourceWidth > 0 ? sourceWidth : current.getWidth();
            float logicalHeight = sourceHeight > 0 ? sourceHeight : current.getHeight();
            if (logicalWidth > 0 && logicalHeight > 0) {
                if (fit == FIT_TILE) {
                    canvas.drawRect(0, 0, width, height, tilePaint);
                } else if (fit == FIT_CENTER) {
                    float left = (width - logicalWidth) / 2f;
                    float top = (height - logicalHeight) / 2f;
                    destination.set(left, top, left + logicalWidth, top + logicalHeight);
                    canvas.drawBitmap(current, null, destination, bitmapPaint);
                } else {
                    float scaleX = width / logicalWidth;
                    float scaleY = height / logicalHeight;
                    float scale;
                    if (fit == FIT_CONTAIN) {
                        scale = Math.min(scaleX, scaleY);
                    } else {
                        scale = Math.max(scaleX, scaleY);
                    }
                    if (fit == FIT_STRETCH) {
                        destination.set(0, 0, width, height);
                    } else {
                        float drawWidth = logicalWidth * scale;
                        float drawHeight = logicalHeight * scale;
                        float left = (width - drawWidth) / 2f;
                        float top = (height - drawHeight) / 2f;
                        destination.set(left, top, left + drawWidth, top + drawHeight);
                    }
                    canvas.drawBitmap(current, null, destination, bitmapPaint);
                }
            }
        }

        if (current != null && !current.isRecycled() && dimPercent > 0) {
            int alpha = Math.round(dimPercent * 2.55f);
            overlayPaint.setColor((overlayColor & 0x00ffffff) | (alpha << 24));
            canvas.drawRect(0, 0, width, height, overlayPaint);
        }
    }
}
