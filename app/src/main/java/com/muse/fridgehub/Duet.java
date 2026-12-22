package com.muse.fridgehub;

/** Duet B profile + Pittsburgh sports season logic (v2.9.0, v2.9.1 fixes). Pure, desktop-tested. */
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
    // ---- v2.9.1 Duet fixes (Matthew's Dec 21 photos) ----

    /** Keegan strip is Saturday-first (pay week Sat-Fri, v2.10.3;
     *  weekStartMs returns Saturday). Labels must match the start
     *  day or every date sits under the wrong weekday (the v2.9.0
     *  SUN..SAT-over-Monday bug). */
    private static final String[] DOW_SAT_FIRST =
            {"SAT","SUN","MON","TUE","WED","THU","FRI"};
    public static String dowSatFirst(int col) {
        return DOW_SAT_FIRST[((col % 7) + 7) % 7];
    }

    /** Start-of-day for strip cell: week 0=this pay week,
     *  1/2=following, col 0=Sat..6=Fri. Calendar arithmetic
     *  (DST-safe). */
    public static long stripDayMs(long weekStartMs, int week, int col) {
        java.util.Calendar c = java.util.Calendar.getInstance();
        c.setTimeInMillis(weekStartMs);
        c.add(java.util.Calendar.DAY_OF_MONTH, week * 7 + col);
        return c.getTimeInMillis();
    }

    /** Shopping label cleanup: collapse doubled parens from recipe
     *  text ("((360g))" -> "(360g)"). */
    public static String cleanShopTitle(String title) {
        if (title == null) return "";
        String t = title.trim();
        while (t.contains("((")) t = t.replace("((", "(");
        while (t.contains("))")) t = t.replace("))", ")");
        return t;
    }

    /** Suffix for a shopping item in the Duet view: the
     *  "(Recipe Box)" tag ate the width and truncated the
     *  ingredient, so it is dropped; a person's name stays. */
    public static String shopSuffix(String addedBy) {
        if (addedBy == null) return "";
        String a = addedBy.trim();
        if (a.length() == 0 || a.equalsIgnoreCase("Recipe Box")) return "";
        return "  \u00b7 " + a;
    }

    /** Short forecast condition for the 5-day strip cells. */
    public static String shortWx(String desc) {
        if (desc == null) return "\u2014";
        String d = desc.trim();
        // strip leading emoji/symbol + space
        int sp = d.indexOf(' ');
        if (sp > 0 && sp <= 3) d = d.substring(sp + 1).trim();
        if (d.equalsIgnoreCase("Overcast")) return "Cloudy";
        if (d.equalsIgnoreCase("Partly cloudy")) return "Partly";
        if (d.equalsIgnoreCase("Snow showers")) return "Snow";
        if (d.equalsIgnoreCase("Thunderstorms")) return "Storms";
        return d;
    }

    // ---- v2.10.1 Duet height budget (ticker-on clipping) ----
    // Fixed chrome heights in dp, matching MainActivity's Duet
    // shell: orange strip 6, tab bar 60 + 18 padding, ticker band
    // 3 rule + 36 + 1 divider + 36 = 76. At the Duet's logical
    // 1080x675 the ticker left ~65dp calendar rows while cell
    // content needed ~73dp, so 2nd chips clipped (Dec 21 photo).
    public static final int STRIP_DP = 6, TAB_BAR_DP = 78,
            TICKER_DP = 76;
    public static int contentHeightDp(int windowHeightDp,
                                      boolean tickerOn) {
        return windowHeightDp - STRIP_DP - TAB_BAR_DP
                - (tickerOn ? TICKER_DP : 0);
    }
    /** One calendar row: content minus page padding (8), header
     *  (~54) and weekday row (~25), split over 6 rows. */
    public static int calendarRowDp(int windowHeightDp,
                                    boolean tickerOn) {
        return (contentHeightDp(windowHeightDp, tickerOn)
                - 8 - 54 - 25) / 6;
    }
    /** Cell inner height: 2+2 padding, 15sp day number (~17),
     *  each 11sp chip ~16 (line + 1+1 padding + 1 margin),
     *  "+N more" 10sp ~12. Row margins eat 4dp of the row. */
    public static int cellContentDp(int eventCount) {
        int h = 4 + 17 + cellChips(eventCount) * 16;
        if (cellMore(eventCount) > 0) h += 12;
        return h;
    }
    public static boolean cellFits(int windowHeightDp,
                                   boolean tickerOn, int eventCount) {
        return cellContentDp(eventCount)
                <= calendarRowDp(windowHeightDp, tickerOn) - 4;
    }

    // ---- v2.11.1 ticker freeze fix ----
    /** Night dim window 10 PM - 6 AM (brightness only since
     *  v2.11.1; it must never pause the ticker -- Matthew's
     *  Dec 22 12:32 AM "ticker stopped ticking": v2.11.0 lifted
     *  the night pause only while the screensaver showed, so
     *  waking the hub at night re-froze the crawl). */
    public static boolean nightDimActive(boolean enabled, int hour) {
        return enabled && (hour >= 22 || hour < 6);
    }
    /** Ticker scrolls whenever content overflows and the user
     *  hasn't tap-paused -- in the hub, under the screensaver,
     *  day or night. */
    public static boolean tickerScrolls(boolean userPaused,
            boolean shown, float totalWidth, float viewWidth) {
        return !userPaused && shown && viewWidth > 0
                && totalWidth > viewWidth;
    }

    /** Calendar cell cap: 2 chips + "+N more" (one-screen rule). */
    public static int cellChips(int eventCount) {
        return Math.min(2, Math.max(0, eventCount));
    }
    public static int cellMore(int eventCount) {
        return Math.max(0, eventCount - 2);
    }
}
