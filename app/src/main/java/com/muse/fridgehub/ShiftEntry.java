package com.muse.fridgehub;

import java.io.UnsupportedEncodingException;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure logic for manual Keegan shift entry (v2.4.0): time-wheel math,
 * overnight shifts, Apps Script payload/response handling, and the local
 * "pending shifts" list.
 *
 * Why pending shifts exist: writes go to Google Calendar through the
 * Apps Script (CalendarApp), but the tablet reads the calendar back via
 * the secret-iCal feed, which Google can lag by minutes to hours. A
 * just-added shift is kept locally and merged into the Keegan tab
 * immediately, then dropped once the iCal feed shows the same event
 * (same title + start), so it never shows twice and never vanishes
 * while the feed catches up.
 *
 * No Android deps (regex extraction instead of org.json, same pattern
 * as Ambient/DriveTime) so desktop tests cover everything here.
 */
public final class ShiftEntry {
    public static final String DEFAULT_TITLE = "Keegan — Walmart";
    /** Pre-v2.4.4 default: bare mall name Nominatim couldn't find. */
    public static final String OLD_DEFAULT_LOCATION = "Walmart Pittsburgh Mills";
    /** Full street address so LEAVE BY geocodes it (Walmart
     *  Supercenter #3838, Tarentum — walmart.com/store/3838). */
    public static final String DEFAULT_LOCATION =
            "Walmart Pittsburgh Mills, 2010 Village Center Dr, "
            + "Tarentum, PA 15084";

    /** v2.4.4 migration: stored default equal to the old bare mall
     *  name (any case/spacing) -> new full-address default. Returns
     *  null when nothing to migrate (unset, already new, or a custom
     *  location Matthew typed — preserved untouched). */
    public static String migrateDefaultLocation(String stored) {
        if (stored == null) return null;
        return normTitle(stored).equals(normTitle(OLD_DEFAULT_LOCATION))
                ? DEFAULT_LOCATION : null;
    }

    /** v2.4.4: pending local shifts saved with the old bare location
     *  get the full address so their LEAVE BY works before the iCal
     *  feed catches up. Exact old-default match only; returns how
     *  many entries changed. The Google Calendar event itself keeps
     *  the old location text until edited there. */
    public static int migratePendingLocations(List<Pending> pending) {
        int n = 0;
        if (pending != null) for (Pending p : pending)
            if (normTitle(p.location).equals(normTitle(OLD_DEFAULT_LOCATION))) {
                p.location = DEFAULT_LOCATION;
                n++;
            }
        return n;
    }
    public static final String DESCRIPTION = "Added from Fridge Hub";
    /** Longest believable shift; wheel combos beyond this are mistakes. */
    public static final long MAX_SHIFT_MS = 18L * 3600000L;
    public static final long PRUNE_MS = 7L * 86400000L;

    private ShiftEntry() {}

    // ---------- time wheels ----------

    /** 12-hour wheel value (1-12) + AM/PM -> 0-23. */
    public static int toHour24(int hour12, boolean pm) {
        int h = hour12 % 12;              // 12 -> 0
        return pm ? h + 12 : h;           // 12 PM -> 12, 12 AM -> 0
    }

    /** {hour12 (1-12), pm?1:0} for a 0-23 hour; inverse of toHour24. */
    public static int[] fromHour24(int hour24) {
        int pm = (hour24 >= 12) ? 1 : 0;
        int h = hour24 % 12;
        if (h == 0) h = 12;
        return new int[]{h, pm};
    }

    public static class Times {
        public long startMs, endMs;
        public boolean overnight;   // end rolled into the next day
        public String error = "";   // non-empty = do not save
    }

    /**
     * Wheel values on a tapped day -> absolute start/end.
     * End at or before start means the shift runs past midnight
     * (e.g. 10 PM - 6 AM, or 4 PM - 12 AM), so end rolls +1 day.
     * Equal start/end wheels would make a 24h "shift" and anything
     * over MAX_SHIFT_MS is rejected as a wheel mistake.
     */
    public static Times buildTimes(long dayMs,
                                   int startH12, int startMin, boolean startPm,
                                   int endH12, int endMin, boolean endPm) {
        Times t = new Times();
        t.startMs = atTime(dayMs, toHour24(startH12, startPm), startMin);
        t.endMs = atTime(dayMs, toHour24(endH12, endPm), endMin);
        if (t.endMs <= t.startMs) {
            Calendar c = Calendar.getInstance();
            c.setTimeInMillis(t.endMs);
            c.add(Calendar.DAY_OF_MONTH, 1);   // DST-safe next day
            t.endMs = c.getTimeInMillis();
            t.overnight = true;
        }
        long dur = t.endMs - t.startMs;
        if (dur <= 0 || dur > MAX_SHIFT_MS)
            t.error = "That makes a " + Math.round(dur / 3600000.0)
                    + "-hour shift — check the start/end wheels.";
        return t;
    }

    private static long atTime(long dayMs, int hour24, int minute) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(dayMs);
        c.set(Calendar.HOUR_OF_DAY, hour24);
        c.set(Calendar.MINUTE, minute);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    /** "4:00 PM – 10:00 PM • 6h" / "10:00 PM – 6:00 AM (next day) • 8h". */
    public static String summary(Times t) {
        SimpleDateFormat f = new SimpleDateFormat("h:mm a", Locale.US);
        String s = f.format(new java.util.Date(t.startMs)) + " – "
                + f.format(new java.util.Date(t.endMs));
        if (t.overnight) s += " (next day)";
        long mins = Math.round((t.endMs - t.startMs) / 60000.0);
        long h = mins / 60, m = mins % 60;
        s += "  •  " + (m == 0 ? h + "h" : h + "h " + m + "m");
        return s;
    }

    // ---------- Apps Script payload / response ----------

    /** ISO-8601 UTC, the format Apps Script's new Date() parses reliably. */
    public static String isoUtc(long ms) {
        SimpleDateFormat f =
                new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        return f.format(new java.util.Date(ms));
    }

    /** Query params for action=addShift (token/action added by caller). */
    public static String[][] addParams(String title, long startMs, long endMs,
                                       String location, String calendar) {
        return addParams(title, startMs, endMs, location, calendar, "", false);
    }

    /** inviteEmail (Kelly) comes from tablet Settings prefs only — never
     *  hardcoded/committed. sendInvites=false still adds her as a guest
     *  silently when an email is given; no email = no guest. */
    public static String[][] addParams(String title, long startMs, long endMs,
                                       String location, String calendar,
                                       String inviteEmail, boolean sendInvites) {
        return addParams(title, startMs, endMs, location, calendar,
                inviteEmail, sendInvites, DESCRIPTION);
    }

    /** Same as above with a caller-supplied description (the
     *  Calendar tab's Add Event notes, v2.15.7 fix 8). Blank
     *  notes fall back to the standard DESCRIPTION line. The
     *  script side (addShift_) already accepts description. */
    public static String[][] addParams(String title, long startMs, long endMs,
                                       String location, String calendar,
                                       String inviteEmail, boolean sendInvites,
                                       String description) {
        return new String[][]{
                {"title", title == null || title.trim().length() == 0
                        ? DEFAULT_TITLE : title.trim()},
                {"start", isoUtc(startMs)},
                {"end", isoUtc(endMs)},
                {"location", location == null ? "" : location.trim()},
                {"description", description == null
                        || description.trim().length() == 0
                        ? DESCRIPTION : description.trim()},
                {"calendar", calendar == null ? "" : calendar.trim()},
                {"inviteEmail", inviteEmail == null ? "" : inviteEmail.trim()},
                {"sendInvites", sendInvites ? "true" : "false"}};
    }

    /** Loose sanity check for the invite field (real validation is
     *  Google's when the invite sends). */
    public static boolean looksLikeEmail(String s) {
        if (s == null) return false;
        String v = s.trim();
        int at = v.indexOf('@');
        return at > 0 && v.indexOf('.', at) > at + 1
                && v.indexOf(' ') < 0 && v.length() > 5;
    }

    /** Query params for action=deleteShift. eventId wins when known;
     *  otherwise the script searches by title + start window. */
    public static String[][] deleteParams(String eventId, String title,
                                          long startMs, String calendar) {
        return new String[][]{
                {"eventId", eventId == null ? "" : eventId.trim()},
                {"title", title == null ? "" : title.trim()},
                {"start", isoUtc(startMs)},
                {"calendar", calendar == null ? "" : calendar.trim()},
                {"sendInvites", "true"}};
    }

    private static final Pattern EVENT_ID =
            Pattern.compile("\"eventId\"\\s*:\\s*\"([^\"]*)\"");
    private static final Pattern CAL_NAME =
            Pattern.compile("\"calendarName\"\\s*:\\s*\"([^\"]*)\"");

    /** eventId out of an addShift success body; "" when absent. */
    public static String parseEventId(String json) {
        if (json == null) return "";
        Matcher m = EVENT_ID.matcher(json);
        return m.find() ? m.group(1) : "";
    }

    public static String parseCalendarName(String json) {
        if (json == null) return "";
        Matcher m = CAL_NAME.matcher(json);
        return m.find() ? m.group(1) : "";
    }

    /** Old Code.gs (pre-v2.4.0) answers shift actions with
     *  "Unknown action: addShift" — that means redeploy, not a bad shift. */
    public static boolean isUnknownAction(String error) {
        return error != null
                && error.toLowerCase(Locale.US).contains("unknown action");
    }

    public static final String REDEPLOY_HELP =
            "The Apps Script is still running the old Code.gs, which "
            + "doesn't know about calendar shifts yet.\n\n"
            + "One-time fix: open the shared Sheet → Extensions → Apps "
            + "Script, replace the code with the new Code.gs (keep your "
            + "TOKEN word the same), then Deploy → Manage deployments → "
            + "pencil → Version: New version → Deploy, and approve the "
            + "Calendar permission when Google asks.\n\n"
            + "Shopping/dinner keep working either way.";

    // ---------- pending shifts (local bridge over iCal lag) ----------

    public static class Pending {
        public String title = DEFAULT_TITLE;
        public String location = "";
        public String eventId = "";   // from Apps Script, for exact delete
        public long startMs, endMs, addedMs;
    }

    public static ICal.Event toEvent(Pending p, int color) {
        ICal.Event e = new ICal.Event();
        e.title = p.title;
        e.location = p.location;
        e.calendarLabel = "Fridge Hub";
        e.color = color;
        e.startMs = p.startMs;
        e.endMs = p.endMs;
        e.allDay = false;
        e.pending = true;
        e.eventId = p.eventId;
        return e;
    }

    static String normTitle(String s) {
        return (s == null ? "" : s).trim().toLowerCase(Locale.US)
                .replaceAll("\\s+", " ");
    }

    /** Same shift? Title (normalized) + start within 2 minutes. The
     *  title check stops a different event at the same time (practice
     *  vs shift) from swallowing a pending entry. */
    public static boolean sameShift(Pending p, ICal.Event e) {
        return e != null && !e.pending
                && Math.abs(e.startMs - p.startMs) <= 120000L
                && normTitle(e.title).equals(normTitle(p.title));
    }

    public static boolean inFeed(Pending p, List<ICal.Event> events) {
        if (events != null) for (ICal.Event e : events)
            if (sameShift(p, e)) return true;
        return false;
    }

    /**
     * Drop pending entries the iCal feed now shows (dedupe), and stale
     * ones: added over 7 days ago AND already started, or ended over
     * 7 days ago. A future shift entered weeks ahead is kept until it
     * passes — pruning it at added+7d would make it vanish from the
     * tab if its calendar isn't one of the iCal feeds.
     */
    public static List<Pending> prune(List<Pending> pending,
                                      List<ICal.Event> events, long nowMs) {
        List<Pending> out = new ArrayList<Pending>();
        if (pending != null) for (Pending p : pending) {
            if (inFeed(p, events)) continue;
            if (p.endMs < nowMs - PRUNE_MS) continue;
            if (p.addedMs < nowMs - PRUNE_MS && p.startMs < nowMs) continue;
            out.add(p);
        }
        return out;
    }

    /** Feed events + pending shifts the feed hasn't caught up to yet,
     *  sorted by start. Input lists are not mutated. */
    public static List<ICal.Event> merge(List<ICal.Event> events,
                                         List<Pending> pending, int color) {
        List<ICal.Event> out = new ArrayList<ICal.Event>();
        if (events != null) out.addAll(events);
        if (pending != null) for (Pending p : pending)
            if (!inFeed(p, events)) out.add(toEvent(p, color));
        Collections.sort(out, new Comparator<ICal.Event>() {
            public int compare(ICal.Event a, ICal.Event b) {
                if (a.startMs != b.startMs) return a.startMs < b.startMs ? -1 : 1;
                return a.title.compareToIgnoreCase(b.title);
            }
        });
        return out;
    }

    // Pending persistence: one URL-encoded TSV line per shift in prefs.
    // (No org.json on desktop; this round-trips any title/location.)

    public static String serialize(List<Pending> pending) {
        StringBuilder sb = new StringBuilder();
        if (pending != null) for (Pending p : pending) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(enc(p.title)).append('\t')
              .append(enc(p.location)).append('\t')
              .append(enc(p.eventId)).append('\t')
              .append(p.startMs).append('\t')
              .append(p.endMs).append('\t')
              .append(p.addedMs);
        }
        return sb.toString();
    }

    public static List<Pending> parse(String raw) {
        List<Pending> out = new ArrayList<Pending>();
        if (raw == null || raw.trim().length() == 0) return out;
        for (String line : raw.split("\n")) {
            String[] f = line.split("\t", -1);
            if (f.length < 6) continue;
            try {
                Pending p = new Pending();
                p.title = dec(f[0]);
                p.location = dec(f[1]);
                p.eventId = dec(f[2]);
                p.startMs = Long.parseLong(f[3].trim());
                p.endMs = Long.parseLong(f[4].trim());
                p.addedMs = Long.parseLong(f[5].trim());
                if (p.endMs > p.startMs) out.add(p);
            } catch (Exception ignored) { /* skip corrupt line */ }
        }
        return out;
    }

    private static String enc(String s) {
        try { return URLEncoder.encode(s == null ? "" : s, "UTF-8"); }
        catch (UnsupportedEncodingException e) { return ""; }
    }

    private static String dec(String s) {
        try { return URLDecoder.decode(s == null ? "" : s, "UTF-8"); }
        catch (Exception e) { return s == null ? "" : s; }
    }

    // ---------- delete tombstones ----------
    // A deleted shift can reappear for a while via the lagging iCal
    // feed. Remember title+start for 7 days and hide matches in the
    // Keegan tab so delete looks deleted.

    public static String tombstoneKey(String title, long startMs) {
        return normTitle(title) + "|" + (startMs / 60000L);
    }

    /** raw = "key@deletedMs" lines. Returns keys still within 7 days. */
    public static List<String> liveTombstones(String raw, long nowMs) {
        List<String> out = new ArrayList<String>();
        if (raw == null) return out;
        for (String line : raw.split("\n")) {
            int at = line.lastIndexOf('@');
            if (at <= 0) continue;
            try {
                long when = Long.parseLong(line.substring(at + 1).trim());
                if (nowMs - when <= PRUNE_MS)
                    out.add(line.substring(0, at));
            } catch (Exception ignored) { /* skip corrupt line */ }
        }
        return out;
    }

    public static String addTombstone(String raw, String title,
                                      long startMs, long nowMs) {
        String key = tombstoneKey(title, startMs);
        List<String> live = liveTombstones(raw, nowMs);
        StringBuilder sb = new StringBuilder();
        if (raw != null) for (String line : raw.split("\n")) {
            int at = line.lastIndexOf('@');
            if (at <= 0) continue;
            String k = line.substring(0, at);
            if (k.equals(key) || !live.contains(k)) continue;
            if (sb.length() > 0) sb.append('\n');
            sb.append(line.trim());   // keep original deletion time
        }
        if (sb.length() > 0) sb.append('\n');
        sb.append(key).append('@').append(nowMs);
        return sb.toString();
    }

    public static boolean isTombstoned(ICal.Event e, List<String> keys) {
        return e != null && keys != null
                && keys.contains(tombstoneKey(e.title, e.startMs));
    }
}
