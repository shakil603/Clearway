package app.clearway.shield.data;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Local-only settings. No analytics, no remote sync. */
public final class Prefs {
    /** Matches the `on:` flags in tools/compile-rules.mjs. */
    public static final String DEFAULT_FILTERS_OFF = "101,102,104";
    public static final int THEME_SYSTEM = 0, THEME_LIGHT = 1, THEME_DARK = 2;
    public static final int PERM_ASK = 0, PERM_ALLOW = 1, PERM_BLOCK = 2;

    private final SharedPreferences sp;

    public Prefs(Context c) {
        sp = c.getSharedPreferences("shield", Context.MODE_PRIVATE);
        if (sp.getInt("schema", 1) < 2) {
            sp.edit().putBoolean("redirect_guard", false).putInt("schema", 2).apply();
        }
    }

    // ---- shielding ----
    public boolean shieldingEnabled() { return sp.getBoolean("enabled", true); }
    public void setShieldingEnabled(boolean v) { sp.edit().putBoolean("enabled", v).apply(); }
    public boolean strictPopups() { return sp.getBoolean("strict_popups", true); }
    public void setStrictPopups(boolean v) { sp.edit().putBoolean("strict_popups", v).apply(); }
    public boolean redirectGuard() { return sp.getBoolean("redirect_guard", false); }
    public void setRedirectGuard(boolean v) { sp.edit().putBoolean("redirect_guard", v).apply(); }
    public boolean javascriptEnabled() { return sp.getBoolean("js", true); }
    public void setJavascriptEnabled(boolean v) { sp.edit().putBoolean("js", v).apply(); }
    public boolean thirdPartyCookies() { return sp.getBoolean("3p_cookies", false); }
    public void setThirdPartyCookies(boolean v) { sp.edit().putBoolean("3p_cookies", v).apply(); }
    public boolean doNotTrack() { return sp.getBoolean("dnt", true); }
    public void setDoNotTrack(boolean v) { sp.edit().putBoolean("dnt", v).apply(); }
    public boolean httpsOnly() { return sp.getBoolean("https_only", false); }
    public void setHttpsOnly(boolean v) { sp.edit().putBoolean("https_only", v).apply(); }

    // ---- appearance / behaviour ----
    public int theme() { return sp.getInt("theme", THEME_SYSTEM); }
    public void setTheme(int v) { sp.edit().putInt("theme", v).apply(); }
    public int textScale() { return sp.getInt("text_scale", 100); }
    public void setTextScale(int v) { sp.edit().putInt("text_scale", v).apply(); }
    /**
     * Chrome keeps browsing history on by default, and Clearway matches that: what the user
     * complained about was entries they had never saved showing up, not history existing at all.
     * Control comes from deleting — every entry can be removed on its own, and the whole list
     * from "Delete browsing data" — rather than from silently not recording anything.
     */
    public boolean saveHistory() { return sp.getBoolean("save_history", true); }
    public void setSaveHistory(boolean v) { sp.edit().putBoolean("save_history", v).apply(); }


    public boolean showHomeShortcuts() { return sp.getBoolean("home_shortcuts", true); }
    public void setShowHomeShortcuts(boolean v) { sp.edit().putBoolean("home_shortcuts", v).apply(); }
    public boolean showJumpBackIn() { return sp.getBoolean("home_jump", true); }
    /** Off by default: visiting a site must not silently "save" it anywhere. */
    public boolean suggestHomeSites() { return sp.getBoolean("home_suggest", false); }
    public void setSuggestHomeSites(boolean v) { sp.edit().putBoolean("home_suggest", v).apply(); }
    public void setShowJumpBackIn(boolean v) { sp.edit().putBoolean("home_jump", v).apply(); }
    public boolean restoreTabs() { return sp.getBoolean("restore_tabs", true); }
    public void setRestoreTabs(boolean v) { sp.edit().putBoolean("restore_tabs", v).apply(); }
    public boolean desktopMode() { return sp.getBoolean("desktop_ua", false); }
    public void setDesktopMode(boolean v) { sp.edit().putBoolean("desktop_ua", v).apply(); }
    public boolean askDownloadLocation() { return sp.getBoolean("ask_download", false); }
    public void setAskDownloadLocation(boolean v) { sp.edit().putBoolean("ask_download", v).apply(); }
    public boolean closeTabsOnExit() { return sp.getBoolean("close_on_exit", false); }
    public void setCloseTabsOnExit(boolean v) { sp.edit().putBoolean("close_on_exit", v).apply(); }

    // ---- search engine (id-based registry; migrates the old numeric setting) ----
    public String searchEngineId() {
        String id = sp.getString("search_engine_id", null);
        if (id != null) return id;
        // Migrate 1.1.0 numeric choice: 0 Google, 1 DuckDuckGo, 2 Bing, 3 Startpage.
        String mapped;
        switch (sp.getInt("search_engine", 1)) {
            case 0: mapped = "google"; break;
            case 2: mapped = "bing"; break;
            case 3: mapped = "startpage"; break;
            default: mapped = "duckduckgo";
        }
        sp.edit().putString("search_engine_id", mapped).apply();
        return mapped;
    }

    public void setSearchEngineId(String id) {
        sp.edit().putString("search_engine_id", id).apply();
    }

    public String customSearchName() { return sp.getString("custom_name", "Custom"); }
    public String customSearchTemplate() { return sp.getString("custom_url", ""); }
    public String customSuggestTemplate() { return sp.getString("custom_suggest", ""); }

    public void setCustomSearch(String name, String url, String suggest) {
        sp.edit().putString("custom_name", name == null ? "Custom" : name)
                .putString("custom_url", url == null ? "" : url)
                .putString("custom_suggest", suggest == null ? "" : suggest).apply();
    }

    /** Per-engine override for self-hosted instances, keyed by engine id. */
    public String instanceOverride(String engineId) {
        return sp.getString("instance_" + engineId, "");
    }

    public void setInstanceOverride(String engineId, String template) {
        if (template == null || template.trim().isEmpty()) {
            sp.edit().remove("instance_" + engineId).apply();
        } else {
            sp.edit().putString("instance_" + engineId, template.trim()).apply();
        }
    }

    public SearchEngines.Engine engine() {
        String id = searchEngineId();
        if ("custom".equals(id)) {
            return SearchEngines.custom(customSearchName(), customSearchTemplate(), customSuggestTemplate());
        }
        SearchEngines.Engine base = SearchEngines.byId(id);
        if (base == null) base = SearchEngines.fallback();
        String override = instanceOverride(id);
        if (!override.isEmpty()) {
            return SearchEngines.custom(base.name, override, base.suggestUrl);
        }
        return base;
    }

    public String searchName() { return engine().name; }

    // ---- image search (the camera button) ----
    /**
     * Empty means "same engine as my search engine". There is deliberately no built-in
     * default: the app must never send the user to a service they did not choose.
     */
    public String imageEngineId() { return sp.getString("image_engine", ""); }
    public void setImageEngineId(String id) { sp.edit().putString("image_engine", id == null ? "" : id).apply(); }

    /** Optional "search this image link" template; %s is replaced with the encoded URL. */
    public String imageLinkTemplate() { return sp.getString("image_link", ""); }
    public void setImageLinkTemplate(String v) { sp.edit().putString("image_link", v == null ? "" : v.trim()).apply(); }

    public String imageEngineOrDefault() {
        String id = imageEngineId();
        return id.isEmpty() ? searchEngineId() : id;
    }

    // ---- filter lists (which ad-blocker sources are compiled into the engine) ----
    /** Ids the user switched off. Default: the three uBlock ad/privacy supplements. */
    public java.util.Set<Integer> disabledFilterLists() {
        java.util.Set<Integer> out = new java.util.HashSet<>();
        String v = sp.getString("filters_off", DEFAULT_FILTERS_OFF);
        for (String part : v.split(",")) {
            try { if (!part.trim().isEmpty()) out.add(Integer.parseInt(part.trim())); }
            catch (NumberFormatException ignored) {}
        }
        return out;
    }

    public void setFilterListEnabled(int id, boolean enabled) {
        java.util.Set<Integer> off = disabledFilterLists();
        if (enabled) off.remove(id); else off.add(id);
        StringBuilder sb = new StringBuilder();
        for (Integer i : new java.util.TreeSet<>(off)) {
            if (sb.length() > 0) sb.append(',');
            sb.append(i);
        }
        sp.edit().putString("filters_off", sb.toString()).apply();
    }

    /** True when the stored value differs from the shipped default (i.e. the user tuned it). */
    public boolean filtersCustomized() {
        return !sp.getString("filters_off", DEFAULT_FILTERS_OFF).equals(DEFAULT_FILTERS_OFF);
    }

    public void resetFilterLists() { sp.edit().remove("filters_off").apply(); }

    public boolean cameraButton() { return sp.getBoolean("camera_button", true); }
    public void setCameraButton(boolean v) { sp.edit().putBoolean("camera_button", v).apply(); }

    public String searchUrl(String query) { return engine().search(query); }

    public String suggestUrl(String query) { return engine().suggest(query); }

    public boolean engineSupportsSuggestions() { return suggestUrl("test") != null; }

    public boolean searchSuggestions() { return sp.getBoolean("suggest", false); }
    public void setSearchSuggestions(boolean v) { sp.edit().putBoolean("suggest", v).apply(); }

    // ---- permissions (per-capability default) ----
    public int permission(String key) { return sp.getInt("perm_" + key, PERM_ASK); }
    public void setPermission(String key, int v) { sp.edit().putInt("perm_" + key, v).apply(); }

    public int sitePermission(String host, String key) {
        return sp.getInt("siteperm_" + key + "_" + host, -1);
    }
    public void setSitePermission(String host, String key, int v) {
        if (v < 0) sp.edit().remove("siteperm_" + key + "_" + host).apply();
        else sp.edit().putInt("siteperm_" + key + "_" + host, v).apply();
    }

    // ---- notifications ----
    public boolean notificationsEnabled() { return sp.getBoolean("notif_master", true); }
    public void setNotificationsEnabled(boolean v) { sp.edit().putBoolean("notif_master", v).apply(); }
    public boolean channelEnabled(String id) { return sp.getBoolean("chan_" + id, true); }
    public void setChannelEnabled(String id, boolean v) { sp.edit().putBoolean("chan_" + id, v).apply(); }
    public boolean notificationDot() { return sp.getBoolean("notif_dot", true); }
    public void setNotificationDot(boolean v) { sp.edit().putBoolean("notif_dot", v).apply(); }

    // ---- per-site compatibility mode ----
    public List<String> compatibilitySites() { return list("compat_sites"); }
    public void setCompatibilitySites(List<String> v) { putList("compat_sites", v); }
    public boolean isCompatibility(String host) {
        if (host == null || host.isEmpty()) return false;
        for (String d : compatibilitySites()) if (app.clearway.shield.core.Urls.hostMatches(host, d)) return true;
        return false;
    }
    public void setCompatibility(String host, boolean on) {
        if (host == null || host.isEmpty()) return;
        List<String> a = compatibilitySites();
        a.removeIf(d -> app.clearway.shield.core.Urls.hostMatches(host, d));
        if (on && !a.contains(host.toLowerCase(Locale.ROOT))) a.add(host.toLowerCase(Locale.ROOT));
        setCompatibilitySites(a);
    }

    // ---- per-site Chrome handoff ----
    public List<String> chromeSites() { return list("chrome_sites"); }
    public void setChromeSites(List<String> v) { putList("chrome_sites", v); }
    public boolean isChromeSite(String host) {
        if (host == null || host.isEmpty()) return false;
        for (String d : chromeSites()) if (app.clearway.shield.core.Urls.hostMatches(host, d)) return true;
        return false;
    }
    public void setChromeSite(String host, boolean on) {
        if (host == null || host.isEmpty()) return;
        List<String> a = chromeSites();
        a.removeIf(d -> app.clearway.shield.core.Urls.hostMatches(host, d));
        if (on && !a.contains(host.toLowerCase(Locale.ROOT))) a.add(host.toLowerCase(Locale.ROOT));
        setChromeSites(a);
    }

    // ---- whole-device DNS blocking over a VPN tunnel ----
    /** Off until the user turns it on: it changes DNS for every app on the device. */
    public boolean dnsBlockingEnabled() { return sp.getBoolean("dns_block", false); }
    public void setDnsBlockingEnabled(boolean v) { sp.edit().putBoolean("dns_block", v).apply(); }

    public String dnsUpstream() { return sp.getString("dns_upstream", "1.1.1.1"); }
    public void setDnsUpstream(String v) { sp.edit().putString("dns_upstream", v).apply(); }

    // ---- allowlist ----
    public List<String> allowlist() { return list("allowlist"); }
    public void setAllowlist(List<String> v) { putList("allowlist", v); }
    public boolean isAllowlisted(String host) {
        if (host == null || host.isEmpty()) return false;
        for (String d : allowlist()) if (app.clearway.shield.core.Urls.hostMatches(host, d)) return true;
        return false;
    }

    // ---- GM storage for AdGuard Popup Blocker ----
    public String gmGet(String key) { return sp.getString("gm:" + key, null); }
    public void gmSet(String key, String value) { sp.edit().putString("gm:" + key, value).apply(); }
    public void gmDelete(String key) { sp.edit().remove("gm:" + key).apply(); }
    public String gmList() {
        JSONArray a = new JSONArray();
        for (String k : sp.getAll().keySet()) if (k.startsWith("gm:")) a.put(k.substring(3));
        return a.toString();
    }

    private List<String> list(String k) {
        List<String> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(sp.getString(k, "[]"));
            for (int i = 0; i < a.length(); i++) out.add(a.getString(i));
        } catch (Exception ignored) {}
        return out;
    }

    private void putList(String k, List<String> v) {
        JSONArray a = new JSONArray();
        for (String s : v) a.put(s.toLowerCase(Locale.ROOT));
        sp.edit().putString(k, a.toString()).apply();
    }
}
