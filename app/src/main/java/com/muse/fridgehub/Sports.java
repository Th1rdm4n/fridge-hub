package com.muse.fridgehub;

import org.json.JSONArray;
import org.json.JSONObject;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Pittsburgh teams via ESPN public schedule endpoints (v2.9.0).
 * Verified Dec 21, 2026: football/nfl, hockey/nhl, baseball/mlb,
 * all team abbreviation "pit". Parser desktop-tested.
 */
public final class Sports {
    private Sports() {}

    public static class Team {
        public String key = "", name = "", league = "", division = "";
        public String record = "", nextLine = "", lastLine = "";
        public String watchLine = "", liveLine = "";
        public int state = Duet.OFFSEASON, order = 0;
        public long nextMs = 0, lastMs = 0;
    }

    public static final String[][] TEAMS = {
        {"steelers", "Steelers", "NFL", "AFC North",
         "https://site.api.espn.com/apis/site/v2/sports/football/nfl/teams/pit/schedule"},
        {"penguins", "Penguins", "NHL", "Metropolitan",
         "https://site.api.espn.com/apis/site/v2/sports/hockey/nhl/teams/pit/schedule"},
        {"pirates", "Pirates", "MLB", "NL Central",
         "https://site.api.espn.com/apis/site/v2/sports/baseball/mlb/teams/pit/schedule"},
    };

    public static Team blank(int idx) {
        Team t = new Team();
        t.key = TEAMS[idx][0]; t.name = TEAMS[idx][1];
        t.league = TEAMS[idx][2]; t.division = TEAMS[idx][3];
        t.order = idx;
        return t;
    }

    public static String scoreText(JSONObject competitor) {
        if (competitor == null) return "";
        Object s = competitor.opt("score");
        if (s == null || s == JSONObject.NULL) return "";
        if (s instanceof JSONObject) {
            JSONObject o = (JSONObject) s;
            String dv = o.optString("displayValue", "");
            if (dv.length() > 0) return dv;
            if (o.has("value") && !o.isNull("value")) {
                double v = o.optDouble("value", Double.NaN);
                if (!Double.isNaN(v))
                    return v == Math.floor(v) ? String.valueOf((long) v)
                            : String.valueOf(v);
            }
            return "";
        }
        return String.valueOf(s).trim();
    }

    public static Team parse(int idx, String body, long nowMs) throws Exception {
        Team t = blank(idx);
        JSONObject j = new JSONObject(body);
        JSONObject team = j.optJSONObject("team");
        if (team != null) {
            t.record = team.optString("recordSummary", "");
            String standing = team.optString("standingSummary", "");
            if (standing.length() > 0) t.division = shortenStanding(standing);
        }
        JSONArray evs = j.optJSONArray("events");
        if (evs == null) return t;
        SimpleDateFormat iso = new SimpleDateFormat(
                "yyyy-MM-dd'T'HH:mm'Z'", Locale.US);
        iso.setTimeZone(TimeZone.getTimeZone("UTC"));
        SimpleDateFormat show = new SimpleDateFormat(
                "EEE MMM d • h:mm a", Locale.US);
        boolean live = false;
        String nextSeasonType = "";
        for (int i = 0; i < evs.length(); i++) {
            JSONObject ev = evs.getJSONObject(i);
            long when;
            try { when = iso.parse(ev.optString("date")).getTime(); }
            catch (Exception e) { continue; }
            String name = ev.optString("name");
            String seasonType = "";
            JSONObject st = ev.optJSONObject("seasonType");
            if (st != null) seasonType = st.optString("name", "");
            String state = "", detail = "", score = "", watch = "";
            String matchup = "";
            JSONArray comps = ev.optJSONArray("competitions");
            if (comps != null && comps.length() > 0) {
                JSONObject comp = comps.getJSONObject(0);
                JSONObject status = comp.optJSONObject("status");
                if (status != null) {
                    JSONObject type = status.optJSONObject("type");
                    if (type != null) {
                        state = type.optString("state", "");
                        detail = type.optString("shortDetail",
                                type.optString("detail", ""));
                    }
                }
                JSONArray competitors = comp.optJSONArray("competitors");
                if (competitors != null && competitors.length() == 2) {
                    String a = abbr(competitors.getJSONObject(0));
                    String b = abbr(competitors.getJSONObject(1));
                    String sa = scoreText(competitors.getJSONObject(0));
                    String sb = scoreText(competitors.getJSONObject(1));
                    if (sa.length() > 0 && sb.length() > 0)
                        score = a + " " + sa + " \u2013 " + b + " " + sb;
                    // ESPN lists home first: "NYR @ PIT" (v2.9.1 —
                    // full names truncated on the Duet cards).
                    matchup = b + " @ " + a;
                }
                JSONArray bc = comp.optJSONArray("broadcasts");
                StringBuilder wb = new StringBuilder();
                if (bc != null) {
                    for (int k = 0; k < bc.length() && k < 2; k++) {
                        JSONObject media = bc.getJSONObject(k)
                                .optJSONObject("media");
                        if (media != null) {
                            String sn = media.optString("shortName", "");
                            if (sn.length() > 0) {
                                if (wb.length() > 0) wb.append(" / ");
                                wb.append(sn);
                            }
                        }
                    }
                }
                JSONObject venue = comp.optJSONObject("venue");
                String vn = venue != null ? venue.optString("fullName", "") : "";
                if (wb.length() > 0) watch = wb.toString();
                if (vn.length() > 0)
                    watch += (watch.length() > 0 ? "  •  " : "") + vn;
            }
            if ("in".equals(state)) {
                live = true;
                t.liveLine = (score.length() > 0 ? score : name)
                        + (detail.length() > 0 ? "  •  " + detail : "");
                t.nextMs = when;
                t.nextLine = matchup.length() > 0 ? matchup : name;
                if (watch.length() > 0) t.watchLine = watch;
            } else if (when > nowMs && t.nextMs == 0) {
                t.nextMs = when;
                nextSeasonType = seasonType;
                t.nextLine = show.format(new Date(when)) + "  "
                        + (matchup.length() > 0 ? matchup : name);
                if (watch.length() > 0) t.watchLine = watch;
            } else if (when <= nowMs) {
                t.lastMs = when;
                SimpleDateFormat day = new SimpleDateFormat(
                        "EEE MMM d", Locale.US);
                t.lastLine = (score.length() > 0 ? score
                        : (matchup.length() > 0 ? matchup : name))
                        + "  \u2022  " + day.format(new Date(when));
            }
        }
        t.state = Duet.seasonState(live, t.nextMs, t.lastMs,
                nextSeasonType, nowMs);
        return t;
    }

    /** "7th in Metropolitan Division" -> "7th in Metropolitan"
     *  so the card sub-line fits (v2.9.1). */
    public static String shortenStanding(String standing) {
        if (standing == null) return "";
        String s = standing.trim();
        if (s.endsWith(" Division"))
            s = s.substring(0, s.length() - " Division".length());
        return s;
    }

    private static String abbr(JSONObject competitor) {
        JSONObject team = competitor.optJSONObject("team");
        return team != null ? team.optString("abbreviation", "?") : "?";
    }
}
