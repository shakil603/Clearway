package app.clearway.shield.ui;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;

/** Thin wrapper over Android runtime permissions used by the permissions screen. */
public final class SystemPermissions {
    public static final int REQUEST = 5100;
    private SystemPermissions() {}

    public static String[] manifest(String kind) {
        switch (kind) {
            case "camera": return new String[]{Manifest.permission.CAMERA};
            case "microphone": return new String[]{Manifest.permission.RECORD_AUDIO};
            case "camera_microphone":
                return new String[]{Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO};
            case "location":
                return new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION};
            case "storage":
                return Build.VERSION.SDK_INT <= 28
                        ? new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE} : new String[0];
            case "notifications":
                return Build.VERSION.SDK_INT >= 33
                        ? new String[]{"android.permission.POST_NOTIFICATIONS"} : new String[0];
            default: return new String[0];
        }
    }

    public static boolean granted(Context c, String kind) {
        String[] perms = manifest(kind);
        if (perms.length == 0) return true;
        for (String p : perms) {
            if (c.checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) return false;
        }
        return true;
    }

    public static void request(Context c, String kind) {
        Activity activity = activityOf(c);
        if (activity == null) return;
        String[] perms = manifest(kind);
        if (perms.length == 0) return;
        activity.requestPermissions(perms, REQUEST);
    }

    public static Activity activityOf(Context c) {
        while (c instanceof android.content.ContextWrapper) {
            if (c instanceof Activity) return (Activity) c;
            c = ((android.content.ContextWrapper) c).getBaseContext();
        }
        return c instanceof Activity ? (Activity) c : null;
    }
}
