package com.ahi.webeye;

import android.net.Uri;
import android.util.Patterns;

import java.util.Locale;
import java.util.regex.Matcher;

/** What the address bar turns typed text into, and how addresses are shown. */
final class UrlPolicy {
    /** The app's own pages (home, samples) come from its assets through this origin (WebViewAssetLoader). */
    static final String APP_HOST = "appassets.androidplatform.net";
    static final String APP_ORIGIN = "https://" + APP_HOST;
    static final String HOME = APP_ORIGIN + "/web/home.html";
    static final String SEARCH = "https://www.google.com/search?q=";

    private UrlPolicy() {
    }

    /** Typed text: an address as it is, a bare host name over https, anything else a search. */
    static String fromTyped(String text) {
        String t = text.trim();
        if (t.isEmpty()) return null;
        if (t.matches("(?i)^https?://\\S+$")) return t;
        if (t.matches("(?i)^[a-z][a-z0-9+.-]*:.*") && !t.matches("(?i)^[^\\s/:]+:\\d+(/.*)?$")) {
            return t;   // another scheme (refused or handed on later by the browser)
        }
        boolean hostLike = !t.contains(" ") && (t.contains(".") || t.startsWith("localhost"))
                && Patterns.WEB_URL.matcher("https://" + t).matches();
        if (hostLike) return "https://" + t;
        return SEARCH + Uri.encode(t);
    }

    static boolean isWeb(Uri u) {
        String s = u.getScheme();
        return s != null && (s.equalsIgnoreCase("https") || s.equalsIgnoreCase("http"));
    }

    static boolean isHttp(Uri u) {
        return "http".equalsIgnoreCase(u.getScheme());
    }

    static boolean isApp(String url) {
        if (url == null) return false;
        Uri u = Uri.parse(url);
        return "https".equalsIgnoreCase(u.getScheme()) && APP_HOST.equalsIgnoreCase(u.getHost());
    }

    static boolean isHome(String url) {
        return url != null && url.startsWith(HOME);
    }

    /** scheme://host[:port], as the web compares origins. */
    static String origin(String url) {
        Uri u = Uri.parse(url);
        if (u.getScheme() == null || u.getHost() == null) return "";
        String o = u.getScheme().toLowerCase(Locale.ROOT) + "://" + u.getHost().toLowerCase(Locale.ROOT);
        return u.getPort() > 0 ? o + ":" + u.getPort() : o;
    }

    /**
     * The host to show in the address bar when it is not being edited. The host stays as the URL
     * has it: an international (IDN) name shows as its xn-- form, so a look-alike cannot pass as
     * another site.
     */
    static String displayHost(String url) {
        if (url == null) return "";
        Uri u = Uri.parse(url);
        String h = u.getHost();
        if (h == null) return url;
        h = h.toLowerCase(Locale.ROOT);
        if (h.startsWith("www.")) h = h.substring(4);
        return h;
    }

    /** International (punycode) names, the usual vehicle of look-alike addresses. */
    static boolean isPunycode(String url) {
        Uri u = Uri.parse(url);
        String h = u.getHost();
        if (h == null) return false;
        for (String part : h.split("\\.")) if (part.toLowerCase(Locale.ROOT).startsWith("xn--")) return true;
        return false;
    }

    /** The first web address in a piece of shared text, or null. */
    static String firstUrl(String text) {
        if (text == null) return null;
        Matcher m = Patterns.WEB_URL.matcher(text);
        while (m.find()) {
            String found = m.group();
            if (found.matches("(?i)^https?://.*")) return found;
            if (found.contains(".") && !found.contains("@")) return "https://" + found;
        }
        return null;
    }
}
