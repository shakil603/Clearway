package app.clearway.shield.browser;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;
import android.net.http.SslError;
import android.os.SystemClock;
import android.view.View;
import android.webkit.ClientCertRequest;
import android.webkit.CookieManager;
import android.webkit.GeolocationPermissions;
import android.webkit.HttpAuthHandler;
import android.webkit.PermissionRequest;
import android.webkit.SslErrorHandler;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import androidx.webkit.WebViewAssetLoader;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.security.SecureRandom;
import java.util.HashMap;
import java.util.Map;

import app.clearway.shield.Injection;
import app.clearway.shield.ShieldBridge;
import app.clearway.shield.core.DownloadPolicy;
import app.clearway.shield.core.FilterEngine;
import app.clearway.shield.core.NavigationPolicy;
import app.clearway.shield.core.RequestTypes;
import app.clearway.shield.core.Urls;
import app.clearway.shield.core.WindowPolicy;
import app.clearway.shield.data.Prefs;

/** One browsing tab: WebView + filtering + chrome callbacks. */
public final class BrowserTab {
    public interface Host {
        void onTabChanged(BrowserTab tab);
        void onProgress(BrowserTab tab, int progress);
        void onIcon(BrowserTab tab, Bitmap icon);
        void onLog(String kind, String detail);
        void toast(String message);
        void openUrlInNewTab(String url, boolean background);
        void askDownload(String url, String userAgent, String mime, String suggestedName);
        /** In-page blob:/data: downloads get the same per-file confirmation as HTTP downloads. */
        default void askBlobDownload(android.webkit.WebView web, String url, String mime,
                                     String suggestedName) {
            BlobDownload.start(web, url, mime, name -> toast("Saved " + name), err -> toast(err));
        }
        void askPermission(BrowserTab tab, String kind, Runnable grant, Runnable deny);
        void askFileChooser(ValueCallback<Uri[]> callback, WebChromeClient.FileChooserParams params);
        void showCustomView(View view, WebChromeClient.CustomViewCallback callback);
        void hideCustomView();
        void askOpenExternal(String url);
        void askClientCertificate(ClientCertRequest request);
        void askHttpAuth(HttpAuthHandler handler, String host, String realm);
        void openInChrome(String url);

        /**
         * A new window (target=_blank, window.open) must be a real tab, like Chrome. The host
         * creates one in the background and hands back its WebView so the opener can drive it;
         * returning null means "no tab available" and the caller falls back.
         */
        default android.webkit.WebView createTabForWindow() { return null; }
        /** window.close() from the page: close that tab instead of leaving a dead window around. */
        default void closeWindowFor(android.webkit.WebView window) { }
        /** Bring a background window tab to the front (Chrome focuses a popup when it starts loading). */
        default void focusWindowFor(android.webkit.WebView window) { }
    }

    public final int id;
    public final boolean incognito;
    public final WebView web;
    public String title = "";
    /** False when the last main-frame load was an automatic redirect (ad landing page). */
    public boolean lastNavUser = true;
    public String url = "";
    public Bitmap icon;
    public Bitmap thumbnail;
    public int progress;
    public boolean desktop;
    public String group = "";
    /** True for a tab that exists because a page opened a window. */
    public boolean fromWindow;
    private boolean windowFocused;

    private final Context ctx;
    private final Prefs prefs;
    private final FilterEngine engine;
    private final Host host;
    private final WebViewAssetLoader assetLoader;
    private final String bridgeName;
    private final Map<String, Redirect> redirects = new HashMap<>();
    private String injection;
    private boolean earlyInjection;
    private long userNavigationUntil;
    private int redirectHops;
    private String currentPage = "";
    private boolean errorState;

    private static final long USER_NAV_WINDOW_MS = 15000L;
    private static final int MAX_HOPS = 12;
    private static final String DESKTOP_UA =
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";

    private static final class Redirect {
        final String file, mime;
        Redirect(String f, String m) { file = f; mime = m; }
    }

    public BrowserTab(Context ctx, int id, boolean incognito, Prefs prefs, FilterEngine engine, Host host) {
        this.ctx = ctx; this.id = id; this.incognito = incognito;
        this.prefs = prefs; this.engine = engine; this.host = host;
        this.web = new WebView(ctx);
        this.assetLoader = new WebViewAssetLoader.Builder()
                .addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(ctx)).build();
        this.bridgeName = randomBridgeName();
        this.desktop = prefs.desktopMode();
        configure();
        loadRedirectIndex();
    }

    /**
     * A tab created because a page opened a window comes forward only when it starts loading a
     * real page. Popups that only write markup into themselves (window.open("about:blank") +
     * document.write, used by several sign-in flows) must not yank the user away from the page
     * they were on - Chrome keeps those in the background too.
     */
    public static boolean shouldFocusWindowTab(boolean fromWindow, boolean alreadyFocused, String startedUrl) {
        return fromWindow && !alreadyFocused && startedUrl != null
                && !startedUrl.isEmpty() && !"about:blank".equals(startedUrl)
                && !startedUrl.startsWith("data:,");
    }

    public boolean isHome() { return url == null || url.isEmpty() || "about:blank".equals(url); }

    public boolean shieldOn() {
        String h = Urls.host(currentPage);
        return prefs.shieldingEnabled() && !prefs.isAllowlisted(h) && !prefs.isCompatibility(h);
    }

    /** Chrome-style mobile UA without the WebView "wv" token, for compatibility mode. */
    public static String chromeMobileUa(Context ctx) {
        String ua = WebSettings.getDefaultUserAgent(ctx);
        if (ua == null) return DESKTOP_UA;
        return ua.replace("; wv", "").replaceAll("Version/\\d+(\\.\\d+)*\\s*", "");
    }

    private void applySiteSettings(String target) {
        String h = Urls.host(target);
        boolean compat = prefs.isCompatibility(h);
        WebSettings s = web.getSettings();
        // The Chrome-like UA is the default now, so per-site compatibility mode no longer has to
        // swap it; it still forces JS and third-party cookies on for sites that need both.
        String wantUa = desktop ? DESKTOP_UA : chromeMobileUa(ctx);
        if (wantUa != null && !wantUa.equals(s.getUserAgentString())) s.setUserAgentString(wantUa);
        boolean wantJs = prefs.javascriptEnabled() || compat;
        if (s.getJavaScriptEnabled() != wantJs) s.setJavaScriptEnabled(wantJs);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, prefs.thirdPartyCookies() || compat);
    }

    public String host() { return Urls.host(url); }

    public boolean secure() { return url != null && url.startsWith("https://") && !errorState; }

    @SuppressLint("SetJavaScriptEnabled")
    private void configure() {
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(prefs.javascriptEnabled());
        s.setDomStorageEnabled(!incognito);
        s.setDatabaseEnabled(!incognito);
        // Uploads pick content:// URIs via the system dialog; the WebView must be able
        // to read them or <input type=file> silently fails. Absolute file paths stay off.
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(true);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        s.setSupportMultipleWindows(true);
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        s.setMediaPlaybackRequiresUserGesture(true);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setSupportZoom(true);
        s.setTextZoom(prefs.textScale());
        // Was false, which made every navigator.geolocation() call fail outright and left the
        // prompt below as dead code. Chrome asks the user; the prompt path already requests the
        // runtime permission, so enabling this is what makes "allow this site to see your
        // location" actually appear.
        s.setGeolocationEnabled(true);
        s.setSafeBrowsingEnabled(true);
        // Android's WebView UA carries a "; wv" marker and a "Version/4.0" token. Sites use it
        // to serve a crippled variant or refuse service outright ("open in Chrome"), and Cloudflare
        // treats it as a bot signal - the single biggest reason this browser did not behave like
        // Chrome on real sites. Other WebView-based browsers (Brave, Firefox Klar) strip it too.
        s.setUserAgentString(desktop ? DESKTOP_UA : chromeMobileUa(ctx));
        web.setBackgroundColor(0xFFFFFFFF);
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, prefs.thirdPartyCookies());
        web.addJavascriptInterface(new ShieldBridge(engine, prefs, host::onLog), bridgeName);
        earlyInjection = WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT);
        try { injection = Injection.build(ctx, bridgeName); } catch (Exception e) { injection = null; }
        if (injection != null && earlyInjection) {
            WebViewCompat.addDocumentStartJavaScript(web, injection, java.util.Collections.singleton("*"));
        }
        web.setDownloadListener((url, ua, disposition, mime, length) -> {
            String name = android.webkit.URLUtil.guessFileName(url, disposition, mime);
            if (!DownloadPolicy.isSupported(url)) {
                if (url != null && (url.startsWith("blob:") || url.startsWith("data:"))) {
                    host.askBlobDownload(web, url, mime, name);
                } else {
                    host.toast("This download type is not supported");
                }
                return;
            }
            host.askDownload(url, ua, mime, name);
        });
        web.setWebViewClient(new Client());
        web.setWebChromeClient(new Chrome());
    }

    public void applySettings() {
        WebSettings s = web.getSettings();
        s.setTextZoom(prefs.textScale());
        applySiteSettings(url == null || url.isEmpty() ? currentPage : url);
    }

    public void setDesktop(boolean on) {
        desktop = on;
        applySiteSettings(url == null || url.isEmpty() ? currentPage : url);
        web.reload();
    }

    public void load(String input) {
        String u = input == null ? "" : input.trim();
        if (u.isEmpty()) return;
        if (!u.contains("://") && !u.startsWith("about:")) {
            boolean looksUrl = !u.contains(" ") && u.contains(".") || u.startsWith("localhost");
            u = looksUrl ? (prefs.httpsOnly() ? "https://" : "http://") + u : prefs.searchUrl(u);
        }
        if (prefs.httpsOnly() && u.startsWith("http://")) u = "https://" + u.substring(7);
        if (prefs.isChromeSite(Urls.host(u))) { host.openInChrome(u); return; }
        applySiteSettings(u);
        long now = SystemClock.elapsedRealtime();
        userNavigationUntil = now + USER_NAV_WINDOW_MS;
        redirectHops = 0;
        lastNavUser = true;
        errorState = false;
        // Show the destination straight away instead of waiting for onPageStarted.
        url = u;
        if (title == null || title.isEmpty()) title = Urls.host(u);
        host.onTabChanged(this);
        web.loadUrl(u, extraHeaders());
    }

    private Map<String, String> extraHeaders() {
        Map<String, String> h = new HashMap<>();
        if (prefs.doNotTrack()) h.put("DNT", "1");
        return h;
    }

    public void captureThumbnail() {
        try {
            if (web.getWidth() == 0 || web.getHeight() == 0 || isHome()) return;
            int w = Math.min(480, web.getWidth());
            int h = (int) ((float) web.getHeight() / web.getWidth() * w);
            Bitmap b = Bitmap.createBitmap(w, Math.max(1, h), Bitmap.Config.ARGB_8888);
            android.graphics.Canvas c = new android.graphics.Canvas(b);
            c.scale((float) w / web.getWidth(), (float) w / web.getWidth());
            web.draw(c);
            thumbnail = b;
        } catch (Throwable ignored) {}
    }

    public void destroy() {
        try {
            web.removeJavascriptInterface(bridgeName);
            web.stopLoading();
            web.setWebChromeClient(null);
            web.setWebViewClient(new WebViewClient());
            web.destroy();
        } catch (Exception ignored) {}
        if (thumbnail != null) { thumbnail.recycle(); thumbnail = null; }
    }

    // ------------------------------------------------------------------ clients
    private final class Client extends WebViewClient {
        @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
            String u = req.getUrl().toString();
            if (!Urls.isWeb(u)) {
                if (Urls.isInApp(u)) return false;          // blob:/about: previews stay in-page
                if (u.startsWith("data:")) {                // never bounce these to another app
                    host.onLog("data-navigation", u);
                    return true;
                }
                if (req.hasGesture()) host.askOpenExternal(u);
                else host.onLog("blocked-scheme", u);
                return true;
            }
            if (req.isForMainFrame()) {
                if (prefs.isChromeSite(Urls.host(u))) { host.openInChrome(u); return true; }
                applySiteSettings(u);
                long now = SystemClock.elapsedRealtime();
                if (req.hasGesture()) { userNavigationUntil = now + USER_NAV_WINDOW_MS; redirectHops = 0; lastNavUser = true; }
                else if (now > userNavigationUntil) lastNavUser = false;
                if (req.isRedirect() && now <= userNavigationUntil && redirectHops < MAX_HOPS) redirectHops++;
                String h = Urls.host(u);
                if (prefs.shieldingEnabled() && !prefs.isAllowlisted(h) && !prefs.isCompatibility(h)) {
                    FilterEngine.Decision d = engine.match(u, currentPage, RequestTypes.DOCUMENT, false);
                    if (d.blocked) { host.onLog("blocked-document", u); host.toast("Blocked by filter"); return true; }
                }
                if (NavigationPolicy.blockAutomaticRedirect(prefs.redirectGuard(), req.isRedirect(),
                        req.hasGesture(), Urls.sameSite(currentPage, u, engine.psl()), now,
                        userNavigationUntil, redirectHops, currentPage)) {
                    host.onLog("blocked-redirect", u);
                    host.toast("Blocked automatic cross-site redirect");
                    return true;
                }
            }
            return false;
        }

        @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest req) {
            Uri u = req.getUrl();
            if ("appassets.androidplatform.net".equals(u.getHost())) return assetLoader.shouldInterceptRequest(u);
            String url = u.toString();
            if (!Urls.isWeb(url)) return null;
            String h = Urls.host(url);
            if (!prefs.shieldingEnabled() || prefs.isAllowlisted(h)
                    || prefs.isCompatibility(Urls.host(currentPage)) || prefs.isCompatibility(h)) return null;
            String accept = req.getRequestHeaders() == null ? null : req.getRequestHeaders().get("Accept");
            int type = RequestTypes.infer(url, req.isForMainFrame(), accept);
            FilterEngine.Decision d = engine.match(url, currentPage, type, false);
            if (d.blocked) { host.onLog("blocked", h); return empty(d.rule); }
            if (d.redirect != null) return redirectResponse(d.redirect);
            return null;
        }

        @Override public void onPageStarted(WebView view, String u, Bitmap favicon) {
            currentPage = u == null ? "" : u;
            url = currentPage;
            errorState = false;
            // A tab opened by a page (window.open / target=_blank) comes forward when it starts
            // loading, not when it is created - so document.write-only popups never steal focus.
            if (shouldFocusWindowTab(fromWindow, windowFocused, view.getUrl())) {
                windowFocused = true;
                host.focusWindowFor(web);
            }
            if (!earlyInjection && injection != null) view.evaluateJavascript(injection, null);
            host.onTabChanged(BrowserTab.this);
        }

        @Override public void onPageFinished(WebView view, String u) {
            url = view.getUrl() == null ? u : view.getUrl();
            String t = view.getTitle();
            if (t != null && !t.isEmpty()) title = t;
            host.onTabChanged(BrowserTab.this);
        }

        // 1.1.0 behaviour: record the failure but NEVER replace or cover the page.
        // Many sites return an error status alongside a JS challenge/redirect that
        // resolves itself; an overlay made those sites permanently unusable.
        @Override public void onReceivedError(WebView view, WebResourceRequest req, WebResourceError err) {
            if (req != null && req.isForMainFrame()) errorState = true;
        }

        @Override public void onReceivedSslError(WebView view, SslErrorHandler handler, SslError error) {
            errorState = true;
            handler.cancel();
            host.toast("Blocked an insecure connection");
        }

        @Override public void onReceivedClientCertRequest(WebView view, ClientCertRequest request) {
            host.askClientCertificate(request);
        }

        @Override public void onReceivedHttpAuthRequest(WebView view, HttpAuthHandler handler, String authHost, String realm) {
            host.askHttpAuth(handler, authHost, realm);
        }

        @Override public void doUpdateVisitedHistory(WebView view, String u, boolean isReload) {
            if (u != null) { url = u; host.onTabChanged(BrowserTab.this); }
        }
    }

    private final class Chrome extends WebChromeClient {
        @Override public void onProgressChanged(WebView view, int p) {
            progress = p;
            host.onProgress(BrowserTab.this, p);
        }

        @Override public void onReceivedTitle(WebView view, String t) {
            if (t != null && !t.isEmpty()) { title = t; host.onTabChanged(BrowserTab.this); }
        }

        @Override public void onReceivedIcon(WebView view, Bitmap b) {
            icon = b;
            host.onIcon(BrowserTab.this, b);
        }

        @Override public boolean onCreateWindow(WebView view, boolean isDialog, boolean isUserGesture,
                                                android.os.Message resultMsg) {
            String pageHost = Urls.host(currentPage);
            boolean protectedSite = prefs.shieldingEnabled() && !prefs.isAllowlisted(pageHost) && !prefs.isCompatibility(pageHost);
            if (prefs.strictPopups() && WindowPolicy.blockAutomaticPopup(protectedSite, isUserGesture)) {
                host.onLog("blocked-popup", currentPage);
                host.toast("Automatic popup blocked");
                return false;
            }
            WebView child = host.createTabForWindow();
            if (child != null) {
                if (resultMsg != null && resultMsg.obj instanceof WebView.WebViewTransport) {
                    try {
                        ((WebView.WebViewTransport) resultMsg.obj).setWebView(child);
                        resultMsg.sendToTarget();
                        host.onLog("new-window", currentPage);
                        return true;
                    } catch (Exception e) {
                        // The transport refuses a WebView it does not own; never leave the tab.
                        host.closeWindowFor(child);
                        return false;
                    }
                }
                host.closeWindowFor(child);   // nothing to attach the transport to: no dead tab
                return false;
            }
            // Host without tabs (unit tests): previous best-effort path.
            WebView tmp = new WebView(ctx);
            tmp.setWebViewClient(new WebViewClient() {
                @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                    String target = r.getUrl().toString();
                    host.openUrlInNewTab(target, false);
                    v.post(() -> { try { v.destroy(); } catch (Exception ignored) {} });
                    return true;
                }
            });
            if (resultMsg != null && resultMsg.obj instanceof WebView.WebViewTransport) {
                ((WebView.WebViewTransport) resultMsg.obj).setWebView(tmp);
                resultMsg.sendToTarget();
                return true;
            }
            tmp.destroy();
            return false;
        }

        @Override public void onGeolocationPermissionsShowPrompt(String origin, GeolocationPermissions.Callback cb) {
            int mode = effectivePermission(origin, "location");
            if (mode == Prefs.PERM_BLOCK) { cb.invoke(origin, false, false); return; }
            if (mode == Prefs.PERM_ALLOW) { cb.invoke(origin, true, false); return; }
            host.askPermission(BrowserTab.this, "location",
                    () -> cb.invoke(origin, true, false), () -> cb.invoke(origin, false, false));
        }

        @Override public void onPermissionRequest(PermissionRequest request) {
            String[] res = request.getResources();
            boolean video = false, audio = false;
            for (String r : res) {
                if (PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(r)) video = true;
                if (PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(r)) audio = true;
            }
            String kind = video && audio ? "camera_microphone" : video ? "camera" : "microphone";
            int mode = effectivePermission(currentPage, kind);
            if (mode == Prefs.PERM_BLOCK) { request.deny(); return; }
            if (mode == Prefs.PERM_ALLOW) { request.grant(res); return; }
            host.askPermission(BrowserTab.this, kind, () -> request.grant(res), request::deny);
        }

        @Override public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback,
                                                   FileChooserParams params) {
            host.askFileChooser(callback, params);
            return true;
        }

        @Override public void onShowCustomView(View view, CustomViewCallback callback) {
            host.showCustomView(view, callback);
        }

        @Override public void onHideCustomView() { host.hideCustomView(); }

        /**
         * window.close() - OAuth and payment popups close themselves once the flow completes.
         * Without this the tab lingered with a blank page, which is what "the browser opened a
         * window and never finished" looked like.
         */
        @Override public void onCloseWindow(WebView window) { host.closeWindowFor(window); }

        /** Chrome focuses the popup when the page asks for focus (window.focus()). */
        @Override public void onRequestFocus(WebView view) { host.focusWindowFor(view); }
    }

    private int effectivePermission(String origin, String kind) {
        String h = Urls.host(origin == null ? "" : origin);
        int site = prefs.sitePermission(h, kind);
        return site >= 0 ? site : prefs.permission(kind);
    }

    // ------------------------------------------------------------------ helpers
    private WebResourceResponse empty(String rule) {
        Map<String, String> h = new HashMap<>();
        h.put("X-Clearway-Rule", rule == null ? "" : rule.length() > 200 ? rule.substring(0, 200) : rule);
        return new WebResourceResponse("text/plain", "utf-8", 204, "No Content", h,
                new ByteArrayInputStream(new byte[0]));
    }

    private WebResourceResponse redirectResponse(String name) {
        Redirect r = redirects.get(name);
        if (r == null) return empty(null);
        try {
            InputStream in = ctx.getAssets().open("redirects/" + r.file);
            return new WebResourceResponse(r.mime, null, in);
        } catch (Exception e) { return empty(null); }
    }

    private void loadRedirectIndex() {
        try {
            JSONObject o = new JSONObject(Injection.readAsset(ctx, "redirects/index.json"));
            java.util.Iterator<String> it = o.keys();
            while (it.hasNext()) {
                String k = it.next();
                JSONObject v = o.getJSONObject(k);
                redirects.put(k, new Redirect(v.getString("file"), v.getString("contentType")));
            }
        } catch (Exception ignored) {}
    }

    private static String randomBridgeName() {
        byte[] b = new byte[12];
        new SecureRandom().nextBytes(b);
        StringBuilder sb = new StringBuilder("__cw");
        for (byte x : b) sb.append(String.format(java.util.Locale.ROOT, "%02x", x));
        return sb.toString();
    }
}
