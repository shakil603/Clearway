package app.clearway.shield.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;

import app.clearway.shield.R;
import app.clearway.shield.browser.BrowserTab;
import app.clearway.shield.core.ImageSearch;
import app.clearway.shield.data.Prefs;
import app.clearway.shield.data.Store;

import static org.junit.Assert.*;

/**
 * The camera button must respect the engine the user chose. 1.1.0-1.2.2 hard-coded
 * https://lens.google.com/, which both ignored that choice and opened a website without
 * being asked. These tests keep that from coming back.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class ImageSearchPolicyTest {

    private static Context themed() {
        return new android.view.ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.AppTheme);
    }

    private static View find(View root, String description) {
        if (root == null) return null;
        if (description.equals(root.getContentDescription())) return root;
        if (root instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) root;
            for (int i = 0; i < g.getChildCount(); i++) {
                View hit = find(g.getChildAt(i), description);
                if (hit != null) return hit;
            }
        }
        return null;
    }

    @Test public void tappingCameraDoesNotOpenAnythingByItself() {
        Counting nav = new Counting(themed());
        View home = HomePage.build(nav);
        View camera = find(home, "Search by image");
        assertNotNull("the camera button should exist by default", camera);
        camera.performClick();
        assertEquals("tapping the camera must not navigate to any site", 0, nav.opens);
        android.app.Dialog d = ShadowDialog.getLatestDialog();
        assertNotNull("it must present choices instead", d);
        assertEquals("nothing may be pre-selected as a service", 0, nav.opens);
        d.dismiss();
    }

    private static void collectTexts(View v, StringBuilder out) {
        if (v == null) return;
        if (v instanceof TextView) out.append(((TextView) v).getText()).append('\n');
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collectTexts(g.getChildAt(i), out);
        }
    }

    @Test public void openSourceEngineDoesNotSilentlyBecomeGoogle() {
        Counting nav = new Counting(themed());
        nav.prefs.setSearchEngineId("searxng_be");
        assertFalse(ImageSearch.canUpload("searxng_be"));
        assertFalse(ImageSearch.canSearchLink("searxng_be", ""));

        View home = HomePage.build(nav);
        find(home, "Search by image").performClick();
        android.app.Dialog d = ShadowDialog.getLatestDialog();
        assertNotNull("the button must show its choices", d);
        // The options must be rows of the dialog view itself: a message plus a listItems() menu
        // was what made them unreachable on the reporter's device.
        StringBuilder items = new StringBuilder();
        collectTexts(((androidx.appcompat.app.AlertDialog) d).findViewById(androidx.appcompat.R.id.custom), items);
        assertFalse("Google must not be offered when the user's engine has no image search: " + items,
                items.toString().toLowerCase(java.util.Locale.ROOT).contains("google"));
        assertTrue("the user should be told why nothing can run: " + items,
                items.toString().contains("Image search settings"));
        assertEquals(0, nav.opens);
        d.dismiss();
    }

    @Test public void imageSearchFollowsTheChosenEngineByDefault() {
        Prefs prefs = new Prefs(RuntimeEnvironment.getApplication());
        prefs.setImageEngineId("");
        assertEquals("", prefs.imageEngineId());
        assertEquals(prefs.searchEngineId(), prefs.imageEngineOrDefault());
    }

    @Test public void googleIsUsedOnlyWhenTheUserPicksIt() {
        assertTrue(ImageSearch.canUpload("google"));
        assertEquals("https://lens.google.com/", ImageSearch.uploadPage("google"));
        String url = ImageSearch.linkUrl(ImageSearch.linkTemplate("google"), "https://example.com/a b.png");
        assertEquals("a bare host is upgraded, not rejected",
                "https://lens.google.com/uploadbyurl?url=https%3A%2F%2Fsite.test%2Fp.png",
                ImageSearch.linkUrl(ImageSearch.linkTemplate("google"), "site.test/p.png"));
        assertEquals("https://lens.google.com/uploadbyurl?url=https%3A%2F%2Fexample.com%2Fa+b.png", url);
        assertEquals("Bing visual search", ImageSearch.label("bing"));
    }

    @Test public void templatesAreValidatedNotGuessed() {
        assertFalse(ImageSearch.hasTemplate("javascript:alert(%s)"));
        assertFalse(ImageSearch.hasTemplate("https://x.test/search"));      // no %s
        assertTrue(ImageSearch.hasTemplate("https://x.test/search?i=%s"));
        assertNull(ImageSearch.linkUrl(null, "https://x.test/a.png"));
        assertNull(ImageSearch.linkUrl("https://x.test/search?i=%s", "not a url at all"));
        assertNull(ImageSearch.linkUrl("https://x.test/search?i=%s", ""));
    }

    @Test public void cameraButtonCanBeTurnedOff() {
        Counting nav = new Counting(themed());
        nav.prefs.setCameraButton(false);
        assertNull(find(HomePage.build(nav), "Search by image"));
        nav.prefs.setCameraButton(true);
        assertNotNull(find(HomePage.build(nav), "Search by image"));
    }

    /** Nav that counts navigations, so "tap = left the page" is measurable. */
    private static final class Counting implements Nav {
        final Context c;
        final Prefs prefs;
        final Store store;
        int opens;
        Counting(Context c) {
            this.c = c;
            this.prefs = new Prefs(c);
            this.store = new Store(c);
        }
        @Override public Context ctx() { return c; }
        @Override public Prefs prefs() { return prefs; }
        @Override public Store store() { return store; }
        @Override public BrowserTab tab() { return null; }
        @Override public String currentUrl() { return ""; }
        @Override public String currentTitle() { return ""; }
        @Override public boolean incognito() { return false; }
        @Override public int tabCount() { return 1; }
        @Override public int incognitoCount() { return 0; }
        @Override public void open(String url) { opens++; }
        @Override public void openNewTab(String url, boolean incognito) { opens++; }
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
        @Override public void clearData(boolean h, boolean ck, boolean ca, boolean d, boolean s) {}
        @Override public void openSystemNotificationSettings() {}
        @Override public void openSystemAppSettings() {}
        @Override public void openSystemChannel(String channelId) {}
        @Override public void startFind() {}
        @Override public void shareCurrent() {}
        @Override public void addToHome() {}
    }
}
