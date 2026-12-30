package app.clearway.shield.ui;

import android.content.Context;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import org.json.JSONArray;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import app.clearway.shield.R;
import app.clearway.shield.core.Urls;
import app.clearway.shield.data.Store;

/** Full-screen address entry with history/bookmark rows and optional remote suggestions. */
public final class Omnibox {
    private Omnibox() {}

    private static final AtomicInteger SEQ = new AtomicInteger();

    public static void edit(Nav nav, String initial) {
        Context c = nav.ctx();
        LinearLayout page = Ui.column(c);
        page.setBackgroundColor(Ui.surface(c));

        LinearLayout bar = Ui.row(c);
        bar.setPadding(Ui.dp(c, 10), Ui.dp(c, 8), Ui.dp(c, 6), Ui.dp(c, 8));
        LinearLayout pill = Ui.row(c);
        pill.setBackground(Ui.roundRect(Ui.surface(c), Ui.dp(c, 28)));
        pill.setElevation(Ui.dp(c, 2));
        pill.setPadding(Ui.dp(c, 14), 0, Ui.dp(c, 4), 0);
        pill.setMinimumHeight(Ui.dp(c, 54));

        ImageView lead = Ui.icon(c, R.drawable.ic_search, 20, Ui.accent(c));
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(Ui.dp(c, 20), Ui.dp(c, 20));
        llp.rightMargin = Ui.dp(c, 10);
        pill.addView(lead, llp);

        EditText input = new EditText(c);
        input.setBackground(null);
        input.setSingleLine(true);
        input.setTextSize(17);
        input.setTextColor(Ui.text(c));
        input.setHintTextColor(Ui.text2(c));
        input.setHint(R.string.omnibox_hint);
        input.setImeOptions(EditorInfo.IME_ACTION_GO);
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        input.setSelectAllOnFocus(true);
        input.setText(initial == null ? "" : initial);
        pill.addView(input, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        FrameLayout clear = Ui.iconButton(c, R.drawable.ic_close, "Clear", v -> input.setText(""));
        pill.addView(clear);
        pill.addView(Ui.iconButton(c, R.drawable.ic_mic, "Voice search", v -> VoiceSearch.start(nav)));
        bar.addView(pill, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        page.addView(bar);
        page.addView(Ui.divider(c));

        ScrollView scroll = new ScrollView(c);
        scroll.setBackgroundColor(Ui.surface(c));
        LinearLayout results = Ui.column(c);
        scroll.addView(results);
        page.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        nav.push(page);
        input.requestFocus();
        input.post(() -> {
            InputMethodManager imm = (InputMethodManager) c.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT);
        });

        Runnable submit = () -> {
            String q = input.getText().toString().trim();
            if (q.isEmpty()) return;
            hideKeyboard(c, input);
            nav.pop();
            nav.open(q);
        };
        input.setOnEditorActionListener((v, action, event) -> {
            if (action == EditorInfo.IME_ACTION_GO || action == EditorInfo.IME_ACTION_DONE
                    || (event != null && event.getAction() == KeyEvent.ACTION_DOWN
                    && event.getKeyCode() == KeyEvent.KEYCODE_ENTER)) {
                submit.run();
                return true;
            }
            return false;
        });

        int mySeq = SEQ.incrementAndGet();
        TextWatcher watcher = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int d) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int d) {}
            @Override public void afterTextChanged(Editable s) {
                String q = s.toString();
                render(nav, results, q, submit, mySeq);
            }
        };
        input.addTextChangedListener(watcher);
        render(nav, results, input.getText().toString(), submit, mySeq);
    }

    private static void render(Nav nav, LinearLayout box, String query, Runnable submit, int seq) {
        Context c = nav.ctx();
        box.removeAllViews();
        String q = query == null ? "" : query.trim();

        if (!q.isEmpty()) {
            box.addView(actionRow(nav, R.drawable.ic_search, q, "Search " + nav.prefs().searchName(),
                    v -> { hideKeyboard(c, box); nav.pop(); nav.open(nav.prefs().searchUrl(q)); }));
            if (looksLikeUrl(q)) {
                String url = q.contains("://") ? q : "https://" + q;
                box.addView(actionRow(nav, R.drawable.ic_public, q, "Open site",
                        v -> { hideKeyboard(c, box); nav.pop(); nav.open(url); }));
            }
        }
        List<Store.Entry> local = nav.store().search(q, 8);
        for (Store.Entry e : local) {
            boolean bookmark = nav.store().isBookmarked(e.url);
            View row = actionRow(nav, bookmark ? R.drawable.ic_star : R.drawable.ic_history,
                    e.title == null || e.title.isEmpty() ? Urls.host(e.url) : e.title, e.url,
                    v -> { hideKeyboard(c, box); nav.pop(); nav.open(e.url); });
            // Chrome: press and hold a suggestion to get rid of it. Same here, and it only ever
            // removes the entry the user is pointing at — never the whole list.
            row.setOnLongClickListener(v -> { confirmRemoval(nav, box, e, q, submit, seq); return true; });
            box.addView(row);
        }
        if (q.isEmpty()) {
            TextView hint = Ui.label(c, "Search with " + nav.prefs().searchName() + " or type a URL",
                    13.5f, Ui.text2(c), false);
            hint.setPadding(Ui.dp(c, 24), Ui.dp(c, 18), Ui.dp(c, 24), Ui.dp(c, 8));
            box.addView(hint);
        }
        if (nav.prefs().searchSuggestions() && q.length() >= 2 && !looksLikeUrl(q)) {
            fetchSuggestions(nav, box, q, seq);
        }
    }

    /**
     * What can be removed for one suggestion: a page saved in history can leave history, a saved
     * bookmark can be unsaved, and a row that came from neither (a suggestion from the network)
     * offers nothing at all.
     */
    public static List<String> removalActions(boolean bookmarked, boolean inHistory) {
        List<String> out = new ArrayList<>();
        if (inHistory) out.add("Remove from history");
        if (bookmarked) out.add("Remove bookmark");
        return out;
    }

    /** @return true when something was deleted and the list has to be drawn again. */
    public static boolean applyRemoval(Nav nav, Store.Entry e, String action) {
        if ("Remove from history".equals(action)) {
            nav.store().removeHistory(e.url);
            nav.toast("Suggestion removed");
            return true;
        }
        if ("Remove bookmark".equals(action)) {
            nav.store().removeBookmark(e.url);
            nav.toast("Bookmark removed");
            return true;
        }
        return false;
    }

    private static void confirmRemoval(Nav nav, LinearLayout box, Store.Entry e,
                                       String q, Runnable submit, int seq) {
        List<String> actions = removalActions(nav.store().isBookmarked(e.url),
                nav.store().hasHistory(e.url));
        if (actions.isEmpty()) return;
        CharSequence[] labels = actions.toArray(new CharSequence[0]);
        new AlertDialog.Builder(nav.ctx())
                .setTitle(e.title == null || e.title.isEmpty() ? Urls.host(e.url) : e.title)
                .setItems(labels, (d, w) -> {
                    if (applyRemoval(nav, e, actions.get(w))) render(nav, box, q, submit, seq);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private static void fetchSuggestions(Nav nav, LinearLayout box, String q, int seq) {
        String suggestUrl = nav.prefs().suggestUrl(q);
        if (suggestUrl == null) return;
        new Thread(() -> {
            List<String> out = new ArrayList<>();
            HttpURLConnection conn = null;
            try {
                URL u = new URL(suggestUrl);
                conn = (HttpURLConnection) u.openConnection();
                conn.setConnectTimeout(4000);
                conn.setReadTimeout(4000);
                conn.setRequestProperty("Accept", "application/json");
                try (BufferedReader r = new BufferedReader(
                        new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                    StringBuilder sb = new StringBuilder();
                    String line;
                    while ((line = r.readLine()) != null) sb.append(line);
                    JSONArray arr = new JSONArray(sb.toString());
                    JSONArray items = arr.length() > 1 && arr.get(1) instanceof JSONArray
                            ? arr.getJSONArray(1) : arr;
                    for (int i = 0; i < items.length() && out.size() < 5; i++) {
                        Object o = items.get(i);
                        if (o instanceof String) out.add((String) o);
                        else if (o instanceof org.json.JSONObject) {
                            String s = ((org.json.JSONObject) o).optString("phrase", "");
                            if (!s.isEmpty()) out.add(s);
                        }
                    }
                }
            } catch (Exception ignored) {
            } finally { if (conn != null) conn.disconnect(); }
            if (out.isEmpty() || seq != SEQ.get()) return;
            android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
            h.post(() -> {
                if (seq != SEQ.get()) return;
                Context c = nav.ctx();
                for (String s : out) {
                    box.addView(actionRow(nav, R.drawable.ic_search, s, null,
                            v -> { hideKeyboard(c, box); nav.pop(); nav.open(nav.prefs().searchUrl(s)); }));
                }
            });
        }, "suggest").start();
    }

    private static View actionRow(Nav nav, int iconRes, String title, String sub, View.OnClickListener click) {
        Context c = nav.ctx();
        LinearLayout row = Ui.row(c);
        row.setPadding(Ui.dp(c, 22), Ui.dp(c, 12), Ui.dp(c, 14), Ui.dp(c, 12));
        row.setBackgroundResource(R.drawable.ripple_row);
        ImageView iv = Ui.icon(c, iconRes, 20, Ui.text2(c));
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(Ui.dp(c, 20), Ui.dp(c, 20));
        ilp.rightMargin = Ui.dp(c, 22);
        row.addView(iv, ilp);
        LinearLayout text = Ui.column(c);
        TextView t = Ui.label(c, title, 16, Ui.text(c), false);
        t.setMaxLines(1);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        text.addView(t);
        if (sub != null) {
            TextView s = Ui.label(c, sub, 12.5f, Ui.text2(c), false);
            s.setMaxLines(1);
            s.setEllipsize(android.text.TextUtils.TruncateAt.END);
            s.setPadding(0, Ui.dp(c, 2), 0, 0);
            text.addView(s);
        }
        row.addView(text, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        ImageView fill = Ui.icon(c, R.drawable.ic_arrow_upward, 18, Ui.text2(c));
        fill.setRotation(-45);
        row.addView(fill, new LinearLayout.LayoutParams(Ui.dp(c, 18), Ui.dp(c, 18)));
        row.setOnClickListener(click);
        return row;
    }

    private static boolean looksLikeUrl(String q) {
        return !q.contains(" ") && (q.contains(".") || q.startsWith("localhost") || q.contains("://"));
    }

    static void hideKeyboard(Context c, View v) {
        InputMethodManager imm = (InputMethodManager) c.getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(v.getWindowToken(), 0);
    }
}
