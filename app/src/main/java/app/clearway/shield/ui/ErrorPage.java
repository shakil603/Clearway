package app.clearway.shield.ui;

import android.content.Context;
import android.net.Uri;
import android.view.View;
import android.widget.LinearLayout;

import androidx.appcompat.app.AlertDialog;

import java.util.ArrayList;
import java.util.List;

import app.clearway.shield.R;
import app.clearway.shield.browser.BrowserTab;
import app.clearway.shield.browser.ChromeHandoff;
import app.clearway.shield.core.Urls;
import app.clearway.shield.data.SearchEngines;

/**
 * Manual "Page tools" screen: reload, compatibility, another engine, Chrome handoff.
 * Deliberately NOT shown automatically — an automatic overlay broke sites that
 * return an error status while running a JS challenge or redirect.
 */
public final class ErrorPage {
    public static final String TAG = "clearway_error_page";

    private ErrorPage() {}

    public static View build(Nav nav, BrowserTab tab, String url, int code, String description, boolean ssl) {
        Context c = nav.ctx();
        Pages.Page p = Pages.create(nav, "Page tools", false, null);
        p.root.setTag(TAG);
        String host = Urls.host(url);

        LinearLayout head = Ui.column(c);
        head.setGravity(android.view.Gravity.CENTER_HORIZONTAL);
        head.setPadding(Ui.dp(c, 24), Ui.dp(c, 36), Ui.dp(c, 24), Ui.dp(c, 12));
        head.addView(Ui.icon(c, ssl ? R.drawable.ic_lock : R.drawable.ic_info, 56, Ui.accent(c)),
                new LinearLayout.LayoutParams(Ui.dp(c, 56), Ui.dp(c, 56)));
        p.body.addView(head);

        Pages.note(p, c, host.isEmpty() ? "Open a website to use these tools."
                : "Tools for " + host + ". If a page looks broken, try reloading, compatibility "
                        + "mode, or opening it in Chrome.");

        Pages.row(p, c, R.drawable.ic_refresh, "Reload page", null, v -> {
            nav.pop();
            if (tab != null) tab.web.reload();
            else nav.open(url);
        });

        if (!host.isEmpty()) {
            Pages.row(p, c, R.drawable.ic_tune, "Try compatibility mode",
                    "Reload with Shield off and a Chrome-style user agent", v -> {
                        nav.prefs().setCompatibility(host, true);
                        nav.applySettings();
                        nav.pop();
                        if (tab != null) tab.web.reload();
                        else nav.open(url);
                    });
        }

        Pages.row(p, c, R.drawable.ic_public, ChromeHandoff.label(c),
                "Use a full browser for passkeys, DRM and Chrome-only features",
                v -> CompatibilityPage.openInChrome(nav, url));

        String query = searchQuery(url);
        if (query != null) {
            Pages.row(p, c, R.drawable.ic_search, "Try another search engine",
                    "Search again for: " + query, v -> chooseEngine(nav, query));
        }
        Pages.row(p, c, R.drawable.ic_settings, "Search engine settings", null,
                v -> nav.push(SearchEnginePage.build(nav)));
        Pages.row(p, c, R.drawable.ic_public, "Site compatibility settings", null,
                v -> nav.push(CompatibilityPage.build(nav)));
        return p.root;
    }

    /** Extracts a query from common search-engine URL shapes, or null. */
    public static String searchQuery(String url) {
        if (url == null || !Urls.isWeb(url)) return null;
        try {
            Uri u = Uri.parse(url);
            for (String key : new String[]{"q", "query", "eingabe", "s", "search", "text"}) {
                String v = u.getQueryParameter(key);
                if (v != null && !v.trim().isEmpty()) return v.trim();
            }
        } catch (Exception ignored) {}
        return null;
    }

    private static void chooseEngine(Nav nav, String query) {
        List<SearchEngines.Engine> engines = new ArrayList<>();
        for (String id : new String[]{"searxng_be", "duckduckgo", "google", "brave", "metager", "marginalia", "bing"}) {
            SearchEngines.Engine e = SearchEngines.byId(id);
            if (e != null) engines.add(e);
        }
        String[] names = new String[engines.size()];
        for (int i = 0; i < engines.size(); i++) names[i] = engines.get(i).name;
        new AlertDialog.Builder(nav.ctx()).setTitle("Search with")
                .setItems(names, (d, w) -> nav.open(engines.get(w).search(query)))
                .setNegativeButton("Cancel", null).show();
    }
}
