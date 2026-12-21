package com.muse.fridgehub;

/** Duet B profile + Pittsburgh sports season logic (v2.9.0). Pure, desktop-tested. */
public final class Duet {
    private Duet() {}
    public static final String AUTO = "auto", PHONE = "phone", DUET = "duet";

    /** Auto: large landscape window (>=1000dp wide and wider than tall). */
    public static boolean useDuet(String pref, int widthDp, int heightDp) {
        if (DUET.equals(pref)) return true;
        if (PHONE.equals(pref)) return false;
        return widthDp >= 1000 && widthDp > heightDp;
    }
    public static String cleanPref(String p) {
        return (PHONE.equals(p) || DUET.equals(p)) ? p : AUTO;
    }

    public static final int OFFSEASON = 0, PRESEASON = 1, IN_SEASON = 2, LIVE = 3;
    private static final long DAY = 86400000L;

    /**
     * Data-driven season state. Live wins. Active when next game is
     * within 21 days or last game within 7 days. A next game 22-45
     * days out whose season type says preseason/spring is PRESEASON
     * (spring training badge); anything else is OFFSEASON.
     * nextMs/lastMs 0 = unknown.
     */
    public static int seasonState(boolean live, long nextMs, long lastMs,
                                  String nextSeasonType, long nowMs) {
        if (live) return LIVE;
        if (nextMs > nowMs && nextMs - nowMs <= 21 * DAY) return IN_SEASON;
        if (lastMs > 0 && lastMs <= nowMs && nowMs - lastMs <= 7 * DAY)
            return IN_SEASON;
        if (nextMs > nowMs && nextMs - nowMs <= 45 * DAY
                && isPreseasonType(nextSeasonType)) return PRESEASON;
        return OFFSEASON;
    }
    public static boolean isPreseasonType(String t) {
        if (t == null) return false;
        String s = t.toLowerCase(java.util.Locale.US);
        return s.contains("pre") || s.contains("spring");
    }
    public static boolean fullCard(int state) { return state != OFFSEASON; }
    public static String stateLabel(int state) {
        switch (state) {
            case LIVE: return "● LIVE";
            case IN_SEASON: return "● IN SEASON";
            case PRESEASON: return "◐ SPRING TRAINING";
            default: return "○ OFFSEASON";
        }
    }
    /** Calendar cell cap: 2 chips + "+N more" (one-screen rule). */
    public static int cellChips(int eventCount) {
        return Math.min(2, Math.max(0, eventCount));
    }
    public static int cellMore(int eventCount) {
        return Math.max(0, eventCount - 2);
    }
}
