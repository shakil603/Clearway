package app.clearway.shield.data;

import android.content.Context;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.List;

import app.clearway.shield.data.Prefs;
import app.clearway.shield.data.Store;

import static org.junit.Assert.*;

/**
 * Visited pages must never be stored without the user asking. Before 1.3.2 every page finished
 * loading was written to history, which is where the "Jump back in" card and the address-bar
 * entries the user never saved came from.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class PrivacyConsentTest {

    private Context c;
    private Prefs prefs;
    private Store store;

    @Before public void setUp() {
        c = RuntimeEnvironment.getApplication();
        prefs = new Prefs(c);
        store = new Store(c);
        store.clearHistory();
    }

    @Test public void theStoreIsFailClosedUntilTheActivityHandsItThePreference() {
        assertTrue("history is saved by default, as in Chrome", prefs.saveHistory());
        assertFalse("a Store nobody configured records nothing", store.historyEnabled());
        store.visit("https://github.com/", "GitHub");
        store.visit("https://news.ycombinator.com/", "Hacker News");
        assertTrue(store.history().isEmpty());
        assertTrue("the address bar may not suggest unsaved pages",
                store.search("git", 8).isEmpty());
    }

    @Test public void visitsAreKeptOnlyOnceTheUserTurnsThemOn() {
        store.setHistoryEnabled(true);
        store.visit("https://github.com/", "GitHub");
        List<Store.Entry> h = store.history();
        assertEquals(1, h.size());
        assertEquals("https://github.com/", h.get(0).url);
        assertFalse(store.search("git", 8).isEmpty());
    }

    @Test public void challengeAndInterstitialPagesAreNeverSaved() {
        store.setHistoryEnabled(true);
        // Google's CAPTCHA interstitial showed up as a saved entry in the omnibox.
        store.visit("https://www.google.com/sorry/index?continue=https://www.google.com/", "https://www.google.com/sorry/index?continue=...");
        store.visit("https://accounts.google.com/signin/challenge/please-sign-in", "Sign in");
        store.visit("https://site.test/captcha/check", "Captcha");
        store.visit("about:blank", "about:blank");
        store.visit("blob:https://site.test/6b2c", "blob");
        store.visit("data:text/html,<h1>x</h1>", "data");
        store.visit("file:///sdcard/Download/a.pdf", "file");
        store.visit("", "");
        store.visit(null, null);
        assertTrue("no page the user did not mean to visit may be recorded", store.history().isEmpty());
        assertTrue(Store.isNoise("https://www.google.com/sorry/index?continue=x"));
        assertFalse(Store.isNoise("https://github.com/"));
    }

    @Test public void bookmarksAreAlwaysOfferedBecauseTheUserSavedThem() {
        store.addBookmark("https://wikipedia.org/wiki/Clearway", "Clearway");
        assertTrue(store.history().isEmpty());
        List<Store.Entry> hits = store.search("clearway", 8);
        assertEquals(1, hits.size());
        assertEquals("https://wikipedia.org/wiki/Clearway", hits.get(0).url);
    }

    @Test public void turningHistoryOffDoesNotDeleteRowsTheUserKept() {
        store.setHistoryEnabled(true);
        store.visit("https://a.test/", "A");
        store.visit("https://b.test/", "B");
        assertEquals(2, store.history().size());
        store.setHistoryEnabled(false);
        assertTrue(store.history().isEmpty());
        store.setHistoryEnabled(true);
        assertEquals("switching off is a filter, not a wipe", 2, store.history().size());
    }

    @Test public void deletingOneRowLeavesTheOthers() {
        // History() is empty while saving is off; removing a row there must not save that empty
        // list back over the real one.
        store.setHistoryEnabled(true);
        store.visit("https://a.test/", "A");
        store.visit("https://b.test/", "B");
        store.setHistoryEnabled(false);
        store.removeHistory("https://a.test/");
        store.setHistoryEnabled(true);
        List<Store.Entry> left = store.history();
        assertEquals(1, left.size());
        assertEquals("https://b.test/", left.get(0).url);
    }

    @Test public void clearHistoryIsTheOnlyBulkRemoval() {
        store.setHistoryEnabled(true);
        store.visit("https://a.test/", "A");
        store.clearHistory();
        assertTrue(store.history().isEmpty());
    }

    @Test public void closedTabRowsAreCappedDedupedAndDismissible() {
        for (int i = 0; i < 30; i++) store.addClosedTab("https://site.test/" + i, "T" + i);
        assertEquals("Jump back in must not grow forever", 25, store.closedTabs().size());
        store.addClosedTab("https://site.test/29", "T29 again");
        assertEquals("the same page moves to the front instead of doubling up",
                1, store.closedTabs().stream().filter(e -> e.url.endsWith("/29")).count());
        assertEquals("https://site.test/29", store.closedTabs().get(0).url);
        store.removeClosedTab("https://site.test/29");
        assertEquals(24, store.closedTabs().size());
        store.clearClosedTabs();
        assertTrue(store.closedTabs().isEmpty());
    }

    @Test public void hasHistoryMatchesThePageNotTheQueryString() {
        store.setHistoryEnabled(true);
        store.visit("https://site.test/a?ref=1", "A");
        assertTrue(store.hasHistory("https://site.test/a?ref=2"));   // same page, other referrer
        assertFalse(store.hasHistory("https://site.test/b"));
        assertFalse(store.hasHistory("https://other.test/a"));
    }
}
