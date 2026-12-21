package com.muse.fridgehub;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Drive-time / LEAVE BY helpers (v2.2.0; geocode hardening v2.4.2/v2.4.3).
 *
 * Geocoding: OpenStreetMap Nominatim search (free, no key; usage policy
 * wants a valid identifying User-Agent, max ~1 req/sec, and caching —
 * callers cache every result in prefs and only query on an explicit tap).
 * Routing: OSRM public demo router (router.project-osrm.org), driving
 * profile, duration + distance only (overview=false, no directions).
 * Both are approximate and carry NO live traffic.
 *
 * v2.4.2: a bare "Huston Middle School" resolved to a same-name school
 * 1,377 mi away (limit=1, bounded=0 bias ignored) and the wrong route
 * stuck in the 30-day cache. Fixes: enrich bare locations with the home
 * locality, bounded=1 viewbox around home first, limit=5 and pick the
 * candidate nearest home, sanity gate (>120 mi straight / >150 mi
 * routed = suspect, never cached, never shown as fact), cache version
 * bump so pre-fix cached routes/geocodes invalidate on upgrade.
 *
 * v2.4.3: a full Google-style address ("Pediatric Dentistry of
 * Pittsburgh, 1600 Pacific Ave Ste 1&2, Natrona Heights, PA 15065,
 * USA") found NOTHING -- the business prefix + suite breaks Nominatim.
 * Query variants now simplify progressively: raw (country stripped),
 * suite/unit stripped, street-address-only, business + city/state,
 * then the v2.4.2 enrichment form; all bounded attempts first, then
 * unbounded; deduped, nearest candidate, sanity gate unchanged.
 *
 * Parsers use targeted extraction (no org.json) so they are
 * desktop-testable, same pattern as Ambient.java. The home address is
 * never logged here; callers must not log request URLs (they contain it).
 */
public final class DriveTime {

    /** Bump when cached geocode/route semantics change; old-version
     *  prefs keys are orphaned (and removable via Clear cache). */
    public static final int CACHE_VERSION = 2;

    /** Straight-line miles beyond this = almost certainly wrong match. */
    public static final double MAX_STRAIGHT_MILES = 120.0;
    /** Routed miles beyond this = suspect even if straight-line passed. */
    public static final double MAX_ROUTE_MILES = 150.0;

    /** One Nominatim candidate. */
    public static final class Place {
        public double lat, lon;
        public String displayName = "";
        public Place(double lat, double lon, String displayName) {
            this.lat = lat; this.lon = lon;
            this.displayName = displayName == null ? "" : displayName;
        }
    }

    /** Cache-key normalization: lowercase, punctuation dropped,
     *  whitespace collapsed. "Huston Middle School," and
     *  " huston  middle school " map to the same key. */
    public static String normalizeKey(String s) {
        if (s == null) return "";
        String t = s.toLowerCase(Locale.US).replaceAll("[^a-z0-9]+", " ").trim();
        return t.replaceAll("\\s+", " ");
    }

    /** Short stable hash for prefs cache keys, so raw addresses are not
     *  stored twice (once as the setting, once as a cache key). */
    public static String keyHash(String normalized) {
        long h = 1125899906842597L;
        for (int i = 0; i < normalized.length(); i++)
            h = 31 * h + normalized.charAt(i);
        return Long.toHexString(h);
    }

    /** Versioned prefs key for a cached geocode / route. */
    public static String geoPrefKey(String normKey) {
        return "geo" + CACHE_VERSION + "_" + keyHash(normKey);
    }
    public static String routePrefKey(String homeKey, String destKey) {
        return "route" + CACHE_VERSION + "_"
                + keyHash(homeKey + ">" + destKey);
    }
    /** Any drive-cache prefs key, any version (for Clear cache). */
    public static boolean isDriveCacheKey(String key) {
        return key != null && (key.startsWith("geo_") || key.startsWith("route_")
                || key.startsWith("geo" + CACHE_VERSION + "_")
                || key.startsWith("route" + CACHE_VERSION + "_"));
    }

    // ---- query enrichment ----

    private static final Pattern ZIP =
            Pattern.compile("\\b\\d{5}(-\\d{4})?\\b");
    private static final Pattern STATE_ABBR = Pattern.compile(
            "(?i)(?:,|\\s)(AL|AK|AZ|AR|CA|CO|CT|DE|FL|GA|HI|ID|IL|IN|IA|KS|KY|LA|"
            + "ME|MD|MA|MI|MN|MS|MO|MT|NE|NV|NH|NJ|NM|NY|NC|ND|OH|OK|OR|PA|RI|"
            + "SC|SD|TN|TX|UT|VT|VA|WA|WV|WI|WY|DC)(?:\\s|\\.|$)");
    private static final String[] STATE_NAMES = {
        "alabama","alaska","arizona","arkansas","california","colorado",
        "connecticut","delaware","florida","georgia","hawaii","idaho",
        "illinois","indiana","iowa","kansas","kentucky","louisiana","maine",
        "maryland","massachusetts","michigan","minnesota","mississippi",
        "missouri","montana","nebraska","nevada","new hampshire","new jersey",
        "new mexico","new york","north carolina","north dakota","ohio",
        "oklahoma","oregon","pennsylvania","rhode island","south carolina",
        "south dakota","tennessee","texas","utah","vermont","virginia",
        "washington","west virginia","wisconsin","wyoming"};

    /** True when the location already pins a locality: ZIP, state
     *  abbreviation/name, or 2+ commas (place, city, state-ish). A lone
     *  comma ("All American FH, Court 1") does NOT count. */
    public static boolean hasLocality(String location) {
        if (location == null) return false;
        String s = location.trim();
        if (s.length() == 0) return false;
        if (ZIP.matcher(s).find()) return true;
        if (STATE_ABBR.matcher(s).find()) return true;
        String low = " " + s.toLowerCase(Locale.US) + " ";
        for (String st : STATE_NAMES)
            if (low.contains(" " + st + " ") || low.contains(" " + st + ","))
                return true;
        int commas = 0;
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) == ',') commas++;
        return commas >= 2;
    }

    /** "City, ST" derived from the home address setting
     *  ("123 Main St, New Kensington, PA 15068" -> "New Kensington, PA").
     *  Falls back to the app's home town when unparseable. */
    public static String localityFromHome(String homeAddress) {
        if (homeAddress != null) {
            String[] parts = homeAddress.split(",");
            for (int i = 1; i < parts.length; i++) {
                String seg = parts[i].trim();
                Matcher m = STATE_ABBR.matcher(", " + seg + " ");
                if (m.find()) {
                    String city = parts[i - 1].trim();
                    // city segment must not be the street segment
                    if (i >= 2 && city.length() > 0
                            && !city.matches(".*\\d.*"))
                        return city + ", " + m.group(1).toUpperCase(Locale.US);
                    if (i == 1 && city.length() > 0
                            && !city.matches("^\\d+\\s.*"))
                        return city + ", " + m.group(1).toUpperCase(Locale.US);
                }
            }
        }
        return "New Kensington, PA";
    }

    /** Bare place names get the home locality appended so Nominatim
     *  resolves the local one; already-localized locations pass through. */
    public static String enrichQuery(String location, String homeAddress) {
        String loc = location == null ? "" : location.trim();
        if (loc.length() == 0 || hasLocality(loc)) return loc;
        return loc + ", " + localityFromHome(homeAddress);
    }

    // ---- progressive simplification (v2.4.3) ----

    /** Drop a trailing country segment: ", USA" / ", United States" /
     *  ", U.S.A." Google Calendar locations carry it; Nominatim does
     *  better without. */
    public static String stripCountry(String location) {
        if (location == null) return "";
        String s = location.trim();
        return s.replaceAll("(?i),\\s*(u\\.?s\\.?a\\.?|united states"
                + "( of america)?)\\.?\\s*$", "").trim();
    }

    private static final Pattern UNIT_SEGMENT = Pattern.compile(
            "(?i)^(ste|suite|unit|apt|apartment|fl|floor|bldg|building|rm"
            + "|room|dept|department|lot|trlr|trailer|court)\\.?\\b.*$"
            + "|^#.*$");
    private static final Pattern UNIT_INLINE = Pattern.compile(
            "(?i)\\s+(ste|suite|unit|apt|apartment|fl|floor|bldg|building"
            + "|rm|room|dept|#)\\.?\\s*\\S.*$");
    private static final Pattern COURT_TAIL = Pattern.compile(
            "(?i)\\s*[\\u2014\\u2013-]\\s*court\\s*\\S*\\s*$");
    private static final Pattern HOUSE_NUMBER =
            Pattern.compile("^\\d+[a-zA-Z]?\\s+\\S.*$");

    private static List<String> segments(String s) {
        List<String> out = new ArrayList<String>();
        for (String part : s.split(",")) {
            String t = part.trim();
            if (t.length() > 0) out.add(t);
        }
        return out;
    }
    private static String joinSegs(List<String> segs, int from) {
        StringBuilder sb = new StringBuilder();
        for (int i = from; i < segs.size(); i++) {
            if (sb.length() > 0) sb.append(", ");
            sb.append(segs.get(i));
        }
        return sb.toString();
    }

    /** Remove suite/unit/floor/court noise, segment-wise and inline:
     *  "1600 Pacific Ave Ste 1&2" -> "1600 Pacific Ave";
     *  "..., Suite 200, ..." drops the segment;
     *  "... PA 15146 \u2014 Court 2" drops the court tail. */
    public static String stripSuite(String location) {
        String base = stripCountry(location);
        List<String> keep = new ArrayList<String>();
        for (String seg : segments(base)) {
            if (UNIT_SEGMENT.matcher(seg).matches()) continue;
            String t = COURT_TAIL.matcher(seg).replaceAll("").trim();
            t = UNIT_INLINE.matcher(t).replaceAll("").trim();
            t = t.replaceAll("[,\\s]+$", "");
            if (t.length() > 0) keep.add(t);
        }
        return joinSegs(keep, 0);
    }

    /** Street address only: from the first house-number segment onward,
     *  suite stripped. "Pediatric Dentistry of Pittsburgh, 1600 Pacific
     *  Ave Ste 1&2, Natrona Heights, PA 15065" ->
     *  "1600 Pacific Ave, Natrona Heights, PA 15065". "" when the
     *  location has no house-number segment. */
    public static String streetAddressOnly(String location) {
        List<String> segs = segments(stripSuite(location));
        for (int i = 0; i < segs.size(); i++)
            if (HOUSE_NUMBER.matcher(segs.get(i)).matches())
                return joinSegs(segs, i);
        return "";
    }

    /** Business name + city/state, street dropped:
     *  "Pediatric Dentistry of Pittsburgh, Natrona Heights, PA".
     *  Only when a business prefix precedes a street segment (a bare
     *  place name is already covered by enrichment). "" otherwise. */
    public static String businessPlusCity(String location,
                                          String homeAddress) {
        List<String> segs = segments(stripSuite(location));
        if (segs.size() < 2) return "";
        if (HOUSE_NUMBER.matcher(segs.get(0)).matches()) return "";
        int streetIdx = -1, stateIdx = -1;
        String state = "";
        for (int i = 1; i < segs.size(); i++) {
            if (streetIdx < 0
                    && HOUSE_NUMBER.matcher(segs.get(i)).matches())
                streetIdx = i;
            Matcher m = STATE_ABBR.matcher(", " + segs.get(i) + " ");
            if (m.find()) {
                stateIdx = i;
                state = m.group(1).toUpperCase(Locale.US);
            } else {
                String low = segs.get(i).toLowerCase(Locale.US)
                        .replaceAll("\\s+\\d{5}(-\\d{4})?$", "").trim();
                for (String st : STATE_NAMES)
                    if (low.equals(st)) { stateIdx = i; state = segs.get(i); }
            }
        }
        if (streetIdx < 0) return "";
        if (stateIdx > streetIdx + 1) {
            String city = segs.get(stateIdx - 1);
            if (!HOUSE_NUMBER.matcher(city).matches())
                return segs.get(0) + ", " + city + ", " + state;
        }
        if (stateIdx == streetIdx + 1)
            return segs.get(0) + ", " + state;
        return segs.get(0) + ", " + localityFromHome(homeAddress);
    }

    /** Query strings in progressive-simplification order (deduped):
     *  raw (country stripped) -> suite-stripped -> street-only ->
     *  business+city/state -> locality-enriched (v2.4.2 form). */
    public static List<String> simplifiedQueries(String location,
                                                 String homeAddress) {
        String raw = stripCountry(location);
        List<String> out = new ArrayList<String>();
        addQuery(out, raw);
        addQuery(out, stripSuite(raw));
        addQuery(out, streetAddressOnly(raw));
        addQuery(out, businessPlusCity(raw, homeAddress));
        addQuery(out, enrichQuery(raw, homeAddress));
        return out;
    }
    private static void addQuery(List<String> out, String q) {
        if (q == null || q.trim().length() == 0) return;
        String t = q.trim();
        for (String e : out) if (e.equalsIgnoreCase(t)) return;
        out.add(t);
    }

    /** Geocode attempts: every simplified query bounded to the home
     *  viewbox first (in simplification order), then every query
     *  unbounded as the last resort. Deduped; unbounded results still
     *  have to pass the sanity gate before they are used or cached. */
    public static List<String[]> queryVariants(String location,
                                               String homeAddress) {
        List<String> queries = simplifiedQueries(location, homeAddress);
        List<String[]> out = new ArrayList<String[]>();
        for (String q : queries) addVariant(out, q, true);
        for (String q : queries) addVariant(out, q, false);
        return out;
    }
    private static void addVariant(List<String[]> out, String q,
                                   boolean bounded) {
        if (q.length() == 0) return;
        for (String[] v : out)
            if (v[0].equals(q) && v[1].equals(bounded ? "1" : "0")) return;
        out.add(new String[]{q, bounded ? "1" : "0"});
    }

    /** Candidate nearest the reference point, or null when empty. */
    public static Place nearestPlace(List<Place> places,
                                     double refLat, double refLon) {
        Place best = null;
        double bestMi = Double.MAX_VALUE;
        if (places != null) for (Place p : places) {
            double mi = haversineMiles(refLat, refLon, p.lat, p.lon);
            if (mi < bestMi) { bestMi = mi; best = p; }
        }
        return best;
    }

    /** Sanity gate: true when a match is too far to trust as-is. */
    public static boolean isSuspect(double straightMiles, double routeMiles) {
        if (!Double.isNaN(straightMiles) && straightMiles > MAX_STRAIGHT_MILES)
            return true;
        return !Double.isNaN(routeMiles) && routeMiles > MAX_ROUTE_MILES;
    }

    /** Short matched-place label for the dialog so a wrong match is
     *  visible: name + next segment + state segment when present.
     *  "Huston Middle School, 890..., Lower Burrell, Westmoreland
     *  County, Pennsylvania, 15068, United States" ->
     *  "Huston Middle School, Lower Burrell, Pennsylvania" (street-ish
     *  numeric segments skipped). */
    public static String shortDisplayName(String displayName) {
        if (displayName == null) return "";
        String[] raw = displayName.split(",");
        List<String> parts = new ArrayList<String>();
        for (String p : raw) {
            String t = p.trim();
            if (t.length() == 0) continue;
            if (t.equalsIgnoreCase("United States")) continue;
            if (ZIP.matcher(t).matches()) continue;
            parts.add(t);
        }
        if (parts.isEmpty()) return displayName.trim();
        List<String> keep = new ArrayList<String>();
        keep.add(parts.get(0));
        for (int i = 1; i < parts.size() && keep.size() < 2; i++) {
            String p = parts.get(i);
            if (p.matches("^\\d+.*")) continue; // street number segment
            if (p.toLowerCase(Locale.US).endsWith(" county")) continue;
            keep.add(p);
        }
        String last = parts.get(parts.size() - 1);
        if (!keep.contains(last)) keep.add(last);
        StringBuilder sb = new StringBuilder();
        for (String k : keep) {
            if (sb.length() > 0) sb.append(", ");
            sb.append(k);
        }
        String s = sb.toString();
        return s.length() > 80 ? s.substring(0, 77) + "…" : s;
    }

    // ---- leave-by math / formatting ----

    /** Leave-by instant: event start minus drive minus arrive-early buffer. */
    public static long leaveByMs(long startMs, int driveMinutes, int bufferMinutes) {
        return startMs - (long) (driveMinutes + bufferMinutes) * 60000L;
    }

    /** OSRM duration seconds -> whole drive minutes, rounded up, min 1. */
    public static int driveMinutes(double durationSeconds) {
        if (Double.isNaN(durationSeconds) || durationSeconds <= 0) return 1;
        return Math.max(1, (int) Math.ceil(durationSeconds / 60.0));
    }

    public static double metersToMiles(double meters) {
        return meters / 1609.344;
    }

    /** Great-circle miles between two lat/lon points. */
    public static double haversineMiles(double lat1, double lon1,
                                        double lat2, double lon2) {
        double r = 3958.8;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return 2 * r * Math.asin(Math.min(1, Math.sqrt(a)));
    }

    /** Rough fallback when routing fails but both points geocoded:
     *  road distance ~1.3x straight-line at ~30 mph average. Labeled
     *  as a straight-line estimate wherever it is shown. */
    public static int straightLineMinutes(double straightMiles) {
        if (Double.isNaN(straightMiles) || straightMiles <= 0) return 1;
        return Math.max(1, (int) Math.ceil(straightMiles * 1.3 / 30.0 * 60.0));
    }

    public static String fmtMinutes(int mins) {
        if (mins < 60) return mins + " min";
        int h = mins / 60, m = mins % 60;
        return m == 0 ? h + " hr" : h + " hr " + m + " min";
    }

    public static String fmtMiles(double miles) {
        if (Double.isNaN(miles)) return "";
        if (miles < 10) return String.format(Locale.US, "%.1f mi", miles);
        return String.format(Locale.US, "%,d mi", Math.round(miles));
    }

    // ---- request URLs (never log: geocode URL contains the address) ----

    /** Nominatim search, limit=5 candidates. With a center, viewbox is
     *  ±0.75° around it; bounded=1 hard-limits to that box (first
     *  attempts), bounded=0 is only a bias (last resort). */
    public static String nominatimUrl(String query, double centerLat,
                                      double centerLon, boolean bounded)
            throws Exception {
        StringBuilder u = new StringBuilder(
                "https://nominatim.openstreetmap.org/search?format=jsonv2&limit=5&q=");
        u.append(java.net.URLEncoder.encode(query.trim(), "UTF-8"));
        if (!Double.isNaN(centerLat) && !Double.isNaN(centerLon)) {
            double d = 0.75;
            u.append(String.format(Locale.US,
                    "&viewbox=%.4f,%.4f,%.4f,%.4f&bounded=%d",
                    centerLon - d, centerLat + d,
                    centerLon + d, centerLat - d, bounded ? 1 : 0));
        }
        return u.toString();
    }

    /** OSRM driving route. NOTE: OSRM wants lon,lat order. */
    public static String osrmUrl(double fromLat, double fromLon,
                                 double toLat, double toLon) {
        return String.format(Locale.US,
                "https://router.project-osrm.org/route/v1/driving/"
                        + "%.6f,%.6f;%.6f,%.6f?overview=false&steps=false",
                fromLon, fromLat, toLon, toLat);
    }

    // ---- response parsers ----

    private static final Pattern CANDIDATE = Pattern.compile(
            "\"lat\"\\s*:\\s*\"?(-?\\d+(?:\\.\\d+)?)\"?"
            + ".*?\"lon\"\\s*:\\s*\"?(-?\\d+(?:\\.\\d+)?)\"?"
            + "(?:.*?\"display_name\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\")?",
            Pattern.DOTALL);
    private static final Pattern DURATION =
            Pattern.compile("\"duration\"\\s*:\\s*(\\d+(?:\\.\\d+)?)");
    private static final Pattern DISTANCE =
            Pattern.compile("\"distance\"\\s*:\\s*(\\d+(?:\\.\\d+)?)");

    /** All Nominatim candidates as Places (lat/lon arrive as quoted
     *  strings in jsonv2; bare numbers handled). Empty when no match. */
    public static List<Place> parseNominatimCandidates(String body) {
        List<Place> out = new ArrayList<Place>();
        if (body == null) return out;
        String t = body.trim();
        if (!t.startsWith("[") || t.equals("[]")) return out;
        Matcher m = CANDIDATE.matcher(t);
        while (m.find()) {
            try {
                double lat = Double.parseDouble(m.group(1));
                double lon = Double.parseDouble(m.group(2));
                if (lat < -90 || lat > 90 || lon < -180 || lon > 180) continue;
                out.add(new Place(lat, lon, unescapeJson(m.group(3))));
            } catch (NumberFormatException ignored) { /* skip candidate */ }
        }
        return out;
    }

    private static String unescapeJson(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                char n = s.charAt(++i);
                switch (n) {
                    case 'n': sb.append('\n'); break;
                    case 't': sb.append('\t'); break;
                    case 'r': sb.append('\r'); break;
                    case 'u':
                        if (i + 4 < s.length()) {
                            try {
                                sb.append((char) Integer.parseInt(
                                        s.substring(i + 1, i + 5), 16));
                                i += 4;
                            } catch (NumberFormatException e) {
                                sb.append('u');
                            }
                        } else sb.append('u');
                        break;
                    default: sb.append(n); break;
                }
            } else sb.append(c);
        }
        return sb.toString();
    }

    /** OSRM route as {durationSeconds, distanceMeters}, or null.
     *  Requires code "Ok"; the first duration/distance pair in the body
     *  is routes[0] (waypoints carry neither field). */
    public static double[] parseOsrm(String body) {
        if (body == null) return null;
        if (!body.contains("\"code\":\"Ok\"") && !body.contains("\"code\": \"Ok\""))
            return null;
        Matcher mDur = DURATION.matcher(body);
        Matcher mDist = DISTANCE.matcher(body);
        if (!mDur.find() || !mDist.find()) return null;
        try {
            double dur = Double.parseDouble(mDur.group(1));
            double dist = Double.parseDouble(mDist.group(1));
            if (dur <= 0 || dist < 0) return null;
            return new double[]{dur, dist};
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private DriveTime() {}
}
