package app.clearway.shield.ui;

import android.content.Context;
import android.content.res.AssetManager;
import android.view.View;

import org.json.JSONObject;

import java.io.InputStream;

import app.clearway.shield.R;

/**
 * Which filter lists the blocking engine actually uses, with live toggles.
 *
 * The payload is compiled once at build time and every rule carries the id of the list it
 * came from, so turning a list off is a match-time check — no re-parsing of the ~35 MB
 * payload, and it takes effect on the next navigation.
 */
public final class FilterListsPage {
    private FilterListsPage() {}

    private static JSONObject cached;

    /** manifest.json written by tools/compile-rules.mjs (small, safe to read on the UI thread). */
    public static JSONObject manifest(Context c) {
        if (cached != null) return cached;
        try (InputStream in = c.getAssets().open("rules/manifest.json")) {
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            cached = new JSONObject(bo.toString("UTF-8"));
        } catch (Exception e) {
            cached = new JSONObject();
        }
        return cached;
    }

    public static View build(Nav nav) {
        Context c = nav.ctx();
        Pages.Page p = Pages.create(nav, "Filter lists", false, null);
        JSONObject m = manifest(c);
        JSONObject counts = m.optJSONObject("counts");
        JSONObject stats = m.optJSONObject("stats");
        if (counts != null) {
            Pages.note(p, c, "Compiled payload: " + fmt(counts.optInt("network")) + " network rules, "
                    + fmt(counts.optInt("cosmetic")) + " cosmetic rules, "
                    + fmt(counts.optInt("scriptlets")) + " scriptlet rules ("
                    + counts.optInt("scriptletFunctions") + " scriptlet functions). "
                    + (stats != null ? fmt(stats.optInt("duplicateRules"))
                            + " duplicate rules were dropped so lists can overlap freely, and "
                            + fmt(stats.optInt("unsupportedOptionRules"))
                            + " rules were refused because they need options this engine does not"
                            + " implement (app-scoped rules, header rewriting, $csp, $replace)." : ""));
        }
        org.json.JSONArray filters = m.optJSONArray("filters");
        if (filters == null || filters.length() == 0) {
            Pages.empty(c, p.body, "Rule manifest is missing — the lists above cannot be tuned.");
            return p.root;
        }
        Pages.section(p, c, "On = rules from that list are applied");
        for (int i = 0; i < filters.length(); i++) {
            JSONObject f = filters.optJSONObject(i);
            if (f == null) continue;
            final int id = f.optInt("id");
            String name = f.optString("name");
            StringBuilder sub = new StringBuilder();
            sub.append(fmt(f.optInt("emitted"))).append(" rules");
            String v = f.optString("version", "");
            if (!v.isEmpty()) sub.append(" · v").append(v);
            if (v.isEmpty()) {
                // uBlock's lists carry no "! Version:" header, so the date they were bundled
                // is shown instead - and its license URL would only wrap onto three lines here.
                String d = m.optString("generatedAt", "");
                if (d.length() >= 10) sub.append(" · bundled ").append(d, 0, 10);
            }
            Pages.toggle(p, c, R.drawable.ic_shield, name, sub.toString(),
                    !nav.prefs().disabledFilterLists().contains(id), (b, on) -> {
                        nav.prefs().setFilterListEnabled(id, on);
                        nav.applyFilterLists();
                        nav.toast(on ? "Enabled " + name : "Disabled " + name);
                        nav.refreshHome();
                    });
        }
        Pages.row(p, c, R.drawable.ic_refresh, "Reset to defaults",
                "AdGuard + EasyList + EasyPrivacy on, uBlock supplements off", v -> {
                    nav.prefs().resetFilterLists();
                    nav.applyFilterLists();
                    nav.toast("Filter lists reset");
                    nav.pop();
                    nav.push(build(nav));
                });
        Pages.note(p, c, "AdGuard Base is built from EasyList plus AdGuard's own rules; EasyList and "
                + "EasyPrivacy are listed on top of it because most of their unique rules are not in "
                + "the optimized AdGuard build. uBlock's own lists stay available but are off by "
                + "default: they add little ad blocking on top of the above, while \"Unbreak\" only "
                + "contains rules that fix sites and \"Badware risks\" blocks malware domains. Turning "
                + "everything off leaves the built-in popup and redirect guards working.");
        return p.root;
    }

    private static String fmt(int n) {
        return String.format(java.util.Locale.US, "%,d", n);
    }
}
