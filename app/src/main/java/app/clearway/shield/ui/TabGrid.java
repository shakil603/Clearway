package app.clearway.shield.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

import app.clearway.shield.R;
import app.clearway.shield.browser.BrowserTab;
import app.clearway.shield.core.Urls;

/** Chrome-style tab overview: two-column cards with close buttons and a bottom action bar. */
public final class TabGrid {
    public interface Controller {
        List<BrowserTab> tabs(boolean incognito);
        boolean incognitoMode();
        int activeId();
        void select(int id);
        void close(int id);
        void closeAll();
        void newTabFromGrid(boolean incognito);
        void switchMode(boolean incognito);
        void menu(View anchor);
        void done();
    }

    private TabGrid() {}

    public static View build(Nav nav, Controller ctl) {
        Context c = nav.ctx();
        boolean incog = ctl.incognitoMode();
        LinearLayout root = Ui.column(c);
        root.setBackgroundColor(incog ? 0xFF1B1C1E : Ui.home(c));

        LinearLayout top = Ui.row(c);
        top.setPadding(Ui.dp(c, 8), Ui.dp(c, 6), Ui.dp(c, 8), Ui.dp(c, 6));
        TextView title = Ui.label(c, incog ? "Incognito tabs" : "Tabs", 20, Ui.text(c), true);
        title.setPadding(Ui.dp(c, 12), 0, 0, 0);
        top.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        top.addView(Ui.iconButton(c, R.drawable.ic_incognito, "Incognito tabs",
                v -> ctl.switchMode(!incog)));
        top.addView(Ui.iconButton(c, R.drawable.ic_more_vert, "More options", ctl::menu));
        root.addView(top);

        ScrollView scroll = new ScrollView(c);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout wrap = Ui.column(c);
        wrap.setPadding(Ui.dp(c, 12), Ui.dp(c, 8), Ui.dp(c, 12), Ui.dp(c, 16));
        List<BrowserTab> tabs = ctl.tabs(incog);
        if (tabs.isEmpty()) {
            TextView empty = Ui.label(c, incog ? "No incognito tabs" : "No open tabs", 16, Ui.text2(c), false);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(0, Ui.dp(c, 60), 0, Ui.dp(c, 60));
            wrap.addView(empty);
        } else {
            GridLayout grid = new GridLayout(c);
            grid.setColumnCount(2);
            int screen = c.getResources().getDisplayMetrics().widthPixels;
            int cell = (screen - Ui.dp(c, 36)) / 2;
            for (BrowserTab t : tabs) grid.addView(card(nav, ctl, t, cell, t.id == ctl.activeId()));
            wrap.addView(grid);
        }
        scroll.addView(wrap);
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        root.addView(Ui.divider(c));
        LinearLayout bottom = Ui.row(c);
        bottom.setPadding(Ui.dp(c, 8), Ui.dp(c, 6), Ui.dp(c, 8), Ui.dp(c, 6));
        bottom.addView(Ui.iconButton(c, R.drawable.ic_add, "New tab", v -> ctl.newTabFromGrid(incog)));
        TextView count = Ui.label(c, tabs.size() + (tabs.size() == 1 ? " tab" : " tabs"), 14, Ui.text2(c), false);
        count.setGravity(Gravity.CENTER);
        bottom.addView(count, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView done = Ui.label(c, "Done", 15, Ui.accent(c), true);
        done.setPadding(Ui.dp(c, 16), Ui.dp(c, 12), Ui.dp(c, 16), Ui.dp(c, 12));
        done.setBackgroundResource(R.drawable.ripple_row);
        done.setOnClickListener(v -> ctl.done());
        bottom.addView(done);
        root.addView(bottom);
        return root;
    }

    private static View card(Nav nav, Controller ctl, BrowserTab t, int width, boolean active) {
        Context c = nav.ctx();
        LinearLayout card = Ui.column(c);
        GridLayout.LayoutParams glp = new GridLayout.LayoutParams();
        glp.width = width;
        glp.setMargins(Ui.dp(c, 6), Ui.dp(c, 6), Ui.dp(c, 6), Ui.dp(c, 6));
        card.setLayoutParams(glp);
        card.setBackground(Ui.roundRect(Ui.surface(c), Ui.dp(c, 16)));
        card.setClipToOutline(true);
        card.setElevation(Ui.dp(c, active ? 6 : 1));
        if (active) {
            android.graphics.drawable.GradientDrawable d = Ui.roundRect(Ui.surface(c), Ui.dp(c, 16));
            d.setStroke(Ui.dp(c, 2), Ui.accent(c));
            card.setBackground(d);
        }

        LinearLayout head = Ui.row(c);
        head.setPadding(Ui.dp(c, 12), Ui.dp(c, 10), Ui.dp(c, 4), Ui.dp(c, 10));
        if (t.icon != null) {
            ImageView fav = new ImageView(c);
            fav.setImageBitmap(t.icon);
            LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(Ui.dp(c, 16), Ui.dp(c, 16));
            flp.rightMargin = Ui.dp(c, 8);
            head.addView(fav, flp);
        } else {
            ImageView fav = Ui.icon(c, t.incognito ? R.drawable.ic_incognito : R.drawable.ic_public, 16, Ui.text2(c));
            LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(Ui.dp(c, 16), Ui.dp(c, 16));
            flp.rightMargin = Ui.dp(c, 8);
            head.addView(fav, flp);
        }
        String label = t.isHome() ? (t.incognito ? "Incognito tab" : "New tab")
                : (t.title == null || t.title.isEmpty() ? Urls.host(t.url) : t.title);
        TextView title = Ui.label(c, label, 13.5f, Ui.text(c), false);
        title.setMaxLines(1);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        head.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        FrameLayout close = Ui.iconButton(c, R.drawable.ic_close, "Close tab", v -> ctl.close(t.id));
        head.addView(close, new LinearLayout.LayoutParams(Ui.dp(c, 36), Ui.dp(c, 36)));
        card.addView(head);

        FrameLayout body = new FrameLayout(c);
        body.setBackgroundColor(t.incognito ? 0xFF2A2B2E : Ui.home(c));
        int h = (int) (width * 1.15f);
        card.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, h));
        Bitmap thumb = t.thumbnail;
        if (thumb != null && !thumb.isRecycled()) {
            ImageView iv = new ImageView(c);
            iv.setImageBitmap(thumb);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            body.addView(iv, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        } else {
            TextView letter = Ui.label(c, t.isHome() ? "+" : Ui.initial(Urls.host(t.url)), 30,
                    Ui.text2(c), true);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.gravity = Gravity.CENTER;
            body.addView(letter, lp);
        }
        card.setOnClickListener(v -> ctl.select(t.id));
        return card;
    }
}
