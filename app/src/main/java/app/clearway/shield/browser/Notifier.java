package app.clearway.shield.browser;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationChannelGroup;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

import app.clearway.shield.MainActivity;
import app.clearway.shield.R;
import app.clearway.shield.data.Prefs;

/** Notification channels mirroring the categories shown in system settings. */
public final class Notifier {
    public static final String GROUP_GENERAL = "general";
    public static final String GROUP_OTHER = "other";
    public static final String BROWSER = "browser";
    public static final String DOWNLOADS_DONE = "downloads_completed";
    public static final String DOWNLOADS_ACTIVE = "downloads_active";
    public static final String INCOGNITO = "incognito";
    public static final String MEDIA = "media";
    public static final String CAPTURE = "capture";
    public static final String SERVICES = "services";

    public static final String[][] CHANNELS = {
            {BROWSER, "Browser"},
            {DOWNLOADS_DONE, "Completed downloads"},
            {DOWNLOADS_ACTIVE, "Active downloads"},
            {INCOGNITO, "Incognito"},
            {MEDIA, "Playing media"},
            {CAPTURE, "Camera and microphone use"},
    };

    private Notifier() {}

    public static void create(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm == null) return;
        nm.createNotificationChannelGroup(new NotificationChannelGroup(GROUP_GENERAL, "General"));
        nm.createNotificationChannelGroup(new NotificationChannelGroup(GROUP_OTHER, "Other"));
        for (String[] ch : CHANNELS) {
            NotificationChannel n = new NotificationChannel(ch[0], ch[1], NotificationManager.IMPORTANCE_LOW);
            n.setGroup(GROUP_GENERAL);
            n.setShowBadge(true);
            nm.createNotificationChannel(n);
        }
        NotificationChannel services = new NotificationChannel(SERVICES, "Browser services",
                NotificationManager.IMPORTANCE_LOW);
        services.setGroup(GROUP_OTHER);
        nm.createNotificationChannel(services);
    }

    public static boolean allowed(Context c, Prefs prefs, String channel) {
        if (!prefs.notificationsEnabled() || !prefs.channelEnabled(channel)) return false;
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm == null) return false;
        NotificationChannel ch = nm.getNotificationChannel(channel);
        return ch == null || ch.getImportance() != NotificationManager.IMPORTANCE_NONE;
    }

    public static void show(Context c, Prefs prefs, String channel, int id, String title, String text) {
        if (!allowed(c, prefs, channel)) return;
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm == null) return;
        Intent i = new Intent(c, MainActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(c, id, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = new Notification.Builder(c, channel);
        b.setSmallIcon(R.drawable.ic_shield)
                .setContentTitle(title)
                .setContentText(text)
                .setAutoCancel(true)
                .setContentIntent(pi);
        b.setBadgeIconType(Notification.BADGE_ICON_SMALL);
        nm.notify(id, b.build());
    }

    public static void cancel(Context c, int id) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm != null) nm.cancel(id);
    }

    public static void applyDot(Context c, boolean enabled) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm == null) return;
        for (String[] ch : CHANNELS) {
            NotificationChannel existing = nm.getNotificationChannel(ch[0]);
            if (existing == null) continue;
            existing.setShowBadge(enabled);
            nm.createNotificationChannel(existing);
        }
    }
}
