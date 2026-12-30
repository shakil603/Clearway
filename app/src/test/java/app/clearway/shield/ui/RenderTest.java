package app.clearway.shield.ui;

import android.app.Application;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;


import org.junit.Test;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertEquals;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;

import app.clearway.shield.R;
import app.clearway.shield.browser.BrowserTab;
import app.clearway.shield.data.Prefs;
import app.clearway.shield.data.Store;
import app.clearway.shield.vpn.DnsVpnService;

/** Renders real UI code to PNGs so the layout can be inspected without a device. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34, qualifiers = "w412dp-h892dp-xhdpi")
public class RenderTest {

    static final class FakeNav implements Nav {
        final Context c;
        final Prefs p;
        final Store s;
        FakeNav(Context c) {
            this.c = c;
            this.p = new Prefs(c);
            this.s = new Store(c);
            // History is on by default since 1.3.3 (Chrome behaviour); the renders show that state.
            s.setHistoryEnabled(true);
            s.visit("https://www.wikipedia.org/", "Wikipedia");
            s.visit("https://github.com/", "GitHub");
            s.visit("https://news.ycombinator.com/", "Hacker News");
            s.visit("https://www.bbc.com/news", "BBC News");
            s.visit("https://developer.android.com/", "Android Developers");
            s.pinShortcut("https://www.wikipedia.org/", "Wikipedia");
            // "Jump back in" lists tabs the user closed, so the render needs one of those.
            s.addClosedTab("https://github.com/Clearway", "Clearway");
            s.addClosedTab("https://developer.mozilla.org/", "MDN");
        }
        @Override public Context ctx() { return c; }
        @Override public Prefs prefs() { return p; }
        @Override public Store store() { return s; }
        @Override public BrowserTab tab() { return null; }
        @Override public String currentUrl() { return "https://example.com/page"; }
        @Override public String currentTitle() { return "Example page"; }
        @Override public boolean incognito() { return false; }
        boolean dnsUp;
        @Override public boolean dnsVpnRunning() { return dnsUp; }
        @Override public void setDnsVpn(boolean on) { dnsUp = on; p.setDnsBlockingEnabled(on); }
        @Override public int tabCount() { return 4; }
        @Override public int incognitoCount() { return 0; }
        @Override public void open(String url) {}
        @Override public void openNewTab(String url, boolean incognito) {}
        @Override public void push(View page) {}
        @Override public void pop() {}
        @Override public void popToRoot() {}
        @Override public void toast(String message) {}
        @Override public void applyTheme() {}
        @Override public void applySettings() {}
        @Override public void applyFilterLists() {}
        @Override public void refreshHome() {}
        @Override public void showTabs() {}
        @Override public void closeIncognito() {}
        @Override public void clearData(boolean a, boolean b, boolean d, boolean e, boolean f) {}
        @Override public void openSystemNotificationSettings() {}
        @Override public void openSystemAppSettings() {}
        @Override public void openSystemChannel(String channelId) {}
        @Override public void startFind() {}
        @Override public void shareCurrent() {}
        @Override public void addToHome() {}
    }

    private Context themed() {
        Application app = RuntimeEnvironment.getApplication();
        app.setTheme(R.style.AppTheme);
        return new android.view.ContextThemeWrapper(app, R.style.AppTheme);
    }

    private void render(View v, String name) throws Exception {
        int w = 822, h = 1780;
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        v.layout(0, 0, w, h);
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(b);
        v.draw(canvas);
        File dir = new File("ui-renders");
        if (!dir.exists()) dir.mkdirs();
        try (FileOutputStream out = new FileOutputStream(new File(dir, name + ".png"))) {
            b.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
    }


    /** The custom view of the most recently shown dialog, mounted so it can be drawn on its own. */
    private View dialogPanel(Context c) {
        android.app.Dialog d = org.robolectric.shadows.ShadowDialog.getLatestDialog();
        View panel = ((androidx.appcompat.app.AlertDialog) d).findViewById(androidx.appcompat.R.id.custom);
        ((ViewGroup) panel.getParent()).removeView(panel);
        FrameLayout mount = new FrameLayout(c);
        mount.setBackgroundColor(Ui.surface(c));
        mount.addView(panel);
        d.dismiss();
        return mount;
    }

    /** Every visible label in a rendered view, so a render can be asserted, not just eyeballed. */
    private static String textsOf(View v) {
        StringBuilder sb = new StringBuilder();
        collect(v, sb);
        return sb.toString();
    }

    private static void collect(View v, StringBuilder sb) {
        if (v instanceof android.widget.TextView) {
            sb.append(((android.widget.TextView) v).getText()).append('\n');
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collect(g.getChildAt(i), sb);
        }
    }

    @Test public void renderScreens() throws Exception {
        FakeNav nav = new FakeNav(themed());
        render(HomePage.build(nav), "01-home");
        render(SettingsPage.root(nav), "02-settings");
        render(SettingsPage.notifications(nav), "03-notifications");
        render(SettingsPage.appPermissions(nav), "04-permissions");
        render(SettingsPage.siteSettings(nav), "05-site-settings");
        render(LibraryPage.history(nav), "06-history");
        render(LibraryPage.bookmarks(nav), "07-bookmarks");
        render(SettingsPage.shield(nav), "08-shield");
        render(SearchEnginePage.build(nav), "14-search-engines");
        render(CompatibilityPage.build(nav), "15-compatibility");
        render(ErrorPage.build(nav, null, "https://searx.be/search?q=test", 0, "", false), "16-page-tools");
        render(ImageSearchPage.settings(nav), "17-image-search");
        render(FilterListsPage.build(nav), "18-filter-lists");

        // The "Search by image" chooser, whose options used to be invisible on some devices
        // because a message and a listItems() menu were put in the same dialog. Rendered as the
        // user sees it: every choice is a row.
        nav.p.setSearchEngineId("google");
        ImageSearchPage.open(nav);
        android.app.Dialog chooser = org.robolectric.shadows.ShadowDialog.getLatestDialog();
        View panel = ((androidx.appcompat.app.AlertDialog) chooser)
                .findViewById(androidx.appcompat.R.id.custom);
        ((ViewGroup) panel.getParent()).removeView(panel);
        FrameLayout mount = new FrameLayout(nav.ctx());
        mount.setBackgroundColor(Ui.surface(nav.ctx()));
        mount.addView(panel);
        chooser.dismiss();
        render(mount, "19-image-chooser");

        // The DNS blocking screen, in both states. The complaint this feature answers was "a
        // control that explains but does nothing", so the renders have to show the counters, the
        // resolver choice and the exception list — not just an on/off switch.
        nav.dnsUp = false;
        render(DnsPage.build(nav), "20-dns-off");

        nav.dnsUp = true;
        nav.p.setDnsBlockingEnabled(true);
        nav.p.setDnsUpstream("9.9.9.9");
        nav.p.setAllowlist(java.util.Arrays.asList("login.bbc.co.uk"));
        DnsVpnService.QUERIES.set(1846);
        DnsVpnService.BLOCKED.set(212);
        DnsVpnService.IGNORED.set(7);
        DnsVpnService.lastBlocked = "ads.doubleclick.net";
        // The loaded count is only ever set by the service itself; the render needs a realistic one.
        java.lang.reflect.Field loaded = DnsVpnService.class.getDeclaredField("domainsLoaded");
        loaded.setAccessible(true);
        loaded.setInt(null, 96002);   // the exact count in the shipped asset
        render(DnsPage.build(nav), "21-dns-running");
        // ---- 1.4.2: the Downloads screen after a mistaken clear. Entries *and* their source links
        // used to be thrown away, so the render has to prove the recovery controls are really on
        // screen, that each label says what it does, and that the choices are rows (a message plus a
        // listItems() menu hid its options on some devices).
        nav.s.recordDownload(-1, "Season 1 Episode 1 1080p.mkv", "blob", "video/x-matroska", 734003200);
        nav.s.recordDownload(-1, "Midnight clip SD.mp4", "blob", "video/mp4", 41831424);
        nav.s.recordDownload(9001, "Wallpaper.png", "https://site.example/wallpaper.png", "image/png", 412000);
        nav.s.recordDownload(9002, "Podcast ep 7.mp3", "https://site.example/ep7.mp3", "audio/mpeg", 20480000);
        nav.s.removeDownload(9002, null);       // one hidden entry -> the undo row must appear
        View dlPage = LibraryPage.downloads(nav);
        render(dlPage, "22-downloads-recover");
        String page = textsOf(dlPage);
        assertTrue("the recovery row must be on screen",
                page.contains("Recover downloads still on this device"));
        assertTrue("a clear must be undoable from this screen",
                page.contains("Undo - put 1 cleared record(s) back"));
        assertTrue("the clear row must state that files are kept",
                page.contains("Files stay on your device and can be recovered here"));
        assertFalse("the old false label must be gone", page.contains("Cancel / remove from list"));

        // id 9001 is not visible to the system here, so this row must NOT offer to open a file.
        LibraryPage.fileMenu(nav, "Wallpaper.png", "https://site.example/wallpaper.png", 9001, false, false);
        View menu = dialogPanel(nav.ctx());
        render(menu, "23-download-file-menu");
        String menuText = textsOf(menu);
        assertFalse("a file this app cannot see must not be offered for opening",
                menuText.contains("Open the file"));
        assertTrue(menuText.contains("Show in system Downloads"));
        // and the completed case does offer it
        LibraryPage.fileMenu(nav, "Season 1 Episode 1 1080p.mkv", "blob", 9002, false, true);
        View openMenu = dialogPanel(nav.ctx());
        render(openMenu, "25-download-open-menu");
        assertTrue(textsOf(openMenu).contains("Open the file"));
        assertTrue("the source link is what lets a lost file be fetched again",
                menuText.contains("Copy source link"));
        assertTrue("removing must say the file stays",
                menuText.contains("Remove from list (file stays)"));
        assertFalse("a finished file must not be offered for cancelling",
                menuText.contains("Cancel this download"));

        LibraryPage.clearDialog(nav, nav.s.downloads());
        android.app.Dialog cd = org.robolectric.shadows.ShadowDialog.getLatestDialog();
        androidx.appcompat.app.AlertDialog cad = (androidx.appcompat.app.AlertDialog) cd;
        // AppCompat's AlertDialog has no getTitle(); the title lives in the alert layout, so read the
        // view the user actually sees.
        android.widget.TextView ttl = cad.findViewById(androidx.appcompat.R.id.alertTitle);
        assertTrue("the dialog must say what it is about",
                ttl != null && "Clear download list".contentEquals(ttl.getText()));
        android.widget.Button safe = cad.getButton(android.content.DialogInterface.BUTTON_NEGATIVE);
        assertTrue("a way out has to be offered and reachable",
                safe != null && "Do nothing".contentEquals(safe.getText()));
        View clear = dialogPanel(nav.ctx());
        render(clear, "24-download-clear-options");
        String clearText = textsOf(clear);
        assertTrue(clearText.contains("Clear finished downloads only"));
        assertTrue(clearText.contains("Files are untouched; entries stay recoverable"));


        DnsVpnService.QUERIES.set(0);
        DnsVpnService.BLOCKED.set(0);
        DnsVpnService.IGNORED.set(0);
        DnsVpnService.lastBlocked = "";
        loaded.setInt(null, 0);
        nav.p.setDnsBlockingEnabled(false);
        nav.dnsUp = false;
    }
}
