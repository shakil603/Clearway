package app.clearway.shield.core;

import android.util.JsonReader;
import org.json.JSONObject;

/** Element-hiding / CSS / scriptlet rule with domain scoping. */
public final class CosmeticRule {
    public int filterId;
    public String[] permittedDomains, restrictedDomains;
    public boolean allow;
    public String kind; // h=hide, c=css
    public String content;
    public String scriptletName;
    public String[] scriptletArgs;

    public CosmeticRule(JSONObject o) {
        filterId = o.optInt("f");
        permittedDomains = arr(o, "pd");
        restrictedDomains = arr(o, "rd");
        allow = o.optInt("a") == 1;
        kind = o.optString("k", "s");
        content = o.optString("c");
        scriptletName = o.optString("n", null);
        org.json.JSONArray g = o.optJSONArray("g");
        if (g != null) {
            scriptletArgs = new String[g.length()];
            for (int i = 0; i < g.length(); i++) scriptletArgs[i] = g.optString(i);
        } else scriptletArgs = new String[0];
    }

    static CosmeticRule read(JsonReader r) throws Exception {
        int f = 0, a = 0;
        String[] pd = null, rd = null, args = null;
        String kind = "s", content = "", name = null;
        r.beginObject();
        while (r.hasNext()) {
            switch (r.nextName()) {
                case "f": f = r.nextInt(); break;
                case "a": a = r.nextInt(); break;
                case "k": kind = r.nextString(); break;
                case "c": content = r.nextString(); break;
                case "n": name = r.nextString(); break;
                case "pd": pd = NetworkRule.stringArray(r); break;
                case "rd": rd = NetworkRule.stringArray(r); break;
                case "g": args = NetworkRule.stringArray(r); break;
                default: r.skipValue(); break;
            }
        }
        r.endObject();
        CosmeticRule rule = new CosmeticRule();
        rule.filterId = f; rule.allow = a == 1; rule.kind = kind; rule.content = content;
        rule.permittedDomains = pd; rule.restrictedDomains = rd; rule.scriptletName = name;
        rule.scriptletArgs = args == null ? new String[0] : args;
        return rule;
    }

    private CosmeticRule() {}

    private static String[] arr(JSONObject o, String k) {
        org.json.JSONArray a = o.optJSONArray(k);
        if (a == null) return null;
        String[] r = new String[a.length()];
        for (int i = 0; i < r.length; i++) r[i] = a.optString(i);
        return r;
    }

    public boolean appliesTo(String host) {
        if (permittedDomains != null) {
            boolean ok = false;
            for (String d : permittedDomains) if (Urls.hostMatches(host, d)) { ok = true; break; }
            if (!ok) return false;
        }
        if (restrictedDomains != null) {
            for (String d : restrictedDomains) if (Urls.hostMatches(host, d)) return false;
        }
        return true;
    }
}
