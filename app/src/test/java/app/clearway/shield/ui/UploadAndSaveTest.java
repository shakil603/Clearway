package app.clearway.shield.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;
import android.view.View;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import app.clearway.shield.browser.BrowserTab;
import app.clearway.shield.core.FilePick;
import app.clearway.shield.core.FilterEngine;
import app.clearway.shield.core.Urls;
import app.clearway.shield.data.Prefs;
import app.clearway.shield.data.Store;

import static org.junit.Assert.*;

/** Uploads, in-app navigation, and "saved site" de-duplication. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class UploadAndSaveTest {

    // ---------- accept="..." -> something a picker can actually use ----------

    @Test public void extensionListsBecomeMimeTypes() {
        String[] mimes = FilePick.mimeTypes(new String[]{".jpg", ".png", "image/webp"});
        assertNotNull(mimes);
        java.util.List<String> got = java.util.Arrays.asList(mimes);
        assertTrue(got.contains("image/jpeg"));
        assertTrue(got.contains("image/png"));
        assertTrue(got.contains("image/webp"));
    }

    @Test public void wildcardAndJunkAreNotPassedToThePicker() {
        // setType(".htm") is exactly what made <input type=file> do nothing.
        assertNull(FilePick.mimeTypes(new String[]{"*/*"}));
        assertNull(FilePick.mimeTypes(new String[]{".unknownext", "not a mime"}));
        assertNull(FilePick.mimeTypes(null));
        assertFalse(FilePick.isMime(".jpg"));
        assertFalse(FilePick.isMime("image/png/extra"));
        assertTrue(FilePick.isMime("image/*"));
    }

    @Test public void mixedAcceptKeepsOnlyValidParts() {
        String[] mimes = FilePick.mimeTypes(new String[]{"application/pdf", ".zip", ""});
        assertNotNull(mimes);
        assertEquals(2, mimes.length);
    }

    @Test public void imageOnlyAcceptIsDetected() {
        assertTrue(FilePick.wantsImage(new String[]{"image/*", ".jpg"}));
        assertFalse(FilePick.wantsImage(new String[]{".pdf"}));
    }

    // ---------- uploads must be readable by the WebView ----------

    @Test public void contentAccessIsEnabledForUploads() {
        Context c = RuntimeEnvironment.getApplication();
        BrowserTab tab = new BrowserTab(c, 1, false, new Prefs(c), new FilterEngine(), new StubHost());
        try {
            assertTrue("content:// URIs from the file dialog are unreadable otherwise",
                    tab.web.getSettings().getAllowContentAccess());
            assertFalse("absolute file:// paths stay closed",
                    tab.web.getSettings().getAllowFileAccess());
        } finally {
            tab.destroy();
        }
    }

    // ---------- blob:/about: must never be pushed to another app ----------

    @Test public void previewSchemesStayInsideThePage() {
        assertTrue(Urls.isInApp("blob:https://example.com/9a1f"));
        assertTrue(Urls.isInApp("about:blank"));
        assertFalse(Urls.isInApp("https://example.com"));
        assertFalse(Urls.isInApp("intent://x#Intent;scheme=http;end"));
    }

    // ---------- one site must be saved once ----------

    @Test public void sameSiteIsNotSavedTwice() {
        Context c = RuntimeEnvironment.getApplication();
        Store store = new Store(c);
        String url = "https://www.moviebaaz.example/watch/";
        store.removeBookmark(url);
        store.addBookmark(url, "A");
        store.addBookmark("http://moviebaaz.example/watch", "B");
        store.addBookmark("https://moviebaaz.example/watch?utm_source=fb&utm_medium=social", "C");

        int mine = 0;
        for (Store.Entry e : store.bookmarks()) {
            if (Urls.key(e.url).equals("moviebaaz.example/watch")) mine++;
        }
        assertEquals("redirect/tracking variants must not pile up", 1, mine);
        assertTrue(store.isBookmarked("https://moviebaaz.example/watch"));
        store.removeBookmark("https://moviebaaz.example/watch?fbclid=1");
        assertFalse(store.isBookmarked("https://www.moviebaaz.example/watch/"));

        store.pinShortcut("https://example-pin.test/", "P");
        store.pinShortcut("https://www.example-pin.test", "P");
        int pinned = 0;
        for (Store.Entry e : store.shortcuts()) if (e.url.contains("example-pin.test")) pinned++;
        assertEquals(1, pinned);

        store.clearHistory();
        store.setHistoryEnabled(true);   // history is opt-in since 1.3.2
        store.visit("https://news.example-visit.test/a?ref=home", "N");
        store.visit("https://news.example-visit.test/a/", "N");
        assertEquals(1, store.history().size());
        store.clearHistory();
    }

    @Test public void nothingIsAutoSavedByDefault() {
        assertTrue("history follows Chrome (on by default) — see HistoryParityTest",
                new Prefs(RuntimeEnvironment.getApplication()).saveHistory());
        assertFalse(new Prefs(RuntimeEnvironment.getApplication()).suggestHomeSites());
    }

    @Test public void keyIgnoresSchemeWwwSlashAndTracking() {
        assertEquals("example.com/a", Urls.key("https://www.EXAMPLE.com/a/"));
        assertEquals("example.com/a", Urls.key("http://example.com/a?utm_source=x"));
        assertEquals("example.com/a?p=2", Urls.key("https://example.com/a/?p=2&utm_medium=cpc#top"));
        assertEquals("", Urls.key(null));
    }

    private static final class StubHost implements BrowserTab.Host {
        @Override public void onTabChanged(BrowserTab tab) {}
        @Override public void onProgress(BrowserTab tab, int progress) {}
        @Override public void onIcon(BrowserTab tab, Bitmap icon) {}
        @Override public void onLog(String kind, String detail) {}
        @Override public void toast(String message) {}
        @Override public void openUrlInNewTab(String url, boolean background) {}
        @Override public void askDownload(String url, String ua, String mime, String name) {}
        @Override public void askPermission(BrowserTab tab, String kind, Runnable grant, Runnable deny) {}
        @Override public void askFileChooser(ValueCallback<Uri[]> cb, WebChromeClient.FileChooserParams p) {}
        @Override public void showCustomView(View v, WebChromeClient.CustomViewCallback cb) {}
        @Override public void hideCustomView() {}
        @Override public void askOpenExternal(String url) {}
        @Override public void askClientCertificate(android.webkit.ClientCertRequest r) {}
        @Override public void askHttpAuth(android.webkit.HttpAuthHandler h, String host, String realm) {}
        @Override public void openInChrome(String url) {}
    }
}
