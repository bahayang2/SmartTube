package com.liskovsoft.bilibili;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;

public final class BiliImages {
    private BiliImages() {}

    public static Bitmap picture(String url) {
        byte[] data = BiliSocialFeed.pictureBytes(url);
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, options);
        options.inSampleSize = 1;
        while (options.outWidth / options.inSampleSize > 1600 || options.outHeight / options.inSampleSize > 1200) {
            options.inSampleSize *= 2;
        }
        options.inJustDecodeBounds = false;
        Bitmap bitmap = BitmapFactory.decodeByteArray(data, 0, data.length, options);
        if (bitmap != null) return bitmap;
        throw new IllegalStateException("圖片格式無效");
    }

    public static Bitmap qrBitmap(String url) {
        final int size = 512;
        try {
            BitMatrix matrix = new QRCodeWriter().encode(url, BarcodeFormat.QR_CODE, size, size);
            int[] pixels = new int[size * size];
            for (int y = 0; y < size; y++) {
                for (int x = 0; x < size; x++) {
                    pixels[y * size + x] = matrix.get(x, y) ? Color.BLACK : Color.WHITE;
                }
            }
            return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.RGB_565);
        } catch (WriterException | IllegalArgumentException invalid) {
            throw new IllegalStateException("無法產生 QR Code");
        }
    }
}
