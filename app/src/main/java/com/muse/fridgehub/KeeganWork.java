package com.muse.fridgehub;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** Pure logic for the KEEGAN'S WORK tab (v2.3.0): keyword filter over
 *  already-fetched iCal events + weekly hours. No Android deps so the
 *  desktop tests cover it. v2.4.1 (Matthew Dec 20, 2026: "Can't use
 *  his name as a keyword, it pulls his dentist appts and such"):
 *  default is "Walmart" ONLY — his name matches every appointment.
 *  Entries prefixed "-" veto a match (e.g. "Walmart, -dentist").
 *  App-created shifts ("Keegan — Walmart") still match via Walmart,
 *  and locally pending shifts are always shown (see isShift). */
public final class KeeganWork {
    public static final String DEFAULT_KEYWORDS = "Walmart";
    /** Pre-v2.4.1 shipped default, for one-time migration. */
    public static final String OLD_DEFAULT_KEYWORDS = "Keegan, Walmart";

    private KeeganWork() {}

    /** Comma-separated -> trimmed lowercase list; empties dropped.
     *  "-word" entries are exclusions. Null/blank/all-empty falls back
     *  to the default; exclusions-only ("-dentist") means default
     *  keywords minus those exclusions. */
    public static List<String> parseKeywords(String raw) {
        List<String> out = parseRaw(raw);
        boolean hasPositive = false;
        for (String k : out) if (!k.startsWith("-")) hasPositive = true;
        if (!hasPositive) {
            List<String> merged = parseRaw(DEFAULT_KEYWORDS);
            for (String k : out) if (!merged.contains(k)) merged.add(k);
            out = merged;
        }
        return out;
    }

    /** One-time v2.4.1 migration of the stored keyword setting.
     *  Returns the replacement value, or null to leave it alone.
     *  Migrates only values that are the old shipped default (or a
     *  subset of it containing "keegan", any order/case/spacing) —
     *  anything the user edited beyond that is preserved as-is. */
    public static String migrateKeywords(String raw) {
        if (raw == null) return null;
        List<String> keys = parseRaw(raw);
        if (!keys.contains("keegan")) return null;
        for (String k : keys)
            if (!k.equals("keegan") && !k.equals("walmart")) return null;
        return DEFAULT_KEYWORDS;
    }

    private static List<String> parseRaw(String raw) {
        List<String> out = new ArrayList<String>();
        if (raw == null) return out;
        for (String k : raw.split(",")) {
            k = k.trim().toLowerCase(Locale.US);
            if (k.length() > 0 && !out.contains(k)) out.add(k);
        }
        return out;
    }

    /** Case-insensitive substring of title or location: any positive
     *  keyword matches, any "-word" exclusion vetoes. */
    public static boolean matches(String title, String location,
                                  List<String> keys) {
        String hay = ((title == null ? "" : title) + " "
                + (location == null ? "" : location)).toLowerCase(Locale.US);
        boolean hit = false;
        for (String k : keys) {
            if (k.startsWith("-")) {
                String ex = k.substring(1).trim();
                if (ex.length() > 0 && hay.contains(ex)) return false;
            } else if (k.length() > 0 && hay.contains(k)) hit = true;
        }
        return hit;
    }

    /** Shift test for a merged event: locally pending shifts (entered
     *  on the fridge) always show, whatever the keywords say; feed
     *  events must match. */
    public static boolean isShift(ICal.Event e, List<String> keys) {
        return e != null && (e.pending || matches(e.title, e.location, keys));
    }

    /** Matched shifts not yet ended at nowMs (in-progress included),
     *  sorted by start. */
    public static List<ICal.Event> upcoming(List<ICal.Event> events,
                                            List<String> keys, long nowMs) {
        List<ICal.Event> out = new ArrayList<ICal.Event>();
        if (events != null) for (ICal.Event e : events) {
            if (e.endMs <= nowMs) continue;
            if (isShift(e, keys)) out.add(e);
        }
        Collections.sort(out, new Comparator<ICal.Event>() {
            public int compare(ICal.Event a, ICal.Event b) {
                return a.startMs < b.startMs ? -1 : (a.startMs == b.startMs ? 0 : 1);
            }
        });
        return out;
    }

    /** Saturday 00:00 local of the pay week containing ms
     *  (v2.10.3, Matthew Dec 21, 2026: Keegan's work week runs
     *  Saturday-Friday, that's how he is paid). */
    public static long weekStartMs(long ms) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(ms);
        c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0);
        int dow = c.get(Calendar.DAY_OF_WEEK); // Sun=1..Sat=7
        int back = dow % 7;                    // Sat=0, Sun=1, .. Fri=6
        c.add(Calendar.DAY_OF_MONTH, -back);
        return c.getTimeInMillis();
    }

    public static class Week {
        public int shifts;
        public double hours;
        /** v2.12.1: paid hours = scheduled minus 1.0h unpaid
         *  lunch per timed shift (Matthew Dec 22, 2026). A shift
         *  of 1h or less pays 0, never negative. All-day shifts
         *  (0 scheduled hours) deduct nothing. */
        public double paidHours;
    }

    /** Shifts starting in the Sat-Fri pay week containing nowMs; hours sum
     *  timed durations only (all-day / no-end events count as shifts
     *  with 0 hours rather than inventing a length). */
    public static Week thisWeek(List<ICal.Event> matched, long nowMs) {
        Week w = new Week();
        long ws = weekStartMs(nowMs);
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(ws);
        c.add(Calendar.DAY_OF_MONTH, 7);
        long we = c.getTimeInMillis();
        if (matched != null) for (ICal.Event e : matched) {
            if (e.startMs < ws || e.startMs >= we) continue;
            w.shifts++;
            if (!e.allDay && e.endMs > e.startMs) {
                double h = (e.endMs - e.startMs) / 3600000.0;
                w.hours += h;
                w.paidHours += Math.max(0, h - 1.0);
            }
        }
        return w;
    }

    /** "14.5" / "8" — one decimal, trailing .0 dropped. */
    public static String fmtHours(double h) {
        double r = Math.round(h * 10.0) / 10.0;
        if (r == Math.floor(r)) return String.valueOf((long) r);
        return String.format(Locale.US, "%.1f", r);
    }

    /** "4h 30m" / "5h" / "45m"; "" when no usable duration. */
    public static String durationLabel(ICal.Event e) {
        if (e == null || e.allDay || e.endMs <= e.startMs) return "";
        long mins = Math.round((e.endMs - e.startMs) / 60000.0);
        long h = mins / 60, m = mins % 60;
        if (h > 0 && m > 0) return h + "h " + m + "m";
        if (h > 0) return h + "h";
        return m + "m";
    }
}
