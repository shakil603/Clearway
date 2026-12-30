package app.clearway.shield;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

import app.clearway.shield.core.FilterEngine;
import app.clearway.shield.core.RequestTypes;
import app.clearway.shield.data.Prefs;

import static org.junit.Assert.*;

/**
 * Per-list enable/disable: turning a source off must remove exactly its rules and nothing
 * else, without re-parsing the payload. Uses small synthetic rule sets so the behaviour is
 * checked in isolation, plus the real shipped manifest for the wiring.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class FilterListsTest {

    private static InputStream in(String s) {
        return new ByteArrayInputStream(s.getBytes(StandardCharsets.UTF_8));
    }

    private static FilterEngine engine(Set<Integer> disabled) {
        FilterEngine e = new FilterEngine();
        // Two blocking rules from AdGuard Base (id 2) and two from a uBlock list (id 101),
        // plus cosmetics from each.
        String network = "["
                + net("||ad.example^", 2) + ","
                + net("||tracker.example^", 2) + ","
                + net("||ubo-only.example^", 101) + ","
                + net("||ubo-ad.example^", 101)
                + "]";
        String cosmetic = "["
                + cos(2, ".ag-ad { color: red; }") + ","
                + cos(101, ".ubo-ad { color: blue; }")
                + "]";
        String scriptlets = "[" + cos(101, "") + "]";
        e.load(in(network), in(cosmetic), in(scriptlets), in("com\nnet\norg\n"), disabled);
        return e;
    }

    private static String net(String text, int filterId) {
        return "{\"t\":\"" + text + "\",\"f\":" + filterId + ",\"p\":\"" + text + "\","
                + "\"s\":\"" + text.replace("||", "").replace("^", "") + "\","
                + "\"a\":0,\"i\":0,\"m\":0,\"tp\":0,\"pr\":0,\"rr\":0,\"pop\":0,\"re\":0,\"w\":1}";
    }

    private static String cos(int filterId, String css) {
        return "{\"f\":" + filterId + ",\"a\":0,\"k\":\"c\",\"c\":\"" + css + "\","
                + "\"pd\":[\"site.example\"]}";
    }

    @Test public void allListsOnBlocksEverything() {
        FilterEngine e = engine(Collections.<Integer>emptySet());
        assertTrue(e.isReady());
        assertTrue(e.match("https://ad.example/banner.js", "https://site.example/",
                RequestTypes.SCRIPT, false).blocked);
        assertTrue(e.match("https://ubo-only.example/x.gif", "https://site.example/",
                RequestTypes.IMAGE, false).blocked);
    }

    @Test public void disablingAListRemovesOnlyItsRules() {
        Set<Integer> off = new HashSet<>();
        off.add(101);
        FilterEngine e = engine(off);
        assertTrue("AdGuard rules must keep working",
                e.match("https://ad.example/banner.js", "https://site.example/",
                        RequestTypes.SCRIPT, false).blocked);
        assertFalse("the disabled list's rule must stop applying",
                e.match("https://ubo-only.example/x.gif", "https://site.example/",
                        RequestTypes.IMAGE, false).blocked);
        // ...and it must come back when re-enabled, with no reload of the payload.
        e.setDisabledFilters(Collections.<Integer>emptySet());
        assertTrue(e.match("https://ubo-only.example/x.gif", "https://site.example/",
                RequestTypes.IMAGE, false).blocked);
        e.setDisabledFilters(off);
        assertFalse(e.match("https://ubo-only.example/x.gif", "https://site.example/",
                RequestTypes.IMAGE, false).blocked);
    }

    @Test public void cosmeticsFollowTheirList() {
        FilterEngine on = engine(Collections.<Integer>emptySet());
        FilterEngine.PageRules all = on.pageRules("https://site.example/");
        assertTrue(all.css.contains(".ag-ad { color: red; } { display: none !important; }")
                || cssHas(all, ".ag-ad"));
        assertTrue(cssHas(all, ".ubo-ad"));

        Set<Integer> off = new HashSet<>();
        off.add(101);
        FilterEngine.PageRules pr = engine(off).pageRules("https://site.example/");
        assertTrue("AdGuard cosmetic must stay", cssHas(pr, ".ag-ad"));
        assertFalse("disabled list cosmetic must disappear", cssHas(pr, ".ubo-ad"));
    }

    private static boolean cssHas(FilterEngine.PageRules pr, String needle) {
        for (String s : pr.css) if (s.contains(needle)) return true;
        return false;
    }

    @Test public void defaultsComeFromTheShippedManifest() throws Exception {
        Prefs prefs = new Prefs(RuntimeEnvironment.getApplication());
        // Default per tools/compile-rules.mjs: uBlock's three ad/privacy supplements off.
        assertEquals("[101, 102, 104]", prefs.disabledFilterLists().toString());
        assertFalse(prefs.filtersCustomized());

        JSONObject m = new JSONObject(readAsset("rules/manifest.json"));
        boolean adGuard = false, easyList = false, easyPrivacy = false, ubo = false;
        for (int i = 0; i < m.getJSONArray("filters").length(); i++) {
            JSONObject f = m.getJSONArray("filters").getJSONObject(i);
            int id = f.getInt("id");
            assertTrue("every manifest entry reports its emitted rule count", f.getInt("emitted") > 0);
            assertTrue("every manifest entry records its sha256", f.getString("sha256").length() == 64);
            if (id == 2) { adGuard = true; assertEquals("AdGuard Base filter", f.getString("name")); }
            if (id == 201) { easyList = true; assertEquals("EasyList", f.getString("name")); }
            if (id == 202) { easyPrivacy = true; assertEquals("EasyPrivacy", f.getString("name")); }
            if (id == 101) { ubo = true; assertFalse("uBlock filters default to off", f.getBoolean("defaultEnabled")); }
        }
        assertTrue(adGuard); assertTrue(easyList); assertTrue(easyPrivacy); assertTrue(ubo);
    }

    @Test public void userChoiceRoundTrips() {
        Prefs prefs = new Prefs(RuntimeEnvironment.getApplication());
        prefs.setFilterListEnabled(2, false);
        assertTrue(prefs.disabledFilterLists().contains(2));
        assertTrue(prefs.filtersCustomized());
        prefs.setFilterListEnabled(2, true);
        assertFalse(prefs.disabledFilterLists().contains(2));
        prefs.setFilterListEnabled(101, true);
        assertFalse(prefs.disabledFilterLists().contains(101));
        prefs.resetFilterLists();
        assertEquals("[101, 102, 104]", prefs.disabledFilterLists().toString());
        assertFalse(prefs.filtersCustomized());
    }

    private static String readAsset(String name) throws Exception {
        try (InputStream in = RuntimeEnvironment.getApplication().getAssets().open(name)) {
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            return bo.toString("UTF-8");
        }
    }
}
