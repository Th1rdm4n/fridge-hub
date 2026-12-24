package com.muse.fridgehub;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Pure formatting + geometry data for the HA side (v2.15.7).
 *  No Android imports so the desktop suite can test it.
 *  - shortEta / shortTemp keep Printer menu-bar values inside
 *    their cells (Matthew Dec 24: ETA and nozzle temp clipped).
 *  - Strand arrays are BULB FIXTURE centers extracted from the
 *    current backyard plate (original-backyard-v6) by visual
 *    grounding, Dec 24 v2.15.7: the glass head at the bottom of
 *    each hanging socket drop -- NOT points on the wire. The
 *    v2.15.6 arrays were Matthew's markup STROKE samples, which
 *    rode the wire and left the real bulbs dark.
 *  - Overhead is ONLY the two locked runs in the shed-gazebo
 *    gap (Matthew's orange lines, Dec 23): far (0.564,0.600)->
 *    (0.658,0.600), near (0.548,0.620)->(0.626,0.633), 6 bulbs
 *    each, hanging just below those wire lines. */
public final class HaFmt {

    // ---------- Printer stat-row formatting ----------
    private static final Pattern NUM =
            Pattern.compile("-?\\d+(?:\\.\\d+)?");
    private static final Pattern HMS =
            Pattern.compile("(\\d+)\\s*h\\s*(\\d+)\\s*m(?:\\s*\\d+\\s*s)?",
                    Pattern.CASE_INSENSITIVE);
    private static final Pattern MS =
            Pattern.compile("(\\d+)\\s*m(?:\\s*\\d+\\s*s)?",
                    Pattern.CASE_INSENSITIVE);
    private static final Pattern COLON =
            Pattern.compile("(\\d+):(\\d{2})(?::\\d{2})?");

    /** "02h 21m 25s / 04h 00m 56s" -> "02h 21m"; "2:21:25" ->
     *  "2:21"; keeps only the elapsed/first part, drops seconds. */
    public static String shortEta(String raw) {
        if (raw == null) return "--";
        String s = raw.trim();
        if (s.length() == 0 || s.equals("unavailable")
                || s.equals("unknown") || s.equals("None")) return "--";
        int slash = s.indexOf(" / ");
        if (slash >= 0) s = s.substring(0, slash).trim();
        Matcher m = HMS.matcher(s);
        if (m.find()) return pad2(m.group(1)) + "h " + pad2(m.group(2)) + "m";
        m = COLON.matcher(s);
        if (m.find()) return Integer.parseInt(m.group(1)) + ":"
                + m.group(2);
        m = MS.matcher(s);
        if (m.find()) return Integer.parseInt(m.group(1)) + "m";
        return s;
    }

    /** "220.12 / 220.0" -> "220°/220°"; "54.91" -> "55°C";
     *  unparseable input falls back to the raw string + unit. */
    public static String shortTemp(String raw, String unit) {
        if (raw == null) return "--";
        String s = raw.trim();
        if (s.length() == 0 || s.equals("unavailable")
                || s.equals("unknown") || s.equals("None")) return "--";
        Matcher m = NUM.matcher(s);
        long first = Long.MIN_VALUE, second = Long.MIN_VALUE;
        while (m.find()) {
            double d;
            try { d = Double.parseDouble(m.group()); }
            catch (Exception e) { continue; }
            if (first == Long.MIN_VALUE) first = Math.round(d);
            else { second = Math.round(d); break; }
        }
        if (first == Long.MIN_VALUE) return s + unit;
        if (second != Long.MIN_VALUE)
            return first + "°/" + second + "°";
        return first + unit;
    }

    private static String pad2(String v) {
        int n = Integer.parseInt(v);
        return n < 10 ? "0" + n : String.valueOf(n);
    }

    /** Decoded ARGB bytes of a bitmap of w x h. */
    public static long decodedBytes(int w, int h) { return (long) w * h * 4; }

    // ---------- Pub photo masks (fix 5) ----------
    /** Plate-normalized draw rects (x, y, w, h) for photo masks
     *  1 Miller, 2 IC Light, 3 bottle -- same values pagePub and
     *  the TEST page pass to photoGlow. Display px at the Duet
     *  stage (2133 x 1200 mapped) decides the safe asset size:
     *  assets are kept <= ~2x display in each dimension. */
    public static final float[][] MASK_RECTS = {
            {},
            {0.3244f, 0.1689f, 0.0756f, 0.1000f},
            {0.4538f, 0.0789f, 0.1031f, 0.1267f},
            {0.6875f, 0.1778f, 0.0300f, 0.1700f}};
    public static final int STAGE_W = 2133, STAGE_H = 1200;

    // ---------- Backyard strands: fixture centers ----------
    // Garden fence: 18 hanging teardrop bulbs, front rail then
    // the receding rail toward the shed.
    public static final float[] STR_GARDEN = {
        0.218f,0.765f, 0.257f,0.764f, 0.289f,0.759f, 0.316f,0.756f,
        0.338f,0.754f, 0.360f,0.752f, 0.379f,0.749f, 0.398f,0.746f,
        0.415f,0.743f, 0.431f,0.739f, 0.446f,0.735f, 0.459f,0.730f,
        0.473f,0.727f, 0.484f,0.723f, 0.496f,0.719f, 0.506f,0.715f,
        0.518f,0.710f, 0.527f,0.705f};
    // Overhead FAR run (upper wire): 6 bulbs, x .566-.649.
    public static final float[] STR_OVER_A = {
        0.566f,0.606f, 0.586f,0.610f, 0.604f,0.611f, 0.620f,0.612f,
        0.635f,0.609f, 0.649f,0.606f};
    // Overhead NEAR run (lower wire): 6 bulbs, x .556-.624.
    public static final float[] STR_OVER_B = {
        0.556f,0.629f, 0.571f,0.632f, 0.586f,0.634f, 0.597f,0.637f,
        0.612f,0.637f, 0.624f,0.636f};
    // Pool fence: 21 bulbs along the grey fence top rail,
    // perspective-spaced (dense at the far end, wide near).
    public static final float[] STR_POOL = {
        0.817f,0.645f, 0.820f,0.647f, 0.823f,0.649f, 0.827f,0.650f,
        0.830f,0.652f, 0.834f,0.655f, 0.838f,0.658f, 0.842f,0.660f,
        0.846f,0.662f, 0.850f,0.665f, 0.856f,0.668f, 0.862f,0.671f,
        0.869f,0.675f, 0.876f,0.680f, 0.885f,0.684f, 0.895f,0.688f,
        0.906f,0.694f, 0.923f,0.702f, 0.939f,0.714f, 0.960f,0.728f,
        0.987f,0.749f};

    private HaFmt() {}
}
