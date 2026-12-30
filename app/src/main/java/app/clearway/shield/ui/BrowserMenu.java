package app.clearway.shield.ui;

import android.content.Context;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.widget.TextView;

import app.clearway.shield.R;

/** Rounded overflow menu with the quick action row, matching the reference layout. */
public final class BrowserMenu {
    public interface Actions {
        void forward();
        void bookmark();
        boolean bookmarked();
        void downloads();
        void pageInfo();
        void reload();
        void newTab();
        void newIncognitoTab();
        void addToGroup();
        void history();
        void deleteData();
        void bookmarks();
        void recentTabs();
        void settings();
        void customizeHome();
        void help();
        void findInPage();
        void desktopSite();
        boolean desktopMode();
        void openInChrome();
        void compatibility();
        void pageTools();
        void share();
        void addToHome();
        void exit();
    }

    private BrowserMenu() {}

    public static void show(Nav nav, View anchor, Actions a) {
        Context c = nav.ctx();
        PopupWindow popup = new PopupWindow(null, 0, 0, true);
        LinearLayout panel = build(nav, a, popup);
        int width = Math.min(Ui.dp(c, 300), c.getResources().getDisplayMetrics().widthPixels - Ui.dp(c, 24));
        popup.setContentView(panel);
        popup.setWidth(width);
        popup.setHeight(ViewGroup.LayoutParams.WRAP_CONTENT);
        popup.setBackgroundDrawable(new ColorDrawable(0x00000000));
        popup.setOutsideTouchable(true);
        popup.setElevation(Ui.dp(c, 8));
        popup.showAsDropDown(anchor, 0, Ui.dp(c, 2), Gravity.END);
    }

    /** Panel content, separated so it can be measured and rendered in tests. */
    public static LinearLayout build(Nav nav, Actions a, PopupWindow popup) {
        Context c = nav.ctx();
        LinearLayout panel = Ui.column(c);
        panel.setBackground(Ui.roundRect(Ui.surface(c), Ui.dp(c, 18)));
        panel.setPadding(0, Ui.dp(c, 8), 0, Ui.dp(c, 8));
        panel.setElevation(Ui.dp(c, 8));

        LinearLayout quick = Ui.row(c);
        quick.setPadding(Ui.dp(c, 8), Ui.dp(c, 4), Ui.dp(c, 8), Ui.dp(c, 8));
        quick.addView(quickIcon(c, R.drawable.ic_arrow_forward, "Forward", v -> { popup.dismiss(); a.forward(); }));
        quick.addView(quickIcon(c, a.bookmarked() ? R.drawable.ic_star_filled : R.drawable.ic_star,
                "Bookmark", v -> { popup.dismiss(); a.bookmark(); }));
        quick.addView(quickIcon(c, R.drawable.ic_download, "Downloads", v -> { popup.dismiss(); a.downloads(); }));
        quick.addView(quickIcon(c, R.drawable.ic_info, "Page info", v -> { popup.dismiss(); a.pageInfo(); }));
        quick.addView(quickIcon(c, R.drawable.ic_refresh, "Reload", v -> { popup.dismiss(); a.reload(); }));
        panel.addView(quick);
        panel.addView(Ui.divider(c));

        ScrollView scroll = new ScrollView(c);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout items = Ui.column(c);
        items.setPadding(0, Ui.dp(c, 6), 0, Ui.dp(c, 6));
        add(items, c, R.drawable.ic_add_box, "New tab", () -> { popup.dismiss(); a.newTab(); });
        add(items, c, R.drawable.ic_incognito, "New Incognito tab", () -> { popup.dismiss(); a.newIncognitoTab(); });
        add(items, c, R.drawable.ic_grid, "Add tab to group", () -> { popup.dismiss(); a.addToGroup(); });
        items.addView(Ui.divider(c));
        add(items, c, R.drawable.ic_history, "History", () -> { popup.dismiss(); a.history(); });
        add(items, c, R.drawable.ic_delete, "Delete browsing data", () -> { popup.dismiss(); a.deleteData(); });
        items.addView(Ui.divider(c));
        add(items, c, R.drawable.ic_download_done, "Downloads", () -> { popup.dismiss(); a.downloads(); });
        add(items, c, R.drawable.ic_star_filled, "Bookmarks", () -> { popup.dismiss(); a.bookmarks(); });
        add(items, c, R.drawable.ic_devices, "Recent tabs", () -> { popup.dismiss(); a.recentTabs(); });
        add(items, c, R.drawable.ic_find, "Find in page", () -> { popup.dismiss(); a.findInPage(); });
        add(items, c, R.drawable.ic_desktop, nav.prefs().desktopMode() ? "Mobile site" : "Desktop site",
                () -> { popup.dismiss(); a.desktopSite(); });
        add(items, c, R.drawable.ic_public, "Open in Chrome",
                () -> { popup.dismiss(); a.openInChrome(); });
        add(items, c, R.drawable.ic_tune, "Site compatibility",
                () -> { popup.dismiss(); a.compatibility(); });
        add(items, c, R.drawable.ic_help, "Page tools",
                () -> { popup.dismiss(); a.pageTools(); });
        add(items, c, R.drawable.ic_share, "Share…", () -> { popup.dismiss(); a.share(); });
        items.addView(Ui.divider(c));
        add(items, c, R.drawable.ic_settings, "Settings", () -> { popup.dismiss(); a.settings(); });
        add(items, c, R.drawable.ic_edit, "Customize new tab page", () -> { popup.dismiss(); a.customizeHome(); });
        add(items, c, R.drawable.ic_add_box, "Add to Home screen", () -> { popup.dismiss(); a.addToHome(); });
        add(items, c, R.drawable.ic_help, "Help & feedback", () -> { popup.dismiss(); a.help(); });
        scroll.addView(items);
        int maxHeight = (int) (c.getResources().getDisplayMetrics().heightPixels * 0.72f);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        scroll.setLayoutParams(slp);
        panel.addView(scroll);
        panel.measure(View.MeasureSpec.makeMeasureSpec(Ui.dp(c, 300), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(maxHeight, View.MeasureSpec.AT_MOST));
        if (panel.getMeasuredHeight() > maxHeight) {
            scroll.getLayoutParams().height = maxHeight - Ui.dp(c, 80);
        }
        return panel;
    }

    private static View quickIcon(Context c, int res, String desc, View.OnClickListener l) {
        View v = Ui.iconButton(c, res, desc, l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(c, 48), 1);
        v.setLayoutParams(lp);
        return v;
    }

    private static void add(LinearLayout parent, Context c, int iconRes, String title, Runnable action) {
        LinearLayout row = Ui.row(c);
        row.setPadding(Ui.dp(c, 20), Ui.dp(c, 13), Ui.dp(c, 20), Ui.dp(c, 13));
        row.setBackgroundResource(R.drawable.ripple_row);
        ImageView iv = Ui.icon(c, iconRes, 22, Ui.icon(c));
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(Ui.dp(c, 22), Ui.dp(c, 22));
        ilp.rightMargin = Ui.dp(c, 22);
        row.addView(iv, ilp);
        TextView t = Ui.label(c, title, 16, Ui.text(c), false);
        row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        row.setOnClickListener(v -> action.run());
        parent.addView(row);
    }
}
