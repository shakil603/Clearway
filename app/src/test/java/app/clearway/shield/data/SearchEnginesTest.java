package app.clearway.shield.data;

import org.junit.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.Assert.*;

public class SearchEnginesTest {

    @Test public void idsAreUniqueAndTemplatesValid() {
        Set<String> ids = new HashSet<>();
        for (SearchEngines.Engine e : SearchEngines.all()) {
            assertTrue("duplicate id " + e.id, ids.add(e.id));
            assertTrue(e.id, SearchEngines.isValidTemplate(e.queryUrl));
            assertTrue(e.id, e.queryUrl.contains("%s"));
            assertFalse(e.id, e.host().isEmpty());
            if (e.suggestUrl != null) assertTrue(e.id, e.suggestUrl.contains("%s"));
        }
        assertTrue(ids.size() >= 20);
    }

    @Test public void queryIsUrlEncoded() {
        SearchEngines.Engine e = SearchEngines.byId("google");
        String url = e.search("hello world & café");
        assertTrue(url.contains("hello+world"));
        assertTrue(url.contains("%26"));
        assertFalse(url.contains(" "));
    }

    @Test public void openSourceCategoryIsSubstantial() {
        assertTrue(SearchEngines.byCategory(SearchEngines.CAT_OPEN).size() >= 12);
        assertNotNull(SearchEngines.byId("searxng_be"));
        assertNotNull(SearchEngines.byId("metager"));
        assertNotNull(SearchEngines.byId("marginalia"));
        assertNotNull(SearchEngines.byId("yacy"));
        assertNotNull(SearchEngines.byId("whoogle"));
        assertNotNull(SearchEngines.byId("librey"));
    }

    @Test public void customTemplateNormalization() {
        assertEquals("https://example.com/search?q=%s", SearchEngines.normalizeTemplate("example.com/search"));
        assertEquals("https://example.com/?q=%s", SearchEngines.normalizeTemplate("https://example.com/"));
        assertEquals("http://localhost:8080/search?q=%s",
                SearchEngines.normalizeTemplate("http://localhost:8080/search?q=%s"));
        assertNull(SearchEngines.normalizeTemplate(""));
        assertNull(SearchEngines.normalizeTemplate("javascript:alert(1)"));
        assertNull(SearchEngines.normalizeTemplate("ftp://example.com/%s"));
        SearchEngines.Engine custom = SearchEngines.custom("My", "example.com/s?q=%s", null);
        assertEquals("My", custom.name);
        assertTrue(custom.search("a b").startsWith("https://example.com/s?q=a+b"));
    }

    @Test public void invalidCustomFallsBack() {
        SearchEngines.Engine e = SearchEngines.custom("bad", "not a url", null);
        assertEquals(SearchEngines.fallback().id, e.id);
    }


}
