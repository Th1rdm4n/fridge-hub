package com.muse.fridgehub;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** Pure logic for the KEEGAN'S WORK tab (v2.3.0): keyword filter over
 *  already-fetched iCal events + weekly hours. No Android deps so the
 *  desktop tests cover it. Default keywords deliberately avoid generic
 *  "work" (over-matches); Matthew can add words in Settings. */
public final class KeeganWork {
    public static final String DEFAULT_KEYWORDS = "Keegan, Walmart";

    private KeeganWork() {}

    /** Comma-separated -> trimmed lowercase list; empties dropped.
     *  Null/blank/all-empty falls back to the default keywords. */
    public static List<String> parseKeywords(String raw) {
        List<String> out = parseRaw(raw);
        if (out.isEmpty()) out = parseRaw(DEFAULT_KEYWORDS);
        return out;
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

    /** Any keyword as case-insensitive substring of title or location. */
    public static boolean matches(String title, String location,
                                  List<String> keys) {
        String hay = ((title == null ? "" : title) + " "
                + (location == null ? "" : location)).toLowerCase(Locale.US);
        for (String k : keys) if (k.length() > 0 && hay.contains(k)) return true;
        return false;
    }

    /** Matched shifts not yet ended at nowMs (in-progress included),
     *  sorted by start. */
    public static List<ICal.Event> upcoming(List<ICal.Event> events,
                                            List<String> keys, long nowMs) {
        List<ICal.Event> out = new ArrayList<ICal.Event>();
        if (events != null) for (ICal.Event e : events) {
            if (e.endMs <= nowMs) continue;
            if (matches(e.title, e.location, keys)) out.add(e);
        }
        Collections.sort(out, new Comparator<ICal.Event>() {
            public int compare(ICal.Event a, ICal.Event b) {
                return a.startMs < b.startMs ? -1 : (a.startMs == b.startMs ? 0 : 1);
            }
        });
        return out;
    }

    /** Monday 00:00 local of the week containing ms. */
    public static long weekStartMs(long ms) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(ms);
        c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0);
        int dow = c.get(Calendar.DAY_OF_WEEK); // Sun=1..Sat=7
        int back = (dow + 5) % 7;              // Mon=0
        c.add(Calendar.DAY_OF_MONTH, -back);
        return c.getTimeInMillis();
    }

    public static class Week {
        public int shifts;
        public double hours;
    }

    /** Shifts starting in the Mon-Sun week containing nowMs; hours sum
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
            if (!e.allDay && e.endMs > e.startMs)
                w.hours += (e.endMs - e.startMs) / 3600000.0;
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
