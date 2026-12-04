package com.ahi.webeye;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Log;
import android.view.PixelCopy;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.ArrayDeque;

/**
 * What Unity (WebEyeHost.cs) talks to. The phone's screen shows a web browser ({@link BrowserUi},
 * a full-screen dialog over Unity's activity); this class hands Unity pictures of it:
 * <ul>
 * <li>outside a stereo session, the whole page (Unity lays it flat on the ELF-MN1's panel);</li>
 * <li>in a session, the page's canvas, both eyes side by side (Unity gives each eye its half).</li>
 * </ul>
 * The pictures come from the dialog's window by PixelCopy (public Android API), into one of three
 * direct buffers that Unity copies into a texture. Unity sends the page the eyes' and panel's
 * places with {@link #js}; mn1xr.js (in every page) turns them into WebXR views.
 */
public class WebBrowser {
    static final String TAG = "WebEye";
    static volatile WebBrowser instance;

    final Activity activity;
    private BrowserUi ui;
    private final HandlerThread copyThread = new HandlerThread("WebEyeCopy");
    private final Handler copyHandler;

    // The session's canvas, in the WebView's pixels; xrWidth = 0 when there is no session.
    private volatile float xrLeft, xrTop, xrWidth, xrHeight;
    private volatile boolean copying;
    private volatile int frames;

    /** One picture: pixels (rows from the top, RGBA), its size and whether it is a session's. */
    public static class Frame {
        public ByteBuffer pixels;
        public int width, height;
        public boolean xr;
    }

    private Frame writing, ready, reading;
    private final ArrayDeque<Frame> free = new ArrayDeque<>();
    private Bitmap bitmap;

    /**
     * @param home  the first page (null or empty: the app's home page)
     * @param debug lets Chrome's DevTools inspect the WebView (development builds only)
     */
    public WebBrowser(Activity activity, final String home, final boolean debug) {
        this.activity = activity;
        instance = this;
        copyThread.start();
        copyHandler = new Handler(copyThread.getLooper());
        for (int i = 0; i < 3; i++) free.add(new Frame());
        writing = free.poll();
        final String polyfill = readAsset("mn1/mn1xr.js");
        activity.runOnUiThread(() -> {
            try {
                ui = new BrowserUi(activity, this, polyfill, debug);
                ui.build(home != null && !home.isEmpty() ? home : UrlPolicy.HOME);
            } catch (Throwable t) {
                Log.e(TAG, "browser failed", t);
            }
        });
    }

    private String readAsset(String path) {
        try (InputStream in = activity.getAssets().open(path)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            int n;
            while ((n = in.read(b)) > 0) out.write(b, 0, n);
            return out.toString("UTF-8");
        } catch (Exception e) {
            Log.e(TAG, "no " + path + ": sites get no WebXR", e);
            return "";
        }
    }

    // ---- from the browser ---------------------------------------------------------------

    void sessionBegin(float x, float y, float w, float h) {
        xrLeft = x;
        xrTop = y;
        xrHeight = h;
        xrWidth = w;
        Log.i(TAG, "session: canvas " + w + "x" + h + " px at " + x + "," + y);
        sendUnity("OnSession", "1");
    }

    void sessionEnd() {
        if (xrWidth <= 0) return;
        xrWidth = 0;
        Log.i(TAG, "session ended");
        sendUnity("OnSession", "0");
    }

    /** A new page started loading: a session of the old one is over. */
    void pageChanged() {
        sessionEnd();
    }

    void connect() {
        sendUnity("OnConnect", "");
    }

    static void sendUnity(String method, String arg) {
        try {
            Class<?> c = Class.forName("com.unity3d.player.UnityPlayer");
            c.getMethod("UnitySendMessage", String.class, String.class, String.class).invoke(null, "WebEye", method, arg);
        } catch (Throwable t) {
            Log.e(TAG, "UnitySendMessage failed", t);
        }
    }

    // ---- from Unity ---------------------------------------------------------------------

    /** Runs a line of JavaScript in the page's main frame (on the UI thread, not waiting). */
    public void js(final String code) {
        final BrowserUi u = ui;
        if (u == null || u.web == null) return;
        u.web.post(() -> u.web.evaluateJavascript(code, null));
    }

    /** Opens an address (a shared link, an intent extra, ...). */
    public void load(final String url) {
        activity.runOnUiThread(() -> {
            if (ui != null) ui.open(url);
        });
    }

    /**
     * The ELF-MN1's state for the toolbar and the ELF-MN1 sheet: state 0 not connected,
     * 1 connecting, 2 connected; the connect button's label; stats for the curious.
     */
    public void mn1Status(final int state, final String title, final String note, final String button, final String stats) {
        activity.runOnUiThread(() -> {
            if (ui != null && ui.web != null) ui.setMn1(state, title, note, button, stats);
        });
    }

    public boolean inSession() {
        return xrWidth > 0;
    }

    /**
     * Asks for a new picture (skipped while the last one is still being copied). maxWidth
     * shrinks the page's picture outside a session; a session's canvas is taken pixel for pixel.
     */
    public void request(final int maxWidth) {
        final BrowserUi u = ui;
        if (u == null || u.web == null || copying || !u.web.isAttachedToWindow() || u.web.getWidth() == 0) return;
        copying = true;
        u.web.post(() -> {
            try {
                copy(u, maxWidth);
            } catch (Throwable t) {
                copying = false;
                Log.e(TAG, "copy failed", t);
            }
        });
    }

    private void copy(BrowserUi u, int maxWidth) {
        int[] at = new int[2];
        u.web.getLocationInWindow(at);
        final boolean xr = xrWidth > 0;
        Rect src;
        int w, h;
        if (xr) {
            // (mn1xr.js gives the canvas in the WebView's own pixels, zoom included)
            int x = at[0] + Math.round(xrLeft), y = at[1] + Math.round(xrTop);
            src = new Rect(x, y, x + Math.round(xrWidth), y + Math.round(xrHeight));
            w = src.width();
            h = src.height();
        } else {
            src = new Rect(at[0], at[1], at[0] + u.web.getWidth(), at[1] + u.web.getHeight());
            w = Math.min(maxWidth, src.width());
            h = Math.round(src.height() * (float) w / src.width());
        }
        if (w <= 0 || h <= 0) {
            copying = false;
            return;
        }
        if (bitmap == null || bitmap.getWidth() != w || bitmap.getHeight() != h) {
            bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        }
        final int fw = w, fh = h;
        PixelCopy.request(u.dialog.getWindow(), src, bitmap, result -> {
            if (result == PixelCopy.SUCCESS) {
                Frame f = writing;
                int bytes = fw * fh * 4;
                if (f.pixels == null || f.pixels.capacity() != bytes) f.pixels = ByteBuffer.allocateDirect(bytes);
                f.pixels.rewind();
                bitmap.copyPixelsToBuffer(f.pixels);
                f.width = fw;
                f.height = fh;
                f.xr = xr;
                synchronized (WebBrowser.this) {
                    if (ready != null) free.add(ready);
                    ready = f;
                    writing = free.poll();
                }
                frames++;
            } else {
                Log.w(TAG, "PixelCopy result " + result);
            }
            copying = false;
        }, copyHandler);
    }

    /** The newest picture, or null when none is new since the last call. */
    public synchronized Frame latest() {
        if (ready == null) return null;
        if (reading != null) free.add(reading);
        reading = ready;
        ready = null;
        return reading;
    }

    public int frames() {
        return frames;
    }
}
