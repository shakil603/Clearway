package app.clearway.shield.ui;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import java.net.HttpURLConnection;
import java.net.URL;
import java.util.List;

import app.clearway.shield.R;
import app.clearway.shield.data.Prefs;
import app.clearway.shield.data.SearchEngines;

/** Search engine picker: grouped list, working radio buttons, test and custom instances. */
public final class SearchEnginePage {
    private SearchEnginePage() {}

    public static View build(Nav nav) {
        Context c = nav.ctx();
        Pages.Page p = Pages.create(nav, "Search engine", false, null);
        LinearLayout list = Ui.column(c);

        TextView current = Ui.label(c, "Current: " + nav.prefs().searchName(), 14, Ui.text2(c), false);
        current.setPadding(Ui.dp(c, 24), Ui.dp(c, 8), Ui.dp(c, 24), Ui.dp(c, 8));

        Runnable[] render = new Runnable[1];
        render[0] = () -> {
            list.removeAllViews();
            current.setText("Current: " + nav.prefs().searchName());
            String selected = nav.prefs().searchEngineId();
            for (String category : SearchEngines.categories()) {
                list.addView(Ui.divider(c));
                list.addView(Ui.sectionHeader(c, category));
                for (SearchEngines.Engine e : SearchEngines.byCategory(category)) {
                    list.addView(engineRow(nav, e, e.id.equals(selected), render));
                }
            }
            list.addView(Ui.divider(c));
            list.addView(Ui.sectionHeader(c, SearchEngines.CAT_CUSTOM));
            String customSummary = nav.prefs().customSearchTemplate().isEmpty()
                    ? "Add your own search URL" : nav.prefs().customSearchTemplate();
            list.addView(Ui.settingRow(c, R.drawable.ic_edit,
                    nav.prefs().customSearchName(), customSummary,
                    radio(c, "custom".equals(selected)), v -> editCustom(nav, render[0])));
        };

        p.body.addView(current);
        p.body.addView(Ui.settingRow(c, R.drawable.ic_refresh, "Test current engine",
                "Check that the selected engine is reachable", null,
                v -> test(nav, nav.prefs().engine())));
        p.body.addView(list);
        render[0].run();

        p.body.addView(Ui.divider(c));
        Pages.toggle(p, c, R.drawable.ic_search, "Search suggestions",
                "Sends what you type to the selected engine, when it supports suggestions",
                nav.prefs().searchSuggestions(), (b, v) -> nav.prefs().setSearchSuggestions(v));
        Pages.row(p, c, R.drawable.ic_camera, "Image search (camera button)",
                nav.prefs().imageEngineId().isEmpty() ? "Uses my search engine" : "Chosen separately",
                v -> nav.push(ImageSearchPage.settings(nav)));
        Pages.note(p, c, "Open-source metasearch instances are run by volunteers. They can rate-limit "
                + "(HTTP 429) or go offline. Tap Test on a row to check it. Long-press a row for details or to set "
                + "a self-hosted instance URL. Self-hosted entries default to localhost and need your own server.");
        return p.root;
    }

    /** Radio that cannot swallow the tap: the row handles selection. */
    private static RadioButton radio(Context c, boolean checked) {
        RadioButton rb = new RadioButton(c);
        rb.setChecked(checked);
        rb.setClickable(false);
        rb.setFocusable(false);
        rb.setButtonTintList(android.content.res.ColorStateList.valueOf(Ui.accent(c)));
        return rb;
    }

    private static View engineRow(Nav nav, SearchEngines.Engine e, boolean selected, Runnable[] render) {
        Context c = nav.ctx();
        String summary = e.licence + " · " + e.host();
        String override = nav.prefs().instanceOverride(e.id);
        if (!override.isEmpty()) summary = "Custom instance · " + override;
        LinearLayout trailing = Ui.row(c);
        TextView test = Ui.label(c, "Test", 13, Ui.accent(c), true);
        test.setPadding(Ui.dp(c, 10), Ui.dp(c, 8), Ui.dp(c, 10), Ui.dp(c, 8));
        test.setBackgroundResource(R.drawable.ripple_round);
        test.setContentDescription("Test " + e.name);
        test.setOnClickListener(v -> test(nav, e));
        trailing.addView(test);
        trailing.addView(radio(c, selected));
        LinearLayout row = Ui.settingRow(c, null, e.name, summary, trailing, v -> {
            nav.prefs().setSearchEngineId(e.id);
            render[0].run();
            nav.toast(e.name + " selected");
        });
        row.setOnLongClickListener(v -> {
            new AlertDialog.Builder(c).setTitle(e.name)
                    .setMessage(e.note + "\n\nLicence: " + e.licence + "\n" + e.queryUrl)
                    .setPositiveButton("Use", (d, w) -> {
                        nav.prefs().setSearchEngineId(e.id);
                        render[0].run();
                    })
                    .setNeutralButton("Test", (d, w) -> test(nav, e))
                    .setNegativeButton(e.selfHostable ? "Set instance" : "Close", (d, w) -> {
                        if (e.selfHostable) editInstance(nav, e, render[0]);
                    })
                    .show();
            return true;
        });
        return row;
    }

    private static void editInstance(Nav nav, SearchEngines.Engine e, Runnable after) {
        Context c = nav.ctx();
        LinearLayout box = Ui.column(c);
        box.setPadding(Ui.dp(c, 24), Ui.dp(c, 8), Ui.dp(c, 24), 0);
        EditText url = new EditText(c);
        String existing = nav.prefs().instanceOverride(e.id);
        url.setText(existing.isEmpty() ? e.queryUrl : existing);
        url.setSingleLine(true);
        url.setTextColor(Ui.text(c));
        box.addView(url);
        TextView hint = Ui.label(c, "Use %s where the query goes.", 13, Ui.text2(c), false);
        hint.setPadding(0, Ui.dp(c, 8), 0, 0);
        box.addView(hint);
        new AlertDialog.Builder(c).setTitle(e.name + " instance").setView(box)
                .setPositiveButton("Save", (d, w) -> {
                    nav.prefs().setInstanceOverride(e.id, url.getText().toString());
                    after.run();
                })
                .setNeutralButton("Reset", (d, w) -> {
                    nav.prefs().setInstanceOverride(e.id, "");
                    after.run();
                })
                .setNegativeButton("Cancel", null).show();
    }

    private static void editCustom(Nav nav, Runnable after) {
        Context c = nav.ctx();
        LinearLayout box = Ui.column(c);
        box.setPadding(Ui.dp(c, 24), Ui.dp(c, 8), Ui.dp(c, 24), 0);
        EditText name = new EditText(c);
        name.setHint("Name");
        name.setSingleLine(true);
        name.setTextColor(Ui.text(c));
        name.setText(nav.prefs().customSearchName());
        box.addView(name);
        EditText url = new EditText(c);
        url.setHint("https://example.com/search?q=%s");
        url.setSingleLine(true);
        url.setTextColor(Ui.text(c));
        url.setText(nav.prefs().customSearchTemplate());
        box.addView(url);
        EditText suggest = new EditText(c);
        suggest.setHint("Suggestion URL (optional, with %s)");
        suggest.setSingleLine(true);
        suggest.setTextColor(Ui.text(c));
        suggest.setText(nav.prefs().customSuggestTemplate());
        box.addView(suggest);
        new AlertDialog.Builder(c).setTitle("Custom search engine").setView(box)
                .setPositiveButton("Save", (d, w) -> {
                    String template = url.getText().toString().trim();
                    if (template.isEmpty()) { nav.toast("Enter a search URL"); return; }
                    nav.prefs().setCustomSearch(name.getText().toString().trim(), template,
                            suggest.getText().toString().trim());
                    nav.prefs().setSearchEngineId("custom");
                    after.run();
                }).setNegativeButton("Cancel", null).show();
    }

    /** Live reachability check so a dead instance is obvious before selecting it. */
    public static void test(Nav nav, SearchEngines.Engine e) {
        Context c = nav.ctx();
        nav.toast("Testing " + e.name + "…");
        String override = nav.prefs().instanceOverride(e.id);
        String target = override.isEmpty() ? e.search("clearway test")
                : SearchEngines.custom(e.name, override, null).search("clearway test");
        new Thread(() -> {
            String result;
            HttpURLConnection conn = null;
            long start = android.os.SystemClock.elapsedRealtime();
            try {
                conn = (HttpURLConnection) new URL(target).openConnection();
                conn.setConnectTimeout(8000);
                conn.setReadTimeout(8000);
                conn.setInstanceFollowRedirects(true);
                conn.setRequestProperty("User-Agent",
                        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36");
                int code = conn.getResponseCode();
                long ms = android.os.SystemClock.elapsedRealtime() - start;
                if (code == 429) result = "HTTP 429 — rate limited. Try again later or use another instance.";
                else if (code == 403) result = "HTTP 403 — this engine blocks automated requests. It may still work in the browser.";
                else if (code >= 200 && code < 400) result = "Reachable · HTTP " + code + " · " + ms + " ms";
                else result = "HTTP " + code + " — instance may be down.";
            } catch (Exception ex) {
                result = "Failed: " + ex.getClass().getSimpleName()
                        + (ex.getMessage() == null ? "" : " · " + ex.getMessage());
            } finally { if (conn != null) conn.disconnect(); }
            final String message = result;
            new android.os.Handler(android.os.Looper.getMainLooper()).post(() ->
                    new AlertDialog.Builder(c).setTitle(e.name)
                            .setMessage(message + "\n\n" + target)
                            .setPositiveButton("Open", (d, w) -> nav.open(target))
                            .setNegativeButton("Close", null).show());
        }, "engine-test").start();
    }
}
