package app.clearway.shield.ui;

import android.content.Context;
import android.graphics.Typeface;
import android.text.Spannable;
import android.text.SpannableString;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import app.clearway.shield.R;
import app.clearway.shield.core.Urls;
import app.clearway.shield.data.Store;

/** New tab page: wordmark, search pill, shortcut card and a "jump back in" card. */
public final class HomePage {
    private HomePage() {}

    public static View build(Nav nav) {
        Context c = nav.ctx();
        ScrollView scroll = new ScrollView(c);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(Ui.home(c));
        scroll.setVerticalScrollBarEnabled(false);

        LinearLayout body = Ui.column(c);
        body.setPadding(Ui.dp(c, 20), Ui.dp(c, 24), Ui.dp(c, 20), Ui.dp(c, 40));
        scroll.addView(body, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        if (nav.incognito()) {
            body.addView(incognitoCard(nav));
            return scroll;
        }

        body.addView(wordmark(c));
        body.addView(Ui.space(c, 26));
        body.addView(searchPill(nav));
        body.addView(Ui.space(c, 24));
        if (nav.prefs().showHomeShortcuts()) {
            View card = shortcutCard(nav);
            if (card != null) { body.addView(card); body.addView(Ui.space(c, 16)); }
        }
        if (nav.prefs().showJumpBackIn()) {
            View card = jumpBackCard(nav);
            if (card != null) { body.addView(card); body.addView(Ui.space(c, 16)); }
        }
        body.addView(shieldCard(nav));
        return scroll;
    }

    private static TextView wordmark(Context c) {
        String name = "Clearway";
        int[] colors = {0xFF4285F4, 0xFFEA4335, 0xFFFBBC05, 0xFF4285F4, 0xFF34A853, 0xFFEA4335, 0xFF4285F4, 0xFF34A853};
        SpannableString s = new SpannableString(name);
        for (int i = 0; i < name.length(); i++) {
            s.setSpan(new ForegroundColorSpan(colors[i % colors.length]), i, i + 1, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(44);
        t.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        t.setGravity(Gravity.CENTER);
        t.setLetterSpacing(-0.02f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(c, 28);
        t.setLayoutParams(lp);
        return t;
    }

    private static View searchPill(Nav nav) {
        Context c = nav.ctx();
        LinearLayout pill = Ui.row(c);
        pill.setBackground(Ui.roundRect(Ui.pill(c), Ui.dp(c, 30)));
        pill.setPadding(Ui.dp(c, 18), 0, Ui.dp(c, 8), 0);
        pill.setMinimumHeight(Ui.dp(c, 60));

        ImageView lead = Ui.icon(c, R.drawable.ic_search, 22, Ui.accent(c));
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(Ui.dp(c, 22), Ui.dp(c, 22));
        llp.rightMargin = Ui.dp(c, 12);
        pill.addView(lead, llp);

        TextView hint = Ui.label(c, "Search or type URL", 17, Ui.text2(c), false);
        pill.addView(hint, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        pill.addView(Ui.iconButton(c, R.drawable.ic_mic, "Voice search", v -> VoiceSearch.start(nav)));
        // Must not jump to a built-in site: the user chose their own search engine.
        if (nav.prefs().cameraButton()) {
            pill.addView(Ui.iconButton(c, R.drawable.ic_camera, "Search by image",
                    v -> ImageSearchPage.open(nav)));
        }
        pill.setOnClickListener(v -> Omnibox.edit(nav, ""));
        return pill;
    }

    private static View shortcutCard(Nav nav) {
        Context c = nav.ctx();
        List<Store.Entry> pinned = nav.store().shortcuts();
        List<Store.Entry> items = new ArrayList<>(pinned);
        if (nav.prefs().suggestHomeSites()) {
            for (Store.Entry e : nav.store().topSites(8)) {
                boolean dup = false;
                for (Store.Entry q : pinned) if (Urls.key(q.url).equals(Urls.key(e.url))) { dup = true; break; }
                if (!dup) items.add(e);
                if (items.size() >= 8) break;
            }
        }
        LinearLayout card = Ui.column(c);
        card.setBackground(Ui.roundRect(Ui.surface(c), Ui.dp(c, 24)));
        card.setPadding(Ui.dp(c, 8), Ui.dp(c, 20), Ui.dp(c, 8), Ui.dp(c, 16));

        if (items.isEmpty()) {
            TextView empty = Ui.label(c, "Nothing saved yet — use Menu → Add to new tab page",
                    14, Ui.text2(c), false);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(0, Ui.dp(c, 6), 0, Ui.dp(c, 10));
            card.addView(empty);
        } else {
            GridLayout grid = new GridLayout(c);
            grid.setColumnCount(4);
            grid.setUseDefaultMargins(false);
            int width = c.getResources().getDisplayMetrics().widthPixels - Ui.dp(c, 56);
            int cell = width / 4;
            for (int i = 0; i < Math.min(8, items.size()); i++) {
                Store.Entry e = items.get(i);
                grid.addView(shortcut(nav, e, cell));
            }
            card.addView(grid);
        }
        LinearLayout add = Ui.row(c);
        add.setGravity(Gravity.CENTER);
        add.setPadding(0, Ui.dp(c, 12), 0, 0);
        ImageView plus = Ui.icon(c, R.drawable.ic_add, 18, Ui.accent(c));
        add.addView(plus);
        TextView t = Ui.label(c, "Add shortcut", 14, Ui.accent(c), true);
        t.setPadding(Ui.dp(c, 6), 0, 0, 0);
        add.addView(t);
        add.setOnClickListener(v -> Omnibox.edit(nav, ""));
        card.addView(add);
        return card;
    }

    private static View shortcut(Nav nav, Store.Entry e, int cell) {
        Context c = nav.ctx();
        LinearLayout box = Ui.column(c);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(Ui.dp(c, 2), Ui.dp(c, 6), Ui.dp(c, 2), Ui.dp(c, 6));
        box.setLayoutParams(new GridLayout.LayoutParams());
        box.setMinimumWidth(cell);
        box.setBackgroundResource(R.drawable.ripple_row);

        String host = Urls.host(e.url);
        FrameLayout circle = new FrameLayout(c);
        circle.setBackground(Ui.oval(Ui.blend(Ui.colorFor(host), Ui.surface(c), 0.16f)));
        circle.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(c, 52), Ui.dp(c, 52)));
        TextView letter = Ui.label(c, Ui.initial(host), 20, Ui.colorFor(host), true);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.CENTER;
        circle.addView(letter, lp);
        box.addView(circle);

        TextView label = Ui.label(c, e.title == null || e.title.isEmpty() ? host : e.title, 12, Ui.text(c), false);
        label.setMaxLines(1);
        label.setEllipsize(android.text.TextUtils.TruncateAt.END);
        label.setGravity(Gravity.CENTER);
        label.setMaxWidth(cell - Ui.dp(c, 6));
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = Ui.dp(c, 8);
        box.addView(label, tlp);

        box.setOnClickListener(v -> nav.open(e.url));
        box.setOnLongClickListener(v -> {
            new androidx.appcompat.app.AlertDialog.Builder(c)
                    .setTitle(host)
                    .setItems(new CharSequence[]{"Open in new tab", "Remove shortcut", "Pin shortcut"}, (d, w) -> {
                        if (w == 0) nav.openNewTab(e.url, nav.incognito());
                        else if (w == 1) { nav.store().removeShortcut(e.url); nav.refreshHome(); }
                        else { nav.store().pinShortcut(e.url, e.title); nav.refreshHome(); }
                    }).show();
            return true;
        });
        return box;
    }

    private static View jumpBackCard(Nav nav) {
        Context c = nav.ctx();
        // Chrome shows recently closed tabs here — not the whole browsing history, which is what
        // made this card look like it was saving things on its own.
        List<Store.Entry> recent = nav.store().closedTabs();
        if (recent.isEmpty()) return null;
        LinearLayout card = Ui.column(c);
        card.setBackground(Ui.roundRect(Ui.surface(c), Ui.dp(c, 24)));
        card.setPadding(0, Ui.dp(c, 16), 0, Ui.dp(c, 6));
        LinearLayout head = Ui.row(c);
        head.setPadding(Ui.dp(c, 20), 0, Ui.dp(c, 12), Ui.dp(c, 8));
        TextView title = Ui.label(c, "Jump back in", 16, Ui.text(c), true);
        head.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView clear = Ui.label(c, "Clear all", 13.5f, Ui.accent(c), true);
        clear.setOnClickListener(v -> { nav.store().clearClosedTabs(); nav.refreshHome(); });
        head.addView(clear);
        card.addView(head);
        int n = 0;
        for (Store.Entry e : recent) {
            if (n++ >= 5) break;
            card.addView(entryRow(nav, e, () -> {
                nav.store().removeClosedTab(e.url);
                nav.refreshHome();
            }));
        }
        return card;
    }

    /** Same row as the history list uses, plus the X that drops it from "Jump back in". */
    static View entryRow(Nav nav, Store.Entry e, Runnable onDismiss) {
        LinearLayout row = (LinearLayout) entryRow(nav, e);
        if (onDismiss != null) {
            row.addView(Ui.iconButton(nav.ctx(), R.drawable.ic_close, "Remove from Jump back in",
                    v -> onDismiss.run()));
        }
        return row;
    }

    static View entryRow(Nav nav, Store.Entry e) {
        Context c = nav.ctx();
        LinearLayout row = Ui.row(c);
        row.setPadding(Ui.dp(c, 20), Ui.dp(c, 10), Ui.dp(c, 16), Ui.dp(c, 10));
        row.setBackgroundResource(R.drawable.ripple_row);
        String host = Urls.host(e.url);
        FrameLayout badge = new FrameLayout(c);
        badge.setBackground(Ui.oval(Ui.blend(Ui.colorFor(host), Ui.surface(c), 0.18f)));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(Ui.dp(c, 40), Ui.dp(c, 40));
        blp.rightMargin = Ui.dp(c, 16);
        TextView letter = Ui.label(c, Ui.initial(host), 16, Ui.colorFor(host), true);
        FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        flp.gravity = Gravity.CENTER;
        badge.addView(letter, flp);
        row.addView(badge, blp);

        LinearLayout box = Ui.column(c);
        TextView title = Ui.label(c, e.title == null || e.title.isEmpty() ? host : e.title, 15, Ui.text(c), false);
        title.setMaxLines(1);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        TextView sub = Ui.label(c, host, 12.5f, Ui.text2(c), false);
        sub.setMaxLines(1);
        sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
        sub.setPadding(0, Ui.dp(c, 3), 0, 0);
        box.addView(title);
        box.addView(sub);
        row.addView(box, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        row.setOnClickListener(v -> nav.open(e.url));
        return row;
    }

    private static View shieldCard(Nav nav) {
        Context c = nav.ctx();
        LinearLayout card = Ui.row(c);
        card.setBackground(Ui.roundRect(Ui.surface(c), Ui.dp(c, 24)));
        card.setPadding(Ui.dp(c, 20), Ui.dp(c, 18), Ui.dp(c, 20), Ui.dp(c, 18));
        ImageView shield = Ui.icon(c, R.drawable.ic_shield, 26, Ui.accent(c));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(Ui.dp(c, 26), Ui.dp(c, 26));
        slp.rightMargin = Ui.dp(c, 16);
        card.addView(shield, slp);
        LinearLayout box = Ui.column(c);
        box.addView(Ui.label(c, nav.prefs().shieldingEnabled() ? "Shield is on" : "Shield is off", 15, Ui.text(c), true));
        TextView sub = Ui.label(c, "Ads, trackers and pop-ups blocked in this browser", 12.5f, Ui.text2(c), false);
        sub.setPadding(0, Ui.dp(c, 3), 0, 0);
        box.addView(sub);
        card.addView(box, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        card.setOnClickListener(v -> nav.push(SettingsPage.shield(nav)));
        return card;
    }

    private static View incognitoCard(Nav nav) {
        Context c = nav.ctx();
        LinearLayout card = Ui.column(c);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(Ui.dp(c, 12), Ui.dp(c, 60), Ui.dp(c, 12), 0);
        ImageView hat = Ui.icon(c, R.drawable.ic_incognito, 64, Ui.text(c));
        card.addView(hat, new LinearLayout.LayoutParams(Ui.dp(c, 64), Ui.dp(c, 64)));
        TextView title = Ui.label(c, "You've gone incognito", 22, Ui.text(c), true);
        title.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = Ui.dp(c, 20);
        card.addView(title, tlp);
        TextView body = Ui.label(c,
                "Pages you view in incognito tabs won't appear in your history, and cookies and site data are cleared when you close all incognito tabs.\n\n"
                        + "Ad and popup blocking stays on. Downloads you keep and bookmarks you add are saved.\n\n"
                        + "Your network provider, employer or the sites you visit can still see your activity.",
                14.5f, Ui.text2(c), false);
        body.setGravity(Gravity.CENTER);
        body.setLineSpacing(Ui.dp(c, 2), 1f);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = Ui.dp(c, 16);
        card.addView(body, blp);
        card.addView(Ui.space(c, 24));
        card.addView(searchPill(nav));
        return card;
    }
}
