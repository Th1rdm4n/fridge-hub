package com.muse.fridgehub;

import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Presence screensaver pure logic (v2.11.0): style ids, word
 * clock, real-data parsers (adsb.lol flight radar, wheretheiss.at
 * ISS, RainViewer weather radar tiles), constellation math, and
 * Pittsburgh Game Mode (ESPN scoreboard + summary). All parsers
 * desktop-tested against real saved payloads in tests/fixtures
 * (fetched live Dec 22, 2026). No Android imports.
 */
public final class Screensaver {
    private Screensaver() {}

    // ---- styles ----
    public static final String OFF = "off", MINIMAL = "minimal",
            SPLITFLAP = "splitflap", WORD = "word", LAVA = "lava",
            RADAR = "radar", ISS = "iss", WXRADAR = "wxradar",
            STARS = "stars", ROTATE = "rotate", GAME = "game";
    public static final String[][] STYLES = {
        {MINIMAL, "Minimal Clock"},
        {SPLITFLAP, "Split-Flap Departures"},
        {WORD, "Word Clock"},
        {LAVA, "Lava"},
        {RADAR, "Flight Radar (real aircraft)"},
        {ISS, "ISS Tracker (real position)"},
        {WXRADAR, "Weather Radar (real precip)"},
        {STARS, "Constellation (tonight's sky)"},
        {ROTATE, "Rotate all styles (60s each)"},
        {OFF, "Off (dim only)"},
    };
    /** Styles Rotate cycles through (no Off/Rotate/Game). */
    public static final String[] ROTATE_STYLES = {
        MINIMAL, SPLITFLAP, WORD, LAVA, RADAR, ISS, WXRADAR, STARS};
    public static final int[] TIMEOUT_MIN = {1, 2, 5, 10};
    public static final int[] RADAR_MILES = {25, 50, 100};

    public static String cleanStyle(String s) {
        if (s != null)
            for (String[] row : STYLES)
                if (row[0].equals(s)) return s;
        return MINIMAL;
    }
    public static String styleLabel(String s) {
        for (String[] row : STYLES)
            if (row[0].equals(s)) return row[1];
        return "Minimal Clock";
    }
    public static int cleanTimeoutMin(int m) {
        for (int v : TIMEOUT_MIN) if (v == m) return m;
        return 2;
    }
    public static int cleanRadarMiles(int m) {
        for (int v : RADAR_MILES) if (v == m) return m;
        return 100;
    }
    public static String rotateStyleAt(long elapsedMs) {
        long idx = elapsedMs < 0 ? 0 : elapsedMs / 60000L;
        return ROTATE_STYLES[(int) (idx % ROTATE_STYLES.length)];
    }

    /**
     * Style id -> renderer id (v2.11.2). Every picker style
     * except ROTATE (resolved to a concrete style by
     * MainActivity before the view sees it) maps to its own
     * renderer; GAME is the live override. Anything else is
     * "unknown" so the view can surface it instead of silently
     * drawing Minimal -- Matthew's Dec 22 12:52 AM photo:
     * Constellation selected, Minimal shown, because the view
     * compared the BRIGHT_STARS array (not the STARS id) to the
     * style string, which is always false.
     */
    public static String rendererFor(String style) {
        if (style == null) return "unknown";
        if (GAME.equals(style)) return GAME;
        for (String[] row : STYLES)
            if (row[0].equals(style) && !ROTATE.equals(style))
                return style;
        return "unknown";
    }

    // ---- split-flap layout (v2.11.2) ----
    // Fixed columns as {x, width} fractions of view width:
    // time | title | location | status. Gaps between columns,
    // status right-aligned inside its column. Matthew's Dec 22
    // photo: title/location/status drawn at fixed x with no
    // width limit collided and ran off the right edge.
    public static final float[][] FLAP_COLS = {
        {0.045f, 0.185f}, {0.245f, 0.330f},
        {0.590f, 0.255f}, {0.860f, 0.095f}};
    // Font sizes as multiples of u = w/160 (width-based so
    // columns fit in portrait too). Sized so full times
    // (WED 16:30), titles (DRAGONS FUTSAL PRACTICE) and
    // locations (WALMART PITTSBURGH MILLS) fit untruncated
    // (Matthew Dec 23 photo).
    public static final float FLAP_TIME_U = 4.3f,
            FLAP_TITLE_U = 3.5f, FLAP_LOC_U = 2.7f,
            FLAP_STATUS_U = 3.2f;
    public static float flapRowH(float h, int rows) {
        int n = Math.max(1, rows);
        return Math.min(h * 0.12f,
                (h * 0.80f - (n - 1) * h * 0.015f) / n);
    }
    /** Truncate to fit a monospace column (advance ~0.62em,
     *  conservative), ending with an ellipsis. */
    public static String flapFit(String s, float colW,
                                 float textSize) {
        if (s == null) return "";
        int max = (int) (colW / (0.62f * textSize));
        if (max < 1) return "";
        if (s.length() <= max) return s;
        if (max == 1) return "\u2026";
        return s.substring(0, max - 1).trim() + "\u2026";
    }
    public static double milesToNm(double mi) { return mi * 0.868976; }
    public static double nmToMiles(double nm) { return nm * 1.15078; }

    // ---- word clock ----
    public static final String[][] WORD_GRID = {
        {"IT", "IS", "HALF", "TEN"},
        {"QUARTER", "TWENTY"},
        {"FIVE", "MINUTES", "TO"},
        {"PAST", "TWELVE", "ONE"},
        {"TWO", "THREE", "FOUR"},
        {"FIVE", "SIX", "SEVEN"},
        {"EIGHT", "NINE", "TEN"},
        {"ELEVEN", "O'CLOCK"},
    };
    private static final int[][] HOUR_CELL = {
        {3, 1}, // 12 TWELVE
        {3, 2}, // 1 ONE
        {4, 0}, {4, 1}, {4, 2}, // 2 3 4
        {5, 0}, {5, 1}, {5, 2}, // 5 6 7
        {6, 0}, {6, 1}, {6, 2}, // 8 9 10
        {7, 0}, // 11 ELEVEN
    };

    /** Lit cells as "row,col" for the 5-minute-rounded phrasing. */
    public static Set<String> wordClockLit(int hour24, int minute) {
        Set<String> lit = new HashSet<String>();
        lit.add("0,0"); lit.add("0,1"); // IT IS
        int m5 = (int) Math.round(minute / 5.0) * 5;
        int hour = hour24 % 12;
        if (m5 == 60) { m5 = 0; hour = (hour + 1) % 12; }
        boolean to = m5 > 30;
        int shownHour = to ? (hour + 1) % 12 : hour;
        int[] hc = HOUR_CELL[shownHour];
        lit.add(hc[0] + "," + hc[1]);
        switch (m5) {
            case 0: lit.add("7,1"); break; // O'CLOCK
            case 5: case 55:
                lit.add("2,0"); lit.add("2,1"); break; // FIVE MINUTES
            case 10: case 50:
                lit.add("0,3"); lit.add("2,1"); break; // TEN MINUTES
            case 15: case 45:
                lit.add("1,0"); break; // QUARTER
            case 20: case 40:
                lit.add("1,1"); lit.add("2,1"); break; // TWENTY MINUTES
            case 25: case 35:
                lit.add("1,1"); lit.add("2,0"); lit.add("2,1"); break;
            case 30: lit.add("0,2"); break; // HALF
            default: break;
        }
        if (m5 != 0) lit.add(to ? "2,2" : "3,0"); // TO / PAST
        return lit;
    }

    /** "IT IS FIVE MINUTES PAST TWELVE" — for tests/labels. */
    public static String wordClockPhrase(int hour24, int minute) {
        Set<String> lit = wordClockLit(hour24, minute);
        StringBuilder sb = new StringBuilder();
        // Reading order: IT IS, minute words, PAST/TO, hour, O'CLOCK.
        String[][] order = {
            {"0,0"}, {"0,1"}, {"0,2"}, {"1,0"}, {"1,1"}, {"0,3"},
            {"2,0"}, {"2,1"}, {"3,0"}, {"2,2"},
            {"3,1"}, {"3,2"}, {"4,0"}, {"4,1"}, {"4,2"}, {"5,0"},
            {"5,1"}, {"5,2"}, {"6,0"}, {"6,1"}, {"6,2"}, {"7,0"},
            {"7,1"}};
        for (String[] cell : order) {
            if (!lit.contains(cell[0])) continue;
            String[] rc = cell[0].split(",");
            if (sb.length() > 0) sb.append(' ');
            sb.append(WORD_GRID[Integer.parseInt(rc[0])]
                    [Integer.parseInt(rc[1])]);
        }
        return sb.toString();
    }

    // ---- flight radar (adsb.lol) ----
    public static class Aircraft {
        public String flight = "", type = "";
        public double altFt = Double.NaN; // NaN = on ground/unknown
        public boolean ground = false;
        public double gsKt = Double.NaN, track = Double.NaN;
        public double lat = Double.NaN, lon = Double.NaN;
        public double dstNm = Double.NaN, dirDeg = Double.NaN;
        public String label() {
            String f = flight.length() > 0 ? flight : type;
            if (ground) return f + " GND";
            if (!Double.isNaN(altFt))
                return f + " " + String.format(Locale.US, "%,dft",
                        Math.round(altFt));
            return f;
        }
    }

    public static String adsbUrl(double lat, double lon, int miles) {
        return String.format(Locale.US,
                "https://api.adsb.lol/v2/point/%.4f/%.4f/%.0f",
                lat, lon, milesToNm(miles));
    }

    /** ac[] parser. alt_baro may be a number or "ground" string
     *  (verified live Dec 22, 2026) — both handled. Sorted by
     *  distance, nearest first; entries without dst/dir dropped. */
    public static List<Aircraft> parseAdsb(String body) throws Exception {
        List<Aircraft> out = new ArrayList<Aircraft>();
        JSONObject j = new JSONObject(body);
        JSONArray ac = j.optJSONArray("ac");
        if (ac == null) return out;
        for (int i = 0; i < ac.length(); i++) {
            JSONObject a = ac.optJSONObject(i);
            if (a == null) continue;
            Aircraft p = new Aircraft();
            p.flight = a.optString("flight", "").trim();
            if (p.flight.length() == 0)
                p.flight = a.optString("r", "").trim();
            p.type = a.optString("t", "").trim();
            Object alt = a.opt("alt_baro");
            if (alt instanceof Number) p.altFt = ((Number) alt).doubleValue();
            else if ("ground".equals(String.valueOf(alt))) p.ground = true;
            p.gsKt = a.optDouble("gs", Double.NaN);
            p.track = a.optDouble("track", Double.NaN);
            p.lat = a.optDouble("lat", Double.NaN);
            p.lon = a.optDouble("lon", Double.NaN);
            p.dstNm = a.optDouble("dst", Double.NaN);
            p.dirDeg = a.optDouble("dir", Double.NaN);
            if (Double.isNaN(p.dstNm) || Double.isNaN(p.dirDeg)) continue;
            out.add(p);
        }
        Collections.sort(out, new Comparator<Aircraft>() {
            public int compare(Aircraft a, Aircraft b) {
                return Double.compare(a.dstNm, b.dstNm);
            }
        });
        return out;
    }

    /** Radar plot offset in [-1,1] units: x east, y south(down). */
    public static double[] radarXY(double dstNm, double dirDeg,
                                   double rangeNm) {
        double r = rangeNm <= 0 ? 0 : Math.min(1.0, dstNm / rangeNm);
        double rad = Math.toRadians(dirDeg);
        return new double[]{r * Math.sin(rad), -r * Math.cos(rad)};
    }

    // ---- ISS (wheretheiss.at) ----
    public static class Iss {
        public double lat, lon, altKm, velKmh;
        public String visibility = "";
        public long timestampSec = 0;
        public double altMiles() { return altKm * 0.621371; }
        public double velMph() { return velKmh * 0.621371; }
    }
    public static final String ISS_URL =
            "https://api.wheretheiss.at/v1/satellites/25544";

    public static Iss parseIss(String body) throws Exception {
        JSONObject j = new JSONObject(body);
        Iss s = new Iss();
        s.lat = j.getDouble("latitude");
        s.lon = j.getDouble("longitude");
        s.altKm = j.optDouble("altitude", Double.NaN);
        s.velKmh = j.optDouble("velocity", Double.NaN);
        s.visibility = j.optString("visibility", "");
        s.timestampSec = j.optLong("timestamp", 0);
        return s;
    }

    public static double haversineMiles(double lat1, double lon1,
                                        double lat2, double lon2) {
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1))
                * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return 3958.8 * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }
    public static double bearingDeg(double lat1, double lon1,
                                    double lat2, double lon2) {
        double dLon = Math.toRadians(lon2 - lon1);
        double y = Math.sin(dLon) * Math.cos(Math.toRadians(lat2));
        double x = Math.cos(Math.toRadians(lat1))
                * Math.sin(Math.toRadians(lat2))
                - Math.sin(Math.toRadians(lat1))
                * Math.cos(Math.toRadians(lat2)) * Math.cos(dLon);
        return (Math.toDegrees(Math.atan2(y, x)) + 360) % 360;
    }
    public static String compass(double deg) {
        String[] pts = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
        return pts[(int) Math.round(((deg % 360) + 360) % 360 / 45.0) % 8];
    }

    // ---- weather radar (RainViewer) ----
    public static class RainFrame {
        public String host = "", path = "";
        public long timeSec = 0;
    }
    public static final String RAINVIEWER_URL =
            "https://api.rainviewer.com/public/weather-maps.json";

    /** Latest past radar frame; null when none published. */
    public static RainFrame parseRainViewer(String body) throws Exception {
        JSONObject j = new JSONObject(body);
        JSONObject radar = j.optJSONObject("radar");
        if (radar == null) return null;
        JSONArray past = radar.optJSONArray("past");
        if (past == null || past.length() == 0) return null;
        JSONObject last = past.optJSONObject(past.length() - 1);
        if (last == null) return null;
        RainFrame f = new RainFrame();
        f.host = j.optString("host", "https://tilecache.rainviewer.com");
        f.path = last.optString("path", "");
        f.timeSec = last.optLong("time", 0);
        return f.path.length() > 0 ? f : null;
    }

    /** Slippy-map tile coords (fractional) for lat/lon at zoom. */
    public static double[] tileXY(double lat, double lon, int zoom) {
        double n = Math.pow(2, zoom);
        double x = (lon + 180.0) / 360.0 * n;
        double latRad = Math.toRadians(lat);
        double y = (1 - Math.log(Math.tan(latRad)
                + 1 / Math.cos(latRad)) / Math.PI) / 2 * n;
        return new double[]{x, y};
    }

    /**
     * RainViewer free tiles: max zoom 7 (v2.11.2). Verified
     * live Dec 22, 2026 for New Kensington: z7/512 returns
     * real precip PNGs (empty areas fully transparent), while
     * z8/z9/z10 return byte-identical "Zoom Level Not
     * Supported" placeholder PNGs -- Matthew's 12:52 AM photo.
     * The 3x3 z7 composite is viewed cropped (WX_VIEW_SCALE)
     * so the visible span is regional, not multi-state.
     */
    public static final int RAIN_ZOOM = 7;
    public static final float WX_VIEW_SCALE = 2.2f;

    /** RainViewer tile URL: 512px, color scheme 2, smooth+snow. */
    public static String rainTileUrl(RainFrame f, int zoom,
                                     int x, int y) {
        return f.host + f.path + "/512/" + zoom + "/" + x + "/" + y
                + "/2/1_1.png";
    }

    /** Ground width (miles) of the 3-tile-wide composite at
     *  RAIN_ZOOM for a latitude -- for range rings. */
    public static double wxCompositeMiles(double lat) {
        double degPerTile = 360.0 / Math.pow(2, RAIN_ZOOM);
        return 3 * degPerTile * 69.17
                * Math.cos(Math.toRadians(lat));
    }

    // ---- constellation ----
    public static class Star {
        public String name; public double raH, decDeg, mag;
        Star(String n, double ra, double dec, double m) {
            name = n; raH = ra; decDeg = dec; mag = m;
        }
    }
    // Bright stars, J2000 RA hours / Dec degrees (approx, honest
    // chart approximation — good to a degree or so on screen).
    public static final Star[] BRIGHT_STARS = {
        new Star("Polaris", 2.530, 89.26, 2.0),
        new Star("Sirius", 6.752, -16.72, -1.5),
        new Star("Canopus", 6.399, -52.70, -0.7),
        new Star("Arcturus", 14.261, 19.18, 0.0),
        new Star("Vega", 18.616, 38.78, 0.0),
        new Star("Capella", 5.278, 45.99, 0.1),
        new Star("Rigel", 5.242, -8.20, 0.1),
        new Star("Procyon", 7.655, 5.22, 0.4),
        new Star("Betelgeuse", 5.919, 7.41, 0.4),
        new Star("Altair", 19.846, 8.87, 0.8),
        new Star("Aldebaran", 4.599, 16.51, 0.9),
        new Star("Antares", 16.490, -26.43, 1.0),
        new Star("Spica", 13.420, -11.16, 1.0),
        new Star("Pollux", 7.755, 28.03, 1.1),
        new Star("Deneb", 20.690, 45.28, 1.3),
        new Star("Regulus", 10.139, 11.97, 1.4),
        new Star("Castor", 7.577, 31.89, 1.6),
        new Star("Bellatrix", 5.418, 6.35, 1.6),
        new Star("Alnilam", 5.604, -1.20, 1.7),
        new Star("Alnitak", 5.679, -1.94, 1.9),
        new Star("Mintaka", 5.533, -0.30, 2.2),
        new Star("Saiph", 5.796, -9.67, 2.1),
        new Star("Dubhe", 11.062, 61.75, 1.8),
        new Star("Merak", 11.031, 56.38, 2.4),
        new Star("Phecda", 11.897, 53.69, 2.4),
        new Star("Megrez", 12.257, 57.03, 3.3),
        new Star("Alioth", 12.901, 55.96, 1.8),
        new Star("Mizar", 13.399, 54.93, 2.3),
        new Star("Alkaid", 13.792, 49.31, 1.9),
        new Star("Kochab", 14.845, 74.16, 2.1),
        new Star("Denebola", 11.817, 14.57, 2.1),
        new Star("Alpheratz", 0.139, 29.09, 2.1),
        new Star("Mirach", 1.162, 35.62, 2.1),
        new Star("Almach", 2.065, 42.33, 2.3),
        new Star("Schedar", 0.675, 56.54, 2.2),
        new Star("Caph", 0.153, 59.15, 2.3),
        new Star("Fomalhaut", 22.961, -29.62, 1.2),
        new Star("Markab", 23.079, 15.21, 2.5),
        new Star("Scheat", 23.063, 28.08, 2.4),
        new Star("Algenib", 0.220, 15.18, 2.8),
    };
    public static final String[][] STAR_LINES = {
        // Orion
        {"Betelgeuse", "Bellatrix"}, {"Bellatrix", "Mintaka"},
        {"Betelgeuse", "Alnitak"}, {"Mintaka", "Alnilam"},
        {"Alnilam", "Alnitak"}, {"Mintaka", "Rigel"},
        {"Alnitak", "Saiph"},
        // Big Dipper
        {"Dubhe", "Merak"}, {"Merak", "Phecda"}, {"Phecda", "Megrez"},
        {"Megrez", "Dubhe"}, {"Megrez", "Alioth"},
        {"Alioth", "Mizar"}, {"Mizar", "Alkaid"},
        // Summer triangle
        {"Vega", "Deneb"}, {"Deneb", "Altair"}, {"Altair", "Vega"},
        // Cassiopeia-ish / Andromeda / Pegasus square
        {"Caph", "Schedar"}, {"Alpheratz", "Mirach"},
        {"Mirach", "Almach"}, {"Alpheratz", "Algenib"},
        {"Algenib", "Markab"}, {"Markab", "Scheat"},
        {"Scheat", "Alpheratz"},
        // Gemini
        {"Castor", "Pollux"},
    };

    /** GMST in hours for an epoch instant. */
    public static double gmstHours(long epochMs) {
        double jd = epochMs / 86400000.0 + 2440587.5;
        double t = (jd - 2451545.0) / 36525.0;
        double gmst = 280.46061837 + 360.98564736629 * (jd - 2451545.0)
                + 0.000387933 * t * t;
        gmst = ((gmst % 360) + 360) % 360;
        return gmst / 15.0;
    }

    /** RA/Dec -> {altDeg, azDeg-from-north} for observer/time. */
    public static double[] altAz(double raH, double decDeg,
                                 double lat, double lon, long epochMs) {
        double lst = gmstHours(epochMs) + lon / 15.0;
        double ha = Math.toRadians((lst - raH) * 15.0);
        double dec = Math.toRadians(decDeg);
        double phi = Math.toRadians(lat);
        double sinAlt = Math.sin(dec) * Math.sin(phi)
                + Math.cos(dec) * Math.cos(phi) * Math.cos(ha);
        double alt = Math.asin(Math.max(-1, Math.min(1, sinAlt)));
        double cosAz = (Math.sin(dec) - Math.sin(alt) * Math.sin(phi))
                / (Math.cos(alt) * Math.cos(phi) + 1e-12);
        double az = Math.acos(Math.max(-1, Math.min(1, cosAz)));
        if (Math.sin(ha) > 0) az = 2 * Math.PI - az;
        return new double[]{Math.toDegrees(alt), Math.toDegrees(az)};
    }

    // ---- Game Mode (Pittsburgh teams, ESPN) ----
    public static final String[][] GAME_TEAMS = {
        {"steelers", "STEELERS", "NFL",
         "https://site.api.espn.com/apis/site/v2/sports/football/nfl/scoreboard",
         "https://site.api.espn.com/apis/site/v2/sports/football/nfl/summary?event="},
        {"penguins", "PENGUINS", "NHL",
         "https://site.api.espn.com/apis/site/v2/sports/hockey/nhl/scoreboard",
         "https://site.api.espn.com/apis/site/v2/sports/hockey/nhl/summary?event="},
        {"pirates", "PIRATES", "MLB",
         "https://site.api.espn.com/apis/site/v2/sports/baseball/mlb/scoreboard",
         "https://site.api.espn.com/apis/site/v2/sports/baseball/mlb/summary?event="},
    };

    public static class LiveGame {
        public String teamKey = "", teamName = "", league = "";
        public String eventId = "", state = "";
        public String away = "?", home = "?";
        public String awayScore = "", homeScore = "";
        public String detail = "", clock = "";
        public int period = 0;
        public boolean pitHome = false;
        public String situation = "";   // down/dist, shots, count…
        public double pitWinPct = -1;   // 0..100, -1 unknown
        public List<String> plays = new ArrayList<String>();
        public String periodLabel() {
            if ("MLB".equals(league)) return detail;
            if (period <= 0) return detail;
            if ("NHL".equals(league))
                return period <= 3 ? ordinal(period) : "OT";
            return period <= 4 ? "Q" + period
                    : (period == 5 ? "OT" : "OT" + (period - 4));
        }
        public String pitScore() { return pitHome ? homeScore : awayScore; }
        public String oppAbbr() { return pitHome ? away : home; }
        public String oppScore() { return pitHome ? awayScore : homeScore; }
    }
    static String ordinal(int n) {
        return n == 1 ? "1ST" : n == 2 ? "2ND" : n == 3 ? "3RD"
                : n + "TH";
    }

    /** Find a LIVE Pittsburgh game in an ESPN scoreboard body.
     *  Null when PIT isn't playing (pre/post/no game). */
    public static LiveGame parsePitLive(int teamIdx, String body)
            throws Exception {
        JSONObject j = new JSONObject(body);
        JSONArray evs = j.optJSONArray("events");
        if (evs == null) return null;
        for (int i = 0; i < evs.length(); i++) {
            JSONObject ev = evs.optJSONObject(i);
            if (ev == null) continue;
            JSONArray comps = ev.optJSONArray("competitions");
            if (comps == null || comps.length() == 0) continue;
            JSONObject comp = comps.optJSONObject(0);
            if (comp == null) continue;
            JSONArray competitors = comp.optJSONArray("competitors");
            if (competitors == null || competitors.length() != 2) continue;
            boolean hasPit = false;
            for (int k = 0; k < 2; k++) {
                JSONObject team = competitors.optJSONObject(k) == null
                        ? null : competitors.optJSONObject(k)
                                .optJSONObject("team");
                if (team != null && "PIT".equalsIgnoreCase(
                        team.optString("abbreviation", ""))) hasPit = true;
            }
            if (!hasPit) continue;
            JSONObject status = comp.optJSONObject("status");
            String state = "";
            if (status != null) {
                JSONObject type = status.optJSONObject("type");
                if (type != null) state = type.optString("state", "");
            }
            if (!"in".equals(state)) return null; // PIT not live
            LiveGame g = new LiveGame();
            g.teamKey = GAME_TEAMS[teamIdx][0];
            g.teamName = GAME_TEAMS[teamIdx][1];
            g.league = GAME_TEAMS[teamIdx][2];
            g.eventId = ev.optString("id", "");
            g.state = state;
            if (status != null) {
                g.period = status.optInt("period", 0);
                g.clock = status.optString("displayClock", "");
                JSONObject type = status.optJSONObject("type");
                if (type != null)
                    g.detail = type.optString("shortDetail",
                            type.optString("detail", ""));
            }
            for (int k = 0; k < 2; k++) {
                JSONObject c = competitors.optJSONObject(k);
                if (c == null) continue;
                JSONObject team = c.optJSONObject("team");
                String abbr = team != null
                        ? team.optString("abbreviation", "?") : "?";
                String score = Sports.scoreText(c);
                boolean home = "home".equals(c.optString("homeAway", ""))
                        || (c.optString("homeAway", "").length() == 0
                            && k == 0);
                if (home) { g.home = abbr; g.homeScore = score; }
                else { g.away = abbr; g.awayScore = score; }
                if ("PIT".equalsIgnoreCase(abbr)) g.pitHome = home;
            }
            g.situation = situationLine(g.league, comp, competitors);
            return g;
        }
        return null;
    }

    /** Down/distance (NFL), shots (NHL), count/bases (MLB) when
     *  ESPN provides them; "" otherwise — never invented. */
    static String situationLine(String league, JSONObject comp,
                                JSONArray competitors) {
        JSONObject sit = comp.optJSONObject("situation");
        StringBuilder sb = new StringBuilder();
        if (sit != null) {
            String dd = sit.optString("downDistanceText",
                    sit.optString("shortDownDistanceText", ""));
            if (dd.length() > 0) sb.append(dd);
            String poss = sit.optString("possessionText", "");
            if (poss.length() > 0)
                sb.append(sb.length() > 0 ? " · " : "").append(poss);
            if (sit.has("balls") && sit.has("strikes")) {
                if (sb.length() > 0) sb.append(" · ");
                sb.append(sit.optInt("balls")).append('-')
                        .append(sit.optInt("strikes")).append(" count");
                if (sit.has("outs"))
                    sb.append(" · ").append(sit.optInt("outs"))
                            .append(sit.optInt("outs") == 1
                                    ? " out" : " outs");
                String bases = "";
                if (sit.optBoolean("onFirst")) bases += "1";
                if (sit.optBoolean("onSecond")) bases += "2";
                if (sit.optBoolean("onThird")) bases += "3";
                if (bases.length() > 0)
                    sb.append(" · runners on ").append(bases);
            }
        }
        if ("NHL".equals(league) && competitors != null) {
            // Shots = opponent saves + own goals (both in stats).
            double[] saves = {-1, -1}, goals = {-1, -1};
            String[] abbr = {"?", "?"};
            for (int k = 0; k < 2 && k < competitors.length(); k++) {
                JSONObject c = competitors.optJSONObject(k);
                if (c == null) continue;
                JSONObject team = c.optJSONObject("team");
                if (team != null) abbr[k] = team.optString("abbreviation", "?");
                JSONArray stats = c.optJSONArray("statistics");
                if (stats == null) continue;
                for (int s = 0; s < stats.length(); s++) {
                    JSONObject st = stats.optJSONObject(s);
                    if (st == null) continue;
                    String name = st.optString("name", "");
                    double v = parseNum(st.optString("displayValue", ""));
                    if ("saves".equals(name)) saves[k] = v;
                    if ("goals".equals(name)) goals[k] = v;
                }
            }
            if (saves[0] >= 0 && saves[1] >= 0
                    && goals[0] >= 0 && goals[1] >= 0) {
                if (sb.length() > 0) sb.append(" · ");
                sb.append("Shots: ").append(abbr[0]).append(' ')
                        .append((int) (saves[1] + goals[0]))
                        .append(" — ").append(abbr[1]).append(' ')
                        .append((int) (saves[0] + goals[1]));
            }
        }
        return sb.toString();
    }
    static double parseNum(String s) {
        try { return Double.parseDouble(s.trim()); }
        catch (Exception e) { return -1; }
    }

    /** Fill plays + win probability from an ESPN summary body.
     *  Plays: summary.plays (NHL/MLB) or drives.previous plays
     *  (NFL), last 3, newest first. Win%: winprobability last
     *  homeWinPercentage converted to Pittsburgh's share. */
    public static void applySummary(LiveGame g, String body)
            throws Exception {
        JSONObject j = new JSONObject(body);
        List<String> plays = new ArrayList<String>();
        JSONArray arr = j.optJSONArray("plays");
        if (arr != null) {
            for (int i = 0; i < arr.length(); i++) {
                JSONObject p = arr.optJSONObject(i);
                if (p == null) continue;
                String text = p.optString("text", "").trim();
                if (text.length() == 0) continue;
                JSONObject clock = p.optJSONObject("clock");
                String ck = clock != null
                        ? clock.optString("displayValue", "") : "";
                plays.add(ck.length() > 0 ? ck + "  " + text : text);
            }
        }
        if (plays.isEmpty()) {
            JSONObject drives = j.optJSONObject("drives");
            JSONArray prev = drives != null
                    ? drives.optJSONArray("previous") : null;
            if (prev != null) {
                for (int d = 0; d < prev.length(); d++) {
                    JSONObject drive = prev.optJSONObject(d);
                    JSONArray dp = drive != null
                            ? drive.optJSONArray("plays") : null;
                    if (dp == null) continue;
                    for (int i = 0; i < dp.length(); i++) {
                        JSONObject p = dp.optJSONObject(i);
                        if (p == null) continue;
                        String text = p.optString("text", "").trim();
                        if (text.length() == 0
                                || "END GAME".equals(text)) continue;
                        JSONObject clock = p.optJSONObject("clock");
                        String ck = clock != null
                                ? clock.optString("displayValue", "") : "";
                        plays.add(ck.length() > 0
                                ? ck + "  " + text : text);
                    }
                }
            }
        }
        if (plays.isEmpty()) {
            JSONArray scoring = j.optJSONArray("scoringPlays");
            if (scoring != null) {
                for (int i = 0; i < scoring.length(); i++) {
                    JSONObject p = scoring.optJSONObject(i);
                    if (p == null) continue;
                    String text = p.optString("text", "").trim();
                    if (text.length() > 0) plays.add(text);
                }
            }
        }
        List<String> last3 = new ArrayList<String>();
        for (int i = plays.size() - 1; i >= 0 && last3.size() < 3; i--)
            last3.add(plays.get(i));
        g.plays = last3;
        JSONArray wp = j.optJSONArray("winprobability");
        if (wp != null && wp.length() > 0) {
            JSONObject last = wp.optJSONObject(wp.length() - 1);
            if (last != null && last.has("homeWinPercentage")) {
                double home = last.optDouble("homeWinPercentage", -1);
                if (home >= 0 && home <= 1)
                    g.pitWinPct = (g.pitHome ? home : 1 - home) * 100;
            }
        }
    }
}
