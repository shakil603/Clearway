package app.clearway.shield;

import org.junit.Test;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.FileInputStream;

import app.clearway.shield.core.FilterEngine;
import app.clearway.shield.core.RequestTypes;

/** Diagnostic: do the bundled filter lists block search engine navigations? */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class SearchDiagnosticTest {

static final String[] EASY_PRIVACY_ONLY = { "00px.net", "0emm.com", "0stats.com", "100widgets.com", "103bees.com", "105app.com", "123-counter.de", "123compteur.com", "123count.com", "123stat.com", "15gifts.com", "18wosx.ru", "1bliq.io", "1dmp.io", "1epc8o1tg9zz.com", "1freecounter.com", "1pel.com", "1win.com", "206solutions.com", "247-inc.com", "247ilabs.com", "24counter.com", "24log.com", "24log.de" };

    static final String[] EASY_LIST_ONLY = { "000491b06a.com", "0017c6c37c.com", "00427011ae.com", "00609c257b.com", "009f45b51c.com", "00a39e6dfd.com", "00a4722597.com", "01168nl.com", "015ea24446.com", "0213499675.com", "02228640b9.com", "0246cba9d4.com", "0256d2ea99.com", "02e4a0ea60.com", "02e8b93f0e.com", "030363cc95.com", "033586410b.com", "0339586393.com", "0359d12a54.com", "03850de51d.com", "03h6fpes.xyz", "048f3c0516.com", "050393f4ec.com", "05086715f4.com" };

    @Test public void checkSearchUrlsAgainstFilters() throws Exception {
        FilterEngine e = new FilterEngine();
        String base = new java.io.File("src/main/assets").exists() ? "src/main/assets/" : "app/src/main/assets/";
        long t0 = System.nanoTime();
        e.load(new FileInputStream(base + "rules/network.json"),
               new FileInputStream(base + "rules/cosmetic.json"),
               new FileInputStream(base + "rules/scriptlets.json"),
               new FileInputStream(base + "public_suffix_list.dat"));
        long ms = (System.nanoTime() - t0) / 1000000;
        System.out.println("DIAG ready=" + e.isReady() + " network=" + e.networkCount() + " err=" + e.loadError());
        assertTrue("filter engine failed to load: " + e.loadError(), e.isReady());
        assertTrue("expected the full payload, got " + e.networkCount(), e.networkCount() > 120000);
        String[][] cases = {
            {"https://www.google.com/search?q=hello", ""},
            {"https://duckduckgo.com/?q=hello", ""},
            {"https://www.bing.com/search?q=hello", ""},
            {"https://www.startpage.com/sp/search?query=hello", ""},
            {"https://search.marginalia.nu/search?query=hello", ""},
            {"https://metager.org/meta/meta.ger3?eingabe=hello", ""},
            {"https://searx.be/search?q=hello", ""},
            {"https://www.google.com/search?q=hello", "https://www.google.com/"},
            {"https://duckduckgo.com/?q=hello", "https://duckduckgo.com/"},
        };
        for (String[] c : cases) {
            FilterEngine.Decision d = e.match(c[0], c[1], RequestTypes.DOCUMENT, false);
            System.out.println("DIAG " + (d.blocked ? "BLOCKED" : "allow  ") + " " + c[0]
                + " from='" + c[1] + "'" + (d.blocked ? " rule=" + d.rule : ""));
            assertFalse("search navigation blocked: " + c[0] + " rule=" + d.rule, d.blocked);
        }
        // Coverage the payload did not have before EasyList and EasyPrivacy were compiled in.
        // Every host below appears in the shipped payload ONLY through those two lists, and no
        // allowlist mentions it - so a block proves the new sources are actually applied.
        int epBlocked = 0; String epHost = null;
        for (String h : EASY_PRIVACY_ONLY) {
            if (e.match("https://" + h + "/p.gif", "https://site.example/", RequestTypes.IMAGE, false).blocked) {
                epBlocked++; if (epHost == null) epHost = h;
            }
        }
        int elBlocked = 0; String elHost = null;
        for (String h : EASY_LIST_ONLY) {
            if (e.match("https://" + h + "/a.js", "https://site.example/", RequestTypes.SCRIPT, false).blocked) {
                elBlocked++; if (elHost == null) elHost = h;
            }
        }
        System.out.println("DIAG new-list coverage easyprivacy=" + epBlocked + "/" + EASY_PRIVACY_ONLY.length
                + " easylist=" + elBlocked + "/" + EASY_LIST_ONLY.length
                + " rejectedUniversalAllows=" + e.rejectedUniversalAllows());
        assertTrue("EasyPrivacy rules are not being applied (" + epBlocked + " of 24)", epBlocked >= 22);
        assertTrue("EasyList rules are not being applied (" + elBlocked + " of 24)", elBlocked >= 22);
        // Regression guard: four app-scoped allow rules (`@@*$app=...`) once compiled into
        // "allow every request" and silently disabled the entire payload. Nothing of that
        // shape may survive, and the flagship ad domains must block.
        assertEquals("payload contains an unconditional allowlist rule", 0, e.rejectedUniversalAllows());
        for (String ad : new String[]{"https://ad.doubleclick.net/foo", "https://pagead2.googlesyndication.com/pagead/js/adsbygoogle.js",
                                     "https://adservice.google.com/adsid/integrator.js"}) {
            assertTrue("ad request not blocked: " + ad,
                    e.match(ad, "https://site.example/", RequestTypes.SCRIPT, false).blocked);
        }

        // Per-list switch: turning the owning list off must remove exactly those rules, no re-parse.
        java.util.Set<Integer> off = new java.util.HashSet<>();
        off.add(202);
        e.setDisabledFilters(off);
        assertFalse("disabled EasyPrivacy rule still blocking",
                e.match("https://" + epHost + "/p.gif", "https://site.example/", RequestTypes.IMAGE, false).blocked);
        assertTrue("EasyList rule must be untouched by switching EasyPrivacy off",
                e.match("https://" + elHost + "/a.js", "https://site.example/", RequestTypes.SCRIPT, false).blocked);
        e.setDisabledFilters(null);
        assertTrue("re-enabling must restore the rule",
                e.match("https://" + epHost + "/p.gif", "https://site.example/", RequestTypes.IMAGE, false).blocked);
        System.out.println("DIAG load_ms=" + ms + " network=" + e.networkCount()
                + " cosmetic=" + e.cosmeticCount() + " scriptlets=" + e.scriptletCount()
                + " heapMB=" + (Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) / 1048576);

        // subresources that a search page needs
        String[] sub = {
            "https://www.google.com/xjs/_/js/k=xjs.s.en_US.abc.js",
            "https://duckduckgo.com/dist/bundle.js",
            "https://www.google.com/gen_204?atyp=i",
            "https://www.bing.com/rp/abc.js",
        };
        for (String u : sub) {
            FilterEngine.Decision d = e.match(u, "https://www.google.com/search?q=x", RequestTypes.SCRIPT, false);
            System.out.println("DIAG sub " + (d.blocked ? "BLOCKED" : "allow  ") + " " + u);
        }
    }
}
