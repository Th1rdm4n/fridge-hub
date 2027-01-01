package com.muse.fridgehub;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Pure logic for the MEAT COOK page (v2.17.0): parse a Home
 *  Assistant GET /api/states payload into the Chef iQ probe
 *  readings the page displays.
 *
 *  The three base sensors have stable entity ids (food temp,
 *  ambient temp, battery — the CQ60 probe Matthew added to HA
 *  on Jan 1, 2027). The four probe-tip (shaft) sensors are
 *  disabled by default in HA, so their entity ids are NOT
 *  known ahead of time: they are discovered here at runtime —
 *  any entity id containing "chef_iq" and "_tip", ordered by
 *  the last number in the id, maps to SHAFT 1..4 in order.
 *  ("_tip" with the underscore, so an unrelated id containing
 *  the letters tip inside another word can't false-match.)
 *
 *  Hand-rolled extraction (regex over the payload, the
 *  ShiftEntry pattern) instead of org.json, so the desktop
 *  suite can test everything here with no Android deps.
 *
 *  A probe asleep on its charging dock reports "unavailable"
 *  for every sensor; that parses to seen-but-null readings,
 *  which the page renders as a calm not-reporting state,
 *  never an error. Temperatures convert to °F when HA reports
 *  a °C unit, so the page is right on either HA config. */
public final class ChefIq {

    public static final String FOOD =
            "sensor.kitchen_chef_iq_thermometer_food_temperature";
    public static final String AMBIENT =
            "sensor.kitchen_chef_iq_thermometer_ambient_temperature";
    public static final String BATTERY =
            "sensor.kitchen_chef_iq_thermometer_battery";

    /** One decimal, degree sign, no unit letter: "75.0°". */
    public static String fmtTemp(Double f) {
        if (f == null) return "—";
        return String.format(Locale.US, "%.1f°", f);
    }

    /** Big readout form: "75.0°F". */
    public static String fmtTempF(Double f) {
        if (f == null) return "—";
        return String.format(Locale.US, "%.1f°F", f);
    }

    public static class Readings {
        /** Raw state seen in the payload at all (even
         *  "unavailable") — distinguishes "probe asleep" from
         *  "no Chef iQ in this payload". */
        public boolean foodSeen, ambientSeen, batterySeen;
        public Double foodF, ambientF;
        public Integer batteryPct;
        /** SHAFT 1..4 readings; a slot is null when that tip
         *  sensor is absent or not reporting. */
        public final Double[] tips = new Double[4];
        /** Any tip entity discovered in the payload. */
        public boolean tipsPresent;
        /** Handle label ("3"); "" when the payload doesn't
         *  carry a believable probe number. */
        public String probeLabel = "";

        /** Probe awake and talking = food temp is a number. */
        public boolean reporting() { return foodF != null; }
        /** Any of the three known sensors appeared at all. */
        public boolean anySeen() {
            return foodSeen || ambientSeen || batterySeen;
        }
    }

    private static final Pattern ENTITY_ID =
            Pattern.compile("\"entity_id\"\\s*:\\s*\"([^\"]+)\"");
    private static final Pattern STATE =
            Pattern.compile("\"state\"\\s*:\\s*\"([^\"]*)\"");
    private static final Pattern UNIT =
            Pattern.compile("\"unit_of_measurement\"\\s*:\\s*\"([^\"]*)\"");
    private static final Pattern FRIENDLY =
            Pattern.compile("\"friendly_name\"\\s*:\\s*\"([^\"]*)\"");
    private static final Pattern DIGITS = Pattern.compile("\\d+");
    private static final Pattern LABEL_TAIL =
            Pattern.compile("[#\\s](\\d)$");

    /** One entity's slice of the payload: from its entity_id
     *  match to the next entity_id (or end of payload). */
    private static class Hit {
        String id, state, unit, friendly;
    }

    private static List<Hit> hits(String body) {
        List<Hit> out = new ArrayList<Hit>();
        if (body == null) return out;
        Matcher em = ENTITY_ID.matcher(body);
        List<int[]> spans = new ArrayList<int[]>();
        List<String> ids = new ArrayList<String>();
        while (em.find()) {
            spans.add(new int[]{em.start(), em.end()});
            ids.add(em.group(1));
        }
        for (int i = 0; i < ids.size(); i++) {
            int from = spans.get(i)[1];
            int to = (i + 1 < spans.size())
                    ? spans.get(i + 1)[0] : body.length();
            String win = body.substring(from,
                    Math.min(to, from + 4000));
            Hit h = new Hit();
            h.id = ids.get(i);
            Matcher sm = STATE.matcher(win);
            h.state = sm.find() ? sm.group(1) : null;
            Matcher um = UNIT.matcher(win);
            h.unit = um.find() ? um.group(1) : null;
            Matcher fm = FRIENDLY.matcher(win);
            h.friendly = fm.find() ? fm.group(1) : null;
            out.add(h);
        }
        return out;
    }

    /** State string -> °F, honouring a °C unit; null when the
     *  state is missing/unavailable/non-numeric (FridgeStats
     *  rules). */
    private static Double tempF(Hit h) {
        Double d = FridgeStats.num(h.state);
        if (d == null) return null;
        if (h.unit != null && h.unit.trim().startsWith("°C"))
            return Double.valueOf(d.doubleValue() * 9.0 / 5.0 + 32.0);
        return d;
    }

    /** Last number appearing in an entity id ("..._tip_12_x"
     *  -> 12); -1 when the id carries no digits. */
    public static int trailingNumber(String entityId) {
        if (entityId == null) return -1;
        Matcher m = DIGITS.matcher(entityId);
        int n = -1;
        while (m.find()) {
            try { n = Integer.parseInt(m.group()); }
            catch (NumberFormatException e) { /* keep last good */ }
        }
        return n;
    }

    /** Believable probe number out of a friendly name: a lone
     *  trailing digit after a space or '#' ("Chef iQ Probe 3"
     *  -> "3"). Multi-digit tails ("CQ60 E676") and names with
     *  no such digit yield "" — the handle just stays blank. */
    public static String probeLabel(String friendlyName) {
        if (friendlyName == null) return "";
        Matcher m = LABEL_TAIL.matcher(friendlyName.trim());
        return m.find() ? m.group(1) : "";
    }

    /** Parse a full /api/states payload. Never throws; a null
     *  or garbage body yields an all-empty Readings. */
    public static Readings parse(String body) {
        Readings r = new Readings();
        List<Hit> tips = new ArrayList<Hit>();
        for (Hit h : hits(body)) {
            if (FOOD.equals(h.id)) {
                r.foodSeen = true;
                r.foodF = tempF(h);
                r.probeLabel = probeLabel(h.friendly);
            } else if (AMBIENT.equals(h.id)) {
                r.ambientSeen = true;
                r.ambientF = tempF(h);
            } else if (BATTERY.equals(h.id)) {
                r.batterySeen = true;
                Double d = FridgeStats.num(h.state);
                if (d != null && d >= 0 && d <= 100)
                    r.batteryPct = Integer.valueOf(
                            (int) Math.round(d.doubleValue()));
            } else if (h.id.contains("chef_iq")
                    && h.id.contains("_tip")
                    && trailingNumber(h.id) >= 0) {
                tips.add(h);
            }
        }
        Collections.sort(tips, new Comparator<Hit>() {
            public int compare(Hit a, Hit b) {
                return trailingNumber(a.id) - trailingNumber(b.id);
            }
        });
        r.tipsPresent = !tips.isEmpty();
        for (int i = 0; i < tips.size() && i < 4; i++)
            r.tips[i] = tempF(tips.get(i));
        return r;
    }

    private ChefIq() {}
}
