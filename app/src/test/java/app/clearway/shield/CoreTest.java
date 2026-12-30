package app.clearway.shield;

import app.clearway.shield.core.AbpPattern;
import app.clearway.shield.core.NavigationPolicy;
import app.clearway.shield.core.PublicSuffixList;
import app.clearway.shield.core.RequestTypes;
import app.clearway.shield.core.Urls;
import org.junit.Test;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import static org.junit.Assert.*;

public class CoreTest {
    @Test public void hostAnchorMatchesSubdomains() {
        AbpPattern p = new AbpPattern("||ads.example^", false, false);
        assertTrue(p.matches("https://ads.example/x.js"));
        assertTrue(p.matches("https://sub.ads.example/x.js"));
        assertFalse(p.matches("https://notads.example/x.js"));
        assertFalse(p.matches("https://ads.example.evil.com/x.js"));
    }
    @Test public void wildcardAndSeparator() {
        AbpPattern p = new AbpPattern("/banner/*/ad^", false, false);
        assertTrue(p.matches("https://x.com/banner/123/ad?x=1"));
        assertFalse(p.matches("https://x.com/banner/123/ads"));
    }
    @Test public void addressAnchors() {
        assertTrue(new AbpPattern("|https://example.com/", false, false).matches("https://example.com/a"));
        assertFalse(new AbpPattern("|https://example.com/", false, false).matches("https://sub.example.com/a"));
        assertTrue(new AbpPattern("example.com|", false, false).matches("https://example.com"));
    }
    @Test public void regexRule() {
        assertTrue(new AbpPattern("/ads\\d+\\.js/", false, true).matches("https://x.com/ads123.js"));
    }
    @Test public void urlHelpers() {
        assertEquals("example.com", Urls.host("https://Example.com:443/a"));
        assertTrue(Urls.hostMatches("a.b.example.com", "example.com"));
        assertFalse(Urls.hostMatches("example.com.evil.com", "example.com"));
        assertTrue(Urls.isWeb("https://x.com"));
        assertFalse(Urls.isWeb("intent://x"));
    }
    @Test public void requestTypeHeuristic() {
        assertEquals(RequestTypes.SCRIPT, RequestTypes.infer("https://x.com/a.js", false, null));
        assertEquals(RequestTypes.IMAGE, RequestTypes.infer("https://x.com/a.png", false, null));
        assertEquals(RequestTypes.DOCUMENT, RequestTypes.infer("https://x.com/", true, null));
        assertEquals(RequestTypes.STYLESHEET, RequestTypes.infer("https://x.com/a", false, "text/css"));
    }
    @Test public void redirectGuardAllowsUserDownloadChain() {
        long now = 1000L, until = now + NavigationPolicy.USER_WINDOW_MS;
        assertFalse(NavigationPolicy.blockAutomaticRedirect(true, true, false, false, now, until, 3, "https://site.example/"));
        assertTrue(NavigationPolicy.blockAutomaticRedirect(true, true, false, false, until + 1, until, 3, "https://site.example/"));
        assertTrue(NavigationPolicy.blockAutomaticRedirect(true, true, false, false, now, until, NavigationPolicy.MAX_HOPS, "https://site.example/"));
        assertFalse(NavigationPolicy.blockAutomaticRedirect(false, true, false, false, now, 0, 0, "https://site.example/"));
        assertFalse(NavigationPolicy.blockAutomaticRedirect(true, true, true, false, now, 0, 0, "https://site.example/"));
        assertFalse(NavigationPolicy.blockAutomaticRedirect(true, true, false, true, now, 0, 0, "https://site.example/"));
    }
    @Test public void publicSuffix() throws Exception {
        String data = "com\nco.uk\n*.ck\n!www.ck\n";
        PublicSuffixList psl = new PublicSuffixList(new ByteArrayInputStream(data.getBytes(StandardCharsets.UTF_8)));
        assertEquals("example.com", Urls.registrableDomain("a.b.example.com", psl));
        assertEquals("example.co.uk", Urls.registrableDomain("a.example.co.uk", psl));
        assertEquals("www.ck", Urls.registrableDomain("www.ck", psl));
        assertEquals("a.foo.ck", Urls.registrableDomain("a.foo.ck", psl));
        assertTrue(Urls.sameSite("https://a.example.com/x", "https://b.example.com/y", psl));
        assertFalse(Urls.sameSite("https://example.com/x", "https://evil.com/y", psl));
    }
}
