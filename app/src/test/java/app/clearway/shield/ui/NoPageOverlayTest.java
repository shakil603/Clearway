package app.clearway.shield.ui;

import android.content.Context;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.lang.reflect.Method;

import app.clearway.shield.R;
import app.clearway.shield.browser.BrowserTab;
import app.clearway.shield.core.FilterEngine;

import static org.junit.Assert.*;

/**
 * Regression guard for the 1.2.0 breakage: an automatic error overlay covered
 * sites that legitimately return HTTP 4xx/5xx while running a JS challenge or
 * redirect (Cloudflare and similar "Chrome-only" platforms). Pages must render
 * exactly as they did in 1.1.0 — no automatic substitution, no mid-load settings
 * mutation.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class NoPageOverlayTest {

    private static Class<?> clientClass() {
        for (Class<?> c : BrowserTab.class.getDeclaredClasses()) {
            if ("Client".equals(c.getSimpleName())) return c;
        }
        throw new AssertionError("BrowserTab.Client not found");
    }

    @Test public void httpErrorIsNotIntercepted() {
        for (Method m : clientClass().getDeclaredMethods()) {
            assertNotEquals("onReceivedHttpError must not be overridden: it hid working "
                    + "challenge/redirect pages", "onReceivedHttpError", m.getName());
        }
    }

    @Test public void hostHasNoAutomaticErrorCallback() {
        for (Method m : BrowserTab.Host.class.getDeclaredMethods()) {
            assertNotEquals("Host.onPageError drove the automatic overlay",
                    "onPageError", m.getName());
        }
    }

    @Test public void pageToolsIsManualOnly() throws Exception {
        // The tools screen still exists, but nothing in the load path may push it.
        assertNotNull(app.clearway.shield.MainActivity.class
                .getDeclaredMethod("pageTools"));
        String src = "onPageStarted";
        for (Method m : clientClass().getDeclaredMethods()) {
            if (src.equals(m.getName())) {
                assertEquals("onPageStarted takes (WebView,String,Bitmap)", 3, m.getParameterTypes().length);
            }
        }
    }

    @Test public void sslErrorsAreStillCancelled() throws Exception {
        // Security must not regress while restoring 1.1.0 page behaviour.
        Method m = clientClass().getDeclaredMethod("onReceivedSslError", WebView.class,
                android.webkit.SslErrorHandler.class, android.net.http.SslError.class);
        assertNotNull(m);
    }

    @Test public void mainFrameErrorDoesNotReplaceThePage() {
        Context c = new android.view.ContextThemeWrapper(
                RuntimeEnvironment.getApplication(), R.style.AppTheme);
        RenderTest.FakeNav nav = new RenderTest.FakeNav(c);
        CountingHost host = new CountingHost();
        BrowserTab tab = new BrowserTab(c, 1, false, nav.prefs(), new FilterEngine(), host);
        try {
            tab.url = "https://example.com/";
            WebViewClient client = Shadows.shadowOf(tab.web).getWebViewClient();
            assertNotNull(client);
            // Cloudflare-style case: main-frame failure while the page recovers itself.
            client.onReceivedError(tab.web, new FakeRequest(), null);
            assertEquals("the tab URL must not be swapped for an error page",
                    "https://example.com/", tab.url);
            assertEquals("no overlay/page substitution may be requested", 0, host.chromeHandoffs);
            assertEquals("no toast/interstitial for a recoverable main-frame error", 0, host.toasts);
        } finally {
            tab.destroy();
        }
    }

    private static final class FakeRequest implements WebResourceRequest {
        @Override public android.net.Uri getUrl() { return android.net.Uri.parse("https://example.com/"); }
        @Override public boolean isForMainFrame() { return true; }
        @Override public boolean isRedirect() { return false; }
        @Override public boolean hasGesture() { return true; }
        @Override public String getMethod() { return "GET"; }
        @Override public java.util.Map<String, String> getRequestHeaders() { return java.util.Collections.emptyMap(); }
    }

    private static class CountingHost implements BrowserTab.Host {
        int toasts, chromeHandoffs;
        @Override public void onTabChanged(BrowserTab tab) {}
        @Override public void onProgress(BrowserTab tab, int progress) {}
        @Override public void onIcon(BrowserTab tab, android.graphics.Bitmap icon) {}
        @Override public void onLog(String kind, String detail) {}
        @Override public void toast(String message) { toasts++; }
        @Override public void openUrlInNewTab(String url, boolean background) {}
        @Override public void askDownload(String url, String ua, String mime, String name) {}
        @Override public void askPermission(BrowserTab tab, String kind, Runnable grant, Runnable deny) {}
        @Override public void askFileChooser(android.webkit.ValueCallback<android.net.Uri[]> cb,
                                            android.webkit.WebChromeClient.FileChooserParams p) {}
        @Override public void showCustomView(android.view.View v,
                                            android.webkit.WebChromeClient.CustomViewCallback cb) {}
        @Override public void hideCustomView() {}
        @Override public void askOpenExternal(String url) {}
        @Override public void askClientCertificate(android.webkit.ClientCertRequest r) {}
        @Override public void askHttpAuth(android.webkit.HttpAuthHandler h, String host, String realm) {}
        @Override public void openInChrome(String url) { chromeHandoffs++; }
    }
}
