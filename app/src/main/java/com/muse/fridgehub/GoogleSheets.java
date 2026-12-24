package com.muse.fridgehub;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;

/**
 * Shared Google Sheet backend for Shopping + Dinner, via a Google Apps
 * Script web app bound to the sheet (see apps-script/Code.gs + SETUP.txt).
 * The tablet sends GET requests to the script's /exec URL with a secret
 * token; the script (running as the sheet owner) reads/writes the sheet.
 * No Google Cloud project, no sign-in on the tablet, nothing expires.
 * All methods block: call off the main thread.
 *
 * Sheet layout (tabs/headers created by the script if missing):
 *   "Shopping": A=item, B=done (TRUE/FALSE), C=added-by
 *   "Dinner":   A=day (Mon..Sun), B=entry names joined " + ",
 *               C=entries JSON array string (v2.6.0 multi-entry days;
 *               rows 2-8, Mon first), D=Notes cooking instructions
 *               (v2.6.1). Days are persistent Mon-Sun slots — no
 *               week key, no Monday auto-clear. Legacy sheets have
 *               C as a plain
 *               recipeId (v2.5.0) or no column C at all; both read as
 *               single/manual entries via DinnerLink's fallback.
 * The sheet is shared with Kelly as Editor, so both phones + fridge
 * edit the same lists — the thing Google Tasks could not do.
 */
public final class GoogleSheets {
    public static final String PREFS = "fridgehub";
    public static final String[] DAYS = {"Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"};

    // Short-lived cache of the last action=get, so a shopping+dinner poll
    // pair costs one request. Invalidated by every mutation.
    private static JSONObject lastGet;
    private static long lastGetMs;

    public static class Item {
        public String title = "";
        public boolean done;
        public String addedBy = "";
        public int row; // 1-based sheet row; 0 = local-only
    }

    public static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** True only after CONNECT has tested the URL+token successfully. */
    public static boolean connected(Context c) {
        SharedPreferences p = prefs(c);
        return p.getBoolean("script_ok", false)
                && scriptUrl(c).length() > 0
                && p.getString("script_token", "").trim().length() > 0;
    }

    public static String scriptUrl(Context c) {
        return prefs(c).getString("script_url", "").trim();
    }

    /** Forget the token (URL is kept so reconnecting is one field, not two). */
    public static void disconnect(Context c) {
        prefs(c).edit().remove("script_token").remove("script_ok").apply();
        lastGet = null;
    }

    /**
     * Normalize a pasted Web App URL, or throw with a plain-English reason.
     * Accepts the /exec deployment URL (with or without stray query text).
     */
    public static String normalizeUrl(String raw) throws Exception {
        String v = raw == null ? "" : raw.trim();
        if (v.length() == 0) throw new Exception("Paste the Web App URL first");
        int q = v.indexOf('?');
        if (q >= 0) v = v.substring(0, q);
        while (v.endsWith("/")) v = v.substring(0, v.length() - 1);
        if (!v.startsWith("https://"))
            throw new Exception("URL must start with https:// — copy the full deployment URL");
        if (v.endsWith("/dev"))
            throw new Exception("That's the /dev test URL, which needs a Google sign-in. "
                    + "Use the deployment URL ending in /exec");
        if (!v.endsWith("/exec"))
            throw new Exception("URL should end in /exec — copy it from Deploy > Manage deployments");
        return v;
    }

    // ---------- transport ----------

    private static String enc(String s) throws Exception {
        return URLEncoder.encode(s == null ? "" : s, "UTF-8");
    }

    /** One GET to the script; returns the parsed JSON or throws plainly. */
    private static JSONObject call(Context c, String action, String[][] params)
            throws Exception {
        SharedPreferences p = prefs(c);
        StringBuilder url = new StringBuilder(scriptUrl(c));
        url.append("?token=").append(enc(p.getString("script_token", "").trim()));
        url.append("&action=").append(enc(action));
        if (params != null) {
            for (String[] kv : params)
                url.append('&').append(enc(kv[0])).append('=').append(enc(kv[1]));
        }
        Http.Resp r = Http.get(url.toString(), null);
        // Apps Script answers /exec with a 302 to googleusercontent.com;
        // HttpURLConnection follows GET redirects, so r.body is the JSON.
        // A sign-in page here means the deployment isn't open to "Anyone".
        String body = r.body == null ? "" : r.body.trim();
        if (!body.startsWith("{")) {
            Logg.log("script " + action + " -> HTTP " + r.code + ", non-JSON body");
            throw new Exception("Got a web page instead of data (HTTP " + r.code
                    + "). Check the deployment is Execute as Me / Who has access: "
                    + "Anyone, and the URL ends in /exec");
        }
        JSONObject j = new JSONObject(body);
        if (!j.optBoolean("ok")) {
            String err = j.optString("error", "Script returned an error");
            Logg.log("script " + action + " -> error: " + err);
            throw new Exception(err);
        }
        Logg.log("script " + action + " -> ok");
        return j;
    }

    private static JSONObject getData(Context c, boolean fresh) throws Exception {
        if (!fresh && lastGet != null
                && System.currentTimeMillis() - lastGetMs < 10000)
            return lastGet;
        JSONObject j = call(c, "get", null);
        lastGet = j;
        lastGetMs = System.currentTimeMillis();
        return j;
    }

    private static JSONObject mutate(Context c, String action, String[][] params)
            throws Exception {
        JSONObject j = call(c, action, params);
        lastGet = null; // next read must see the change
        return j;
    }

    /**
     * Kept for interface compatibility: the script creates the Shopping /
     * Dinner tabs and headers itself on every request, so there is nothing
     * for the tablet to set up.
     */
    public static void ensureSetup(Context c) throws Exception {
        // no-op — server-side in Code.gs
    }

    /**
     * CONNECT test: fresh action=get against the saved URL+token.
     * Returns the shopping item count on success; throws plainly otherwise.
     */
    public static int testConnection(Context c) throws Exception {
        JSONObject j = getData(c, true);
        JSONArray shop = j.optJSONArray("shopping");
        return shop != null ? shop.length() : 0;
    }

    // ---------- Shopping ----------

    public static List<Item> readShopping(Context c) throws Exception {
        JSONArray vals = getData(c, false).optJSONArray("shopping");
        List<Item> out = new ArrayList<Item>();
        if (vals == null) return out;
        for (int i = 0; i < vals.length(); i++) {
            JSONObject o = vals.getJSONObject(i);
            Item it = new Item();
            it.title = o.optString("item").trim();
            if (it.title.length() == 0) continue;
            it.done = o.optBoolean("done");
            it.addedBy = o.optString("by").trim();
            it.row = o.optInt("row", 0);
            out.add(it);
        }
        return out;
    }

    public static void addShopping(Context c, String title, String addedBy)
            throws Exception {
        mutate(c, "add", new String[][]{{"item", title}, {"by", addedBy}});
    }

    public static void setShoppingDone(Context c, Item item) throws Exception {
        if (item.row < 2)
            throw new Exception("Item has no sheet row yet — refreshing");
        // Send the expected title too: the script refuses if that row now
        // holds a different item (list edited elsewhere in the meantime).
        mutate(c, "toggle", new String[][]{
                {"row", String.valueOf(item.row)},
                {"done", item.done ? "TRUE" : "FALSE"},
                {"item", item.title}});
    }

    /** Delete checked rows server-side, keeping unchecked items. */
    public static void clearCompletedShopping(Context c) throws Exception {
        mutate(c, "clear", null);
    }

    // ---------- Dinner ----------

    /**
     * Returns DinnerLink.Entry[7] Mon..Sun, each holding its entry list
     * (menu/recipeId are the joined/first-linked derived view). Parsing
     * lives in DinnerLink so it is desktop-tested; a script that
     * predates multi-entry just yields legacy single entries.
     */
    public static DinnerLink.Entry[] readDinnerEntries(Context c)
            throws Exception {
        JSONArray vals = getData(c, false).optJSONArray("dinner");
        return DinnerLink.parse(vals == null ? null : vals.toString());
    }

    /** Returns String[7] Mon..Sun ("" when blank / day row missing). */
    public static String[] readDinner(Context c) throws Exception {
        DinnerLink.Entry[] entries = readDinnerEntries(c);
        String[] out = new String[7];
        for (int i = 0; i < 7; i++) out[i] = entries[i].menu;
        return out;
    }

    public static void writeDinner(Context c, int dayIdx, String menu)
            throws Exception {
        writeDinner(c, dayIdx, menu, "");
    }

    /**
     * Legacy single-entry write: one day's menu + recipeId ("" clears
     * the link) as action=dinner. Kept for the old-script fallback in
     * MainActivity; the edit dialog writes dinnerEntries instead. An
     * "Unknown action" answer retries once as dinnerSet (the name
     * Recipe Box uses) with the same params.
     */
    public static void writeDinner(Context c, int dayIdx, String menu,
                                   String recipeId) throws Exception {
        String[][] params = DinnerLink.writeParams(dayIdx, menu, recipeId);
        try {
            mutate(c, "dinner", params);
        } catch (Exception e) {
            if (!ShiftEntry.isUnknownAction(e.getMessage())) throw e;
            Logg.log("dinner action unknown, retrying as dinnerSet");
            mutate(c, "dinnerSet", params);
        }
    }

    /**
     * Write one day's full entry list (v2.6.0) as action=dinnerEntries:
     * the script stores B = names joined " + " and C = the entries JSON
     * (empty list clears both). Throws "Unknown action: dinnerEntries"
     * on a pre-v2.6.0 script — the caller falls back to the legacy
     * single write (joined text + first link) and tells Matthew to
     * redeploy Code.gs, so no dinner text is lost either way.
     */
    public static void writeDinnerEntries(Context c, int dayIdx,
                                          List<DinnerLink.Item> items)
            throws Exception {
        mutate(c, "dinnerEntries",
                DinnerLink.entriesWriteParams(dayIdx, items));
    }

    /**
     * Write one day's cooking notes (v2.6.1) as action=dinnerNotes:
     * column D only, empty clears D only, dishes untouched. Throws
     * "Unknown action: dinnerNotes" on a pre-v2.6.1 script — the
     * caller keeps the note locally and tells Matthew to redeploy.
     */
    public static void writeDinnerNotes(Context c, int dayIdx, String notes)
            throws Exception {
        mutate(c, "dinnerNotes", DinnerLink.notesWriteParams(dayIdx, notes));
    }

    /**
     * Manual fresh-week reset (v2.6.1): action=dinnerClearWeek clears
     * menu + entries + notes on all 7 day rows server-side. Throws
     * "Unknown action: dinnerClearWeek" on a pre-v2.6.1 script — the
     * caller falls back to per-day legacy clears (notes may remain).
     */
    public static void clearDinnerWeek(Context c) throws Exception {
        mutate(c, "dinnerClearWeek", null);
    }

    // ---------- Keegan shifts -> Google Calendar (v2.4.0) ----------
    // iCal feeds are read-only, so shift writes ride the same Apps
    // Script: it runs as Matthew and CalendarApp.createEvent() puts
    // the shift on his real calendar. Requires the v2.4.0 Code.gs
    // redeployed as a new version (old script answers
    // "Unknown action: addShift" — ShiftEntry.isUnknownAction).

    /** Create a calendar event; returns the raw JSON body (eventId +
     *  calendarName inside, parsed by ShiftEntry). */
    public static String addShift(Context c, String title, long startMs,
                                  long endMs, String location, String calendar,
                                  String inviteEmail, boolean sendInvites)
            throws Exception {
        return addShift(c, title, startMs, endMs, location, calendar,
                inviteEmail, sendInvites, ShiftEntry.DESCRIPTION);
    }

    /** Add Event (v2.15.7 fix 8): same addShift action and
     *  calendar/invite handling, with the caller's notes as the
     *  event description. */
    public static String addShift(Context c, String title, long startMs,
                                  long endMs, String location, String calendar,
                                  String inviteEmail, boolean sendInvites,
                                  String description)
            throws Exception {
        JSONObject j = mutate(c, "addShift", ShiftEntry.addParams(
                title, startMs, endMs, location, calendar,
                inviteEmail, sendInvites, description));
        return j.toString();
    }

    /** Delete a calendar event by id when known, else title+start. */
    public static String deleteShift(Context c, String eventId, String title,
                                     long startMs, String calendar)
            throws Exception {
        JSONObject j = mutate(c, "deleteShift",
                ShiftEntry.deleteParams(eventId, title, startMs, calendar));
        return j.toString();
    }

    private GoogleSheets() {}
}
