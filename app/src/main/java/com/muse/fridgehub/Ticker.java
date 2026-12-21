package com.muse.fridgehub;

import org.json.JSONArray;
import org.json.JSONObject;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Duet bottom ticker data (v2.10.0, variant B two-row).
 * SCORES: ESPN public scoreboards for NFL/MLB/NBA only
 * (Matthew's three leagues; NHL deliberately excluded).
 * NEWS: free RSS, no key — BBC World (WORLD), NPR National
 * (US), WTAE Local News (PGH). All verified fetchable from the
 * VM Dec 21, 2026. Pure parsers, desktop-tested.
 */
public final class Ticker {
    private Ticker() {}

    public static final String[][] LEAGUES = {
        {"NFL", "https://site.api.espn.com/apis/site/v2/sports/football/nfl/scoreboard"},
        {"MLB", "https://site.api.espn.com/apis/site/v2/sports/baseball/mlb/scoreboard"},
        {"NBA", "https://site.api.espn.com/apis/site/v2/sports/basketball/nba/scoreboard"},
    };
    public static final String[][] FEEDS = {
        {"WORLD", "https://feeds.bbci.co.uk/news/world/rss.xml"},
        {"US", "https://feeds.npr.org/1003/rss.xml"},
        {"PGH", "https://www.wtae.com/local-news-rss"},
    };
    /** NWS active alerts, Allegheny (PAC003) + Westmoreland
     *  (PAC129) counties — official api.weather.gov, free, no key.
     *  Verified Dec 21, 2026: 200, zero active alerts (contributes
     *  nothing until weather happens). County alert RSS checked:
     *  Allegheny 403, Westmoreland RSS is promo news-flash, not
     *  alerts — neither used. PulsePoint: no verified local agency
     *  feed — not used. No scraping sources. */
    public static final String ALERT_URL =
        "https://api.weather.gov/alerts/active?zone=PAC003,PAC129";
    public static final int MAX_HEADLINE = 140;
    public static final int PER_FEED = 8;

    public static class Game {
        public String league = "", state = ""; // pre / in / post
        public String away = "?", home = "?";
        public String awayScore = "", homeScore = "";
        public String detail = "", clock = "";
        public int period = 0;
        public long dateMs = 0;
        public boolean live() { return "in".equals(state); }
    }

    public static List<Game> parseScoreboard(String league, String body)
            throws Exception {
        List<Game> out = new ArrayList<Game>();
        JSONObject j = new JSONObject(body);
        JSONArray evs = j.optJSONArray("events");
        if (evs == null) return out;
        SimpleDateFormat iso = new SimpleDateFormat(
                "yyyy-MM-dd'T'HH:mm'Z'", Locale.US);
        iso.setTimeZone(TimeZone.getTimeZone("UTC"));
        for (int i = 0; i < evs.length(); i++) {
            JSONObject ev = evs.optJSONObject(i);
            if (ev == null) continue;
            JSONArray comps = ev.optJSONArray("competitions");
            if (comps == null || comps.length() == 0) continue;
            JSONObject comp = comps.optJSONObject(0);
            if (comp == null) continue;
            JSONArray competitors = comp.optJSONArray("competitors");
            if (competitors == null || competitors.length() != 2) continue;
            Game g = new Game();
            g.league = league;
            try { g.dateMs = iso.parse(ev.optString("date")).getTime(); }
            catch (Exception e) { g.dateMs = 0; }
            JSONObject status = comp.optJSONObject("status");
            if (status != null) {
                g.period = status.optInt("period", 0);
                g.clock = status.optString("displayClock", "");
                JSONObject type = status.optJSONObject("type");
                if (type != null) {
                    g.state = type.optString("state", "");
                    g.detail = type.optString("shortDetail",
                            type.optString("detail", ""));
                }
            }
            // ESPN lists home first, but trust homeAway when present.
            for (int k = 0; k < 2; k++) {
                JSONObject c = competitors.optJSONObject(k);
                if (c == null) continue;
                JSONObject team = c.optJSONObject("team");
                String abbr = team != null
                        ? team.optString("abbreviation", "?") : "?";
                String score = Sports.scoreText(c);
                boolean home = "home".equals(c.optString("homeAway", ""))
                        || (c.optString("homeAway", "").length() == 0 && k == 0);
                if (home) { g.home = abbr; g.homeScore = score; }
                else { g.away = abbr; g.awayScore = score; }
            }
            out.add(g);
        }
        return out;
    }

    /** "NFL CAR 17 @ PIT 13 Q4 2:31" / MLB uses inning detail. */
    public static String formatLive(Game g) {
        StringBuilder sb = new StringBuilder();
        sb.append(g.league).append(' ').append(g.away);
        if (g.awayScore.length() > 0) sb.append(' ').append(g.awayScore);
        sb.append(" @ ").append(g.home);
        if (g.homeScore.length() > 0) sb.append(' ').append(g.homeScore);
        String when = liveWhen(g);
        if (when.length() > 0) sb.append(' ').append(when);
        return sb.toString();
    }

    static String liveWhen(Game g) {
        String d = g.detail == null ? "" : g.detail.trim();
        if ("MLB".equals(g.league)) return d; // "Top 7th", "Mid 5th"…
        String low = d.toLowerCase(Locale.US);
        if (low.contains("half") || low.contains("end of")
                || low.contains("delay") || low.contains("postpon"))
            return d;
        if (g.period > 0) {
            String p = g.period <= 4 ? "Q" + g.period
                    : (g.period == 5 ? "OT" : "OT" + (g.period - 4));
            String clock = g.clock == null ? "" : g.clock.trim();
            if (clock.length() > 0 && !"0.0".equals(clock)
                    && !"0:00".equals(clock))
                return p + " " + clock;
            return p;
        }
        return d;
    }

    public static String formatFinal(Game g) {
        return "FINAL " + g.league + " " + g.away + " " + g.awayScore
                + " @ " + g.home + " " + g.homeScore;
    }

    public static String formatNext(Game g) {
        SimpleDateFormat show = new SimpleDateFormat(
                "EEE h:mm a", Locale.US);
        return "NEXT " + g.league + " " + g.away + " @ " + g.home
                + (g.dateMs > 0 ? " " + show.format(new Date(g.dateMs)) : "");
    }

    /**
     * Segments for the SCORES row. Live games win (all of them).
     * Otherwise today's finals + next upcoming within 7 days
     * (keeps MLB spring-training-in-February out in December).
     */
    public static List<String> scoreSegments(List<Game> games, long nowMs) {
        List<String> out = new ArrayList<String>();
        List<Game> live = new ArrayList<Game>();
        for (Game g : games) if (g.live()) live.add(g);
        if (!live.isEmpty()) {
            for (Game g : live) out.add(formatLive(g));
            return out;
        }
        List<Game> finals = new ArrayList<Game>();
        List<Game> next = new ArrayList<Game>();
        for (Game g : games) {
            if ("post".equals(g.state) && sameDay(g.dateMs, nowMs))
                finals.add(g);
            else if ("pre".equals(g.state) && g.dateMs > nowMs
                    && g.dateMs - nowMs <= 7L * 86400000L)
                next.add(g);
        }
        Collections.sort(finals, BY_DATE);
        Collections.sort(next, BY_DATE);
        for (Game g : finals) out.add(formatFinal(g));
        for (Game g : next) {
            if (out.size() >= 16) break;
            out.add(formatNext(g));
        }
        return out;
    }

    public static boolean anyLive(List<Game> games) {
        for (Game g : games) if (g.live()) return true;
        return false;
    }

    private static final Comparator<Game> BY_DATE = new Comparator<Game>() {
        public int compare(Game a, Game b) {
            return a.dateMs < b.dateMs ? -1 : (a.dateMs > b.dateMs ? 1 : 0);
        }
    };

    static boolean sameDay(long a, long b) {
        if (a <= 0 || b <= 0) return false;
        Calendar ca = Calendar.getInstance(); ca.setTimeInMillis(a);
        Calendar cb = Calendar.getInstance(); cb.setTimeInMillis(b);
        return ca.get(Calendar.YEAR) == cb.get(Calendar.YEAR)
                && ca.get(Calendar.DAY_OF_YEAR) == cb.get(Calendar.DAY_OF_YEAR);
    }

    // ---- RSS headlines ----

    private static final Pattern ITEM =
            Pattern.compile("<item[\\s>].*?</item>", Pattern.DOTALL);
    private static final Pattern TITLE =
            Pattern.compile("<title>(.*?)</title>", Pattern.DOTALL);

    /** Headlines from one RSS body, cleaned + capped + deduped. */
    public static List<String> parseRss(String body, int cap) {
        List<String> out = new ArrayList<String>();
        if (body == null) return out;
        HashSet<String> seen = new HashSet<String>();
        Matcher im = ITEM.matcher(body);
        while (im.find() && out.size() < cap) {
            Matcher tm = TITLE.matcher(im.group());
            if (!tm.find()) continue;
            String h = cleanHeadline(tm.group(1));
            if (h.length() < 8) continue;
            if (!seen.add(h.toLowerCase(Locale.US))) continue;
            out.add(h);
        }
        return out;
    }

    /** CDATA, tags, entities, whitespace; cap length with ellipsis. */
    public static String cleanHeadline(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        if (s.startsWith("<![CDATA[") && s.endsWith("]]>"))
            s = s.substring(9, s.length() - 3);
        s = s.replaceAll("<[^>]+>", " ");
        s = decodeEntities(s);
        s = s.replaceAll("\\s+", " ").trim();
        if (s.length() > MAX_HEADLINE)
            s = s.substring(0, MAX_HEADLINE - 1).trim() + "…";
        return s;
    }

    static String decodeEntities(String s) {
        StringBuilder sb = new StringBuilder();
        int i = 0;
        while (i < s.length()) {
            char ch = s.charAt(i);
            if (ch == '&') {
                int semi = s.indexOf(';', i);
                if (semi > i && semi - i <= 10) {
                    String ent = s.substring(i + 1, semi);
                    String rep = entity(ent);
                    if (rep != null) { sb.append(rep); i = semi + 1; continue; }
                }
            }
            sb.append(ch);
            i++;
        }
        return sb.toString();
    }

    private static String entity(String ent) {
        if (ent.equals("amp")) return "&";
        if (ent.equals("lt")) return "<";
        if (ent.equals("gt")) return ">";
        if (ent.equals("quot")) return "\"";
        if (ent.equals("apos")) return "'";
        if (ent.equals("nbsp")) return " ";
        if (ent.equals("rsquo") || ent.equals("lsquo")) return "'";
        if (ent.equals("rdquo") || ent.equals("ldquo")) return "\"";
        if (ent.equals("mdash")) return "—";
        if (ent.equals("ndash")) return "–";
        if (ent.equals("hellip")) return "…";
        try {
            if (ent.startsWith("#x") || ent.startsWith("#X"))
                return String.valueOf((char) Integer.parseInt(
                        ent.substring(2), 16));
            if (ent.startsWith("#"))
                return String.valueOf((char) Integer.parseInt(
                        ent.substring(1)));
        } catch (Exception e) { return null; }
        return null;
    }

    /**
     * NWS GeoJSON alerts -> "ALERT Winter Storm Warning —
     * Allegheny, Westmoreland until Tue 6:00 AM" segments.
     * Empty features -> empty list (contributes nothing).
     */
    public static List<String> parseNwsAlerts(String body) throws Exception {
        List<String> out = new ArrayList<String>();
        JSONObject j = new JSONObject(body);
        JSONArray feats = j.optJSONArray("features");
        if (feats == null) return out;
        HashSet<String> seen = new HashSet<String>();
        SimpleDateFormat iso = new SimpleDateFormat(
                "yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US);
        SimpleDateFormat show = new SimpleDateFormat(
                "EEE h:mm a", Locale.US);
        for (int i = 0; i < feats.length() && out.size() < 6; i++) {
            JSONObject f = feats.optJSONObject(i);
            if (f == null) continue;
            JSONObject props = f.optJSONObject("properties");
            if (props == null) continue;
            String event = props.optString("event", "").trim();
            if (event.length() == 0) continue;
            String area = props.optString("areaDesc", "").trim()
                    .replace(";", ",");
            String key = (event + "|" + area).toLowerCase(Locale.US);
            if (!seen.add(key)) continue;
            StringBuilder sb = new StringBuilder("ALERT ");
            sb.append(event);
            if (area.length() > 0) sb.append(" — ").append(area);
            String expires = props.optString("expires", "");
            try {
                sb.append(" until ").append(show.format(
                        iso.parse(expires)));
            } catch (Exception e) { /* no expiry shown */ }
            String seg = sb.toString();
            if (seg.length() > MAX_HEADLINE)
                seg = seg.substring(0, MAX_HEADLINE - 1).trim() + "…";
            out.add(seg);
        }
        return out;
    }

    /** Alerts first, then interleaved headlines. */
    public static List<String> newsSegments(List<List<String>> perFeed,
                                            List<String> alerts) {
        List<String> out = new ArrayList<String>();
        if (alerts != null) out.addAll(alerts);
        out.addAll(newsSegments(perFeed));
        return out;
    }

    /**
     * Interleave WORLD/US/PGH round-robin so local headlines are
     * not buried after 8 world ones. Input: per-feed lists in
     * FEEDS order. Output segments carry their tag prefix.
     */
    public static List<String> newsSegments(List<List<String>> perFeed) {
        List<String> out = new ArrayList<String>();
        HashSet<String> seen = new HashSet<String>();
        int max = 0;
        for (List<String> l : perFeed) max = Math.max(max, l.size());
        for (int i = 0; i < max; i++) {
            for (int f = 0; f < perFeed.size(); f++) {
                if (i >= perFeed.get(f).size()) continue;
                String h = perFeed.get(f).get(i);
                if (!seen.add(h.toLowerCase(Locale.US))) continue;
                String tag = f < FEEDS.length ? FEEDS[f][0] : "NEWS";
                out.add(tag + "  " + h);
            }
        }
        return out;
    }
}
