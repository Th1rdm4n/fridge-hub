package com.muse.fridgehub;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Ambient Weather API parser (WS-2902 etc.).
 * GET https://api.ambientweather.net/v1/devices?applicationKey=..&apiKey=..
 * returns a JSON array of devices, each with info{name} and lastData{...}.
 * Parsed with targeted extraction (no org.json dependency) so it is
 * desktop-testable; numeric fields may arrive as numbers, quoted numbers,
 * or null — all handled. Missing fields stay NaN.
 * Keys are never logged here; callers must not log the request URL.
 */
public final class Ambient {
    public static class Station {
        public String name = "";
        public double tempF = Double.NaN, feelsLike = Double.NaN, dewPoint = Double.NaN;
        public double humidity = Double.NaN, tempInF = Double.NaN, humidityIn = Double.NaN;
        public double windMph = Double.NaN, gustMph = Double.NaN, windDir = Double.NaN;
        public double rainHourly = Double.NaN, rainDaily = Double.NaN, rainTotal = Double.NaN;
        public double pressureIn = Double.NaN, uv = Double.NaN, solar = Double.NaN;
        public long dateUtcMs = 0;
        public boolean hasData() { return !Double.isNaN(tempF); }
    }

    public static String devicesUrl(String appKey, String apiKey) throws Exception {
        return "https://api.ambientweather.net/v1/devices?applicationKey="
                + java.net.URLEncoder.encode(appKey.trim(), "UTF-8")
                + "&apiKey=" + java.net.URLEncoder.encode(apiKey.trim(), "UTF-8");
    }

    public static Station parse(String body) throws Exception {
        if (body == null || body.trim().length() == 0)
            throw new Exception("Empty response from Ambient Weather");
        String trimmed = body.trim();
        if (trimmed.startsWith("{")) {
            // Error object, e.g. {"error":"..."} — surface its message.
            String err = stringField(trimmed, "error");
            throw new Exception(err.length() > 0 ? err
                    : "Ambient Weather returned an error — check the keys");
        }
        int ld = trimmed.indexOf("\"lastData\"");
        if (ld < 0) throw new Exception("No station data in response — "
                + "is the station online and reporting?");
        String data = trimmed.substring(ld);
        Station s = new Station();
        s.name = stringField(trimmed, "name");
        s.tempF = num(data, "tempf");
        s.feelsLike = num(data, "feelsLike");
        s.dewPoint = num(data, "dewPoint");
        s.humidity = num(data, "humidity");
        s.tempInF = num(data, "tempinf");
        s.humidityIn = num(data, "humidityin");
        s.windMph = num(data, "windspeedmph");
        s.gustMph = num(data, "windgustmph");
        s.windDir = num(data, "winddir");
        s.rainHourly = num(data, "hourlyrainin");
        s.rainDaily = num(data, "dailyrainin");
        s.rainTotal = num(data, "totalrainin");
        s.pressureIn = num(data, "baromrelin");
        s.uv = num(data, "uv");
        s.solar = num(data, "solarradiation");
        double du = num(data, "dateutc");
        if (!Double.isNaN(du)) s.dateUtcMs = (long) du;
        if (!s.hasData()) throw new Exception("Station reported no temperature — "
                + "check the outdoor sensor batteries");
        return s;
    }

    private static double num(String json, String key) {
        Pattern p = Pattern.compile("\"" + Pattern.quote(key)
                + "\"\\s*:\\s*\"?(-?\\d+(?:\\.\\d+)?(?:[eE][+-]?\\d+)?)\"?");
        Matcher m = p.matcher(json);
        if (!m.find()) return Double.NaN;
        try { return Double.parseDouble(m.group(1)); }
        catch (Exception e) { return Double.NaN; }
    }

    private static String stringField(String json, String key) {
        Pattern p = Pattern.compile("\"" + Pattern.quote(key)
                + "\"\\s*:\\s*\"([^\"]*)\"");
        Matcher m = p.matcher(json);
        return m.find() ? m.group(1) : "";
    }

    public static String compass(double deg) {
        if (Double.isNaN(deg)) return "";
        String[] pts = {"N","NNE","NE","ENE","E","ESE","SE","SSE",
                        "S","SSW","SW","WSW","W","WNW","NW","NNW"};
        int i = (int) Math.round(((deg % 360) + 360) % 360 / 22.5) % 16;
        return pts[i];
    }

    public static String fmt(double v, String suffix) {
        if (Double.isNaN(v)) return "—";
        return Math.round(v) + suffix;
    }

    public static String fmt2(double v, String suffix) {
        if (Double.isNaN(v)) return "—";
        return String.format(java.util.Locale.US, "%.2f%s", v, suffix);
    }

    private Ambient() {}
}
