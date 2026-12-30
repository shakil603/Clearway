package app.clearway.shield.core;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.*;

/**
 * The DNS list has to block a domain and its subdomains, obey the user's own exceptions, and never
 * match on something as broad as a TLD — a false positive at DNS level breaks the domain in every
 * app on the device, not just in a page.
 */
public class DnsBlocklistTest {

    private static DnsBlocklist of(String... lines) throws Exception {
        DnsBlocklist b = new DnsBlocklist();
        b.load(new ByteArrayInputStream(String.join("\n", lines).getBytes(StandardCharsets.UTF_8)));
        return b;
    }

    private static String repeat(String s, int n) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < n; i++) b.append(s);
        return b.toString();
    }

    @Test public void parsesListFilesAndIgnoresJunk() throws Exception {
        DnsBlocklist b = of("# generated header", "", "   ", "ads.doubleclick.net",
                "TRACKER.EXAMPLE.", "||tracker.example.net^", "not a domain", "http://x.test/y",
                repeat("a", 300) + ".test");
        assertEquals("one hostname per line, lower-cased", 2, b.size());
        assertEquals("rule syntax, prose, URLs, oversized lines: rejected, not guessed",
                4, b.rejectedLines());
        assertFalse(b.isEmpty());
        assertTrue(b.isBlocked("cdn.ads.doubleclick.net"));
    }

    @Test public void blocksTheDomainAndEverythingBelowIt() throws Exception {
        DnsBlocklist b = of("ads.doubleclick.net");
        assertTrue(b.isBlocked("ads.doubleclick.net"));
        assertTrue(b.isBlocked("x.ads.doubleclick.net"));
        assertTrue(b.isBlocked("ADS.DOUBLECLICK.NET."));
        assertFalse("a parent domain is a different host", b.isBlocked("doubleclick.net"));
        assertFalse(b.isBlocked("other.test"));
    }

    @Test public void aSuffixLookalikeIsNotAMatch() throws Exception {
        DnsBlocklist b = of("ads.test");
        assertTrue(b.isBlocked("ads.test"));
        assertFalse("ads.test.evil.example is somebody else's domain",
                b.isBlocked("ads.test.evil.example"));
        assertFalse(b.isBlocked("notads.test"));
    }

    @Test public void aBareTldIsNeverAKey() throws Exception {
        DnsBlocklist b = of("com", "net", "test");
        assertEquals(0, b.size());
        assertFalse(b.isBlocked("anything.com"));
    }

    @Test public void userExceptionsBeatTheList() throws Exception {
        DnsBlocklist b = of("ads.test", "cdn.test", "deep.marketing.test");
        b.allow(Arrays.asList("@@||ads.test^", " CDN.TEST/path"));
        assertEquals("the exceptions are remembered in sort order",
                Arrays.asList("ads.test", "cdn.test"), b.allowlist());
        assertFalse(b.isBlocked("ads.test"));
        assertFalse("an exception covers subdomains, as a block does", b.isBlocked("x.ads.test"));
        assertFalse(b.isBlocked("cdn.test"));
        assertTrue("and nothing else", b.isBlocked("deep.marketing.test"));
        assertEquals("two of the three listed domains are cancelled out", 2, b.blockedAllowed());
        assertTrue(b.allowed("ads.test"));
        assertFalse(b.allowed("deep.marketing.test"));
    }

    @Test public void anExceptionAppliedToTheListLaterStillSkips() throws Exception {
        DnsBlocklist b = new DnsBlocklist();
        b.allow(Collections.singletonList("login.tracker.example"));
        b.load(new ByteArrayInputStream(
                "tracker.example\nlogin.tracker.example\n".getBytes(StandardCharsets.UTF_8)));
        assertEquals("the excepted name never enters the set", 1, b.size());
        assertFalse(b.isBlocked("login.tracker.example"));
        assertTrue(b.isBlocked("apps.tracker.example"));
    }

    @Test public void theMostRecentUserActionWins() throws Exception {
        DnsBlocklist b = of("ads.test");
        assertTrue(b.unblock("ads.test"));
        assertFalse(b.isBlocked("ads.test"));
        assertTrue("tapping it again clears the exception instead of being ignored",
                b.block("ads.test"));
        assertTrue(b.isBlocked("ads.test"));
        assertFalse("a name that is not a host is refused", b.block("||ads.test^/x$third-party!"));
        assertFalse(b.block(""));
        assertFalse(b.block(null));
    }

    @Test public void normalizeRejectsEverythingThatIsNotAPlainHost() {
        assertEquals("a.test", DnsBlocklist.normalize("A.TEST."));
        assertNull(DnsBlocklist.normalize("a.test/path"));
        assertNull(DnsBlocklist.normalize("*.a.test"));
        assertNull(DnsBlocklist.normalize("user@a.test"));
        assertNull(DnsBlocklist.normalize("1.2.3.4"));            // an address is not a domain rule
        assertNull(DnsBlocklist.normalize("a_test.com"));
        assertNull(DnsBlocklist.normalize("-bad.test"));
        assertNull(DnsBlocklist.normalize("xn--80ak6aa92e.c"));   // TLD too short
        assertNull(DnsBlocklist.normalize("a.12"));                // numeric TLD
        assertNull(DnsBlocklist.normalize("||a.test^"));           // rule syntax, after the cut
        assertNull(DnsBlocklist.normalize(null));
        assertNull(DnsBlocklist.normalize(""));
        assertNull("a 64-character label is not a label",
                DnsBlocklist.normalize(repeat("a", 64) + ".test"));
        assertNotNull(DnsBlocklist.normalize(repeat("a", 63) + ".test"));
        assertNull("254 characters is over the wire limit",
                DnsBlocklist.normalize(repeat("abcdefghij.", 26) + "test"));
    }

    @Test public void theUnblockFieldUnderstandsPastedRules() {
        assertEquals("a.test", DnsBlocklist.stripRule("  https://a.test/page "));
        assertEquals("a.test", DnsBlocklist.stripRule("a.test:8080"));
        assertEquals("a.test", DnsBlocklist.stripRule("@@||a.test^$third-party"));
        assertEquals("a.test", DnsBlocklist.stripRule("||user@a.test^"));
        assertEquals("nothing at all yields an empty string, never null",
                "", DnsBlocklist.stripRule(null));
        assertEquals("a.test", DnsBlocklist.normalize(DnsBlocklist.stripRule("||a.test^")));
        assertNull("a comment line is still junk to normalize()",
                DnsBlocklist.normalize(DnsBlocklist.stripRule("# comment")));
    }

    @Test public void anEmptyListBlocksNothing() throws Exception {
        DnsBlocklist b = new DnsBlocklist();
        assertTrue(b.isEmpty());
        assertEquals(0, b.size());
        assertFalse(b.isBlocked("a.test"));
        assertFalse(b.isBlocked(null));
        assertFalse(b.isBlocked(""));
        b.allow(Collections.<String>emptyList());
        assertFalse(b.isBlocked("a.test"));
        assertEquals(0, b.blockedAllowed());
    }
}
