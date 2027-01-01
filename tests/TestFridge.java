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
        java.util.List<DriveTime.Place> pts =
                DriveTime.parseNominatimCandidates(nom);
        check("nom parse", pts.size() == 1 && pts.get(0).lat == 40.5731
                && pts.get(0).lon == -79.7645
                && pts.get(0).displayName.contains("Example Middle School"));
        check("nom empty", DriveTime.parseNominatimCandidates("[]").isEmpty());
        check("nom junk", DriveTime.parseNominatimCandidates("not json").isEmpty()
                && DriveTime.parseNominatimCandidates(null).isEmpty());
        check("nom bare numbers", DriveTime.parseNominatimCandidates(
                "[{\"lat\":40.5,\"lon\":-79.7}]").size() == 1);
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
        String nu = DriveTime.nominatimUrl(
                "Huston Middle School, New Kensington, PA", 40.56, -79.76, true);
        check("nom url bounded", nu.contains("q=Huston+Middle+School")
                && nu.contains("viewbox=-80.5100,41.3100,-79.0100,39.8100")
                && nu.contains("bounded=1") && nu.contains("limit=5"));
        String nu2 = DriveTime.nominatimUrl("Huston Middle School",
                40.56, -79.76, false);
        check("nom url unbounded", nu2.contains("bounded=0")
                && nu2.contains("limit=5"));

        // ---- LEAVE BY geocode fix (v2.4.2): 1,377 mi wrong match ----
        String homeAddr = "123 Main St, New Kensington, PA 15068";
        check("v242 locality from home",
                DriveTime.localityFromHome(homeAddr).equals("New Kensington, PA"));
        check("v242 locality city-state home",
                DriveTime.localityFromHome("Lower Burrell, PA")
                        .equals("Lower Burrell, PA"));
        check("v242 locality fallback",
                DriveTime.localityFromHome("").equals("New Kensington, PA")
                && DriveTime.localityFromHome(null).equals("New Kensington, PA")
                && DriveTime.localityFromHome("123 Main St")
                        .equals("New Kensington, PA"));
        check("v242 enrich bare school",
                DriveTime.enrichQuery("Huston Middle School", homeAddr)
                        .equals("Huston Middle School, New Kensington, PA"));
        check("v242 enrich court comma",
                DriveTime.enrichQuery("All American FH, Court 1", homeAddr)
                        .equals("All American FH, Court 1, New Kensington, PA"));
        check("v242 no enrich with state",
                DriveTime.enrichQuery("Huston Middle School, Lower Burrell, PA",
                        homeAddr)
                        .equals("Huston Middle School, Lower Burrell, PA"));
        check("v242 no enrich with zip",
                DriveTime.enrichQuery("Walmart, 15068", homeAddr)
                        .equals("Walmart, 15068"));
        check("v242 hasLocality", !DriveTime.hasLocality("Huston Middle School")
                && !DriveTime.hasLocality("All American FH, Court 1")
                && DriveTime.hasLocality("Pittsburgh, Pennsylvania")
                && DriveTime.hasLocality("School, Lower Burrell, PA"));
        java.util.List<String[]> vars =
                DriveTime.queryVariants("Huston Middle School", homeAddr);
        // v2.4.3 order: raw bounded, enriched bounded, then unbounded
        check("v242 variants order", vars.size() == 4
                && vars.get(0)[0].equals("Huston Middle School")
                && vars.get(0)[1].equals("1")
                && vars.get(1)[0].endsWith("New Kensington, PA")
                && vars.get(1)[1].equals("1")
                && vars.get(2)[1].equals("0") && vars.get(3)[1].equals("0"));
        check("v242 variants dedupe localized",
                DriveTime.queryVariants("Huston Middle School, PA", homeAddr)
                        .size() == 2);
        // nearest candidate: far same-name school first, local second
        String multi = "[{\"lat\":\"29.76\",\"lon\":\"-95.37\","
            + "\"display_name\":\"Huston Middle School, Houston, Texas, United States\"},"
            + "{\"lat\":\"40.58\",\"lon\":\"-79.72\","
            + "\"display_name\":\"Huston Middle School, Lower Burrell, "
            + "Westmoreland County, Pennsylvania, 15068, United States\"}]";
        java.util.List<DriveTime.Place> cands =
                DriveTime.parseNominatimCandidates(multi);
        check("v242 multi parse", cands.size() == 2
                && cands.get(1).displayName.contains("Lower Burrell"));
        DriveTime.Place near = DriveTime.nearestPlace(cands, 40.56, -79.76);
        check("v242 nearest picks local", near != null && near.lat == 40.58);
        check("v242 nearest empty",
                DriveTime.nearestPlace(new java.util.ArrayList<DriveTime.Place>(),
                        40.56, -79.76) == null);
        // sanity gate: the reported 1,377 mi route / far straight-line
        check("v242 suspect route 1377",
                DriveTime.isSuspect(1200, 1377));
        check("v242 suspect straight only",
                DriveTime.isSuspect(121, Double.NaN));
        check("v242 suspect route only",
                DriveTime.isSuspect(100, 151));
        check("v242 sane local", !DriveTime.isSuspect(4.2, 5.1)
                && !DriveTime.isSuspect(120, 150));
        check("v242 far candidate gated", DriveTime.isSuspect(
                DriveTime.haversineMiles(40.56, -79.76, 29.76, -95.37),
                Double.NaN));
        check("v242 local candidate sane", !DriveTime.isSuspect(
                DriveTime.haversineMiles(40.56, -79.76, 40.58, -79.72),
                Double.NaN));
        // short display name shows city/state, skips street/county/zip
        check("v242 short name", DriveTime.shortDisplayName(
                "Huston Middle School, 890 Hillcrest Drive, Lower Burrell, "
                + "Westmoreland County, Pennsylvania, 15068, United States")
                .equals("Huston Middle School, Lower Burrell, Pennsylvania"));
        check("v242 short name far visible", DriveTime.shortDisplayName(
                "Huston Middle School, Houston, Harris County, Texas, "
                + "United States").contains("Texas"));
        check("v242 short name empty",
                DriveTime.shortDisplayName("").equals("")
                && DriveTime.shortDisplayName(null).equals(""));
        // cache versioning: new keys differ from pre-fix keys, clear
        // button predicate catches both generations, nothing else
        check("v242 cache keys versioned",
                DriveTime.geoPrefKey("huston middle school")
                        .startsWith("geo" + DriveTime.CACHE_VERSION + "_")
                && DriveTime.routePrefKey("home", "huston middle school")
                        .startsWith("route" + DriveTime.CACHE_VERSION + "_")
                && !DriveTime.geoPrefKey("x").equals(
                        "geo_" + DriveTime.keyHash("x")));
        check("v242 clear predicate", DriveTime.isDriveCacheKey("geo_abc")
                && DriveTime.isDriveCacheKey("route_abc")
                && DriveTime.isDriveCacheKey(DriveTime.geoPrefKey("x"))
                && DriveTime.isDriveCacheKey(DriveTime.routePrefKey("a", "b"))
                && !DriveTime.isDriveCacheKey("home_address")
                && !DriveTime.isDriveCacheKey("geography")
                && !DriveTime.isDriveCacheKey(null));
        check("v242 fmt miles thousands",
                DriveTime.fmtMiles(1377).equals("1,377 mi"));

        // ---- LEAVE BY simplification (v2.4.3): suite/business prefix ----
        String ortho = "Pediatric Dentistry of Pittsburgh, 1600 Pacific "
                + "Ave Ste 1&2, Natrona Heights, PA 15065, USA";
        check("v243 strip country", DriveTime.stripCountry(ortho).equals(
                "Pediatric Dentistry of Pittsburgh, 1600 Pacific Ave Ste "
                + "1&2, Natrona Heights, PA 15065")
                && DriveTime.stripCountry("Arena, Pittsburgh, PA, United "
                        + "States").equals("Arena, Pittsburgh, PA")
                && DriveTime.stripCountry("Huston Middle School")
                        .equals("Huston Middle School")
                && DriveTime.stripCountry(null).equals(""));
        check("v243 strip suite inline", DriveTime.stripSuite(ortho).equals(
                "Pediatric Dentistry of Pittsburgh, 1600 Pacific Ave, "
                + "Natrona Heights, PA 15065"));
        check("v243 strip suite segment", DriveTime.stripSuite(
                "Clinic, 500 Main St, Suite 200, Pittsburgh, PA 15201")
                .equals("Clinic, 500 Main St, Pittsburgh, PA 15201")
                && DriveTime.stripSuite("500 Main St #4, Pittsburgh, PA")
                        .equals("500 Main St, Pittsburgh, PA")
                && DriveTime.stripSuite("Tower, 1 Grant St, Fl 12, "
                        + "Pittsburgh, PA")
                        .equals("Tower, 1 Grant St, Pittsburgh, PA"));
        check("v243 street only ortho",
                DriveTime.streetAddressOnly(ortho).equals(
                        "1600 Pacific Ave, Natrona Heights, PA 15065"));
        check("v243 business+city ortho",
                DriveTime.businessPlusCity(ortho, homeAddr).equals(
                        "Pediatric Dentistry of Pittsburgh, "
                        + "Natrona Heights, PA"));
        java.util.List<String> oq =
                DriveTime.simplifiedQueries(ortho, homeAddr);
        check("v243 ortho query chain", oq.size() == 4
                && oq.get(0).endsWith("PA 15065")
                && !oq.get(0).contains("USA")
                && oq.get(1).equals("Pediatric Dentistry of Pittsburgh, "
                        + "1600 Pacific Ave, Natrona Heights, PA 15065")
                && oq.get(2).equals(
                        "1600 Pacific Ave, Natrona Heights, PA 15065")
                && oq.get(3).equals("Pediatric Dentistry of Pittsburgh, "
                        + "Natrona Heights, PA"));
        java.util.List<String[]> ov =
                DriveTime.queryVariants(ortho, homeAddr);
        check("v243 ortho variants bounded first", ov.size() == 8
                && ov.get(0)[1].equals("1") && ov.get(3)[1].equals("1")
                && ov.get(4)[1].equals("0") && ov.get(7)[1].equals("0")
                && ov.get(2)[0].equals(
                        "1600 Pacific Ave, Natrona Heights, PA 15065"));
        // regressions: PPG (already correct 41 min) and Huston (4 min)
        java.util.List<String> pq = DriveTime.simplifiedQueries(
                "PPG Paints Arena, Pittsburgh, PA", homeAddr);
        check("v243 ppg regression", pq.size() == 1
                && pq.get(0).equals("PPG Paints Arena, Pittsburgh, PA")
                && DriveTime.queryVariants(
                        "PPG Paints Arena, Pittsburgh, PA", homeAddr)
                        .size() == 2);
        java.util.List<String> hq = DriveTime.simplifiedQueries(
                "Huston Middle School", homeAddr);
        check("v243 huston regression", hq.size() == 2
                && hq.get(0).equals("Huston Middle School")
                && hq.get(1).equals(
                        "Huston Middle School, New Kensington, PA"));
        check("v243 huston full address", DriveTime.streetAddressOnly(
                "Huston Middle School, 1020 Puckety Church Rd, "
                + "Lower Burrell, PA 15068").equals(
                "1020 Puckety Church Rd, Lower Burrell, PA 15068")
                && DriveTime.businessPlusCity(
                        "Huston Middle School, 1020 Puckety Church Rd, "
                        + "Lower Burrell, PA 15068", homeAddr).equals(
                        "Huston Middle School, Lower Burrell, PA"));
        // futsal venue: court tail must not poison the street query
        check("v243 court tail stripped", DriveTime.streetAddressOnly(
                "ALL AMERICAN+ Field House, 1 Racquet Ln, Monroeville, "
                + "PA 15146 \u2014 Court 2").equals(
                "1 Racquet Ln, Monroeville, PA 15146"));
        check("v243 no street no business variant",
                DriveTime.streetAddressOnly("PPG Paints Arena, Pittsburgh, PA")
                        .equals("")
                && DriveTime.businessPlusCity(
                        "PPG Paints Arena, Pittsburgh, PA", homeAddr)
                        .equals("")
                && DriveTime.businessPlusCity(
                        "1600 Pacific Ave, Natrona Heights, PA", homeAddr)
                        .equals(""));
        check("v243 state name business+city",
                DriveTime.businessPlusCity("Clinic, 500 Main St, "
                        + "Pittsburgh, Pennsylvania", homeAddr).equals(
                        "Clinic, Pittsburgh, Pennsylvania"));

        // ---- Keegan's Work filter/hours (v2.3.0) ----
        java.util.List<String> kk = KeeganWork.parseKeywords("Keegan, Walmart");
        check("keegan kw parse", kk.size() == 2 && kk.get(0).equals("keegan")
                && kk.get(1).equals("walmart"));
        check("keegan kw spaces/empties/dupes",
                KeeganWork.parseKeywords("  Walmart ,, keegan ,WALMART ").size() == 2);
        check("keegan kw blank->default",
                KeeganWork.parseKeywords("  , ,").equals(
                        KeeganWork.parseKeywords(KeeganWork.DEFAULT_KEYWORDS)));
        check("keegan kw null->default", KeeganWork.parseKeywords(null).size() == 1);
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
        check("pay week start Saturday", mc.get(Calendar.DAY_OF_WEEK) == Calendar.SATURDAY
                && mc.get(Calendar.HOUR_OF_DAY) == 0);
        java.util.List<ICal.Event> evs = new java.util.ArrayList<ICal.Event>();
        ICal.Event e1 = new ICal.Event(); e1.title = "Keegan Walmart";
        e1.startMs = mon + 16 * H; e1.endMs = mon + 22 * H; evs.add(e1);          // Sat 6h
        ICal.Event e2 = new ICal.Event(); e2.title = "Walmart shift";
        e2.startMs = mon + 2 * 24 * H + 9 * H; e2.endMs = e2.startMs + 8 * H + H / 2; evs.add(e2); // Mon 8.5h
        ICal.Event e3 = new ICal.Event(); e3.title = "Keegan all-day thing";
        e3.allDay = true; e3.startMs = mon + 4 * 24 * H; e3.endMs = e3.startMs + 24 * H; evs.add(e3);
        ICal.Event e4 = new ICal.Event(); e4.title = "Keegan Walmart next week";
        e4.startMs = mon + 7 * 24 * H + 16 * H; e4.endMs = e4.startMs + 5 * H; evs.add(e4);
        ICal.Event e5 = new ICal.Event(); e5.title = "Futsal";
        e5.startMs = mon + 30 * H; e5.endMs = e5.startMs + 2 * H; evs.add(e5);
        KeeganWork.Week wk = KeeganWork.thisWeek(
                KeeganWork.upcoming(evs, kk, mon - H), mon + 3 * 24 * H);
        // upcoming() from before Saturday keeps all matched; pay week = Sat+Mon+allday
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

        // ---- Keegan filter fix (v2.4.1): name keyword pulled dentist ----
        java.util.List<String> dk = KeeganWork.parseKeywords(KeeganWork.DEFAULT_KEYWORDS);
        check("v241 default walmart only", dk.size() == 1 && dk.get(0).equals("walmart"));
        check("v241 dentist excluded",
                !KeeganWork.matches("Keegan dentist appointment", "Bright Smiles", dk));
        check("v241 ortho excluded",
                !KeeganWork.matches("Keegan ortho", "", dk));
        check("v241 app shift included",
                KeeganWork.matches("Keegan \u2014 Walmart", "Walmart Pittsburgh Mills", dk));
        check("v241 walmart location included",
                KeeganWork.matches("Shift 4-10", "Walmart Pittsburgh Mills", dk));
        java.util.List<String> xk = KeeganWork.parseKeywords("Walmart, -dentist, -ortho");
        check("v241 exclusion veto",
                !KeeganWork.matches("Keegan Walmart dentist run", "", xk));
        check("v241 exclusion no false veto",
                KeeganWork.matches("Keegan \u2014 Walmart", "Walmart Pittsburgh Mills", xk));
        check("v241 exclusions-only gets default",
                KeeganWork.matches("Walmart shift", "",
                        KeeganWork.parseKeywords("-dentist"))
                && !KeeganWork.matches("Walmart dentist", "",
                        KeeganWork.parseKeywords("-dentist")));
        check("v241 migrate old default",
                "Walmart".equals(KeeganWork.migrateKeywords("Keegan, Walmart")));
        check("v241 migrate order/case/spacing",
                "Walmart".equals(KeeganWork.migrateKeywords(" walmart ,KEEGAN ")));
        check("v241 migrate keegan alone",
                "Walmart".equals(KeeganWork.migrateKeywords("Keegan")));
        check("v241 custom preserved",
                KeeganWork.migrateKeywords("Keegan, Walmart, shift") == null);
        check("v241 custom walmart+excl preserved",
                KeeganWork.migrateKeywords("Walmart, -dentist") == null);
        check("v241 null preserved", KeeganWork.migrateKeywords(null) == null);
        check("v241 blank preserved", KeeganWork.migrateKeywords("") == null);
        ICal.Event pend = new ICal.Event(); pend.pending = true;
        pend.title = "Keegan shift"; pend.location = "Pittsburgh Mills";
        check("v241 pending always shown", KeeganWork.isShift(pend, dk));
        ICal.Event dent = new ICal.Event();
        dent.title = "Keegan dentist"; dent.location = "Bright Smiles";
        check("v241 feed dentist not shift", !KeeganWork.isShift(dent, dk));


        // ---- Manual shift entry (v2.4.0) ----
        // wheel math
        check("wheel 12AM=0", ShiftEntry.toHour24(12, false) == 0);
        check("wheel 12PM=12", ShiftEntry.toHour24(12, true) == 12);
        check("wheel 4PM=16", ShiftEntry.toHour24(4, true) == 16);
        check("wheel 1AM=1", ShiftEntry.toHour24(1, false) == 1);
        check("wheel inverse 0", ShiftEntry.fromHour24(0)[0] == 12
                && ShiftEntry.fromHour24(0)[1] == 0);
        check("wheel inverse 13", ShiftEntry.fromHour24(13)[0] == 1
                && ShiftEntry.fromHour24(13)[1] == 1);
        check("wheel inverse 12", ShiftEntry.fromHour24(12)[0] == 12
                && ShiftEntry.fromHour24(12)[1] == 1);
        long day = KeeganWork.weekStartMs(System.currentTimeMillis()) + 5 * 24 * H;
        ShiftEntry.Times t1 = ShiftEntry.buildTimes(day, 4, 0, true, 10, 0, true);
        check("shift 4-10pm 6h", t1.error.length() == 0 && !t1.overnight
                && t1.endMs - t1.startMs == 6 * H);
        ShiftEntry.Times t2 = ShiftEntry.buildTimes(day, 10, 0, true, 6, 0, false);
        check("shift overnight 10pm-6am", t2.error.length() == 0 && t2.overnight
                && t2.endMs - t2.startMs == 8 * H);
        ShiftEntry.Times t3 = ShiftEntry.buildTimes(day, 4, 30, true, 12, 0, false);
        check("shift 4:30pm-midnight", t3.overnight
                && t3.endMs - t3.startMs == 7 * H + H / 2);
        ShiftEntry.Times t4 = ShiftEntry.buildTimes(day, 9, 0, false, 9, 0, false);
        check("shift equal wheels rejected", t4.error.length() > 0);
        ShiftEntry.Times t5 = ShiftEntry.buildTimes(day, 6, 0, false, 2, 0, false);
        check("shift 20h rejected", t5.error.length() > 0);
        check("summary overnight", ShiftEntry.summary(t2).contains("(next day)")
                && ShiftEntry.summary(t2).contains("8h"));
        check("summary plain", ShiftEntry.summary(t1).contains("6h")
                && !ShiftEntry.summary(t1).contains("next day"));
        // payload building
        String[][] ap = ShiftEntry.addParams("", t1.startMs, t1.endMs,
                " Walmart Pittsburgh Mills ", "", " kelly@example.com ", true);
        check("payload default title", ap[0][1].equals(ShiftEntry.DEFAULT_TITLE));
        check("payload iso start", ap[1][1].endsWith("Z") && ap[1][1].contains("T"));
        check("payload location trimmed", ap[3][1].equals("Walmart Pittsburgh Mills"));
        check("payload invite", ap[6][0].equals("inviteEmail")
                && ap[6][1].equals("kelly@example.com")
                && ap[7][1].equals("true"));
        String[][] dp = ShiftEntry.deleteParams("abc@google.com", "Keegan — Walmart",
                t1.startMs, "");
        check("delete payload id", dp[0][1].equals("abc@google.com")
                && dp[3][1].equals("") && dp[4][1].equals("true"));
        check("email sanity", ShiftEntry.looksLikeEmail("kelly@example.com")
                && !ShiftEntry.looksLikeEmail("kelly")
                && !ShiftEntry.looksLikeEmail("kelly@example")
                && !ShiftEntry.looksLikeEmail("a b@example.com")
                && !ShiftEntry.looksLikeEmail(null));
        // response parsing
        String addBody = "{\"ok\":true,\"eventId\":\"xyz123@google.com\","
                + "\"invited\":true,\"calendarName\":\"Matthew\"}";
        check("parse eventId", ShiftEntry.parseEventId(addBody).equals("xyz123@google.com"));
        check("parse calendarName", ShiftEntry.parseCalendarName(addBody).equals("Matthew"));
        check("parse eventId absent", ShiftEntry.parseEventId("{\"ok\":true}").equals("")
                && ShiftEntry.parseEventId(null).equals(""));
        check("unknown action detect",
                ShiftEntry.isUnknownAction("Unknown action: addShift")
                && !ShiftEntry.isUnknownAction("Bad token")
                && !ShiftEntry.isUnknownAction(null));
        // pending serialize/parse round-trip (tabs/newlines in fields)
        ShiftEntry.Pending pp1 = new ShiftEntry.Pending();
        pp1.title = "Keegan — Walmart"; pp1.location = "Walmart\tPittsburgh Mills";
        pp1.eventId = "xyz123@google.com";
        pp1.startMs = t1.startMs; pp1.endMs = t1.endMs;
        pp1.addedMs = System.currentTimeMillis();
        java.util.List<ShiftEntry.Pending> plist =
                new java.util.ArrayList<ShiftEntry.Pending>();
        plist.add(pp1);
        java.util.List<ShiftEntry.Pending> back =
                ShiftEntry.parse(ShiftEntry.serialize(plist));
        check("pending round-trip", back.size() == 1
                && back.get(0).title.equals(pp1.title)
                && back.get(0).location.equals(pp1.location)
                && back.get(0).eventId.equals(pp1.eventId)
                && back.get(0).startMs == pp1.startMs);
        check("pending parse junk", ShiftEntry.parse("garbage\n\t\t").isEmpty()
                && ShiftEntry.parse(null).isEmpty()
                && ShiftEntry.parse("").isEmpty());
        // dedupe: feed catches up -> pending merged out, pruned
        ICal.Event feedEv = new ICal.Event();
        feedEv.title = "keegan — walmart"; feedEv.startMs = t1.startMs;
        feedEv.endMs = t1.endMs;
        java.util.List<ICal.Event> feed = new java.util.ArrayList<ICal.Event>();
        feed.add(feedEv);
        check("pending in feed", ShiftEntry.inFeed(pp1, feed));
        check("merge dedupes", ShiftEntry.merge(feed, plist, 0).size() == 1);
        check("prune when in feed",
                ShiftEntry.prune(plist, feed, System.currentTimeMillis()).isEmpty());
        // different title same time does NOT swallow pending
        ICal.Event other = new ICal.Event();
        other.title = "Dragons Futsal practice"; other.startMs = t1.startMs;
        other.endMs = t1.endMs;
        java.util.List<ICal.Event> feed2 = new java.util.ArrayList<ICal.Event>();
        feed2.add(other);
        check("merge keeps pending vs other event",
                ShiftEntry.merge(feed2, plist, 0).size() == 2);
        ICal.Event mergedPending = ShiftEntry.merge(feed2, plist, 7).get(1);
        check("merged pending flagged", mergedPending.pending
                && mergedPending.eventId.equals("xyz123@google.com"));
        // prune rules: future shift added long ago kept; stale past dropped
        long nowMs = System.currentTimeMillis();
        ShiftEntry.Pending future = new ShiftEntry.Pending();
        future.startMs = nowMs + 20 * 24 * H; future.endMs = future.startMs + 6 * H;
        future.addedMs = nowMs - 10 * 24 * H;
        java.util.List<ShiftEntry.Pending> fl =
                new java.util.ArrayList<ShiftEntry.Pending>(); fl.add(future);
        check("prune keeps future shift",
                ShiftEntry.prune(fl, feed2, nowMs).size() == 1);
        ShiftEntry.Pending stale = new ShiftEntry.Pending();
        stale.startMs = nowMs - 2 * 24 * H; stale.endMs = stale.startMs + 6 * H;
        stale.addedMs = nowMs - 10 * 24 * H;
        java.util.List<ShiftEntry.Pending> sl =
                new java.util.ArrayList<ShiftEntry.Pending>(); sl.add(stale);
        check("prune drops stale past",
                ShiftEntry.prune(sl, feed2, nowMs).isEmpty());
        ShiftEntry.Pending recent = new ShiftEntry.Pending();
        recent.startMs = nowMs - 2 * 24 * H; recent.endMs = recent.startMs + 6 * H;
        recent.addedMs = nowMs - H;
        java.util.List<ShiftEntry.Pending> rl =
                new java.util.ArrayList<ShiftEntry.Pending>(); rl.add(recent);
        check("prune keeps recent past",
                ShiftEntry.prune(rl, feed2, nowMs).size() == 1);
        // tombstones
        String tomb = ShiftEntry.addTombstone("", "Keegan — Walmart",
                t1.startMs, nowMs);
        check("tombstone live", ShiftEntry.liveTombstones(tomb, nowMs).size() == 1);
        check("tombstone expires",
                ShiftEntry.liveTombstones(tomb, nowMs + 8 * 24 * H).isEmpty());
        ICal.Event resurfaced = new ICal.Event();
        resurfaced.title = "Keegan — Walmart"; resurfaced.startMs = t1.startMs;
        check("tombstone match", ShiftEntry.isTombstoned(resurfaced,
                ShiftEntry.liveTombstones(tomb, nowMs)));
        resurfaced.startMs = t1.startMs + H;
        check("tombstone no match other time", !ShiftEntry.isTombstoned(
                resurfaced, ShiftEntry.liveTombstones(tomb, nowMs)));
        String tomb2 = ShiftEntry.addTombstone(tomb, "Keegan — Walmart",
                t1.startMs + 24 * H, nowMs);
        check("tombstone accumulates",
                ShiftEntry.liveTombstones(tomb2, nowMs).size() == 2);

        // ---- v2.4.4 default shift location full address ----
        check("default location full address",
                ShiftEntry.DEFAULT_LOCATION.contains("2010 Village Center Dr")
                && ShiftEntry.DEFAULT_LOCATION.contains("Tarentum, PA 15084"));
        check("migrate old default",
                ShiftEntry.DEFAULT_LOCATION.equals(
                        ShiftEntry.migrateDefaultLocation("Walmart Pittsburgh Mills")));
        check("migrate old default case/spacing",
                ShiftEntry.DEFAULT_LOCATION.equals(
                        ShiftEntry.migrateDefaultLocation("  walmart   pittsburgh mills ")));
        check("migrate unset null", ShiftEntry.migrateDefaultLocation(null) == null);
        check("migrate custom preserved",
                ShiftEntry.migrateDefaultLocation("Walmart Greensburg") == null
                && ShiftEntry.migrateDefaultLocation(ShiftEntry.DEFAULT_LOCATION) == null
                && ShiftEntry.migrateDefaultLocation("") == null);
        ShiftEntry.Pending mig1 = new ShiftEntry.Pending();
        mig1.location = "Walmart Pittsburgh Mills";
        ShiftEntry.Pending mig2 = new ShiftEntry.Pending();
        mig2.location = "Somewhere else";
        java.util.List<ShiftEntry.Pending> migList =
                new java.util.ArrayList<ShiftEntry.Pending>();
        migList.add(mig1); migList.add(mig2);
        check("migrate pending locations",
                ShiftEntry.migratePendingLocations(migList) == 1
                && mig1.location.equals(ShiftEntry.DEFAULT_LOCATION)
                && mig2.location.equals("Somewhere else")
                && ShiftEntry.migratePendingLocations(migList) == 0
                && ShiftEntry.migratePendingLocations(null) == 0);
        check("default location street variant",
                DriveTime.streetAddressOnly(ShiftEntry.DEFAULT_LOCATION)
                        .equals("2010 Village Center Dr, Tarentum, PA 15084"));

        // ---- DinnerLink (v2.5.0 dinner -> Recipe Box) ----
        // New script: recipeId present on linked days only
        DinnerLink.Entry[] dl = DinnerLink.parse(
            "[{\"day\":\"Mon\",\"menu\":\"Tacos\",\"recipeId\":\"r-123\"},"
            + "{\"day\":\"Tue\",\"menu\":\"Leftovers\"},"
            + "{\"day\":\"Wed\",\"menu\":\"Chili\",\"recipeId\":\"\"},"
            + "{\"day\":\"Thu\",\"menu\":\"\",\"recipeId\":\"r-orphan\"},"
            + "{\"day\":\"Fri\",\"menu\":\"Pizza night\",\"recipeId\":42},"
            + "{\"day\":\"Sat\",\"menu\":\"Soup\",\"recipeId\":null},"
            + "{\"day\":\"Sun\",\"menu\":\"Roast\",\"recipe_id\":\"r-9\"}]");
        check("dinner linked id", dl[0].menu.equals("Tacos")
                && dl[0].recipeId.equals("r-123") && dl[0].hasRecipe());
        check("dinner no id field plain", dl[1].menu.equals("Leftovers")
                && dl[1].recipeId.equals("") && !dl[1].hasRecipe());
        check("dinner blank id plain", dl[2].recipeId.equals("")
                && !dl[2].hasRecipe());
        check("dinner orphan id dropped", dl[3].menu.equals("")
                && dl[3].recipeId.equals(""));
        check("dinner numeric id", dl[4].recipeId.equals("42")
                && dl[4].hasRecipe());
        check("dinner null id plain", dl[5].recipeId.equals(""));
        check("dinner recipe_id alias", dl[6].recipeId.equals("r-9"));
        // Old script payload (no recipeId anywhere) parses as before
        DinnerLink.Entry[] old = DinnerLink.parse(
            "[{\"day\":\"Mon\",\"menu\":\"Tacos\"},{\"day\":\"Sun\","
            + "\"menu\":\"Roast, potatoes\"}]");
        check("dinner old payload", old[0].menu.equals("Tacos")
                && old[0].recipeId.equals("") && old[6].menu.equals("Roast, potatoes")
                && old[3].menu.equals(""));
        // Escapes/commas/braces inside menu text, full day name, out of order
        DinnerLink.Entry[] esc = DinnerLink.parse(
            "[{\"day\":\"Friday\",\"menu\":\"Mac \\\"n\\\" cheese, {big}\","
            + "\"recipeId\":\"a/b\"},{\"day\":\"Mon\",\"menu\":\"Line\\nbreak\"}]");
        check("dinner escapes + full day", esc[4].menu.equals("Mac \"n\" cheese, {big}")
                && esc[4].recipeId.equals("a/b") && esc[0].menu.equals("Line\nbreak"));
        // Positional rows + missing/garbled input never throw
        DinnerLink.Entry[] pos = DinnerLink.parse(
            "[[\"Mon\",\"Tacos\",\"r-1\"],[\"Tue\",\"Salad\"]]");
        check("dinner positional rows", pos[0].recipeId.equals("r-1")
                && pos[1].menu.equals("Salad") && pos[1].recipeId.equals(""));
        check("dinner null input blank", DinnerLink.parse(null)[0].menu.equals(""));
        check("dinner garbled input blank",
                DinnerLink.parse("not json")[6].recipeId.equals(""));
        check("dinner empty array blank", DinnerLink.parse("[]")[2].menu.equals(""));
        // Edit rule: unchanged name preserves, changed/cleared drops
        check("edit unchanged preserves",
                DinnerLink.resolveRecipeId("Tacos", "r-123", "Tacos").equals("r-123"));
        check("edit whitespace-only preserves",
                DinnerLink.resolveRecipeId("Tacos", "r-123", "  Tacos ").equals("r-123"));
        check("edit changed clears",
                DinnerLink.resolveRecipeId("Tacos", "r-123", "Burritos").equals(""));
        check("edit cleared clears",
                DinnerLink.resolveRecipeId("Tacos", "r-123", "").equals(""));
        check("edit plain stays plain",
                DinnerLink.resolveRecipeId("Leftovers", "", "Leftovers").equals(""));
        check("edit case change clears",
                DinnerLink.resolveRecipeId("Tacos", "r-123", "tacos").equals(""));
        // Display + write params
        check("display linked has book",
                DinnerLink.displayText(dl[0]).contains("Tacos")
                && DinnerLink.displayText(dl[0]).contains("\uD83D\uDCD6"));
        check("display plain no book",
                DinnerLink.displayText(dl[1]).equals("Leftovers"));
        String[][] wp = DinnerLink.writeParams(0, "Tacos", "r-123");
        check("write params carry id", wp[0][1].equals("Mon")
                && wp[1][1].equals("Tacos") && wp[2][0].equals("recipeId")
                && wp[2][1].equals("r-123"));
        check("write params clear is empty",
                DinnerLink.writeParams(0, "Burritos", null)[2][1].equals(""));
        check("cleanId junk", DinnerLink.cleanId(" null ").equals("")
                && DinnerLink.cleanId(null).equals("")
                && DinnerLink.cleanId(" r-1 ").equals("r-1"));


        // ---- Multi-entry dinner days (v2.6.0) ----
        // New script payload: entries authoritative, menu joined,
        // recipeId = first LINKED entry (not necessarily the first).
        DinnerLink.Entry[] multiDay = DinnerLink.parse(
            "[{\"day\":\"Mon\",\"menu\":\"Spanish rice + Tacos\","
            + "\"recipeId\":\"r-1\",\"entries\":["
            + "{\"name\":\"Spanish rice\",\"recipeId\":\"\"},"
            + "{\"name\":\"Tacos\",\"recipeId\":\"r-1\"}]},"
            + "{\"day\":\"Tue\",\"menu\":\"\",\"recipeId\":\"\","
            + "\"entries\":[]},"
            + "{\"day\":\"Wed\",\"entries\":[{\"name\":\"Soup\","
            + "\"recipeId\":\"r-2\"},{\"name\":\"Bread\"}]}]");
        check("multiDay entries parsed", multiDay[0].entries.size() == 2
                && multiDay[0].entries.get(0).name.equals("Spanish rice")
                && !multiDay[0].entries.get(0).hasRecipe()
                && multiDay[0].entries.get(1).hasRecipe());
        check("multiDay joined menu + first linked id",
                multiDay[0].menu.equals("Spanish rice + Tacos")
                && multiDay[0].recipeId.equals("r-1") && multiDay[0].hasRecipe());
        check("multiDay empty day", multiDay[1].entries.isEmpty()
                && multiDay[1].menu.equals("") && multiDay[1].recipeId.equals(""));
        check("multiDay entries without menu field authoritative",
                multiDay[2].entries.size() == 2
                && multiDay[2].menu.equals("Soup + Bread")
                && multiDay[2].recipeId.equals("r-2"));
        // Hand-edited B (menu) disagrees with entries: B wins, ids by name
        DinnerLink.Entry[] hand = DinnerLink.parse(
            "[{\"day\":\"Mon\",\"menu\":\"Tacos + Guac\","
            + "\"recipeId\":\"r-1\",\"entries\":["
            + "{\"name\":\"Tacos\",\"recipeId\":\"r-1\"},"
            + "{\"name\":\"Spanish rice\",\"recipeId\":\"\"}]},"
            + "{\"day\":\"Tue\",\"menu\":\"\",\"recipeId\":\"r-9\","
            + "\"entries\":[{\"name\":\"Chili\",\"recipeId\":\"r-9\"}]},"
            + "{\"day\":\"Wed\",\"menu\":\"Burritos\","
            + "\"entries\":[{\"name\":\"Tacos\",\"recipeId\":\"r-1\"}]}]");
        check("hand-edit menu wins, link follows name",
                hand[0].entries.size() == 2
                && hand[0].entries.get(0).recipeId.equals("r-1")
                && hand[0].entries.get(1).name.equals("Guac")
                && hand[0].entries.get(1).recipeId.equals(""));
        check("hand-edit cleared menu clears day",
                hand[1].entries.isEmpty() && hand[1].recipeId.equals(""));
        check("hand-edit rename unlinks",
                hand[2].entries.size() == 1
                && hand[2].entries.get(0).name.equals("Burritos")
                && hand[2].entries.get(0).recipeId.equals(""));
        // Nested entry name/recipeId never shadow the row's own fields
        DinnerLink.Entry[] nested = DinnerLink.parse(
            "[{\"day\":\"Mon\",\"entries\":[{\"name\":\"Tacos\","
            + "\"recipeId\":\"r-1\"}]}]");
        check("nested name not read as menu",
                nested[0].menu.equals("Tacos")
                && nested[0].entries.size() == 1);
        // Stringified entries + aliases + numeric id + string item
        DinnerLink.Entry[] strEntries = DinnerLink.parse(
            "[{\"day\":\"Mon\",\"menu\":\"Stew + Bread\","
            + "\"entries\":\"[{\\\"menu\\\":\\\"Stew\\\","
            + "\\\"recipe_id\\\":42},\\\"Bread\\\"]\"}]");
        check("stringified entries parsed with aliases",
                strEntries[0].entries.size() == 2
                && strEntries[0].entries.get(0).recipeId.equals("42")
                && strEntries[0].entries.get(1).name.equals("Bread"));
        // Legacy fallback: linked menu with " + " stays ONE entry;
        // unlinked hand-typed " + " splits into manual entries.
        DinnerLink.Entry[] legacy = DinnerLink.parse(
            "[{\"day\":\"Mon\",\"menu\":\"Mac + cheese\","
            + "\"recipeId\":\"r-5\"},"
            + "{\"day\":\"Tue\",\"menu\":\"Soup + Salad\"},"
            + "{\"day\":\"Wed\",\"menu\":\"Pizza\"}]");
        check("legacy linked plus-name single entry",
                legacy[0].entries.size() == 1
                && legacy[0].entries.get(0).name.equals("Mac + cheese")
                && legacy[0].recipeId.equals("r-5"));
        check("legacy unlinked plus splits manual",
                legacy[1].entries.size() == 2
                && legacy[1].menu.equals("Soup + Salad")
                && legacy[1].recipeId.equals(""));
        check("legacy single plain", legacy[2].entries.size() == 1
                && legacy[2].entries.get(0).name.equals("Pizza"));
        // Positional row with entries JSON in column C
        DinnerLink.Entry[] posMulti = DinnerLink.parse(
            "[[\"Mon\",\"Tacos + Rice\","
            + "[{\"name\":\"Tacos\",\"recipeId\":\"r-1\"},"
            + "{\"name\":\"Rice\",\"recipeId\":\"\"}]]]");
        check("positional entries JSON", posMulti[0].entries.size() == 2
                && posMulti[0].recipeId.equals("r-1"));
        // entriesJson round-trip incl. quotes/backslash/newline/unicode
        java.util.List<DinnerLink.Item> tricky =
                new java.util.ArrayList<DinnerLink.Item>();
        tricky.add(new DinnerLink.Item("Mac \"n\" cheese \\ big", "r-\"1"));
        tricky.add(new DinnerLink.Item("Line\nbreak é", ""));
        String trickyJson = DinnerLink.entriesJson(tricky);
        java.util.List<DinnerLink.Item> trickyBack =
                DinnerLink.parseEntriesJson(trickyJson);
        check("entriesJson round-trip escapes",
                DinnerLink.sameEntries(tricky, trickyBack)
                && trickyBack.get(0).name.equals("Mac \"n\" cheese \\ big"));
        check("entriesJson empty", DinnerLink.entriesJson(
                new java.util.ArrayList<DinnerLink.Item>()).equals("[]")
                && DinnerLink.parseEntriesJson("[]").isEmpty());
        check("parseEntriesJson legacy id null",
                DinnerLink.parseEntriesJson("r-123") == null
                && DinnerLink.parseEntriesJson(null) == null
                && DinnerLink.parseEntriesJson("[not json") == null);
        check("parseEntriesJson drops blank/orphan",
                DinnerLink.parseEntriesJson(
                        "[{\"name\":\"\",\"recipeId\":\"r-x\"},"
                        + "{\"name\":\"Soup\"},42]").size() == 1);
        // Joined label / first id / display per item
        check("joinedLabel", DinnerLink.joinedLabel(tricky)
                .startsWith("Mac \"n\" cheese")
                && DinnerLink.joinedLabel(null).equals(""));
        check("firstRecipeId skips manual",
                DinnerLink.firstRecipeId(multiDay[0].entries).equals("r-1")
                && DinnerLink.firstRecipeId(legacy[1].entries).equals(""));
        check("display item linked book",
                DinnerLink.displayText(multiDay[0].entries.get(1))
                        .contains("\uD83D\uDCD6")
                && DinnerLink.displayText(multiDay[0].entries.get(0))
                        .equals("Spanish rice"));
        // Edit logic: add/delete/clear pure parts, input never mutated
        java.util.List<DinnerLink.Item> base =
                DinnerLink.copyEntries(multiDay[0].entries);
        java.util.List<DinnerLink.Item> added =
                DinnerLink.addManual(base, "  Guac ");
        check("edit add manual appends trimmed",
                added.size() == 3 && added.get(2).name.equals("Guac")
                && added.get(2).recipeId.equals("")
                && base.size() == 2);
        check("edit add blank no-op",
                DinnerLink.addManual(base, "   ").size() == 2
                && DinnerLink.addManual(base, null).size() == 2);
        java.util.List<DinnerLink.Item> removed =
                DinnerLink.removeAt(added, 1);
        check("edit delete linked entry",
                removed.size() == 2
                && DinnerLink.firstRecipeId(removed).equals("")
                && added.size() == 3);
        check("edit delete out-of-range no-op",
                DinnerLink.removeAt(base, 9).size() == 2
                && DinnerLink.removeAt(base, -1).size() == 2);
        check("edit clear via empty list",
                DinnerLink.entriesJson(
                        DinnerLink.removeAt(
                                DinnerLink.removeAt(base, 0), 0))
                        .equals("[]"));
        check("sameEntries", DinnerLink.sameEntries(base, multiDay[0].entries)
                && !DinnerLink.sameEntries(base, added)
                && DinnerLink.sameEntries(null, null));
        // Reconcile duplicate names consume ids once, case-insensitive
        java.util.List<DinnerLink.Item> dupes =
                new java.util.ArrayList<DinnerLink.Item>();
        dupes.add(new DinnerLink.Item("Tacos", "r-1"));
        dupes.add(new DinnerLink.Item("Tacos", "r-2"));
        java.util.List<DinnerLink.Item> dupesBack =
                DinnerLink.reconcile("tacos + Tacos + Tacos", dupes);
        check("reconcile duplicate names consume ids once",
                dupesBack.size() == 3
                && dupesBack.get(0).recipeId.equals("r-1")
                && dupesBack.get(1).recipeId.equals("r-2")
                && dupesBack.get(2).recipeId.equals(""));
        check("reconcile unchanged keeps entries",
                DinnerLink.sameEntries(
                        DinnerLink.reconcile("Tacos + Tacos", dupes), dupes));
        // Write params + demo data
        String[][] ep = DinnerLink.entriesWriteParams(4, added);
        check("entries write params", ep[0][1].equals("Fri")
                && ep[1][0].equals("entries")
                && DinnerLink.sameEntries(
                        DinnerLink.parseEntriesJson(ep[1][1]), added));
        java.util.List<DinnerLink.Item> demo = DinnerLink.demoEntries();
        check("demo multiDay-entry generic", demo.size() == 2
                && demo.get(0).hasRecipe() && !demo.get(1).hasRecipe()
                && DinnerLink.joinedLabel(demo).contains(" + "));

        // ---- Dinner notes + clear week logic (v2.6.1) ----
        DinnerLink.Entry[] noted = DinnerLink.parse(
                "[{\"day\":\"Mon\",\"menu\":\"Tacos + Rice\","
                + "\"recipeId\":\"r-1\",\"entries\":[{\"name\":\"Tacos\","
                + "\"recipeId\":\"r-1\"},{\"name\":\"Rice\",\"recipeId\":\"\"}],"
                + "\"notes\":\"Start rice at 5:30.\\nChicken is marinating.\"},"
                + "{\"day\":\"Tue\",\"menu\":\"Soup\",\"recipeId\":\"\","
                + "\"entries\":[{\"name\":\"Soup\",\"recipeId\":\"\"}]}]");
        check("notes parse + multiline kept",
                noted[0].notes.equals(
                        "Start rice at 5:30.\nChicken is marinating.")
                && noted[0].hasNotes() && noted[0].hasNotesField
                && noted[0].entries.size() == 2);
        check("notes absent (old script) flagged, not blank-clear",
                noted[1].notes.equals("") && !noted[1].hasNotes()
                && !noted[1].hasNotesField);
        DinnerLink.Entry[] notedNull = DinnerLink.parse(
                "[{\"day\":\"Wed\",\"menu\":\"\",\"entries\":[],"
                + "\"notes\":null},"
                + "{\"day\":\"Thu\",\"menu\":\"\",\"entries\":[],"
                + "\"notes\":\"  \"}]");
        check("notes null/blank read empty but field present",
                notedNull[2].notes.equals("") && notedNull[2].hasNotesField
                && notedNull[3].notes.equals("")
                && notedNull[3].hasNotesField);
        DinnerLink.Entry[] notedPos = DinnerLink.parse(
                "[[\"Fri\",\"Pizza\",\"\",\"Dough in fridge\"]]");
        check("notes positional 4th cell",
                notedPos[4].notes.equals("Dough in fridge")
                && notedPos[4].hasNotesField);
        check("cleanNotes trims outer, keeps lines, junk empty",
                DinnerLink.cleanNotes("  a\n b  ").equals("a\n b")
                && DinnerLink.cleanNotes(null).equals("")
                && DinnerLink.cleanNotes(" null ").equals("")
                && DinnerLink.cleanNotes("   ").equals(""));
        check("notesDisplayText marker only when present",
                DinnerLink.notesDisplayText("Warm tortillas")
                        .contains("Warm tortillas")
                && DinnerLink.notesDisplayText("Warm tortillas")
                        .contains("\uD83D\uDCDD")
                && DinnerLink.notesDisplayText("").equals("")
                && DinnerLink.notesDisplayText(null).equals(""));
        String[][] np = DinnerLink.notesWriteParams(0, "  hi\nthere ");
        check("notes write params",
                np[0][0].equals("day") && np[0][1].equals("Mon")
                && np[1][0].equals("notes")
                && np[1][1].equals("hi\nthere"));
        check("notes write params empty clears",
                DinnerLink.notesWriteParams(6, null)[0][1].equals("Sun")
                && DinnerLink.notesWriteParams(6, null)[1][1].equals(""));
        // Entry edits / CLEAR DAY must not disturb the note: the model
        // keeps notes beside entries, setEntries leaves it alone.
        DinnerLink.Entry noteDay = noted[0];
        noteDay.setEntries(DinnerLink.removeAt(noteDay.entries, 0));
        check("entry delete keeps notes",
                noteDay.entries.size() == 1
                && noteDay.notes.equals(
                        "Start rice at 5:30.\nChicken is marinating."));
        noteDay.setEntries(new java.util.ArrayList<DinnerLink.Item>());
        check("clear day entries keeps notes",
                noteDay.entries.isEmpty() && noteDay.menu.equals("")
                && noteDay.hasNotes());
        // A note can exist with no dishes; joined label stays blank.
        DinnerLink.Entry[] noteOnly = DinnerLink.parse(
                "[{\"day\":\"Sat\",\"menu\":\"\",\"recipeId\":\"\","
                + "\"entries\":[],\"notes\":\"Kelly cooking\"}]");
        check("note-only day parses",
                noteOnly[5].entries.isEmpty()
                && noteOnly[5].notes.equals("Kelly cooking"));


        // ---- SetupCode QR sharing (v2.8.0) ----
        // Cross-app fixture: independently produced (Python
        // base64.urlsafe_b64encode of compact JSON, padding stripped)
        // — Recipe Box must emit/accept this exact string.
        String demoUrl =
            "https://script.google.com/macros/s/EXAMPLE-DEPLOYMENT-ID/exec";
        String fixture = "fridgehub-setup-v1:eyJ2IjoxLCJ1cmwiOiJodHRwczovL3Nj"
            + "cmlwdC5nb29nbGUuY29tL21hY3Jvcy9zL0VYQU1QTEUtREVQTE9ZTUVOVC1JRC9l"
            + "eGVjIiwidG9rZW4iOiJkZW1vLXRva2VuLTQyIn0";
        check("setup encode matches cross-app fixture",
                SetupCode.encode(demoUrl, "demo-token-42").equals(fixture));
        SetupCode.Payload sp = SetupCode.decode(fixture);
        check("setup decode fixture url", sp.url.equals(demoUrl));
        check("setup decode fixture token", sp.token.equals("demo-token-42"));
        // Round-trip with characters needing JSON escapes + unicode.
        String trickyTok = "p\"a\\ss\nw\u00f6rd-\u2603";
        SetupCode.Payload rt2 = SetupCode.decode(
                SetupCode.encode(demoUrl, trickyTok));
        check("setup round-trip escapes/unicode",
                rt2.url.equals(demoUrl) && rt2.token.equals(trickyTok));
        // Optional fields (incl. nested) are ignored on import.
        String withExtra = "fridgehub-setup-v1:eyJ2IjoxLCJ1cmwiOiJodHRwczov"
            + "L3NjcmlwdC5nb29nbGUuY29tL21hY3Jvcy9zL0VYQU1QTEUvZXhlYyIsInRva2Vu"
            + "IjoiZGVtby10b2tlbi00MiIsIm5hbWUiOiJLaXRjaGVuIiwibmVzdGVkIjp7ImEi"
            + "OlsxLDJdfX0";
        SetupCode.Payload ex = SetupCode.decode(withExtra);
        check("setup optional fields ignored",
                ex.token.equals("demo-token-42")
                && ex.url.endsWith("/EXAMPLE/exec"));
        // Paste tolerance: surrounding message text + line wraps.
        SetupCode.Payload wrapped = SetupCode.decode(
                "here you go:\n" + fixture.substring(0, 40) + "\n"
                + fixture.substring(40) + "  (family only!)");
        check("setup paste wrap/surrounding text",
                wrapped.token.equals("demo-token-42"));
        // Padded Base64URL also accepted.
        check("setup padded b64 accepted",
                SetupCode.decode(fixture + "==").token
                        .equals("demo-token-42"));
        // Bad payloads all throw, and never echo the token.
        String[] badCodes = {
            "", "hello", "fridgehub-setup-v1:", "fridgehub-setup-v1:!!!",
            "fridgehub-setup-v1:aGVsbG8=", // base64 "hello", not JSON
            // {"v":2,...}
            "fridgehub-setup-v1:eyJ2IjoyLCJ1cmwiOiJodHRwczovL3NjcmlwdC5nb29nbGUuY29tL21hY3Jvcy9zL0VYQU1QTEUvZXhlYyIsInRva2VuIjoiZGVtby10b2tlbi00MiJ9",
            // {"v":1,"url":"https://x/exec"}  (no token)
            "fridgehub-setup-v1:eyJ2IjoxLCJ1cmwiOiJodHRwczovL3gvZXhlYyJ9",
            // {"v":1,"token":"demo-token-42"}  (no url)
            "fridgehub-setup-v1:eyJ2IjoxLCJ0b2tlbiI6ImRlbW8tdG9rZW4tNDIifQ",
            // {"v":1,"url":"http://x/exec","token":"t"}  (not https)
            "fridgehub-setup-v1:eyJ2IjoxLCJ1cmwiOiJodHRwOi8veC9leGVjIiwidG9rZW4iOiJ0In0",
            // {"v":1,"url":"https://x/dev","token":"t"}  (dev URL)
            "fridgehub-setup-v1:eyJ2IjoxLCJ1cmwiOiJodHRwczovL3gvZGV2IiwidG9rZW4iOiJ0In0",
        };
        for (int i = 0; i < badCodes.length; i++) {
            boolean threw2 = false, leaks = false;
            try { SetupCode.decode(badCodes[i]); }
            catch (Exception e) {
                threw2 = true;
                leaks = e.getMessage() != null
                        && e.getMessage().contains("demo-token-42");
            }
            check("setup bad payload " + i + " rejected, no leak",
                    threw2 && !leaks);
        }
        boolean encThrew = false;
        try { SetupCode.encode("", "x"); } catch (Exception e) { encThrew = true; }
        check("setup encode empty url rejected", encThrew);
        encThrew = false;
        try { SetupCode.encode(demoUrl, "  "); }
        catch (Exception e) { encThrew = true; }
        check("setup encode empty token rejected", encThrew);

        // ---- SetupCode cfg (v2.12.0 family config in QR) ----
        java.util.Map<String, String> cfgIn =
                new java.util.LinkedHashMap<String, String>();
        cfgIn.put("ical_url_0",
                "https://calendar.google.com/calendar/ical/DEMO/basic.ics");
        cfgIn.put("ical_label_0", "Family");
        cfgIn.put("lat", "40.56");
        cfgIn.put("ambient_api_key", "demo-ambient-key");
        cfgIn.put("home_address", "1 Demo St, New Kensington, PA");
        cfgIn.put("evil_pref", "should-be-dropped");
        cfgIn.put("lon", "   ");
        String cfgCode = SetupCode.encode(demoUrl, "demo-token-42", cfgIn);
        SetupCode.Payload cp = SetupCode.decode(cfgCode);
        check("cfg round-trip ical", cp.cfg != null
                && cp.cfg.get("ical_url_0").endsWith("basic.ics"));
        check("cfg round-trip label+lat+ambient+home", cp.cfg != null
                && "Family".equals(cp.cfg.get("ical_label_0"))
                && "40.56".equals(cp.cfg.get("lat"))
                && "demo-ambient-key".equals(cp.cfg.get("ambient_api_key"))
                && cp.cfg.get("home_address").contains("Demo St"));
        check("cfg unknown key dropped", cp.cfg != null
                && !cp.cfg.containsKey("evil_pref"));
        check("cfg blank value dropped", cp.cfg != null
                && !cp.cfg.containsKey("lon"));
        check("cfg code still carries url+token",
                cp.url.equals(demoUrl)
                && cp.token.equals("demo-token-42"));
        // No cfg -> old payload shape, cfg null (Recipe Box compat).
        check("no-cfg decode cfg null",
                SetupCode.decode(fixture).cfg == null);
        // Hand-built code with hostile cfg keys: only allowlist kept.
        String hostileJson = "{\"v\":1,\"url\":\"" + demoUrl
                + "\",\"token\":\"demo-token-42\",\"cfg\":{"
                + "\"script_token\":\"pwned\",\"lat\":\"1.5\","
                + "\"nested\":{\"x\":1},\"num\":42}}";
        String hostile = "fridgehub-setup-v1:" + java.util.Base64
                .getUrlEncoder().withoutPadding().encodeToString(
                hostileJson.getBytes("UTF-8"));
        SetupCode.Payload hp = SetupCode.decode(hostile);
        check("cfg hostile keys dropped, legit kept", hp.cfg != null
                && !hp.cfg.containsKey("script_token")
                && "1.5".equals(hp.cfg.get("lat"))
                && hp.cfg.size() == 1);
        check("cfg hostile token untouched",
                hp.token.equals("demo-token-42"));

        // QR bitmap round-trip on desktop: ZXing encode the setup
        // code to a matrix, render to luminance bytes, decode back
        // through the same reader path the camera scanner uses.
        java.util.Map<com.google.zxing.EncodeHintType, Object> qh =
                new java.util.EnumMap<com.google.zxing.EncodeHintType,
                        Object>(com.google.zxing.EncodeHintType.class);
        qh.put(com.google.zxing.EncodeHintType.CHARACTER_SET, "UTF-8");
        qh.put(com.google.zxing.EncodeHintType.ERROR_CORRECTION,
                com.google.zxing.qrcode.decoder.ErrorCorrectionLevel.M);
        qh.put(com.google.zxing.EncodeHintType.MARGIN, 2);
        com.google.zxing.common.BitMatrix matrix =
                new com.google.zxing.qrcode.QRCodeWriter().encode(
                        fixture, com.google.zxing.BarcodeFormat.QR_CODE,
                        512, 512, qh);
        byte[] lum = new byte[512 * 512];
        for (int y = 0; y < 512; y++)
            for (int x = 0; x < 512; x++)
                lum[y * 512 + x] = (byte) (matrix.get(x, y) ? 0 : 255);
        com.google.zxing.PlanarYUVLuminanceSource src =
                new com.google.zxing.PlanarYUVLuminanceSource(
                        lum, 512, 512, 0, 0, 512, 512, false);
        java.util.Map<com.google.zxing.DecodeHintType, Object> dh =
                new java.util.EnumMap<com.google.zxing.DecodeHintType,
                        Object>(com.google.zxing.DecodeHintType.class);
        dh.put(com.google.zxing.DecodeHintType.POSSIBLE_FORMATS,
                java.util.Collections.singletonList(
                        com.google.zxing.BarcodeFormat.QR_CODE));
        dh.put(com.google.zxing.DecodeHintType.TRY_HARDER, Boolean.TRUE);
        com.google.zxing.MultiFormatReader reader2 =
                new com.google.zxing.MultiFormatReader();
        reader2.setHints(dh);
        String scanned = reader2.decodeWithState(
                new com.google.zxing.BinaryBitmap(
                        new com.google.zxing.common.HybridBinarizer(src)))
                .getText();
        check("QR bitmap round-trip equals setup code",
                scanned.equals(fixture));
        check("QR scanned code imports",
                SetupCode.decode(scanned).token.equals("demo-token-42"));
        // v2.8.2 scanner path: QrCodes.decodeYuv (Recipe Box port)
        // over the same luminance plane + wrong-QR prefix check
        check("QrCodes.decodeYuv round-trip",
                fixture.equals(QrCodes.decodeYuv(lum, 512, 512)));
        check("QrCodes.decodeYuv blank frame null",
                QrCodes.decodeYuv(new byte[512 * 512], 512, 512) == null);
        check("QrCodes.decodeYuv bad args null",
                QrCodes.decodeYuv(null, 512, 512) == null
                && QrCodes.decodeYuv(lum, 0, 512) == null
                && QrCodes.decodeYuv(lum, 512, 9999) == null);
        check("looksLike setup code", SetupCode.looksLikeSetupCode(fixture));
        check("looksLike trims", SetupCode.looksLikeSetupCode("  " + fixture));
        check("looksLike rejects url",
                !SetupCode.looksLikeSetupCode("https://example.com"));
        check("looksLike rejects null/empty",
                !SetupCode.looksLikeSetupCode(null)
                && !SetupCode.looksLikeSetupCode(""));

        // ---- HA QR code (v2.13.1) ----
        String haCode = SetupCode.encodeHa(
                "http://10.0.0.156", "demo-ha-token", 20);
        SetupCode.HaPayload hap = SetupCode.decodeHa(haCode);
        check("HA code round-trip", hap.url.equals("http://10.0.0.156")
                && hap.token.equals("demo-ha-token")
                && hap.pollSec == 20);
        check("HA code prefix", SetupCode.looksLikeHaCode(haCode)
                && !SetupCode.looksLikeHaCode(fixture));
        check("HA poll clamped",
                SetupCode.decodeHa(SetupCode.encodeHa(
                        "http://10.0.0.156", "t", 9999)).pollSec == 300);
        String haHostileJson = "{\"v\":1,\"ha_url\":\"http://10.0.0.156\","
                + "\"ha_token\":\"demo\",\"ha_poll_sec\":15,"
                + "\"script_token\":\"pwned\",\"evil\":{\"x\":1}}";
        String haHostile = "fridgehub-ha-v1:" + java.util.Base64
                .getUrlEncoder().withoutPadding().encodeToString(
                haHostileJson.getBytes("UTF-8"));
        SetupCode.HaPayload hhp = SetupCode.decodeHa(haHostile);
        check("HA hostile fields dropped",
                hhp.token.equals("demo") && hhp.pollSec == 15);
        boolean haThrew = false;
        try { SetupCode.decodeHa(fixture); }
        catch (Exception e) { haThrew = true; }
        check("HA decode rejects setup code", haThrew);
        haThrew = false;
        try { SetupCode.encodeHa("ftp://x", "t", 15); }
        catch (Exception e) { haThrew = true; }
        check("HA encode rejects bad url", haThrew);
        // HA config also rides the family setup QR cfg allowlist.
        java.util.Map<String, String> haCfg =
                new java.util.LinkedHashMap<String, String>();
        haCfg.put("ha_url", "http://10.0.0.156");
        haCfg.put("ha_token", "demo-ha-token");
        haCfg.put("ha_poll_sec", "20");
        SetupCode.Payload hacp = SetupCode.decode(
                SetupCode.encode(demoUrl, "demo-token-42", haCfg));
        check("cfg carries HA config", hacp.cfg != null
                && "http://10.0.0.156".equals(hacp.cfg.get("ha_url"))
                && "demo-ha-token".equals(hacp.cfg.get("ha_token"))
                && "20".equals(hacp.cfg.get("ha_poll_sec")));
        // QR bitmap round-trip for the HA code through QrCodes.
        com.google.zxing.common.BitMatrix haMatrix =
                new com.google.zxing.qrcode.QRCodeWriter().encode(
                        haCode, com.google.zxing.BarcodeFormat.QR_CODE,
                        512, 512, qh);
        byte[] haLum = new byte[512 * 512];
        for (int y = 0; y < 512; y++)
            for (int x = 0; x < 512; x++)
                haLum[y * 512 + x] =
                        (byte) (haMatrix.get(x, y) ? 0 : 255);
        check("HA QR bitmap round-trip",
                haCode.equals(QrCodes.decodeYuv(haLum, 512, 512)));

        // ---- Responsive (v2.8.1 phone layout) ----
        check("resp Duet 1280 wide", !Responsive.narrow(1280));
        check("resp phone landscape 800 narrow", Responsive.narrow(800));
        check("resp phone portrait 400 compact", Responsive.compact(400));
        check("resp 800 not compact", !Responsive.compact(800));
        check("resp boundary 1000 wide", !Responsive.narrow(1000));
        check("resp boundary 999 narrow", Responsive.narrow(999));
        check("resp zero width safe", !Responsive.narrow(0) && !Responsive.compact(0));
        check("resp full keegan label", Responsive.tabLabel(1, false).equals("KEEGAN'S WORK"));
        check("resp short work label", Responsive.tabLabel(1, true).equals("WORK"));
        check("resp short weather label", Responsive.tabLabel(5, true).equals("WEATHER"));
        check("resp gear label both", Responsive.tabLabel(6, true).equals(Responsive.tabLabel(6, false)));
        check("resp bad idx empty", Responsive.tabLabel(99, true).equals(""));
        check("resp dinner Duet 4", Responsive.dinnerColumns(1280) == 4);
        check("resp dinner phone-land 3", Responsive.dinnerColumns(800) == 3);
        check("resp dinner large-portrait 2", Responsive.dinnerColumns(560) == 2);
        check("resp dinner small-portrait 1", Responsive.dinnerColumns(400) == 1);
        check("resp metrics portrait 2", Responsive.metricColumns(400) == 2);
        check("resp metrics wide 3", Responsive.metricColumns(1280) == 3);
        check("resp padding compact 12", Responsive.pagePaddingDp(400) == 12);
        check("resp padding wide 20", Responsive.pagePaddingDp(1280) == 20);
        // v2.8.2 IMPORT dialog buttons: stack below 600dp
        check("resp import stacked phone portrait",
                Responsive.importButtonsStacked(400));
        check("resp import stacked 599", Responsive.importButtonsStacked(599));
        check("resp import side-by-side 600",
                !Responsive.importButtonsStacked(600));
        check("resp import side-by-side Duet",
                !Responsive.importButtonsStacked(1280));
        check("resp import stacked unknown width",
                Responsive.importButtonsStacked(0));


        // ---- Duet B profile + sports season (v2.9.0) ----
        check("duet auto large landscape", Duet.useDuet("auto", 1280, 800));
        check("duet auto phone landscape no", !Duet.useDuet("auto", 800, 400));
        check("duet auto portrait no", !Duet.useDuet("auto", 800, 1280));
        check("duet forced duet phone", Duet.useDuet("duet", 400, 800));
        check("duet forced phone duet", !Duet.useDuet("phone", 1280, 800));
        check("duet clean pref junk", Duet.cleanPref("junk").equals("auto")
                && Duet.cleanPref(null).equals("auto"));
        long nowMsT = 1798000000000L, dayMsT = 86400000L;
        check("season live wins", Duet.seasonState(true, nowMsT + 90*dayMsT, 0, "", nowMsT) == Duet.LIVE);
        check("season next 21d in", Duet.seasonState(false, nowMsT + 21*dayMsT, 0, "Regular Season", nowMsT) == Duet.IN_SEASON);
        check("season next 22d regular off", Duet.seasonState(false, nowMsT + 22*dayMsT, 0, "Regular Season", nowMsT) == Duet.OFFSEASON);
        check("season last 7d in", Duet.seasonState(false, nowMsT + 90*dayMsT, nowMsT - 7*dayMsT, "", nowMsT) == Duet.IN_SEASON);
        check("season last 8d off", Duet.seasonState(false, nowMsT + 90*dayMsT, nowMsT - 8*dayMsT, "", nowMsT) == Duet.OFFSEASON);
        check("season spring 30d preseason", Duet.seasonState(false, nowMsT + 30*dayMsT, 0, "Spring Training", nowMsT) == Duet.PRESEASON);
        check("season preseason 46d off", Duet.seasonState(false, nowMsT + 46*dayMsT, 0, "Preseason", nowMsT) == Duet.OFFSEASON);
        check("season december pirates off", Duet.seasonState(false, nowMsT + 94*dayMsT, nowMsT - 80*dayMsT, "Regular Season", nowMsT) == Duet.OFFSEASON);
        check("cell chips cap", Duet.cellChips(5) == 2 && Duet.cellMore(5) == 3
                && Duet.cellChips(1) == 1 && Duet.cellMore(1) == 0);
        // Sports parser: live + final + future, score object form
        String espn = "{\"team\":{\"recordSummary\":\"18-11-5\",\"standingSummary\":\"2nd in Metropolitan Division\"},\"events\":["
            + "{\"date\":\"2026-12-19T00:00Z\",\"name\":\"Pittsburgh Penguins at Columbus Blue Jackets\",\"seasonType\":{\"name\":\"Regular Season\"},\"competitions\":[{\"status\":{\"type\":{\"state\":\"post\",\"shortDetail\":\"Final\"}},\"venue\":{\"fullName\":\"Nationwide Arena\"},\"competitors\":[{\"team\":{\"abbreviation\":\"CBJ\"},\"score\":{\"value\":2.0,\"displayValue\":\"2\"}},{\"team\":{\"abbreviation\":\"PIT\"},\"score\":{\"value\":4.0,\"displayValue\":\"4\"}}]}]},"
            + "{\"date\":\"2026-12-22T00:00Z\",\"name\":\"New York Rangers at Pittsburgh Penguins\",\"seasonType\":{\"name\":\"Regular Season\"},\"competitions\":[{\"status\":{\"type\":{\"state\":\"pre\"}},\"venue\":{\"fullName\":\"PPG Paints Arena\"},\"broadcasts\":[{\"media\":{\"shortName\":\"SportsNet Pittsburgh\"}}],\"competitors\":[{\"team\":{\"abbreviation\":\"PIT\"}},{\"team\":{\"abbreviation\":\"NYR\"}}]}]}]}";
        java.text.SimpleDateFormat isoT = new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm'Z'", java.util.Locale.US);
        isoT.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
        long dec21 = isoT.parse("2026-12-21T05:00Z").getTime();
        Sports.Team pens = Sports.parse(1, espn, dec21);
        check("sports record", pens.record.equals("18-11-5"));
        check("sports division standing", pens.division.equals("2nd in Metropolitan"));
        check("sports in season dec", pens.state == Duet.IN_SEASON);
        check("sports last score object", pens.lastLine.contains("CBJ 2") && pens.lastLine.contains("PIT 4"));
        check("sports next line abbr", pens.nextLine.contains("NYR @ PIT"));
        check("sports watch line", pens.watchLine.contains("SportsNet") && pens.watchLine.contains("PPG"));
        String liveJson = espn.replace("\"state\":\"pre\"", "\"state\":\"in\",\"shortDetail\":\"2nd Period\"");
        Sports.Team liveTeam = Sports.parse(1, liveJson, dec21);
        check("sports live state", liveTeam.state == Duet.LIVE);
        check("sports teams table", Sports.TEAMS.length == 3
                && Sports.TEAMS[0][4].contains("football/nfl/teams/pit")
                && Sports.TEAMS[1][4].contains("hockey/nhl/teams/pit")
                && Sports.TEAMS[2][4].contains("baseball/mlb/teams/pit"));

        // ---- v2.9.1 Duet photo fixes / v2.10.3 pay week ----
        // Keegan strip Saturday-first: Mon Dec 21 2026 sits in the
        // pay week Sat Dec 19 - Fri Dec 25.
        java.util.Calendar dc21 = java.util.Calendar.getInstance();
        dc21.clear(); dc21.set(2026, 11, 21, 12, 0); // Monday
        long ws21 = KeeganWork.weekStartMs(dc21.getTimeInMillis());
        java.util.Calendar chk = java.util.Calendar.getInstance();
        chk.setTimeInMillis(Duet.stripDayMs(ws21, 0, 0));
        check("strip w0c0 Sat Dec19", chk.get(java.util.Calendar.DAY_OF_MONTH) == 19
                && chk.get(java.util.Calendar.DAY_OF_WEEK) == java.util.Calendar.SATURDAY
                && Duet.dowSatFirst(0).equals("SAT"));
        chk.setTimeInMillis(Duet.stripDayMs(ws21, 0, 1));
        check("strip w0c1 Sun Dec20", chk.get(java.util.Calendar.DAY_OF_MONTH) == 20
                && chk.get(java.util.Calendar.DAY_OF_WEEK) == java.util.Calendar.SUNDAY
                && Duet.dowSatFirst(1).equals("SUN"));
        chk.setTimeInMillis(Duet.stripDayMs(ws21, 0, 2));
        check("strip w0c2 Mon Dec21 today", chk.get(java.util.Calendar.DAY_OF_MONTH) == 21
                && Duet.dowSatFirst(2).equals("MON"));
        chk.setTimeInMillis(Duet.stripDayMs(ws21, 0, 3));
        check("strip w0c3 Tue Dec22 shift", chk.get(java.util.Calendar.DAY_OF_MONTH) == 22
                && Duet.dowSatFirst(3).equals("TUE"));
        chk.setTimeInMillis(Duet.stripDayMs(ws21, 0, 4));
        check("strip w0c4 Wed Dec23 shift", chk.get(java.util.Calendar.DAY_OF_MONTH) == 23
                && Duet.dowSatFirst(4).equals("WED"));
        chk.setTimeInMillis(Duet.stripDayMs(ws21, 0, 6));
        check("strip w0c6 Fri Dec25", chk.get(java.util.Calendar.DAY_OF_MONTH) == 25
                && chk.get(java.util.Calendar.DAY_OF_WEEK) == java.util.Calendar.FRIDAY
                && Duet.dowSatFirst(6).equals("FRI"));
        chk.setTimeInMillis(Duet.stripDayMs(ws21, 1, 0));
        check("strip w1c0 Sat Dec26", chk.get(java.util.Calendar.DAY_OF_MONTH) == 26
                && chk.get(java.util.Calendar.DAY_OF_WEEK) == java.util.Calendar.SATURDAY);
        chk.setTimeInMillis(Duet.stripDayMs(ws21, 2, 0));
        check("strip w2c0 Sat Jan2", chk.get(java.util.Calendar.YEAR) == 2027
                && chk.get(java.util.Calendar.MONTH) == 0
                && chk.get(java.util.Calendar.DAY_OF_MONTH) == 2);
        chk.setTimeInMillis(Duet.stripDayMs(ws21, 2, 6));
        check("strip w2c6 Fri Jan8", chk.get(java.util.Calendar.YEAR) == 2027
                && chk.get(java.util.Calendar.MONTH) == 0
                && chk.get(java.util.Calendar.DAY_OF_MONTH) == 8
                && chk.get(java.util.Calendar.DAY_OF_WEEK) == java.util.Calendar.FRIDAY);
        // Pay-week boundaries: today Saturday / Friday / Sunday,
        // month + year edges (all noon local, DST-irrelevant).
        java.util.Calendar bc = java.util.Calendar.getInstance();
        bc.clear(); bc.set(2026, 11, 19, 12, 0); // Saturday
        chk.setTimeInMillis(KeeganWork.weekStartMs(bc.getTimeInMillis()));
        check("paywk today Sat starts today",
                chk.get(java.util.Calendar.DAY_OF_MONTH) == 19
                && chk.get(java.util.Calendar.HOUR_OF_DAY) == 0);
        bc.clear(); bc.set(2026, 11, 25, 12, 0); // Friday
        chk.setTimeInMillis(KeeganWork.weekStartMs(bc.getTimeInMillis()));
        check("paywk today Fri starts Sat Dec19",
                chk.get(java.util.Calendar.DAY_OF_MONTH) == 19);
        bc.clear(); bc.set(2026, 11, 20, 12, 0); // Sunday
        chk.setTimeInMillis(KeeganWork.weekStartMs(bc.getTimeInMillis()));
        check("paywk today Sun starts Sat Dec19",
                chk.get(java.util.Calendar.DAY_OF_MONTH) == 19);
        bc.clear(); bc.set(2027, 0, 1, 12, 0); // Friday, year edge
        chk.setTimeInMillis(KeeganWork.weekStartMs(bc.getTimeInMillis()));
        check("paywk Jan1 Fri starts Sat Dec26 2026",
                chk.get(java.util.Calendar.YEAR) == 2026
                && chk.get(java.util.Calendar.MONTH) == 11
                && chk.get(java.util.Calendar.DAY_OF_MONTH) == 26);
        bc.clear(); bc.set(2027, 0, 2, 12, 0); // Saturday, year edge
        chk.setTimeInMillis(KeeganWork.weekStartMs(bc.getTimeInMillis()));
        check("paywk Jan2 Sat starts itself",
                chk.get(java.util.Calendar.YEAR) == 2027
                && chk.get(java.util.Calendar.MONTH) == 0
                && chk.get(java.util.Calendar.DAY_OF_MONTH) == 2);
        bc.clear(); bc.set(2026, 9, 31, 12, 0); // Saturday, month edge
        chk.setTimeInMillis(KeeganWork.weekStartMs(bc.getTimeInMillis()));
        check("paywk Oct31 Sat starts itself",
                chk.get(java.util.Calendar.MONTH) == 9
                && chk.get(java.util.Calendar.DAY_OF_MONTH) == 31);
        bc.clear(); bc.set(2026, 10, 1, 12, 0); // Sunday Nov 1
        chk.setTimeInMillis(KeeganWork.weekStartMs(bc.getTimeInMillis()));
        check("paywk Nov1 Sun starts Sat Oct31",
                chk.get(java.util.Calendar.MONTH) == 9
                && chk.get(java.util.Calendar.DAY_OF_MONTH) == 31);
        // Pay-week total: Fri Dec 18 + Sat Dec 26 excluded,
        // Sat Dec 19 + Tue Dec 22 + Fri Dec 25 included (now Dec 21).
        java.util.List<ICal.Event> pw = new java.util.ArrayList<ICal.Event>();
        int[] pwDays = {18, 19, 22, 25, 26};
        for (int d : pwDays) {
            java.util.Calendar sc = java.util.Calendar.getInstance();
            sc.clear(); sc.set(2026, 11, d, 16, 30);
            ICal.Event se = new ICal.Event(); se.title = "Keegan \u2014 Walmart";
            se.startMs = sc.getTimeInMillis();
            se.endMs = se.startMs + 11 * 1800000L; // 5.5h
            pw.add(se);
        }
        KeeganWork.Week pww = KeeganWork.thisWeek(pw, dc21.getTimeInMillis());
        check("paywk total shifts Sat-Fri only", pww.shifts == 3);
        check("paywk total hours 16.5", pww.hours == 16.5);
        // v2.12.1 paid hours: minus 1.0h lunch per timed shift.
        check("paywk paid hours 13.5", pww.paidHours == 13.5);
        java.util.List<ICal.Event> shortPw =
                new java.util.ArrayList<ICal.Event>();
        java.util.Calendar sc2 = java.util.Calendar.getInstance();
        sc2.clear(); sc2.set(2026, 11, 22, 16, 30);
        ICal.Event shortShift = new ICal.Event();
        shortShift.title = "Keegan \u2014 Walmart";
        shortShift.startMs = sc2.getTimeInMillis();
        shortShift.endMs = shortShift.startMs + 1800000L; // 0.5h
        shortPw.add(shortShift);
        ICal.Event allDayShift = new ICal.Event();
        allDayShift.title = "Keegan \u2014 Walmart";
        allDayShift.allDay = true;
        allDayShift.startMs = sc2.getTimeInMillis();
        allDayShift.endMs = allDayShift.startMs + 86400000L;
        shortPw.add(allDayShift);
        KeeganWork.Week sw = KeeganWork.thisWeek(shortPw,
                dc21.getTimeInMillis());
        check("paid short shift floors at 0", sw.paidHours == 0);
        check("paid all-day deducts nothing", sw.hours == 0.5
                && sw.shifts == 2);
        check("clean shop parens", Duet.cleanShopTitle("3 cups flour ((360g))")
                .equals("3 cups flour (360g)"));
        check("clean shop null", Duet.cleanShopTitle(null).equals(""));
        check("shop suffix recipe box dropped",
                Duet.shopSuffix("Recipe Box").equals(""));
        check("shop suffix person kept",
                Duet.shopSuffix("Kelly").contains("Kelly"));
        check("short wx overcast", Duet.shortWx("\u2601 Overcast").equals("Cloudy"));
        check("short wx showers", Duet.shortWx("\uD83C\uDF26 Showers").equals("Showers"));
        check("short wx partly", Duet.shortWx("Partly cloudy").equals("Partly"));
        check("duet tab combined label",
                Responsive.duetTabLabel(3).equals("DINNER + SHOPPING"));
        check("duet tab shop hidden", !Responsive.duetTabVisible(4)
                && Responsive.duetTabVisible(3) && Responsive.duetTabVisible(5));
        check("duet tab weights", Responsive.duetTabWeight(3) > 1f
                && Responsive.duetTabWeight(5) > 1f
                && Responsive.duetTabWeight(6) < 1f);
        check("phone tabs unchanged", Responsive.tabLabel(3, false).equals("DINNER")
                && Responsive.tabLabel(4, false).equals("SHOPPING"));
        check("standing shorten", Sports.shortenStanding("3rd in NL Central")
                .equals("3rd in NL Central")
                && Sports.shortenStanding("7th in Metropolitan Division")
                        .equals("7th in Metropolitan"));
        check("sports last line short", pens.lastLine.contains("CBJ 2")
                && !pens.lastLine.contains("Columbus"));


        // ---- v2.10.0 ticker ----
        check("ticker leagues NFL MLB NBA no NHL",
                Ticker.LEAGUES.length == 3
                && Ticker.LEAGUES[0][0].equals("NFL")
                && Ticker.LEAGUES[1][0].equals("MLB")
                && Ticker.LEAGUES[2][0].equals("NBA")
                && Ticker.LEAGUES[0][1].contains("football/nfl/scoreboard")
                && Ticker.LEAGUES[1][1].contains("baseball/mlb/scoreboard")
                && Ticker.LEAGUES[2][1].contains("basketball/nba/scoreboard"));
        check("ticker feeds tags", Ticker.FEEDS.length == 3
                && Ticker.FEEDS[0][0].equals("WORLD")
                && Ticker.FEEDS[1][0].equals("US")
                && Ticker.FEEDS[2][0].equals("PGH")
                && Ticker.FEEDS[2][1].contains("wtae.com/local-news"));
        // Scoreboard fixture mirroring verified ESPN shape
        // (home first, homeAway, score string + object forms).
        String board = "{\"events\":["
            + "{\"date\":\"2026-12-21T20:00Z\",\"competitions\":[{"
            + "\"status\":{\"period\":4,\"displayClock\":\"2:31\","
            + "\"type\":{\"state\":\"in\",\"shortDetail\":\"4th Quarter\"}},"
            + "\"competitors\":["
            + "{\"homeAway\":\"home\",\"team\":{\"abbreviation\":\"PIT\"},\"score\":\"13\"},"
            + "{\"homeAway\":\"away\",\"team\":{\"abbreviation\":\"CAR\"},\"score\":{\"value\":17.0,\"displayValue\":\"17\"}}]}]},"
            + "{\"date\":\"2026-12-21T18:00Z\",\"competitions\":[{"
            + "\"status\":{\"period\":4,\"displayClock\":\"0:00\","
            + "\"type\":{\"state\":\"post\",\"shortDetail\":\"Final\"}},"
            + "\"competitors\":["
            + "{\"homeAway\":\"home\",\"team\":{\"abbreviation\":\"BUF\"},\"score\":\"34\"},"
            + "{\"homeAway\":\"away\",\"team\":{\"abbreviation\":\"CHI\"},\"score\":\"28\"}]}]},"
            + "{\"date\":\"2026-12-22T01:15Z\",\"competitions\":[{"
            + "\"status\":{\"period\":0,\"displayClock\":\"0:00\","
            + "\"type\":{\"state\":\"pre\",\"shortDetail\":\"12/21 - 8:15 PM EST\"}},"
            + "\"competitors\":["
            + "{\"homeAway\":\"home\",\"team\":{\"abbreviation\":\"KC\"},\"score\":\"0\"},"
            + "{\"homeAway\":\"away\",\"team\":{\"abbreviation\":\"NE\"},\"score\":\"0\"}]}]}]}";
        java.util.List<Ticker.Game> tg = Ticker.parseScoreboard("NFL", board);
        check("ticker board parse 3", tg.size() == 3);
        check("ticker live format", Ticker.formatLive(tg.get(0))
                .equals("NFL CAR 17 @ PIT 13 Q4 2:31"));
        check("ticker anyLive", Ticker.anyLive(tg));
        long dec21pm = isoT.parse("2026-12-21T21:00Z").getTime();
        java.util.List<String> liveSegs = Ticker.scoreSegments(tg, dec21pm);
        check("ticker live segments only live", liveSegs.size() == 1
                && liveSegs.get(0).contains("CAR 17"));
        // No live: today's final + next within 7d
        String board2 = board.replace("\"state\":\"in\"", "\"state\":\"post\"");
        java.util.List<Ticker.Game> tg2 = Ticker.parseScoreboard("NFL", board2);
        java.util.List<String> seg2 = Ticker.scoreSegments(tg2, dec21pm);
        check("ticker final+next", seg2.size() == 3
                && seg2.get(0).startsWith("FINAL NFL")
                && seg2.get(2).startsWith("NEXT NFL NE @ KC"));
        // MLB live inning detail + NBA OT
        Ticker.Game mlb = new Ticker.Game();
        mlb.league = "MLB"; mlb.state = "in"; mlb.away = "TOR";
        mlb.home = "PIT"; mlb.awayScore = "3"; mlb.homeScore = "5";
        mlb.detail = "Top 7th"; mlb.period = 7;
        check("ticker mlb inning", Ticker.formatLive(mlb)
                .equals("MLB TOR 3 @ PIT 5 Top 7th"));
        Ticker.Game nba = new Ticker.Game();
        nba.league = "NBA"; nba.state = "in"; nba.away = "PHI";
        nba.home = "CHA"; nba.awayScore = "101"; nba.homeScore = "99";
        nba.period = 5; nba.clock = "1:12"; nba.detail = "OT";
        check("ticker nba OT", Ticker.formatLive(nba)
                .equals("NBA PHI 101 @ CHA 99 OT 1:12"));
        Ticker.Game half = new Ticker.Game();
        half.league = "NFL"; half.state = "in"; half.away = "NE";
        half.home = "KC"; half.awayScore = "7"; half.homeScore = "10";
        half.period = 2; half.clock = "0:00"; half.detail = "Halftime";
        check("ticker halftime detail", Ticker.formatLive(half)
                .contains("Halftime"));
        // Far-future pre excluded (MLB February in December)
        Ticker.Game feb = new Ticker.Game();
        feb.league = "MLB"; feb.state = "pre"; feb.away = "TOR";
        feb.home = "PIT"; feb.dateMs = dec21pm + 60L * 86400000L;
        java.util.List<Ticker.Game> febList =
                new java.util.ArrayList<Ticker.Game>();
        febList.add(feb);
        check("ticker far future excluded",
                Ticker.scoreSegments(febList, dec21pm).isEmpty());
        check("ticker empty board",
                Ticker.parseScoreboard("NBA", "{\"events\":[]}").isEmpty());
        // RSS: CDATA, entities, tags, dedupe, cap
        String rss = "<?xml version=\"1.0\"?><rss><channel>"
            + "<title>Channel Title Not Item</title>"
            + "<item><title><![CDATA[Storm &amp; snow hits Pittsburgh]]></title></item>"
            + "<item><title>Mayor&#039;s plan &quot;approved&quot; &#8212; details</title></item>"
            + "<item><title>Storm &amp; snow hits Pittsburgh</title></item>"
            + "<item><title>Short</title></item>"
            + "<item><title><b>Tagged</b> headline here now</title></item>"
            + "</channel></rss>";
        java.util.List<String> heads = Ticker.parseRss(rss, 8);
        check("rss cdata+entity+dedupe", heads.size() == 3
                && heads.get(0).equals("Storm & snow hits Pittsburgh")
                && heads.get(1).contains("Mayor's plan \"approved\" —")
                && heads.get(2).equals("Tagged headline here now"));
        check("rss cap", Ticker.parseRss(rss, 1).size() == 1);
        check("rss empty", Ticker.parseRss("", 8).isEmpty()
                && Ticker.parseRss(null, 8).isEmpty()
                && Ticker.parseRss("<html>nope</html>", 8).isEmpty());
        StringBuilder longH = new StringBuilder();
        for (int i = 0; i < 40; i++) longH.append("word ");
        check("headline capped", Ticker.cleanHeadline(longH.toString())
                .length() <= Ticker.MAX_HEADLINE);
        check("entity hex", Ticker.cleanHeadline("It&#x2019;s fine today")
                .equals("It\u2019s fine today"));
        // News interleave WORLD/US/PGH
        java.util.List<java.util.List<String>> perFeed =
                new java.util.ArrayList<java.util.List<String>>();
        perFeed.add(java.util.Arrays.asList("World one headline", "World two headline"));
        perFeed.add(java.util.Arrays.asList("US one headline"));
        perFeed.add(java.util.Arrays.asList("Pittsburgh one headline", "Pittsburgh two headline"));
        java.util.List<String> news = Ticker.newsSegments(perFeed);
        check("news interleave tags", news.size() == 5
                && news.get(0).startsWith("WORLD")
                && news.get(1).startsWith("US")
                && news.get(2).startsWith("PGH")
                && news.get(3).startsWith("WORLD")
                && news.get(4).startsWith("PGH"));


        // NWS alerts (official api.weather.gov, verified live
        // Dec 21 2026: PAC003+P AC129, zero active then)
        check("alert url counties", Ticker.ALERT_URL.contains("PAC003")
                && Ticker.ALERT_URL.contains("PAC129")
                && Ticker.ALERT_URL.contains("api.weather.gov"));
        check("nws zero alerts empty", Ticker.parseNwsAlerts(
                "{\"type\":\"FeatureCollection\",\"features\":[]}").isEmpty());
        String nws = "{\"features\":[{\"properties\":{"
            + "\"event\":\"Winter Storm Warning\","
            + "\"areaDesc\":\"Allegheny; Westmoreland\","
            + "\"severity\":\"Severe\","
            + "\"expires\":\"2026-12-22T06:00:00-05:00\"}},"
            + "{\"properties\":{\"event\":\"Winter Storm Warning\","
            + "\"areaDesc\":\"Allegheny; Westmoreland\","
            + "\"expires\":\"2026-12-22T06:00:00-05:00\"}}]}";
        java.util.List<String> alerts = Ticker.parseNwsAlerts(nws);
        check("nws alert segment dedupe", alerts.size() == 1
                && alerts.get(0).startsWith("ALERT Winter Storm Warning")
                && alerts.get(0).contains("Allegheny, Westmoreland")
                && alerts.get(0).contains("until Tue 6:00 AM"));
        java.util.List<String> withAlerts =
                Ticker.newsSegments(perFeed, alerts);
        check("alerts first in news row", withAlerts.size() == 6
                && withAlerts.get(0).startsWith("ALERT")
                && withAlerts.get(1).startsWith("WORLD"));

        // ---- v2.10.1 Duet height budget ----
        // Duet logical window 1080x675 (Matthew's display setting)
        check("content h ticker on 675", Duet.contentHeightDp(675, true) == 515);
        check("content h ticker off 675", Duet.contentHeightDp(675, false) == 591);
        check("cell fits 2 chips ticker on", Duet.cellFits(675, true, 2));
        check("cell fits 2+more ticker on", Duet.cellFits(675, true, 5));
        check("cell fits 2+more ticker off", Duet.cellFits(675, false, 5));
        check("cell fits empty ticker on", Duet.cellFits(675, true, 0));
        check("cell fits taller window", Duet.cellFits(800, true, 5));
        check("row grows ticker off", Duet.calendarRowDp(675, false)
                > Duet.calendarRowDp(675, true));


        // ---- v2.11.0 screensaver pure logic + real fixtures ----
        check("saver clean style", Screensaver.cleanStyle("radar").equals("radar")
                && Screensaver.cleanStyle("junk").equals("minimal")
                && Screensaver.cleanStyle(null).equals("minimal"));
        check("saver timeout clean", Screensaver.cleanTimeoutMin(2) == 2
                && Screensaver.cleanTimeoutMin(3) == 2
                && Screensaver.cleanTimeoutMin(10) == 10);
        check("saver radar miles clean", Screensaver.cleanRadarMiles(100) == 100
                && Screensaver.cleanRadarMiles(60) == 100);
        check("saver rotate", Screensaver.rotateStyleAt(0).equals("minimal")
                && Screensaver.rotateStyleAt(60000).equals("splitflap")
                && Screensaver.rotateStyleAt(60000L * 8).equals("minimal"));
        check("word 12:07", Screensaver.wordClockPhrase(0, 7)
                .equals("IT IS FIVE MINUTES PAST TWELVE"));
        check("word 12:00", Screensaver.wordClockPhrase(12, 0)
                .equals("IT IS TWELVE O'CLOCK"));
        check("word 3:15", Screensaver.wordClockPhrase(15, 15)
                .equals("IT IS QUARTER PAST THREE"));
        check("word 3:30", Screensaver.wordClockPhrase(3, 30)
                .equals("IT IS HALF PAST THREE"));
        check("word 3:45", Screensaver.wordClockPhrase(3, 45)
                .equals("IT IS QUARTER TO FOUR"));
        check("word 11:55", Screensaver.wordClockPhrase(23, 55)
                .equals("IT IS FIVE MINUTES TO TWELVE"));
        check("word 10:10", Screensaver.wordClockPhrase(10, 10)
                .equals("IT IS TEN MINUTES PAST TEN"));
        check("word 5:25", Screensaver.wordClockPhrase(5, 25)
                .equals("IT IS TWENTY FIVE MINUTES PAST FIVE"));
        check("miles nm", Math.abs(Screensaver.milesToNm(100) - 86.9) < 0.2);
        double[] xy = Screensaver.radarXY(43.45, 0, 86.9);
        check("radar xy north", Math.abs(xy[0]) < 0.01 && Math.abs(xy[1] + 0.5) < 0.01);
        xy = Screensaver.radarXY(86.9, 90, 86.9);
        check("radar xy east edge", Math.abs(xy[0] - 1) < 0.01 && Math.abs(xy[1]) < 0.01);
        check("adsb url", Screensaver.adsbUrl(40.56, -79.76, 100)
                .equals("https://api.adsb.lol/v2/point/40.5600/-79.7600/87"));
        // Real adsb.lol payload (Dec 22, 2026): alt_baro number + "ground"
        String adsb = new String(java.nio.file.Files.readAllBytes(
                java.nio.file.Paths.get("tests/fixtures/adsb.json")), "UTF-8");
        java.util.List<Screensaver.Aircraft> ac = Screensaver.parseAdsb(adsb);
        check("adsb real count", ac.size() > 5);
        check("adsb sorted by dst", ac.get(0).dstNm <= ac.get(ac.size() - 1).dstNm);
        boolean sawGround = false, sawAlt = false;
        for (Screensaver.Aircraft a : ac) {
            if (a.ground) sawGround = true;
            if (!Double.isNaN(a.altFt) && a.altFt > 1000) sawAlt = true;
            check("adsb label sane", !a.label().contains("NaN")
                    && !a.label().contains("{"));
        }
        check("adsb ground string handled", sawGround);
        check("adsb numeric alt handled", sawAlt);
        check("adsb empty", Screensaver.parseAdsb("{\"ac\":[]}").isEmpty());
        // Real ISS payload
        String issBody = new String(java.nio.file.Files.readAllBytes(
                java.nio.file.Paths.get("tests/fixtures/iss.json")), "UTF-8");
        Screensaver.Iss iss = Screensaver.parseIss(issBody);
        check("iss real lat/lon", iss.lat >= -52 && iss.lat <= 52
                && iss.lon >= -180 && iss.lon <= 180);
        check("iss real alt/vel", iss.altMiles() > 200 && iss.altMiles() < 320
                && iss.velMph() > 15000 && iss.velMph() < 19000);
        check("haversine pgh-nk", Screensaver.haversineMiles(
                40.56, -79.76, 40.44, -79.99) > 12
                && Screensaver.haversineMiles(40.56, -79.76, 40.44, -79.99) < 18);
        check("bearing west", Screensaver.compass(Screensaver.bearingDeg(
                40.56, -79.76, 40.44, -79.99)).equals("SW")
                || Screensaver.compass(Screensaver.bearingDeg(
                40.56, -79.76, 40.44, -79.99)).equals("W"));
        // Real RainViewer payload + tile math
        String rv = new String(java.nio.file.Files.readAllBytes(
                java.nio.file.Paths.get("tests/fixtures/rainviewer.json")), "UTF-8");
        Screensaver.RainFrame frame = Screensaver.parseRainViewer(rv);
        check("rainviewer real frame", frame != null
                && frame.host.startsWith("https://")
                && frame.path.startsWith("/v2/radar/")
                && frame.timeSec > 1700000000L);
        double[] txy = Screensaver.tileXY(40.56, -79.76, 7);
        check("tile xy nk z7", (int) txy[0] == 35 && (int) txy[1] == 48);
        check("rain tile url", Screensaver.rainTileUrl(frame,
                Screensaver.RAIN_ZOOM, 35, 48)
                .equals(frame.host + frame.path + "/512/7/35/48/2/1_1.png"));
        check("rainviewer empty", Screensaver.parseRainViewer(
                "{\"host\":\"h\",\"radar\":{\"past\":[]}}") == null);
        // Constellation: Polaris altitude ~= latitude, any time
        long noon = 1797901200000L;
        double[] pol = Screensaver.altAz(2.530, 89.26, 40.56, -79.76, noon);
        check("polaris alt ~ lat", Math.abs(pol[0] - 40.56) < 1.5);
        check("gmst range", Screensaver.gmstHours(noon) >= 0
                && Screensaver.gmstHours(noon) < 24);
        // Sun-ish sanity: Sirius transits south in winter evening;
        // just verify altAz stays in range for all bright stars.
        boolean rangeOk = true;
        for (Screensaver.Star star : Screensaver.BRIGHT_STARS) {
            double[] aa = Screensaver.altAz(star.raH, star.decDeg,
                    40.56, -79.76, noon);
            if (aa[0] < -90 || aa[0] > 90 || aa[1] < 0 || aa[1] >= 360)
                rangeOk = false;
        }
        check("altaz ranges", rangeOk);
        // Game Mode vs real ESPN payloads (Dec 22, 2026):
        // NFL PIT post (not live), NHL live game is not PIT,
        // MLB PIT pre -> all must return null (no fake live).
        String nfl = new String(java.nio.file.Files.readAllBytes(
                java.nio.file.Paths.get("tests/fixtures/espn-nfl.json")), "UTF-8");
        check("game nfl pit not live", Screensaver.parsePitLive(0, nfl) == null);
        String nhl = new String(java.nio.file.Files.readAllBytes(
                java.nio.file.Paths.get("tests/fixtures/espn-nhl.json")), "UTF-8");
        check("game nhl live non-pit ignored",
                Screensaver.parsePitLive(1, nhl) == null);
        String mlbBody = new String(java.nio.file.Files.readAllBytes(
                java.nio.file.Paths.get("tests/fixtures/espn-mlb.json")), "UTF-8");
        check("game mlb pit pre not live", Screensaver.parsePitLive(2, mlbBody) == null);
        // Synthetic live PIT NFL (score as object form, situation)
        String liveNfl = "{\"events\":[{\"id\":\"999\",\"competitions\":[{"
            + "\"status\":{\"period\":4,\"displayClock\":\"2:14\",\"type\":"
            + "{\"state\":\"in\",\"shortDetail\":\"Q4 2:14\"}},"
            + "\"situation\":{\"downDistanceText\":\"2nd & 7\","
            + "\"possessionText\":\"PIT ball at HOU 38\"},"
            + "\"competitors\":["
            + "{\"homeAway\":\"home\",\"score\":{\"value\":17,\"displayValue\":\"17\"},"
            + "\"team\":{\"abbreviation\":\"HOU\"}},"
            + "{\"homeAway\":\"away\",\"score\":\"24\","
            + "\"team\":{\"abbreviation\":\"PIT\"}}]}]}]}";
        Screensaver.LiveGame g = Screensaver.parsePitLive(0, liveNfl);
        check("game live pit parsed", g != null && g.pitScore().equals("24")
                && g.oppAbbr().equals("HOU") && g.oppScore().equals("17")
                && !g.pitHome && g.periodLabel().equals("Q4")
                && g.clock.equals("2:14"));
        check("game situation nfl", g != null
                && g.situation.contains("2nd & 7")
                && g.situation.contains("HOU 38"));
        // Real NFL summary: drives plays + winprobability
        String nflSum = new String(java.nio.file.Files.readAllBytes(
                java.nio.file.Paths.get("tests/fixtures/espn-nfl-summary.json")), "UTF-8");
        Screensaver.applySummary(g, nflSum);
        check("game summary plays last3", g.plays.size() == 3
                && !g.plays.get(0).contains("END GAME"));
        check("game winprob pit away", g.pitWinPct >= 0 && g.pitWinPct <= 100);
        // Real NHL summary plays shape on a synthetic PIT game
        Screensaver.LiveGame hg = new Screensaver.LiveGame();
        hg.league = "NHL"; hg.pitHome = true; hg.period = 3;
        check("game nhl period label", hg.periodLabel().equals("3RD"));
        String nhlSum = new String(java.nio.file.Files.readAllBytes(
                java.nio.file.Paths.get("tests/fixtures/espn-nhl-summary.json")), "UTF-8");
        Screensaver.applySummary(hg, nhlSum);
        check("game nhl summary plays", hg.plays.size() == 3
                && hg.plays.get(0).length() > 5);
        check("game nhl no winprob honest", hg.pitWinPct == -1);

        // v2.11.1 ticker freeze: night dim is brightness-only,
        // ticker scrolls hub+saver unless tap-paused/fits
        check("nightdim 12am", Duet.nightDimActive(true, 0));
        check("nightdim 10pm", Duet.nightDimActive(true, 22));
        check("nightdim 6am off", !Duet.nightDimActive(true, 6));
        check("nightdim noon off", !Duet.nightDimActive(true, 12));
        check("nightdim disabled", !Duet.nightDimActive(false, 0));
        check("ticker scrolls overflow", Duet.tickerScrolls(false, true, 2000, 1000));
        check("ticker tap paused", !Duet.tickerScrolls(true, true, 2000, 1000));
        check("ticker fits static", !Duet.tickerScrolls(false, true, 900, 1000));
        check("ticker hidden no scroll", !Duet.tickerScrolls(false, false, 2000, 1000));
        check("ticker zero width", !Duet.tickerScrolls(false, true, 2000, 0));

        // v2.11.2: style->renderer mapping (Constellation bug:
        // view compared BRIGHT_STARS array to style string)
        for (String[] row : Screensaver.STYLES) {
            if (row[0].equals(Screensaver.ROTATE))
                check("renderer rotate unresolved",
                        Screensaver.rendererFor(row[0]).equals("unknown"));
            else
                check("renderer maps " + row[0],
                        Screensaver.rendererFor(row[0]).equals(row[0]));
        }
        check("renderer stars is stars",
                Screensaver.rendererFor("stars").equals("stars"));
        check("renderer game", Screensaver.rendererFor("game").equals("game"));
        check("renderer junk unknown",
                Screensaver.rendererFor("junk").equals("unknown")
                && Screensaver.rendererFor(null).equals("unknown"));
        for (String rs : Screensaver.ROTATE_STYLES)
            check("renderer rotate member " + rs,
                    Screensaver.rendererFor(rs).equals(rs));

        // v2.11.2 weather radar zoom (z8+ = placeholder tiles,
        // verified live Dec 22, 2026; z7 = real precip)
        check("rain zoom is 7", Screensaver.RAIN_ZOOM == 7);
        check("wx composite miles sane",
                Screensaver.wxCompositeMiles(40.56) > 400
                && Screensaver.wxCompositeMiles(40.56) < 480);
        check("wx view span regional",
                Screensaver.wxCompositeMiles(40.56)
                        / Screensaver.WX_VIEW_SCALE > 150
                && Screensaver.wxCompositeMiles(40.56)
                        / Screensaver.WX_VIEW_SCALE < 260);

        // v2.11.2 split-flap columns: no overlap, fits at
        // 1920x1124 (Duet px) and 1080x675 (logical dp)
        float[][] cols = Screensaver.FLAP_COLS;
        boolean colsOk = cols[0][0] > 0;
        for (int i = 0; i < cols.length; i++) {
            if (cols[i][0] + cols[i][1] > 0.97f) colsOk = false;
            if (i > 0 && cols[i][0]
                    < cols[i - 1][0] + cols[i - 1][1] + 0.01f)
                colsOk = false;
        }
        check("flap columns disjoint in bounds", colsOk);
        String[][] flapPhoto = {
            {"00:51", "TUESDAY DEC 22", "26\u00b0 BACKYARD", ""},
            {"TUE 16:30", "KEEGAN \u2014 WALMART",
             "WALMART PITTSBURGH MILLS", "NEXT"},
            {"TUE 19:30", "DRAGONS FUTSAL PRACTICE",
             "HUSTON MIDDLE SCHOOL", ""},
            {"WED 16:30", "KEEGAN \u2014 WALMART",
             "WALMART PITTSBURGH MILLS", ""},
            {"SAT 14:00", "KEEGAN \u2014 WALMART",
             "WALMART PITTSBURGH MILLS", ""}};
        float[] flapU = {Screensaver.FLAP_TIME_U,
                Screensaver.FLAP_TITLE_U, Screensaver.FLAP_LOC_U,
                Screensaver.FLAP_STATUS_U};
        for (int[] dim : new int[][]{{1920, 1124}, {1080, 675}}) {
            float u = dim[0] / 160f;
            for (String[] row : flapPhoto)
                for (int col = 0; col < 4; col++) {
                    float colW = cols[col][1] * dim[0];
                    String fitted = Screensaver.flapFit(row[col],
                            colW, u * flapU[col]);
                    check("flap fits " + dim[0] + " col" + col
                            + " " + row[col],
                            fitted.length() * 0.62f * u * flapU[col]
                                    <= colW + 0.01f);
                }
            float total = dim[1] * 0.15f
                    + 5 * Screensaver.flapRowH(dim[1], 5)
                    + 4 * dim[1] * 0.015f;
            check("flap rows fit height " + dim[0],
                    total <= dim[1] * 0.98f);
        }
        check("flap title full at duet px",
                Screensaver.flapFit("DRAGONS FUTSAL PRACTICE",
                        cols[1][1] * 1920,
                        12f * Screensaver.FLAP_TITLE_U)
                        .equals("DRAGONS FUTSAL PRACTICE"));
        check("flap time full at duet px",
                Screensaver.flapFit("WED 16:30",
                        cols[0][1] * 1920,
                        12f * Screensaver.FLAP_TIME_U)
                        .equals("WED 16:30"));
        check("flap location full at duet px",
                Screensaver.flapFit("WALMART PITTSBURGH MILLS",
                        cols[2][1] * 1920,
                        12f * Screensaver.FLAP_LOC_U)
                        .equals("WALMART PITTSBURGH MILLS"));
        check("flap truncates with ellipsis",
                Screensaver.flapFit(
                        "WALMART PITTSBURGH MILLS SUPER CENTER",
                        cols[2][1] * 1080,
                        6.75f * Screensaver.FLAP_LOC_U)
                        .endsWith("\u2026"));
        check("flap fit empty/null",
                Screensaver.flapFit("", 100, 20).equals("")
                && Screensaver.flapFit(null, 100, 20).equals(""));

        // ---- v2.15.7 fix 1: Printer stat-row formatting ----
        check("eta drops total+seconds",
                HaFmt.shortEta("02h 21m 25s / 04h 00m 56s")
                        .equals("02h 21m"));
        check("eta plain h/m/s",
                HaFmt.shortEta("2h 5m 9s").equals("02h 05m"));
        check("eta colon form",
                HaFmt.shortEta("2:21:25").equals("2:21"));
        check("eta minutes only",
                HaFmt.shortEta("45m 10s").equals("45m"));
        check("eta null/unavailable",
                HaFmt.shortEta(null).equals("--")
                && HaFmt.shortEta("unavailable").equals("--")
                && HaFmt.shortEta("").equals("--"));
        check("temp pair rounds",
                HaFmt.shortTemp("220.12 / 220.0", "°C")
                        .equals("220°/220°"));
        check("temp single rounds",
                HaFmt.shortTemp("54.91", "°C").equals("55°C"));
        check("temp null/unavailable",
                HaFmt.shortTemp(null, "°C").equals("--")
                && HaFmt.shortTemp("unknown", "°C").equals("--"));
        check("temp garbage passthrough",
                HaFmt.shortTemp("heating", "°C").equals("heating°C"));

        // ---- v2.15.7 fixes 4+7: strand fixture geometry ----
        check("garden 18 bulbs", HaFmt.STR_GARDEN.length == 36);
        check("overhead runs 6+6",
                HaFmt.STR_OVER_A.length == 12
                && HaFmt.STR_OVER_B.length == 12);
        check("pool 21 bulbs", HaFmt.STR_POOL.length == 42);
        boolean overOk = true;
        for (int i = 0; i < HaFmt.STR_OVER_A.length; i += 2) {
            float x = HaFmt.STR_OVER_A[i], y = HaFmt.STR_OVER_A[i + 1];
            // Far run inside the locked orange-line span, bulbs
            // hanging just below the (0.564,0.600)-(0.658,0.600)
            // wire; nothing over the shed roof (x < 0.56).
            if (x < 0.560f || x > 0.660f || y < 0.598f || y > 0.620f)
                overOk = false;
        }
        for (int i = 0; i < HaFmt.STR_OVER_B.length; i += 2) {
            float x = HaFmt.STR_OVER_B[i], y = HaFmt.STR_OVER_B[i + 1];
            if (x < 0.548f || x > 0.633f || y < 0.620f || y > 0.645f)
                overOk = false;
        }
        check("overhead only in shed-gazebo gap", overOk);
        boolean mono = true;
        float[][] strands = {HaFmt.STR_GARDEN, HaFmt.STR_POOL};
        for (float[] s : strands)
            for (int i = 2; i < s.length; i += 2)
                if (s[i] <= s[i - 2]) mono = false;
        check("garden/pool x strictly increasing", mono);
        boolean below = true;
        // Every garden bulb hangs BELOW the old wire-line
        // markup (v2.15.6 stroke y at same x was <= 0.737).
        for (int i = 1; i < HaFmt.STR_GARDEN.length; i += 2)
            if (HaFmt.STR_GARDEN[i] < 0.700f) below = false;
        check("garden bulbs at fixture depth", below);

        // ---- v2.15.7 fix 5: pub mask asset sizes ----
        String resDir = "app/src/main/res/drawable-nodpi/";
        String[] maskNames = {"mask_miller_lite", "mask_ic_light",
                "mask_ic_bottle"};
        long totalMaskBytes = 0;
        boolean maskDimsOk = true;
        for (int i = 0; i < maskNames.length; i++) {
            for (String suf : new String[]{"", "_halo"}) {
                java.awt.image.BufferedImage im = javax.imageio.ImageIO
                        .read(new java.io.File(
                                resDir + maskNames[i] + suf + ".png"));
                check("mask png readable " + maskNames[i] + suf,
                        im != null);
                if (im == null) { maskDimsOk = false; continue; }
                totalMaskBytes += HaFmt.decodedBytes(
                        im.getWidth(), im.getHeight());
                // <= ~2.3x the on-screen size at the Duet stage.
                float mdw = HaFmt.MASK_RECTS[i + 1][2] * HaFmt.STAGE_W;
                float mdh = HaFmt.MASK_RECTS[i + 1][3] * HaFmt.STAGE_H;
                if (im.getWidth() > mdw * 2.3f + 8
                        || im.getHeight() > mdh * 2.3f + 8)
                    maskDimsOk = false;
            }
        }
        check("mask assets <= ~2.3x display size", maskDimsOk);
        check("mask decoded total < 3.5MB (was ~26MB)",
                totalMaskBytes > 0 && totalMaskBytes < 3_500_000L);
        check("mask decodedBytes math",
                HaFmt.decodedBytes(100, 50) == 20000L);

        // ---- v2.15.7 fix 3: sky masks exist + behave ----
        String[] skyThemes = {"original", "frank_miller", "dr_seuss",
                "minecraft", "christmas", "fortnite", "silkscreen",
                "fallout", "giger", "borderlands"};
        String[] skyPages = {"home", "climate", "backyard", "weather"};
        boolean skyExist = true;
        for (String t : skyThemes) for (String p : skyPages) {
            java.io.File f = new java.io.File(
                    resDir + "skymask_" + t + "_" + p + ".png");
            if (!f.exists()) skyExist = false;
        }
        check("all 40 sky masks bundled", skyExist);
        java.awt.image.BufferedImage homeMask = javax.imageio.ImageIO
                .read(new java.io.File(resDir
                        + "skymask_original_home.png"));
        check("home sky mask 400x225", homeMask != null
                && homeMask.getWidth() == 400
                && homeMask.getHeight() == 225);
        // Alpha sampler over the mask (ARGB int).
        java.util.function.BiFunction<Float, Float, Integer> alphaAt =
                (fx, fy) -> (homeMask.getRGB(
                        Math.min(399, (int) (fx * 400)),
                        Math.min(224, (int) (fy * 225))) >>> 24);
        check("home mask: moon spot (0.86,0.11) is sky",
                alphaAt.apply(0.86f, 0.11f) > 200);
        check("home mask: tree canopy (0.28,0.15) is not sky",
                alphaAt.apply(0.28f, 0.15f) < 60);
        check("home mask: house body (0.30,0.60) is not sky",
                alphaAt.apply(0.30f, 0.60f) < 60);
        check("home mask: above gable (0.665,0.15) is sky",
                alphaAt.apply(0.665f, 0.15f) > 200);
        java.awt.image.BufferedImage cliMask = javax.imageio.ImageIO
                .read(new java.io.File(resDir
                        + "skymask_original_climate.png"));
        int cliSky = (cliMask.getRGB(
                (int) (0.75f * 400), (int) (0.15f * 225)) >>> 24);
        int cliWall = (cliMask.getRGB(
                (int) (0.10f * 400), (int) (0.11f * 225)) >>> 24);
        check("climate mask: outdoor sky (0.75,0.15) is sky",
                cliSky > 200);
        check("climate mask: furnace wall (0.10,0.11) is not sky",
                cliWall < 60);

        // ---- v2.15.7 fix 8: addParams description overload ----
        String[][] evParams = ShiftEntry.addParams("Party",
                1767225600000L, 1767229200000L, "Home", "",
                "kelly@example.com", true, "Bring cups");
        boolean descOk = false, titleOk = false;
        for (String[] kv : evParams) {
            if (kv[0].equals("description")
                    && kv[1].equals("Bring cups")) descOk = true;
            if (kv[0].equals("title") && kv[1].equals("Party"))
                titleOk = true;
        }
        check("addParams carries notes as description", descOk);
        check("addParams keeps event title (no shift default)",
                titleOk);
        String[][] shParams = ShiftEntry.addParams("",
                1767225600000L, 1767229200000L, "", "", "", false);
        boolean shDesc = false;
        for (String[] kv : shParams)
            if (kv[0].equals("description")
                    && kv[1].equals(ShiftEntry.DESCRIPTION)) shDesc = true;
        check("addParams default description unchanged", shDesc);

        // ---- v2.15.8: Calendar header fridge stats line ----
        check("fridge line full (Dec 24 live values)",
                FridgeStats.format("36.0", "0.0", "70", "3.0")
                        .equals("Fridge 36° · Freezer 0° · Filter 30% left · 3 W"));
        check("fridge temp rounds",
                FridgeStats.format("36.5", null, null, null)
                        .equals("Fridge 37°")
                && FridgeStats.format("36.4", null, null, null)
                        .equals("Fridge 36°"));
        check("freezer negative rounds",
                FridgeStats.format(null, "-0.4", null, null)
                        .equals("Freezer 0°")
                && FridgeStats.format(null, "-2.6", null, null)
                        .equals("Freezer -3°"));
        check("filter life = 100 - usage",
                FridgeStats.format(null, null, "70", null)
                        .equals("Filter 30% left")
                && FridgeStats.format(null, null, "0", null)
                        .equals("Filter 100% left")
                && FridgeStats.format(null, null, "100", null)
                        .equals("Filter 0% left")
                && FridgeStats.format(null, null, "70.5", null)
                        .equals("Filter 30% left"));
        check("filter out of range omitted",
                FridgeStats.format(null, null, "101", null).equals("")
                && FridgeStats.format(null, null, "-1", null).equals(""));
        check("power whole watts bare",
                FridgeStats.format(null, null, null, "3.0").equals("3 W")
                && FridgeStats.format(null, null, null, "187").equals("187 W"));
        check("power fractional one decimal",
                FridgeStats.format(null, null, null, "45.54")
                        .equals("45.5 W"));
        check("power negative omitted",
                FridgeStats.format(null, null, null, "-5").equals(""));
        check("missing entities omitted, rest join",
                FridgeStats.format("36.0", "unavailable", null, "3.0")
                        .equals("Fridge 36° · 3 W")
                && FridgeStats.format(null, "0.0", "70", null)
                        .equals("Freezer 0° · Filter 30% left"));
        check("all missing -> empty line",
                FridgeStats.format(null, null, null, null).equals("")
                && FridgeStats.format("unavailable", "unknown", "", "abc")
                        .equals(""));
        check("fridge entity ids",
                FridgeStats.FRIDGE_TEMP.equals(
                        "sensor.kitchen_samsung_refrigerator_tp1x_ref_21k_fridge_temperature")
                && FridgeStats.FREEZER_TEMP.equals(
                        "sensor.kitchen_samsung_refrigerator_tp1x_ref_21k_freezer_temperature")
                && FridgeStats.FILTER_USAGE.equals(
                        "sensor.kitchen_samsung_refrigerator_tp1x_ref_21k_filter_usage")
                && FridgeStats.POWER.equals(
                        "sensor.kitchen_samsung_refrigerator_tp1x_ref_21k_power"));

        // ---- v2.17.0: Chef iQ probe parsing (MEAT COOK) ----
        // Realistic /api/states payload: the three known CQ60
        // sensors + another device entirely (must be ignored).
        String cqLive = "["
                + "{\"entity_id\":\"sensor.kitchen_chef_iq_thermometer_food_temperature\","
                + "\"state\":\"75.04\",\"attributes\":{\"unit_of_measurement\":\"°F\","
                + "\"friendly_name\":\"Kitchen Chef iQ Thermometer\"}},"
                + "{\"entity_id\":\"sensor.kitchen_chef_iq_thermometer_ambient_temperature\","
                + "\"state\":\"82.4\",\"attributes\":{\"unit_of_measurement\":\"°F\"}},"
                + "{\"entity_id\":\"sensor.kitchen_chef_iq_thermometer_battery\","
                + "\"state\":\"100\",\"attributes\":{\"unit_of_measurement\":\"%\"}},"
                + "{\"entity_id\":\"sensor.kitchen_samsung_refrigerator_tp1x_ref_21k_power\","
                + "\"state\":\"3.0\",\"attributes\":{}}]";
        ChefIq.Readings cq = ChefIq.parse(cqLive);
        check("cq food parsed", cq.foodSeen && cq.foodF != null
                && Math.abs(cq.foodF - 75.04) < 0.001);
        check("cq ambient parsed", cq.ambientSeen && cq.ambientF != null
                && Math.abs(cq.ambientF - 82.4) < 0.001);
        check("cq battery parsed", cq.batterySeen
                && Integer.valueOf(100).equals(cq.batteryPct));
        check("cq reporting", cq.reporting() && cq.anySeen());
        check("cq no tips yet", !cq.tipsPresent && cq.tips.isEmpty());
        check("cq label blank for plain name", cq.probeLabel.equals(""));
        // Probe asleep on the dock: everything "unavailable".
        String cqDock = cqLive.replace("\"75.04\"", "\"unavailable\"")
                .replace("\"82.4\"", "\"unavailable\"")
                .replace("\"100\"", "\"unavailable\"");
        ChefIq.Readings dq = ChefIq.parse(cqDock);
        check("cq docked seen but not reporting", dq.anySeen()
                && !dq.reporting() && dq.foodF == null
                && dq.batteryPct == null);
        // Shaft tips discovered at runtime, payload order
        // scrambled: sorted by tip number into TIP 1..4.
        String cqTips = "["
                + "{\"entity_id\":\"sensor.kitchen_chef_iq_thermometer_probe_tip_3_temperature\","
                + "\"state\":\"79.0\",\"attributes\":{\"unit_of_measurement\":\"°F\"}},"
                + "{\"entity_id\":\"sensor.kitchen_chef_iq_thermometer_probe_tip_1_temperature\","
                + "\"state\":\"75.3\",\"attributes\":{\"unit_of_measurement\":\"°F\"}},"
                + "{\"entity_id\":\"sensor.kitchen_chef_iq_thermometer_probe_tip_4_temperature\","
                + "\"state\":\"81.9\",\"attributes\":{\"unit_of_measurement\":\"°F\"}},"
                + "{\"entity_id\":\"sensor.kitchen_chef_iq_thermometer_probe_tip_2_temperature\","
                + "\"state\":\"76.4\",\"attributes\":{\"unit_of_measurement\":\"°F\"}}]";
        ChefIq.Readings tq = ChefIq.parse(cqTips);
        check("cq tips discovered + sorted", tq.tipsPresent
                && tq.tips.size() == 4
                && tq.tips.get(0).num == 1
                && Math.abs(tq.tips.get(0).f - 75.3) < 0.001
                && tq.tips.get(1).num == 2
                && Math.abs(tq.tips.get(1).f - 76.4) < 0.001
                && tq.tips.get(2).num == 3
                && Math.abs(tq.tips.get(2).f - 79.0) < 0.001
                && tq.tips.get(3).num == 4
                && Math.abs(tq.tips.get(3).f - 81.9) < 0.001);
        // A tip present but unavailable: discovered, value null.
        ChefIq.Readings uq = ChefIq.parse(cqTips.replace(
                "\"75.3\"", "\"unavailable\""));
        check("cq tip unavailable value null", uq.tipsPresent
                && uq.tips.get(0).f == null
                && uq.tips.get(1).f != null);
        // v2.17.1: Matthew's real HA names the tip sensors
        // from the device id (cq60_e676), NOT "chef_iq" —
        // v2.17.0 required "chef_iq" in the id and never saw
        // them. Exactly 3 tips exist on his CQ60 (no tip 4):
        // payload order scrambled, map to TIP 1..3 in order,
        // count is 3, and tipsPresent suppresses the hint.
        String cqReal = "["
                + "{\"entity_id\":\"sensor.kitchen_chef_iq_thermometer_food_temperature\","
                + "\"state\":\"43.3\",\"attributes\":{\"unit_of_measurement\":\"°F\"}},"
                + "{\"entity_id\":\"sensor.cq60_e676_probe_tip_3_temperature\","
                + "\"state\":\"56.3\",\"attributes\":{\"unit_of_measurement\":\"°F\"}},"
                + "{\"entity_id\":\"sensor.cq60_e676_probe_tip_1_temperature\","
                + "\"state\":\"43.2\",\"attributes\":{\"unit_of_measurement\":\"°F\"}},"
                + "{\"entity_id\":\"sensor.cq60_e676_probe_tip_2_temperature\","
                + "\"state\":\"44.6\",\"attributes\":{\"unit_of_measurement\":\"°F\"}}]";
        ChefIq.Readings rq = ChefIq.parse(cqReal);
        check("cq60 tips discovered (device-id prefix)", rq.tipsPresent
                && rq.tips.size() == 3
                && rq.tips.get(0).num == 1
                && Math.abs(rq.tips.get(0).f - 43.2) < 0.001
                && rq.tips.get(1).num == 2
                && Math.abs(rq.tips.get(1).f - 44.6) < 0.001
                && rq.tips.get(2).num == 3
                && Math.abs(rq.tips.get(2).f - 56.3) < 0.001);
        check("cq tipNumber", ChefIq.tipNumber(
                "sensor.cq60_e676_probe_tip_2_temperature") == 2
                && ChefIq.tipNumber(
                "sensor.kitchen_chef_iq_thermometer_probe_tip_4_temperature") == 4
                && ChefIq.tipNumber(ChefIq.FOOD) == -1
                && ChefIq.tipNumber(
                "sensor.other_tip_1_temperature") == -1
                && ChefIq.tipNumber(null) == -1);
        // Foreign tip entities and digit-less ids are ignored.
        ChefIq.Readings fq = ChefIq.parse("["
                + "{\"entity_id\":\"sensor.other_tip_1_temperature\",\"state\":\"50\"},"
                + "{\"entity_id\":\"sensor.chef_iq_tip_temperature\",\"state\":\"50\"}]");
        check("cq foreign/digitless tips ignored", !fq.tipsPresent);
        // °C units convert to °F (24.0°C = 75.2°F).
        ChefIq.Readings mq = ChefIq.parse("[{\"entity_id\":\""
                + ChefIq.FOOD + "\",\"state\":\"24.0\",\"attributes\":"
                + "{\"unit_of_measurement\":\"°C\"}}]");
        check("cq celsius converted", mq.foodF != null
                && Math.abs(mq.foodF - 75.2) < 0.001);
        // Garbage / empty payloads never throw, read as nothing.
        ChefIq.Readings gq = ChefIq.parse("not json at all");
        check("cq garbage payload empty", !gq.anySeen()
                && !gq.reporting() && !gq.tipsPresent);
        check("cq null payload empty", !ChefIq.parse(null).anySeen());
        // Probe number: lone trailing digit only.
        check("cq label from probe name",
                ChefIq.probeLabel("Chef iQ Probe 3").equals("3")
                && ChefIq.probeLabel("Probe #2").equals("2"));
        check("cq label rejects serial-ish names",
                ChefIq.probeLabel("CQ60 E676").equals("")
                && ChefIq.probeLabel("Kitchen Chef iQ Thermometer")
                        .equals("")
                && ChefIq.probeLabel(null).equals(""));
        check("cq trailing number", ChefIq.trailingNumber(
                "sensor.x_tip_12_temperature") == 12
                && ChefIq.trailingNumber("sensor.x") == -1);
        check("cq fmt", ChefIq.fmtTemp(Double.valueOf(75.04))
                        .equals("75.0°")
                && ChefIq.fmtTemp(Double.valueOf(145.0))
                        .equals("145.0°")
                && ChefIq.fmtTemp(null).equals("—")
                && ChefIq.fmtTempF(Double.valueOf(75.04))
                        .equals("75.0°F")
                && ChefIq.fmtTempF(null).equals("—"));

        // ---- Bronco / FordPass (v2.15.9) ----
        // Entity ids embed a VIN in production; tests use the
        // TESTVIN placeholder only -- never a real VIN.
        java.util.List<String> fids = java.util.Arrays.asList(
                "sensor.fordpass_TESTVIN_fuel",
                "sensor.fordpass_TESTVIN_fuelrange",
                "sensor.fordpass_TESTVIN_odometer",
                "sensor.fordpass_TESTVIN_oil",
                "sensor.fordpass_TESTVIN_battery",
                "sensor.fordpass_TESTVIN_tirepressure",
                "sensor.fordpass_TESTVIN_doorstatus",
                "sensor.fordpass_TESTVIN_doorlock",
                "sensor.fordpass_TESTVIN_alarm",
                "sensor.fordpass_TESTVIN_ignitionstatus",
                "sensor.fordpass_TESTVIN_speed",
                "sensor.fordpass_TESTVIN_gps",
                "lock.fordpass_TESTVIN_doorlock",
                "switch.fordpass_TESTVIN_ignition",
                "device_tracker.fordpass_TESTVIN_tracker",
                "climate.sensi_thermostat",
                "light.living_room_living_room_main_lights");
        check("bronco present with fordpass entities",
                Bronco.present(fids));
        check("bronco absent without fordpass entities",
                !Bronco.present(java.util.Arrays.asList(
                        "climate.sensi_thermostat",
                        "sensor.kitchen_samsung_refrigerator_tp1x_ref_21k_power"))
                && !Bronco.present(java.util.Collections
                        .<String>emptyList())
                && !Bronco.present(null));
        check("bronco find fuel exact (not fuelrange)",
                "sensor.fordpass_TESTVIN_fuel".equals(
                        Bronco.find(fids, "sensor.", Bronco.FUEL)));
        check("bronco find fuelrange",
                "sensor.fordpass_TESTVIN_fuelrange".equals(
                        Bronco.find(fids, "sensor.", Bronco.FUELRANGE)));
        check("bronco find lock by domain",
                "lock.fordpass_TESTVIN_doorlock".equals(
                        Bronco.find(fids, "lock.", Bronco.DOORLOCK)));
        check("bronco find doorlock sensor by domain",
                "sensor.fordpass_TESTVIN_doorlock".equals(
                        Bronco.find(fids, "sensor.", Bronco.DOORLOCK)));
        check("bronco find ignition switch vs status sensor",
                "switch.fordpass_TESTVIN_ignition".equals(
                        Bronco.find(fids, "switch.", Bronco.IGNITION))
                && "sensor.fordpass_TESTVIN_ignitionstatus".equals(
                        Bronco.find(fids, "sensor.",
                                Bronco.IGNITIONSTATUS)));
        check("bronco find tracker + gps",
                "device_tracker.fordpass_TESTVIN_tracker".equals(
                        Bronco.find(fids, "device_tracker.",
                                Bronco.TRACKER))
                && "sensor.fordpass_TESTVIN_gps".equals(
                        Bronco.find(fids, "sensor.", Bronco.GPS)));
        check("bronco find missing suffix/domain -> null",
                Bronco.find(fids, "sensor.", "_fluxcapacitor") == null
                && Bronco.find(fids, "binary_sensor.", Bronco.FUEL)
                        == null
                && Bronco.find(null, "sensor.", Bronco.FUEL) == null);
        check("bronco find ignores non-fordpass lookalikes",
                Bronco.find(java.util.Arrays.asList(
                        "sensor.someother_fuel"), "sensor.",
                        Bronco.FUEL) == null);
        // status derivation
        check("bronco status parked home",
                Bronco.status("OFF", "0.0", "home")
                        .equals("Parked · Home"));
        check("bronco status parked away (not_home)",
                Bronco.status("OFF", "0", "not_home")
                        .equals("Parked · Away"));
        check("bronco status parked away (other zone)",
                Bronco.status("off", "0.0", "Work")
                        .equals("Parked · Away"));
        check("bronco status parked no tracker",
                Bronco.status("OFF", "0.0", null).equals("Parked"));
        check("bronco status driving by ignition",
                Bronco.status("ON", "0.0", "home").equals("Driving")
                && Bronco.status("on", null, null).equals("Driving"));
        check("bronco status driving by speed",
                Bronco.status("OFF", "12.5", "home")
                        .equals("Driving"));
        check("bronco status unknown ignition+speed -> parked",
                Bronco.status("unavailable", "unknown", "home")
                        .equals("Parked · Home")
                && Bronco.status(null, null, null).equals("Parked"));
        // stat formatting (mockup values)
        check("bronco pct",
                Bronco.pct("34").equals("34%")
                && Bronco.pct("47.0").equals("47%")
                && Bronco.pct("73.4").equals("73%")
                && Bronco.pct("unavailable").equals("--")
                && Bronco.pct(null).equals("--"));
        check("bronco miles range + odometer separators",
                Bronco.miles("135.458919907739").equals("135 mi")
                && Bronco.miles("9262.78036268194")
                        .equals("9,263 mi")
                && Bronco.miles("0").equals("0 mi")
                && Bronco.miles("unknown").equals("--")
                && Bronco.miles(null).equals("--"));
        check("bronco tires NORMAL_OPERATION -> Normal",
                Bronco.tires("NORMAL_OPERATION").equals("Normal")
                && Bronco.tires("LOW_PRESSURE").equals("Low pressure")
                && Bronco.tires("Normal").equals("Normal")
                && Bronco.tires("unavailable").equals("--")
                && Bronco.tires(null).equals("--"));
        check("bronco doors passthrough",
                Bronco.doors("Closed").equals("Closed")
                && Bronco.doors("Open").equals("Open")
                && Bronco.doors("unknown").equals("--")
                && Bronco.doors(null).equals("--"));
        check("bronco lock label lock-entity first",
                Bronco.lockLabel("locked", null).equals("Locked")
                && Bronco.lockLabel("unlocked", "LOCKED")
                        .equals("Unlocked"));
        check("bronco lock label sensor fallback",
                Bronco.lockLabel(null, "LOCKED").equals("Locked")
                && Bronco.lockLabel("unavailable", "UNLOCKED")
                        .equals("Unlocked")
                && Bronco.lockLabel(null, null).equals("--"));
        check("bronco locked() un- checked before locked",
                Bronco.locked("unlocked", null) == false
                && Bronco.locked("locked", null) == true
                && Bronco.locked(null, "UNLOCKED") == false);
        // GPS state parsing (dict-style + JSON), no real coords
        double[] gp = Bronco.parseLatLon(
                "{'lat': 40.5001, 'lon': -79.9002, 'alt': 290.0}");
        check("bronco gps dict-style parse",
                gp != null && Math.abs(gp[0] - 40.5001) < 1e-9
                        && Math.abs(gp[1] - -79.9002) < 1e-9);
        double[] gj = Bronco.parseLatLon(
                "{\"lat\": 41.25, \"lon\": -80.5}");
        check("bronco gps json parse",
                gj != null && Math.abs(gj[0] - 41.25) < 1e-9
                        && Math.abs(gj[1] - -80.5) < 1e-9);
        check("bronco gps junk -> null",
                Bronco.parseLatLon(null) == null
                && Bronco.parseLatLon("unavailable") == null
                && Bronco.parseLatLon("{'lat': 999, 'lon': 0}")
                        == null
                && Bronco.parseLatLon("") == null);
        check("bronco tile url",
                Bronco.tileUrl(15, 9900, 12345).equals(
                        "https://tile.openstreetmap.org/15/9900/12345.png"));

        System.out.println(pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
