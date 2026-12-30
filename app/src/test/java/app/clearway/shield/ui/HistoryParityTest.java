package app.clearway.shield.ui;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.List;

import app.clearway.shield.R;
import app.clearway.shield.data.Store;

import static org.junit.Assert.*;

/**
 * Chrome parity for history, the part that was wrong in 1.3.2.
 *
 * The complaint was "Jump back in saves things I never saved". The fix is not to stop recording
 * history — Chrome records it and the user expects it — it is (a) never recording pages the user
 * did not choose (challenge pages, non-web URLs), (b) putting recently *closed tabs* in
 * "Jump back in" instead of raw history, exactly like Chrome, and (c) making every entry
 * removable on its own.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class HistoryParityTest {

    private static Context themed() {
        return new android.view.ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.AppTheme);
    }

    private static boolean hasText(View root, String needle) {
        if (root == null) return false;
        if (root instanceof TextView && needle.equals(((TextView) root).getText().toString())) return true;
        if (root instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) root;
            for (int i = 0; i < g.getChildCount(); i++) if (hasText(g.getChildAt(i), needle)) return true;
        }
        return false;
    }

    private static View findClickable(View root, String description) {
        if (root == null) return null;
        if (description.equals(root.getContentDescription())) return root;
        if (root instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) root;
            for (int i = 0; i < g.getChildCount(); i++) {
                View hit = findClickable(g.getChildAt(i), description);
                if (hit != null) return hit;
            }
        }
        return null;
    }

    // ---------------------------------------------------------------- Jump back in
    @Test public void visitedPagesAloneNeverCreateTheCard() {
        TestNav nav = new TestNav(themed());
        nav.clear();
        nav.store.visit("https://github.com/", "GitHub");
        nav.store.visit("https://news.ycombinator.com/", "Hacker News");
        assertFalse("history rows must not be listed as “Jump back in”",
                hasText(HomePage.build(nav), "Jump back in"));
    }

    @Test public void closingATabIsWhatPutsARowInTheCard() {
        TestNav nav = new TestNav(themed());
        nav.clear();
        nav.store.addClosedTab("https://github.com/Clearway", "Clearway");
        assertTrue(hasText(HomePage.build(nav), "Jump back in"));
        List<Store.Entry> l = nav.store().closedTabs();
        assertEquals(1, l.size());
        assertEquals("https://github.com/Clearway", l.get(0).url);
    }

    @Test public void everyRowCanBeThrownAwayOnItsOwn() {
        TestNav nav = new TestNav(themed());
        nav.clear();
        nav.store.addClosedTab("https://a.test/", "A");
        nav.store.addClosedTab("https://b.test/", "B");
        View home = HomePage.build(nav);
        View x = findClickable(home, "Remove from Jump back in");
        assertNotNull("each row needs its own remove button", x);
        x.performClick();                       // the X of the top row (b, closed last)
        List<Store.Entry> left = nav.store.closedTabs();
        assertEquals("removing one row must leave the other", 1, left.size());
        assertEquals("https://a.test/", left.get(0).url);
        for (Store.Entry e : left) assertNotEquals("https://b.test/", e.url);
        assertTrue("the card stays while a row remains", hasText(HomePage.build(nav), "Jump back in"));
        nav.store.removeClosedTab("https://a.test/");
        assertFalse(hasText(HomePage.build(nav), "Jump back in"));
    }

    @Test public void tappingARowReopensThePageItCameFrom() {
        TestNav nav = new TestNav(themed());
        nav.clear();
        nav.store.addClosedTab("https://a.test/keep", "A");
        View row = HomePage.entryRow(nav, nav.store.closedTabs().get(0), () -> { });
        row.performClick();
        assertEquals(1, nav.opens);
        assertEquals("https://a.test/keep", nav.lastUrl);
    }

    @Test public void challengePagesNeverBecomeRows() {
        TestNav nav = new TestNav(themed());
        nav.clear();
        nav.store.addClosedTab("https://www.google.com/sorry/index?continue=x", "sorry");
        nav.store.addClosedTab("about:blank", "blank");
        nav.store.addClosedTab(null, null);
        assertTrue(nav.store.closedTabs().isEmpty());
    }

    // ---------------------------------------------------------------- deletion of anything
    @Test public void longPressOnASuggestionOffersOnlyWhatApplies() {
        assertEquals(java.util.Arrays.asList("Remove from history"),
                Omnibox.removalActions(false, true));
        assertEquals(java.util.Arrays.asList("Remove from history", "Remove bookmark"),
                Omnibox.removalActions(true, true));
        assertEquals(java.util.Arrays.asList("Remove bookmark"),
                Omnibox.removalActions(true, false));
        assertTrue("a network suggestion the user never saved has nothing to delete",
                Omnibox.removalActions(false, false).isEmpty());
    }

    @Test public void removingASuggestionLeavesTheBookmarkAndOtherRows() {
        TestNav nav = new TestNav(themed());
        nav.clear();
        nav.store.visit("https://a.test/", "A");
        nav.store.visit("https://b.test/", "B");
        nav.store.addBookmark("https://a.test/", "A");
        Store.Entry a = nav.store.history().get(0);
        assertEquals("https://b.test/", a.url);
        a = new Store.Entry("https://a.test/", "A", System.currentTimeMillis(), 1);
        assertTrue(Omnibox.applyRemoval(nav, a, "Remove from history"));
        assertEquals("the other page is untouched", 1, nav.store.history().size());
        assertEquals("https://b.test/", nav.store.history().get(0).url);
        assertTrue("the bookmark survives, the user put it there", nav.store.isBookmarked("https://a.test/"));
        assertEquals("Suggestion removed", nav.lastToast);
        assertFalse("an unknown action changes nothing",
                Omnibox.applyRemoval(nav, a, "Do nothing"));
    }

    @Test public void removingABookmarkLeavesHistoryAndOtherBookmarks() {
        TestNav nav = new TestNav(themed());
        nav.clear();
        nav.store.visit("https://a.test/", "A");
        nav.store.addBookmark("https://a.test/", "A");
        nav.store.addBookmark("https://c.test/", "C");
        Store.Entry a = new Store.Entry("https://a.test/", "A", System.currentTimeMillis(), 1);
        assertTrue(Omnibox.applyRemoval(nav, a, "Remove bookmark"));
        assertFalse(nav.store.isBookmarked("https://a.test/"));
        assertTrue(nav.store.isBookmarked("https://c.test/"));
        assertEquals("history is a separate thing", 1, nav.store.history().size());
    }

    @Test public void theHistoryScreenStillDeletesOneRowAtATime() {
        TestNav nav = new TestNav(themed());
        nav.clear();
        nav.store.visit("https://a.test/", "A");
        nav.store.visit("https://b.test/", "B");
        View page = LibraryPage.history(nav);
        assertNotNull(findClickable(page, "Remove from history"));
    }

    // ---------------------------------------------------------------- the switch
    @Test public void historyIsSavedByDefaultLikeChrome() {
        assertTrue("Clearway must not be quieter about history than Chrome",
                new app.clearway.shield.data.Prefs(RuntimeEnvironment.getApplication()).saveHistory());
    }

    @Test public void switchingHistoryOffKeepsWhatWasSaved() {
        TestNav nav = new TestNav(themed());
        nav.clear();
        nav.store.visit("https://a.test/", "A");
        assertEquals(1, nav.store.history().size());
        nav.prefs.setSaveHistory(false);
        nav.store.setHistoryEnabled(false);
        nav.store.visit("https://b.test/", "B");
        assertTrue("nothing new is recorded", nav.store.history().isEmpty());
        nav.store.setHistoryEnabled(true);
        assertEquals("and what was there is still there, until the user deletes it",
                1, nav.store.history().size());
        assertEquals("https://a.test/", nav.store.history().get(0).url);
    }
}
