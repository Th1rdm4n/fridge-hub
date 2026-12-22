package com.muse.fridgehub;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.Map;

/** Minimal HttpURLConnection wrapper. Call ONLY off the main thread. */
public final class Http {
    public static class Resp {
        public int code;
        public String body = "";
    }

    public static Resp get(String url, String bearer) throws Exception {
        return request("GET", url, null, null, bearer);
    }

    public static Resp request(String method, String url, String body,
                               String contentType, String bearer) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(12000);
        c.setReadTimeout(20000);
        c.setRequestMethod(method);
        // Identifying UA (Nominatim usage policy requires one).
        c.setRequestProperty("User-Agent",
                "FridgeHub/2.2 (+https://github.com/Th1rdm4n/fridge-hub)");
        c.setRequestProperty("Accept", "application/json, text/calendar, */*");
        if (bearer != null && bearer.length() > 0)
            c.setRequestProperty("Authorization", "Bearer " + bearer);
        if (body != null) {
            byte[] bytes = body.getBytes("UTF-8");
            c.setDoOutput(true);
            if (contentType != null) c.setRequestProperty("Content-Type", contentType);
            c.setRequestProperty("Content-Length", String.valueOf(bytes.length));
            OutputStream os = c.getOutputStream();
            os.write(bytes);
            os.close();
        }
        Resp r = new Resp();
        r.code = c.getResponseCode();
        InputStream in = r.code >= 400 ? c.getErrorStream() : c.getInputStream();
        if (in != null) {
            BufferedReader br = new BufferedReader(new InputStreamReader(in, "UTF-8"));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) sb.append(line).append('\n');
            br.close();
            r.body = sb.toString();
        }
        c.disconnect();
        return r;
    }

    /** Binary GET (weather-radar PNG tiles, v2.11.0). Null on
     *  non-200. Call ONLY off the main thread. */
    public static byte[] getBytes(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(12000);
        c.setReadTimeout(20000);
        c.setRequestProperty("User-Agent",
                "FridgeHub/2.11 (+https://github.com/Th1rdm4n/fridge-hub)");
        int code = c.getResponseCode();
        if (code != 200) { c.disconnect(); return null; }
        InputStream in = c.getInputStream();
        java.io.ByteArrayOutputStream out =
                new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        in.close();
        c.disconnect();
        return out.toByteArray();
    }

    public static String form(Map<String, String> params) throws Exception {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> e : params.entrySet()) {
            if (sb.length() > 0) sb.append('&');
            sb.append(URLEncoder.encode(e.getKey(), "UTF-8")).append('=')
              .append(URLEncoder.encode(e.getValue(), "UTF-8"));
        }
        return sb.toString();
    }

    private Http() {}
}
