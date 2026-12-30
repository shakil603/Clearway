package app.clearway.shield.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.android.material.switchmaterial.SwitchMaterial;

import app.clearway.shield.R;

/** Small view factory so every screen shares the same spacing, colour and type scale. */
public final class Ui {
    private Ui() {}

    public static int dp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics()));
    }

    public static int attr(Context c, int attr) {
        TypedValue tv = new TypedValue();
        c.getTheme().resolveAttribute(attr, tv, true);
        return tv.type >= TypedValue.TYPE_FIRST_COLOR_INT && tv.type <= TypedValue.TYPE_LAST_COLOR_INT
                ? tv.data : c.getColor(android.R.color.black);
    }

    public static int text(Context c) { return attr(c, R.attr.cwText); }
    public static int text2(Context c) { return attr(c, R.attr.cwText2); }
    public static int accent(Context c) { return attr(c, R.attr.cwAccent); }
    public static int dividerColor(Context c) { return attr(c, R.attr.cwDivider); }
    public static int icon(Context c) { return attr(c, R.attr.cwIcon); }
    public static int home(Context c) { return attr(c, R.attr.cwHomeBg); }
    public static int pill(Context c) { return attr(c, R.attr.cwPill); }
    public static int surface(Context c) { return attr(c, R.attr.cwSurface); }

    public static LinearLayout column(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    public static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    public static TextView label(Context c, String s, float sp, int color, boolean medium) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setTypeface(Typeface.create(medium ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
        t.setIncludeFontPadding(false);
        return t;
    }

    public static ImageView icon(Context c, int res, int sizeDp, int tint) {
        ImageView iv = new ImageView(c);
        iv.setImageResource(res);
        iv.setImageTintList(ColorStateList.valueOf(tint));
        iv.setLayoutParams(new LinearLayout.LayoutParams(dp(c, sizeDp), dp(c, sizeDp)));
        return iv;
    }

    public static FrameLayout iconButton(Context c, int res, String desc, View.OnClickListener l) {
        FrameLayout f = new FrameLayout(c);
        f.setLayoutParams(new LinearLayout.LayoutParams(dp(c, 48), dp(c, 48)));
        f.setBackgroundResource(R.drawable.ripple_round);
        f.setContentDescription(desc);
        f.setFocusable(true);
        ImageView iv = icon(c, res, 24, icon(c));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(dp(c, 24), dp(c, 24));
        lp.gravity = Gravity.CENTER;
        f.addView(iv, lp);
        f.setOnClickListener(l);
        return f;
    }

    public static View divider(Context c) {
        View v = new View(c);
        v.setBackgroundColor(dividerColor(c));
        v.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(c, 1)));
        return v;
    }

    public static View space(Context c, int h) {
        View v = new View(c);
        v.setLayoutParams(new LinearLayout.LayoutParams(1, dp(c, h)));
        return v;
    }

    public static TextView sectionHeader(Context c, String title) {
        TextView t = label(c, title, 14, accent(c), true);
        t.setPadding(dp(c, 24), dp(c, 20), dp(c, 24), dp(c, 8));
        return t;
    }

    /** Standard settings row: optional icon, title, optional summary, optional trailing widget. */
    public static LinearLayout settingRow(Context c, Integer iconRes, String title, String summary,
                                          View trailing, View.OnClickListener click) {
        LinearLayout r = row(c);
        r.setMinimumHeight(dp(c, summary == null ? 60 : 74));
        r.setPadding(dp(c, 20), dp(c, 12), dp(c, 20), dp(c, 12));
        r.setBackgroundResource(R.drawable.ripple_row);
        if (iconRes != null) {
            ImageView iv = icon(c, iconRes, 24, icon(c));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(c, 24), dp(c, 24));
            lp.rightMargin = dp(c, 24);
            r.addView(iv, lp);
        }
        LinearLayout box = column(c);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        box.addView(label(c, title, 17, text(c), false));
        if (summary != null) {
            TextView s = label(c, summary, 13.5f, text2(c), false);
            s.setPadding(0, dp(c, 4), 0, 0);
            box.addView(s);
        }
        r.addView(box, blp);
        if (trailing != null) {
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tlp.leftMargin = dp(c, 12);
            r.addView(trailing, tlp);
        }
        if (click != null) {
            r.setOnClickListener(click);
            // A radio/checkbox used as a visual indicator must not consume the tap
            // before the row's selection listener runs (the old search-engine bug).
            if (trailing instanceof android.widget.CompoundButton) {
                trailing.setClickable(false);
                trailing.setFocusable(false);
            }
        }
        return r;
    }

    public static SwitchMaterial switchWidget(Context c, boolean checked) {
        SwitchMaterial s = new SwitchMaterial(c);
        s.setChecked(checked);
        s.setShowText(false);
        int on = accent(c);
        int[][] states = {{android.R.attr.state_checked}, {-android.R.attr.state_checked}};
        s.setThumbTintList(new ColorStateList(states, new int[]{on, c.getResources().getColor(R.color.light_surface2, c.getTheme())}));
        s.setTrackTintList(new ColorStateList(states, new int[]{blend(on, surface(c), 0.45f), blend(icon(c), surface(c), 0.55f)}));
        return s;
    }

    public static LinearLayout switchRow(Context c, Integer iconRes, String title, String summary,
                                         boolean checked, android.widget.CompoundButton.OnCheckedChangeListener l) {
        SwitchMaterial s = switchWidget(c, checked);
        LinearLayout r = settingRow(c, iconRes, title, summary, s, v -> s.toggle());
        s.setOnCheckedChangeListener(l);
        return r;
    }

    public static CheckBox checkWidget(Context c, boolean checked) {
        CheckBox cb = new CheckBox(c);
        android.graphics.drawable.StateListDrawable d = new android.graphics.drawable.StateListDrawable();
        android.graphics.drawable.Drawable on = tinted(c, R.drawable.ic_check_box, accent(c));
        android.graphics.drawable.Drawable off = tinted(c, R.drawable.ic_check_box_blank, accent(c));
        d.addState(new int[]{android.R.attr.state_checked}, on);
        d.addState(new int[]{}, off);
        cb.setButtonDrawable(d);
        cb.setChecked(checked);
        cb.setMinWidth(0);
        cb.setMinHeight(0);
        cb.setPadding(0, 0, 0, 0);
        return cb;
    }

    public static android.graphics.drawable.Drawable tinted(Context c, int res, int color) {
        android.graphics.drawable.Drawable d = androidx.core.content.ContextCompat.getDrawable(c, res);
        if (d == null) return null;
        d = d.mutate();
        androidx.core.graphics.drawable.DrawableCompat.setTint(d, color);
        return d;
    }

    /** Notification-style row: title on the left, vertical hairline, teal checkbox on the right. */
    public static LinearLayout checkRow(Context c, String title, boolean checked,
                                        android.widget.CompoundButton.OnCheckedChangeListener l) {
        LinearLayout r = row(c);
        r.setMinimumHeight(dp(c, 68));
        r.setPadding(dp(c, 24), dp(c, 8), dp(c, 20), dp(c, 8));
        r.setBackgroundResource(R.drawable.ripple_row);
        TextView t = label(c, title, 17, text(c), false);
        t.setMaxLines(2);
        r.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        View hair = new View(c);
        hair.setBackgroundColor(dividerColor(c));
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(dp(c, 1), dp(c, 28));
        hlp.rightMargin = dp(c, 20);
        r.addView(hair, hlp);
        CheckBox cb = checkWidget(c, checked);
        r.addView(cb, new LinearLayout.LayoutParams(dp(c, 32), dp(c, 32)));
        cb.setOnCheckedChangeListener(l);
        r.setOnClickListener(v -> cb.toggle());
        return r;
    }

    public static GradientDrawable roundRect(int color, float radiusPx) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setColor(color);
        d.setCornerRadius(radiusPx);
        return d;
    }

    public static GradientDrawable oval(int color) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(color);
        return d;
    }

    public static int blend(int a, int b, float ratio) {
        return Color.rgb(
                (int) (Color.red(a) * ratio + Color.red(b) * (1 - ratio)),
                (int) (Color.green(a) * ratio + Color.green(b) * (1 - ratio)),
                (int) (Color.blue(a) * ratio + Color.blue(b) * (1 - ratio)));
    }

    public static String initial(String s) {
        if (s == null || s.isEmpty()) return "?";
        String t = s.replaceFirst("^www\\.", "");
        return t.substring(0, 1).toUpperCase(java.util.Locale.ROOT);
    }

    public static int colorFor(String key) {
        int[] palette = {0xFF1A73E8, 0xFFD93025, 0xFF188038, 0xFFE37400, 0xFF9334E6, 0xFF00838F, 0xFFC2185B, 0xFF5F6368};
        int h = key == null ? 0 : Math.abs(key.hashCode());
        return palette[h % palette.length];
    }
}
