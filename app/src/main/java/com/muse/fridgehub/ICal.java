package com.muse.fridgehub;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;

/**
 * Hand-rolled iCalendar parser + recurrence expansion.
 * Supported: VEVENT, DTSTART/DTEND (UTC 'Z', TZID=..., floating local,
 * VALUE=DATE all-day), SUMMARY, LOCATION, DESCRIPTION, RRULE
 * FREQ=DAILY|WEEKLY|MONTHLY|YEARLY with INTERVAL, COUNT, UNTIL, BYDAY
 * (weekly), EXDATE. Not supported: BYSETPOS, BYMONTHDAY lists, RECURRENCE-ID
 * overrides, RDATE. Good enough for Google Calendar secret-iCal feeds of
 * ordinary family events; limits documented in BUILD_NOTES.
 */
public final class ICal {

    public static class Event {
        public String title = "";
        public String location = "";
        public String calendarLabel = "";
        public int color;
        public long startMs;
        public long endMs;
        public boolean allDay;
        // v2.4.0: locally-entered shift not yet seen in the iCal feed
        // (ShiftEntry pending list); eventId is the Google Calendar id
        // returned by Apps Script, used for exact delete.
        public boolean pending;
        public String eventId = "";
    }

    private static class Raw {
        String summary = "", location = "";
        long startMs, endMs;
        boolean allDay;
        String rrule;
        TimeZone tz;
        Set<Long> exdates = new HashSet<Long>();
    }

    /** Parse + expand occurrences overlapping [windowStart, windowEnd]. */
    public static List<Event> parse(String ics, String label, int color,
                                    long windowStart, long windowEnd) {
        List<Event> out = new ArrayList<Event>();
        if (ics == null) return out;
        // Unfold continuation lines.
        String unfolded = ics.replace("\r\n ", "").replace("\n ", "")
                             .replace("\r\n\t", "").replace("\n\t", "");
        String[] lines = unfolded.split("\r\n|\n|\r");
        Raw cur = null;
        for (String line : lines) {
            if (line.equals("BEGIN:VEVENT")) { cur = new Raw(); continue; }
            if (line.equals("END:VEVENT")) {
                if (cur != null) expand(cur, label, color, windowStart, windowEnd, out);
                cur = null; continue;
            }
            if (cur == null) continue;
            int colon = line.indexOf(':');
            if (colon < 0) continue;
            String nameParams = line.substring(0, colon);
            String value = line.substring(colon + 1);
            String[] parts = nameParams.split(";");
            String name = parts[0].toUpperCase(Locale.US);
            Map<String, String> params = new HashMap<String, String>();
            for (int i = 1; i < parts.length; i++) {
                int eq = parts[i].indexOf('=');
                if (eq > 0) params.put(parts[i].substring(0, eq).toUpperCase(Locale.US),
                                       parts[i].substring(eq + 1));
            }
            try {
                if (name.equals("SUMMARY")) cur.summary = unescape(value);
                else if (name.equals("LOCATION")) cur.location = unescape(value);
                else if (name.equals("DTSTART")) {
                    cur.tz = tzFor(params);
                    cur.allDay = "DATE".equals(params.get("VALUE")) || value.length() == 8;
                    cur.startMs = parseDate(value, cur.tz);
                    if (cur.endMs == 0) cur.endMs = cur.startMs + (cur.allDay ? 86400000L : 3600000L);
                } else if (name.equals("DTEND")) {
                    cur.endMs = parseDate(value, tzFor(params));
                } else if (name.equals("RRULE")) {
                    cur.rrule = value;
                } else if (name.equals("EXDATE")) {
                    TimeZone tz = tzFor(params);
                    for (String v : value.split(",")) cur.exdates.add(parseDate(v.trim(), tz));
                }
            } catch (Exception e) {
                Logg.log("iCal skip field " + name + ": " + e.getMessage());
            }
        }
        Collections.sort(out, new Comparator<Event>() {
            public int compare(Event a, Event b) {
                if (a.startMs != b.startMs) return a.startMs < b.startMs ? -1 : 1;
                return a.title.compareToIgnoreCase(b.title);
            }
        });
        return out;
    }

    private static TimeZone tzFor(Map<String, String> params) {
        String tzid = params.get("TZID");
        if (tzid != null) {
            tzid = tzid.replace("\"", "");
            TimeZone tz = TimeZone.getTimeZone(tzid);
            // getTimeZone silently returns GMT for unknown ids; that is the
            // best fallback available. America/New_York resolves correctly.
            return tz;
        }
        return TimeZone.getDefault();
    }

    static long parseDate(String v, TimeZone tz) throws Exception {
        v = v.trim();
        if (v.length() == 8) { // yyyyMMdd all-day
            SimpleDateFormat f = new SimpleDateFormat("yyyyMMdd", Locale.US);
            f.setTimeZone(TimeZone.getDefault());
            return f.parse(v).getTime();
        }
        boolean utc = v.endsWith("Z");
        String core = utc ? v.substring(0, v.length() - 1) : v;
        SimpleDateFormat f = new SimpleDateFormat("yyyyMMdd'T'HHmmss", Locale.US);
        f.setTimeZone(utc ? TimeZone.getTimeZone("UTC") : tz);
        return f.parse(core).getTime();
    }

    private static String unescape(String s) {
        return s.replace("\\n", " ").replace("\\N", " ")
                .replace("\\,", ",").replace("\\;", ";").replace("\\\\", "\\").trim();
    }

    private static void expand(Raw r, String label, int color,
                               long winStart, long winEnd, List<Event> out) {
        if (r.startMs == 0) return;
        long dur = Math.max(0, r.endMs - r.startMs);
        if (r.rrule == null) {
            addIfInWindow(r, label, color, r.startMs, dur, winStart, winEnd, out);
            return;
        }
        Map<String, String> rule = new HashMap<String, String>();
        for (String kv : r.rrule.split(";")) {
            int eq = kv.indexOf('=');
            if (eq > 0) rule.put(kv.substring(0, eq).toUpperCase(Locale.US),
                                 kv.substring(eq + 1).toUpperCase(Locale.US));
        }
        String freq = rule.get("FREQ");
        int interval = parseInt(rule.get("INTERVAL"), 1);
        if (interval < 1) interval = 1;
        int count = parseInt(rule.get("COUNT"), -1);
        long until = Long.MAX_VALUE;
        if (rule.containsKey("UNTIL")) {
            try { until = parseDate(rule.get("UNTIL"), r.tz); } catch (Exception ignored) {}
        }
        TimeZone tz = r.tz != null ? r.tz : TimeZone.getDefault();
        int produced = 0;
        int guard = 0;

        if ("WEEKLY".equals(freq) && rule.containsKey("BYDAY")) {
            // Walk week by week from DTSTART's week, emitting BYDAY days.
            int[] days = parseByDay(rule.get("BYDAY"));
            Calendar week = Calendar.getInstance(tz);
            week.setTimeInMillis(r.startMs);
            // rewind to Sunday of that week, keep time-of-day from DTSTART
            int dow = week.get(Calendar.DAY_OF_WEEK);
            week.add(Calendar.DAY_OF_YEAR, -(dow - Calendar.SUNDAY));
            Calendar startCal = Calendar.getInstance(tz);
            startCal.setTimeInMillis(r.startMs);
            while (guard++ < 600) {
                for (int d : days) {
                    Calendar occ = (Calendar) week.clone();
                    occ.add(Calendar.DAY_OF_YEAR, d - Calendar.SUNDAY);
                    occ.set(Calendar.HOUR_OF_DAY, startCal.get(Calendar.HOUR_OF_DAY));
                    occ.set(Calendar.MINUTE, startCal.get(Calendar.MINUTE));
                    occ.set(Calendar.SECOND, startCal.get(Calendar.SECOND));
                    occ.set(Calendar.MILLISECOND, 0);
                    long t = occ.getTimeInMillis();
                    if (t < r.startMs) continue;
                    if (t > until || t > winEnd) { if (t > until) return; continue; }
                    if (count >= 0 && produced >= count) return;
                    produced++;
                    if (!r.exdates.contains(t))
                        addIfInWindow(r, label, color, t, dur, winStart, winEnd, out);
                }
                week.add(Calendar.WEEK_OF_YEAR, interval);
                if (week.getTimeInMillis() > winEnd && week.getTimeInMillis() > until) break;
                if (week.getTimeInMillis() > winEnd + 7L * 86400000L) break;
            }
            return;
        }

        int field;
        if ("DAILY".equals(freq)) field = Calendar.DAY_OF_YEAR;
        else if ("WEEKLY".equals(freq)) field = Calendar.WEEK_OF_YEAR;
        else if ("MONTHLY".equals(freq)) field = Calendar.MONTH;
        else if ("YEARLY".equals(freq)) field = Calendar.YEAR;
        else { // unknown freq: treat as single
            addIfInWindow(r, label, color, r.startMs, dur, winStart, winEnd, out);
            return;
        }
        Calendar cal = Calendar.getInstance(tz);
        cal.setTimeInMillis(r.startMs);
        while (guard++ < 2000) {
            long t = cal.getTimeInMillis();
            if (t > until) break;
            if (count >= 0 && produced >= count) break;
            produced++;
            if (!r.exdates.contains(t))
                addIfInWindow(r, label, color, t, dur, winStart, winEnd, out);
            if (t > winEnd) break;
            cal.add(field, interval);
        }
    }

    private static void addIfInWindow(Raw r, String label, int color, long start,
                                      long dur, long winStart, long winEnd,
                                      List<Event> out) {
        if (start + dur < winStart || start > winEnd) return;
        Event e = new Event();
        e.title = r.summary.length() > 0 ? r.summary : "(no title)";
        e.location = r.location;
        e.calendarLabel = label;
        e.color = color;
        e.startMs = start;
        e.endMs = start + dur;
        e.allDay = r.allDay;
        out.add(e);
    }

    private static int[] parseByDay(String s) {
        String[] toks = s.split(",");
        int[] days = new int[toks.length];
        int n = 0;
        for (String t : toks) {
            t = t.trim();
            // strip ordinal prefix like 2TU / -1FR (ordinal ignored: subset)
            while (t.length() > 2) t = t.substring(1);
            int d = 0;
            if (t.equals("SU")) d = Calendar.SUNDAY;
            else if (t.equals("MO")) d = Calendar.MONDAY;
            else if (t.equals("TU")) d = Calendar.TUESDAY;
            else if (t.equals("WE")) d = Calendar.WEDNESDAY;
            else if (t.equals("TH")) d = Calendar.THURSDAY;
            else if (t.equals("FR")) d = Calendar.FRIDAY;
            else if (t.equals("SA")) d = Calendar.SATURDAY;
            if (d > 0) days[n++] = d;
        }
        int[] r = new int[n];
        System.arraycopy(days, 0, r, 0, n);
        java.util.Arrays.sort(r);
        return r;
    }

    private static int parseInt(String s, int dflt) {
        if (s == null) return dflt;
        try { return Integer.parseInt(s.trim()); } catch (Exception e) { return dflt; }
    }

    private ICal() {}
}
