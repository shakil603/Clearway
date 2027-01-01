package app.clearway.shield.data;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import app.clearway.shield.core.Urls;

/** Local history, bookmarks, shortcuts and download records. Nothing leaves the device. */
public final class Store {
    public static final class Entry {
        public String url, title;
        public long time;
        public int visits;
        public Entry(String url, String title, long time, int visits) {
            this.url = url; this.title = title; this.time = time; this.visits = visits;
        }
        JSONObject json() throws Exception {
            JSONObject o = new JSONObject();
            o.put("u", url); o.put("t", title); o.put("d", time); o.put("v", visits);
            return o;
        }
        static Entry from(JSONObject o) {
            return new Entry(o.optString("u"), o.optString("t"), o.optLong("d"), o.optInt("v", 1));
        }
    }

    private final SharedPreferences sp;
    private static final int MAX_HISTORY = 2000;
    private static final int MAX_CLOSED = 25;
    private static final int MAX_DOWNLOAD_TRASH = 200;

    private boolean historyEnabled;

    public Store(Context c) {
        sp = c.getSharedPreferences("store", Context.MODE_PRIVATE);
    }

    /** Set from Prefs.saveHistory() by the activity; off means nothing is recorded or read. */
    public void setHistoryEnabled(boolean v) { historyEnabled = v; }

    public boolean historyEnabled() { return historyEnabled; }

    /**
     * Challenge and interstitial pages are not something the user visited: Google's
     * "https://www.google.com/sorry/index?continue=…" used to appear in the URL bar as if it
     * were a saved site. Even with history on, these are never stored.
     */
    public static boolean isNoise(String url) {
        if (url == null) return true;
        String u = url.toLowerCase(java.util.Locale.ROOT);
        if (!u.startsWith("http://") && !u.startsWith("https://")) return true;
        return u.contains("/sorry/") || u.contains("/captcha") || u.contains("/interstitial")
                || u.contains("/signin/challenge")
                || u.contains("error.php") || u.startsWith("file://") || u.startsWith("content://")
                || u.startsWith("blob:") || u.startsWith("data:") || u.startsWith("about:");
    }

    // ---------- history ----------
    public synchronized void visit(String url, String title) {
        if (!historyEnabled || isNoise(url)) return;
        if (url == null || !Urls.isWeb(url)) return;
        String key = Urls.key(url);
        List<Entry> h = history();
        Entry found = null;
        for (Entry e : h) if (Urls.key(e.url).equals(key)) { found = e; break; }
        if (found != null) {
            h.remove(found);
            found.visits++;
            found.time = System.currentTimeMillis();
            if (title != null && !title.isEmpty()) found.title = title;
            h.add(0, found);
        } else {
            h.add(0, new Entry(url, title == null || title.isEmpty() ? Urls.host(url) : title,
                    System.currentTimeMillis(), 1));
        }
        while (h.size() > MAX_HISTORY) h.remove(h.size() - 1);
        save("history", h);
    }

    /** Rows offered to the UI: empty until the user turned history on. */
    public synchronized List<Entry> history() { return historyEnabled ? rows() : new ArrayList<>(); }

    /** Raw rows on disk, for operations the user asked for (deleting one entry, exporting). */
    private synchronized List<Entry> rows() { return load("history"); }

    public synchronized void removeHistory(String url) {
        List<Entry> h = rows();
        h.removeIf(e -> e.url.equals(url));
        save("history", h);
    }

    public synchronized void clearHistory() { sp.edit().remove("history").apply(); }

    public synchronized List<Entry> search(String q, int limit) {
        List<Entry> out = new ArrayList<>();
        String needle = q == null ? "" : q.trim().toLowerCase(java.util.Locale.ROOT);
        Map<String, Boolean> seen = new LinkedHashMap<>();
        for (Entry e : bookmarks()) {
            if (matches(e, needle) && seen.put(e.url, true) == null) out.add(e);
            if (out.size() >= limit) return out;
        }
        for (Entry e : history()) {
            if (matches(e, needle) && seen.put(e.url, true) == null) out.add(e);
            if (out.size() >= limit) return out;
        }
        return out;
    }

    private static boolean matches(Entry e, String needle) {
        if (needle.isEmpty()) return true;
        return (e.url != null && e.url.toLowerCase(java.util.Locale.ROOT).contains(needle))
                || (e.title != null && e.title.toLowerCase(java.util.Locale.ROOT).contains(needle));
    }

    /** Most-visited distinct hosts, used for the home shortcut card. */
    public synchronized List<Entry> topSites(int limit) {
        Map<String, Entry> byHost = new LinkedHashMap<>();
        List<Entry> h = history();
        h.sort((a, b) -> Integer.compare(b.visits, a.visits));
        for (Entry e : h) {
            String host = Urls.host(e.url);
            if (host.isEmpty()) continue;
            Entry cur = byHost.get(host);
            if (cur == null) byHost.put(host, e);
            else cur.visits += e.visits;
            if (byHost.size() >= limit * 3) break;
        }
        List<Entry> out = new ArrayList<>(byHost.values());
        out.sort((a, b) -> Integer.compare(b.visits, a.visits));
        return out.size() > limit ? out.subList(0, limit) : out;
    }

    // ---------- recently closed tabs ----------
    /**
     * What Chrome's "Jump back in" actually lists: tabs the user closed, not every page they
     * visited. Closing a tab is itself a deliberate action, so these rows are never something
     * that appeared without the user doing anything, and each one can be dismissed on its own.
     */
    public synchronized List<Entry> closedTabs() { return load("recent_closed"); }

    public synchronized void addClosedTab(String url, String title) {
        if (isNoise(url) || !Urls.isWeb(url)) return;
        List<Entry> l = closedTabs();
        Entry dupe = null;
        for (Entry e : l) if (Urls.key(e.url).equals(Urls.key(url))) { dupe = e; break; }
        if (dupe != null) l.remove(dupe);
        l.add(0, new Entry(url, title == null || title.isEmpty() ? Urls.host(url) : title,
                System.currentTimeMillis(), dupe == null ? 1 : dupe.visits + 1));
        while (l.size() > MAX_CLOSED) l.remove(l.size() - 1);
        save("recent_closed", l);
    }

    public synchronized void removeClosedTab(String url) {
        List<Entry> l = closedTabs();
        l.removeIf(e -> Urls.key(e.url).equals(Urls.key(url)));
        save("recent_closed", l);
    }

    public synchronized void clearClosedTabs() { sp.edit().remove("recent_closed").apply(); }

    /** True when this exact page is in the history rows (used to offer "Remove from history"). */
    public synchronized boolean hasHistory(String url) {
        for (Entry e : rows()) if (Urls.key(e.url).equals(Urls.key(url))) return true;
        return false;
    }

    // ---------- bookmarks ----------
    public synchronized List<Entry> bookmarks() { return load("bookmarks"); }

    public synchronized boolean isBookmarked(String url) {
        String key = Urls.key(url);
        for (Entry e : bookmarks()) if (Urls.key(e.url).equals(key)) return true;
        return false;
    }

    public synchronized void addBookmark(String url, String title) {
        if (url == null || !Urls.isWeb(url)) return;
        List<Entry> b = bookmarks();
        String key = Urls.key(url);
        b.removeIf(e -> Urls.key(e.url).equals(key));   // no duplicates per site
        b.add(0, new Entry(url, title == null || title.isEmpty() ? Urls.host(url) : title,
                System.currentTimeMillis(), 1));
        save("bookmarks", b);
    }

    public synchronized void removeBookmark(String url) {
        List<Entry> b = bookmarks();
        String key = Urls.key(url);
        b.removeIf(e -> Urls.key(e.url).equals(key));
        save("bookmarks", b);
    }

    public synchronized void renameBookmark(String url, String title) {
        List<Entry> b = bookmarks();
        String k = Urls.key(url);
        for (Entry e : b) if (Urls.key(e.url).equals(k)) e.title = title;
        save("bookmarks", b);
    }

    // ---------- pinned shortcuts ----------
    public synchronized List<Entry> shortcuts() { return load("shortcuts"); }

    public synchronized void pinShortcut(String url, String title) {
        List<Entry> s = shortcuts();
        String key = Urls.key(url);
        s.removeIf(e -> Urls.key(e.url).equals(key));
        s.add(new Entry(url, title == null || title.isEmpty() ? Urls.host(url) : title,
                System.currentTimeMillis(), 1));
        while (s.size() > 12) s.remove(0);
        save("shortcuts", s);
    }

    public synchronized void removeShortcut(String url) {
        List<Entry> s = shortcuts();
        s.removeIf(e -> e.url.equals(url));
        save("shortcuts", s);
    }

    // ---------- downloads ----------
    public synchronized void recordDownload(long id, String name, String url, String mime, long size) {
        try {
            JSONArray a = new JSONArray(sp.getString("downloads", "[]"));
            JSONObject o = new JSONObject();
            o.put("id", id); o.put("n", name); o.put("u", url); o.put("m", mime);
            o.put("s", size); o.put("d", System.currentTimeMillis());
            JSONArray out = new JSONArray();
            out.put(o);
            for (int i = 0; i < a.length() && i < 199; i++) out.put(a.get(i));
            sp.edit().putString("downloads", out.toString()).apply();
        } catch (Exception ignored) {}
    }

    public synchronized JSONArray downloads() {
        try { return new JSONArray(sp.getString("downloads", "[]")); }
        catch (Exception e) { return new JSONArray(); }
    }

    /**
     * Clearing the list is a *view* change, so the records go to a trash instead of vanishing. Each
     * record holds the only stored copy of its source URL: 1.4.1 threw that away the moment the
     * button was tapped, which made a mistaken clear unrecoverable.
     */
    public synchronized void clearDownloads() {
        replaceDownloads(new JSONArray(), downloads());
    }

    /** Take one record out of the visible list and keep it recoverable. */
    public synchronized void removeDownload(long id, String name) {
        JSONArray keep = new JSONArray();
        JSONArray gone = new JSONArray();
        JSONArray all = downloads();
        for (int i = 0; i < all.length(); i++) {
            JSONObject o = all.optJSONObject(i);
            if (o == null) continue;
            boolean hit = id >= 0 ? o.optLong("id", -1) == id
                    : id < 0 && name != null && name.equals(o.optString("n"));
            if (hit) gone.put(o); else keep.put(o);
        }
        replaceDownloads(keep, gone);
    }

    /**
     * The file itself was deleted, so forget this record completely: neither Undo nor "Recover
     * downloads" may resurrect an entry pointing at a file that no longer exists.
     */
    public synchronized void deleteDownloadRecord(long id, String name) {
        JSONArray keep = new JSONArray();
        JSONArray all = downloads();
        for (int i = 0; i < all.length(); i++) {
            JSONObject o = all.optJSONObject(i);
            if (o == null || matchesDownload(o, id, name)) continue;
            keep.put(o);
        }
        JSONArray trash = new JSONArray();
        JSONArray cleared = clearedDownloads();
        for (int i = 0; i < cleared.length(); i++) {
            JSONObject o = cleared.optJSONObject(i);
            if (o == null || matchesDownload(o, id, name)) continue;
            trash.put(o);
        }
        sp.edit().putString("downloads", keep.toString())
                .putString("downloads_cleared", trash.toString()).apply();
    }

    private static boolean matchesDownload(JSONObject o, long id, String name) {
        long rowId = o.optLong("id", -1);
        if (id >= 0) return rowId == id;
        return rowId < 0 && name != null && name.equals(o.optString("n"));
    }

    /** Set the visible list and push everything that left it into the recoverable trash. */
    public synchronized void replaceDownloads(JSONArray keep, JSONArray removed) {
        java.util.Set<String> seen = new java.util.HashSet<>();
        JSONArray out = new JSONArray();
        try {
            if (removed != null) {
                for (int i = 0; i < removed.length() && out.length() < MAX_DOWNLOAD_TRASH; i++) {
                    JSONObject o = removed.optJSONObject(i);
                    if (o == null || !seen.add(downloadKey(o))) continue;
                    out.put(o);
                }
            }
            JSONArray trash = clearedDownloads();
            for (int i = 0; i < trash.length() && out.length() < MAX_DOWNLOAD_TRASH; i++) {
                JSONObject o = trash.optJSONObject(i);
                if (o == null || !seen.add(downloadKey(o))) continue;
                out.put(o);
            }
            sp.edit().putString("downloads", keep == null ? "[]" : keep.toString())
                    .putString("downloads_cleared", out.toString()).apply();
        } catch (Exception ignored) {}
    }

    /** Records the user cleared but has not forgotten: still restorable. */
    public synchronized JSONArray clearedDownloads() {
        try { return new JSONArray(sp.getString("downloads_cleared", "[]")); }
        catch (Exception e) { return new JSONArray(); }
    }

    /** Put cleared records back into the list. @return how many were actually restored */
    public synchronized int restoreDownloads() {
        JSONArray trash = clearedDownloads();
        if (trash.length() == 0) return 0;
        JSONArray list = downloads();
        java.util.Set<String> seen = new java.util.HashSet<>();
        JSONArray out = new JSONArray();
        for (int i = 0; i < list.length(); i++) {
            JSONObject o = list.optJSONObject(i);
            if (o != null && seen.add(downloadKey(o))) out.put(o);
        }
        int added = 0;
        for (int i = 0; i < trash.length(); i++) {
            JSONObject o = trash.optJSONObject(i);
            if (o == null || !seen.add(downloadKey(o))) continue;
            if (out.length() >= 200) break;
            out.put(o);
            added++;
        }
        try {
            sp.edit().putString("downloads", out.toString())
                    .putString("downloads_cleared", "[]").apply();
        } catch (Exception ignored) {}
        return added;
    }

    /** Permanently drops the recoverable records: the only place this file forgets anything. */
    public synchronized void forgetClearedDownloads() {
        sp.edit().remove("downloads_cleared").apply();
    }

    /** Same download = same DownloadManager id, or the same name for locally written files. */
    public static String downloadKey(JSONObject o) {
        long id = o == null ? -1 : o.optLong("id", -1);
        if (id >= 0) return "id:" + id;
        String n = o == null ? "" : o.optString("n", "");
        return "name:" + n.toLowerCase(java.util.Locale.US);
    }

    // ---------- session ----------
    public synchronized void saveSession(List<String> urls, int selected) {
        try {
            JSONArray a = new JSONArray();
            for (String u : urls) a.put(u);
            sp.edit().putString("session", a.toString()).putInt("session_index", selected).apply();
        } catch (Exception ignored) {}
    }

    public synchronized List<String> session() {
        List<String> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(sp.getString("session", "[]"));
            for (int i = 0; i < a.length(); i++) out.add(a.getString(i));
        } catch (Exception ignored) {}
        return out;
    }

    public synchronized int sessionIndex() { return sp.getInt("session_index", 0); }

    // ---------- helpers ----------
    private List<Entry> load(String key) {
        List<Entry> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(sp.getString(key, "[]"));
            for (int i = 0; i < a.length(); i++) out.add(Entry.from(a.getJSONObject(i)));
        } catch (Exception ignored) {}
        return out;
    }

    private void save(String key, List<Entry> list) {
        try {
            JSONArray a = new JSONArray();
            for (Entry e : list) a.put(e.json());
            sp.edit().putString(key, a.toString()).apply();
        } catch (Exception ignored) {}
    }
}
