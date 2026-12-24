package com.muse.fridgehub;

import java.util.Locale;

/** Plain-text Samsung fridge stats line for the Calendar header
 *  (v2.15.8, Matthew Dec 24 2026): fridge temp, freezer temp,
 *  water filter life, live power draw -- read from the
 *  LocalThings entities the Bespoke fridge exposes in Home
 *  Assistant. Pure formatting, no Android imports, so the
 *  desktop suite can test it.
 *
 *  FILTER SEMANTICS: sensor..._filter_usage is percent USED
 *  (70 on Dec 24 2026 with filter_status "normal"). Matthew
 *  asked for "water filter life", so the line shows life
 *  REMAINING = 100 - usage ("Filter 30% left").
 *
 *  Any segment whose raw state is null, "unavailable"/"unknown",
 *  non-numeric, or out of range is omitted; if nothing is
 *  usable the result is "" and the header shows nothing at
 *  all (no placeholder, no error). */
public final class FridgeStats {

    public static final String PREFIX =
            "sensor.kitchen_samsung_refrigerator_tp1x_ref_21k_";
    public static final String FRIDGE_TEMP = PREFIX + "fridge_temperature";
    public static final String FREEZER_TEMP = PREFIX + "freezer_temperature";
    public static final String FILTER_USAGE = PREFIX + "filter_usage";
    public static final String POWER = PREFIX + "power";

    /** Parse an HA state string to a finite double, else null. */
    static Double num(String raw) {
        if (raw == null) return null;
        String s = raw.trim();
        if (s.length() == 0 || s.equals("unavailable")
                || s.equals("unknown") || s.equals("None")) return null;
        try {
            double d = Double.parseDouble(s);
            return (Double.isNaN(d) || Double.isInfinite(d)) ? null : d;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** "36.0" -> "36"; "-0.4" -> "0"; "36.5" -> "37" (half up). */
    static String temp(String raw) {
        Double d = num(raw);
        if (d == null) return null;
        return String.valueOf(Math.round(d));
    }

    /** Watts: whole values bare ("3 W"), fractions one decimal
     *  ("45.5 W"); negative draw is nonsense -> omitted. */
    static String power(String raw) {
        Double d = num(raw);
        if (d == null || d < 0) return null;
        if (d == Math.floor(d))
            return String.format(Locale.US, "%d W", (long) d.doubleValue());
        return String.format(Locale.US, "%.1f W", d);
    }

    /** filter_usage is percent USED; returns percent life
     *  REMAINING, or null when outside 0..100. */
    static Integer filterLeft(String rawUsage) {
        Double d = num(rawUsage);
        if (d == null || d < 0 || d > 100) return null;
        return Integer.valueOf((int) Math.round(100.0 - d));
    }

    /** Build the header line from the four raw HA states.
     *  Example: "Fridge 36° · Freezer 0° · Filter 30% left · 3 W". */
    public static String format(String fridgeTemp, String freezerTemp,
                                String filterUsage, String powerRaw) {
        StringBuilder sb = new StringBuilder();
        String t = temp(fridgeTemp);
        if (t != null) sb.append("Fridge ").append(t).append("°");
        t = temp(freezerTemp);
        if (t != null) {
            if (sb.length() > 0) sb.append(" · ");
            sb.append("Freezer ").append(t).append("°");
        }
        Integer left = filterLeft(filterUsage);
        if (left != null) {
            if (sb.length() > 0) sb.append(" · ");
            sb.append("Filter ").append(left).append("% left");
        }
        String p = power(powerRaw);
        if (p != null) {
            if (sb.length() > 0) sb.append(" · ");
            sb.append(p);
        }
        return sb.toString();
    }
}
