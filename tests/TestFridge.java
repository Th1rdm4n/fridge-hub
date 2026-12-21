import com.muse.fridgehub.*;
import java.util.Calendar;

public class TestFridge {
    static int pass = 0, fail = 0;
    static void check(String name, boolean ok) {
        if (ok) pass++; else { fail++; System.out.println("FAIL: " + name); }
    }
    public static void main(String[] args) throws Exception {
        // Month math: Dec 2026 starts Tuesday, 31 days
        check("Dec2026 first Tue", MonthGrid.firstWeekday(2026, 11) == Calendar.TUESDAY);
        check("Dec2026 31d", MonthGrid.daysInMonth(2026, 11) == 31);
        check("Dec2026 rows 5", MonthGrid.rowsNeeded(2026, 11) == 5);
        // Feb 2026 starts Sunday, 28 days -> exactly 4 rows
        check("Feb2026 first Sun", MonthGrid.firstWeekday(2026, 1) == Calendar.SUNDAY);
        check("Feb2026 28d", MonthGrid.daysInMonth(2026, 1) == 28);
        check("Feb2026 rows 4", MonthGrid.rowsNeeded(2026, 1) == 4);
        // Leap Feb 2028
        check("Feb2028 29d", MonthGrid.daysInMonth(2028, 1) == 29);
        // Cell math Dec 2026: row0 col0 = Sun Nov 29; row0 col2 = Dec 1; Dec 20 = row2 col0? offset2: 20+2-1=21 -> row3 col0
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(MonthGrid.cellDayMs(2026, 11, 0, 0));
        check("cell00 Nov29", c.get(Calendar.MONTH) == 10 && c.get(Calendar.DAY_OF_MONTH) == 29);
        c.setTimeInMillis(MonthGrid.cellDayMs(2026, 11, 0, 2));
        check("cell02 Dec1", c.get(Calendar.MONTH) == 11 && c.get(Calendar.DAY_OF_MONTH) == 1);
        c.setTimeInMillis(MonthGrid.cellDayMs(2026, 11, 3, 0));
        check("cell30 Dec20 Sun", c.get(Calendar.DAY_OF_MONTH) == 20
                && c.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY);
        check("inMonth false Nov29", !MonthGrid.inMonth(MonthGrid.cellDayMs(2026,11,0,0), 2026, 11));
        check("inMonth true Dec1", MonthGrid.inMonth(MonthGrid.cellDayMs(2026,11,0,2), 2026, 11));
        int[] ym = MonthGrid.shiftMonth(2026, 11, 1);
        check("shift Dec->Jan", ym[0] == 2027 && ym[1] == 0);
        ym = MonthGrid.shiftMonth(2026, 0, -1);
        check("shift Jan->Dec prev", ym[0] == 2025 && ym[1] == 11);
        ym = MonthGrid.shiftMonth(2026, 5, 14);
        check("shift +14", ym[0] == 2027 && ym[1] == 7);

        // Ambient parser: realistic WS-2902 payload
        String body = "[{\"macAddress\":\"48:3F:DA:00:00:00\",\"info\":{\"name\":\"Forest View Park Plan\"},"
            + "\"lastData\":{\"dateutc\":1797760000000,\"tempf\":34.5,\"humidity\":71,"
            + "\"windspeedmph\":6.7,\"windgustmph\":12.1,\"winddir\":292,"
            + "\"hourlyrainin\":0.02,\"dailyrainin\":0.14,\"totalrainin\":23.45,"
            + "\"baromrelin\":30.12,\"uv\":1,\"solarradiation\":123.4,"
            + "\"tempinf\":70.2,\"humidityin\":38,\"feelsLike\":29.8,\"dewPoint\":26.1}}]";
        Ambient.Station st = Ambient.parse(body);
        check("amb name", st.name.equals("Forest View Park Plan"));
        check("amb temp", st.tempF == 34.5);
        check("amb humidity", st.humidity == 71);
        check("amb wind", st.windMph == 6.7 && st.gustMph == 12.1 && st.windDir == 292);
        check("amb rain", st.rainDaily == 0.14 && st.rainHourly == 0.02);
        check("amb pressure", st.pressureIn == 30.12);
        check("amb indoor", st.tempInF == 70.2 && st.humidityIn == 38);
        check("amb feels/dew", st.feelsLike == 29.8 && st.dewPoint == 26.1);
        check("amb uv/solar", st.uv == 1 && st.solar == 123.4);
        check("amb dateutc", st.dateUtcMs == 1797760000000L);
        check("compass WNW", Ambient.compass(292).equals("WNW"));
        check("compass N", Ambient.compass(0).equals("N") && Ambient.compass(359).equals("N"));
        check("compass S", Ambient.compass(180).equals("S"));
        // quoted numbers + nulls + missing
        String body2 = "[{\"info\":{\"name\":\"X\"},\"lastData\":{\"tempf\":\"41.0\",\"humidity\":null}}]";
        Ambient.Station st2 = Ambient.parse(body2);
        check("amb quoted temp", st2.tempF == 41.0);
        check("amb null humidity NaN", Double.isNaN(st2.humidity));
        check("amb missing wind NaN", Double.isNaN(st2.windMph));
        check("fmt NaN dash", Ambient.fmt(Double.NaN, " mph").equals("—"));
        // error object
        boolean threw = false;
        try { Ambient.parse("{\"error\":\"apiKey invalid\"}"); }
        catch (Exception e) { threw = e.getMessage().contains("apiKey invalid"); }
        check("amb error object", threw);
        threw = false;
        try { Ambient.parse("[]"); } catch (Exception e) { threw = true; }
        check("amb empty array throws", threw);
        String url = Ambient.devicesUrl("app key", "api/key");
        check("amb url encoded", url.contains("applicationKey=app+key")
                && url.contains("apiKey=api%2Fkey"));

        // ---- DriveTime (v2.2.0) ----
        // cache-key normalization
        check("norm basic", DriveTime.normalizeKey("  Huston   Middle School, ")
                .equals("huston middle school"));
        check("norm same key", DriveTime.normalizeKey("All American FH, Court 1")
                .equals(DriveTime.normalizeKey("all american fh court 1")));
        check("norm null", DriveTime.normalizeKey(null).equals(""));
        check("hash stable", DriveTime.keyHash("a b").equals(DriveTime.keyHash("a b"))
                && !DriveTime.keyHash("a b").equals(DriveTime.keyHash("a c")));
        // leave-by math: 7:30 PM start, 25 min drive, 10 buffer -> 6:55 PM
        long start = 1797805800000L; // arbitrary fixed instant
        check("leaveby math", DriveTime.leaveByMs(start, 25, 10)
                == start - 35 * 60000L);
        check("leaveby zero buffer", DriveTime.leaveByMs(start, 25, 0)
                == start - 25 * 60000L);
        check("leaveby passed detect",
                DriveTime.leaveByMs(start, 25, 10) < start - 20 * 60000L);
        // duration rounding
        check("drive min ceil", DriveTime.driveMinutes(1501) == 26);
        check("drive min exact", DriveTime.driveMinutes(1500) == 25);
        check("drive min floor1", DriveTime.driveMinutes(20) == 1
                && DriveTime.driveMinutes(0) == 1);
        check("miles conv", Math.abs(DriveTime.metersToMiles(16093.44) - 10) < 0.01);
        check("fmt min", DriveTime.fmtMinutes(25).equals("25 min")
                && DriveTime.fmtMinutes(60).equals("1 hr")
                && DriveTime.fmtMinutes(85).equals("1 hr 25 min"));
        check("fmt miles", DriveTime.fmtMiles(8.34).equals("8.3 mi")
                && DriveTime.fmtMiles(23.6).equals("24 mi"));
        // haversine: ~1 degree lat = 69 mi; same point = 0
        check("haversine 1deg", Math.abs(
                DriveTime.haversineMiles(40.0, -79.0, 41.0, -79.0) - 69.0) < 0.5);
        check("haversine zero", DriveTime.haversineMiles(40.5, -79.7, 40.5, -79.7) == 0);
        check("straight est", DriveTime.straightLineMinutes(10) == 26
                && DriveTime.straightLineMinutes(0) == 1);
        // Nominatim parser: jsonv2 quoted lat/lon
        String nom = "[{\"place_id\":123,\"licence\":\"Data © OpenStreetMap\","
            + "\"osm_type\":\"way\",\"lat\":\"40.5731\",\"lon\":\"-79.7645\","
            + "\"class\":\"amenity\",\"type\":\"school\","
            + "\"display_name\":\"Example Middle School, PA\"}]";
        double[] pt = DriveTime.parseNominatim(nom);
        check("nom parse", pt != null && pt[0] == 40.5731 && pt[1] == -79.7645);
        check("nom empty", DriveTime.parseNominatim("[]") == null);
        check("nom junk", DriveTime.parseNominatim("not json") == null
                && DriveTime.parseNominatim(null) == null);
        check("nom bare numbers", DriveTime.parseNominatim(
                "[{\"lat\":40.5,\"lon\":-79.7}]") != null);
        // OSRM parser: routes[0] duration/distance, waypoints after
        String osrm = "{\"code\":\"Ok\",\"routes\":[{\"legs\":[{\"steps\":[],"
            + "\"summary\":\"Main St\",\"weight\":1500.5,\"duration\":1499.2,"
            + "\"distance\":13450.7}],\"weight_name\":\"routability\","
            + "\"weight\":1500.5,\"duration\":1499.2,\"distance\":13450.7}],"
            + "\"waypoints\":[{\"hint\":\"x\",\"distance\":12.3,"
            + "\"name\":\"\",\"location\":[-79.76,40.56]}]}";
        double[] rt = DriveTime.parseOsrm(osrm);
        check("osrm parse", rt != null && rt[0] == 1499.2 && rt[1] == 13450.7);
        check("osrm minutes", rt != null && DriveTime.driveMinutes(rt[0]) == 25);
        check("osrm no-route", DriveTime.parseOsrm(
                "{\"code\":\"NoRoute\",\"routes\":[]}") == null);
        check("osrm junk", DriveTime.parseOsrm("{}") == null
                && DriveTime.parseOsrm(null) == null);
        // URL shapes: OSRM lon,lat order; Nominatim encoded + viewbox
        String ou = DriveTime.osrmUrl(40.56, -79.76, 40.57, -79.70);
        check("osrm url order", ou.contains("-79.760000,40.560000;-79.700000,40.570000")
                && ou.contains("overview=false"));
        String nu = DriveTime.nominatimUrl("Huston Middle School", 40.56, -79.76);
        check("nom url", nu.contains("q=Huston+Middle+School")
                && nu.contains("viewbox=") && nu.contains("bounded=0")
                && nu.contains("limit=1"));

        // ---- Keegan's Work filter/hours (v2.3.0) ----
        java.util.List<String> kk = KeeganWork.parseKeywords("Keegan, Walmart");
        check("keegan kw parse", kk.size() == 2 && kk.get(0).equals("keegan")
                && kk.get(1).equals("walmart"));
        check("keegan kw spaces/empties/dupes",
                KeeganWork.parseKeywords("  Walmart ,, keegan ,WALMART ").size() == 2);
        check("keegan kw blank->default",
                KeeganWork.parseKeywords("  , ,").equals(
                        KeeganWork.parseKeywords(KeeganWork.DEFAULT_KEYWORDS)));
        check("keegan kw null->default", KeeganWork.parseKeywords(null).size() == 2);
        check("keegan match title", KeeganWork.matches("Keegan work 4-10", "", kk));
        check("keegan match location", KeeganWork.matches("Shift", "Walmart Pittsburgh Mills", kk));
        check("keegan match case", KeeganWork.matches("KEEGAN", "wAlMaRt", kk));
        check("keegan no-match", !KeeganWork.matches("Dragons Futsal practice",
                "Huston Middle School", kk));
        check("keegan generic work not default",
                !KeeganWork.matches("Work from home", "Office", kk));
        long H = 3600000L;
        long mon = KeeganWork.weekStartMs(System.currentTimeMillis());
        Calendar mc = Calendar.getInstance(); mc.setTimeInMillis(mon);
        check("week start Monday", mc.get(Calendar.DAY_OF_WEEK) == Calendar.MONDAY
                && mc.get(Calendar.HOUR_OF_DAY) == 0);
        java.util.List<ICal.Event> evs = new java.util.ArrayList<ICal.Event>();
        ICal.Event e1 = new ICal.Event(); e1.title = "Keegan Walmart";
        e1.startMs = mon + 16 * H; e1.endMs = mon + 22 * H; evs.add(e1);          // Mon 6h
        ICal.Event e2 = new ICal.Event(); e2.title = "Walmart shift";
        e2.startMs = mon + 2 * 24 * H + 9 * H; e2.endMs = e2.startMs + 8 * H + H / 2; evs.add(e2); // Wed 8.5h
        ICal.Event e3 = new ICal.Event(); e3.title = "Keegan all-day thing";
        e3.allDay = true; e3.startMs = mon + 4 * 24 * H; e3.endMs = e3.startMs + 24 * H; evs.add(e3);
        ICal.Event e4 = new ICal.Event(); e4.title = "Keegan Walmart next week";
        e4.startMs = mon + 7 * 24 * H + 16 * H; e4.endMs = e4.startMs + 5 * H; evs.add(e4);
        ICal.Event e5 = new ICal.Event(); e5.title = "Futsal";
        e5.startMs = mon + 30 * H; e5.endMs = e5.startMs + 2 * H; evs.add(e5);
        KeeganWork.Week wk = KeeganWork.thisWeek(
                KeeganWork.upcoming(evs, kk, mon - H), mon + 3 * 24 * H);
        // upcoming() from before Monday keeps all matched; week = Mon+Wed+allday
        check("week shifts", wk.shifts == 3);
        check("week hours", wk.hours == 14.5);
        check("fmtHours 14.5", KeeganWork.fmtHours(14.5).equals("14.5"));
        check("fmtHours 8", KeeganWork.fmtHours(8.0).equals("8"));
        check("duration 6h", KeeganWork.durationLabel(e1).equals("6h"));
        check("duration 8h30", KeeganWork.durationLabel(e2).equals("8h 30m"));
        check("duration allday empty", KeeganWork.durationLabel(e3).equals(""));
        // in-progress included, ended excluded, sorted by start
        java.util.List<ICal.Event> up = KeeganWork.upcoming(evs, kk, mon + 17 * H);
        check("upcoming in-progress first", up.size() == 4 && up.get(0) == e1);
        java.util.List<ICal.Event> up2 = KeeganWork.upcoming(evs, kk, mon + 23 * H);
        check("upcoming ended excluded", up2.size() == 3 && up2.get(0) == e2);

        System.out.println(pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
