package com.ahi.webeye;

import android.graphics.Bitmap;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.LuminanceSource;
import com.google.zxing.NotFoundException;
import com.google.zxing.PlanarYUVLuminanceSource;
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.Result;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

/** Reads QR codes with ZXing, from camera frames (luminance) or from a picture. */
final class QrDecoder {
    private final QRCodeReader reader = new QRCodeReader();
    private final Map<DecodeHintType, Object> hints = new EnumMap<>(DecodeHintType.class);

    QrDecoder(boolean tryHarder) {
        hints.put(DecodeHintType.POSSIBLE_FORMATS, Collections.singletonList(BarcodeFormat.QR_CODE));
        hints.put(DecodeHintType.CHARACTER_SET, "UTF-8");
        if (tryHarder) hints.put(DecodeHintType.TRY_HARDER, Boolean.TRUE);
    }

    /** A camera frame's Y plane (rowStride bytes a row). */
    String decode(byte[] y, int rowStride, int width, int height) {
        return decode(new PlanarYUVLuminanceSource(y, rowStride, height, 0, 0, width, height, false));
    }

    String decode(Bitmap picture) {
        // ZXing works best on pictures of moderate size: large photos are shrunk first.
        Bitmap b = picture;
        int longest = Math.max(b.getWidth(), b.getHeight());
        if (longest > 1600) {
            float k = 1600f / longest;
            b = Bitmap.createScaledBitmap(b, Math.round(b.getWidth() * k), Math.round(b.getHeight() * k), true);
        }
        int[] px = new int[b.getWidth() * b.getHeight()];
        b.getPixels(px, 0, b.getWidth(), 0, 0, b.getWidth(), b.getHeight());
        LuminanceSource src = new RGBLuminanceSource(b.getWidth(), b.getHeight(), px);
        String s = decode(src);
        return s != null ? s : decode(src.invert());   // light code on a dark ground
    }

    private String decode(LuminanceSource source) {
        try {
            Result r = reader.decode(new BinaryBitmap(new HybridBinarizer(source)), hints);
            return r.getText();
        } catch (NotFoundException e) {
            return null;
        } catch (Exception e) {
            return null;
        } finally {
            reader.reset();
        }
    }
}
