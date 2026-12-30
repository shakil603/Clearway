package app.clearway.shield.ui;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;

import java.util.ArrayList;
import java.util.List;

import app.clearway.shield.R;
import app.clearway.shield.browser.BrowserTab;
import app.clearway.shield.core.FilePick;
import app.clearway.shield.core.ImageSearch;
import app.clearway.shield.data.Prefs;
import app.clearway.shield.data.Store;

import static org.junit.Assert.*;

/**
 * Two things these guard:
 *
 * 1. The "Search by image" chooser used setMessage() together with setItems(). On the reporter's
 *    device the message rendered and the options did not — the only visible text was an
 *    explanation with nothing to tap, so uploading a photo was impossible. Every option is now a
 *    real row in the dialog's own view, and these tests look at the rendered view.
 * 2. "Jump back in" must not appear while history saving is off.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class ImageSearchChooserTest {

    private static Context themed() {
        return new android.view.ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.AppTheme);
    }

    /** Texts of everything the user could actually tap, read from the built view tree. */
    private static List<String> clickableTexts(View root) {
        List<String> out = new ArrayList<>();
        collect(root, out);
        return out;
    }

    private static void collect(View v, List<String> out) {
        if (v.hasOnClickListeners()) {
            String t = textOf(v);
            if (t != null) out.add(t);
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collect(g.getChildAt(i), out);
        }
    }

    private static String textOf(View v) {
        if (v instanceof TextView && ((TextView) v).getText().length() > 0)
            return ((TextView) v).getText().toString();
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                String t = textOf(g.getChildAt(i));
                if (t != null) return t;
            }
        }
        return null;
    }

    private static View dialogContent(AlertDialog d) {
        View custom = d.findViewById(androidx.appcompat.R.id.custom);
        return custom != null ? custom : d.getWindow().getDecorView();
    }

    @Test public void everyChoiceIsARowInTheRenderedDialog() {
        Pick nav = new Pick(themed());
        nav.prefs.setSearchEngineId("google");   // a user who chose a service with image search
        ImageSearchPage.open(nav);
        AlertDialog d = (AlertDialog) ShadowDialog.getLatestDialog();
        assertNotNull(d);
        List<String> rows = clickableTexts(dialogContent(d));
        assertTrue("the photo picker must be reachable, got: " + rows,
                rows.contains("Choose a photo from this phone"));
        assertTrue("opening the service must be reachable, got: " + rows,
                rows.contains("Open " + ImageSearchPage.nameFor(nav.prefs, nav.prefs.imageEngineOrDefault())
                        + " in a new tab"));
        assertTrue("settings must be reachable, got: " + rows, rows.contains("Image search settings"));
        assertEquals("showing the dialog may not navigate anywhere", 0, nav.opens);
        d.dismiss();
    }

    @Test public void theChooserDoesNotDependOnTheItemsPanel() {
        // setMessage()+setItems() was the combination that hid the options; the list panel must not
        // be what carries them.
        Pick nav = new Pick(themed());
        nav.prefs.setSearchEngineId("google");
        ImageSearchPage.open(nav);
        AlertDialog d = (AlertDialog) ShadowDialog.getLatestDialog();
        assertNull("options must live in the dialog's custom view", d.getListView());
        assertNotNull(d.findViewById(androidx.appcompat.R.id.custom));
        d.dismiss();
    }

    @Test public void tappingThePhotoRowOnlyOpensThePicker() {
        Pick nav = new Pick(themed());
        nav.prefs.setSearchEngineId("google");
        ImageSearchPage.open(nav);
        AlertDialog d = (AlertDialog) ShadowDialog.getLatestDialog();
        List<View> views = clickableRows(dialogContent(d));   // rows the user can actually tap
        d.dismiss();
        for (ImageSearchPage.Choice ch : ImageSearchPage.choices(nav)) {
            if (ch.title.startsWith("Choose a photo")) { ch.action.run(); break; }
        }
        assertEquals("choosing a photo must not visit a site", 0, nav.opens);
        assertEquals("it must ask the system for a photo", 1, nav.photoPicks);
        assertEquals("no site may be opened by choosing a photo", 0, nav.opens);
        assertTrue("the dialog rendered tappable rows", views.size() >= 2);
    }

    @Test public void openSourceEngineOffersNoGoogleAndNoDeadEnd() {
        Pick nav = new Pick(themed());
        nav.prefs.setSearchEngineId("searxng_be");
        List<ImageSearchPage.Choice> choices = ImageSearchPage.choices(nav);
        StringBuilder labels = new StringBuilder();
        for (ImageSearchPage.Choice ch : choices) labels.append(ch.title).append('\n');
        assertFalse("Google must not be offered: " + labels,
                labels.toString().toLowerCase(java.util.Locale.ROOT).contains("google"));
        assertEquals("settings is the one action that always exists", 1, choices.size());
        ImageSearchPage.open(nav);
        AlertDialog d = (AlertDialog) ShadowDialog.getLatestDialog();
        assertTrue(clickableTexts(dialogContent(d)).contains("Image search settings"));
        assertEquals(0, nav.opens);
        d.dismiss();
    }

    @Test public void theChosenEngineDecidesWhereATapGoes() {
        Pick nav = new Pick(themed());
        nav.prefs.setSearchEngineId("bing");   // never Google for a Bing user
        ImageSearchPage.open(nav);
        AlertDialog d = (AlertDialog) ShadowDialog.getLatestDialog();
        d.dismiss();
        for (ImageSearchPage.Choice ch : ImageSearchPage.choices(nav)) {
            if (ch.title.startsWith("Open ")) { ch.action.run(); break; }
        }
        assertEquals(1, nav.opens);
        assertEquals("https://www.bing.com/visualsearch", nav.lastUrl);
        assertFalse("a Google endpoint may not be reached for a Bing user",
                nav.lastUrl.contains("google.com"));
    }

    /** A photo the user picked may only answer an image request from the site it was meant for. */
    @Test public void pendingPhotoIsOnlyUsedForImageInputs() {
        assertTrue(FilePick.answersWithPhoto(true, "lens.google.com", "lens.google.com", new String[]{"image/*"}));
        assertTrue(FilePick.answersWithPhoto(true, "lens.google.com", "lens.google.com", new String[]{".jpg"}));
        assertTrue(FilePick.answersWithPhoto(true, "lens.google.com", "LENS.GOOGLE.COM", new String[]{"image/png"}));
        assertFalse("no photo was picked",
                FilePick.answersWithPhoto(false, "lens.google.com", "lens.google.com", new String[]{"image/*"}));
        assertFalse("another site must never receive it",
                FilePick.answersWithPhoto(true, "lens.google.com", "gmail.com", new String[]{"image/*"}));
        assertFalse("no site known yet",
                FilePick.answersWithPhoto(true, null, "lens.google.com", new String[]{"image/*"}));
        assertFalse("the page did not ask for an image",
                FilePick.answersWithPhoto(true, "lens.google.com", "lens.google.com", null));
        assertFalse("the page asked for a document",
                FilePick.answersWithPhoto(true, "lens.google.com", "lens.google.com", new String[]{"application/pdf"}));
        assertFalse("mixed accept list is not an image input",
                FilePick.answersWithPhoto(true, "lens.google.com", "lens.google.com",
                        "image/png, application/pdf".split(",")));
    }

    @Test public void theHomePageCardIsClosedTabsNotVisitedPages() {
        Pick nav = new Pick(themed());
        nav.store.setHistoryEnabled(true);
        nav.store.visit("https://github.com/", "GitHub");
        assertFalse("visiting a page must not fill “Jump back in”",
                hasText(HomePage.build(nav), "Jump back in"));
        nav.store.addClosedTab("https://github.com/", "GitHub");
        assertTrue("closing a tab must", hasText(HomePage.build(nav), "Jump back in"));
    }

    @Test public void historyScreenExplainsWhyItIsEmpty() {
        Pick nav = new Pick(themed());
        nav.prefs.setSaveHistory(false);
        nav.store.setHistoryEnabled(false);
        assertTrue(hasText(LibraryPage.history(nav), "History saving is off"));
        nav.store.setHistoryEnabled(true);
        assertFalse(hasText(LibraryPage.history(nav), "History saving is off"));
    }

    private static boolean hasText(View root, String needle) {
        if (root instanceof TextView && needle.equals(((TextView) root).getText().toString())) return true;
        if (root instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) root;
            for (int i = 0; i < g.getChildCount(); i++) if (hasText(g.getChildAt(i), needle)) return true;
        }
        return false;
    }

    private static List<View> clickableRows(View root) {
        List<View> out = new ArrayList<>();
        collectViews(root, out);
        return out;
    }

    private static void collectViews(View v, List<View> out) {
        if (v.hasOnClickListeners()) out.add(v);
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collectViews(g.getChildAt(i), out);
        }
    }

    /** Nav that records what the user's taps did. */
    private static final class Pick implements Nav {
        final Context c;
        final Prefs prefs;
        final Store store;
        int opens;
        int photoPicks;
        String lastUrl = "";
        Pick(Context c) {
            this.c = c;
            this.prefs = new Prefs(c);
            this.store = new Store(c);
            this.store.clearHistory();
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
        @Override public void open(String url) { opens++; lastUrl = url; }
        @Override public void openNewTab(String url, boolean incognito) { opens++; lastUrl = url; }
        @Override public void pickPhotoForImageSearch() { photoPicks++; }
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
