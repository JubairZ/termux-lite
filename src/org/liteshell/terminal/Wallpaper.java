package org.liteshell.terminal;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.net.Uri;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/** Loads and stores a downscaled terminal wallpaper in app-private storage. */
final class Wallpaper {
    private static final long MAX_INPUT_BYTES = 10L * 1024 * 1024;
    private static final int MAX_SOURCE_DIMENSION = 20000;
    private static final int MAX_DECODE_DIMENSION = 1920;
    private static final int JPEG_QUALITY = 88;

    private Wallpaper() {}

    static Bitmap load(File file, int maxDimension) throws IOException {
        if (!file.isFile() || file.length() == 0) throw new IOException("Wallpaper missing");
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getAbsolutePath(), bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw new IOException("Invalid wallpaper");
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, maxDimension);
        Bitmap bitmap = BitmapFactory.decodeFile(file.getAbsolutePath(), options);
        if (bitmap == null) throw new IOException("Cannot decode wallpaper");
        return bitmap;
    }

    static Bitmap importImage(Context context, Uri uri, File dest, int maxDimension) throws IOException {
        File directory = dest.getParentFile();
        if (directory == null || !directory.isDirectory()) throw new IOException("Wallpaper directory missing");
        File source = File.createTempFile("wallpaper-src", ".tmp", directory);
        File output = File.createTempFile("wallpaper-out", ".tmp", directory);
        try {
            copy(context, uri, source);
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(source.getAbsolutePath(), bounds);
            int width = bounds.outWidth;
            int height = bounds.outHeight;
            if (width <= 0 || height <= 0 || width > MAX_SOURCE_DIMENSION || height > MAX_SOURCE_DIMENSION)
                throw new IOException("Unsupported image");

            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = sampleSize(width, height, MAX_DECODE_DIMENSION);
            Bitmap bitmap = BitmapFactory.decodeFile(source.getAbsolutePath(), options);
            if (bitmap == null) throw new IOException("Cannot decode image");

            try {
                bitmap = applyExif(bitmap, source.getAbsolutePath());
                bitmap = scaleDown(bitmap, maxDimension);
                Bitmap.CompressFormat format = bitmap.hasAlpha()
                        ? Bitmap.CompressFormat.PNG : Bitmap.CompressFormat.JPEG;
                int quality = format == Bitmap.CompressFormat.PNG ? 100 : JPEG_QUALITY;
                try (OutputStream out = new FileOutputStream(output)) {
                    if (!bitmap.compress(format, quality, out)) throw new IOException("Cannot save wallpaper");
                }
                if (!output.renameTo(dest)) {
                    if (dest.exists()) dest.delete();
                    if (!output.renameTo(dest)) throw new IOException("Cannot store wallpaper");
                }
                return bitmap;
            } catch (IOException | RuntimeException | OutOfMemoryError failure) {
                bitmap.recycle();
                throw failure;
            }
        } finally {
            if (source.exists()) source.delete();
            if (output.exists()) output.delete();
        }
    }

    private static void copy(Context context, Uri uri, File dest) throws IOException {
        InputStream opened = context.getContentResolver().openInputStream(uri);
        if (opened == null) throw new IOException("Cannot open image");
        try (InputStream source = opened; OutputStream out = new FileOutputStream(dest)) {
            byte[] buffer = new byte[16384];
            long total = 0;
            for (int n; (n = source.read(buffer)) != -1; ) {
                total += n;
                if (total > MAX_INPUT_BYTES) throw new IOException("Image too large");
                out.write(buffer, 0, n);
            }
            if (total == 0) throw new IOException("Empty file");
        }
    }

    private static Bitmap applyExif(Bitmap source, String path) {
        int orientation = ExifInterface.ORIENTATION_NORMAL;
        try {
            orientation = new ExifInterface(path).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
        } catch (Exception ignored) {
        }
        Matrix matrix = new Matrix();
        switch (orientation) {
            case ExifInterface.ORIENTATION_FLIP_HORIZONTAL: matrix.setScale(-1, 1); break;
            case ExifInterface.ORIENTATION_ROTATE_180: matrix.setRotate(180); break;
            case ExifInterface.ORIENTATION_FLIP_VERTICAL: matrix.setScale(1, -1); break;
            case ExifInterface.ORIENTATION_TRANSPOSE: matrix.setRotate(90); matrix.postScale(-1, 1); break;
            case ExifInterface.ORIENTATION_ROTATE_90: matrix.setRotate(90); break;
            case ExifInterface.ORIENTATION_TRANSVERSE: matrix.setRotate(-90); matrix.postScale(-1, 1); break;
            case ExifInterface.ORIENTATION_ROTATE_270: matrix.setRotate(-90); break;
            default: return source;
        }
        Bitmap rotated = Bitmap.createBitmap(source, 0, 0, source.getWidth(), source.getHeight(), matrix, true);
        if (rotated != source) source.recycle();
        return rotated;
    }

    private static Bitmap scaleDown(Bitmap source, int maxDimension) {
        int width = source.getWidth();
        int height = source.getHeight();
        int longest = Math.max(width, height);
        if (longest <= maxDimension) return source;
        float scale = (float) maxDimension / longest;
        int newWidth = Math.max(1, Math.round(width * scale));
        int newHeight = Math.max(1, Math.round(height * scale));
        Bitmap scaled = Bitmap.createScaledBitmap(source, newWidth, newHeight, true);
        if (scaled != source) source.recycle();
        return scaled;
    }

    private static int sampleSize(int width, int height, int limit) {
        int sample = 1;
        int longest = Math.max(width, height);
        while (sample < 1024 && longest / sample > limit) sample <<= 1;
        return sample;
    }

    /** Returns a blurred copy of the bitmap, downscaled first to keep memory use low. */
    static Bitmap blur(Bitmap source, int radius) {
        if (source == null || source.isRecycled() || radius <= 0) return null;
        int sourceWidth = source.getWidth();
        int sourceHeight = source.getHeight();
        if (sourceWidth <= 0 || sourceHeight <= 0) return null;
        final int maxBlurDimension = 384;
        Bitmap working = source;
        Bitmap scaled = null;
        int longest = Math.max(sourceWidth, sourceHeight);
        if (longest > maxBlurDimension) {
            float factor = (float) maxBlurDimension / longest;
            int newWidth = Math.max(1, Math.round(sourceWidth * factor));
            int newHeight = Math.max(1, Math.round(sourceHeight * factor));
            scaled = Bitmap.createScaledBitmap(source, newWidth, newHeight, true);
            if (scaled != null) working = scaled;
        }
        try {
            int width = working.getWidth();
            int height = working.getHeight();
            int r = Math.min(48, Math.min(radius, Math.max(1, Math.min(width, height) / 2)));
            int[] pixels = new int[width * height];
            working.getPixels(pixels, 0, width, 0, 0, width, height);
            int[] temp = new int[width * height];
            int[] output = new int[width * height];
            blurHorizontal(pixels, temp, width, height, r);
            blurVertical(temp, output, width, height, r);
            int second = Math.max(1, r / 2);
            blurHorizontal(output, temp, width, height, second);
            blurVertical(temp, output, width, height, second);
            Bitmap result = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            result.setPixels(output, 0, width, 0, 0, width, height);
            return result;
        } finally {
            if (scaled != null && scaled != source) scaled.recycle();
        }
    }

    private static void blurHorizontal(int[] input, int[] output, int width, int height, int radius) {
        int window = radius * 2 + 1;
        for (int y = 0; y < height; y++) {
            int row = y * width;
            int a = 0, r = 0, g = 0, b = 0;
            for (int i = -radius; i <= radius; i++) {
                int pixel = input[row + clamp(i, width)];
                a += (pixel >>> 24) & 0xff;
                r += (pixel >>> 16) & 0xff;
                g += (pixel >>> 8) & 0xff;
                b += pixel & 0xff;
            }
            for (int x = 0; x < width; x++) {
                output[row + x] = ((a / window) << 24) | ((r / window) << 16)
                        | ((g / window) << 8) | (b / window);
                int remove = input[row + clamp(x - radius, width)];
                int add = input[row + clamp(x + radius + 1, width)];
                a += ((add >>> 24) & 0xff) - ((remove >>> 24) & 0xff);
                r += ((add >>> 16) & 0xff) - ((remove >>> 16) & 0xff);
                g += ((add >>> 8) & 0xff) - ((remove >>> 8) & 0xff);
                b += (add & 0xff) - (remove & 0xff);
            }
        }
    }

    private static void blurVertical(int[] input, int[] output, int width, int height, int radius) {
        int window = radius * 2 + 1;
        for (int x = 0; x < width; x++) {
            int a = 0, r = 0, g = 0, b = 0;
            for (int i = -radius; i <= radius; i++) {
                int pixel = input[clamp(i, height) * width + x];
                a += (pixel >>> 24) & 0xff;
                r += (pixel >>> 16) & 0xff;
                g += (pixel >>> 8) & 0xff;
                b += pixel & 0xff;
            }
            for (int y = 0; y < height; y++) {
                output[y * width + x] = ((a / window) << 24) | ((r / window) << 16)
                        | ((g / window) << 8) | (b / window);
                int remove = input[clamp(y - radius, height) * width + x];
                int add = input[clamp(y + radius + 1, height) * width + x];
                a += ((add >>> 24) & 0xff) - ((remove >>> 24) & 0xff);
                r += ((add >>> 16) & 0xff) - ((remove >>> 16) & 0xff);
                g += ((add >>> 8) & 0xff) - ((remove >>> 8) & 0xff);
                b += (add & 0xff) - (remove & 0xff);
            }
        }
    }

    private static int clamp(int value, int limit) {
        if (value < 0) return 0;
        if (value >= limit) return limit - 1;
        return value;
    }
}
