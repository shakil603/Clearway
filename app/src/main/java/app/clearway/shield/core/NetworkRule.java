package app.clearway.shield.core;

import org.json.JSONArray;
import org.json.JSONObject;

import android.util.JsonReader;
import android.util.JsonToken;

/** One compiled network rule. Field names mirror tools/compile-rules.mjs. */
public final class NetworkRule {
    public final String text;
    public final int filterId;
    public final AbpPattern pattern;
    public final String shortcut;
    public final boolean allow, important, popup, redirectRule, documentLevel, filteringDisabled, regex;
    public final int thirdParty; // 1 third-party only, -1 first-party only, 0 any
    public final int permittedTypes, restrictedTypes;
    public final String[] permittedDomains, restrictedDomains, denyAllow, toDomains, restrictedTo;
    public final String redirect;
    public final boolean elemhide, generichide, specifichide, genericblock, jsinject, urlblock, content;
    public final int weight;

    public NetworkRule(JSONObject o) {
        text = o.optString("t");
        filterId = o.optInt("f");
        pattern = new AbpPattern(o.optString("p"), o.optInt("m") == 1, o.optInt("re") == 1);
        shortcut = o.optString("s");
        allow = o.optInt("a") == 1;
        important = o.optInt("i") == 1;
        popup = o.optInt("pop") == 1;
        redirect = o.optString("red", null);
        redirectRule = redirect != null && !redirect.isEmpty();
        documentLevel = o.optInt("doc") == 1;
        filteringDisabled = o.optInt("dis") == 1;
        regex = o.optInt("re") == 1;
        thirdParty = o.optInt("tp");
        permittedTypes = o.optInt("pr");
        restrictedTypes = o.optInt("rr");
        permittedDomains = arr(o, "pd");
        restrictedDomains = arr(o, "rd");
        denyAllow = arr(o, "da");
        toDomains = arr(o, "to");
        restrictedTo = arr(o, "rto");
        elemhide = o.optInt("eh") == 1;
        generichide = o.optInt("gh") == 1;
        specifichide = o.optInt("sh") == 1;
        genericblock = o.optInt("gb") == 1;
        jsinject = o.optInt("ji") == 1;
        urlblock = o.optInt("ub") == 1;
        content = o.optInt("ct") == 1;
        weight = o.optInt("w", 1);
    }

    /**
     * Streaming reader for one compiled rule. Building a JSONObject per rule was the
     * dominant cost of loading the payload: ~129k hash maps with boxed values, which on
     * a low-end phone meant a second of startup and tens of MB of avoidable garbage.
     */
    public static NetworkRule read(JsonReader r) throws Exception {
        String text = "", pattern = "", shortcut = "", redirect = null;
        String[] pd = null, rd = null, da = null, to = null, rto = null;
        int a = 0, i = 0, pop = 0, doc = 0, dis = 0, re = 0, tp = 0, pr = 0, rr = 0;
        int eh = 0, gh = 0, sh = 0, gb = 0, ji = 0, ub = 0, ct = 0, w = 1, m = 0, f = 0;
        r.beginObject();
        while (r.hasNext()) {
            switch (r.nextName()) {
                case "t": text = r.nextString(); break;
                case "p": pattern = r.nextString(); break;
                case "s": shortcut = r.nextString(); break;
                case "red": redirect = r.nextString(); break;
                case "pd": pd = stringArray(r); break;
                case "rd": rd = stringArray(r); break;
                case "da": da = stringArray(r); break;
                case "to": to = stringArray(r); break;
                case "rto": rto = stringArray(r); break;
                case "a": a = r.nextInt(); break;
                case "i": i = r.nextInt(); break;
                case "pop": pop = r.nextInt(); break;
                case "doc": doc = r.nextInt(); break;
                case "dis": dis = r.nextInt(); break;
                case "re": re = r.nextInt(); break;
                case "tp": tp = r.nextInt(); break;
                case "pr": pr = r.nextInt(); break;
                case "rr": rr = r.nextInt(); break;
                case "eh": eh = r.nextInt(); break;
                case "gh": gh = r.nextInt(); break;
                case "sh": sh = r.nextInt(); break;
                case "gb": gb = r.nextInt(); break;
                case "ji": ji = r.nextInt(); break;
                case "ub": ub = r.nextInt(); break;
                case "ct": ct = r.nextInt(); break;
                case "w": w = r.nextInt(); break;
                case "m": m = r.nextInt(); break;
                case "f": f = r.nextInt(); break;
                default: r.skipValue(); break;
            }
        }
        r.endObject();
        return new NetworkRule(text, m == 1, re == 1, pattern, shortcut, a == 1, i == 1, pop == 1,
                redirect, doc == 1, dis == 1, tp, pr, rr, pd, rd, da, to, rto,
                eh == 1, gh == 1, sh == 1, gb == 1, ji == 1, ub == 1, ct == 1, w, f);
    }

    static String[] stringArray(JsonReader r) throws Exception {
        if (r.peek() == JsonToken.NULL) { r.nextNull(); return null; }
        java.util.List<String> out = new java.util.ArrayList<>(4);
        r.beginArray();
        while (r.hasNext()) out.add(r.nextString());
        r.endArray();
        return out.toArray(new String[0]);
    }

    NetworkRule(String text, boolean html, boolean regex, String pattern, String shortcut,
                 boolean allow, boolean important, boolean popup, String redirect,
                 boolean documentLevel, boolean filteringDisabled, int thirdParty,
                 int permittedTypes, int restrictedTypes, String[] pd, String[] rd, String[] da,
                 String[] to, String[] rto, boolean elemhide, boolean generichide, boolean specifichide,
                 boolean genericblock, boolean jsinject, boolean urlblock, boolean content,
                 int weight, int filterId) {
        this.text = text; this.filterId = filterId;
        this.pattern = new AbpPattern(pattern, html, regex);
        this.shortcut = shortcut; this.allow = allow; this.important = important;
        this.popup = popup; this.redirect = redirect;
        this.redirectRule = redirect != null && !redirect.isEmpty();
        this.documentLevel = documentLevel; this.filteringDisabled = filteringDisabled;
        this.regex = regex; this.thirdParty = thirdParty;
        this.permittedTypes = permittedTypes; this.restrictedTypes = restrictedTypes;
        this.permittedDomains = pd; this.restrictedDomains = rd; this.denyAllow = da;
        this.toDomains = to; this.restrictedTo = rto;
        this.elemhide = elemhide; this.generichide = generichide; this.specifichide = specifichide;
        this.genericblock = genericblock; this.jsinject = jsinject; this.urlblock = urlblock;
        this.content = content; this.weight = weight;
    }

    private static String[] arr(JSONObject o, String k) {
        JSONArray a = o.optJSONArray(k);
        if (a == null) return null;
        String[] r = new String[a.length()];
        for (int i = 0; i < r.length; i++) r[i] = a.optString(i);
        return r;
    }

    public boolean matchesType(int type) {
        if (permittedTypes != 0 && (permittedTypes & type) == 0) return false;
        if (restrictedTypes != 0 && (restrictedTypes & type) != 0) return false;
        return true;
    }

    public boolean matchesDomains(String sourceHost) {
        if (permittedDomains != null) {
            boolean ok = false;
            for (String d : permittedDomains) if (Urls.hostMatches(sourceHost, d)) { ok = true; break; }
            if (!ok) return false;
        }
        if (restrictedDomains != null) {
            for (String d : restrictedDomains) if (Urls.hostMatches(sourceHost, d)) return false;
        }
        return true;
    }

    public boolean matchesThirdParty(boolean third) {
        return thirdParty == 0 || (thirdParty == 1 && third) || (thirdParty == -1 && !third);
    }
}
