package app.clearway.shield.ui;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.RadioButton;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import app.clearway.shield.R;
import app.clearway.shield.data.SearchEngines;

import static org.junit.Assert.*;

/** Regression: tapping a settings radio (or its row) must persist the choice. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class SearchEngineBugTest {

    private static RadioButton firstRadio(View v) {
        if (v instanceof RadioButton) return (RadioButton) v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                RadioButton r = firstRadio(g.getChildAt(i));
                if (r != null) return r;
            }
        }
        return null;
    }

    private static View clickableParent(View v) {
        while (v != null) {
            if (v.hasOnClickListeners()) return v;
            v = v.getParent() instanceof View ? (View) v.getParent() : null;
        }
        return null;
    }

    private Context themed() {
        return new android.view.ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.AppTheme);
    }

    @Test public void engineRadioDoesNotSwallowRowTap() {
        Context c = themed();
        RenderTest.FakeNav nav = new RenderTest.FakeNav(c);
        nav.prefs().setSearchEngineId("duckduckgo");
        View page = SearchEnginePage.build(nav);
        RadioButton rb = firstRadio(page);
        assertNotNull(rb);
        assertFalse("radio must be a visual indicator, not a tap target", rb.isClickable());
        View row = clickableParent(rb);
        assertNotNull(row);
        row.performClick();
        String first = SearchEngines.byCategory(SearchEngines.CAT_OPEN).get(0).id;
        assertEquals(first, nav.prefs().searchEngineId());
        assertTrue(nav.prefs().searchUrl("test").startsWith(SearchEngines.byId(first).queryUrl.replace("%s", "")));
    }

    @Test public void themeRadioDoesNotSwallowRowTap() {
        Context c = themed();
        RenderTest.FakeNav nav = new RenderTest.FakeNav(c);
        nav.prefs().setTheme(0);
        View page = SettingsPage.theme(nav);
        RadioButton rb = firstRadio(page);
        assertNotNull(rb);
        assertFalse(rb.isClickable());
        View row = clickableParent(rb);
        assertNotNull(row);
        row.performClick();
        assertEquals(0, nav.prefs().theme());
    }

    @Test public void errorPageQueryExtraction() {
        assertEquals("hello world", ErrorPage.searchQuery("https://searx.be/search?q=hello+world"));
        assertEquals("café", ErrorPage.searchQuery("https://metager.org/meta/meta.ger3?eingabe=caf%C3%A9"));
        assertNull(ErrorPage.searchQuery("https://example.com/page"));
    }

    @Test public void legacyNumericEngineMigrates() {
        Context c = themed();
        c.getSharedPreferences("shield", Context.MODE_PRIVATE).edit().putInt("search_engine", 3).apply();
        RenderTest.FakeNav nav = new RenderTest.FakeNav(c);
        assertEquals("startpage", nav.prefs().searchEngineId());
        assertTrue(nav.prefs().searchUrl("x").contains("startpage.com"));
    }
}
