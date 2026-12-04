package com.ahi.webeye;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.HashSet;
import java.util.Set;

/**
 * Which sites may use the ELF-MN1's stereo display. A stereo session sends the page where the
 * viewer's eyes are, so each site is asked once (or every time), as browsers ask for a VR headset.
 * The app's own pages are always allowed.
 */
final class SitePermissions {
    private final SharedPreferences prefs;
    private final Set<String> thisRun = new HashSet<>();
    private final Set<String> http = new HashSet<>();

    SitePermissions(Context context) {
        prefs = context.getSharedPreferences("mn1_browser_sites", Context.MODE_PRIVATE);
    }

    boolean stereoAllowed(String origin) {
        if (origin.equals(UrlPolicy.APP_ORIGIN)) return true;
        return thisRun.contains(origin) || prefs.getStringSet("stereo", new HashSet<>()).contains(origin);
    }

    void allowStereo(String origin, boolean remember) {
        thisRun.add(origin);
        if (!remember) return;
        Set<String> s = new HashSet<>(prefs.getStringSet("stereo", new HashSet<>()));
        s.add(origin);
        prefs.edit().putStringSet("stereo", s).apply();
    }

    /** Plain-http hosts the user chose to open anyway (until the app ends). */
    boolean httpAllowed(String host) {
        return host != null && http.contains(host);
    }

    void allowHttp(String host) {
        if (host != null) http.add(host);
    }

    void clear() {
        thisRun.clear();
        http.clear();
        prefs.edit().clear().apply();
    }
}
