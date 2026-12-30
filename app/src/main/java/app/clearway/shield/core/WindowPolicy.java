package app.clearway.shield.core;

/** Pure popup policy for unit tests. User-tapped target=_blank links are not blocked. */
public final class WindowPolicy {
    private WindowPolicy() {}

    /** Block only automatic new-window attempts from protected sites. */
    public static boolean blockAutomaticPopup(boolean protectedSite, boolean userGesture) {
        return protectedSite && !userGesture;
    }
}
