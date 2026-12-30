package app.clearway.shield.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Message;
import android.view.View;
import android.webkit.GeolocationPermissions;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowWebSettings;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

import app.clearway.shield.browser.BrowserTab;
import app.clearway.shield.core.FilterEngine;
import app.clearway.shield.data.Prefs;

import static org.junit.Assert.*;

/**
 * Chrome parity for the things that made real sites behave differently here: the user agent
 * sites gate on, popups/`target=_blank` needing a real tab, `window.close()`, and geolocation
 * being asked instead of refused.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class ChromeParityTest {

    private static final String WEBVIEW_UA = "Mozilla/5.0 (Linux; Android 14; Pixel 7 Build/UP1A.231005.007; wv) "
            + "AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/120.0.6099.4 Mobile Safari/537.36";

    /** Records what the tab asks the host to do for new windows. */
    private static final class WinHost implements BrowserTab.Host {
        final List<WebView> created = new ArrayList<>();
        final List<WebView> closed = new ArrayList<>();
        final List<WebView> focused = new ArrayList<>();
        final List<String> permissions = new ArrayList<>();
        final List<Runnable> grants = new ArrayList<>();
        final Context ctx;
        WinHost(Context c) { ctx = c; }

        @Override public WebView createTabForWindow() { WebView w = new WebView(ctx); created.add(w); return w; }
        @Override public void closeWindowFor(WebView w) { closed.add(w); }
        @Override public void focusWindowFor(WebView w) { focused.add(w); }

        @Override public void onTabChanged(BrowserTab tab) {}
        @Override public void onProgress(BrowserTab tab, int progress) {}
        @Override public void onIcon(BrowserTab tab, Bitmap icon) {}
        @Override public void onLog(String kind, String detail) {}
        @Override public void toast(String message) {}
        @Override public void openUrlInNewTab(String url, boolean background) {}
        @Override public void askDownload(String url, String ua, String mime, String name) {}
        @Override public void askPermission(BrowserTab tab, String kind, Runnable grant, Runnable deny) {
            permissions.add(kind); grants.add(grant);
        }
        @Override public void askFileChooser(ValueCallback<Uri[]> cb, WebChromeClient.FileChooserParams p) {}
        @Override public void showCustomView(View v, WebChromeClient.CustomViewCallback cb) {}
        @Override public void hideCustomView() {}
        @Override public void askOpenExternal(String url) {}
        @Override public void askClientCertificate(android.webkit.ClientCertRequest r) {}
        @Override public void askHttpAuth(android.webkit.HttpAuthHandler h, String host, String realm) {}
        @Override public void openInChrome(String url) {}
    }

    private static BrowserTab tab(Context c, WinHost host) {
        return new BrowserTab(c, 1, false, new Prefs(c), new FilterEngine(), host);
    }

    /** Robolectric's WebView may not expose the client through the framework getter. */
    private static WebChromeClient chromeOf(WebView web) throws Exception {
        try {
            WebChromeClient c = web.getWebChromeClient();
            if (c != null) return c;
        } catch (Throwable ignored) { }
        for (Class<?> k = web.getClass(); k != null; k = k.getSuperclass()) {
            for (Field f : k.getDeclaredFields()) {
                if (WebChromeClient.class.isAssignableFrom(f.getType())) {
                    f.setAccessible(true);
                    Object o = f.get(web);
                    if (o != null) return (WebChromeClient) o;
                }
            }
        }
        throw new AssertionError("no WebChromeClient found on the WebView");
    }

    @Test public void defaultUserAgentHasNoWebViewMarker() throws Exception {
        ShadowWebSettings.setDefaultUserAgent(WEBVIEW_UA);
        Context c = RuntimeEnvironment.getApplication();
        assertTrue(BrowserTab.chromeMobileUa(c).contains("Mozilla/5.0"));
        assertFalse("compat UA must drop the wv marker", BrowserTab.chromeMobileUa(c).contains("; wv"));
        assertFalse("compat UA must drop the Version/4.0 token",
                BrowserTab.chromeMobileUa(c).contains("Version/4.0"));

        // The important part: the *default* tab, not only compatibility mode, must send it.
        WebView web = tab(c, new WinHost(c)).web;
        String ua = web.getSettings().getUserAgentString();
        if (ua != null && !ua.isEmpty()) {
            assertFalse("default UA still advertises WebView: " + ua, ua.contains("; wv"));
            assertFalse("default UA still has the WebView version token: " + ua, ua.contains("Version/4.0"));
        }
    }

    @Test public void geolocationIsNotHardDisabled() throws Exception {
        // WebSettings has no getter, so the guard is on the source: disabling it turned the
        // permission prompt into dead code and made every navigator.geolocation() call fail.
        String src = readSource();
        assertFalse(src.contains("setGeolocationEnabled(false)"));
        assertTrue(src.contains("setGeolocationEnabled(true)"));
    }

    @Test public void locationRequestAsksTheUser() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        WinHost host = new WinHost(c);
        BrowserTab t = tab(c, host);
        final List<String> invoked = new ArrayList<>();
        GeolocationPermissions.Callback cb = (origin, allow, retain) ->
                invoked.add(origin + "=" + allow);
        chromeOf(t.web).onGeolocationPermissionsShowPrompt("https://shop.example", cb);
        assertEquals("the site must be asked about, not answered for", 1, host.permissions.size());
        assertEquals("location", host.permissions.get(0));
        host.grants.get(0).run();
        assertEquals(java.util.Collections.singletonList("https://shop.example=true"), invoked);
    }

    @Test public void newWindowBecomesARealTab() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        WinHost host = new WinHost(c);
        BrowserTab t = tab(c, host);
        WebView child = new WebView(c);
        Object transport = transportOf(child);
        org.junit.Assume.assumeTrue(
                "framework WebViewTransport not reachable under Robolectric", transport != null);
        Message msg = Message.obtain();
        msg.obj = transport;

        assertTrue("a gesture-initiated window must open",
                chromeOf(t.web).onCreateWindow(t.web, false, true, msg));
        assertEquals("the opener must get a real tab, not a throwaway view", 1, host.created.size());
        Field mv = transport.getClass().getDeclaredField("mWebView");
        mv.setAccessible(true);
        assertSame("the transport must be wired to that tab's WebView", host.created.get(0), mv.get(transport));
    }

    /** The transport the framework pairs with a WebView (AOSP creates it in the constructor). */
    private static Object transportOf(WebView w) {
        for (Class<?> k = w.getClass(); k != null; k = k.getSuperclass()) {
            try {
                Field f = k.getDeclaredField("mWebViewTransport");
                f.setAccessible(true);
                return f.get(w);
            } catch (NoSuchFieldException ignored) {
                // keep walking up
            } catch (Exception e) {
                return null;
            }
        }
        return null;
    }

    @Test public void windowCloseClosesTheTabItCameFrom() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        WinHost host = new WinHost(c);
        BrowserTab t = tab(c, host);
        WebView child = new WebView(c);
        chromeOf(t.web).onCloseWindow(child);
        assertEquals(1, host.closed.size());
        assertSame(child, host.closed.get(0));
    }

    @Test public void automaticPopupsStayBlocked() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        Prefs prefs = new Prefs(c);
        prefs.setStrictPopups(true);
        prefs.setShieldingEnabled(true);
        WinHost host = new WinHost(c);
        BrowserTab t = new BrowserTab(c, 1, false, prefs, new FilterEngine(), host);
        Message msg = Message.obtain();
        assertFalse("an unrequested window must still be blocked",
                chromeOf(t.web).onCreateWindow(t.web, false, false, msg));
        assertTrue("blocking must not leak a blank tab", host.created.isEmpty());
    }

    @Test public void userTypedWindowIsAllowedEvenWhenStrict() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        Prefs prefs = new Prefs(c);
        prefs.setStrictPopups(true);
        prefs.setCompatibility("shop.example", true);   // allowlisted: no blocking of this site
        WinHost host = new WinHost(c);
        BrowserTab t = new BrowserTab(c, 1, false, prefs, new FilterEngine(), host);
        WebView child = new WebView(c);
        Object transport = transportOf(child);
        Message msg = Message.obtain();
        if (transport != null) msg.obj = transport;
        boolean opened = chromeOf(t.web).onCreateWindow(t.web, false, true, msg);
        assertEquals("the tab must be requested either way", 1, host.created.size());
        if (transport == null) {
            assertFalse("with no transport to wire, the tab must be handed back closed", opened);
            assertEquals(1, host.closed.size());
        } else {
            assertTrue(opened);
        }
    }

    @Test public void windowTabFocusesOnlyOnRealNavigation() {
        assertFalse("tabs that are not windows never steal focus",
                BrowserTab.shouldFocusWindowTab(false, false, "https://a.example/"));
        assertFalse("about:blank popups stay in the background",
                BrowserTab.shouldFocusWindowTab(true, false, "about:blank"));
        assertFalse("no navigation yet", BrowserTab.shouldFocusWindowTab(true, false, null));
        assertTrue("a popup that starts loading comes forward",
                BrowserTab.shouldFocusWindowTab(true, false, "https://oauth.example/continue"));
        assertFalse("and only once",
                BrowserTab.shouldFocusWindowTab(true, true, "https://oauth.example/continue"));
    }

    private static String readSource() throws Exception {
        String[] paths = {"../src/main/java/app/clearway/shield/browser/BrowserTab.java",
                "src/main/java/app/clearway/shield/browser/BrowserTab.java",
                "app/src/main/java/app/clearway/shield/browser/BrowserTab.java"};
        for (String p : paths) {
            java.io.File f = new java.io.File(p);
            if (f.exists()) {
                return new String(java.nio.file.Files.readAllBytes(f.toPath()),
                        java.nio.charset.StandardCharsets.UTF_8);
            }
        }
        throw new AssertionError("BrowserTab.java source not found from " + new java.io.File(".").getAbsolutePath());
    }
}
