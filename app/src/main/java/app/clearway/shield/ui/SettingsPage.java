package app.clearway.shield.ui;

import android.content.Context;
import android.view.View;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import java.util.ArrayList;
import java.util.List;

import app.clearway.shield.R;
import app.clearway.shield.browser.Notifier;
import app.clearway.shield.core.Urls;
import app.clearway.shield.data.Prefs;

/** All settings screens, styled after the reference notification / permission pages. */
public final class SettingsPage {
    private SettingsPage() {}

    // ---------------------------------------------------------------- root
    public static View root(Nav nav) {
        Context c = nav.ctx();
        Pages.Page p = Pages.create(nav, "Settings", true, () -> nav.push(search(nav)));
        Pages.section(p, c, "You and Clearway");
        Pages.arrowRow(p, c, R.drawable.ic_shield, "Shield", nav.prefs().shieldingEnabled() ? "On" : "Off",
                v -> nav.push(shield(nav)));
        Pages.arrowRow(p, c, R.drawable.ic_search, "Search engine", nav.prefs().searchName(),
                v -> nav.push(searchEngine(nav)));
        Pages.arrowRow(p, c, R.drawable.ic_palette, "Theme", themeName(nav.prefs().theme()),
                v -> nav.push(theme(nav)));

        Pages.section(p, c, "Basics");
        Pages.arrowRow(p, c, R.drawable.ic_home, "New tab page", null, v -> nav.push(customizeHome(nav)));
        Pages.arrowRow(p, c, R.drawable.ic_download, "Downloads", null, v -> nav.push(downloads(nav)));
        Pages.arrowRow(p, c, R.drawable.ic_text_fields, "Accessibility", null, v -> nav.push(accessibility(nav)));
        Pages.arrowRow(p, c, R.drawable.ic_language, "Languages", null, v -> nav.push(languages(nav)));

        Pages.section(p, c, "Advanced");
        Pages.arrowRow(p, c, R.drawable.ic_tune, "Site settings", null, v -> nav.push(siteSettings(nav)));
        Pages.arrowRow(p, c, R.drawable.ic_public, "Site compatibility", "Chrome-only sites, passkeys, DRM",
                v -> nav.push(CompatibilityPage.build(nav)));
        Pages.arrowRow(p, c, R.drawable.ic_lock, "App permissions", null, v -> nav.push(appPermissions(nav)));
        Pages.arrowRow(p, c, R.drawable.ic_notifications, "Notifications", null, v -> nav.push(notifications(nav)));
        Pages.arrowRow(p, c, R.drawable.ic_delete, "Delete browsing data", null, v -> nav.push(clearData(nav)));

        Pages.section(p, c, "About");
        Pages.arrowRow(p, c, R.drawable.ic_info, "About Clearway", null, v -> nav.push(about(nav)));
        return p.root;
    }

    public static View search(Nav nav) {
        Context c = nav.ctx();
        Pages.Page p = Pages.create(nav, "Search settings", false, null);
        LinearLayout results = Ui.column(c);
        String[][] entries = {
                {"Shield", "shield"}, {"Search engine", "engine"}, {"Theme", "theme"},
                {"New tab page", "home"}, {"Downloads", "downloads"}, {"Accessibility", "access"},
                {"Site settings", "site"}, {"Site compatibility", "compat"}, {"App permissions", "perm"}, {"Notifications", "notif"},
                {"Delete browsing data", "clear"}, {"About Clearway", "about"},
        };
        EditText field = Pages.searchField(c, "Search settings", q -> {
            results.removeAllViews();
            String needle = q.trim().toLowerCase(java.util.Locale.ROOT);
            for (String[] e : entries) {
                if (!needle.isEmpty() && !e[0].toLowerCase(java.util.Locale.ROOT).contains(needle)) continue;
                results.addView(Ui.settingRow(c, null, e[0], null, null, v -> nav.push(route(nav, e[1]))));
            }
            if (results.getChildCount() == 0) Pages.empty(c, results, "No matching settings");
        });
        p.body.addView(field);
        p.body.addView(results);
        for (String[] e : entries) {
            results.addView(Ui.settingRow(c, null, e[0], null, null, v -> nav.push(route(nav, e[1]))));
        }
        return p.root;
    }

    private static View route(Nav nav, String key) {
        switch (key) {
            case "shield": return shield(nav);
            case "engine": return searchEngine(nav);
            case "theme": return theme(nav);
            case "home": return customizeHome(nav);
            case "downloads": return downloads(nav);
            case "access": return accessibility(nav);
            case "site": return siteSettings(nav);
            case "compat": return CompatibilityPage.build(nav);
            case "perm": return appPermissions(nav);
            case "notif": return notifications(nav);
            case "clear": return clearData(nav);
            default: return about(nav);
        }
    }

    // ---------------------------------------------------------------- shield
    public static View shield(Nav nav) {
        Context c = nav.ctx();
        Prefs prefs = nav.prefs();
        Pages.Page p = Pages.create(nav, "Shield", false, null);
        Pages.section(p, c, "Protection");
        Pages.toggle(p, c, R.drawable.ic_shield, "Block ads and trackers",
                "AdGuard and uBlock filter lists", prefs.shieldingEnabled(), (b, v) -> {
                    prefs.setShieldingEnabled(v); nav.applySettings(); nav.refreshHome();
                });
        Pages.toggle(p, c, R.drawable.ic_close, "Block automatic pop-ups",
                "Links you tap still open", prefs.strictPopups(), (b, v) -> prefs.setStrictPopups(v));
        Pages.toggle(p, c, R.drawable.ic_arrow_forward, "Block automatic cross-site redirects",
                "May break some download links", prefs.redirectGuard(), (b, v) -> prefs.setRedirectGuard(v));
        Pages.toggle(p, c, R.drawable.ic_lock, "Block third-party cookies", null,
                !prefs.thirdPartyCookies(), (b, v) -> { prefs.setThirdPartyCookies(!v); nav.applySettings(); });
        Pages.toggle(p, c, R.drawable.ic_public, "Send Do Not Track", null,
                prefs.doNotTrack(), (b, v) -> prefs.setDoNotTrack(v));
        Pages.toggle(p, c, R.drawable.ic_lock, "Always use secure connections",
                "Upgrade pages to HTTPS", prefs.httpsOnly(), (b, v) -> prefs.setHttpsOnly(v));

        Pages.row(p, c, R.drawable.ic_public, "Block ads on every app (DNS + VPN)",
                nav.dnsVpnRunning() ? "Running — " + app.clearway.shield.vpn.DnsVpnService.domainsLoaded()
                                + " domains loaded"
                        : "Off — tap to set up whole-device blocking",
                v -> nav.push(app.clearway.shield.ui.DnsPage.build(nav)));

        Pages.section(p, c, "Data");
        Pages.toggle(p, c, R.drawable.ic_history, "Save browsing history",
                prefs.saveHistory()
                        ? "On — visited pages, your searches and closed tabs feed “Jump back in” "
                                + "and the address bar"
                        : "Off — nothing new is recorded; what is already saved stays until you "
                                + "delete it",
                prefs.saveHistory(), (b, v) -> {
                    prefs.setSaveHistory(v);
                    nav.store().setHistoryEnabled(v);
                    nav.refreshHome();
                });
        Pages.row(p, c, R.drawable.ic_delete, "Delete saved history",
                nav.store().history().size() + " pages, " + nav.store().closedTabs().size()
                        + " closed tabs",
                v -> nav.push(SettingsPage.clearData(nav)));
        Pages.note(p, c, "Any single entry can be removed without clearing the rest: the X on a "
                + "“Jump back in” row, the X on a history row, or press and hold a suggestion in the "
                + "address bar. Turning the switch off stops new entries; it never deletes what you "
                + "already have.");

        Pages.section(p, c, "This site");
        String host = Urls.host(nav.currentUrl());
        if (host.isEmpty()) Pages.note(p, c, "Open a website to change per-site protection.");
        else {
            Pages.toggle(p, c, R.drawable.ic_shield, "Shield for " + host, null,
                    !prefs.isAllowlisted(host), (b, v) -> {
                        List<String> a = new ArrayList<>(prefs.allowlist());
                        if (v) a.removeIf(d -> Urls.hostMatches(host, d));
                        else if (!a.contains(host)) a.add(host);
                        prefs.setAllowlist(a);
                        app.clearway.shield.vpn.DnsVpnService.applyAllowlist(a);
                        nav.applySettings();
                        if (nav.tab() != null) nav.tab().web.reload();
                    });
        }
        Pages.arrowRow(p, c, R.drawable.ic_check_box_blank, "Allowlisted sites", null, v -> nav.push(allowlist(nav)));
        Pages.note(p, c, "Shield works only inside this browser. It is not a VPN and does not filter other apps.");
        return p.root;
    }

    public static View allowlist(Nav nav) {
        Context c = nav.ctx();
        Pages.Page p = Pages.create(nav, "Allowlisted sites", false, null);
        EditText e = new EditText(c);
        e.setText(String.join("\n", nav.prefs().allowlist()));
        e.setMinLines(8);
        e.setGravity(android.view.Gravity.TOP);
        e.setTextColor(Ui.text(c));
        e.setHintTextColor(Ui.text2(c));
        e.setHint("one domain per line");
        e.setBackground(Ui.roundRect(Ui.pill(c), Ui.dp(c, 16)));
        e.setPadding(Ui.dp(c, 16), Ui.dp(c, 14), Ui.dp(c, 16), Ui.dp(c, 14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(Ui.dp(c, 20), Ui.dp(c, 12), Ui.dp(c, 20), Ui.dp(c, 12));
        p.body.addView(e, lp);
        Pages.note(p, c, "Shield is switched off for these domains.");
        p.body.addView(Ui.settingRow(c, R.drawable.ic_check_box, "Save", null, null, v -> {
            List<String> out = new ArrayList<>();
            for (String s : e.getText().toString().split("\\n")) {
                String t = s.trim().toLowerCase(java.util.Locale.ROOT);
                if (!t.isEmpty()) out.add(t);
            }
            nav.prefs().setAllowlist(out);
            app.clearway.shield.vpn.DnsVpnService.applyAllowlist(out);
            nav.applySettings();
            nav.toast("Saved");
            nav.pop();
        }));
        return p.root;
    }

    // ---------------------------------------------------------------- notifications
    public static View notifications(Nav nav) {
        Context c = nav.ctx();
        Prefs prefs = nav.prefs();
        Pages.Page p = Pages.create(nav, "Settings", true, () -> nav.push(search(nav)));

        LinearLayout banner = Ui.row(c);
        banner.setBackgroundColor(Ui.accent(c));
        banner.setPadding(Ui.dp(c, 24), Ui.dp(c, 18), Ui.dp(c, 20), Ui.dp(c, 18));
        TextView bannerText = Ui.label(c, "Show notifications", 19, 0xFFFFFFFF, true);
        banner.addView(bannerText, new LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        com.google.android.material.switchmaterial.SwitchMaterial master = Ui.switchWidget(c, prefs.notificationsEnabled());
        master.setThumbTintList(android.content.res.ColorStateList.valueOf(0xFFFFFFFF));
        master.setTrackTintList(android.content.res.ColorStateList.valueOf(Ui.blend(0xFFFFFFFF, Ui.accent(c), 0.45f)));
        banner.addView(master);
        p.body.addView(banner);

        LinearLayout generalBody = Ui.column(c);
        p.body.addView(generalBody);
        Runnable[] rebuild = new Runnable[1];
        rebuild[0] = () -> {
            generalBody.removeAllViews();
            boolean on = prefs.notificationsEnabled();
            generalBody.addView(Ui.sectionHeader(c, "General"));
            LinearLayout masterRow = Ui.switchRow(c, null, "Show notifications", null, on, (b, v) -> {
                prefs.setNotificationsEnabled(v);
                rebuild[0].run();
            });
            generalBody.addView(masterRow);
            for (String[] ch : Notifier.CHANNELS) {
                LinearLayout row = Ui.checkRow(c, ch[1], on && prefs.channelEnabled(ch[0]), (b, v) -> {
                    prefs.setChannelEnabled(ch[0], v);
                    Notifier.applyDot(c, prefs.notificationDot());
                });
                row.setAlpha(on ? 1f : 0.45f);
                row.setEnabled(on);
                row.setOnLongClickListener(v -> { nav.openSystemChannel(ch[0]); return true; });
                generalBody.addView(row);
            }
            generalBody.addView(Ui.divider(c));
            generalBody.addView(Ui.sectionHeader(c, "Other"));
            LinearLayout services = Ui.checkRow(c, "Browser services", on && prefs.channelEnabled(Notifier.SERVICES),
                    (b, v) -> prefs.setChannelEnabled(Notifier.SERVICES, v));
            services.setAlpha(on ? 1f : 0.45f);
            generalBody.addView(services);
            generalBody.addView(Ui.divider(c));
            generalBody.addView(Ui.switchRow(c, null, "Allow notification dot", null,
                    prefs.notificationDot(), (b, v) -> {
                        prefs.setNotificationDot(v);
                        Notifier.applyDot(c, v);
                    }));
            generalBody.addView(Ui.settingRow(c, null, "Additional settings in the app", null, null,
                    v -> nav.openSystemNotificationSettings()));
            generalBody.addView(Ui.divider(c));
            TextView info = Ui.label(c, "ⓘ  Long-press a category to open its system settings",
                    14, Ui.text2(c), false);
            info.setPadding(Ui.dp(c, 24), Ui.dp(c, 16), Ui.dp(c, 24), Ui.dp(c, 8));
            generalBody.addView(info);
        };
        master.setOnCheckedChangeListener((b, v) -> {
            prefs.setNotificationsEnabled(v);
            rebuild[0].run();
        });
        rebuild[0].run();
        return p.root;
    }

    // ---------------------------------------------------------------- permissions
    public static View appPermissions(Nav nav) {
        Context c = nav.ctx();
        Pages.Page p = Pages.create(nav, "App permissions", false, null);
        LinearLayout head = Ui.row(c);
        head.setBackgroundColor(Ui.blend(Ui.icon(c), Ui.surface(c), 0.08f));
        head.setPadding(Ui.dp(c, 24), Ui.dp(c, 18), Ui.dp(c, 24), Ui.dp(c, 18));
        head.addView(Ui.icon(c, R.drawable.ic_shield, 32, Ui.accent(c)),
                new LinearLayout.LayoutParams(Ui.dp(c, 32), Ui.dp(c, 32)));
        TextView name = Ui.label(c, "Clearway", 20, Ui.text(c), false);
        name.setPadding(Ui.dp(c, 20), 0, 0, 0);
        head.addView(name);
        p.body.addView(head);

        String[][] rows = {
                {"camera", "Camera", "camera"},
                {"microphone", "Microphone", "microphone"},
                {"location", "Location", "location"},
                {"storage", "Storage", "storage"},
                {"notifications", "Notifications", "notifications"},
        };
        for (String[] r : rows) {
            boolean granted = SystemPermissions.granted(c, r[2]);
            LinearLayout row = Ui.switchRow(c, iconFor(r[0]), r[1], null, granted, (b, v) -> {
                if (v) SystemPermissions.request(c, r[2]);
                else nav.openSystemAppSettings();
                b.postDelayed(() -> nav.push(appPermissions(nav)), 400);
            });
            p.body.addView(row);
            p.body.addView(Ui.divider(c));
        }
        Pages.note(p, c, "These are Android permissions for the app itself. Website access is controlled separately in Site settings.");
        p.body.addView(Ui.settingRow(c, R.drawable.ic_settings, "Open Android app settings", null, null,
                v -> nav.openSystemAppSettings()));
        return p.root;
    }

    private static int iconFor(String key) {
        switch (key) {
            case "camera": return R.drawable.ic_camera;
            case "microphone": return R.drawable.ic_mic;
            case "location": return R.drawable.ic_location;
            case "storage": return R.drawable.ic_folder;
            default: return R.drawable.ic_notifications;
        }
    }

    public static View siteSettings(Nav nav) {
        Context c = nav.ctx();
        Prefs prefs = nav.prefs();
        Pages.Page p = Pages.create(nav, "Site settings", false, null);
        Pages.section(p, c, "Permissions");
        String[][] perms = {
                {"camera", "Camera"}, {"microphone", "Microphone"},
                {"camera_microphone", "Camera and microphone"}, {"location", "Location"},
        };
        for (String[] perm : perms) {
            Pages.arrowRow(p, c, iconFor(perm[0]), perm[1], permName(prefs.permission(perm[0])),
                    v -> choosePermission(nav, perm[0], perm[1], () -> nav.push(siteSettings(nav))));
        }
        Pages.section(p, c, "Content");
        Pages.toggle(p, c, R.drawable.ic_public, "JavaScript", "Allowed (recommended)",
                prefs.javascriptEnabled(), (b, v) -> { prefs.setJavascriptEnabled(v); nav.applySettings(); });
        Pages.toggle(p, c, R.drawable.ic_close, "Pop-ups and redirects", "Blocked",
                prefs.strictPopups(), (b, v) -> prefs.setStrictPopups(v));
        Pages.arrowRow(p, c, R.drawable.ic_shield, "Filter lists",
                "Which blocklists are applied", v -> nav.push(FilterListsPage.build(nav)));
        Pages.toggle(p, c, R.drawable.ic_shield, "Ads", "Blocked on sites with intrusive ads",
                prefs.shieldingEnabled(), (b, v) -> { prefs.setShieldingEnabled(v); nav.applySettings(); });
        Pages.toggle(p, c, R.drawable.ic_lock, "Third-party cookies", null,
                prefs.thirdPartyCookies(), (b, v) -> { prefs.setThirdPartyCookies(v); nav.applySettings(); });
        Pages.section(p, c, "This site");
        String host = Urls.host(nav.currentUrl());
        if (host.isEmpty()) Pages.note(p, c, "Open a website to manage its permissions.");
        else Pages.arrowRow(p, c, R.drawable.ic_public, host, null, v -> nav.push(siteDetail(nav, host)));
        return p.root;
    }

    public static View siteDetail(Nav nav, String host) {
        Context c = nav.ctx();
        Prefs prefs = nav.prefs();
        Pages.Page p = Pages.create(nav, host, false, null);
        Pages.section(p, c, "Permissions");
        String[][] perms = {{"camera", "Camera"}, {"microphone", "Microphone"},
                {"camera_microphone", "Camera and microphone"}, {"location", "Location"}};
        for (String[] perm : perms) {
            int current = prefs.sitePermission(host, perm[0]);
            String summary = current < 0 ? "Ask (default)" : permName(current);
            Pages.arrowRow(p, c, iconFor(perm[0]), perm[1], summary, v -> {
                new AlertDialog.Builder(c).setTitle(perm[1])
                        .setItems(new CharSequence[]{"Ask (default)", "Allow", "Block"}, (d, w) -> {
                            prefs.setSitePermission(host, perm[0], w == 0 ? -1 : w);
                            nav.push(siteDetail(nav, host));
                        }).show();
            });
        }
        Pages.section(p, c, "Protection");
        Pages.toggle(p, c, R.drawable.ic_shield, "Shield", null, !prefs.isAllowlisted(host), (b, v) -> {
            List<String> a = new ArrayList<>(prefs.allowlist());
            if (v) a.removeIf(d -> Urls.hostMatches(host, d));
            else if (!a.contains(host)) a.add(host);
            prefs.setAllowlist(a);
            app.clearway.shield.vpn.DnsVpnService.applyAllowlist(a);
            nav.applySettings();
        });
        return p.root;
    }

    private static void choosePermission(Nav nav, String key, String title, Runnable after) {
        Context c = nav.ctx();
        int current = nav.prefs().permission(key);
        new AlertDialog.Builder(c).setTitle(title)
                .setSingleChoiceItems(new CharSequence[]{"Ask first", "Allow", "Block"}, current, (d, w) -> {
                    nav.prefs().setPermission(key, w);
                    d.dismiss();
                    after.run();
                }).setNegativeButton("Cancel", null).show();
    }

    private static String permName(int mode) {
        return mode == Prefs.PERM_ALLOW ? "Allowed" : mode == Prefs.PERM_BLOCK ? "Blocked" : "Ask first";
    }

    // ---------------------------------------------------------------- misc pages
    public static View searchEngine(Nav nav) {
        return SearchEnginePage.build(nav);
    }

    public static View theme(Nav nav) {
        Context c = nav.ctx();
        Pages.Page p = Pages.create(nav, "Theme", false, null);
        String[] names = {"System default", "Light", "Dark"};
        LinearLayout box = Ui.column(c);
        p.body.addView(box);
        for (int i = 0; i < names.length; i++) {
            final int index = i;
            android.widget.RadioButton rb = new android.widget.RadioButton(c);
            rb.setChecked(nav.prefs().theme() == i);
            rb.setButtonTintList(android.content.res.ColorStateList.valueOf(Ui.accent(c)));
            box.addView(Ui.settingRow(c, null, names[i], null, rb, v -> {
                nav.prefs().setTheme(index);
                nav.applyTheme();
            }));
        }
        return p.root;
    }

    private static String themeName(int t) {
        return t == Prefs.THEME_LIGHT ? "Light" : t == Prefs.THEME_DARK ? "Dark" : "System default";
    }

    public static View customizeHome(Nav nav) {
        Context c = nav.ctx();
        Pages.Page p = Pages.create(nav, "Customize new tab page", false, null);
        Pages.toggle(p, c, R.drawable.ic_grid, "Show shortcuts", null,
                nav.prefs().showHomeShortcuts(), (b, v) -> { nav.prefs().setShowHomeShortcuts(v); nav.refreshHome(); });
        Pages.toggle(p, c, R.drawable.ic_history, "Show Jump back in", null,
                nav.prefs().showJumpBackIn(), (b, v) -> { nav.prefs().setShowJumpBackIn(v); nav.refreshHome(); });
        Pages.toggle(p, c, R.drawable.ic_star_filled, "Suggest sites on the new tab page",
                "Off — only sites you save are listed", nav.prefs().suggestHomeSites(),
                (b, v) -> { nav.prefs().setSuggestHomeSites(v); nav.refreshHome(); });
        Pages.toggle(p, c, R.drawable.ic_devices, "Continue where you left off",
                "Restore your tabs when the app restarts", nav.prefs().restoreTabs(),
                (b, v) -> nav.prefs().setRestoreTabs(v));
        Pages.note(p, c, "Long-press a shortcut on the new tab page to pin or remove it. Saved sites are "
                + "deduplicated, so one site is never listed twice.");
        return p.root;
    }

    public static View downloads(Nav nav) {
        Context c = nav.ctx();
        Pages.Page p = Pages.create(nav, "Downloads", false, null);
        Pages.arrowRow(p, c, R.drawable.ic_folder, "Download history", null, v -> nav.push(LibraryPage.downloads(nav)));
        Pages.toggle(p, c, R.drawable.ic_desktop, "Desktop site by default", null,
                nav.prefs().desktopMode(), (b, v) -> nav.prefs().setDesktopMode(v));
        Pages.toggle(p, c, R.drawable.ic_notifications, "Download notifications", null,
                nav.prefs().channelEnabled(Notifier.DOWNLOADS_DONE),
                (b, v) -> nav.prefs().setChannelEnabled(Notifier.DOWNLOADS_DONE, v));
        Pages.note(p, c, "Files are saved to the device Downloads folder. HTTP, HTTPS, blob and data downloads are supported.");
        return p.root;
    }

    public static View accessibility(Nav nav) {
        Context c = nav.ctx();
        Pages.Page p = Pages.create(nav, "Accessibility", false, null);
        TextView value = Ui.label(c, "Text scaling: " + nav.prefs().textScale() + "%", 16, Ui.text(c), false);
        value.setPadding(Ui.dp(c, 24), Ui.dp(c, 20), Ui.dp(c, 24), Ui.dp(c, 8));
        p.body.addView(value);
        SeekBar bar = new SeekBar(c);
        bar.setMax(150);
        bar.setProgress(nav.prefs().textScale() - 50);
        bar.setProgressTintList(android.content.res.ColorStateList.valueOf(Ui.accent(c)));
        bar.setThumbTintList(android.content.res.ColorStateList.valueOf(Ui.accent(c)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(Ui.dp(c, 24), 0, Ui.dp(c, 24), Ui.dp(c, 12));
        p.body.addView(bar, lp);
        TextView sample = Ui.label(c, "The quick brown fox jumps over the lazy dog.", 15, Ui.text2(c), false);
        sample.setPadding(Ui.dp(c, 24), Ui.dp(c, 8), Ui.dp(c, 24), Ui.dp(c, 16));
        p.body.addView(sample);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int progress, boolean fromUser) {
                int scale = progress + 50;
                value.setText("Text scaling: " + scale + "%");
                sample.setTextSize(15f * scale / 100f);
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {
                nav.prefs().setTextScale(s.getProgress() + 50);
                nav.applySettings();
            }
        });
        return p.root;
    }

    public static View languages(Nav nav) {
        Context c = nav.ctx();
        Pages.Page p = Pages.create(nav, "Languages", false, null);
        Pages.note(p, c, "Clearway uses your Android system language for its interface and sends the system "
                + "Accept-Language header to websites.");
        Pages.row(p, c, R.drawable.ic_language, "System language",
                java.util.Locale.getDefault().getDisplayLanguage(), null);
        p.body.addView(Ui.settingRow(c, R.drawable.ic_settings, "Open Android language settings", null, null, v -> {
            try { c.startActivity(new android.content.Intent(android.provider.Settings.ACTION_LOCALE_SETTINGS)); }
            catch (Exception e) { nav.toast("Settings unavailable"); }
        }));
        return p.root;
    }

    public static View clearData(Nav nav) {
        Context c = nav.ctx();
        Pages.Page p = Pages.create(nav, "Delete browsing data", false, null);
        CheckBox history = Ui.checkWidget(c, true);
        CheckBox cookies = Ui.checkWidget(c, true);
        CheckBox cache = Ui.checkWidget(c, true);
        CheckBox downloads = Ui.checkWidget(c, false);
        CheckBox site = Ui.checkWidget(c, false);
        p.body.addView(Ui.settingRow(c, R.drawable.ic_history, "Browsing history", null, history, v -> history.toggle()));
        p.body.addView(Ui.settingRow(c, R.drawable.ic_lock, "Cookies and site data", "Signs you out of most sites",
                cookies, v -> cookies.toggle()));
        p.body.addView(Ui.settingRow(c, R.drawable.ic_folder, "Cached images and files", null, cache, v -> cache.toggle()));
        p.body.addView(Ui.settingRow(c, R.drawable.ic_download, "Download list", "Files stay on your device",
                downloads, v -> downloads.toggle()));
        p.body.addView(Ui.settingRow(c, R.drawable.ic_tune, "Site settings and allowlist", null, site, v -> site.toggle()));
        p.body.addView(Ui.divider(c));
        p.body.addView(Ui.settingRow(c, R.drawable.ic_delete, "Delete data", null, null, v ->
                new AlertDialog.Builder(c).setTitle("Delete browsing data?")
                        .setMessage("This cannot be undone.")
                        .setPositiveButton("Delete", (d, w) -> {
                            nav.clearData(history.isChecked(), cookies.isChecked(), cache.isChecked(),
                                    downloads.isChecked(), site.isChecked());
                            nav.toast("Browsing data deleted");
                            nav.pop();
                        }).setNegativeButton("Cancel", null).show()));
        return p.root;
    }

    public static View about(Nav nav) {
        Context c = nav.ctx();
        Pages.Page p = Pages.create(nav, "About Clearway", false, null);
        LinearLayout head = Ui.column(c);
        head.setGravity(android.view.Gravity.CENTER_HORIZONTAL);
        head.setPadding(Ui.dp(c, 24), Ui.dp(c, 28), Ui.dp(c, 24), Ui.dp(c, 20));
        head.addView(Ui.icon(c, R.drawable.ic_shield, 56, Ui.accent(c)),
                new LinearLayout.LayoutParams(Ui.dp(c, 56), Ui.dp(c, 56)));
        TextView name = Ui.label(c, "Clearway", 26, Ui.text(c), true);
        name.setPadding(0, Ui.dp(c, 14), 0, 0);
        head.addView(name);
        TextView ver = Ui.label(c, "Version " + app.clearway.shield.BuildConfig.VERSION_NAME, 14, Ui.text2(c), false);
        ver.setPadding(0, Ui.dp(c, 6), 0, 0);
        head.addView(ver);
        p.body.addView(head);
        p.body.addView(Ui.divider(c));
        Pages.row(p, c, R.drawable.ic_public, "Engine", "Android System WebView", null);
        Pages.row(p, c, R.drawable.ic_shield, "Filter lists", "AdGuard + uBlock Origin lists", null);
        Pages.row(p, c, R.drawable.ic_lock, "Privacy", "No analytics, no account, no sync", null);
        Pages.note(p, c, "Clearway is an independent open-source browser. It is not affiliated with Google, "
                + "Chrome, AdGuard or uBlock Origin. Chrome is a trademark of Google LLC.\n\n"
                + "Licensed under GPL-3.0. Bundled components keep their own licences; see THIRD_PARTY.md in the source.");
        return p.root;
    }
}
