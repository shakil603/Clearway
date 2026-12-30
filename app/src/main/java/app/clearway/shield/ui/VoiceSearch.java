package app.clearway.shield.ui;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.speech.RecognizerIntent;

import java.util.ArrayList;
import java.util.Locale;

/** Hands voice input to the system recogniser; no audio is recorded by the app. */
public final class VoiceSearch {
    public static final int REQUEST = 4101;
    private VoiceSearch() {}

    public static void start(Nav nav) {
        Context c = nav.ctx();
        Activity activity = activityOf(c);
        if (activity == null) return;
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault());
        i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
        i.putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak now");
        try {
            activity.startActivityForResult(i, REQUEST);
        } catch (Exception e) {
            nav.toast("No voice search app available");
        }
    }

    public static String read(int resultCode, Intent data) {
        if (resultCode != Activity.RESULT_OK || data == null) return null;
        ArrayList<String> matches = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
        return matches == null || matches.isEmpty() ? null : matches.get(0);
    }

    public static Activity activityOf(Context c) {
        while (c instanceof android.content.ContextWrapper) {
            if (c instanceof Activity) return (Activity) c;
            c = ((android.content.ContextWrapper) c).getBaseContext();
        }
        return c instanceof Activity ? (Activity) c : null;
    }
}
