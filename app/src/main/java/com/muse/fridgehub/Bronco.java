package com.muse.fridgehub;

import java.util.Collection;
import java.util.Locale;

/** FordPass / Bronco helpers for the HA Home page (v2.15.9,
 *  Matthew approved Dec 24 2026 from the home-bronco mockups).
 *  Pure logic, no Android imports, so the desktop suite can
 *  test it.
 *
 *  ENTITY DISCOVERY: the marq24 ha-fordpass integration embeds
 *  the vehicle VIN in every entity id
 *  (sensor.fordpass_<vin>_fuel etc.). The VIN must NEVER be
 *  hardcoded in code, tests, or the repo, so entities are
 *  discovered at runtime from the HA states list by domain +
 *  ".fordpass_" marker + suffix. If no fordpass entities are
 *  present the Bronco card simply does not render.
 *
 *  Any value that is null, "unavailable"/"unknown", or
 *  non-numeric formats as "--" (the popup still opens; the
 *  map degrades to a placeholder). */
public final class Bronco {

    public static final String MARKER = ".fordpass_";

    // suffixes (after fordpass_<vin>)
    public static final String FUEL = "_fuel";
    public static final String FUELRANGE = "_fuelrange";
    public static final String ODOMETER = "_odometer";
    public static final String OIL = "_oil";
    public static final String BATTERY = "_battery";
    public static final String TIREPRESSURE = "_tirepressure";
    public static final String DOORSTATUS = "_doorstatus";
    public static final String DOORLOCK = "_doorlock";
    public static final String ALARM = "_alarm";
    public static final String IGNITIONSTATUS = "_ignitionstatus";
    public static final String SPEED = "_speed";
    public static final String GPS = "_gps";
    public static final String TRACKER = "_tracker";
    public static final String IGNITION = "_ignition";
    public static final String REMOTESTARTSTATUS =
            "_remotestartstatus";

    /** True when any fordpass entity exists in the id set. */
    public static boolean present(Collection<String> ids) {
        if (ids == null) return false;
        for (String id : ids)
            if (id != null && id.contains(MARKER)) return true;
        return false;
    }

    /** Find the entity id for a domain ("sensor.", "lock.",
     *  "switch.", "device_tracker.") + suffix, or null.
     *  Suffix match is exact endsWith, so "_fuel" never
     *  matches "..._fuelrange". */
    public static String find(Collection<String> ids, String domain,
                              String suffix) {
        if (ids == null || domain == null || suffix == null)
            return null;
        for (String id : ids) {
            if (id != null && id.startsWith(domain)
                    && id.contains(MARKER) && id.endsWith(suffix))
                return id;
        }
        return null;
    }

    /** Card / popup status line.
     *  Driving: ignition status ON (any case) or speed > 0.
     *  Parked: tracker "home" -> "Parked · Home"; any other
     *  tracker state (not_home or a zone name) -> "Parked ·
     *  Away"; no tracker -> plain "Parked". */
    public static String status(String ignition, String speedRaw,
                                String trackerState) {
        boolean driving = ignition != null
                && ignition.trim().equalsIgnoreCase("on");
        Double sp = FridgeStats.num(speedRaw);
        if (sp != null && sp.doubleValue() > 0) driving = true;
        if (driving) return "Driving";
        if (trackerState == null) return "Parked";
        if (trackerState.equals("home")) return "Parked · Home";
        return "Parked · Away";
    }

    /** "34" -> "34%"; invalid -> "--". */
    public static String pct(String raw) {
        Double d = FridgeStats.num(raw);
        if (d == null) return "--";
        return String.valueOf(Math.round(d)) + "%";
    }

    /** Miles with thousands separators: "9262.78" ->
     *  "9,263 mi", "135.46" -> "135 mi"; invalid -> "--". */
    public static String miles(String raw) {
        Double d = FridgeStats.num(raw);
        if (d == null) return "--";
        return String.format(Locale.US, "%,d mi",
                Math.round(d.doubleValue()));
    }

    /** Tire pressure state: "NORMAL_OPERATION" -> "Normal";
     *  other SHOUTY_SNAKE states are prettified the same way;
     *  already-friendly values pass through; invalid -> "--". */
    public static String tires(String raw) {
        if (raw == null) return "--";
        String s = raw.trim();
        if (s.length() == 0 || s.equals("unavailable")
                || s.equals("unknown") || s.equals("None"))
            return "--";
        if (s.indexOf('_') >= 0 || s.equals(s.toUpperCase(Locale.US))) {
            String p = s.toLowerCase(Locale.US).replace('_', ' ');
            // "NORMAL_OPERATION" reads as just "Normal".
            if (p.endsWith(" operation"))
                p = p.substring(0, p.length() - " operation".length());
            return Character.toUpperCase(p.charAt(0)) + p.substring(1);
        }
        return s;
    }

    /** Door status passes through ("Closed"); invalid -> "--". */
    public static String doors(String raw) {
        if (raw == null) return "--";
        String s = raw.trim();
        if (s.length() == 0 || s.equals("unavailable")
                || s.equals("unknown") || s.equals("None"))
            return "--";
        return s;
    }

    /** Lock label from the lock entity state ("locked" /
     *  "unlocked"), falling back to the sensor state
     *  ("LOCKED" / "UNLOCKED"). Invalid -> "--".
     *  NB: "unlocked" contains "locked" -- test un- first. */
    public static String lockLabel(String lockState,
                                   String sensorState) {
        String s = pick(lockState, sensorState);
        if (s == null) return "--";
        String low = s.toLowerCase(Locale.US);
        if (low.startsWith("un")) return "Unlocked";
        if (low.contains("lock")) return "Locked";
        return s;
    }

    /** True when the truck is locked (lock entity first,
     *  sensor fallback). */
    public static boolean locked(String lockState,
                                 String sensorState) {
        return "Locked".equals(lockLabel(lockState, sensorState));
    }

    private static String pick(String a, String b) {
        String s = ok(a) ? a.trim() : (ok(b) ? b.trim() : null);
        return s;
    }
    private static boolean ok(String s) {
        if (s == null) return false;
        String t = s.trim();
        return t.length() > 0 && !t.equals("unavailable")
                && !t.equals("unknown") && !t.equals("None");
    }

    /** Parse lat/lon out of the fordpass GPS sensor state.
     *  The integration reports it as a dict-style string
     *  ({'lat': 40.58, 'lon': -79.71, 'alt': 290.0}); JSON
     *  ({"lat": ...}) works too. Returns {lat, lon} or null.
     *  Searches for the FIRST "lat" / "lon" keys -- the real
     *  keys precede "alt" in the payload, so the "lat"
     *  inside "alt" is never reached first. */
    public static double[] parseLatLon(String gpsState) {
        if (gpsState == null) return null;
        Double lat = afterKey(gpsState, "lat");
        Double lon = afterKey(gpsState, "lon");
        if (lat == null || lon == null) return null;
        if (lat < -90 || lat > 90 || lon < -180 || lon > 180)
            return null;
        return new double[]{lat.doubleValue(), lon.doubleValue()};
    }
    private static Double afterKey(String s, String key) {
        int i = s.indexOf(key);
        if (i < 0) return null;
        int colon = s.indexOf(':', i + key.length());
        if (colon < 0) return null;
        int j = colon + 1;
        while (j < s.length()
                && (s.charAt(j) == ' ' || s.charAt(j) == '"'
                    || s.charAt(j) == '\'')) j++;
        int k = j;
        while (k < s.length()
                && (Character.isDigit(s.charAt(k))
                    || s.charAt(k) == '-' || s.charAt(k) == '+'
                    || s.charAt(k) == '.' || s.charAt(k) == 'e'
                    || s.charAt(k) == 'E')) k++;
        if (k == j) return null;
        try { return Double.valueOf(s.substring(j, k)); }
        catch (NumberFormatException e) { return null; }
    }

    /** OpenStreetMap tile URL at zoom z. */
    public static String tileUrl(int z, int x, int y) {
        return "https://tile.openstreetmap.org/" + z + "/" + x
                + "/" + y + ".png";
    }
}
