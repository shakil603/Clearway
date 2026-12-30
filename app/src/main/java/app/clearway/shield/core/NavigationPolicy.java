package app.clearway.shield.core;

/** Pure redirect-guard policy so the user-gesture chain can be unit tested. */
public final class NavigationPolicy {
    public static final long USER_WINDOW_MS = 15000L;
    public static final int MAX_HOPS = 12;
    private NavigationPolicy() {}

    /** True when an automatic cross-site redirect should be blocked. */
    public static boolean blockAutomaticRedirect(boolean guardEnabled, boolean isRedirect,
                                                 boolean hasGesture, boolean sameSite,
                                                 long nowMs, long userNavigationUntilMs,
                                                 int hops, String currentPage) {
        if (!guardEnabled || !isRedirect || hasGesture || sameSite) return false;
        if (currentPage == null || currentPage.isEmpty()) return false;
        boolean userChain = nowMs <= userNavigationUntilMs && hops < MAX_HOPS;
        return !userChain;
    }
}
