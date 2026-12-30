package app.clearway.shield.ui;

import android.content.Context;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import app.clearway.shield.R;

/** Shared page chrome: teal back arrow + title toolbar over a scrolling body. */
public final class Pages {
    private Pages() {}

    public static final class Page {
        public final LinearLayout root;
        public final LinearLayout body;
        public final LinearLayout toolbar;
        Page(LinearLayout root, LinearLayout body, LinearLayout toolbar) {
            this.root = root; this.body = body; this.toolbar = toolbar;
        }
    }

    public static Page create(Nav nav, String title, boolean search, Runnable onSearch) {
        Context c = nav.ctx();
        LinearLayout root = Ui.column(c);
        root.setBackgroundColor(Ui.surface(c));

        LinearLayout bar = Ui.row(c);
        bar.setBackgroundColor(Ui.surface(c));
        bar.setPadding(Ui.dp(c, 4), Ui.dp(c, 4), Ui.dp(c, 4), Ui.dp(c, 4));
        bar.setMinimumHeight(Ui.dp(c, 60));
        bar.addView(Ui.iconButton(c, R.drawable.ic_arrow_back, "Navigate up", v -> nav.pop()));
        TextView t = Ui.label(c, title, 22, Ui.accent(c), true);
        t.setPadding(Ui.dp(c, 12), 0, 0, 0);
        bar.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        if (search && onSearch != null) {
            bar.addView(Ui.iconButton(c, R.drawable.ic_search, "Search", v -> onSearch.run()));
        }
        root.addView(bar);

        ScrollView scroll = new ScrollView(c);
        scroll.setBackgroundColor(Ui.surface(c));
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout body = Ui.column(c);
        body.setPadding(0, Ui.dp(c, 4), 0, Ui.dp(c, 24));
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        return new Page(root, body, bar);
    }

    public static void section(Page p, Context c, String title) {
        if (p.body.getChildCount() > 0) p.body.addView(Ui.divider(c));
        p.body.addView(Ui.sectionHeader(c, title));
    }

    public static void row(Page p, Context c, Integer icon, String title, String summary, View.OnClickListener l) {
        p.body.addView(Ui.settingRow(c, icon, title, summary, null, l));
    }

    public static void arrowRow(Page p, Context c, Integer icon, String title, String summary, View.OnClickListener l) {
        android.widget.ImageView chev = Ui.icon(c, R.drawable.ic_chevron_right, 22, Ui.text2(c));
        p.body.addView(Ui.settingRow(c, icon, title, summary, chev, l));
    }

    public static void toggle(Page p, Context c, Integer icon, String title, String summary,
                              boolean checked, android.widget.CompoundButton.OnCheckedChangeListener l) {
        p.body.addView(Ui.switchRow(c, icon, title, summary, checked, l));
    }

    public static void note(Page p, Context c, String text) {
        TextView t = Ui.label(c, text, 13, Ui.text2(c), false);
        t.setPadding(Ui.dp(c, 24), Ui.dp(c, 10), Ui.dp(c, 24), Ui.dp(c, 10));
        t.setLineSpacing(Ui.dp(c, 2), 1f);
        p.body.addView(t);
    }

    /** Simple in-page filter box used by History / Bookmarks / Settings search. */
    public static EditText searchField(Context c, String hint, java.util.function.Consumer<String> onText) {
        EditText e = new EditText(c);
        e.setHint(hint);
        e.setSingleLine(true);
        e.setTextSize(16);
        e.setTextColor(Ui.text(c));
        e.setHintTextColor(Ui.text2(c));
        e.setBackground(Ui.roundRect(Ui.pill(c), Ui.dp(c, 24)));
        e.setPadding(Ui.dp(c, 18), Ui.dp(c, 12), Ui.dp(c, 18), Ui.dp(c, 12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(Ui.dp(c, 20), Ui.dp(c, 8), Ui.dp(c, 20), Ui.dp(c, 12));
        e.setLayoutParams(lp);
        e.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int d) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int d) {}
            @Override public void afterTextChanged(Editable s) { onText.accept(s.toString()); }
        });
        return e;
    }

    public static void empty(Context c, LinearLayout body, String message) {
        TextView t = Ui.label(c, message, 15, Ui.text2(c), false);
        t.setGravity(Gravity.CENTER);
        t.setPadding(Ui.dp(c, 24), Ui.dp(c, 48), Ui.dp(c, 24), Ui.dp(c, 48));
        body.addView(t);
    }
}
