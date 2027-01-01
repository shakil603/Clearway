package app.clearway.shield.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import org.json.JSONObject;

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import app.clearway.shield.R;
import app.clearway.shield.browser.Downloads;
import app.clearway.shield.core.Urls;
import app.clearway.shield.data.Store;

/** History, Bookmarks, Recent tabs and Downloads screens. */
public final class LibraryPage {
    private LibraryPage() {}

    public static View history(Nav nav) {
        Context c = nav.ctx();
        Pages.Page[] holder = new Pages.Page[1];
        Pages.Page p = Pages.create(nav, "History", true, () -> {});
        holder[0] = p;
        LinearLayout list = Ui.column(c);
        EditText search = Pages.searchField(c, "Search history", q -> renderHistory(nav, list, q));
        p.body.addView(search);
        p.body.addView(Ui.settingRow(c, R.drawable.ic_delete, "Clear browsing data", null, null,
                v -> nav.push(SettingsPage.clearData(nav))));
        p.body.addView(Ui.divider(c));
        if (!nav.store().historyEnabled()) {
            p.body.addView(Ui.settingRow(c, R.drawable.ic_history,
                    "History saving is off",
                    "Clearway is not recording the pages you visit. Turn it on to get “Jump back in” "
                            + "and suggestions in the address bar.",
                    null, v -> nav.push(SettingsPage.shield(nav))));
            p.body.addView(Ui.divider(c));
        }
        p.body.addView(list);
        renderHistory(nav, list, "");
        return p.root;
    }

    private static void renderHistory(Nav nav, LinearLayout list, String query) {
        Context c = nav.ctx();
        list.removeAllViews();
        List<Store.Entry> entries = query == null || query.trim().isEmpty()
                ? nav.store().history() : nav.store().search(query, 200);
        if (entries.isEmpty()) { Pages.empty(c, list, "No browsing history"); return; }
        Map<String, List<Store.Entry>> byDay = new LinkedHashMap<>();
        DateFormat day = DateFormat.getDateInstance(DateFormat.FULL, Locale.getDefault());
        for (Store.Entry e : entries) byDay.computeIfAbsent(day.format(new Date(e.time)), k -> new ArrayList<>()).add(e);
        DateFormat time = DateFormat.getTimeInstance(DateFormat.SHORT, Locale.getDefault());
        for (Map.Entry<String, List<Store.Entry>> g : byDay.entrySet()) {
            list.addView(Ui.sectionHeader(c, g.getKey()));
            for (Store.Entry e : g.getValue()) {
                LinearLayout row = Ui.row(c);
                row.setPadding(Ui.dp(c, 20), Ui.dp(c, 10), Ui.dp(c, 8), Ui.dp(c, 10));
                row.setBackgroundResource(R.drawable.ripple_row);
                LinearLayout box = Ui.column(c);
                TextView title = Ui.label(c, e.title == null || e.title.isEmpty() ? Urls.host(e.url) : e.title,
                        15.5f, Ui.text(c), false);
                title.setMaxLines(1);
                title.setEllipsize(android.text.TextUtils.TruncateAt.END);
                TextView sub = Ui.label(c, time.format(new Date(e.time)) + " · " + e.url, 12.5f, Ui.text2(c), false);
                sub.setMaxLines(1);
                sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
                sub.setPadding(0, Ui.dp(c, 3), 0, 0);
                box.addView(title);
                box.addView(sub);
                row.addView(box, new LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1));
                row.addView(Ui.iconButton(c, R.drawable.ic_close, "Remove from history", v -> {
                    nav.store().removeHistory(e.url);
                    renderHistory(nav, list, query);
                }));
                row.setOnClickListener(v -> { nav.popToRoot(); nav.open(e.url); });
                row.setOnLongClickListener(v -> {
                    new AlertDialog.Builder(c).setTitle(e.title == null ? e.url : e.title)
                            .setItems(new CharSequence[]{"Open in new tab", "Copy link", "Remove"}, (d, w) -> {
                                if (w == 0) nav.openNewTab(e.url, nav.incognito());
                                else if (w == 1) copy(c, e.url);
                                else { nav.store().removeHistory(e.url); renderHistory(nav, list, query); }
                            }).show();
                    return true;
                });
                list.addView(row);
            }
        }
    }

    public static View bookmarks(Nav nav) {
        Context c = nav.ctx();
        Pages.Page p = Pages.create(nav, "Bookmarks", true, () -> {});
        LinearLayout list = Ui.column(c);
        EditText search = Pages.searchField(c, "Search bookmarks", q -> renderBookmarks(nav, list, q));
        p.body.addView(search);
        if (nav.tab() != null && !nav.tab().isHome() && !nav.incognito()) {
            p.body.addView(Ui.settingRow(c, R.drawable.ic_star, "Bookmark this page", Urls.host(nav.currentUrl()),
                    null, v -> {
                        nav.store().addBookmark(nav.currentUrl(), nav.currentTitle());
                        nav.toast("Bookmark added");
                        renderBookmarks(nav, list, "");
                    }));
            p.body.addView(Ui.divider(c));
        }
        p.body.addView(list);
        renderBookmarks(nav, list, "");
        return p.root;
    }

    private static void renderBookmarks(Nav nav, LinearLayout list, String query) {
        Context c = nav.ctx();
        list.removeAllViews();
        List<Store.Entry> all = nav.store().bookmarks();
        List<Store.Entry> shown = new ArrayList<>();
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        for (Store.Entry e : all) {
            if (q.isEmpty() || e.url.toLowerCase(Locale.ROOT).contains(q)
                    || (e.title != null && e.title.toLowerCase(Locale.ROOT).contains(q))) shown.add(e);
        }
        if (shown.isEmpty()) { Pages.empty(c, list, "No bookmarks yet"); return; }
        for (Store.Entry e : shown) {
            LinearLayout row = (LinearLayout) HomePage.entryRow(nav, e);
            row.setOnClickListener(v -> { nav.popToRoot(); nav.open(e.url); });
            row.setOnLongClickListener(v -> {
                new AlertDialog.Builder(c).setTitle(e.title == null ? e.url : e.title)
                        .setItems(new CharSequence[]{"Open in new tab", "Rename", "Copy link", "Delete"}, (d, w) -> {
                            if (w == 0) nav.openNewTab(e.url, nav.incognito());
                            else if (w == 1) rename(nav, e, () -> renderBookmarks(nav, list, query));
                            else if (w == 2) copy(c, e.url);
                            else { nav.store().removeBookmark(e.url); renderBookmarks(nav, list, query); }
                        }).show();
                return true;
            });
            list.addView(row);
        }
    }

    private static void rename(Nav nav, Store.Entry e, Runnable after) {
        Context c = nav.ctx();
        EditText input = new EditText(c);
        input.setText(e.title);
        input.setSingleLine(true);
        input.setTextColor(Ui.text(c));
        input.setPadding(Ui.dp(c, 24), Ui.dp(c, 16), Ui.dp(c, 24), Ui.dp(c, 16));
        new AlertDialog.Builder(c).setTitle("Edit bookmark").setView(input)
                .setPositiveButton("Save", (d, w) -> {
                    nav.store().renameBookmark(e.url, input.getText().toString().trim());
                    after.run();
                }).setNegativeButton("Cancel", null).show();
    }

    public static View recentTabs(Nav nav) {
        Context c = nav.ctx();
        Pages.Page p = Pages.create(nav, "Recent tabs", false, null);
        Pages.note(p, c, "Tabs from your last session on this device. This build does not sync with other devices.");
        List<String> session = nav.store().session();
        if (session.isEmpty()) Pages.empty(c, p.body, "No recent tabs");
        else {
            for (String u : session) {
                p.body.addView(Ui.settingRow(c, R.drawable.ic_public, Urls.host(u), u, null,
                        v -> nav.openNewTab(u, nav.incognito())));
            }
        }
        return p.root;
    }

    /** One row whose status and progress are refreshed while the screen is open. */
    private static final class LiveRow {
        final JSONObject record;
        final LinearLayout row;
        final TextView statusText;
        final ProgressBar bar;
        Downloads.Info info = new Downloads.Info("", 0, 0, "");
        LiveRow(JSONObject record, LinearLayout row, TextView statusText, ProgressBar bar) {
            this.record = record; this.row = row; this.statusText = statusText; this.bar = bar;
        }
    }

    public static View downloads(Nav nav) {
        Context c = nav.ctx();
        Pages.Page p = Pages.create(nav, "Downloads", false, null);
        Downloads dl = new Downloads(c, nav.store());
        org.json.JSONArray arr = nav.store().downloads();
        org.json.JSONArray trash = nav.store().clearedDownloads();
        p.body.addView(Ui.settingRow(c, R.drawable.ic_folder, "Open system Downloads", null, null, v -> {
            try { c.startActivity(new android.content.Intent(android.app.DownloadManager.ACTION_VIEW_DOWNLOADS)); }
            catch (Exception ex) { nav.toast("No downloads app found"); }
        }));

        // Recovery controls at the top: someone who just lost entries must not have to hunt for the fix.
        p.body.addView(Ui.settingRow(c, R.drawable.ic_refresh, "Recover downloads still on this device",
                "Re-reads the system download list and puts back anything missing from this screen",
                null, v -> {
                    int n = dl.reimport();
                    nav.toast(n == 0 ? "Nothing new found - finished files are still in Downloads"
                            : n + " download(s) added back to the list");
                    nav.pop();
                    nav.push(downloads(nav));
                }));
        if (trash.length() > 0) {
            p.body.addView(Ui.settingRow(c, R.drawable.ic_download_done,
                    "Undo - put " + trash.length() + " cleared record(s) back",
                    "Cleared entries are kept until you forget them; the files were never touched",
                    null, v -> {
                        int n = nav.store().restoreDownloads();
                        nav.toast(n == 0 ? "Nothing to put back" : n + " record(s) restored");
                        nav.pop();
                        nav.push(downloads(nav));
                    }));
        }

        p.body.addView(Ui.divider(c));
        LinearLayout list = Ui.column(c);
        p.body.addView(list);
        final List<LiveRow> rows = new ArrayList<>();
        if (arr.length() == 0) Pages.empty(c, list, "No downloads listed");
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            String name = o.optString("n", "file");
            long id = o.optLong("id", -1);

            LinearLayout r = Ui.row(c);
            r.setPadding(Ui.dp(c, 20), Ui.dp(c, 10), Ui.dp(c, 8), Ui.dp(c, 10));
            r.setBackgroundResource(R.drawable.ripple_row);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(Ui.dp(c, 24), Ui.dp(c, 24));
            ilp.rightMargin = Ui.dp(c, 16);
            r.addView(Ui.icon(c, R.drawable.ic_download_done, 24, Ui.icon(c)), ilp);

            LinearLayout box = Ui.column(c);
            TextView title = Ui.label(c, name, 15, Ui.text(c), false);
            title.setMaxLines(1);
            title.setEllipsize(android.text.TextUtils.TruncateAt.END);
            TextView statusText = Ui.label(c, "", 12.5f, Ui.text2(c), false);
            statusText.setMaxLines(2);
            ProgressBar bar = new ProgressBar(c, null, android.R.attr.progressBarStyleHorizontal);
            bar.setMax(100);
            bar.setProgressTintList(ColorStateList.valueOf(Ui.accent(c)));
            bar.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(c, 4)));
            bar.setVisibility(View.GONE);
            box.addView(title);
            box.addView(statusText);
            box.addView(bar);
            r.addView(box, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            // One trash button per row: delete a single file without touching any other download.
            r.addView(Ui.iconButton(c, R.drawable.ic_delete, "Delete " + name,
                    v -> confirmDelete(nav, name, id)));

            LiveRow live = new LiveRow(o, r, statusText, bar);
            rows.add(live);
            list.addView(r);
            refreshRow(nav, dl, live);
        }

        // Live status and progress: the manager is polled while this screen is attached, so a
        // download started from a page is seen progressing, finishing or failing in real time.
        final Handler handler = new Handler(Looper.getMainLooper());
        final Runnable tick = new Runnable() {
            @Override public void run() {
                for (LiveRow live : rows) refreshRow(nav, dl, live);
                scheduleRefresh(handler, this, rows);
            }
        };
        scheduleRefresh(handler, tick, rows);
        p.root.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) { scheduleRefresh(handler, tick, rows); }
            @Override public void onViewDetachedFromWindow(View v) { handler.removeCallbacks(tick); }
        });

        if (arr.length() > 0) {
            p.body.addView(Ui.divider(c));
            p.body.addView(Ui.settingRow(c, R.drawable.ic_delete, "Clear download list",
                    "Only the list. Files stay on your device and can be recovered here", null,
                    v -> clearDialog(nav, arr)));
        }
        Pages.note(p, c, "The trash button beside a download deletes that one file from your device "
                + "and its entry from this list. Android's Trash may keep a deleted file for about "
                + "30 days. \"Remove from list\" only hides the entry, and \"Clear download list\" "
                + "keeps the entries - including the source link, which is what you need to fetch a "
                + "file again - so \"Undo\" can bring them back. \"Recover downloads\" re-reads the "
                + "system list if an entry was lost another way.");
        return p.root;
    }

    private static boolean scheduleRefresh(Handler handler, Runnable tick, List<LiveRow> rows) {
        handler.removeCallbacks(tick);
        for (LiveRow live : rows) if (live.info.active()) {
            handler.postDelayed(tick, 800);
            return true;
        }
        return false;
    }

    private static void refreshRow(Nav nav, Downloads dl, LiveRow live) {
        Context c = nav.ctx();
        JSONObject o = live.record;
        long id = o.optLong("id", -1);
        String name = o.optString("n", "file");
        String src = o.optString("u", "");
        long bytes = o.optLong("s", 0);
        Downloads.Info info = dl.info(id);
        live.info = info;
        long size = Math.max(bytes, info.total);
        String local = info.localPath.isEmpty() ? (id >= 0 ? dl.localPath(id) : "") : info.localPath;
        StringBuilder sub = new StringBuilder(info.status.isEmpty() ? "Saved" : info.status);
        if (info.active() && info.total > 0) {
            sub.append(" - ").append(human(info.soFar)).append(" of ").append(human(info.total));
        } else if (size > 0) {
            sub.append(" - ").append(human(size));
        }
        sub.append(local.isEmpty() ? " - Downloads folder" : " - " + folderOf(local));
        live.statusText.setText(sub.toString());
        if (info.active()) {
            live.bar.setVisibility(View.VISIBLE);
            live.bar.setIndeterminate(info.total <= 0);
            if (info.total > 0) live.bar.setProgress(info.percent());
        } else {
            live.bar.setVisibility(View.GONE);
        }
        final boolean completed = info.complete();
        final String path = local;
        live.row.setOnClickListener(v -> {
            if (id >= 0 && completed) { dl.open(id); return; }
            if (!path.isEmpty() && new java.io.File(path).exists()) {
                nav.toast(name + " is in " + folderOf(path));
            } else if (id < 0) {
                nav.toast("Saved in the Downloads folder");
            }
            try {
                c.startActivity(new android.content.Intent(
                        android.app.DownloadManager.ACTION_VIEW_DOWNLOADS));
            } catch (Exception ignored) {}
        });
        live.row.setOnLongClickListener(v -> {
            fileMenu(nav, name, src, id, info.active(), completed);
            return true;
        });
    }

    /** Confirm deleting one file. Selection wording says exactly which action touches the file. */
    static void confirmDelete(Nav nav, String name, long id) {
        List<String[]> labels = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        labels.add(new String[]{"Delete this file",
                "Deletes just this one file from your device and removes its entry"});
        acts.add(() -> {
            Downloads.Result r = new Downloads(nav.ctx(), nav.store()).delete(id, name);
            nav.toast(r.message);
            if (r.ok) {
                nav.store().deleteDownloadRecord(id, name);
                nav.pop();
                nav.push(downloads(nav));
            }
        });
        labels.add(new String[]{"Remove from list (file stays)",
                "The entry moves to an undo list; the file is untouched"});
        acts.add(() -> {
            nav.store().removeDownload(id, name);
            nav.pop();
            nav.push(downloads(nav));
        });
        optionsDialog(nav, "Delete " + name + "?", labels, acts);
    }

    /** Long-press actions. Wording matches behaviour: cancelling a download discards its partial file. */
    static void fileMenu(Nav nav, String name, String src, long id, boolean active, boolean completed) {
        Context c = nav.ctx();
        List<String[]> labels = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        final Downloads dl = new Downloads(c, nav.store());
        if (completed) {
            labels.add(new String[]{"Open the file", "Opens in whichever app can play it"});
            final long openId = id;
            acts.add(() -> dl.open(openId));
        } else {
            // Offering "Open the file" for something this app cannot see would be the same kind of
            // lie as the old "remove from list" that deleted a file, so the honest action is used.
            labels.add(new String[]{"Show in system Downloads",
                    "Opens Android's download list, where the file is if it is still there"});
            acts.add(() -> {
                try {
                    c.startActivity(new android.content.Intent(
                            android.app.DownloadManager.ACTION_VIEW_DOWNLOADS));
                } catch (Exception ex) { nav.toast("No downloads app found"); }
            });
        }
        if (src != null && !src.isEmpty() && !"blob".equals(src)) {
            labels.add(new String[]{"Copy source link", "Paste it later to download this again"});
            final String link = src;
            acts.add(() -> copy(c, link));
        }
        labels.add(new String[]{"Delete this file",
                "Deletes just this one file from your device and removes its entry"});
        final long did = id; final String dname = name;
        acts.add(() -> confirmDelete(nav, dname, did));
        labels.add(new String[]{"Remove from list (file stays)",
                "The entry moves to an undo list; recover it any time from this screen"});
        final long fid = id; final String fname = name;
        acts.add(() -> {
            nav.store().removeDownload(fid, fname);
            nav.pop();
            nav.push(downloads(nav));
        });
        if (active) {
            labels.add(new String[]{"Cancel this download",
                    "Stops it and discards the part that was downloaded"});
            acts.add(() -> {
                dl.cancel(id);
                nav.toast("Download cancelled");
                nav.pop();
                nav.push(downloads(nav));
            });
        }
        optionsDialog(nav, name, labels, acts);
    }

    static void clearDialog(Nav nav, org.json.JSONArray arr) {
        Context c = nav.ctx();
        List<String[]> labels = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        labels.add(new String[]{"Clear finished downloads only",
                "In-progress entries stay visible so you do not lose track of them"});
        acts.add(() -> {
            Downloads dl = new Downloads(c, nav.store());
            org.json.JSONArray current = nav.store().downloads();
            org.json.JSONArray keep = new org.json.JSONArray();
            org.json.JSONArray gone = new org.json.JSONArray();
            for (int i = 0; i < current.length(); i++) {
                JSONObject o = current.optJSONObject(i);
                if (o == null) continue;
                long id = o.optLong("id", -1);
                if (id >= 0 && isActive(dl.status(id))) keep.put(o); else gone.put(o);
            }
            nav.store().replaceDownloads(keep, gone);
            nav.toast((current.length() - keep.length()) + " entry(ies) cleared - Undo is offered above");
            nav.pop();
            nav.push(downloads(nav));
        });
        labels.add(new String[]{"Clear the whole list", "Files are untouched; entries stay recoverable"});
        acts.add(() -> {
            nav.store().clearDownloads();
            nav.toast("List cleared - Undo is offered above");
            nav.pop();
            nav.push(downloads(nav));
        });
        optionsDialog(nav, "Clear download list", labels, acts);
    }

    /** True while the download manager still has this row running, paused or pending. */
    private static boolean isActive(String status) {
        return !status.isEmpty() && !"Completed".equals(status)
                && !"Failed".equals(status) && !"Removed".equals(status) && !"Saved".equals(status);
    }

    /**
     * Options are built as rows inside one custom view. A message plus a listItems() menu looked fine
     * in tests and hid the choices on some devices, so it is not used anywhere in this app.
     */
    private static void optionsDialog(Nav nav, String title, List<String[]> labels, List<Runnable> acts) {
        Context c = nav.ctx();
        android.widget.ScrollView scroll = new android.widget.ScrollView(c);
        LinearLayout box = Ui.column(c);
        int pad = Ui.dp(c, 20);
        box.setPadding(pad, Ui.dp(c, 6), pad, 0);
        final AlertDialog[] dialogRef = new AlertDialog[1];
        for (int i = 0; i < labels.size(); i++) {
            final Runnable act = acts.get(i);
            box.addView(Ui.settingRow(c, null, labels.get(i)[0], labels.get(i)[1], null, v -> {
                if (dialogRef[0] != null) dialogRef[0].dismiss();
                act.run();
            }));
        }
        scroll.addView(box);
        AlertDialog dialog = new AlertDialog.Builder(c)
                .setTitle(title)
                .setView(scroll)
                .setNegativeButton("Do nothing", null)
                .show();
        dialogRef[0] = dialog;
    }

    static String human(long bytes) {
        if (bytes <= 0) return "";
        if (bytes < 1024) return bytes + " B";
        double v = bytes / 1024.0;
        if (v < 1024) return Math.round(v) + " KB";
        v /= 1024.0;
        if (v < 1024) return (Math.round(v * 10) / 10.0) + " MB";
        return (Math.round(v / 1024.0 * 10) / 10.0) + " GB";
    }

    static String folderOf(String path) {
        if (path == null) return "";
        int slash = path.lastIndexOf('/');
        if (slash <= 0) return "Downloads folder";
        int prev = path.lastIndexOf('/', slash - 1);
        return prev < 0 ? path.substring(0, slash) : path.substring(prev + 1, slash);
    }

    private static void copy(Context c, String text) {
        android.content.ClipboardManager cm =
                (android.content.ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("URL", text));
    }
}
