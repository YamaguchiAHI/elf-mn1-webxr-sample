package com.ahi.webeye;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.net.http.SslCertificate;
import android.net.http.SslError;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.util.Log;
import android.util.TypedValue;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.ConsoleMessage;
import android.webkit.CookieManager;
import android.webkit.GeolocationPermissions;
import android.webkit.PermissionRequest;
import android.webkit.SslErrorHandler;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebStorage;
import android.webkit.WebView;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.webkit.SafeBrowsingResponseCompat;
import androidx.webkit.WebResourceErrorCompat;
import androidx.webkit.WebSettingsCompat;
import androidx.webkit.WebViewAssetLoader;
import androidx.webkit.WebViewClientCompat;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import java.io.InputStream;
import java.net.URLConnection;
import java.text.DateFormat;
import java.util.Collections;
import java.util.List;

/**
 * The browser's screen and behaviour: toolbar (home, address, ELF-MN1, menu), page, notices,
 * bottom sheets, and the WebView's safety settings:
 * <ul>
 * <li>https only by default: plain http asks first; TLS errors are never passed;</li>
 * <li>Google Safe Browsing (phishing, malware) with a notice of its own and no way past it;</li>
 * <li>no file or content access, no mixed content, no third-party cookies, no pop-up windows;</li>
 * <li>pages get no camera, microphone or location; other apps' links ask first;</li>
 * <li>a stereo session (which sends the page where the eyes are) asks per site.</li>
 * </ul>
 */
final class BrowserUi implements Mn1Bridge.Host {
    private static final String TAG = WebBrowser.TAG;
    static final String USER_AGENT_TAG = " MN1Browser/1.0";

    private final Activity activity;
    private final WebBrowser owner;
    private final Context ctx;
    private final boolean debug;
    final Bookmarks bookmarks;
    final SitePermissions sites;

    Dialog dialog;
    WebView web;
    private EditText address;
    private ImageView security;
    private ImageButton pillAction, displayButton;
    private View pill, dot;
    private ProgressBar progress;
    private ScrollView notice;
    private FrameLayout fullscreen;
    private View customView;
    private WebChromeClient.CustomViewCallback customCallback;
    QrScanner scanner;
    Mn1Bridge bridge;
    private WebViewAssetLoader assets;
    private String polyfill;
    private String pending;   // the address being opened (main frame)

    // what Unity last said about the ELF-MN1
    private int mn1State;
    private String mn1Title = "ELF-MN1 未接続", mn1Note = "", mn1Button = "ELF-MN1 に接続", mn1Stats = "";
    private Dialog mn1Sheet;
    private TextView mn1SheetTitle, mn1SheetNote, mn1SheetStats;
    private Button mn1SheetConnect;

    BrowserUi(Activity activity, WebBrowser owner, String polyfill, boolean debug) {
        this.activity = activity;
        this.owner = owner;
        this.polyfill = polyfill;
        this.debug = debug;
        this.ctx = new ContextThemeWrapper(activity, R.style.Mn1Browser);
        bookmarks = new Bookmarks(activity);
        sites = new SitePermissions(activity);
    }

    // ---- building ---------------------------------------------------------------------------

    @SuppressLint("SetJavaScriptEnabled")
    void build(String home) {
        dialog = new Dialog(ctx, R.style.Mn1Browser);
        Window w = dialog.getWindow();
        // Unity's activity runs without hardware acceleration; the WebView needs it.
        w.setFlags(WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED, WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED);
        w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        View root = LayoutInflater.from(ctx).inflate(R.layout.mn1_browser, null);
        dialog.setContentView(root);
        dialog.setCancelable(false);

        address = root.findViewById(R.id.mn1_address);
        security = root.findViewById(R.id.mn1_security);
        pill = root.findViewById(R.id.mn1_pill);
        pillAction = root.findViewById(R.id.mn1_pill_action);
        displayButton = root.findViewById(R.id.mn1_display);
        dot = root.findViewById(R.id.mn1_display_dot);
        progress = root.findViewById(R.id.mn1_progress);
        notice = root.findViewById(R.id.mn1_notice);
        fullscreen = root.findViewById(R.id.mn1_fullscreen);
        scanner = new QrScanner(activity, root.findViewById(R.id.mn1_scanner), this);

        root.findViewById(R.id.mn1_home).setOnClickListener(v -> open(UrlPolicy.HOME));
        root.findViewById(R.id.mn1_menu).setOnClickListener(this::showMenu);
        displayButton.setOnClickListener(v -> showMn1Sheet());
        security.setOnClickListener(v -> showSecuritySheet());
        pillAction.setOnClickListener(v -> {
            if (address.hasFocus()) address.setText("");
            else scanQr();
        });
        address.setOnFocusChangeListener((v, focused) -> showAddress());
        address.setImeHintLocales(new android.os.LocaleList(java.util.Locale.US));   // URLs: start in English
        address.setOnEditorActionListener((v, action, event) -> {
            boolean enter = event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER && event.getAction() == KeyEvent.ACTION_DOWN;
            if (action != EditorInfo.IME_ACTION_GO && !enter) return false;
            String url = UrlPolicy.fromTyped(address.getText().toString());
            if (url != null) open(url);
            return true;
        });

        web = new WebView(ctx);
        ((FrameLayout) root.findViewById(R.id.mn1_web_holder)).addView(web, new FrameLayout.LayoutParams(-1, -1));
        setUpWebView();
        bridge = new Mn1Bridge(web, this);
        dialog.setOnKeyListener((d, keyCode, event) -> {
            if (keyCode == KeyEvent.KEYCODE_BACK && event.getAction() == KeyEvent.ACTION_UP) {
                back();
                return true;
            }
            return false;
        });
        dialog.show();
        w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        // Unity's manifest opts into the new back handling (enableOnBackInvokedCallback): on
        // Android 13 and later the back key arrives only here, on whichever window has the focus.
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            android.window.OnBackInvokedCallback onBack = this::back;
            dialog.getOnBackInvokedDispatcher().registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_OVERLAY, onBack);
            activity.getOnBackInvokedDispatcher().registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_OVERLAY, onBack);
        }
        setMn1(0, mn1Title, "", mn1Button, "");
        open(home);
    }

    @SuppressLint("SetJavaScriptEnabled")
    private void setUpWebView() {
        WebView.setWebContentsDebuggingEnabled(debug);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setGeolocationEnabled(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        s.setSupportMultipleWindows(false);          // window.open / target=_blank open here
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        s.setMediaPlaybackRequiresUserGesture(true);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        s.setSupportZoom(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setUserAgentString(s.getUserAgentString() + USER_AGENT_TAG);
        if (WebViewFeature.isFeatureSupported(WebViewFeature.SAFE_BROWSING_ENABLE)) WebSettingsCompat.setSafeBrowsingEnabled(s, true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, false);
        WebViewCompat.startSafeBrowsing(ctx, ok -> Log.i(TAG, "Safe Browsing " + (ok ? "on" : "not available on this device")));

        // The app's own pages, from its assets, at https://appassets.androidplatform.net/web/...
        // and /samples/... (a secure origin; file:// stays off).
        assets = new WebViewAssetLoader.Builder()
                .addPathHandler("/web/", path -> asset("web/", path))
                .addPathHandler("/samples/", path -> asset("samples/", path))
                .build();

        boolean early = WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT) && polyfill.length() > 0;
        if (early) WebViewCompat.addDocumentStartJavaScript(web, polyfill, Collections.singleton("*"));
        Log.i(TAG, "document start script " + (early ? "on" : "not supported: injected on page start"));
        final boolean injectLate = !early;

        web.setWebViewClient(new WebViewClientCompat() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                return assets.shouldInterceptRequest(request.getUrl());
            }

            @Override
            public boolean shouldOverrideUrlLoading(@NonNull WebView view, @NonNull WebResourceRequest request) {
                return !allowNavigation(request.getUrl(), request.isForMainFrame(), request.hasGesture());
            }

            @Override
            public void onPageStarted(WebView view, String url, Bitmap favicon) {
                bridge.forget();
                owner.pageChanged();
                progress.setVisibility(View.VISIBLE);
                showAddress();
                if (injectLate) view.evaluateJavascript(polyfill, null);
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                progress.setVisibility(View.GONE);
                showAddress();
            }

            @Override
            public void onReceivedError(@NonNull WebView view, @NonNull WebResourceRequest request, @NonNull WebResourceErrorCompat error) {
                if (!request.isForMainFrame()) return;
                // A notice already stands for this page (a blocked site, a certificate error): the
                // load it stopped ends here as aborted, which is no news for the user.
                if (notice.getVisibility() == View.VISIBLE && noticeUrl != null) return;
                int code = WebViewFeature.isFeatureSupported(WebViewFeature.WEB_RESOURCE_ERROR_GET_CODE) ? error.getErrorCode() : 0;
                CharSequence what = WebViewFeature.isFeatureSupported(WebViewFeature.WEB_RESOURCE_ERROR_GET_DESCRIPTION) ? error.getDescription() : "";
                if (String.valueOf(what).contains("ERR_ABORTED")) return;   // stopped on purpose (another load took over)
                showLoadError(request.getUrl().toString(), code, String.valueOf(what));
            }

            @Override
            public void onReceivedSslError(WebView view, SslErrorHandler handler, SslError error) {
                // Never go on past a certificate error. A page's own address gets a notice; a
                // failing image or script in a page is only left out.
                handler.cancel();
                String h = Uri.parse(error.getUrl()).getHost();
                if (pending != null && h != null && h.equalsIgnoreCase(Uri.parse(pending).getHost())) showTlsError(error);
                else Log.w(TAG, "TLS error in a part of the page: " + error.getUrl());
            }

            @Override
            public void onSafeBrowsingHit(@NonNull WebView view, @NonNull WebResourceRequest request, int threatType,
                                          @NonNull SafeBrowsingResponseCompat callback) {
                if (WebViewFeature.isFeatureSupported(WebViewFeature.SAFE_BROWSING_RESPONSE_BACK_TO_SAFETY)) {
                    callback.backToSafety(false);
                }
                showUnsafe(request.getUrl().toString(), threatType);
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int p) {
                progress.setProgress(p);
                if (p >= 100) progress.setVisibility(View.GONE);
            }

            @Override
            public void onReceivedTitle(WebView view, String title) {
                showAddress();
            }

            @Override
            public void onPermissionRequest(PermissionRequest request) {
                request.deny();   // no camera or microphone for pages
            }

            @Override
            public void onGeolocationPermissionsShowPrompt(String origin, GeolocationPermissions.Callback callback) {
                callback.invoke(origin, false, false);
            }

            @Override
            public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams params) {
                return false;
            }

            @Override
            public void onShowCustomView(View view, CustomViewCallback callback) {
                customView = view;
                customCallback = callback;
                fullscreen.addView(view, new FrameLayout.LayoutParams(-1, -1));
                fullscreen.setVisibility(View.VISIBLE);
            }

            @Override
            public void onHideCustomView() {
                hideCustomView();
            }

            @Override
            public boolean onConsoleMessage(ConsoleMessage m) {
                if (debug || m.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                    Log.i(TAG, "console: " + m.message() + " (" + m.sourceId() + ":" + m.lineNumber() + ")");
                }
                return true;
            }
        });

        web.setDownloadListener((url, userAgent, disposition, mime, length) -> new AlertDialog.Builder(ctx)
                .setTitle("ダウンロードはできません")
                .setMessage("このアプリではファイルを保存できません。ほかのブラウザで開きますか？\n\n" + UrlPolicy.displayHost(url))
                .setNegativeButton("キャンセル", null)
                .setPositiveButton("ほかのブラウザで開く", (d, i) -> openOutside(url))
                .show());
    }

    private WebResourceResponse asset(String base, String path) {
        if (path.contains("..")) return null;
        String p = path.isEmpty() || path.endsWith("/") ? path + "index.html" : path;
        try {
            InputStream in = activity.getAssets().open(base + p);
            String mime = URLConnection.guessContentTypeFromName(p);
            if (p.endsWith(".js") || p.endsWith(".mjs")) mime = "text/javascript";
            else if (p.endsWith(".css")) mime = "text/css";
            else if (p.endsWith(".json")) mime = "application/json";
            else if (p.endsWith(".svg")) mime = "image/svg+xml";
            else if (p.endsWith(".glb")) mime = "model/gltf-binary";
            WebResourceResponse r = new WebResourceResponse(mime == null ? "application/octet-stream" : mime, "UTF-8", in);
            return r;
        } catch (Exception e) {
            return null;
        }
    }

    // ---- navigation -------------------------------------------------------------------------

    /** Opens an address (from the address bar, a bookmark, a QR code, a shared link, Unity). */
    @Override
    public void open(String url) {
        if (url == null) return;
        hideNotice();
        address.clearFocus();
        web.requestFocus();   // (else the focus falls on the first toolbar button)
        hideKeyboard();
        if (allowNavigation(Uri.parse(url), true, true)) web.loadUrl(url);
    }

    /**
     * Whether the WebView may go to this address. Plain http (main frame) asks first; other
     * schemes are handed to other apps only after asking, and only on a tap; javascript:, file:,
     * content: and data: at the top level are refused.
     */
    boolean allowNavigation(Uri u, boolean mainFrame, boolean gesture) {
        String scheme = u.getScheme() == null ? "" : u.getScheme().toLowerCase(java.util.Locale.ROOT);
        switch (scheme) {
            case "https":
                if (mainFrame) pending = u.toString();
                return true;
            case "http":
                if (!mainFrame) return true;
                if (sites.httpAllowed(u.getHost())) {
                    pending = u.toString();
                    return true;
                }
                showHttpWarning(u.toString());
                return false;
            case "about":
                return u.toString().equals("about:blank");
            case "intent":
                handleIntentLink(u.toString(), gesture);
                return false;
            case "javascript":
            case "file":
            case "content":
            case "data":
            case "blob":
                return !mainFrame;
            default:
                if (gesture) askOutside(u.toString());
                return false;
        }
    }

    private void handleIntentLink(String link, boolean gesture) {
        try {
            Intent i = Intent.parseUri(link, Intent.URI_INTENT_SCHEME);
            String fallback = i.getStringExtra("browser_fallback_url");
            if (fallback != null && UrlPolicy.isWeb(Uri.parse(fallback))) {
                open(fallback);
                return;
            }
            if (gesture) askOutside(link);
        } catch (Exception e) {
            Log.w(TAG, "bad intent link", e);
        }
    }

    private void askOutside(String link) {
        new AlertDialog.Builder(ctx)
                .setTitle("ほかのアプリで開きますか？")
                .setMessage("このページが、ブラウザの外のアプリを開こうとしています。\n\n" + TextUtils.ellipsize(link, new android.text.TextPaint(), 2000, TextUtils.TruncateAt.END))
                .setNegativeButton("開かない", null)
                .setPositiveButton("開く", (d, w) -> {
                    try {
                        Intent i = link.startsWith("intent:") ? Intent.parseUri(link, Intent.URI_INTENT_SCHEME) : new Intent(Intent.ACTION_VIEW, Uri.parse(link));
                        // only an app that takes links from browsers, never a named component
                        i.addCategory(Intent.CATEGORY_BROWSABLE);
                        i.setComponent(null);
                        i.setSelector(null);
                        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        activity.startActivity(i);
                    } catch (Exception e) {
                        toast("開けるアプリがありません");
                    }
                })
                .show();
    }

    void openOutside(String url) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            i.addCategory(Intent.CATEGORY_BROWSABLE);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            activity.startActivity(Intent.createChooser(i, "ほかのブラウザで開く"));
        } catch (Exception e) {
            toast("開けるアプリがありません");
        }
    }

    /** The back key: closes what is on top, ends a stereo session, or goes back a page. */
    void back() {
        if (scanner.isOpen()) scanner.close();
        else if (customView != null) hideCustomView();
        else if (notice.getVisibility() == View.VISIBLE) {
            hideNotice();
            if (web.getUrl() == null && web.canGoBack()) web.goBack();
        } else if (owner.inSession()) bridge.stop();
        else if (web.canGoBack()) web.goBack();
        else activity.moveTaskToBack(true);
    }

    private void hideCustomView() {
        if (customView == null) return;
        fullscreen.removeView(customView);
        fullscreen.setVisibility(View.GONE);
        if (customCallback != null) customCallback.onCustomViewHidden();
        customView = null;
        customCallback = null;
    }

    // ---- the address bar --------------------------------------------------------------------

    private void showAddress() {
        // While a notice stands in for a page that was not opened, the bar names that page.
        String url = noticeUrl != null && notice.getVisibility() == View.VISIBLE ? noticeUrl
                : web != null ? web.getUrl() : null;
        boolean editing = address.hasFocus();
        pill.setBackgroundResource(editing ? R.drawable.mn1_pill_focused : R.drawable.mn1_pill);
        pillAction.setImageResource(editing ? R.drawable.mn1_ic_close : R.drawable.mn1_ic_qr);
        pillAction.setContentDescription(editing ? "消去" : "QR コードを読む");
        if (editing) {
            if (!UrlPolicy.isHome(url) && url != null && address.getText().toString().equals(UrlPolicy.displayHost(url))) {
                address.setText(url);
                address.selectAll();
            }
            security.setImageResource(R.drawable.mn1_ic_search);
            tint(security, R.color.mn1_text_dim);
            return;
        }
        if (url == null || UrlPolicy.isHome(url)) {
            address.setText("");
            security.setImageResource(R.drawable.mn1_ic_search);
            tint(security, R.color.mn1_text_dim);
            return;
        }
        Uri u = Uri.parse(url);
        address.setText(UrlPolicy.isApp(url) ? "MN1 Browser のページ" : UrlPolicy.displayHost(url));
        if (url.equals(noticeUrl) && notice.getVisibility() == View.VISIBLE) {
            security.setImageResource(R.drawable.mn1_ic_warning);   // blocked, or asking first
            tint(security, R.color.mn1_danger);
        } else if (UrlPolicy.isApp(url)) {
            security.setImageResource(R.drawable.mn1_ic_info);
            tint(security, R.color.mn1_text_dim);
        } else if (UrlPolicy.isHttp(u)) {
            security.setImageResource(R.drawable.mn1_ic_warning);
            tint(security, R.color.mn1_danger);
        } else {
            security.setImageResource(R.drawable.mn1_ic_lock);
            tint(security, R.color.mn1_text_dim);
        }
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) activity.getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(address.getWindowToken(), 0);
    }

    // ---- notices in place of the page -------------------------------------------------------

    private String noticeUrl;   // the page a notice stands for (null: the WebView's own page)

    private void notice(int icon, int color, String title, String body, String detail,
                        String first, Runnable firstAction, String second, Runnable secondAction) {
        ImageView i = notice.findViewById(R.id.mn1_notice_icon);
        i.setImageResource(icon);
        tint(i, color);
        ((TextView) notice.findViewById(R.id.mn1_notice_title)).setText(title);
        ((TextView) notice.findViewById(R.id.mn1_notice_body)).setText(body);
        TextView d = notice.findViewById(R.id.mn1_notice_detail);
        d.setText(detail == null ? "" : detail);
        d.setVisibility(detail == null ? View.GONE : View.VISIBLE);
        Button b1 = notice.findViewById(R.id.mn1_notice_first), b2 = notice.findViewById(R.id.mn1_notice_second);
        b1.setText(first);
        b1.setOnClickListener(v -> firstAction.run());
        b2.setVisibility(second == null ? View.GONE : View.VISIBLE);
        if (second != null) {
            b2.setText(second);
            b2.setOnClickListener(v -> secondAction.run());
        }
        progress.setVisibility(View.GONE);
        notice.scrollTo(0, 0);
        notice.setVisibility(View.VISIBLE);
        if (!address.hasFocus()) showAddress();
    }

    void hideNotice() {
        notice.setVisibility(View.GONE);
        noticeUrl = null;
        if (!address.hasFocus()) showAddress();
    }

    private final Runnable goBackOrHome = () -> {
        hideNotice();
        if (web.getUrl() == null || UrlPolicy.isHome(web.getUrl())) open(UrlPolicy.HOME);
    };

    private void showHttpWarning(String url) {
        final String host = Uri.parse(url).getHost();
        noticeUrl = url;
        notice(R.drawable.mn1_ic_warning, R.color.mn1_warn, "保護されていない通信です",
                host + " は暗号化されない http で通信します。入力した内容や見ているページが、途中で読まれたり書き換えられたりするおそれがあります。",
                url, "戻る", goBackOrHome, "このまま開く", () -> {
                    sites.allowHttp(host);
                    open(url);
                });
    }

    private void showTlsError(SslError error) {
        String why;
        switch (error.getPrimaryError()) {
            case SslError.SSL_EXPIRED: why = "証明書の有効期限が切れています。"; break;
            case SslError.SSL_NOTYETVALID: why = "証明書がまだ有効になっていません。"; break;
            case SslError.SSL_IDMISMATCH: why = "証明書がこのサイトのものではありません。"; break;
            case SslError.SSL_UNTRUSTED: why = "証明書の発行元を信頼できません。"; break;
            case SslError.SSL_DATE_INVALID: why = "証明書の日付が正しくありません（端末の時計も確認してください）。"; break;
            default: why = "証明書が正しくありません。"; break;
        }
        String host = Uri.parse(error.getUrl()).getHost();
        noticeUrl = error.getUrl();
        notice(R.drawable.mn1_ic_warning, R.color.mn1_danger, "この接続は安全ではありません",
                host + " との安全な接続を確かめられなかったため、開きませんでした。" + why
                        + "\n\n偽のサイトが情報を盗もうとしている可能性があります。このアプリでは、このページを開けません。",
                error.getUrl(), "戻る", goBackOrHome, null, null);
    }

    private void showUnsafe(String url, int threat) {
        String what;
        switch (threat) {
            case WebViewClientCompat.SAFE_BROWSING_THREAT_PHISHING:
                what = "パスワードやカードの番号などをだまし取ろうとする、偽のサイト（フィッシング詐欺）として報告されています。"; break;
            case WebViewClientCompat.SAFE_BROWSING_THREAT_MALWARE:
                what = "端末に害を与えるソフトウェアを入れようとするサイトとして報告されています。"; break;
            case WebViewClientCompat.SAFE_BROWSING_THREAT_UNWANTED_SOFTWARE:
                what = "望まないソフトウェアを入れさせようとするサイトとして報告されています。"; break;
            case WebViewClientCompat.SAFE_BROWSING_THREAT_BILLING:
                what = "気づかないうちに料金を請求するおそれのあるサイトとして報告されています。"; break;
            default:
                what = "危険なサイトとして報告されています。"; break;
        }
        noticeUrl = url;
        notice(R.drawable.mn1_ic_warning, R.color.mn1_danger, "危険なサイトをブロックしました",
                UrlPolicy.displayHost(url) + " は、" + what + "\n\n（Google セーフ ブラウジングによる判定）",
                url, "ホームに戻る", () -> open(UrlPolicy.HOME), null, null);
    }

    private void showLoadError(String url, int code, String description) {
        String title = "ページを開けませんでした", body;
        switch (code) {
            case WebViewClientCompat.ERROR_HOST_LOOKUP:
                title = "サイトが見つかりません";
                body = UrlPolicy.displayHost(url) + " が見つかりませんでした。アドレスの綴りと、インターネットへの接続を確かめてください。";
                break;
            case WebViewClientCompat.ERROR_TIMEOUT:
                body = "サイトの応答がありませんでした。時間をおいてもう一度お試しください。";
                break;
            case WebViewClientCompat.ERROR_CONNECT:
                body = "サイトに接続できませんでした。インターネットへの接続を確かめてください。";
                break;
            default:
                body = "ページを読み込めませんでした。";
                break;
        }
        notice(R.drawable.mn1_ic_info, R.color.mn1_text_dim, title, body, description,
                "再読み込み", () -> open(url), "ホーム", () -> open(UrlPolicy.HOME));
    }

    // ---- the menu ---------------------------------------------------------------------------

    private void showMenu(View anchor) {
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.mn1_card);
        card.setElevation(dp(8));
        card.setPadding(0, dp(4), 0, dp(8));
        final PopupWindow pop = new PopupWindow(card, dp(260), ViewGroup.LayoutParams.WRAP_CONTENT, true);
        pop.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        pop.setElevation(dp(8));

        String url = web.getUrl();
        boolean page = url != null && !UrlPolicy.isApp(url);
        boolean marked = bookmarks.contains(url);
        LinearLayout row = new LinearLayout(ctx);
        row.setGravity(Gravity.CENTER);
        row.addView(menuIcon(R.drawable.mn1_ic_back, "戻る", web.canGoBack(), () -> web.goBack(), pop));
        row.addView(menuIcon(R.drawable.mn1_ic_forward, "進む", web.canGoForward(), () -> web.goForward(), pop));
        ImageButton star = menuIcon(marked ? R.drawable.mn1_ic_star : R.drawable.mn1_ic_star_border,
                marked ? "ブックマークから外す" : "ブックマークに追加", page, () -> toggleBookmark(), pop);
        if (marked) tint(star, R.color.mn1_accent);
        row.addView(star);
        row.addView(menuIcon(R.drawable.mn1_ic_reload, "再読み込み", true, () -> {
            hideNotice();
            web.reload();
        }, pop));
        card.addView(row, new LinearLayout.LayoutParams(-1, dp(52)));
        card.addView(divider());
        card.addView(menuRow(R.drawable.mn1_ic_bookmark, "ブックマーク", true, this::showBookmarks, pop));
        card.addView(menuRow(R.drawable.mn1_ic_qr, "QR コードを読む", true, this::scanQr, pop));
        card.addView(menuRow(R.drawable.mn1_ic_share, "ページを共有", page, () -> share(url), pop));
        card.addView(menuRow(R.drawable.mn1_ic_open_in_new, "ほかのブラウザで開く", page, () -> openOutside(url), pop));
        card.addView(divider());
        card.addView(menuRow(R.drawable.mn1_ic_display, "ELF-MN1", true, this::showMn1Sheet, pop));
        card.addView(menuRow(R.drawable.mn1_ic_delete, "閲覧データを削除", true, this::askClearData, pop));
        card.addView(menuRow(R.drawable.mn1_ic_info, "このアプリについて", true, () -> open(UrlPolicy.APP_ORIGIN + "/web/about.html"), pop));
        pop.showAsDropDown(anchor, -dp(212), -dp(40));
    }

    private ImageButton menuIcon(int icon, String label, boolean enabled, Runnable action, PopupWindow pop) {
        ImageButton b = iconButton(icon, label, v -> {
            pop.dismiss();
            action.run();
        });
        b.setEnabled(enabled);
        b.setAlpha(enabled ? 1f : 0.35f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(48), 1f);
        b.setLayoutParams(lp);
        return b;
    }

    private View menuRow(int icon, String label, boolean enabled, Runnable action, PopupWindow pop) {
        LinearLayout r = row(icon, label, null);
        r.setEnabled(enabled);
        r.setAlpha(enabled ? 1f : 0.35f);
        r.setOnClickListener(v -> {
            pop.dismiss();
            action.run();
        });
        return r;
    }

    private LinearLayout row(int icon, String label, String sub) {
        LinearLayout r = new LinearLayout(ctx);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setBackgroundResource(R.drawable.mn1_row);
        r.setPadding(dp(16), 0, dp(16), 0);
        r.setMinimumHeight(dp(48));
        ImageView i = new ImageView(ctx);
        i.setImageResource(icon);
        tint(i, R.color.mn1_text_dim);
        r.addView(i, new LinearLayout.LayoutParams(dp(22), dp(22)));
        LinearLayout texts = new LinearLayout(ctx);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setPadding(dp(16), dp(8), 0, dp(8));
        texts.addView(text(label, 15, R.color.mn1_text, false));
        if (sub != null) {
            TextView s = text(sub, 12, R.color.mn1_text_dim, false);
            s.setSingleLine(true);
            s.setEllipsize(TextUtils.TruncateAt.END);
            texts.addView(s);
        }
        r.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));
        return r;
    }

    private View divider() {
        View d = new View(ctx);
        d.setBackgroundColor(ctx.getColor(R.color.mn1_divider));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(1));
        lp.setMargins(0, dp(4), 0, dp(4));
        d.setLayoutParams(lp);
        return d;
    }

    private void toggleBookmark() {
        String url = web.getUrl();
        if (url == null || UrlPolicy.isApp(url)) return;
        if (bookmarks.contains(url)) {
            bookmarks.remove(url);
            toast("ブックマークから外しました");
        } else {
            bookmarks.add(web.getTitle(), url);
            toast("ブックマークに追加しました");
        }
    }

    private void share(String url) {
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("text/plain");
        i.putExtra(Intent.EXTRA_TEXT, url);
        i.putExtra(Intent.EXTRA_SUBJECT, web.getTitle());
        Intent c = Intent.createChooser(i, "ページを共有");
        c.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        activity.startActivity(c);
    }

    private void askClearData() {
        new AlertDialog.Builder(ctx)
                .setTitle("閲覧データを削除しますか？")
                .setMessage("Cookie、サイトのデータ、キャッシュ、履歴、立体表示を許可したサイトの一覧を削除します。ブックマークは残ります。")
                .setNegativeButton("キャンセル", null)
                .setPositiveButton("削除", (d, w) -> {
                    CookieManager.getInstance().removeAllCookies(null);
                    CookieManager.getInstance().flush();
                    WebStorage.getInstance().deleteAllData();
                    web.clearCache(true);
                    web.clearHistory();
                    web.clearFormData();
                    sites.clear();
                    toast("閲覧データを削除しました");
                })
                .show();
    }

    // ---- bottom sheets ----------------------------------------------------------------------

    /** A sheet that rises from the bottom, with a title and the given content. */
    private Dialog sheet(String title, View content) {
        Dialog d = new Dialog(ctx, R.style.Mn1Sheet);
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundResource(R.drawable.mn1_sheet);
        box.setPadding(0, dp(10), 0, dp(20));
        View handle = new View(ctx);
        handle.setBackgroundResource(R.drawable.mn1_handle);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(dp(32), dp(4));
        hp.gravity = Gravity.CENTER_HORIZONTAL;
        hp.bottomMargin = dp(12);
        box.addView(handle, hp);
        if (title != null) {
            TextView t = text(title, 18, R.color.mn1_text, true);
            t.setPadding(dp(24), 0, dp(24), dp(8));
            box.addView(t);
        }
        box.addView(content);
        d.setContentView(box);
        d.setCanceledOnTouchOutside(true);
        Window w = d.getWindow();
        w.setGravity(Gravity.BOTTOM);
        w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        return d;
    }

    private void showBookmarks() {
        final LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);
        ScrollView scroll = new ScrollView(ctx);
        scroll.addView(list);
        final Dialog d = sheet("ブックマーク", scroll);
        fillBookmarks(list, d);
        int max = (int) (activity.getResources().getDisplayMetrics().heightPixels * 0.6f);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
        scroll.getViewTreeObserver().addOnGlobalLayoutListener(() -> {
            if (scroll.getHeight() > max) {
                scroll.getLayoutParams().height = max;
                scroll.requestLayout();
            }
        });
        d.show();
    }

    private void fillBookmarks(LinearLayout list, Dialog d) {
        list.removeAllViews();
        List<Bookmarks.Item> items = bookmarks.list();
        if (items.isEmpty()) {
            TextView t = text("ブックマークはまだありません。ページを開いて、メニューの ☆ で追加できます。", 14, R.color.mn1_text_dim, false);
            t.setPadding(dp(24), dp(12), dp(24), dp(12));
            list.addView(t);
            return;
        }
        for (Bookmarks.Item it : items) {
            LinearLayout r = new LinearLayout(ctx);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setBackgroundResource(R.drawable.mn1_row);
            r.setPadding(dp(20), dp(6), dp(8), dp(6));
            TextView badge = text(firstLetter(it), 15, R.color.mn1_text, true);
            badge.setGravity(Gravity.CENTER);
            badge.setBackgroundResource(R.drawable.mn1_badge);
            r.addView(badge, new LinearLayout.LayoutParams(dp(36), dp(36)));
            LinearLayout texts = new LinearLayout(ctx);
            texts.setOrientation(LinearLayout.VERTICAL);
            texts.setPadding(dp(14), 0, dp(8), 0);
            TextView title = text(it.title, 15, R.color.mn1_text, false);
            title.setSingleLine(true);
            title.setEllipsize(TextUtils.TruncateAt.END);
            texts.addView(title);
            TextView host = text(UrlPolicy.isApp(it.url) ? "MN1 Browser（端末内）" : UrlPolicy.displayHost(it.url), 12, R.color.mn1_text_dim, false);
            host.setSingleLine(true);
            texts.addView(host);
            r.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));
            ImageButton del = iconButton(R.drawable.mn1_ic_delete, "削除", v -> {
                bookmarks.remove(it.url);
                fillBookmarks(list, d);
            });
            tint(del, R.color.mn1_text_dim);
            r.addView(del, new LinearLayout.LayoutParams(dp(44), dp(44)));
            r.setOnClickListener(v -> {
                d.dismiss();
                open(it.url);
            });
            list.addView(r);
        }
    }

    private static String firstLetter(Bookmarks.Item it) {
        String s = it.title == null || it.title.isEmpty() ? UrlPolicy.displayHost(it.url) : it.title;
        return s.isEmpty() ? "?" : s.substring(0, s.offsetByCodePoints(0, 1)).toUpperCase(java.util.Locale.ROOT);
    }

    private void showSecuritySheet() {
        String url = web.getUrl();
        if (noticeUrl != null && notice.getVisibility() == View.VISIBLE) return;   // the notice says it all
        if (url == null || UrlPolicy.isHome(url) || address.hasFocus()) {
            address.requestFocus();
            return;
        }
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(24), 0, dp(24), 0);
        Uri u = Uri.parse(url);
        String title;
        if (UrlPolicy.isApp(url)) {
            title = "MN1 Browser のページ";
            box.addView(text("このアプリに入っているページです。インターネットからは読み込んでいません。", 14, R.color.mn1_text_dim, false));
        } else if (UrlPolicy.isHttp(u)) {
            title = "保護されていない通信";
            box.addView(text(UrlPolicy.displayHost(url) + " との通信は暗号化されていません。パスワードやカードの番号などは入力しないでください。", 14, R.color.mn1_danger, false));
        } else {
            title = "接続は保護されています";
            box.addView(text(UrlPolicy.displayHost(url) + " とは暗号化された接続（https）で通信しています。", 14, R.color.mn1_text_dim, false));
            SslCertificate c = web.getCertificate();
            if (c != null) {
                DateFormat f = DateFormat.getDateInstance(DateFormat.MEDIUM);
                String to = c.getIssuedTo() != null ? c.getIssuedTo().getCName() : "";
                String by = c.getIssuedBy() != null ? (c.getIssuedBy().getOName() + " " + c.getIssuedBy().getCName()).trim() : "";
                String until = c.getValidNotAfterDate() != null ? f.format(c.getValidNotAfterDate()) : "";
                TextView t = text("証明書の発行先：" + to + "\n発行元：" + by + "\n有効期限：" + until, 13, R.color.mn1_text_dim, false);
                t.setPadding(0, dp(12), 0, 0);
                box.addView(t);
            }
        }
        if (UrlPolicy.isPunycode(url)) {
            TextView t = text("このアドレスは国際化ドメイン名（xn-- で始まる部分）を含みます。見た目の似た偽のサイトでないか、確かめてください。", 13, R.color.mn1_warn, false);
            t.setPadding(0, dp(12), 0, 0);
            box.addView(t);
        }
        TextView full = text(url, 12, R.color.mn1_text_dim, false);
        full.setTextIsSelectable(true);
        full.setPadding(0, dp(12), 0, 0);
        box.addView(full);
        sheet(title, box).show();
    }

    // ---- the QR reader ----------------------------------------------------------------------

    @Override
    public void scanQr() {
        address.clearFocus();
        hideKeyboard();
        scanner.open(this::showQrResult);
    }

    private void showQrResult(String text) {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(24), 0, dp(24), 0);
        LinearLayout buttons = new LinearLayout(ctx);
        buttons.setGravity(Gravity.END);
        buttons.setPadding(0, dp(20), 0, 0);
        final Dialog[] d = new Dialog[1];
        String url = text.trim();
        Uri u = Uri.parse(url);
        if (UrlPolicy.isWeb(u) && u.getHost() != null) {
            // The host large and the whole address below: a QR code can hide where it leads.
            SpannableStringBuilder s = new SpannableStringBuilder(UrlPolicy.displayHost(url));
            s.setSpan(new StyleSpan(Typeface.BOLD), 0, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            TextView host = text("", 20, R.color.mn1_text, false);
            host.setText(s);
            box.addView(host);
            TextView full = text(url, 13, R.color.mn1_text_dim, false);
            full.setPadding(0, dp(6), 0, 0);
            box.addView(full);
            if (UrlPolicy.isHttp(u)) box.addView(warn("暗号化されない http のアドレスです。"));
            if (UrlPolicy.isPunycode(url)) box.addView(warn("国際化ドメイン名を含みます。見た目の似た偽のサイトに注意してください。"));
            buttons.addView(tonalButton("キャンセル", v -> d[0].dismiss()));
            Button go = filledButton("開く", v -> {
                d[0].dismiss();
                open(url);
            });
            ((LinearLayout.LayoutParams) go.getLayoutParams()).leftMargin = dp(12);
            buttons.addView(go);
            box.addView(buttons);
            d[0] = sheet("QR コードのアドレス", box);
        } else {
            TextView t = text(text, 15, R.color.mn1_text, false);
            t.setTextIsSelectable(true);
            box.addView(t);
            buttons.addView(tonalButton("コピー", v -> {
                ClipboardManager cm = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("QR", text));
                d[0].dismiss();
                toast("コピーしました");
            }));
            Button search = filledButton("検索", v -> {
                d[0].dismiss();
                open(UrlPolicy.SEARCH + Uri.encode(text));
            });
            ((LinearLayout.LayoutParams) search.getLayoutParams()).leftMargin = dp(12);
            buttons.addView(search);
            box.addView(buttons);
            d[0] = sheet("QR コードのテキスト", box);
        }
        d[0].show();
    }

    private TextView warn(String s) {
        TextView t = text("⚠ " + s, 13, R.color.mn1_warn, false);
        t.setPadding(0, dp(8), 0, 0);
        return t;
    }

    // ---- the ELF-MN1 ------------------------------------------------------------------------

    /** From Unity, about once a second: 0 not connected, 1 connecting, 2 connected. */
    void setMn1(int state, String title, String note, String button, String stats) {
        mn1State = state;
        mn1Title = title;
        mn1Note = note;
        mn1Button = button;
        mn1Stats = stats;
        int color = owner.inSession() ? R.color.mn1_accent : state == 2 ? R.color.mn1_ok : state == 1 ? R.color.mn1_warn : R.color.mn1_text_dim;
        dot.setBackgroundTintList(ColorStateList.valueOf(ctx.getColor(color)));
        dot.setVisibility(state == 0 && !owner.inSession() ? View.INVISIBLE : View.VISIBLE);
        if (mn1Sheet != null && mn1Sheet.isShowing()) fillMn1Sheet();
    }

    private void showMn1Sheet() {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(24), 0, dp(24), 0);
        mn1SheetTitle = text("", 16, R.color.mn1_text, true);
        box.addView(mn1SheetTitle);
        mn1SheetNote = text("", 14, R.color.mn1_text_dim, false);
        mn1SheetNote.setPadding(0, dp(6), 0, 0);
        box.addView(mn1SheetNote);
        TextView about = text("ELF-MN1 には、いま開いているページがそのまま映ります。ELF-MN1 向けに作られたサイトでは、ページの中の「立体表示」ボタンで立体になります。", 13, R.color.mn1_text_dim, false);
        about.setPadding(0, dp(12), 0, 0);
        box.addView(about);
        mn1SheetStats = text("", 12, R.color.mn1_text_dim, false);
        mn1SheetStats.setTypeface(Typeface.MONOSPACE);
        mn1SheetStats.setPadding(0, dp(12), 0, 0);
        box.addView(mn1SheetStats);
        LinearLayout buttons = new LinearLayout(ctx);
        buttons.setGravity(Gravity.END);
        buttons.setPadding(0, dp(20), 0, 0);
        mn1SheetConnect = filledButton("", v -> owner.connect());
        buttons.addView(mn1SheetConnect);
        box.addView(buttons);
        mn1Sheet = sheet("ELF-MN1", box);
        fillMn1Sheet();
        mn1Sheet.show();
    }

    private void fillMn1Sheet() {
        boolean xr = owner.inSession();
        mn1SheetTitle.setText(xr ? "立体表示中" : mn1Title);
        mn1SheetTitle.setTextColor(ctx.getColor(xr ? R.color.mn1_accent : mn1State == 2 ? R.color.mn1_ok : R.color.mn1_text));
        mn1SheetNote.setText(mn1Note);
        mn1SheetNote.setVisibility(mn1Note.isEmpty() ? View.GONE : View.VISIBLE);
        mn1SheetStats.setText(mn1Stats);
        mn1SheetStats.setVisibility(mn1Stats.isEmpty() ? View.GONE : View.VISIBLE);
        if (xr) {
            mn1SheetConnect.setText("立体表示を終わる");
            mn1SheetConnect.setOnClickListener(v -> {
                bridge.stop();
                mn1Sheet.dismiss();
            });
            mn1SheetConnect.setVisibility(View.VISIBLE);
        } else {
            mn1SheetConnect.setText(mn1Button);
            mn1SheetConnect.setOnClickListener(v -> owner.connect());
            mn1SheetConnect.setVisibility(mn1State == 2 ? View.GONE : View.VISIBLE);
            mn1SheetConnect.setEnabled(mn1State != 1);
        }
    }

    /** A site asks for a stereo session: the user decides (the app's own pages need not ask). */
    @Override
    public void askStereo(String origin, Runnable allow, Runnable deny) {
        if (sites.stereoAllowed(origin)) {
            allow.run();
            return;
        }
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(24), 0, dp(24), 0);
        TextView host = text(UrlPolicy.displayHost(origin), 18, R.color.mn1_text, true);
        box.addView(host);
        TextView body = text("このサイトが ELF-MN1 で立体表示しようとしています。立体表示のあいだ、あなたの目の位置（ELF-MN1 のカメラで測った顔の位置）が、このサイトに送られます。信頼できるサイトでだけ許可してください。", 14, R.color.mn1_text_dim, false);
        body.setPadding(0, dp(8), 0, 0);
        box.addView(body);
        final CheckBox remember = new CheckBox(ctx);
        remember.setText("このサイトでは次回から確認しない");
        remember.setTextColor(ctx.getColor(R.color.mn1_text_dim));
        remember.setButtonTintList(ColorStateList.valueOf(ctx.getColor(R.color.mn1_accent)));
        remember.setPadding(dp(4), dp(12), 0, 0);
        box.addView(remember);
        LinearLayout buttons = new LinearLayout(ctx);
        buttons.setGravity(Gravity.END);
        buttons.setPadding(0, dp(16), 0, 0);
        final boolean[] answered = {false};
        final Dialog[] d = new Dialog[1];
        buttons.addView(tonalButton("許可しない", v -> {
            answered[0] = true;
            d[0].dismiss();
            deny.run();
        }));
        Button ok = filledButton("許可する", v -> {
            answered[0] = true;
            sites.allowStereo(origin, remember.isChecked());
            d[0].dismiss();
            allow.run();
        });
        ((LinearLayout.LayoutParams) ok.getLayoutParams()).leftMargin = dp(12);
        buttons.addView(ok);
        box.addView(buttons);
        d[0] = sheet("立体表示の許可", box);
        d[0].setOnDismissListener(x -> {
            if (!answered[0]) deny.run();
        });
        d[0].show();
    }

    @Override
    public void sessionBegin(float x, float y, float w, float h) {
        owner.sessionBegin(x, y, w, h);
        setMn1(mn1State, mn1Title, mn1Note, mn1Button, mn1Stats);
    }

    @Override
    public void sessionEnd() {
        owner.sessionEnd();
        setMn1(mn1State, mn1Title, mn1Note, mn1Button, mn1Stats);
    }

    @Override
    public String bookmarksJson() {
        return bookmarks.json();
    }

    // ---- small view helpers -----------------------------------------------------------------

    int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, activity.getResources().getDisplayMetrics()));
    }

    void toast(String s) {
        Toast.makeText(activity, s, Toast.LENGTH_SHORT).show();
    }

    private void tint(ImageView v, int color) {
        v.setImageTintList(ColorStateList.valueOf(ctx.getColor(color)));
    }

    ImageButton iconButton(int icon, String label, View.OnClickListener click) {
        ImageButton b = new ImageButton(ctx);
        b.setImageResource(icon);
        b.setContentDescription(label);
        b.setBackgroundResource(R.drawable.mn1_round_button);
        b.setScaleType(ImageView.ScaleType.FIT_CENTER);
        b.setPadding(dp(11), dp(11), dp(11), dp(11));
        tint(b, R.color.mn1_text);
        b.setOnClickListener(click);
        b.setTooltipText(label);
        return b;
    }

    Button filledButton(String label, View.OnClickListener click) {
        Button b = new Button(new ContextThemeWrapper(ctx, R.style.Mn1FilledButton), null, 0);
        styleButton(b, label, R.drawable.mn1_button_filled, R.color.mn1_on_accent, click);
        return b;
    }

    Button tonalButton(String label, View.OnClickListener click) {
        Button b = new Button(new ContextThemeWrapper(ctx, R.style.Mn1TonalButton), null, 0);
        styleButton(b, label, R.drawable.mn1_button_tonal, R.color.mn1_text, click);
        return b;
    }

    private void styleButton(Button b, String label, int bg, int color, View.OnClickListener click) {
        b.setText(label);
        b.setAllCaps(false);
        b.setBackgroundResource(bg);
        b.setTextColor(ctx.getColor(color));
        b.setTextSize(14);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setPadding(dp(22), 0, dp(22), 0);
        b.setGravity(Gravity.CENTER);   // (made with no default style, so a TextView's top-start)
        b.setIncludeFontPadding(false);
        b.setMinWidth(dp(64));
        b.setMinimumWidth(dp(64));
        b.setStateListAnimator(null);
        b.setOnClickListener(click);
        b.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(40)));
    }

    private TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(ctx);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(ctx.getColor(color));
        t.setLineSpacing(0, 1.25f);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }
}
