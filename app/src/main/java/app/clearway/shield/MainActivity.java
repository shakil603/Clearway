package app.clearway.shield;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.security.KeyChain;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.webkit.ClientCertRequest;
import android.webkit.CookieManager;
import android.webkit.HttpAuthHandler;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebStorage;
import android.webkit.WebView;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.appcompat.view.ContextThemeWrapper;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import app.clearway.shield.browser.BrowserTab;
import app.clearway.shield.browser.Downloads;
import app.clearway.shield.browser.IncognitoCookies;
import app.clearway.shield.browser.Notifier;
import app.clearway.shield.core.FilterEngine;
import app.clearway.shield.core.Urls;
import app.clearway.shield.data.Prefs;
import app.clearway.shield.data.Store;
import app.clearway.shield.browser.ChromeHandoff;
import app.clearway.shield.ui.BrowserMenu;
import app.clearway.shield.ui.CompatibilityPage;
import app.clearway.shield.ui.ErrorPage;
import app.clearway.shield.ui.HomePage;
import app.clearway.shield.ui.LibraryPage;
import app.clearway.shield.ui.Nav;
import app.clearway.shield.ui.Omnibox;
import app.clearway.shield.ui.SettingsPage;
import app.clearway.shield.ui.SystemPermissions;
import app.clearway.shield.ui.TabGrid;
import app.clearway.shield.ui.Ui;
import app.clearway.shield.ui.VoiceSearch;

/** Browser shell: toolbar, tab stack, page overlays and the new tab page. */
public final class MainActivity extends AppCompatActivity
        implements Nav, BrowserTab.Host, TabGrid.Controller, BrowserMenu.Actions {

    private Prefs prefs;
    private Store store;
    private FilterEngine engine;
    private Downloads downloads;
    private final IncognitoCookies incognitoCookies = new IncognitoCookies();

    private final List<BrowserTab> tabs = new ArrayList<>();
    private final Deque<String> log = new ArrayDeque<>();
    private int nextId = 1;
    private BrowserTab active;
    private boolean incognitoMode;

    private FrameLayout root;
    private FrameLayout webHolder;
    private FrameLayout overlay;
    private FrameLayout customView;
    private LinearLayout toolbar;
    private LinearLayout omniboxPill;
    private TextView omniboxText;
    private ImageView securityIcon;
    private TextView tabCounter;
    private ProgressBar progress;
    private LinearLayout findBar;
    private EditText findInput;
    private TextView findCount;
    private View moreButton;

    private final List<View> pages = new ArrayList<>();
    private View tabGridView;
    private WebChromeClient.CustomViewCallback customCallback;
    private ValueCallback<Uri[]> fileCallback;
    private Runnable pendingGrant, pendingDeny;
    private String pendingPermissionKind;
    private boolean recreatedForTheme;
    private Context ui;

    private static final int FILE_CHOOSER = 4200;
    /** Result of "Choose a photo from this phone" in the image-search chooser. */
    private static final int PHOTO_SEARCH = 4201;

    /** Result of the system dialog that grants the VPN profile used for DNS blocking. */
    private static final int DNS_VPN_REQUEST = 4202;

    /**
     * A photo the user picked from the camera button. It is only ever handed to a page that asks
     * for an image, and it is dropped as soon as it is used — nothing is uploaded behind their
     * back and nothing is kept between sessions.
     */
    private Uri photoForSearch;
    /** Host the pending photo belongs to; the photo is never offered to any other site. */
    private String photoForSearchHost;

    // ------------------------------------------------------------------ lifecycle
    @Override protected void onCreate(Bundle savedInstanceState) {
        prefs = new Prefs(this);
        applyThemeMode();
        super.onCreate(savedInstanceState);
        store = new Store(this);
        store.setHistoryEnabled(prefs.saveHistory());
        if (prefs.dnsBlockingEnabled() && !dnsVpnRunning()
                && android.net.VpnService.prepare(this) == null) {
            // The user turned this on earlier and already accepted the VPN profile, so bringing the
            // tunnel back up after a reboot or a kill is what they asked for. Without that
            // acceptance this branch can never run: nothing starts on its own.
            app.clearway.shield.vpn.DnsVpnService.start(this);
        }
        engine = new FilterEngine();
        downloads = new Downloads(this, store);
        Notifier.create(this);
        Notifier.applyDot(this, prefs.notificationDot());
        buildLayout();
        loadFilters();

        boolean restored = false;
        if (savedInstanceState == null && prefs.restoreTabs()) {
            List<String> session = store.session();
            if (!session.isEmpty()) {
                for (String u : session) {
                    BrowserTab t = createTab(false);
                    t.load(u);
                }
                int index = Math.max(0, Math.min(store.sessionIndex(), tabs.size() - 1));
                select(tabs.get(index).id);
                restored = true;
            }
        }
        if (!restored) newTab(false);
        handleIntent(getIntent());
    }

    private void applyThemeMode() {
        int mode = prefs.theme();
        AppCompatDelegate.setDefaultNightMode(
                mode == Prefs.THEME_LIGHT ? AppCompatDelegate.MODE_NIGHT_NO
                        : mode == Prefs.THEME_DARK ? AppCompatDelegate.MODE_NIGHT_YES
                        : AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
        boolean dark = mode == Prefs.THEME_DARK || (mode == Prefs.THEME_SYSTEM && isSystemDark());
        setTheme(dark ? R.style.AppTheme_Dark : R.style.AppTheme);
    }

    private boolean isSystemDark() {
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
    }

    private void handleIntent(Intent i) {
        if (i == null) return;
        String url = i.getDataString();
        if (url != null && Urls.isWeb(url)) {
            popToRoot();
            if (active != null && active.isHome()) active.load(url);
            else openNewTab(url, incognitoMode);
        } else if (Intent.ACTION_SEND.equals(i.getAction())) {
            String text = i.getStringExtra(Intent.EXTRA_TEXT);
            if (text != null && Urls.isWeb(text)) openNewTab(text, incognitoMode);
        }
    }

    @Override protected void onResume() {
        super.onResume();
        if (active != null) { active.web.onResume(); try { active.web.resumeTimers(); } catch (Exception ignored) {} }
    }

    @Override protected void onPause() {
        if (active != null) { active.captureThumbnail(); active.web.onPause(); }
        // All WebViews share one renderer, so one call suspends JS timers app-wide and stops
        // background pages (and their audio) from burning battery.
        if (active != null) { try { active.web.pauseTimers(); } catch (Exception ignored) {} }
        // Set-cookie responses land in an in-memory store; without a flush a process kill loses
        // them, so logins disappeared between launches. Chrome keeps you signed in - now so does
        // Clearway (cookies are only cleared when the user clears data or closes an incognito run).
        try {
            android.webkit.CookieManager cm = android.webkit.CookieManager.getInstance();
            cm.flush();
        } catch (Exception ignored) {}
        saveSession();
        super.onPause();
    }

    @Override protected void onDestroy() {
        saveSession();
        for (BrowserTab t : tabs) t.destroy();
        tabs.clear();
        super.onDestroy();
    }

    private void loadFilters() {
        new Thread(() -> {
            try {
                engine.load(getAssets().open("rules/network.json"), getAssets().open("rules/cosmetic.json"),
                        getAssets().open("rules/scriptlets.json"), getAssets().open("public_suffix_list.dat"));
                engine.setDisabledFilters(prefs.disabledFilterLists());
            } catch (Exception e) {
                engine = new FilterEngine();
            }
            runOnUiThread(() -> { if (active != null && active.isHome()) refreshHome(); });
        }, "filter-load").start();
    }

    // ------------------------------------------------------------------ layout
    private Context themedContext() {
        return incognitoMode ? new ContextThemeWrapper(this, R.style.AppTheme_Incognito) : this;
    }

    private void buildLayout() {
        ui = themedContext();
        root = new FrameLayout(this);
        LinearLayout column = Ui.column(ui);
        column.setBackgroundColor(Ui.surface(ui));

        toolbar = Ui.row(ui);
        toolbar.setBackgroundColor(incognitoMode ? 0xFF1B1C1E : Ui.home(ui));
        toolbar.setPadding(Ui.dp(ui, 6), Ui.dp(ui, 6), Ui.dp(ui, 6), Ui.dp(ui, 6));
        toolbar.addView(Ui.iconButton(ui, R.drawable.ic_home, "Home", v -> goHome()));

        omniboxPill = Ui.row(ui);
        omniboxPill.setBackground(Ui.roundRect(Ui.surface(ui), Ui.dp(ui, 26)));
        omniboxPill.setPadding(Ui.dp(ui, 14), 0, Ui.dp(ui, 6), 0);
        omniboxPill.setMinimumHeight(Ui.dp(ui, 48));
        securityIcon = Ui.icon(ui, R.drawable.ic_search, 18, Ui.text2(ui));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(Ui.dp(ui, 18), Ui.dp(ui, 18));
        slp.rightMargin = Ui.dp(ui, 10);
        omniboxPill.addView(securityIcon, slp);
        omniboxText = Ui.label(ui, getString(R.string.omnibox_hint), 15.5f, Ui.text2(ui), false);
        omniboxText.setMaxLines(1);
        omniboxText.setEllipsize(TextUtils.TruncateAt.END);
        omniboxPill.addView(omniboxText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        omniboxPill.addView(Ui.iconButton(ui, R.drawable.ic_mic, "Voice search", v -> VoiceSearch.start(this)));
        omniboxPill.setOnClickListener(v -> Omnibox.edit(this, active == null || active.isHome() ? "" : active.url));
        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(0, Ui.dp(ui, 48), 1);
        olp.setMargins(Ui.dp(ui, 4), 0, Ui.dp(ui, 4), 0);
        toolbar.addView(omniboxPill, olp);

        FrameLayout tabButton = new FrameLayout(this);
        tabButton.setBackgroundResource(R.drawable.ripple_round);
        tabButton.setContentDescription("See tabs");
        tabCounter = Ui.label(ui, "1", 15, Ui.text(ui), true);
        tabCounter.setGravity(Gravity.CENTER);
        tabCounter.setBackground(Ui.roundRect(0x00000000, Ui.dp(ui, 6)));
        android.graphics.drawable.GradientDrawable box = Ui.roundRect(0x00000000, Ui.dp(ui, 6));
        box.setStroke(Ui.dp(ui, 2), Ui.icon(ui));
        tabCounter.setBackground(box);
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(Ui.dp(ui, 24), Ui.dp(ui, 24));
        clp.gravity = Gravity.CENTER;
        tabButton.addView(tabCounter, clp);
        tabButton.setOnClickListener(v -> showTabs());
        toolbar.addView(tabButton, new LinearLayout.LayoutParams(Ui.dp(ui, 44), Ui.dp(ui, 48)));

        moreButton = Ui.iconButton(ui, R.drawable.ic_more_vert, "More options", v -> BrowserMenu.show(this, v, this));
        toolbar.addView(moreButton, new LinearLayout.LayoutParams(Ui.dp(ui, 44), Ui.dp(ui, 48)));
        column.addView(toolbar);

        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.setProgressTintList(android.content.res.ColorStateList.valueOf(Ui.accent(ui)));
        progress.setVisibility(View.GONE);
        column.addView(progress, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(ui, 3)));

        findBar = Ui.row(ui);
        findBar.setBackgroundColor(Ui.surface(ui));
        findBar.setPadding(Ui.dp(ui, 12), Ui.dp(ui, 4), Ui.dp(ui, 4), Ui.dp(ui, 4));
        findInput = new EditText(this);
        findInput.setSingleLine(true);
        findInput.setHint("Find in page");
        findInput.setBackground(null);
        findInput.setTextColor(Ui.text(ui));
        findInput.setHintTextColor(Ui.text2(ui));
        findBar.addView(findInput, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        findCount = Ui.label(ui, "", 13, Ui.text2(ui), false);
        findCount.setPadding(Ui.dp(ui, 8), 0, Ui.dp(ui, 8), 0);
        findBar.addView(findCount);
        findBar.addView(Ui.iconButton(ui, R.drawable.ic_expand_less, "Previous match", v -> {
            if (active != null) active.web.findNext(false);
        }));
        findBar.addView(Ui.iconButton(ui, R.drawable.ic_expand_more, "Next match", v -> {
            if (active != null) active.web.findNext(true);
        }));
        findBar.addView(Ui.iconButton(ui, R.drawable.ic_close, "Close find", v -> hideFind()));
        findBar.setVisibility(View.GONE);
        column.addView(findBar);
        findInput.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(android.text.Editable s) {
                if (active != null) active.web.findAllAsync(s.toString());
            }
        });

        webHolder = new FrameLayout(this);
        webHolder.setBackgroundColor(Ui.surface(ui));
        column.addView(webHolder, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        root.addView(column, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        overlay = new FrameLayout(this);
        overlay.setVisibility(View.GONE);
        root.addView(overlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        customView = new FrameLayout(this);
        customView.setBackgroundColor(0xFF000000);
        customView.setVisibility(View.GONE);
        root.addView(customView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        setContentView(root);
    }

    // ------------------------------------------------------------------ tabs
    private BrowserTab createTab(boolean incognito) {
        BrowserTab t = new BrowserTab(this, nextId++, incognito, prefs, engine, this);
        t.web.setFindListener((i, n, done) -> findCount.setText(n == 0 ? "0/0" : (i + 1) + "/" + n));
        tabs.add(t);
        return t;
    }

    private void newTab(boolean incognito) {
        if (incognito != incognitoMode) setMode(incognito);
        BrowserTab t = createTab(incognito);
        select(t.id);
    }

    private void setMode(boolean incognito) {
        incognitoMode = incognito;
        ui = themedContext();
        styleToolbar();
        if (incognito) Notifier.show(this, prefs, Notifier.INCOGNITO, 9001,
                "Incognito tabs are open", "Tap to return to Clearway");
        else Notifier.cancel(this, 9001);
    }

    @Override public void select(int id) {
        BrowserTab target = null;
        for (BrowserTab t : tabs) if (t.id == id) target = t;
        if (target == null) return;
        if (active != null && active != target) {
            active.captureThumbnail();
            active.web.onPause();
        }
        active = target;
        if (active.incognito != incognitoMode) setMode(active.incognito);
        webHolder.removeAllViews();
        if (active.isHome()) {
            webHolder.addView(HomePage.build(this), new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        } else {
            attach(active.web);
            active.web.onResume();
        }
        closeTabsView();
        popToRoot();
        updateToolbar();
    }

    private void attach(View v) {
        if (v.getParent() instanceof ViewGroup) ((ViewGroup) v.getParent()).removeView(v);
        webHolder.addView(v, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    /**
     * Only a tab the user closed themselves, and only in a normal tab: incognito tabs leave
     * nothing behind, and with history switched off the new-tab page gets no rows either.
     */
    static boolean recordsClosedTab(boolean incognito, boolean historyEnabled) {
        return !incognito && historyEnabled;
    }

    @Override public void close(int id) {
        BrowserTab target = null;
        for (BrowserTab t : tabs) if (t.id == id) target = t;
        if (target == null) return;
        boolean wasIncognito = target.incognito;
        int index = tabs.indexOf(target);
        tabs.remove(target);
        if (active == target) { webHolder.removeAllViews(); active = null; }
        target.destroy();
        if (recordsClosedTab(wasIncognito, store.historyEnabled()))
            store.addClosedTab(target.url, target.title);
        if (wasIncognito && incognitoCount() == 0) {
            incognitoCookies.restore();
            Notifier.cancel(this, 9001);
        }
        if (tabs.isEmpty()) { incognitoMode = false; newTab(false); }
        else if (active == null) {
            List<BrowserTab> same = tabs(incognitoMode);
            if (same.isEmpty()) select(tabs.get(Math.min(index, tabs.size() - 1)).id);
            else select(same.get(Math.min(index, same.size() - 1)).id);
        }
        updateToolbar();
        if (tabGridView != null) showTabs();
        saveSession();
    }

    @Override public void closeAll() {
        List<BrowserTab> copy = new ArrayList<>(tabs(incognitoMode));
        for (BrowserTab t : copy) close(t.id);
        closeTabsView();
    }

    @Override public List<BrowserTab> tabs(boolean incognito) {
        List<BrowserTab> out = new ArrayList<>();
        for (BrowserTab t : tabs) if (t.incognito == incognito) out.add(t);
        return out;
    }

    @Override public boolean incognitoMode() { return incognitoMode; }
    @Override public int activeId() { return active == null ? -1 : active.id; }
    @Override public void newTabFromGrid(boolean incognito) { newTab(incognito); }
    @Override public void switchMode(boolean incognito) {
        incognitoMode = incognito;
        List<BrowserTab> list = tabs(incognito);
        if (!list.isEmpty()) select(list.get(list.size() - 1).id);
        showTabs();
    }
    @Override public void menu(View anchor) {
        new AlertDialog.Builder(ui).setItems(new CharSequence[]{"New tab", "Close all tabs"}, (d, w) -> {
            if (w == 0) { newTab(incognitoMode); closeTabsView(); }
            else closeAll();
        }).show();
    }
    @Override public void done() { closeTabsView(); if (active != null) select(active.id); }

    @Override public void showTabs() {
        if (active != null) active.captureThumbnail();
        tabGridView = TabGrid.build(this, this);
        overlay.removeAllViews();
        overlay.setVisibility(View.VISIBLE);
        overlay.addView(tabGridView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        pages.clear();
    }

    private void closeTabsView() {
        if (tabGridView != null) {
            overlay.removeView(tabGridView);
            tabGridView = null;
            if (pages.isEmpty()) overlay.setVisibility(View.GONE);
        }
    }

    public void goHomeForTest() { goHome(); }

    private void goHome() {
        popToRoot();
        closeTabsView();
        if (active == null) { newTab(incognitoMode); return; }
        active.web.stopLoading();
        active.url = "";
        active.title = "";
        webHolder.removeAllViews();
        attach(HomePage.build(this));
        updateToolbar();
    }

    // ------------------------------------------------------------------ Nav
    @Override public Context ctx() { return ui != null ? ui : this; }
    @Override public Prefs prefs() { return prefs; }
    @Override public Store store() { return store; }
    @Override public BrowserTab tab() { return active; }
    @Override public String currentUrl() { return active == null ? "" : active.url; }
    @Override public String currentTitle() { return active == null ? "" : active.title; }
    @Override public boolean incognito() { return incognitoMode; }
    @Override public int tabCount() { return tabs(false).size(); }
    @Override public int incognitoCount() { return tabs(true).size(); }

    @Override public void open(String url) {
        if (active == null) newTab(incognitoMode);
        popToRoot();
        closeTabsView();
        if (active.incognito) incognitoCookies.record(url.contains("://") ? url : "https://" + url);
        webHolder.removeAllViews();
        attach(active.web);
        active.load(url);
        updateToolbar();
    }

    @Override public void openNewTab(String url, boolean incognito) {
        newTab(incognito);
        if (url != null && !url.isEmpty()) open(url);
    }

    @Override public void push(View page) {
        closeTabsView();
        overlay.setVisibility(View.VISIBLE);
        overlay.addView(page, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        pages.add(page);
    }

    @Override public void pop() {
        if (!pages.isEmpty()) {
            View v = pages.remove(pages.size() - 1);
            overlay.removeView(v);
            InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null && v.getWindowToken() != null) imm.hideSoftInputFromWindow(v.getWindowToken(), 0);
        }
        if (pages.isEmpty() && tabGridView == null) overlay.setVisibility(View.GONE);
    }

    @Override public void popToRoot() {
        for (View v : pages) overlay.removeView(v);
        pages.clear();
        if (tabGridView == null) overlay.setVisibility(View.GONE);
    }

    @Override public void toast(String message) {
        runOnUiThread(() -> Toast.makeText(this, message, Toast.LENGTH_SHORT).show());
    }

    @Override public void applyTheme() {
        recreatedForTheme = true;
        recreate();
    }

    @Override public void applySettings() {
        for (BrowserTab t : tabs) t.applySettings();
        updateToolbar();
    }

    @Override public void applyFilterLists() {
        if (engine != null) engine.setDisabledFilters(prefs.disabledFilterLists());
        // Rules are filtered at match time, so a reload is enough; no re-parse needed.
        for (BrowserTab t : tabs) { if (!t.isHome()) t.web.reload(); }
        refreshHome();
    }

    @Override public void refreshHome() {
        if (active != null && active.isHome()) {
            webHolder.removeAllViews();
            attach(HomePage.build(this));
        }
    }

    @Override public void closeIncognito() {
        for (BrowserTab t : new ArrayList<>(tabs(true))) close(t.id);
    }

    @Override public void clearData(boolean history, boolean cookies, boolean cache,
                                    boolean downloadList, boolean siteSettings) {
        if (history) { store.clearHistory(); store.clearClosedTabs(); }
        if (downloadList) store.clearDownloads();
        if (cookies) {
            CookieManager.getInstance().removeAllCookies(null);
            CookieManager.getInstance().flush();
            try { WebStorage.getInstance().deleteAllData(); } catch (Exception ignored) {}
        }
        if (siteSettings) {
            prefs.setAllowlist(new ArrayList<>());
            // The running tunnel keeps its own copy of the exceptions, so hand it the new state
            // instead of letting it block (or not block) according to a list the user just erased.
            app.clearway.shield.vpn.DnsVpnService.applyAllowlist(new ArrayList<>());
            prefs.setCompatibilitySites(new ArrayList<>());
            prefs.setChromeSites(new ArrayList<>());
            for (String key : new String[]{"camera", "microphone", "camera_microphone", "location"}) {
                prefs.setPermission(key, Prefs.PERM_ASK);
            }
        }
        for (BrowserTab t : tabs) {
            if (cache) t.web.clearCache(true);
            if (history) t.web.clearHistory();
        }
        refreshHome();
    }

    @Override public void openSystemNotificationSettings() {
        try {
            Intent i = new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS);
            i.putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, getPackageName());
            startActivity(i);
        } catch (Exception e) { openSystemAppSettings(); }
    }

    @Override public void openSystemChannel(String channelId) {
        try {
            Intent i = new Intent(android.provider.Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS);
            i.putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, getPackageName());
            i.putExtra(android.provider.Settings.EXTRA_CHANNEL_ID, channelId);
            startActivity(i);
        } catch (Exception e) { openSystemNotificationSettings(); }
    }

    @Override public void openSystemAppSettings() {
        try {
            Intent i = new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + getPackageName()));
            startActivity(i);
        } catch (Exception e) { toast("Settings unavailable"); }
    }

    @Override public void startFind() {
        findBar.setVisibility(View.VISIBLE);
        findInput.requestFocus();
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.showSoftInput(findInput, InputMethodManager.SHOW_IMPLICIT);
    }

    private void hideFind() {
        findBar.setVisibility(View.GONE);
        findInput.setText("");
        findCount.setText("");
        if (active != null) active.web.clearMatches();
    }

    @Override public void shareCurrent() {
        if (active == null || active.isHome()) return;
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("text/plain");
        i.putExtra(Intent.EXTRA_TEXT, active.url);
        try { startActivity(Intent.createChooser(i, "Share page")); }
        catch (Exception e) { toast("No app can share this"); }
    }

    @Override public void addToHome() {
        if (active == null || active.isHome()) { toast("Open a page first"); return; }
        store.pinShortcut(active.url, active.title);
        toast("Added to new tab page shortcuts");
        refreshHome();
    }

    // ------------------------------------------------------------------ BrowserTab.Host
    @Override public void onTabChanged(BrowserTab tab) {
        if (tab != active) return;
        updateToolbar();
        if (!tab.incognito && !tab.isHome() && tab.progress >= 100 && tab.lastNavUser) {
            store.visit(tab.url, tab.title);
        }
    }

    @Override public void onProgress(BrowserTab tab, int p) {
        if (tab != active) return;
        progress.setVisibility(p >= 100 ? View.GONE : View.VISIBLE);
        progress.setProgress(p);
        if (p >= 100 && !tab.incognito && !tab.isHome()) store.visit(tab.url, tab.title);
        updateToolbar();
    }

    @Override public void onIcon(BrowserTab tab, Bitmap icon) { if (tab == active) updateToolbar(); }

    @Override public void onLog(String kind, String detail) {
        runOnUiThread(() -> {
            synchronized (log) {
                log.addFirst(kind + " " + detail);
                while (log.size() > 400) log.removeLast();
            }
        });
    }

    // ------------------------------------------------------------- new windows
    /** A page opened a window (target=_blank / window.open): give it a real background tab. */
    @Override public android.webkit.WebView createTabForWindow() {
        BrowserTab t = createTab(incognitoMode);
        t.fromWindow = true;
        return t.web;
    }

    private BrowserTab tabForWeb(android.webkit.WebView w) {
        if (w == null) return null;
        for (BrowserTab t : tabs) if (t.web == w) return t;
        return null;
    }

    @Override public void closeWindowFor(android.webkit.WebView window) {
        BrowserTab t = tabForWeb(window);
        if (t != null) close(t.id);
    }

    @Override public void focusWindowFor(android.webkit.WebView window) {
        BrowserTab t = tabForWeb(window);
        if (t != null && t != active) select(t.id);
    }

    @Override public void openUrlInNewTab(String url, boolean background) {
        runOnUiThread(() -> openNewTab(url, incognitoMode));
    }

    /** One pending download confirmation or start, so a burst of downloads never loses any. */
    private static final class DownloadRequest {
        final String url, userAgent, mime, suggestedName;
        final WebView web; // non-null for blob:/data: files read in page context
        DownloadRequest(String url, String userAgent, String mime, String suggestedName, WebView web) {
            this.url = url; this.userAgent = userAgent; this.mime = mime;
            this.suggestedName = suggestedName; this.web = web;
        }
    }

    private final Deque<DownloadRequest> downloadQueue = new ArrayDeque<>();
    private final List<DownloadRequest> pendingDownloads = new ArrayList<>();
    private final List<String> pendingDownloadNames = new ArrayList<>();
    private AlertDialog activeDownloadDialog;
    private boolean awaitingStoragePermission;
    private int nextDownloadNotification = 1;

    @Override public void askDownload(String url, String userAgent, String mime, String suggestedName) {
        runOnUiThread(() -> enqueueDownload(
                new DownloadRequest(url, userAgent, mime, suggestedName, null)));
    }

    @Override public void askBlobDownload(WebView web, String url, String mime, String suggestedName) {
        runOnUiThread(() -> enqueueDownload(
                new DownloadRequest(url, "", mime, suggestedName, web)));
    }

    /** Show one popup at a time, in order; each download gets its own confirmation. */
    private void enqueueDownload(DownloadRequest req) {
        downloadQueue.addLast(req);
        showNextDownload();
    }

    private void showNextDownload() {
        if (isFinishing() || isDestroyed() || activeDownloadDialog != null || awaitingStoragePermission) return;
        DownloadRequest req = downloadQueue.pollFirst();
        if (req == null) return;
        LinearLayout box = Ui.column(ui);
        box.setPadding(Ui.dp(ui, 24), Ui.dp(ui, 8), Ui.dp(ui, 24), 0);
        EditText name = new EditText(this);
        name.setText(req.suggestedName);
        name.setSingleLine(true);
        name.setTextColor(Ui.text(ui));
        box.addView(name);
        TextView host = Ui.label(ui, req.web != null ? "File from this page" : Urls.host(req.url),
                13, Ui.text2(ui), false);
        host.setPadding(0, Ui.dp(ui, 8), 0, 0);
        box.addView(host);
        String title = downloadQueue.isEmpty() ? "Download file"
                : "Download file (" + (downloadQueue.size() + 1) + " in a row)";
        activeDownloadDialog = new AlertDialog.Builder(ui).setTitle(title).setView(box)
                .setPositiveButton("Download", (d, w) -> {
                    String chosen = name.getText().toString();
                    if (!SystemPermissions.granted(this, "storage")) {
                        pendingDownloads.add(req);
                        pendingDownloadNames.add(chosen);
                        awaitingStoragePermission = true;
                        SystemPermissions.request(this, "storage");
                        return;
                    }
                    startDownload(req, chosen);
                })
                .setNegativeButton("Cancel", null)
                .setOnDismissListener(d -> {
                    activeDownloadDialog = null;
                    showNextDownload();
                }).show();
    }

    private void startDownload(DownloadRequest req, String name) {
        if (req.web != null) {
            app.clearway.shield.browser.BlobDownload.start(req.web, req.url, req.mime,
                    saved -> toast("Saved " + saved), err -> toast(err));
            return;
        }
        String cookie = CookieManager.getInstance().getCookie(req.url);
        Downloads.Result r = downloads.enqueue(req.url, req.userAgent, cookie, req.mime, name);
        toast(r.ok ? "Downloading " + r.message : r.message);
        if (r.ok) Notifier.show(this, prefs, Notifier.DOWNLOADS_ACTIVE, nextDownloadNotification++,
                "Download started", r.message);
    }

    @Override public void askPermission(BrowserTab tab, String kind, Runnable grant, Runnable deny) {
        runOnUiThread(() -> {
            pendingGrant = grant;
            pendingDeny = deny;
            pendingPermissionKind = kind;
            String label = kind.equals("camera_microphone") ? "camera and microphone"
                    : kind.equals("camera") ? "camera" : kind.equals("microphone") ? "microphone" : "location";
            new AlertDialog.Builder(ui)
                    .setTitle("Allow " + Urls.host(tab.url) + " to use your " + label + "?")
                    .setPositiveButton("Allow", (d, w) -> {
                        if (SystemPermissions.granted(this, kind)) { grant.run(); clearPendingPermission(); }
                        else SystemPermissions.request(this, kind);
                    })
                    .setNegativeButton("Block", (d, w) -> { deny.run(); clearPendingPermission(); })
                    .setOnCancelListener(d -> { deny.run(); clearPendingPermission(); })
                    .show();
        });
    }

    private void clearPendingPermission() {
        pendingGrant = null; pendingDeny = null; pendingPermissionKind = null;
    }

    @Override public boolean dnsVpnRunning() {
        return app.clearway.shield.vpn.DnsVpnService.isRunning();
    }

    @Override public void setDnsVpn(boolean on) {
        if (on) {
            // Android will not let an app open a VPN profile without the user accepting it once.
            // Until that happens the switch stays off, so nothing is half-started.
            Intent need = android.net.VpnService.prepare(this);
            if (need != null) {
                prefs.setDnsBlockingEnabled(false);
                try { startActivityForResult(need, DNS_VPN_REQUEST); }
                catch (Exception e) { toast("This device did not offer the VPN dialog"); }
                return;
            }
            prefs.setDnsBlockingEnabled(true);
            app.clearway.shield.vpn.DnsVpnService.start(this);
            toast("DNS blocking on");
        } else {
            prefs.setDnsBlockingEnabled(false);
            app.clearway.shield.vpn.DnsVpnService.stop(this);
            toast("DNS blocking off");
        }
        refreshHome();
    }

    /** Called after the DNS settings change so the running tunnel picks up the new upstream. */
    public void restartDnsVpn() {
        if (!prefs.dnsBlockingEnabled() || dnsVpnRunning()) return;
        setDnsVpn(true);
    }

    @Override public void pickPhotoForImageSearch() {
        Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        pick.addCategory(Intent.CATEGORY_OPENABLE);
        pick.setType("image/*");
        pick.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        pick.addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        if (!resolveable(pick)) {
            pick = new Intent(Intent.ACTION_GET_CONTENT);
            pick.addCategory(Intent.CATEGORY_OPENABLE);
            pick.setType("image/*");
            pick.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        }
        if (!resolveable(pick)) {
            toast("No photo picker on this device — open the search site and pick it there");
            return;
        }
        try {
            startActivityForResult(Intent.createChooser(pick, "Choose a photo"), PHOTO_SEARCH);
        } catch (Exception e) {
            toast("Could not open the photo picker");
        }
    }

    /** Consumes the pending photo, or null when this chooser should open the picker normally. */
    Uri takePhotoForSearch(String currentUrl, String[] acceptTypes) {
        if (!app.clearway.shield.core.FilePick.answersWithPhoto(photoForSearch != null,
                photoForSearchHost, Urls.host(currentUrl), acceptTypes)) return null;
        Uri u = photoForSearch;
        photoForSearch = null;
        photoForSearchHost = null;      // one shot, whatever happens next
        return u;
    }

    @Override public void askFileChooser(ValueCallback<Uri[]> callback, WebChromeClient.FileChooserParams params) {
        cancelFileChooser();
        Uri pending = takePhotoForSearch(active == null ? "" : active.url,
                params == null ? null : params.getAcceptTypes());
        if (pending != null) {
            try {
                callback.onReceiveValue(new Uri[]{pending});
                toast("Used the photo you picked");
            } catch (Exception ignored) {
                // The page is gone; the photo was already dropped, so nothing is kept around.
            }
            return;
        }
        photoForSearch = null;
        photoForSearchHost = null;
        fileCallback = callback;
        String[] types = app.clearway.shield.core.FilePick.mimeTypes(params == null ? null : params.getAcceptTypes());
        boolean multi = params != null
                && params.getMode() == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE;

        // ACTION_OPEN_DOCUMENT: the picker grants a readable, persistable content URI,
        // which is what makes an upload actually reach the site. setType() alone is not
        // enough because pages often send ".jpg"-style extensions that no picker matches.
        Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        pick.addCategory(Intent.CATEGORY_OPENABLE);
        pick.setType(types != null && types.length == 1 ? types[0] : "*/*");
        if (types != null && types.length > 1) pick.putExtra(Intent.EXTRA_MIME_TYPES, types);
        if (multi) pick.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        pick.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        pick.addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        if (!resolveable(pick)) {
            Intent legacy = new Intent(Intent.ACTION_GET_CONTENT);
            legacy.addCategory(Intent.CATEGORY_OPENABLE);
            legacy.setType("*/*");
            if (types != null && types.length > 0) legacy.putExtra(Intent.EXTRA_MIME_TYPES, types);
            if (multi) legacy.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
            if (resolveable(legacy)) pick = legacy;
        }
        try {
            startActivityForResult(Intent.createChooser(pick, "Choose a file"), FILE_CHOOSER);
        } catch (Exception e) {
            cancelFileChooser();
            toast("No file picker is available on this device");
        }
    }

    private boolean resolveable(Intent i) {
        try { return i.resolveActivity(getPackageManager()) != null; }
        catch (Exception e) { return true; }   // package-visibility limits: try anyway
    }

    /** Releases the input; leaving it open blocks every later upload on that page. */
    private void cancelFileChooser() {
        if (fileCallback != null) {
            try { fileCallback.onReceiveValue(null); } catch (Exception ignored) {}
            fileCallback = null;
        }
    }

    @Override public void showCustomView(View view, WebChromeClient.CustomViewCallback callback) {
        customCallback = callback;
        customView.removeAllViews();
        customView.addView(view, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        customView.setVisibility(View.VISIBLE);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        Notifier.show(this, prefs, Notifier.MEDIA, 9002, "Playing media", "Clearway is playing video");
    }

    @Override public void hideCustomView() {
        customView.removeAllViews();
        customView.setVisibility(View.GONE);
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        Notifier.cancel(this, 9002);
        if (customCallback != null) { customCallback.onCustomViewHidden(); customCallback = null; }
    }

    @Override public void askOpenExternal(String url) {
        new AlertDialog.Builder(ui).setTitle("Open in another app?")
                .setMessage(url.length() > 160 ? url.substring(0, 160) + "…" : url)
                .setPositiveButton("Open", (d, w) -> {
                    try {
                        Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
                        i.addCategory(Intent.CATEGORY_BROWSABLE);
                        startActivity(i);
                    } catch (Exception e) { toast("No app can open this link"); }
                }).setNegativeButton("Cancel", null).show();
    }

    @Override public void openInChrome(String url) {
        runOnUiThread(() -> CompatibilityPage.openInChrome(this, url));
    }

    @Override public void askClientCertificate(ClientCertRequest request) {
        runOnUiThread(() -> KeyChain.choosePrivateKeyAlias(this, alias -> {
            if (alias == null) { request.cancel(); return; }
            new Thread(() -> {
                try {
                    java.security.PrivateKey key = KeyChain.getPrivateKey(this, alias);
                    java.security.cert.X509Certificate[] chain = KeyChain.getCertificateChain(this, alias);
                    if (key != null && chain != null) runOnUiThread(() -> request.proceed(key, chain));
                    else runOnUiThread(request::cancel);
                } catch (Exception e) {
                    runOnUiThread(request::cancel);
                }
            }, "client-cert").start();
        }, request.getKeyTypes(), request.getPrincipals(), request.getHost(), request.getPort(), null));
    }

    @Override public void askHttpAuth(HttpAuthHandler handler, String host, String realm) {
        runOnUiThread(() -> {
            LinearLayout box = Ui.column(ui);
            box.setPadding(Ui.dp(ui, 24), Ui.dp(ui, 8), Ui.dp(ui, 24), 0);
            EditText user = new EditText(ui);
            user.setHint("Username");
            user.setSingleLine(true);
            user.setTextColor(Ui.text(ui));
            box.addView(user);
            EditText pass = new EditText(ui);
            pass.setHint("Password");
            pass.setSingleLine(true);
            pass.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
            pass.setTextColor(Ui.text(ui));
            box.addView(pass);
            new AlertDialog.Builder(ui).setTitle("Sign in to " + host)
                    .setMessage(realm == null || realm.isEmpty() ? "This site requires authentication." : realm)
                    .setView(box)
                    .setPositiveButton("Sign in", (d, w) -> handler.proceed(user.getText().toString(), pass.getText().toString()))
                    .setNegativeButton("Cancel", (d, w) -> handler.cancel())
                    .setOnCancelListener(d -> handler.cancel())
                    .show();
        });
    }


    // ------------------------------------------------------------------ menu actions
    @Override public void forward() { if (active != null && active.web.canGoForward()) active.web.goForward(); }
    @Override public void bookmark() {
        if (active == null || active.isHome()) { toast("Open a page first"); return; }
        if (store.isBookmarked(active.url)) { store.removeBookmark(active.url); toast("Bookmark removed"); }
        else { store.addBookmark(active.url, active.title); toast("Bookmark added"); }
    }
    @Override public boolean bookmarked() { return active != null && store.isBookmarked(active.url); }
    @Override public void downloads() { push(LibraryPage.downloads(this)); }
    @Override public void pageInfo() {
        if (active == null || active.isHome()) { toast("Open a page first"); return; }
        String host = Urls.host(active.url);
        new AlertDialog.Builder(ui).setTitle(host)
                .setMessage((active.secure() ? "Connection is secure (HTTPS)\n" : "Connection is not secure\n")
                        + "Shield: " + (active.shieldOn() ? "on" : "off") + "\n\n" + active.url)
                .setPositiveButton("Site settings", (d, w) -> push(SettingsPage.siteDetail(this, host)))
                .setNegativeButton("Close", null).show();
    }
    @Override public void reload() {
        if (active == null) return;
        if (active.isHome()) refreshHome(); else active.web.reload();
    }
    @Override public void newTab() { newTab(incognitoMode); }
    @Override public void newIncognitoTab() { newTab(true); }
    @Override public void addToGroup() {
        if (active == null) return;
        EditText input = new EditText(this);
        input.setHint("Group name");
        input.setText(active.group);
        input.setSingleLine(true);
        input.setTextColor(Ui.text(ui));
        input.setPadding(Ui.dp(ui, 24), Ui.dp(ui, 16), Ui.dp(ui, 24), Ui.dp(ui, 16));
        new AlertDialog.Builder(ui).setTitle("Add tab to group").setView(input)
                .setPositiveButton("Save", (d, w) -> {
                    active.group = input.getText().toString().trim();
                    toast(active.group.isEmpty() ? "Removed from group" : "Added to " + active.group);
                }).setNegativeButton("Cancel", null).show();
    }
    @Override public void history() { push(LibraryPage.history(this)); }
    @Override public void deleteData() { push(SettingsPage.clearData(this)); }
    @Override public void bookmarks() { push(LibraryPage.bookmarks(this)); }
    @Override public void recentTabs() { push(LibraryPage.recentTabs(this)); }
    @Override public void settings() { push(SettingsPage.root(this)); }
    @Override public void customizeHome() { push(SettingsPage.customizeHome(this)); }
    @Override public void help() { push(SettingsPage.about(this)); }
    @Override public void findInPage() { startFind(); }
    @Override public void desktopSite() {
        if (active == null) return;
        active.setDesktop(!active.desktop);
        toast(active.desktop ? "Desktop site" : "Mobile site");
    }
    @Override public boolean desktopMode() { return active != null && active.desktop; }
    @Override public void openInChrome() { CompatibilityPage.openInChrome(this, currentUrl()); }
    @Override public void compatibility() { push(CompatibilityPage.build(this)); }
    @Override public void pageTools() { push(ErrorPage.build(this, active, currentUrl(), 0, "", false)); }
    @Override public void share() { shareCurrent(); }
    @Override public void exit() { finish(); }

    // ------------------------------------------------------------------ toolbar
    private void updateToolbar() {
        if (active == null) return;
        boolean home = active.isHome();
        omniboxPill.setVisibility(home ? View.INVISIBLE : View.VISIBLE);
        if (!home) {
            String host = Urls.host(active.url);
            omniboxText.setText(host.isEmpty() ? active.url : host);
            omniboxText.setTextColor(Ui.text(ui));
            securityIcon.setImageResource(active.secure() ? R.drawable.ic_lock : R.drawable.ic_info);
            securityIcon.setImageTintList(android.content.res.ColorStateList.valueOf(
                    active.secure() ? Ui.text2(ui) : 0xFFD93025));
        }
        int count = tabs(incognitoMode).size();
        tabCounter.setText(count > 99 ? "99+" : String.valueOf(count));
        styleToolbar();
    }

    /** Re-tints the toolbar so incognito mode never draws dark text on a dark bar. */
    private void styleToolbar() {
        toolbar.setBackgroundColor(Ui.home(ui));
        omniboxPill.setBackground(Ui.roundRect(Ui.surface(ui), Ui.dp(ui, 26)));
        omniboxText.setTextColor(active != null && active.isHome() ? Ui.text2(ui) : Ui.text(ui));
        tabCounter.setTextColor(Ui.text(ui));
        android.graphics.drawable.GradientDrawable box = Ui.roundRect(0x00000000, Ui.dp(ui, 6));
        box.setStroke(Ui.dp(ui, 2), Ui.icon(ui));
        tabCounter.setBackground(box);
        retintIcons(toolbar);
    }

    private void retintIcons(View v) {
        if (v instanceof ImageView && v != securityIcon) {
            ((ImageView) v).setImageTintList(android.content.res.ColorStateList.valueOf(Ui.icon(ui)));
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) retintIcons(g.getChildAt(i));
        }
    }

    private void saveSession() {
        if (prefs.closeTabsOnExit()) return;
        List<String> urls = new ArrayList<>();
        int index = 0;
        for (BrowserTab t : tabs) {
            if (t.incognito || t.isHome()) continue;
            if (t == active) index = urls.size();
            urls.add(t.url);
        }
        store.saveSession(urls, index);
    }

    // ------------------------------------------------------------------ results / back
    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == DNS_VPN_REQUEST) {
            if (resultCode == Activity.RESULT_OK) {
                prefs.setDnsBlockingEnabled(true);
                app.clearway.shield.vpn.DnsVpnService.start(this);
                toast("DNS blocking on");
            } else {
                prefs.setDnsBlockingEnabled(false);
                toast("VPN permission declined — DNS blocking stayed off");
            }
            refreshHome();
            return;
        }
        if (requestCode == PHOTO_SEARCH) {
            Uri u = resultCode == Activity.RESULT_OK && data != null ? data.getData() : null;
            if (u == null) {
                toast("No photo chosen");
                return;
            }
            try {
                getContentResolver().takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Exception ignored) {
                // ACTION_GET_CONTENT grants read access for this launch only, which is enough.
            }
            photoForSearch = u;
            String page = app.clearway.shield.core.ImageSearch.uploadPage(prefs.imageEngineOrDefault());
            photoForSearchHost = Urls.host(page);
            openNewTab(page, incognito());
            toast("Opened the image search — tap its upload button and your photo is used");
            return;
        }
        if (requestCode == FILE_CHOOSER) {
            ValueCallback<Uri[]> cb = fileCallback;
            fileCallback = null;
            if (cb != null) {
                Uri[] picked = null;
                if (resultCode == Activity.RESULT_OK && data != null) {
                    java.util.ArrayList<Uri> uris = new java.util.ArrayList<>();
                    android.content.ClipData clip = data.getClipData();
                    if (clip != null) {
                        for (int i = 0; i < clip.getItemCount(); i++) {
                            Uri u = clip.getItemAt(i).getUri();
                            if (u != null) uris.add(u);
                        }
                    } else if (data.getData() != null) uris.add(data.getData());
                    for (Uri u : uris) {
                        // Keep the read grant alive so a slow / backgrounded upload works.
                        try {
                            getContentResolver().takePersistableUriPermission(u,
                                    Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        } catch (Exception ignored) {}
                    }
                    if (!uris.isEmpty()) picked = uris.toArray(new Uri[0]);
                }
                // null (not an empty array) is how the page is told the pick was cancelled.
                cb.onReceiveValue(picked);
            }
        } else if (requestCode == VoiceSearch.REQUEST) {
            String q = VoiceSearch.read(resultCode, data);
            if (q != null) open(prefs.searchUrl(q));
        }
    }

    @Override public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions,
                                                     @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        boolean granted = grantResults.length > 0;
        for (int r : grantResults) if (r != PackageManager.PERMISSION_GRANTED) granted = false;
        if (requestCode == SystemPermissions.REQUEST) {
            if (awaitingStoragePermission || !pendingDownloads.isEmpty()) {
                awaitingStoragePermission = false;
                List<DownloadRequest> queued = new ArrayList<>(pendingDownloads);
                List<String> names = new ArrayList<>(pendingDownloadNames);
                pendingDownloads.clear();
                pendingDownloadNames.clear();
                if (granted) {
                    // The confirmation already happened, so close it before starting the backlog.
                    if (activeDownloadDialog != null) {
                        activeDownloadDialog.dismiss();
                        activeDownloadDialog = null;
                    }
                    for (int i = 0; i < queued.size(); i++) startDownload(queued.get(i), names.get(i));
                } else {
                    toast("Storage permission is needed to download");
                }
                showNextDownload();
            }
            if (pendingPermissionKind != null) {
                Runnable grant = pendingGrant, deny = pendingDeny;
                clearPendingPermission();
                if (granted && grant != null) grant.run();
                else if (deny != null) deny.run();
            }
        }
    }

    @Override public void onBackPressed() {
        if (customView.getVisibility() == View.VISIBLE) { hideCustomView(); return; }
        if (findBar.getVisibility() == View.VISIBLE) { hideFind(); return; }
        if (!pages.isEmpty()) { pop(); return; }
        if (tabGridView != null) { closeTabsView(); return; }
        if (active != null && active.web.canGoBack()) { active.web.goBack(); return; }
        if (active != null && !active.isHome()) { goHome(); return; }
        super.onBackPressed();
    }

    @Override public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK) { onBackPressed(); return true; }
        return super.onKeyDown(keyCode, event);
    }
}
