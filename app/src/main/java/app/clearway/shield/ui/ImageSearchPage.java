package app.clearway.shield.ui;

import android.content.Context;
import android.text.InputType;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import java.util.ArrayList;
import java.util.List;

import app.clearway.shield.R;
import app.clearway.shield.core.ImageSearch;
import app.clearway.shield.data.Prefs;

/**
 * The camera button. It offers choices and nothing more: no site is opened until the
 * user picks an option, and the service used is the one the user selected — never a
 * hard-coded Google URL. Engines without image search simply get no image search.
 */
public final class ImageSearchPage {
    private ImageSearchPage() {}

    /** One line of the chooser. */
    public static final class Choice {
        public final String title, summary;
        public final Runnable action;
        Choice(String title, String summary, Runnable action) {
            this.title = title; this.summary = summary; this.action = action;
        }
    }

    /**
     * What the button offers, computed before any dialog exists so it can be tested. Nothing in
     * here navigates: the action only runs when the user taps that row.
     */
    public static List<Choice> choices(Nav nav) {
        Prefs prefs = nav.prefs();
        String engine = prefs.imageEngineOrDefault();
        String name = nameFor(prefs, engine);
        List<Choice> out = new ArrayList<>();
        if (ImageSearch.canUpload(engine)) {
            out.add(new Choice("Choose a photo from this phone",
                    "Your photo is used as soon as the page asks for a file",
                    nav::pickPhotoForImageSearch));
            final String url = ImageSearch.uploadPage(engine);
            out.add(new Choice("Open " + name + " in a new tab",
                    "Pick the photo on its own upload page",
                    () -> nav.openNewTab(url, nav.incognito())));
        }
        if (ImageSearch.canSearchLink(engine, prefs.imageLinkTemplate())) {
            out.add(new Choice("Search an image link",
                    "Paste the address of a picture", () -> askForLink(nav)));
        }
        out.add(new Choice("Image search settings",
                "Change the service, or hide this button", () -> nav.push(settings(nav))));
        return out;
    }

    /** Entry point for the camera icon. */
    public static void open(Nav nav) {
        Context c = nav.ctx();
        Prefs prefs = nav.prefs();
        String engine = prefs.imageEngineOrDefault();
        String name = nameFor(prefs, engine);
        boolean usable = ImageSearch.canUpload(engine)
                || ImageSearch.canSearchLink(engine, prefs.imageLinkTemplate());
        final List<Choice> choices = choices(nav);

        // Everything, the explanation included, goes into one custom view. A message plus a
        // listItems() menu was the old shape and the options were not reachable on every device.
        android.widget.ScrollView scroll = new android.widget.ScrollView(c);
        LinearLayout box = Ui.column(c);
        int pad = Ui.dp(c, 20);
        box.setPadding(pad, Ui.dp(c, 6), pad, 0);
        TextView note = Ui.label(c, usable
                ? "Nothing happens until you tap one of these. Service in use: " + name + "."
                : "Your search engine (" + name + ") has no image search, so Clearway will not send "
                        + "you to a different site instead. Choose a service below if you want one.",
                14, Ui.text2(c), false);
        note.setPadding(0, 0, 0, Ui.dp(c, 6));
        box.addView(note);
        final AlertDialog[] dialogRef = new AlertDialog[1];
        for (Choice ch : choices) {
            box.addView(Ui.settingRow(c, null, ch.title, ch.summary, null, v -> {
                if (dialogRef[0] != null) dialogRef[0].dismiss();
                ch.action.run();
            }));
        }
        scroll.addView(box);
        AlertDialog dialog = new AlertDialog.Builder(c)
                .setTitle("Search by image")
                .setView(scroll)
                .setNegativeButton("Cancel", null)
                .show();
        dialogRef[0] = dialog;
    }

    /** Settings page: which service, and whether the button is shown at all. */
    public static View settings(Nav nav) {
        Context c = nav.ctx();
        Prefs prefs = nav.prefs();
        Pages.Page p = Pages.create(nav, "Image search", false, null);
        Pages.note(p, c, "The camera button only lists these choices. It never opens a website on its "
                + "own, and it does not fall back to Google when your engine has no image search.");
        Pages.toggle(p, c, R.drawable.ic_camera, "Show the camera button", "In the search box",
                prefs.cameraButton(), (b, v) -> { prefs.setCameraButton(v); nav.refreshHome(); });
        Pages.row(p, c, R.drawable.ic_search, "Image search service",
                prefs.imageEngineId().isEmpty()
                        ? "Same as my search engine (" + prefs.searchName() + ")"
                        : ImageSearch.label(prefs.imageEngineId()),
                v -> chooseService(nav));
        Pages.row(p, c, R.drawable.ic_settings, "Custom image-link template",
                ImageSearch.hasTemplate(prefs.imageLinkTemplate())
                        ? prefs.imageLinkTemplate()
                        : "Not set — use %s where the image URL goes",
                v -> editTemplate(nav));
        Pages.note(p, c, "Most open-source engines (SearXNG, MetaGer, Marginalia, Wiby, 4get…) do not "
                + "offer image search at all. For those the button just explains it and stays put.");
        return p.root;
    }

    private static void chooseService(Nav nav) {
        Context c = nav.ctx();
        String[] ids = ImageSearch.serviceIds();
        CharSequence[] labels = new CharSequence[ids.length];
        for (int i = 0; i < ids.length; i++) {
            labels[i] = ids[i].isEmpty()
                    ? "Same as my search engine (" + nav.prefs().searchName() + ")"
                    : ImageSearch.label(ids[i]);
        }
        LinearLayout box = Ui.column(c);
        box.setPadding(Ui.dp(c, 20), Ui.dp(c, 10), Ui.dp(c, 20), 0);
        box.addView(Ui.label(c, "Only the engines listed here can search by image.",
                14, Ui.text2(c), false));
        String current = nav.prefs().imageEngineId();
        for (int i = 0; i < ids.length; i++) {
            final String id = ids[i];
            box.addView(Ui.settingRow(c, null, labels[i].toString(),
                    id.isEmpty() ? null : app.clearway.shield.core.Urls.host(ImageSearch.uploadPage(id)),
                    null, v -> {
                        nav.prefs().setImageEngineId(id);
                        nav.pop();
                        nav.push(settings(nav));
                    }));
        }
        new AlertDialog.Builder(c).setTitle("Image search service")
                .setView(box)
                .setNegativeButton("Cancel", null)
                .show();
    }

    private static void editTemplate(Nav nav) {
        Context c = nav.ctx();
        EditText input = new EditText(c);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        input.setSingleLine();
        input.setHint("https://example.com/search?image=%s");
        String current = nav.prefs().imageLinkTemplate();
        if (current != null && !current.isEmpty()) input.setText(current);
        AlertDialog[] dialogRef = new AlertDialog[1];
        AlertDialog dialog = new AlertDialog.Builder(c)
                .setTitle("Custom image-link template")
                .setMessage("%s is replaced with the image link. Leave empty to use the service above.")
                .setView(wrap(c, input))
                .setPositiveButton("Save", (d, w) -> {
                    String v = input.getText().toString().trim();
                    if (!v.isEmpty() && !ImageSearch.hasTemplate(v)) {
                        nav.toast("Needs https:// and a %s placeholder — not saved");
                        return;
                    }
                    nav.prefs().setImageLinkTemplate(v);
                    nav.pop();
                    nav.push(settings(nav));
                })
                .setNeutralButton("Clear", (d, w) -> {
                    nav.prefs().setImageLinkTemplate("");
                    nav.pop();
                    nav.push(settings(nav));
                })
                .setNegativeButton("Cancel", null)
                .show();
        dialogRef[0] = dialog;
    }

    private static void askForLink(Nav nav) {
        Context c = nav.ctx();
        Prefs prefs = nav.prefs();
        EditText input = new EditText(c);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        input.setSingleLine();
        input.setHint("https://site.com/photo.jpg");
        new AlertDialog.Builder(c)
                .setTitle("Search an image link")
                .setMessage("Service: " + nameFor(prefs, prefs.imageEngineOrDefault()))
                .setView(wrap(c, input))
                .setPositiveButton("Search", (d, w) -> {
                    String tpl = ImageSearch.hasTemplate(prefs.imageLinkTemplate())
                            ? prefs.imageLinkTemplate()
                            : ImageSearch.linkTemplate(prefs.imageEngineOrDefault());
                    String url = ImageSearch.linkUrl(tpl, input.getText().toString());
                    if (url == null) {
                        nav.toast("No image-link search is configured — check Image search settings");
                    } else {
                        nav.open(url);
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private static FrameLayout wrap(Context c, View child) {
        FrameLayout f = new FrameLayout(c);
        int pad = Ui.dp(c, 20);
        f.setPadding(pad, pad, pad, 0);
        f.addView(child, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return f;
    }

    static String nameFor(Prefs prefs, String engine) {
        if (engine == null || engine.isEmpty()) return prefs.searchName();
        if (engine.equals(prefs.searchEngineId())) return prefs.searchName();
        return ImageSearch.label(engine);
    }
}
