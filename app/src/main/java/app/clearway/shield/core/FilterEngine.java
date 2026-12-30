package app.clearway.shield.core;

import android.util.JsonReader;


import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Thread-safe after load(). Matches compiled AdGuard/uBO network rules and
 * selects cosmetic/scriptlet rules for a document. This is a WebView-layer
 * subset, not a TLS MITM proxy; unsupported advanced modifiers were dropped at
 * build time and are reported in the manifest.
 */
public final class FilterEngine {
    public static final class Decision {
        public final boolean blocked;
        public final String redirect;
        public final String rule;
        public Decision(boolean blocked, String redirect, String rule) {
            this.blocked = blocked; this.redirect = redirect; this.rule = rule;
        }
        public static Decision allow() { return new Decision(false, null, null); }
    }

    private final List<NetworkRule> all = new ArrayList<>(90000);
    private final Map<String, List<NetworkRule>> byHost = new HashMap<>(32768);
    private final Map<String, List<NetworkRule>> byPrefix = new HashMap<>(8192);
    private final List<NetworkRule> generic = new ArrayList<>();
    private final List<CosmeticRule> cosmetics = new ArrayList<>(80000);
    private final List<CosmeticRule> scriptlets = new ArrayList<>(9000);
    private final Map<String, List<CosmeticRule>> cosmeticByDomain = new HashMap<>();
    private final Map<String, List<CosmeticRule>> scriptletByDomain = new HashMap<>();
    private final List<CosmeticRule> genericCosmetic = new ArrayList<>();
    private final List<CosmeticRule> genericScriptlet = new ArrayList<>();
    private PublicSuffixList psl;
    private volatile boolean ready;
    private String loadError;

    public boolean isReady() { return ready; }
    public String loadError() { return loadError; }
    public int networkCount() { return all.size(); }
    public int cosmeticCount() { return cosmetics.size(); }
    public int scriptletCount() { return scriptlets.size(); }

    /**
     * Filter-list ids the user switched off. Rules are still loaded once, and skipped at
     * match time, so toggling a list is instant and never re-parses the 35 MB payload.
     */
    private volatile Set<Integer> disabledFilterIds = new HashSet<>();
    private volatile int rejectedAllowRules;
    private final Map<Integer, Integer> loadedByFilter = new HashMap<>();

    public int loadedForFilter(int id) { Integer n = loadedByFilter.get(id); return n == null ? 0 : n; }
    public Set<Integer> disabledFilters() { return disabledFilterIds; }
    public boolean isDisabled(int filterId) { return disabledFilterIds.contains(filterId); }

    public void setDisabledFilters(Set<Integer> ids) {
        disabledFilterIds = ids == null ? new HashSet<Integer>() : new HashSet<>(ids);
    }

    public void load(InputStream network, InputStream cosmetic, InputStream scriptlet, InputStream pslIn) {
        load(network, cosmetic, scriptlet, pslIn, null);
    }

    public void load(InputStream network, InputStream cosmetic, InputStream scriptlet,
                     InputStream pslIn, Set<Integer> disabled) {
        if (disabled != null) setDisabledFilters(disabled);
        try {
            psl = new PublicSuffixList(pslIn);
            readNetwork(network);
            readCosmetics(cosmetic, cosmetics, cosmeticByDomain, genericCosmetic);
            readCosmetics(scriptlet, scriptlets, scriptletByDomain, genericScriptlet);
            index();
            ready = true;
        } catch (Exception e) {
            loadError = e.getClass().getSimpleName() + ": " + e.getMessage();
            ready = false;
        }
    }

    private void readNetwork(InputStream in) throws Exception {
        try (JsonReader r = new JsonReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            r.beginArray();
            while (r.hasNext()) {
                NetworkRule rule = NetworkRule.read(r);
                if (isUniversalAllow(rule)) { rejectedAllowRules++; continue; }
                count(rule.filterId);
                all.add(rule);
            }
            r.endArray();
        }
    }

    /**
     * An exception rule with no host, no path, no request type and no document scoping
     * allows every request, which outranks all blocking. The list authors never intend
     * that: such rules are scoped to a specific app or to AdGuard features we do not
     * ship, and the compiler already drops them. This is the second line of defence, so
     * a list update can never switch the whole blocker off again.
     */
    private static boolean isUniversalAllow(NetworkRule r) {
        if (!r.allow) return false;
        if (r.permittedDomains != null || r.restrictedDomains != null) return false;
        if (r.permittedTypes != 0 || r.restrictedTypes != 0) return false;
        if (r.denyAllow != null || r.toDomains != null || r.restrictedTo != null) return false;
        if (r.popup || r.documentLevel || r.filteringDisabled || r.important) return false;
        if (r.shortcut != null && !r.shortcut.isEmpty()) return false;
        String raw = r.pattern == null ? "" : r.pattern.raw();
        return raw.isEmpty() || raw.equals("*") || raw.equals("||");
    }

    /** Number of "allow everything" rules refused at load time. */
    public int rejectedUniversalAllows() { return rejectedAllowRules; }

    private void readCosmetics(InputStream in, List<CosmeticRule> out,
                               Map<String, List<CosmeticRule>> byDomain,
                               List<CosmeticRule> genericOut) throws Exception {
        try (JsonReader r = new JsonReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            r.beginArray();
            while (r.hasNext()) {
                CosmeticRule rule = CosmeticRule.read(r);
                count(rule.filterId);
                out.add(rule);
                if (rule.permittedDomains == null) genericOut.add(rule);
                else for (String d : rule.permittedDomains) {
                    if (d.startsWith("~")) continue;
                    byDomain.computeIfAbsent(d.toLowerCase(Locale.ROOT), k -> new ArrayList<>()).add(rule);
                }
            }
            r.endArray();
        }
    }

    private void count(int id) {
        loadedByFilter.merge(id, 1, Integer::sum);
    }

    private void index() {
        for (NetworkRule r : all) {
            String host = r.pattern.hostAnchor();
            if (host != null && host.endsWith(".")) {
                generic.add(r); // "any TLD" anchor: not keyed by a single host
            } else if (host != null) {
                byHost.computeIfAbsent(host, k -> new ArrayList<>()).add(r);
            } else {
                String s = r.shortcut == null ? "" : r.shortcut.toLowerCase(Locale.ROOT);
                if (s.length() >= 3) {
                    String p = s.substring(0, 3);
                    byPrefix.computeIfAbsent(p, k -> new ArrayList<>()).add(r);
                } else {
                    generic.add(r);
                }
            }
        }
    }

    public PublicSuffixList psl() { return psl; }

    /** Match a subresource/main-frame request. sourceUrl may be the current page. */
    public Decision match(String url, String sourceUrl, int type, boolean isPopup) {
        if (!ready || url == null) return Decision.allow();
        String host = Urls.host(url);
        String sourceHost = Urls.host(sourceUrl == null ? url : sourceUrl);
        boolean third = !Urls.sameSite(url, sourceUrl == null ? url : sourceUrl, psl);
        String lower = url.toLowerCase(Locale.ROOT);
        Set<NetworkRule> candidates = new HashSet<>(64);
        // Host-anchored rules: check exact host and parent domains.
        String[] parts = host.split("\\.");
        for (int i = 0; i < parts.length; i++) {
            String d = String.join(".", java.util.Arrays.copyOfRange(parts, i, parts.length));
            List<NetworkRule> l = byHost.get(d);
            if (l != null) candidates.addAll(l);
        }
        // Shortcut prefix index.
        for (int i = 0; i + 3 <= lower.length(); i++) {
            List<NetworkRule> l = byPrefix.get(lower.substring(i, i + 3));
            if (l != null) candidates.addAll(l);
        }
        candidates.addAll(generic);
        NetworkRule best = null;
        for (NetworkRule r : candidates) {
            if (isDisabled(r.filterId)) continue;
            if (r.popup && !isPopup) continue;
            if (!r.matchesType(type)) continue;
            if (!r.matchesThirdParty(third)) continue;
            if (!r.matchesDomains(sourceHost)) continue;
            if (r.toDomains != null) {
                boolean ok = false; for (String d : r.toDomains) if (Urls.hostMatches(host, d)) { ok = true; break; }
                if (!ok) continue;
            }
            if (r.restrictedTo != null) {
                boolean no = false; for (String d : r.restrictedTo) if (Urls.hostMatches(host, d)) { no = true; break; }
                if (no) continue;
            }
            if (r.denyAllow != null) {
                boolean denied = false; for (String d : r.denyAllow) if (Urls.hostMatches(host, d)) { denied = true; break; }
                if (denied) continue;
            }
            String s = r.shortcut == null ? "" : r.shortcut.toLowerCase(Locale.ROOT);
            if (!s.isEmpty() && !lower.contains(s)) continue;
            if (!r.pattern.matches(url)) continue;
            if (best == null || higher(r, best)) best = r;
        }
        if (best == null) return Decision.allow();
        if (best.allow) return Decision.allow();
        if (best.redirectRule) return new Decision(false, best.redirect, best.text);
        return new Decision(true, null, best.text);
    }

    private static boolean higher(NetworkRule a, NetworkRule b) {
        int pa = priority(a), pb = priority(b);
        if (pa != pb) return pa > pb;
        return a.weight > b.weight;
    }

    private static int priority(NetworkRule r) {
        if (r.allow && r.important) return 5;
        if (r.important) return 4;
        if (r.redirectRule) return 3;
        if (r.allow) return 2;
        return 1;
    }

    /** Document-level allowlist / filtering-disabled rule for a frame, if any. */
    public NetworkRule matchFrame(String url) {
        if (!ready || url == null) return null;
        String lower = url.toLowerCase(Locale.ROOT);
        NetworkRule best = null;
        for (NetworkRule r : all) {
            if (isDisabled(r.filterId)) continue;
            if (!r.allow || (!r.documentLevel && !r.filteringDisabled)) continue;
            String s = r.shortcut == null ? "" : r.shortcut.toLowerCase(Locale.ROOT);
            if (!s.isEmpty() && !lower.contains(s)) continue;
            if (!r.pattern.matches(url)) continue;
            if (best == null || higher(r, best)) best = r;
        }
        return best;
    }

    public static final class PageRules {
        public final List<String> css = new ArrayList<>();
        public final List<CosmeticRule> scriptletRules = new ArrayList<>();
        public boolean disableGenericCss, disableSpecificCss, disableJs;
    }

    public PageRules pageRules(String url) {
        PageRules out = new PageRules();
        if (!ready) return out;
        String host = Urls.host(url);
        NetworkRule frame = matchFrame(url);
        if (frame != null) {
            out.disableGenericCss = frame.generichide || frame.elemhide || frame.filteringDisabled;
            out.disableSpecificCss = frame.specifichide || frame.elemhide || frame.filteringDisabled;
            out.disableJs = frame.jsinject || frame.filteringDisabled;
        }
        List<CosmeticRule> cssCandidates = collect(cosmeticByDomain, genericCosmetic, host, out.disableGenericCss);
        Set<String> hiddenExceptions = new HashSet<>();
        for (CosmeticRule r : cssCandidates) {
            if (isDisabled(r.filterId)) continue;
            if (r.allow && r.kind.equals("h")) hiddenExceptions.add(r.content);
        }
        for (CosmeticRule r : cssCandidates) {
            if (isDisabled(r.filterId)) continue;
            if (r.allow) continue;
            if (r.kind.equals("h")) {
                if (!hiddenExceptions.contains(r.content)) out.css.add(r.content + " { display: none !important; }");
            } else if (r.kind.equals("c")) {
                out.css.add(r.content);
            }
        }
        if (!out.disableJs) {
            List<CosmeticRule> sc = collect(scriptletByDomain, genericScriptlet, host, false);
            Set<String> exceptions = new HashSet<>();
            boolean allExcept = false;
            for (CosmeticRule r : sc) if (!isDisabled(r.filterId) && r.allow) {
                if (r.scriptletName == null || r.scriptletName.isEmpty()) allExcept = true;
                else exceptions.add(key(r));
            }
            if (!allExcept) for (CosmeticRule r : sc) {
                if (isDisabled(r.filterId)) continue;
                if (!r.allow && !exceptions.contains(key(r))) out.scriptletRules.add(r);
            }
        }
        return out;
    }

    private static String key(CosmeticRule r) {
        return r.scriptletName + "\u0000" + String.join("\u0001", r.scriptletArgs);
    }

    private static List<CosmeticRule> collect(Map<String, List<CosmeticRule>> byDomain,
                                              List<CosmeticRule> generic, String host,
                                              boolean skipGeneric) {
        List<CosmeticRule> out = new ArrayList<>();
        if (!skipGeneric) out.addAll(generic);
        String[] parts = host.split("\\.");
        Set<CosmeticRule> seen = new HashSet<>();
        for (int i = 0; i < parts.length; i++) {
            String d = String.join(".", java.util.Arrays.copyOfRange(parts, i, parts.length));
            List<CosmeticRule> l = byDomain.get(d);
            if (l != null) for (CosmeticRule r : l) if (seen.add(r) && r.appliesTo(host)) out.add(r);
        }
        return out;
    }
}
