package app.clearway.shield.ui;

import android.content.Context;
import android.view.View;

import app.clearway.shield.browser.BrowserTab;
import app.clearway.shield.data.Prefs;
import app.clearway.shield.data.Store;

/**
 * A Nav that remembers what the user's taps did, so "tap = it happened" and "dialog opened =
 * nothing happened yet" are both measurable. Shared by the UI tests in this package.
 */
class TestNav implements Nav {
    final Context c;
    final Prefs prefs;
    final Store store;
    int opens;
    int newTabs;
    int photoPicks;
    String lastUrl = "";
    String lastToast = "";

    TestNav(Context c) {
        this.c = c;
        this.prefs = new Prefs(c);
        this.store = new Store(c);
        this.store.setHistoryEnabled(prefs.saveHistory());
    }

    void clear() {
        store.clearHistory();
        store.clearClosedTabs();
        opens = 0;
        newTabs = 0;
        lastUrl = "";
    }

    @Override public Context ctx() { return c; }
    @Override public Prefs prefs() { return prefs; }
    @Override public Store store() { return store; }
    @Override public BrowserTab tab() { return null; }
    @Override public String currentUrl() { return ""; }
    @Override public String currentTitle() { return ""; }
    @Override public boolean incognito() { return false; }
    @Override public int tabCount() { return 1; }
    @Override public int incognitoCount() { return 0; }
    @Override public void open(String url) { opens++; lastUrl = url; }
    @Override public void openNewTab(String url, boolean incognito) { newTabs++; opens++; lastUrl = url; }
    @Override public void pickPhotoForImageSearch() { photoPicks++; }
    @Override public void push(View page) {}
    @Override public void pop() {}
    @Override public void popToRoot() {}
    @Override public void toast(String message) { lastToast = message; }
    @Override public void applyTheme() {}
    @Override public void applySettings() {}
    @Override public void applyFilterLists() {}
    @Override public void refreshHome() {}
    @Override public void showTabs() {}
    @Override public void closeIncognito() {}
    @Override public void clearData(boolean h, boolean ck, boolean ca, boolean d, boolean s) {
        if (h) { store.clearHistory(); store.clearClosedTabs(); }
    }
    @Override public void openSystemNotificationSettings() {}
    @Override public void openSystemAppSettings() {}
    @Override public void openSystemChannel(String channelId) {}
    @Override public void startFind() {}
    @Override public void shareCurrent() {}
    @Override public void addToHome() {}
}
