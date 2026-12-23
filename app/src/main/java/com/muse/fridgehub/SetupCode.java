package com.muse.fridgehub;

import java.nio.charset.Charset;
import java.util.Base64;

/**
 * QR / paste setup sharing (v2.8.0) — pure logic, no Android deps,
 * desktop-tested (same pattern as DinnerLink).
 *
 * SHARED PAYLOAD SPEC (Fridge Hub + Recipe Box must match exactly):
 *   setup code = "fridgehub-setup-v1:"
 *              + Base64URL(no padding) of UTF-8 JSON
 *                {"v":1,"url":"<sheet /exec URL>","token":"<token>"}
 * The QR encodes the full setup code string. Optional extra JSON
 * fields are allowed and ignored on import.
 *
 * v2.12.0: Fridge Hub also emits optional "cfg" — a nested object of
 * family setup (calendar iCal URLs+labels, keywords, weather
 * lat/lon, Ambient keys, home address, shift invite email) so one
 * configured device can set up the rest. Recipe Box ignores cfg
 * (unknown optional field); older Fridge Hub ignores it too. cfg
 * values are password-equivalent, same as url/token.
 *
 * The code is password-equivalent: url + token are the only gate to
 * the shared Sheet. Never log a setup code, url, or token; error
 * messages here never echo payload contents.
 */
public final class SetupCode {
    public static final String PREFIX = "fridgehub-setup-v1:";
    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final int MAX_CODE = 8192;
    private static final int MAX_URL = 2048;
    private static final int MAX_TOKEN = 512;

    public static final class Payload {
        public final String url;
        public final String token;
        /** Optional family config (v2.12.0), null when absent.
         *  Keys are pref names; values are strings. */
        public final java.util.Map<String, String> cfg;
        public Payload(String url, String token) {
            this(url, token, null);
        }
        public Payload(String url, String token,
                       java.util.Map<String, String> cfg) {
            this.url = url;
            this.token = token;
            this.cfg = cfg;
        }
    }

    /** Pref keys allowed in cfg. Anything else in an imported cfg
     *  is dropped, so a code can't write arbitrary prefs. */
    public static final String[] CFG_KEYS = {
        "ical_url_0", "ical_label_0", "ical_url_1", "ical_label_1",
        "ical_url_2", "ical_label_2", "futsal_keywords",
        "keegan_keywords", "keegan_calendar_target",
        "keegan_default_location", "shift_invite_email",
        "lat", "lon", "home_address",
        "ambient_api_key", "ambient_app_key",
        // v2.13.1: HA config rides the same QR (password-equivalent)
        "ha_url", "ha_token", "ha_poll_sec"
    };

    private static boolean cfgKeyAllowed(String k) {
        for (String a : CFG_KEYS) if (a.equals(k)) return true;
        return false;
    }

    /** Cheap prefix check for the scanner's wrong-QR hint (v2.8.2,
     *  same as Recipe Box): a scanned QR that doesn't start with the
     *  prefix isn't a setup code, so keep scanning. Full validation
     *  still happens in decode(). */
    public static boolean looksLikeSetupCode(String s) {
        return s != null && s.trim().startsWith(PREFIX);
    }

    /** Encode saved Sheet credentials as a setup code. */
    public static String encode(String url, String token) throws Exception {
        return encode(url, token, null);
    }

    /** Encode credentials + optional family config (v2.12.0).
     *  Only CFG_KEYS entries with non-empty values are emitted. */
    public static String encode(String url, String token,
            java.util.Map<String, String> cfg) throws Exception {
        String u = url == null ? "" : url.trim();
        String t = token == null ? "" : token.trim();
        validate(u, t);
        StringBuilder json = new StringBuilder();
        json.append("{\"v\":1,\"url\":").append(quote(u))
            .append(",\"token\":").append(quote(t));
        if (cfg != null) {
            StringBuilder c = new StringBuilder();
            for (String k : CFG_KEYS) {
                String v = cfg.get(k);
                if (v == null || v.trim().length() == 0) continue;
                if (c.length() > 0) c.append(',');
                c.append(quote(k)).append(':').append(quote(v.trim()));
            }
            if (c.length() > 0)
                json.append(",\"cfg\":{").append(c).append('}');
        }
        json.append('}');
        return PREFIX + Base64.getUrlEncoder().withoutPadding()
                .encodeToString(json.toString().getBytes(UTF8));
    }

    /**
     * Decode a scanned/pasted setup code. Tolerates surrounding
     * message text and whitespace line-wraps from messaging apps;
     * everything else is strict. Throws plain-English reasons that
     * never include the payload.
     */
    public static Payload decode(String raw) throws Exception {
        if (raw == null) throw new Exception("No setup code given");
        int at = raw.indexOf(PREFIX);
        if (at < 0)
            throw new Exception("That isn't a Fridge Hub setup code "
                    + "(it should start with " + PREFIX + ")");
        String body = raw.substring(at + PREFIX.length());
        // Drop whitespace (paste wraps) and any trailing message text
        // after the code: keep only the Base64URL alphabet run.
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < body.length(); i++) {
            char c = body.charAt(i);
            if (c == ' ' || c == '\n' || c == '\r' || c == '\t') continue;
            if (isB64(c)) { b.append(c); continue; }
            break;
        }
        String b64 = b.toString();
        if (b64.length() == 0 || b64.length() > MAX_CODE)
            throw new Exception("Setup code looks incomplete — "
                    + "copy the whole code and try again");
        byte[] bytes;
        try {
            // Accept padded or unpadded, URL-safe or standard alphabet.
            String norm = b64.replace('+', '-').replace('/', '_');
            while (norm.endsWith("="))
                norm = norm.substring(0, norm.length() - 1);
            int rem = norm.length() % 4;
            if (rem == 1) throw new IllegalArgumentException("length");
            if (rem > 0) norm += "====".substring(0, 4 - rem);
            bytes = Base64.getUrlDecoder().decode(norm);
        } catch (IllegalArgumentException e) {
            throw new Exception("Setup code is damaged — "
                    + "copy/scan it again");
        }
        return parseJson(new String(bytes, UTF8));
    }

    private static boolean isB64(char c) {
        return (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z')
                || (c >= '0' && c <= '9')
                || c == '-' || c == '_' || c == '+' || c == '/' || c == '=';
    }

    private static void validate(String url, String token) throws Exception {
        if (url.length() == 0 || url.length() > MAX_URL
                || !url.startsWith("https://") || !url.endsWith("/exec"))
            throw new Exception("Setup code has no valid Sheet "
                    + "Web App URL (https, ending in /exec)");
        if (token.length() == 0 || token.length() > MAX_TOKEN)
            throw new Exception("Setup code has no token");
    }

    // ---------- minimal JSON (flat object, optional fields skipped) ----------

    private static String quote(String s) {
        StringBuilder b = new StringBuilder("\"");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"': b.append("\\\""); break;
                case '\\': b.append("\\\\"); break;
                case '\n': b.append("\\n"); break;
                case '\r': b.append("\\r"); break;
                case '\t': b.append("\\t"); break;
                case '\b': b.append("\\b"); break;
                case '\f': b.append("\\f"); break;
                default:
                    if (c < 0x20) b.append(String.format("\\u%04x", (int) c));
                    else b.append(c);
            }
        }
        return b.append('"').toString();
    }

    private static final class P {
        final String s;
        int i;
        P(String s) { this.s = s; }
        void ws() {
            while (i < s.length() && " \t\n\r".indexOf(s.charAt(i)) >= 0) i++;
        }
        char peek() throws Exception {
            ws();
            if (i >= s.length()) throw bad();
            return s.charAt(i);
        }
        void expect(char c) throws Exception {
            if (peek() != c) throw bad();
            i++;
        }
        Exception bad() {
            return new Exception("Setup code is damaged — "
                    + "copy/scan it again");
        }
        String str() throws Exception {
            expect('"');
            StringBuilder b = new StringBuilder();
            while (true) {
                if (i >= s.length()) throw bad();
                char c = s.charAt(i++);
                if (c == '"') return b.toString();
                if (c != '\\') { b.append(c); continue; }
                if (i >= s.length()) throw bad();
                char e = s.charAt(i++);
                switch (e) {
                    case '"': b.append('"'); break;
                    case '\\': b.append('\\'); break;
                    case '/': b.append('/'); break;
                    case 'b': b.append('\b'); break;
                    case 'f': b.append('\f'); break;
                    case 'n': b.append('\n'); break;
                    case 'r': b.append('\r'); break;
                    case 't': b.append('\t'); break;
                    case 'u': {
                        if (i + 4 > s.length()) throw bad();
                        int cp;
                        try {
                            cp = Integer.parseInt(s.substring(i, i + 4), 16);
                        } catch (NumberFormatException ex) { throw bad(); }
                        i += 4;
                        // Join a surrogate pair when one follows.
                        if (cp >= 0xD800 && cp <= 0xDBFF
                                && i + 6 <= s.length()
                                && s.charAt(i) == '\\' && s.charAt(i + 1) == 'u') {
                            try {
                                int lo = Integer.parseInt(
                                        s.substring(i + 2, i + 6), 16);
                                if (lo >= 0xDC00 && lo <= 0xDFFF) {
                                    i += 6;
                                    b.append((char) cp).append((char) lo);
                                    break;
                                }
                            } catch (NumberFormatException ignored) { }
                        }
                        b.append((char) cp);
                        break;
                    }
                    default: throw bad();
                }
            }
        }
        /** Skip any JSON value (for optional fields we ignore). */
        void skip() throws Exception {
            char c = peek();
            if (c == '"') { str(); return; }
            if (c == '{') {
                i++;
                if (peek() == '}') { i++; return; }
                while (true) {
                    str(); expect(':'); skip();
                    char d = peek(); i++;
                    if (d == '}') return;
                    if (d != ',') throw bad();
                }
            }
            if (c == '[') {
                i++;
                if (peek() == ']') { i++; return; }
                while (true) {
                    skip();
                    char d = peek(); i++;
                    if (d == ']') return;
                    if (d != ',') throw bad();
                }
            }
            int start = i;
            while (i < s.length()
                    && ",}] \t\n\r".indexOf(s.charAt(i)) < 0) i++;
            String lit = s.substring(start, i);
            if (!lit.equals("true") && !lit.equals("false")
                    && !lit.equals("null") && !isNumber(lit)) throw bad();
        }
        boolean isNumber(String lit) {
            if (lit.length() == 0) return false;
            for (int k = 0; k < lit.length(); k++) {
                char c = lit.charAt(k);
                if (!((c >= '0' && c <= '9') || c == '-' || c == '+'
                        || c == '.' || c == 'e' || c == 'E')) return false;
            }
            return true;
        }
    }

    private static Payload parseJson(String json) throws Exception {
        P p = new P(json);
        String url = null, token = null;
        java.util.Map<String, String> cfg = null;
        double v = -1;
        p.expect('{');
        if (p.peek() != '}') {
            while (true) {
                String key = p.str();
                p.expect(':');
                if (key.equals("url") && p.peek() == '"') url = p.str();
                else if (key.equals("token") && p.peek() == '"')
                    token = p.str();
                else if (key.equals("cfg") && p.peek() == '{') {
                    p.i++;
                    cfg = new java.util.LinkedHashMap<String, String>();
                    if (p.peek() != '}') {
                        while (true) {
                            String ck = p.str();
                            p.expect(':');
                            if (p.peek() == '"') {
                                String cv = p.str();
                                if (cfgKeyAllowed(ck)
                                        && cv.trim().length() > 0
                                        && cv.length() <= MAX_URL)
                                    cfg.put(ck, cv.trim());
                            } else p.skip();
                            char dd = p.peek(); p.i++;
                            if (dd == '}') break;
                            if (dd != ',') throw p.bad();
                        }
                    } else p.i++;
                }
                else if (key.equals("v")) {
                    int start = p.i;
                    p.skip();
                    try {
                        v = Double.parseDouble(
                                json.substring(start, p.i).trim());
                    } catch (NumberFormatException e) { throw p.bad(); }
                } else p.skip();
                char d = p.peek(); p.i++;
                if (d == '}') break;
                if (d != ',') throw p.bad();
            }
        } else p.i++;
        p.ws();
        if (p.i != json.length()) throw p.bad();
        if (v != 1)
            throw new Exception("Setup code version isn't supported "
                    + "by this app — update Fridge Hub / Recipe Box");
        String u = url == null ? "" : url.trim();
        String t = token == null ? "" : token.trim();
        validate(u, t);
        return new Payload(u, t, cfg);
    }

    // ---------- HA-only config code (v2.13.1) ----------
    public static final String HA_PREFIX = "fridgehub-ha-v1:";
    public static final class HaPayload {
        public final String url; public final String token;
        public final int pollSec;
        HaPayload(String u, String t, int p) { url=u; token=t; pollSec=p; }
    }
    public static boolean looksLikeHaCode(String s) {
        return s != null && s.trim().startsWith(HA_PREFIX);
    }
    public static String encodeHa(String url, String token, int pollSec)
            throws Exception {
        String u = url == null ? "" : url.trim();
        String t = token == null ? "" : token.trim();
        validateHa(u, t);
        int poll = Math.max(5, Math.min(300, pollSec));
        String json = "{\"v\":1,\"ha_url\":" + quote(u)
                + ",\"ha_token\":" + quote(t)
                + ",\"ha_poll_sec\":" + poll + "}";
        return HA_PREFIX + Base64.getUrlEncoder().withoutPadding()
                .encodeToString(json.getBytes(UTF8));
    }
    private static void validateHa(String url, String token)
            throws Exception {
        if (url.length() == 0 || url.length() > MAX_URL
                || !(url.startsWith("http://")
                        || url.startsWith("https://")))
            throw new Exception("HA code has no valid HA address");
        if (token.length() == 0 || token.length() > MAX_TOKEN)
            throw new Exception("HA code has no token");
    }
    /** Strict decode: allowlist keys only, size cap, hostile/unknown
     *  fields dropped, poll clamped. Never echoes payload. */
    public static HaPayload decodeHa(String raw) throws Exception {
        if (raw == null) throw new Exception("No HA code given");
        int at = raw.indexOf(HA_PREFIX);
        if (at < 0) throw new Exception(
                "That isn't an HA setup code (it should start with "
                + HA_PREFIX + ")");
        String body = raw.substring(at + HA_PREFIX.length());
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < body.length(); i++) {
            char c = body.charAt(i);
            if (c==' '||c=='\n'||c=='\r'||c=='\t') continue;
            if (isB64(c)) { b.append(c); continue; }
            break;
        }
        String b64 = b.toString();
        if (b64.length() == 0 || b64.length() > MAX_CODE)
            throw new Exception("HA code looks incomplete");
        byte[] bytes;
        try {
            String norm = b64.replace('+','-').replace('/','_');
            while (norm.endsWith("="))
                norm = norm.substring(0, norm.length()-1);
            int rem = norm.length() % 4;
            if (rem == 1) throw new IllegalArgumentException("length");
            if (rem > 0) norm += "====".substring(0, 4-rem);
            bytes = Base64.getUrlDecoder().decode(norm);
        } catch (IllegalArgumentException e) {
            throw new Exception("HA code is damaged — scan/copy it again");
        }
        String json = new String(bytes, UTF8);
        P p = new P(json);
        String url = null, token = null; int poll = 15; double v = -1;
        p.expect('{');
        if (p.peek() != '}') {
            while (true) {
                String key = p.str(); p.expect(':');
                if (key.equals("ha_url") && p.peek()=='"') url = p.str();
                else if (key.equals("ha_token") && p.peek()=='"')
                    token = p.str();
                else if (key.equals("ha_poll_sec")) {
                    int start = p.i; p.skip();
                    try { poll = Integer.parseInt(
                            json.substring(start, p.i).trim()); }
                    catch (Exception e) { poll = 15; }
                } else if (key.equals("v")) {
                    int start = p.i; p.skip();
                    try { v = Double.parseDouble(
                            json.substring(start, p.i).trim()); }
                    catch (Exception e) { throw p.bad(); }
                } else p.skip();
                char d = p.peek(); p.i++;
                if (d == '}') break;
                if (d != ',') throw p.bad();
            }
        } else p.i++;
        p.ws();
        if (p.i != json.length()) throw p.bad();
        if (v != 1) throw new Exception(
                "HA code version isn't supported — update Fridge Hub");
        String u = url == null ? "" : url.trim();
        String t = token == null ? "" : token.trim();
        validateHa(u, t);
        return new HaPayload(u, t, Math.max(5, Math.min(300, poll)));
    }

    private SetupCode() {}
}
