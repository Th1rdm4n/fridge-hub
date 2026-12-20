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

        System.out.println(pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
