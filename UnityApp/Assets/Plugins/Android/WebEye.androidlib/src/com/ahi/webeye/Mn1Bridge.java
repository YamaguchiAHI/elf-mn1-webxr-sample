package com.ahi.webeye;

import android.net.Uri;
import android.util.Log;
import android.webkit.WebView;

import androidx.annotation.NonNull;
import androidx.webkit.JavaScriptReplyProxy;
import androidx.webkit.WebMessageCompat;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import org.json.JSONObject;

import java.util.Collections;

/**
 * The page side's two channels to the app (WebViewCompat.addWebMessageListener: each message
 * carries the origin and frame it came from, unlike addJavascriptInterface).
 * <ul>
 * <li>{@code MN1Native}, in every page (mn1xr.js uses it): {"t":"request"} asks for a stereo
 *     session (the user is asked first), {"t":"begin", x, y, w, h} gives the canvas's place once
 *     the session draws, {"t":"end"}. Only the main frame of an allowed site gets a session.</li>
 * <li>{@code MN1Home}, only in the app's own pages: the bookmarks for the home page, opening an
 *     address, the QR reader.</li>
 * </ul>
 */
final class Mn1Bridge {
    interface Host {
        void askStereo(String origin, Runnable allow, Runnable deny);
        void sessionBegin(float x, float y, float w, float h);
        void sessionEnd();
        String bookmarksJson();
        void open(String url);
        void scanQr();
    }

    private final Host host;
    private JavaScriptReplyProxy sessionPage;
    private String sessionOrigin;
    private boolean granted;

    Mn1Bridge(WebView web, Host host) {
        this.host = host;
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            Log.e(WebBrowser.TAG, "this WebView has no WebMessageListener: no stereo display (update Android System WebView)");
            return;
        }
        WebViewCompat.addWebMessageListener(web, "MN1Native", Collections.singleton("*"), this::onNative);
        WebViewCompat.addWebMessageListener(web, "MN1Home", Collections.singleton(UrlPolicy.APP_ORIGIN), this::onHome);
    }

    private void onNative(@NonNull WebView view, @NonNull WebMessageCompat message, @NonNull Uri sourceOrigin,
                          boolean isMainFrame, @NonNull JavaScriptReplyProxy reply) {
        if (!isMainFrame) return;   // frames inside a page get no session
        JSONObject m = parse(message);
        if (m == null) return;
        String origin = sourceOrigin.toString();
        switch (m.optString("t")) {
            case "request":
                sessionPage = reply;
                sessionOrigin = origin;
                granted = false;
                host.askStereo(origin, () -> {
                    if (reply != sessionPage) return;
                    granted = true;
                    post(reply, "{\"t\":\"granted\"}");
                }, () -> {
                    if (reply == sessionPage) sessionPage = null;
                    post(reply, "{\"t\":\"denied\"}");
                });
                break;
            case "begin":
                if (reply != sessionPage || !granted || !origin.equals(sessionOrigin)) return;
                host.sessionBegin((float) m.optDouble("x"), (float) m.optDouble("y"),
                        (float) m.optDouble("w"), (float) m.optDouble("h"));
                break;
            case "end":
                if (reply != sessionPage) return;
                sessionPage = null;
                granted = false;
                host.sessionEnd();
                break;
            default:
                break;
        }
    }

    private void onHome(@NonNull WebView view, @NonNull WebMessageCompat message, @NonNull Uri sourceOrigin,
                        boolean isMainFrame, @NonNull JavaScriptReplyProxy reply) {
        if (!isMainFrame || !UrlPolicy.APP_ORIGIN.equals(sourceOrigin.toString())) return;
        JSONObject m = parse(message);
        if (m == null) return;
        switch (m.optString("t")) {
            case "bookmarks":
                post(reply, "{\"t\":\"bookmarks\",\"items\":" + host.bookmarksJson() + "}");
                break;
            case "open":
                String url = m.optString("url");
                if (UrlPolicy.isWeb(Uri.parse(url))) host.open(url);
                break;
            case "scan":
                host.scanQr();
                break;
            default:
                break;
        }
    }

    /** Asks the page in a session to end it (the back key, the ELF-MN1 sheet). */
    void stop() {
        if (sessionPage != null) post(sessionPage, "{\"t\":\"stop\"}");
    }

    /** The page went away (navigation): its session, if any, is over. */
    void forget() {
        sessionPage = null;
        granted = false;
    }

    private static void post(JavaScriptReplyProxy reply, String json) {
        try {
            reply.postMessage(json);
        } catch (Exception e) {
            Log.w(WebBrowser.TAG, "reply failed", e);
        }
    }

    private static JSONObject parse(WebMessageCompat message) {
        try {
            String d = message.getData();
            return d == null ? null : new JSONObject(d);
        } catch (Exception e) {
            return null;
        }
    }
}
