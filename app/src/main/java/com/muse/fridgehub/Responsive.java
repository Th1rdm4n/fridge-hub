package com.muse.fridgehub;

/**
 * Responsive breakpoints (v2.8.1) — pure logic, desktop-tested.
 * The Duet landscape window is ~1280dp wide; a phone is ~800dp
 * landscape / ~400dp portrait. Below 1000dp the full tab labels
 * ("KEEGAN'S WORK", "WEATHER + SPORTS") wrapped and clipped inside
 * their equal-weight buttons (Matthew's phone photo, Dec 20 2026),
 * and the 240dp title + 240dp status header squeezed the clock.
 */
public final class Responsive {
    private Responsive() {}

    /** Below this width (dp): short tab labels, scrollable tab bar,
     *  stacked header, two-column pages stack vertically. */
    public static final int NARROW_DP = 1000;
    /** Below this width (dp): phone portrait — smallest paddings,
     *  single-column dinner, 2-up weather metrics. */
    public static final int COMPACT_DP = 600;

    public static boolean narrow(int widthDp) {
        return widthDp > 0 && widthDp < NARROW_DP;
    }

    public static boolean compact(int widthDp) {
        return widthDp > 0 && widthDp < COMPACT_DP;
    }

    private static final String[] FULL =
            {"CALENDAR", "KEEGAN'S WORK", "FUTSAL", "DINNER",
             "SHOPPING", "WEATHER + SPORTS", "⚙"};
    private static final String[] SHORT =
            {"CALENDAR", "WORK", "FUTSAL", "DINNER",
             "SHOPPING", "WEATHER", "⚙"};

    public static String tabLabel(int idx, boolean narrow) {
        if (idx < 0 || idx >= FULL.length) return "";
        return narrow ? SHORT[idx] : FULL[idx];
    }

    /** Dinner day cells per row: Duet 4+3, phone landscape 3,
     *  large portrait 2, small portrait 1 (EDIT/NOTES pills need
     *  room side by side). */
    public static int dinnerColumns(int widthDp) {
        if (widthDp >= NARROW_DP) return 4;
        if (widthDp >= 700) return 3;
        if (widthDp >= 520) return 2;
        return 1;
    }

    /** Backyard metric cells per row. */
    public static int metricColumns(int widthDp) {
        return compact(widthDp) ? 2 : 3;
    }

    /** Page side padding (dp). */
    public static int pagePaddingDp(int widthDp) {
        return compact(widthDp) ? 12 : 20;
    }

    /** IMPORT SETUP dialog buttons (v2.8.2): below 600dp SCAN QR and
     *  IMPORT & TEST CONNECTION stack full-width — side by side at
     *  phone-portrait width the import label wrapped mid-word
     *  ("CONNECTI/ON", Matthew's screenshot). At/above 600dp they sit
     *  side by side. Unknown width (0) stacks, the safe layout. */
    public static boolean importButtonsStacked(int widthDp) {
        return widthDp < COMPACT_DP;
    }
}
