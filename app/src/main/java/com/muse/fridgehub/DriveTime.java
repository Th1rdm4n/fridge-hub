package com.muse.fridgehub;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Drive-time / LEAVE BY helpers (v2.2.0).
 *
 * Geocoding: OpenStreetMap Nominatim search (free, no key; usage policy
 * wants a valid identifying User-Agent, max ~1 req/sec, and caching —
 * callers cache every result in prefs and only query on an explicit tap).
 * Routing: OSRM public demo router (router.project-osrm.org), driving
 * profile, duration + distance only (overview=false, no directions).
 * Both are approximate and carry NO live traffic.
 *
 * Parsers use targeted extraction (no org.json) so they are
 * desktop-testable, same pattern as Ambient.java. The home address is
 * never logged here; callers must not log request URLs (they contain it).
 */
public final class DriveTime {

    /** Cache-key normalization: lowercase, punctuation dropped,
     *  whitespace collapsed. "Community Gym," and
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
        return Math.round(miles) + " mi";
    }

    // ---- request URLs (never log: geocode URL contains the address) ----

    /** Nominatim search biased toward the weather lat/lon so a bare
     *  place name ("Community Gym") resolves locally.
     *  bounded=0 keeps it a bias, not a hard box. */
    public static String nominatimUrl(String query, double biasLat, double biasLon)
            throws Exception {
        StringBuilder u = new StringBuilder(
                "https://nominatim.openstreetmap.org/search?format=jsonv2&limit=1&q=");
        u.append(java.net.URLEncoder.encode(query.trim(), "UTF-8"));
        if (!Double.isNaN(biasLat) && !Double.isNaN(biasLon)) {
            double d = 0.6;
            u.append(String.format(Locale.US,
                    "&viewbox=%.4f,%.4f,%.4f,%.4f&bounded=0",
                    biasLon - d, biasLat + d, biasLon + d, biasLat - d));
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

    private static final Pattern LAT =
            Pattern.compile("\"lat\"\\s*:\\s*\"?(-?\\d+(?:\\.\\d+)?)\"?");
    private static final Pattern LON =
            Pattern.compile("\"lon\"\\s*:\\s*\"?(-?\\d+(?:\\.\\d+)?)\"?");
    private static final Pattern DURATION =
            Pattern.compile("\"duration\"\\s*:\\s*(\\d+(?:\\.\\d+)?)");
    private static final Pattern DISTANCE =
            Pattern.compile("\"distance\"\\s*:\\s*(\\d+(?:\\.\\d+)?)");

    /** First Nominatim hit as {lat, lon}, or null when no match.
     *  lat/lon arrive as quoted strings in jsonv2; bare numbers handled. */
    public static double[] parseNominatim(String body) {
        if (body == null) return null;
        String t = body.trim();
        if (!t.startsWith("[") || t.equals("[]")) return null;
        Matcher mLat = LAT.matcher(t);
        Matcher mLon = LON.matcher(t);
        if (!mLat.find() || !mLon.find()) return null;
        try {
            double lat = Double.parseDouble(mLat.group(1));
            double lon = Double.parseDouble(mLon.group(1));
            if (lat < -90 || lat > 90 || lon < -180 || lon > 180) return null;
            return new double[]{lat, lon};
        } catch (NumberFormatException e) {
            return null;
        }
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
