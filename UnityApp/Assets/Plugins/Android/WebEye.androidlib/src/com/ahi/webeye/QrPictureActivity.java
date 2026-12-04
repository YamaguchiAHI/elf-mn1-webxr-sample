package com.ahi.webeye;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.ImageDecoder;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.util.Log;

/**
 * Picks a picture (screenshot or photo) and reads the QR code in it: the QR reader on phones
 * without a camera. The system photo picker needs no storage permission. The answer goes back to
 * the browser through {@link #listener}.
 */
public class QrPictureActivity extends Activity {
    interface Listener {
        /** text: the code's contents, or null (no code found, or nothing picked: picked = false). */
        void onPicture(String text, boolean picked);
    }

    static Listener listener;
    private static final int PICK = 1;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (state != null) return;
        Intent pick;
        if (Build.VERSION.SDK_INT >= 33) {
            pick = new Intent(MediaStore.ACTION_PICK_IMAGES);
        } else {
            pick = new Intent(Intent.ACTION_GET_CONTENT);
            pick.addCategory(Intent.CATEGORY_OPENABLE);
        }
        pick.setType("image/*");
        try {
            startActivityForResult(pick, PICK);
        } catch (Exception e) {
            Log.w(WebBrowser.TAG, "no picture picker", e);
            answer(null, false);
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        Uri uri = resultCode == RESULT_OK && data != null ? data.getData() : null;
        if (uri == null) {
            answer(null, false);
            return;
        }
        String text = null;
        try {
            Bitmap b = ImageDecoder.decodeBitmap(ImageDecoder.createSource(getContentResolver(), uri),
                    (decoder, info, source) -> {
                        decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);   // getPixels needs it
                        int longest = Math.max(info.getSize().getWidth(), info.getSize().getHeight());
                        if (longest > 2400) decoder.setTargetSampleSize(longest / 1600);
                    });
            text = new QrDecoder(true).decode(b);
        } catch (Exception e) {
            Log.w(WebBrowser.TAG, "picture not read", e);
        }
        answer(text, true);
    }

    private void answer(String text, boolean picked) {
        Listener l = listener;
        listener = null;
        finish();
        overridePendingTransition(0, 0);
        if (l != null) l.onPicture(text, picked);
    }
}
