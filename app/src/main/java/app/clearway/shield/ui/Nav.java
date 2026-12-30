package app.clearway.shield.ui;

import android.content.Context;
import android.view.View;

import app.clearway.shield.browser.BrowserTab;
import app.clearway.shield.data.Prefs;
import app.clearway.shield.data.Store;

/** What UI pages are allowed to ask the browser shell to do. */
public interface Nav {
    Context ctx();
    Prefs prefs();
    Store store();
    BrowserTab tab();
    String currentUrl();
    String currentTitle();
    boolean incognito();
    int tabCount();
    int incognitoCount();

    void open(String url);
    void openNewTab(String url, boolean incognito);
    void push(View page);
    void pop();
    void popToRoot();
    void toast(String message);
    void applyTheme();
    void applySettings();
    /** Re-read which filter lists are enabled; takes effect on the next navigation. */
    void applyFilterLists();
    void refreshHome();
    void showTabs();
    void closeIncognito();
    void clearData(boolean history, boolean cookies, boolean cache, boolean downloads, boolean siteSettings);
    void openSystemNotificationSettings();
    void openSystemAppSettings();
    void openSystemChannel(String channelId);
    void startFind();
    void shareCurrent();
    void addToHome();
    /** Pick a photo from this device now and hand it to the site's own upload control. */
    default void pickPhotoForImageSearch() {}
    /** Whether the DNS blocking tunnel is up right now. */
    default boolean dnsVpnRunning() { return false; }
    /** Turns the DNS blocking tunnel on or off; only ever called from the settings switch. */
    default void setDnsVpn(boolean on) {}
}
