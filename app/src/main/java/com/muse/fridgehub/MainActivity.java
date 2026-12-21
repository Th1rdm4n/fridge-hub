package com.muse.fridgehub;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.NumberPicker;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONObject;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Fridge Hub — kitchen kiosk for Fire HD 8 (2017, API 22).
 * Tabs: CALENDAR / KEEGAN'S WORK / FUTSAL / DINNER / SHOPPING /
 * WEATHER+SPORTS / SETTINGS.
 * Framework-only, programmatic views, all network off main thread.
 */
public class MainActivity extends Activity {
    private static final int TAB_CAL = 0, TAB_KEEGAN = 1, TAB_FUTSAL = 2,
            TAB_DINNER = 3, TAB_SHOP = 4, TAB_WX = 5, TAB_SET = 6;
    private static final String[] TAB_NAMES =
            {"CALENDAR", "KEEGAN'S WORK", "FUTSAL", "DINNER", "SHOPPING",
             "WEATHER + SPORTS", "⚙"};
    private static final int[] CAL_COLORS =
            {Retro.ORANGE, Retro.TEAL, Retro.MUSTARD};
    private static final String[] DAYS = {"Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"};
    private static final String[] DAYS_FULL =
            {"Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"};

    private SharedPreferences prefs;
    private FrameLayout content;
    private TextView clockView, dateView, statusView;
    private Button[] tabButtons = new Button[TAB_NAMES.length];
    private int tab = TAB_CAL;
    private final Handler handler = new Handler();

    private List<ICal.Event> events = new ArrayList<ICal.Event>();
    private boolean eventsStale = false, eventsDemo = false, fetchingCal = false;
    private long lastCalFetch = 0, lastWxFetch = 0;
    private JSONObject weather;
    private String sportsNext = "", sportsLast = "", sportsRecord = "";
    private List<GoogleSheets.Item> shopItems = new ArrayList<GoogleSheets.Item>();
    private boolean shopLoaded = false, shopStale = false;
    private long lastSheetPoll = 0;
    private String syncStatus = "";
    // v2.0 month view state
    private int calYear, calMonth; // month 0-11
    private long selectedDayMs = 0;
    // Ambient Weather station
    private Ambient.Station station;
    private long lastAmbientFetch = 0, stationUpdatedMs = 0;
    private String stationError = "";
    private double prevPressure = Double.NaN;

    // ---------- lifecycle / shell ----------

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        prefs = GoogleSheets.prefs(this);
        Logg.log("Fridge Hub start");
        buildShell();
        hideSystemBars();
        applyKeepOn();
        applyDim();
        Calendar nowCal = Calendar.getInstance();
        calYear = nowCal.get(Calendar.YEAR);
        calMonth = nowCal.get(Calendar.MONTH);
        keeganYear = calYear;
        keeganMonth = calMonth;
        loadPending();
        // v2.4.4: bare "Walmart Pittsburgh Mills" default location
        // wouldn't geocode for LEAVE BY — migrate stored default +
        // pending shifts to the full street address (custom values
        // preserved).
        String migratedLoc = ShiftEntry.migrateDefaultLocation(
                prefs.getString("keegan_default_location", null));
        if (migratedLoc != null)
            prefs.edit().putString("keegan_default_location", migratedLoc).apply();
        if (ShiftEntry.migratePendingLocations(pendingShifts) > 0)
            savePending();
        // v2.4.1: old keyword default "Keegan, Walmart" pulled in
        // dentist appts etc. — migrate stored value once (custom
        // edits beyond the old default are preserved).
        String migratedKw = KeeganWork.migrateKeywords(
                prefs.getString("keegan_keywords", null));
        if (migratedKw != null)
            prefs.edit().putString("keegan_keywords", migratedKw).apply();
        selectedDayMs = startOfDay(System.currentTimeMillis());
        loadCached();
        showTab(TAB_CAL);
        refreshCalendar(false);
        refreshWeatherSports(false);
        refreshAmbient(false);
        handler.postDelayed(tick, 30000);
    }

    @Override protected void onDestroy() {
        handler.removeCallbacks(tick);
        super.onDestroy();
    }

    @Override protected void onResume() {
        super.onResume();
        hideSystemBars();
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideSystemBars();
    }

    // Kiosk feel: hide system bars (swipe brings them back briefly).
    // Deliberately NO LAYOUT_HIDE_NAVIGATION / LAYOUT_FULLSCREEN: Fire OS
    // keeps the nav bar visible despite immersive flags (seen in Dec 19
    // on-device photos), and laying out behind it clipped the bottom
    // content row under the bar. Without the LAYOUT_* flags, if the bar
    // insists on showing, content insets above it instead of clipping.
    private void hideSystemBars() {
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }

    private final Runnable tick = new Runnable() {
        public void run() {
            updateClock();
            applyDim();
            long now = System.currentTimeMillis();
            if (now - lastCalFetch > 15 * 60000L) refreshCalendar(false);
            if (now - lastWxFetch > 30 * 60000L) refreshWeatherSports(false);
            if (now - lastAmbientFetch > 5 * 60000L) refreshAmbient(false);
            if ((tab == TAB_SHOP || tab == TAB_DINNER)
                    && GoogleSheets.connected(MainActivity.this)
                    && now - lastSheetPoll > 3 * 60000L) {
                lastSheetPoll = now;
                if (tab == TAB_SHOP) refreshShopping(); else pullDinner();
            }
            if (tab == TAB_CAL || tab == TAB_KEEGAN || tab == TAB_FUTSAL) render();
            handler.postDelayed(this, 30000);
        }
    };

    private void buildShell() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Retro.CREAM_PANEL);

        // orange wave accent band (wall-calendar inspiration)
        root.addView(new WaveView(this), new LinearLayout.LayoutParams(-1, dp(20)));

        // header: title | clock/date | status
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(16), dp(6), dp(16), dp(2));
        TextView title = text("FRIDGE HUB", 26, Retro.ORANGE_DARK, true);
        header.addView(title);
        LinearLayout mid = new LinearLayout(this);
        mid.setOrientation(LinearLayout.VERTICAL);
        mid.setGravity(Gravity.CENTER);
        clockView = text("", 34, Retro.CHOC, true);
        clockView.setGravity(Gravity.CENTER);
        dateView = text("", 16, Retro.FADED, false);
        dateView.setGravity(Gravity.CENTER);
        mid.addView(clockView);
        mid.addView(dateView);
        header.addView(mid, new LinearLayout.LayoutParams(0, -2, 1f));
        statusView = text("", 13, Retro.FADED, false);
        statusView.setGravity(Gravity.RIGHT);
        header.addView(statusView, new LinearLayout.LayoutParams(dp(220), -2));
        root.addView(header);
        updateClock();

        // tab bar
        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setPadding(dp(10), dp(4), dp(10), dp(8));
        for (int i = 0; i < TAB_NAMES.length; i++) {
            final int idx = i;
            Button b = new Button(this);
            b.setText(TAB_NAMES[i]);
            b.setTextSize(i == TAB_SET ? 24 : 15);
            b.setTypeface(Retro.HEAD);
            b.setAllCaps(false);
            b.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { showTab(idx); }
            });
            tabButtons[i] = b;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    i == TAB_SET ? dp(64) : 0, dp(56), i == TAB_SET ? 0 : 1f);
            lp.setMargins(dp(3), 0, dp(3), 0);
            tabs.addView(b, lp);
        }
        root.addView(tabs);

        content = new FrameLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(-1, 0, 1f));
        setContentView(root);
        hideSystemBars();
    }

    private void showTab(int t) {
        tab = t;
        for (int i = 0; i < tabButtons.length; i++) {
            boolean sel = i == t;
            tabButtons[i].setBackground(rounded(sel ? Retro.ORANGE : Retro.CREAM, 14));
            tabButtons[i].setTextColor(sel ? Color.WHITE : Retro.CHOC);
        }
        if (t == TAB_SHOP) refreshShopping();
        if (t == TAB_DINNER) pullDinner();
        render();
    }

    private void render() {
        content.removeAllViews();
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(16), dp(4), dp(16), dp(64)); // clear of nav bar
        sv.addView(page, new ScrollView.LayoutParams(-1, -2));
        content.addView(sv);
        try {
            switch (tab) {
                case TAB_CAL: renderCalendar(page); break;
                case TAB_KEEGAN: renderKeegan(page); break;
                case TAB_FUTSAL: renderFutsal(page); break;
                case TAB_DINNER: renderDinner(page); break;
                case TAB_SHOP: renderShopping(page); break;
                case TAB_WX: renderWeather(page); break;
                case TAB_SET: renderSettings(page); break;
            }
        } catch (Exception e) {
            Logg.log("render error: " + e);
            page.addView(text("Something went wrong drawing this tab.\n" + e.getMessage(),
                    18, Retro.DEEP_RED, false));
        }
        updateStatus();
    }

    private void updateClock() {
        if (clockView == null) return;
        Date now = new Date();
        clockView.setText(new SimpleDateFormat("h:mm a", Locale.US).format(now));
        dateView.setText(new SimpleDateFormat("EEEE, MMMM d", Locale.US).format(now));
    }

    private void updateStatus() {
        StringBuilder sb = new StringBuilder();
        if (eventsDemo) sb.append("Demo calendar — add iCal URL in ⚙\n");
        else if (eventsStale) sb.append("⚠ Calendar may be stale\n");
        else if (lastCalFetch > 0) sb.append("Calendar updated ")
                .append(new SimpleDateFormat("h:mm a", Locale.US)
                        .format(new Date(lastCalFetch))).append('\n');
        if (station != null && station.hasData())
            sb.append("Backyard ").append(Math.round(station.tempF)).append("°F\n");
        sb.append(GoogleSheets.connected(this) ? "Google Sheet: connected"
                : "Google Sheet: not connected");
        statusView.setText(sb.toString());
    }

    private void applyKeepOn() {
        if (prefs.getBoolean("keep_on", true))
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    private void applyDim() {
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        boolean dim = false;
        if (prefs.getBoolean("night_dim", true)) {
            int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
            dim = h >= 22 || h < 6;
        }
        lp.screenBrightness = dim ? 0.08f : -1f; // -1 = system default
        getWindow().setAttributes(lp);
    }

    // ---------- small UI helpers ----------

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private TextView text(String s, float size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setTypeface(bold ? Retro.HEAD : Retro.BODY);
        return t;
    }

    private GradientDrawable rounded(int color, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    private GradientDrawable cardBg() {
        GradientDrawable g = rounded(Retro.CARD, 16);
        g.setStroke(dp(1), Retro.LINE_GREY);
        return g;
    }

    private GradientDrawable cellBg(int fill, int strokeColor, int strokeDp) {
        GradientDrawable g = rounded(fill, 10);
        if (strokeDp > 0) g.setStroke(dp(strokeDp), strokeColor);
        return g;
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(cardBg());
        c.setPadding(dp(16), dp(12), dp(16), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, dp(5), 0, dp(5));
        c.setLayoutParams(lp);
        return c;
    }

    private Button bigButton(String label, int bg) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(17);
        b.setTypeface(Retro.HEAD);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setBackground(rounded(bg, 10));
        b.setMinHeight(dp(52));
        return b;
    }

    /**
     * Compact orange-outline pill (v2.6.1 dinner EDIT / NOTES):
     * cream fill, orange text + border, small enough that EDIT and
     * NOTES sit side by side in a Duet landscape day cell. filled =
     * soft-orange tint (a note exists on that day).
     */
    private Button pillButton(String label, boolean filled) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(14);
        b.setTypeface(Retro.HEAD);
        b.setAllCaps(false);
        b.setTextColor(Retro.ORANGE_DARK);
        GradientDrawable bg = rounded(
                filled ? Retro.ORANGE_SOFT : Retro.CREAM, 20);
        bg.setStroke(dp(2), Retro.ORANGE_DARK);
        b.setBackground(bg);
        b.setMinHeight(dp(40));
        b.setMinimumHeight(dp(40));
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setPadding(dp(6), dp(4), dp(6), dp(4));
        return b;
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }

    private void bg(final Runnable r) {
        new Thread(new Runnable() {
            public void run() {
                try { r.run(); }
                catch (Exception e) { Logg.log("bg error: " + e); }
            }
        }).start();
    }

    private void ui(Runnable r) { runOnUiThread(r); }

    // ---------- calendar data ----------

    private void loadCached() {
        String wx = prefs.getString("wx_cache", "");
        if (wx.length() > 0) {
            try { weather = new JSONObject(wx); } catch (Exception ignored) {}
        }
        sportsNext = prefs.getString("sports_next", "");
        sportsLast = prefs.getString("sports_last", "");
        sportsRecord = prefs.getString("sports_record", "");
        String amb = prefs.getString("ambient_cache", "");
        if (amb.length() > 0) {
            try {
                station = Ambient.parse(amb);
                stationUpdatedMs = prefs.getLong("ambient_cache_ms", 0);
            } catch (Exception ignored) {}
        }
        String pp = prefs.getString("ambient_prev_pressure", "");
        if (pp.length() > 0) {
            try { prevPressure = Double.parseDouble(pp); } catch (Exception ignored) {}
        }
        if (!hasCalUrls()) events = demoEvents();
    }

    private boolean hasCalUrls() {
        for (int i = 0; i < 3; i++)
            if (prefs.getString("ical_url_" + i, "").trim().length() > 0) return true;
        return false;
    }

    private void refreshCalendar(final boolean manual) {
        if (fetchingCal) return;
        if (!hasCalUrls()) {
            events = demoEvents();
            eventsDemo = true;
            if (tab == TAB_CAL || tab == TAB_KEEGAN || tab == TAB_FUTSAL) render();
            return;
        }
        fetchingCal = true;
        bg(new Runnable() {
            public void run() {
                long now = System.currentTimeMillis();
                long winStart = startOfDay(now) - 45L * 86400000L;
                long winEnd = now + 120L * 86400000L;
                List<ICal.Event> all = new ArrayList<ICal.Event>();
                boolean anyOk = false, anyFail = false;
                for (int i = 0; i < 3; i++) {
                    String url = prefs.getString("ical_url_" + i, "").trim();
                    if (url.length() == 0) continue;
                    String label = prefs.getString("ical_label_" + i, "Calendar " + (i + 1));
                    try {
                        Http.Resp r = Http.get(url, null);
                        if (r.code != 200) throw new Exception("HTTP " + r.code);
                        List<ICal.Event> ev = ICal.parse(r.body, label,
                                CAL_COLORS[i], winStart, winEnd);
                        Logg.log("iCal " + label + ": " + ev.size() + " events");
                        all.addAll(ev);
                        anyOk = true;
                    } catch (Exception e) {
                        anyFail = true;
                        Logg.log("iCal fetch failed (" + label + "): " + e.getMessage());
                    }
                }
                Collections.sort(all, new Comparator<ICal.Event>() {
                    public int compare(ICal.Event a, ICal.Event b) {
                        return a.startMs < b.startMs ? -1 : (a.startMs > b.startMs ? 1 : 0);
                    }
                });
                final List<ICal.Event> result = all;
                final boolean ok = anyOk, fail = anyFail;
                ui(new Runnable() {
                    public void run() {
                        fetchingCal = false;
                        if (ok) {
                            events = result;
                            eventsDemo = false;
                            eventsStale = fail;
                            lastCalFetch = System.currentTimeMillis();
                        } else {
                            eventsStale = true; // keep last good data on screen
                            if (manual) toast("Calendar refresh failed — showing last good data");
                        }
                        if (tab == TAB_CAL || tab == TAB_KEEGAN || tab == TAB_FUTSAL) render();
                        else updateStatus();
                    }
                });
            }
        });
    }

    private List<ICal.Event> demoEvents() {
        List<ICal.Event> out = new ArrayList<ICal.Event>();
        long today = startOfDay(System.currentTimeMillis());
        out.add(demo("Demo: Lochy futsal practice", "Huston Middle School",
                today + 19 * 3600000L + 1800000L, 90, 1));
        out.add(demo("Demo: Family dinner at home", "", today + 18 * 3600000L, 60, 0));
        out.add(demo("Demo: Dragons Futsal game vs Landsharks U12",
                "All American FH, Court 1", today + 86400000L + 12 * 3600000L, 60, 1));
        out.add(demo("Demo: Keegan work shift", ShiftEntry.DEFAULT_LOCATION,
                today + 86400000L + 16 * 3600000L, 240, 2));
        out.add(demo("Demo: Trash night", "", today + 2 * 86400000L + 20 * 3600000L, 30, 0));
        Collections.sort(out, new Comparator<ICal.Event>() {
            public int compare(ICal.Event a, ICal.Event b) {
                return a.startMs < b.startMs ? -1 : 1;
            }
        });
        return out;
    }

    private ICal.Event demo(String title, String loc, long start, int mins, int calIdx) {
        ICal.Event e = new ICal.Event();
        e.title = title; e.location = loc; e.startMs = start;
        e.endMs = start + mins * 60000L;
        e.calendarLabel = "Demo";
        e.color = CAL_COLORS[calIdx];
        return e;
    }

    private long startOfDay(long ms) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(ms);
        c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    private String timeRange(ICal.Event e) {
        if (e.allDay) return "All day";
        SimpleDateFormat f = new SimpleDateFormat("h:mm a", Locale.US);
        return f.format(new Date(e.startMs)) + " – " + f.format(new Date(e.endMs));
    }

    private View eventRow(ICal.Event e, boolean big) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        View dot = new View(this);
        dot.setBackground(rounded(e.color, 6));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(12), dp(big ? 44 : 34));
        dlp.setMargins(0, dp(4), dp(12), dp(4));
        row.addView(dot, dlp);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(text(e.title, big ? 24 : 20, Retro.CHOC, true));
        col.addView(text(timeRange(e), big ? 17 : 15, Retro.FADED, false));
        if (e.location.length() > 0)
            col.addView(locationLink(e, big ? 17 : 15, Retro.ORANGE_DARK));
        row.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));
        return row;
    }

    /** Tappable location line: opens the LEAVE BY drive-time dialog. */
    private TextView locationLink(final ICal.Event e, float size, int color) {
        TextView t = text("📍 " + e.location + "  — tap for drive time",
                size, color, true);
        t.setPaintFlags(t.getPaintFlags() | Paint.UNDERLINE_TEXT_FLAG);
        t.setPadding(0, dp(3), 0, dp(3)); // finger-sized tap target
        t.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showLeaveBy(e); }
        });
        return t;
    }

    // ---------- v2.0 full-month calendar ----------

    private List<ICal.Event> eventsOnDay(long dayMs) {
        List<ICal.Event> out = new ArrayList<ICal.Event>();
        for (ICal.Event e : events)
            if (e.startMs < dayMs + 86400000L && e.endMs > dayMs) out.add(e);
        return out;
    }

    private void shiftCalMonth(int delta) {
        int[] ym = MonthGrid.shiftMonth(calYear, calMonth, delta);
        calYear = ym[0]; calMonth = ym[1];
        render();
    }

    private Button navButton(String label) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(17);
        b.setTypeface(Retro.HEAD);
        b.setAllCaps(false);
        b.setTextColor(Retro.ORANGE_DARK);
        b.setBackground(rounded(Retro.ORANGE_SOFT, 12));
        b.setMinHeight(dp(48));
        b.setPadding(dp(14), 0, dp(14), 0);
        return b;
    }

    private void renderCalendar(LinearLayout page) {
        long today = startOfDay(System.currentTimeMillis());
        if (selectedDayMs == 0) selectedDayMs = today;
        String[] monthNames = {"January","February","March","April","May","June",
                "July","August","September","October","November","December"};

        // Header band: big month + year, nav, wave underneath
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView monthTitle = text(monthNames[calMonth].toUpperCase(Locale.US), 40,
                Retro.INK, true);
        head.addView(monthTitle);
        TextView yearTitle = text("  " + calYear, 40, Retro.ORANGE, true);
        head.addView(yearTitle);
        View spacer = new View(this);
        head.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));
        Button prev = navButton("‹ Prev");
        prev.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { shiftCalMonth(-1); }
        });
        head.addView(prev);
        Button todayBtn = navButton("TODAY");
        todayBtn.setTextColor(Color.WHITE);
        todayBtn.setBackground(rounded(Retro.ORANGE, 12));
        todayBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Calendar c = Calendar.getInstance();
                calYear = c.get(Calendar.YEAR);
                calMonth = c.get(Calendar.MONTH);
                selectedDayMs = startOfDay(System.currentTimeMillis());
                render();
            }
        });
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-2, -2);
        tlp.setMargins(dp(8), 0, dp(8), 0);
        head.addView(todayBtn, tlp);
        Button next = navButton("Next ›");
        next.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { shiftCalMonth(1); }
        });
        head.addView(next);
        page.addView(head);
        page.addView(new WaveView(this), new LinearLayout.LayoutParams(-1, dp(16)));

        // Main row: month grid (left) + selected-day panel (right)
        LinearLayout main = new LinearLayout(this);
        main.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout gridCol = new LinearLayout(this);
        gridCol.setOrientation(LinearLayout.VERTICAL);

        String[] dow = {"SUN","MON","TUE","WED","THU","FRI","SAT"};
        LinearLayout chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < 7; i++) {
            TextView chip = text(dow[i], 16, Color.WHITE, true);
            chip.setGravity(Gravity.CENTER);
            chip.setBackground(rounded(i == 0 || i == 6 ? Retro.RED : Retro.ORANGE, 8));
            chip.setPadding(0, dp(5), 0, dp(5));
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, -2, 1f);
            clp.setMargins(dp(2), dp(2), dp(2), dp(4));
            chips.addView(chip, clp);
        }
        gridCol.addView(chips);

        int heightDp = (int) (getResources().getDisplayMetrics().heightPixels
                / getResources().getDisplayMetrics().density);
        int cellH = Math.max(52, Math.min(92, (heightDp - 290) / 6));
        int maxTitles = cellH >= 84 ? 3 : 2;

        for (int row = 0; row < 6; row++) {
            LinearLayout week = new LinearLayout(this);
            week.setOrientation(LinearLayout.HORIZONTAL);
            for (int col = 0; col < 7; col++) {
                final long dayMs = MonthGrid.cellDayMs(calYear, calMonth, row, col);
                boolean inMonth = MonthGrid.inMonth(dayMs, calYear, calMonth);
                boolean isToday = dayMs == today;
                boolean isSelected = dayMs == selectedDayMs;
                boolean weekend = col == 0 || col == 6;
                Calendar dc = Calendar.getInstance();
                dc.setTimeInMillis(dayMs);
                int dayNum = dc.get(Calendar.DAY_OF_MONTH);

                LinearLayout cell = new LinearLayout(this);
                cell.setOrientation(LinearLayout.VERTICAL);
                cell.setPadding(dp(6), dp(3), dp(6), dp(3));
                int fill = isToday ? Retro.ORANGE
                        : (inMonth ? Color.WHITE : Retro.CREAM);
                cell.setBackground(cellBg(fill,
                        isSelected && !isToday ? Retro.TEAL : Retro.LINE_GREY,
                        isSelected && !isToday ? 3 : 1));
                TextView num = text(String.valueOf(dayNum), 19,
                        isToday ? Color.WHITE
                                : (!inMonth ? Retro.GREY
                                : (weekend ? Retro.RED : Retro.INK)), true);
                cell.addView(num);
                List<ICal.Event> dayEvents = eventsOnDay(dayMs);
                int shown = Math.min(maxTitles, dayEvents.size());
                for (int i = 0; i < shown; i++) {
                    ICal.Event e = dayEvents.get(i);
                    TextView et = text("● " + e.title, 11,
                            isToday ? Color.WHITE : e.color, true);
                    et.setSingleLine(true);
                    et.setEllipsize(android.text.TextUtils.TruncateAt.END);
                    cell.addView(et);
                }
                if (dayEvents.size() > shown) {
                    cell.addView(text("+" + (dayEvents.size() - shown) + " more", 11,
                            isToday ? Color.WHITE : Retro.GREY, false));
                }
                cell.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        selectedDayMs = dayMs;
                        Calendar c = Calendar.getInstance();
                        c.setTimeInMillis(dayMs);
                        if (c.get(Calendar.MONTH) != calMonth
                                || c.get(Calendar.YEAR) != calYear) {
                            calYear = c.get(Calendar.YEAR);
                            calMonth = c.get(Calendar.MONTH);
                        }
                        render();
                    }
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(cellH), 1f);
                lp.setMargins(dp(2), dp(2), dp(2), dp(2));
                week.addView(cell, lp);
            }
            gridCol.addView(week);
        }
        main.addView(gridCol, new LinearLayout.LayoutParams(0, -2, 2.6f));

        // Selected-day panel + next-month mini calendar
        LinearLayout side = new LinearLayout(this);
        side.setOrientation(LinearLayout.VERTICAL);
        side.setPadding(dp(12), 0, 0, 0);
        LinearLayout dayCard = card();
        String dayTitle = new SimpleDateFormat("EEEE, MMMM d", Locale.US)
                .format(new Date(selectedDayMs));
        dayCard.addView(text(dayTitle.toUpperCase(Locale.US), 19, Retro.ORANGE_DARK, true));
        List<ICal.Event> sel = eventsOnDay(selectedDayMs);
        if (sel.isEmpty()) {
            dayCard.addView(text("Nothing scheduled. 🎉", 19, Retro.INK, false));
        } else {
            for (ICal.Event e : sel) dayCard.addView(eventRow(e, false));
        }
        side.addView(dayCard);
        side.addView(miniMonthCard());
        Button refresh = bigButton("↻  Refresh calendar", Retro.TEAL);
        refresh.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { refreshCalendar(true); toast("Refreshing…"); }
        });
        side.addView(refresh);
        main.addView(side, new LinearLayout.LayoutParams(0, -2, 1f));
        page.addView(main);
    }

    private View miniMonthCard() {
        int[] ym = MonthGrid.shiftMonth(calYear, calMonth, 1);
        String[] monthNames = {"January","February","March","April","May","June",
                "July","August","September","October","November","December"};
        LinearLayout c = card();
        c.addView(text(monthNames[ym[1]] + " " + ym[0], 17, Retro.ORANGE_DARK, true));
        long today = startOfDay(System.currentTimeMillis());
        StringBuilder sb = new StringBuilder("Su Mo Tu We Th Fr Sa\n");
        for (int row = 0; row < 6; row++) {
            StringBuilder line = new StringBuilder();
            for (int col = 0; col < 7; col++) {
                long dayMs = MonthGrid.cellDayMs(ym[0], ym[1], row, col);
                if (!MonthGrid.inMonth(dayMs, ym[0], ym[1])) {
                    line.append("   ");
                } else {
                    Calendar dc = Calendar.getInstance();
                    dc.setTimeInMillis(dayMs);
                    int n = dc.get(Calendar.DAY_OF_MONTH);
                    if (dayMs == today) line.append(String.format(Locale.US, "[%d]", n));
                    else line.append(String.format(Locale.US, "%2d ", n));
                }
            }
            if (line.toString().trim().length() > 0) sb.append(line).append('\n');
        }
        TextView t = text(sb.toString().trim(), 14, Retro.INK, false);
        t.setTypeface(Retro.MONO);
        c.addView(t);
        return c;
    }


    // ---------- Keegan's Work (v2.3.0 tab, v2.4.0 manual entry) ----------
    // Keyword-filtered iCal events + shifts entered on the fridge:
    // tap a day in the mini month -> time wheels -> Apps Script writes
    // the event to Google Calendar (iCal feeds are read-only) and
    // invites Kelly. Local pending list bridges iCal feed lag.

    private List<ShiftEntry.Pending> pendingShifts =
            new ArrayList<ShiftEntry.Pending>();
    private int keeganYear, keeganMonth; // mini-month state, month 0-11

    private void loadPending() {
        pendingShifts = ShiftEntry.parse(
                prefs.getString("keegan_pending_shifts", ""));
    }

    private void savePending() {
        prefs.edit().putString("keegan_pending_shifts",
                ShiftEntry.serialize(pendingShifts)).apply();
    }

    /** Feed events + pending shifts the feed hasn't caught up to,
     *  minus just-deleted tombstones. Prunes/saves pending as a side
     *  effect when the feed catches up. */
    private List<ICal.Event> keeganMerged() {
        long now = System.currentTimeMillis();
        List<ShiftEntry.Pending> pruned =
                ShiftEntry.prune(pendingShifts, events, now);
        if (pruned.size() != pendingShifts.size()) {
            pendingShifts = pruned;
            savePending();
        }
        List<ICal.Event> merged = ShiftEntry.merge(
                events, pendingShifts, Retro.ORANGE);
        List<String> tomb = ShiftEntry.liveTombstones(
                prefs.getString("keegan_deleted_shifts", ""), now);
        if (!tomb.isEmpty()) {
            List<ICal.Event> kept = new ArrayList<ICal.Event>();
            for (ICal.Event e : merged)
                if (!ShiftEntry.isTombstoned(e, tomb)) kept.add(e);
            merged = kept;
        }
        return merged;
    }

    private List<ICal.Event> shiftsOnDay(List<ICal.Event> matched, long dayMs) {
        List<ICal.Event> out = new ArrayList<ICal.Event>();
        for (ICal.Event e : matched)
            if (e.startMs < dayMs + 86400000L && e.endMs > dayMs) out.add(e);
        return out;
    }

    private void renderKeegan(LinearLayout page) {
        String kwRaw = prefs.getString("keegan_keywords",
                KeeganWork.DEFAULT_KEYWORDS);
        List<String> keys = KeeganWork.parseKeywords(kwRaw);
        long now = System.currentTimeMillis();
        List<ICal.Event> merged = keeganMerged();
        List<ICal.Event> allMatched = new ArrayList<ICal.Event>();
        for (ICal.Event e : merged)
            if (KeeganWork.isShift(e, keys)) allMatched.add(e);
        List<ICal.Event> shifts = KeeganWork.upcoming(merged, keys, now);
        KeeganWork.Week week = KeeganWork.thisWeek(allMatched, now);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout headCol = new LinearLayout(this);
        headCol.setOrientation(LinearLayout.VERTICAL);
        headCol.addView(text("KEEGAN'S WORK — WALMART", 22,
                Retro.ORANGE_DARK, true));
        headCol.addView(text("This week: " + week.shifts
                + (week.shifts == 1 ? " shift" : " shifts") + " · "
                + KeeganWork.fmtHours(week.hours) + " hrs"
                + "   •   Tap a day to add a shift", 17, Retro.CHOC, true));
        head.addView(headCol, new LinearLayout.LayoutParams(0, -2, 1f));
        Button addBtn = bigButton("＋ ADD SHIFT", Retro.ORANGE);
        addBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                showAddShift(startOfDay(System.currentTimeMillis()));
            }
        });
        head.addView(addBtn, new LinearLayout.LayoutParams(dp(220), -2));
        page.addView(head);

        if (shifts.isEmpty()) {
            LinearLayout c = card();
            c.addView(text("No upcoming shifts yet.", 22, Retro.CHOC, true));
            c.addView(text("Tap a day in the calendar below, spin the "
                    + "start/end wheels, and SAVE SHIFT — it goes onto "
                    + "the Google Calendar (and invites Kelly), then "
                    + "shows here right away. Calendar events matching: "
                    + kwRaw + " (⚙ Settings → Calendars).",
                    16, Retro.FADED, false));
            page.addView(c);
        } else {
            ICal.Event next = shifts.get(0);
            boolean inProgress = now >= next.startMs && now < next.endMs;
            LinearLayout hero = card();
            hero.setBackground(rounded(Retro.PANEL_DARK, 12));
            hero.setPadding(dp(16), dp(8), dp(16), dp(8));
            hero.addView(text(inProgress ? "ON SHIFT NOW" : "NEXT SHIFT",
                    16, Retro.HARVEST_GOLD, true));
            hero.addView(text(next.title, 26, Color.WHITE, true));
            String when = new SimpleDateFormat("EEEE MMM d", Locale.US)
                    .format(new Date(next.startMs)) + "  •  " + timeRange(next);
            String dur = KeeganWork.durationLabel(next);
            if (dur.length() > 0) when += "  (" + dur + ")";
            if (next.pending) when += "  •  just added";
            hero.addView(text(when, 19, Retro.CREAM, false));
            if (next.location.length() > 0)
                hero.addView(locationLink(next, 17, Retro.HARVEST_GOLD));
            hero.addView(text(inProgress
                    ? "Ends " + new SimpleDateFormat("h:mm a", Locale.US)
                            .format(new Date(next.endMs))
                    : countdown(next.startMs), 21, Retro.HARVEST_GOLD, true));
            page.addView(hero);
        }

        // Mini month (tap a day to add) + upcoming list, side by side.
        LinearLayout main = new LinearLayout(this);
        main.setOrientation(LinearLayout.HORIZONTAL);
        main.addView(keeganMonthGrid(allMatched),
                new LinearLayout.LayoutParams(0, -2, 1.05f));

        LinearLayout upCol = new LinearLayout(this);
        upCol.setOrientation(LinearLayout.VERTICAL);
        upCol.setPadding(dp(12), 0, 0, 0);
        upCol.addView(text("UPCOMING SHIFTS", 18, Retro.ORANGE_DARK, true));
        upCol.addView(text("Tap a shift to delete it.", 14,
                Retro.FADED, false));
        LinearLayout c = card();
        if (shifts.isEmpty()) {
            c.addView(text("Nothing scheduled — tap a day on the left.",
                    17, Retro.FADED, false));
        }
        SimpleDateFormat dayFmt = new SimpleDateFormat("EEE MMM d", Locale.US);
        int shown = 0;
        for (final ICal.Event e : shifts) {
            if (shown++ >= 20) break;
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(4), dp(4), dp(4), dp(4));
            row.addView(text(dayFmt.format(new Date(e.startMs)), 18,
                    Retro.ORANGE_DARK, true),
                    new LinearLayout.LayoutParams(dp(120), -2));
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.addView(text(e.title, 20, Retro.CHOC, true));
            String tr = timeRange(e);
            String d = KeeganWork.durationLabel(e);
            if (d.length() > 0) tr += "  (" + d + ")";
            if (e.pending) tr += "  •  just added";
            col.addView(text(tr, 15, Retro.FADED, false));
            if (e.location.length() > 0)
                col.addView(locationLink(e, 15, Retro.ORANGE_DARK));
            row.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));
            row.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { showShiftOptions(e); }
            });
            c.addView(row);
        }
        upCol.addView(c);
        if (shifts.size() > 20)
            upCol.addView(text("+ " + (shifts.size() - 20) + " more shifts",
                    15, Retro.FADED, false));
        main.addView(upCol, new LinearLayout.LayoutParams(0, -2, 1f));
        page.addView(main);
    }

    /** Compact month grid for the Keegan tab; shift days dotted,
     *  tap any day to add (or see/add-another on a shift day). */
    private View keeganMonthGrid(final List<ICal.Event> allMatched) {
        String[] monthNames = {"January","February","March","April","May",
                "June","July","August","September","October","November",
                "December"};
        LinearLayout gridCol = new LinearLayout(this);
        gridCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout nav = new LinearLayout(this);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        nav.setGravity(Gravity.CENTER_VERTICAL);
        Button prev = navButton("‹");
        prev.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                int[] ym = MonthGrid.shiftMonth(keeganYear, keeganMonth, -1);
                keeganYear = ym[0]; keeganMonth = ym[1]; render();
            }
        });
        nav.addView(prev);
        TextView mt = text(monthNames[keeganMonth] + " " + keeganYear,
                22, Retro.INK, true);
        mt.setGravity(Gravity.CENTER);
        nav.addView(mt, new LinearLayout.LayoutParams(0, -2, 1f));
        Button next = navButton("›");
        next.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                int[] ym = MonthGrid.shiftMonth(keeganYear, keeganMonth, 1);
                keeganYear = ym[0]; keeganMonth = ym[1]; render();
            }
        });
        nav.addView(next);
        gridCol.addView(nav);

        String[] dow = {"SUN","MON","TUE","WED","THU","FRI","SAT"};
        LinearLayout chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < 7; i++) {
            TextView chip = text(dow[i], 13, Color.WHITE, true);
            chip.setGravity(Gravity.CENTER);
            chip.setBackground(rounded(
                    i == 0 || i == 6 ? Retro.RED : Retro.ORANGE, 8));
            chip.setPadding(0, dp(4), 0, dp(4));
            LinearLayout.LayoutParams clp =
                    new LinearLayout.LayoutParams(0, -2, 1f);
            clp.setMargins(dp(2), dp(4), dp(2), dp(4));
            chips.addView(chip, clp);
        }
        gridCol.addView(chips);

        long today = startOfDay(System.currentTimeMillis());
        SimpleDateFormat hourFmt = new SimpleDateFormat("h:mm a", Locale.US);
        for (int row = 0; row < 6; row++) {
            LinearLayout week = new LinearLayout(this);
            week.setOrientation(LinearLayout.HORIZONTAL);
            for (int col = 0; col < 7; col++) {
                final long dayMs = MonthGrid.cellDayMs(
                        keeganYear, keeganMonth, row, col);
                boolean inMonth = MonthGrid.inMonth(
                        dayMs, keeganYear, keeganMonth);
                boolean isToday = dayMs == today;
                boolean weekend = col == 0 || col == 6;
                Calendar dc = Calendar.getInstance();
                dc.setTimeInMillis(dayMs);
                final List<ICal.Event> dayShifts =
                        shiftsOnDay(allMatched, dayMs);

                LinearLayout cell = new LinearLayout(this);
                cell.setOrientation(LinearLayout.VERTICAL);
                cell.setPadding(dp(6), dp(3), dp(6), dp(3));
                int fill = isToday ? Retro.ORANGE
                        : (inMonth ? Color.WHITE : Retro.CREAM);
                cell.setBackground(cellBg(fill, Retro.LINE_GREY, 1));
                cell.addView(text(String.valueOf(
                        dc.get(Calendar.DAY_OF_MONTH)), 18,
                        isToday ? Color.WHITE
                                : (!inMonth ? Retro.GREY
                                : (weekend ? Retro.RED : Retro.INK)), true));
                if (!dayShifts.isEmpty()) {
                    String label = "● " + hourFmt.format(
                            new Date(dayShifts.get(0).startMs));
                    if (dayShifts.size() > 1)
                        label += " +" + (dayShifts.size() - 1);
                    TextView dot = text(label, 12,
                            isToday ? Color.WHITE : Retro.ORANGE_DARK, true);
                    dot.setSingleLine(true);
                    cell.addView(dot);
                }
                cell.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        if (dayShifts.isEmpty()) showAddShift(dayMs);
                        else showKeeganDay(dayMs, dayShifts);
                    }
                });
                LinearLayout.LayoutParams lp =
                        new LinearLayout.LayoutParams(0, dp(56), 1f);
                lp.setMargins(dp(2), dp(2), dp(2), dp(2));
                week.addView(cell, lp);
            }
            gridCol.addView(week);
        }
        return gridCol;
    }

    /** Tapped a day that already has shift(s): list + add another. */
    private void showKeeganDay(final long dayMs, List<ICal.Event> dayShifts) {
        try {
            LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setPadding(dp(24), dp(12), dp(24), dp(8));
            for (final ICal.Event e : dayShifts) {
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.VERTICAL);
                row.setPadding(0, dp(6), 0, dp(6));
                row.addView(text(e.title, 21, Retro.CHOC, true));
                String tr = timeRange(e);
                String d = KeeganWork.durationLabel(e);
                if (d.length() > 0) tr += "  (" + d + ")";
                if (e.location.length() > 0) tr += "  •  " + e.location;
                row.addView(text(tr, 16, Retro.FADED, false));
                row.addView(text("Tap to delete this shift", 14,
                        Retro.ORANGE_DARK, true));
                row.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) { showShiftOptions(e); }
                });
                box.addView(row);
            }
            String title = new SimpleDateFormat("EEEE, MMMM d", Locale.US)
                    .format(new Date(dayMs));
            new AlertDialog.Builder(this)
                    .setTitle(title)
                    .setView(box)
                    .setPositiveButton("＋ ADD ANOTHER SHIFT",
                            new DialogInterface.OnClickListener() {
                                public void onClick(DialogInterface d, int w) {
                                    showAddShift(dayMs);
                                }
                            })
                    .setNegativeButton("Close", null)
                    .show();
        } catch (Exception e) {
            Logg.log("keegan day dialog error: " + e);
            toast("Couldn't open that day: " + e.getMessage());
        }
    }

    private NumberPicker wheel(int min, int max, int value,
                               String[] displayed) {
        NumberPicker p = new NumberPicker(this);
        p.setMinValue(min);
        p.setMaxValue(max);
        if (displayed != null) p.setDisplayedValues(displayed);
        p.setValue(value);
        p.setWrapSelectorWheel(true);
        p.setDescendantFocusability(NumberPicker.FOCUS_BLOCK_DESCENDANTS);
        return p;
    }

    private LinearLayout wheelCol(String label, NumberPicker p) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView t = text(label, 14, Retro.FADED, true);
        t.setGravity(Gravity.CENTER);
        col.addView(t);
        col.addView(p, new LinearLayout.LayoutParams(dp(84), dp(150)));
        return col;
    }

    /** Tap-a-day add-shift dialog: title/location, start+end time
     *  wheels, invite-Kelly toggle, SAVE writes via Apps Script. */
    private void showAddShift(final long dayMs) {
        try {
            LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setPadding(dp(24), dp(10), dp(24), dp(10));

            final EditText titleF = new EditText(this);
            titleF.setText(ShiftEntry.DEFAULT_TITLE);
            titleF.setTextSize(19);
            titleF.setSingleLine(true);
            box.addView(text("Title", 14, Retro.FADED, true));
            box.addView(titleF);
            final EditText locF = new EditText(this);
            locF.setText(prefs.getString("keegan_default_location",
                    ShiftEntry.DEFAULT_LOCATION));
            locF.setTextSize(19);
            locF.setSingleLine(true);
            box.addView(text("Location", 14, Retro.FADED, true));
            box.addView(locF);

            String[] mins = {"00", "15", "30", "45"};
            String[] ampm = {"AM", "PM"};
            final NumberPicker sHour = wheel(1, 12, 4, null);
            final NumberPicker sMin = wheel(0, 3, 0, mins);
            final NumberPicker sAmPm = wheel(0, 1, 1, ampm);
            final NumberPicker eHour = wheel(1, 12, 10, null);
            final NumberPicker eMin = wheel(0, 3, 0, mins);
            final NumberPicker eAmPm = wheel(0, 1, 1, ampm);

            LinearLayout wheels = new LinearLayout(this);
            wheels.setOrientation(LinearLayout.HORIZONTAL);
            wheels.setGravity(Gravity.CENTER);
            LinearLayout startCol = new LinearLayout(this);
            startCol.setOrientation(LinearLayout.VERTICAL);
            TextView sLab = text("START", 17, Retro.ORANGE_DARK, true);
            sLab.setGravity(Gravity.CENTER);
            startCol.addView(sLab);
            LinearLayout sRow = new LinearLayout(this);
            sRow.setOrientation(LinearLayout.HORIZONTAL);
            sRow.addView(wheelCol("Hour", sHour));
            sRow.addView(wheelCol("Min", sMin));
            sRow.addView(wheelCol("", sAmPm));
            startCol.addView(sRow);
            wheels.addView(startCol);
            TextView arrow = text("  →  ", 26, Retro.CHOC, true);
            wheels.addView(arrow);
            LinearLayout endCol = new LinearLayout(this);
            endCol.setOrientation(LinearLayout.VERTICAL);
            TextView eLab = text("END", 17, Retro.ORANGE_DARK, true);
            eLab.setGravity(Gravity.CENTER);
            endCol.addView(eLab);
            LinearLayout eRow = new LinearLayout(this);
            eRow.setOrientation(LinearLayout.HORIZONTAL);
            eRow.addView(wheelCol("Hour", eHour));
            eRow.addView(wheelCol("Min", eMin));
            eRow.addView(wheelCol("", eAmPm));
            endCol.addView(eRow);
            wheels.addView(endCol);
            box.addView(wheels);

            final TextView summary = text("", 22, Retro.CHOC, true);
            summary.setGravity(Gravity.CENTER);
            box.addView(summary);
            final TextView status = text("", 16, Retro.DEEP_RED, false);
            status.setGravity(Gravity.CENTER);
            box.addView(status);

            final CheckBox invite = new CheckBox(this);
            invite.setText("Invite Kelly (shows on her phone)");
            invite.setTextSize(18);
            invite.setChecked(true);
            box.addView(invite);
            final EditText inviteF = new EditText(this);
            inviteF.setText(prefs.getString("shift_invite_email", ""));
            inviteF.setHint("Kelly's email");
            inviteF.setTextSize(17);
            inviteF.setSingleLine(true);
            inviteF.setInputType(InputType.TYPE_CLASS_TEXT
                    | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
            box.addView(inviteF);

            final Runnable refreshSummary = new Runnable() {
                public void run() {
                    ShiftEntry.Times t = ShiftEntry.buildTimes(dayMs,
                            sHour.getValue(), sMin.getValue() * 15,
                            sAmPm.getValue() == 1,
                            eHour.getValue(), eMin.getValue() * 15,
                            eAmPm.getValue() == 1);
                    summary.setText(ShiftEntry.summary(t));
                    status.setText(t.error);
                }
            };
            NumberPicker.OnValueChangeListener wheelChanged =
                    new NumberPicker.OnValueChangeListener() {
                        public void onValueChange(NumberPicker p,
                                                  int oldV, int newV) {
                            refreshSummary.run();
                        }
                    };
            sHour.setOnValueChangedListener(wheelChanged);
            sMin.setOnValueChangedListener(wheelChanged);
            sAmPm.setOnValueChangedListener(wheelChanged);
            eHour.setOnValueChangedListener(wheelChanged);
            eMin.setOnValueChangedListener(wheelChanged);
            eAmPm.setOnValueChangedListener(wheelChanged);
            refreshSummary.run();

            ScrollView sv = new ScrollView(this);
            sv.addView(box);
            String title = "Add shift — " + new SimpleDateFormat(
                    "EEEE, MMMM d", Locale.US).format(new Date(dayMs));
            final AlertDialog dlg = new AlertDialog.Builder(this)
                    .setTitle(title)
                    .setView(sv)
                    .setPositiveButton("SAVE SHIFT", null)
                    .setNegativeButton("Cancel", null)
                    .create();
            dlg.setOnShowListener(new DialogInterface.OnShowListener() {
                public void onShow(DialogInterface d) {
                    final Button save = dlg.getButton(
                            AlertDialog.BUTTON_POSITIVE);
                    save.setOnClickListener(new View.OnClickListener() {
                        public void onClick(View v) {
                            ShiftEntry.Times t = ShiftEntry.buildTimes(dayMs,
                                    sHour.getValue(), sMin.getValue() * 15,
                                    sAmPm.getValue() == 1,
                                    eHour.getValue(), eMin.getValue() * 15,
                                    eAmPm.getValue() == 1);
                            if (t.error.length() > 0) {
                                status.setText(t.error);
                                return;
                            }
                            String inviteEmail =
                                    inviteF.getText().toString().trim();
                            if (invite.isChecked()
                                    && !ShiftEntry.looksLikeEmail(inviteEmail)) {
                                status.setText("Enter Kelly's email to "
                                        + "invite her, or uncheck the invite.");
                                return;
                            }
                            if (!GoogleSheets.connected(MainActivity.this)) {
                                status.setText("Google Sheet/Apps Script "
                                        + "isn't connected — ⚙ Settings → "
                                        + "SHARED GOOGLE SHEET → CONNECT first. "
                                        + "Shift writes ride that connection.");
                                return;
                            }
                            prefs.edit().putString("shift_invite_email",
                                    inviteEmail).apply();
                            save.setEnabled(false);
                            save.setText("SAVING…");
                            status.setText("");
                            saveShift(dlg, save, status,
                                    titleF.getText().toString(),
                                    locF.getText().toString(), t,
                                    invite.isChecked() ? inviteEmail : "",
                                    invite.isChecked());
                        }
                    });
                }
            });
            dlg.show();
        } catch (Exception e) {
            Logg.log("add shift dialog error: " + e);
            toast("Couldn't open add-shift: " + e.getMessage());
        }
    }

    private void saveShift(final AlertDialog dlg, final Button save,
                           final TextView status, final String title,
                           final String location, final ShiftEntry.Times t,
                           final String inviteEmail,
                           final boolean sendInvites) {
        final String calendar =
                prefs.getString("keegan_calendar_target", "").trim();
        bg(new Runnable() { public void run() {
            try {
                String body = GoogleSheets.addShift(MainActivity.this,
                        title, t.startMs, t.endMs, location, calendar,
                        inviteEmail, sendInvites);
                final String eventId = ShiftEntry.parseEventId(body);
                final String calName = ShiftEntry.parseCalendarName(body);
                ui(new Runnable() { public void run() {
                    ShiftEntry.Pending p = new ShiftEntry.Pending();
                    p.title = title.trim().length() == 0
                            ? ShiftEntry.DEFAULT_TITLE : title.trim();
                    p.location = location.trim();
                    p.eventId = eventId;
                    p.startMs = t.startMs;
                    p.endMs = t.endMs;
                    p.addedMs = System.currentTimeMillis();
                    pendingShifts.add(p);
                    savePending();
                    dlg.dismiss();
                    toast("Shift added to Google Calendar"
                            + (calName.length() > 0 ? " (" + calName + ")" : "")
                            + (sendInvites ? " — Kelly invited" : "")
                            + ". Showing here now; the calendar feed may "
                            + "take a while to catch up.");
                    Logg.log("shift added, pending=" + pendingShifts.size());
                    refreshCalendar(true);
                    render();
                } });
            } catch (final Exception e) {
                Logg.log("add shift failed: " + e.getMessage());
                ui(new Runnable() { public void run() {
                    save.setEnabled(true);
                    save.setText("SAVE SHIFT");
                    if (ShiftEntry.isUnknownAction(e.getMessage())) {
                        status.setText("Apps Script needs the new Code.gs "
                                + "— see the popup.");
                        new AlertDialog.Builder(MainActivity.this)
                                .setTitle("One-time Apps Script update")
                                .setMessage(ShiftEntry.REDEPLOY_HELP)
                                .setPositiveButton("OK", null)
                                .show();
                    } else {
                        status.setText("Couldn't add shift: "
                                + e.getMessage());
                    }
                } });
            }
        } });
    }

    /** Tap an upcoming shift: details + delete. */
    private void showShiftOptions(final ICal.Event e) {
        try {
            String msg = new SimpleDateFormat("EEEE, MMMM d", Locale.US)
                    .format(new Date(e.startMs)) + "\n" + timeRange(e);
            String d = KeeganWork.durationLabel(e);
            if (d.length() > 0) msg += "  (" + d + ")";
            if (e.location.length() > 0) msg += "\n📍 " + e.location;
            if (e.pending) msg += "\n(just added — calendar feed catching up)";
            new AlertDialog.Builder(this)
                    .setTitle(e.title)
                    .setMessage(msg)
                    .setPositiveButton("Close", null)
                    .setNegativeButton("DELETE SHIFT",
                            new DialogInterface.OnClickListener() {
                                public void onClick(DialogInterface dlg, int w) {
                                    confirmDeleteShift(e);
                                }
                            })
                    .show();
        } catch (Exception ex) {
            Logg.log("shift options error: " + ex);
            toast("Couldn't open that shift: " + ex.getMessage());
        }
    }

    private void confirmDeleteShift(final ICal.Event e) {
        new AlertDialog.Builder(this)
                .setTitle("Delete this shift?")
                .setMessage(e.title + "\n"
                        + new SimpleDateFormat("EEEE, MMMM d, h:mm a",
                                Locale.US).format(new Date(e.startMs))
                        + "\n\nRemoves it from Google Calendar (and from "
                        + "Kelly's calendar if she was invited; Google "
                        + "may not send a cancellation email).")
                .setPositiveButton("DELETE",
                        new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface d, int w) {
                                deleteShift(e);
                            }
                        })
                .setNegativeButton("Keep it", null)
                .show();
    }

    private void deleteShift(final ICal.Event e) {
        if (!GoogleSheets.connected(this)) {
            toast("Apps Script isn't connected — ⚙ Settings → SHARED "
                    + "GOOGLE SHEET → CONNECT, then try again.");
            return;
        }
        final String calendar =
                prefs.getString("keegan_calendar_target", "").trim();
        toast("Deleting shift…");
        bg(new Runnable() { public void run() {
            try {
                GoogleSheets.deleteShift(MainActivity.this,
                        e.eventId, e.title, e.startMs, calendar);
                ui(new Runnable() { public void run() {
                    afterShiftDeleted(e);
                    toast("Shift deleted from Google Calendar");
                } });
            } catch (final Exception ex) {
                Logg.log("delete shift failed: " + ex.getMessage());
                ui(new Runnable() { public void run() {
                    if (ShiftEntry.isUnknownAction(ex.getMessage())) {
                        new AlertDialog.Builder(MainActivity.this)
                                .setTitle("One-time Apps Script update")
                                .setMessage(ShiftEntry.REDEPLOY_HELP)
                                .setPositiveButton("OK", null)
                                .show();
                    } else if (e.pending) {
                        new AlertDialog.Builder(MainActivity.this)
                                .setTitle("Couldn't delete on Google Calendar")
                                .setMessage(ex.getMessage()
                                        + "\n\nRemove it from this tablet "
                                        + "only? (It would stay on Google "
                                        + "Calendar if it's really there.)")
                                .setPositiveButton("Remove from tablet",
                                        new DialogInterface.OnClickListener() {
                                            public void onClick(
                                                    DialogInterface d, int w) {
                                                afterShiftDeleted(e);
                                            }
                                        })
                                .setNegativeButton("Keep it", null)
                                .show();
                    } else {
                        toast("Couldn't delete shift: " + ex.getMessage());
                    }
                } });
            }
        } });
    }

    /** Local cleanup after a delete: pending entry out, tombstone in
     *  (lagging iCal feed may briefly resurrect it), feed refresh. */
    private void afterShiftDeleted(ICal.Event e) {
        List<ShiftEntry.Pending> kept = new ArrayList<ShiftEntry.Pending>();
        for (ShiftEntry.Pending p : pendingShifts) {
            boolean same = (e.eventId.length() > 0
                    && e.eventId.equals(p.eventId))
                    || (Math.abs(p.startMs - e.startMs) <= 120000L
                    && ShiftEntry.normTitle(p.title)
                            .equals(ShiftEntry.normTitle(e.title)));
            if (!same) kept.add(p);
        }
        pendingShifts = kept;
        savePending();
        prefs.edit().putString("keegan_deleted_shifts",
                ShiftEntry.addTombstone(
                        prefs.getString("keegan_deleted_shifts", ""),
                        e.title, e.startMs, System.currentTimeMillis()))
                .apply();
        Logg.log("shift deleted locally, pending=" + pendingShifts.size());
        refreshCalendar(true);
        render();
    }


    /** Dinner tab button: Kelly pulls the tablet off the fridge to cook. */
    private void launchRecipeBox() {
        launchRecipeBox("");
    }

    /**
     * Open Recipe Box, optionally straight to one recipe (v2.5.0 dinner
     * link). The id rides under both extra names Recipe Box might read
     * ('recipe_id' + 'recipeId'); blank id = plain launch, as before.
     */
    private void launchRecipeBox(String recipeId) {
        String id = DinnerLink.cleanId(recipeId);
        try {
            Logg.log("recipe box launch attempt"
                    + (id.length() > 0 ? " recipeId=" + id : ""));
            Intent i = getPackageManager()
                    .getLaunchIntentForPackage("com.muse.recipebox");
            if (i == null) {
                Logg.log("recipe box not installed");
                new AlertDialog.Builder(this)
                        .setTitle("Recipe Box")
                        .setMessage("Recipe Box isn't installed on this device.\n\n"
                                + "Install Recipe-Box.apk on the Duet, then "
                                + (id.length() > 0
                                        ? "tapping a 📖 dinner opens its recipe "
                                                + "right from the dinner menu."
                                        : "this button opens it right from the "
                                                + "dinner menu."))
                        .setPositiveButton("OK", null)
                        .show();
                return;
            }
            if (id.length() > 0) {
                i.putExtra("recipe_id", id);
                i.putExtra("recipeId", id);
            }
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
            Logg.log("recipe box launch ok");
        } catch (Exception e) {
            Logg.log("recipe box launch error: " + e);
            toast("Couldn't open Recipe Box: " + e.getMessage());
        }
    }

    private List<ICal.Event> futsalEvents() {
        String kw = prefs.getString("futsal_keywords", "futsal, dragons, lochy, soccer");
        List<String> keys = new ArrayList<String>();
        for (String k : kw.split(",")) {
            k = k.trim().toLowerCase(Locale.US);
            if (k.length() > 0) keys.add(k);
        }
        List<ICal.Event> out = new ArrayList<ICal.Event>();
        long now = System.currentTimeMillis() - 3600000L;
        for (ICal.Event e : events) {
            if (e.endMs < now) continue;
            String hay = (e.title + " " + e.location).toLowerCase(Locale.US);
            for (String k : keys) if (hay.contains(k)) { out.add(e); break; }
        }
        return out;
    }

    private void renderFutsal(LinearLayout page) {
        List<ICal.Event> fut = futsalEvents();
        if (fut.isEmpty()) {
            LinearLayout c = card();
            c.addView(text("No upcoming futsal/soccer events found.", 22, Retro.CHOC, true));
            c.addView(text("Keywords (⚙ Settings): "
                    + prefs.getString("futsal_keywords", "futsal, dragons, lochy, soccer"),
                    16, Retro.FADED, false));
            page.addView(c);
            return;
        }
        ICal.Event next = fut.get(0);
        LinearLayout hero = card();
        hero.setBackground(rounded(Retro.AVOCADO_DEEP, 12));
        hero.setPadding(dp(16), dp(8), dp(16), dp(8));
        hero.addView(text("NEXT UP", 16, Retro.HARVEST_GOLD, true));
        TextView t = text(next.title, 26, Color.WHITE, true);
        hero.addView(t);
        String when = new SimpleDateFormat("EEEE MMM d, h:mm a", Locale.US)
                .format(new Date(next.startMs));
        hero.addView(text(when, 19, Retro.CREAM, false));
        if (next.location.length() > 0)
            hero.addView(locationLink(next, 17, Retro.HARVEST_GOLD));
        hero.addView(text(countdown(next.startMs), 21, Retro.HARVEST_GOLD, true));
        page.addView(hero);

        page.addView(text("UPCOMING", 18, Retro.ORANGE_DARK, true));
        SimpleDateFormat dayFmt = new SimpleDateFormat("EEE MMM d", Locale.US);
        LinearLayout c = card();
        for (ICal.Event e : fut) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(4), 0, dp(4));
            TextView d = text(dayFmt.format(new Date(e.startMs)), 18, Retro.AVOCADO_DEEP, true);
            row.addView(d, new LinearLayout.LayoutParams(dp(120), -2));
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.addView(text(e.title, 20, Retro.CHOC, true));
            col.addView(text(timeRange(e), 15, Retro.FADED, false));
            if (e.location.length() > 0)
                col.addView(locationLink(e, 15, Retro.ORANGE_DARK));
            row.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));
            c.addView(row);
        }
        page.addView(c);
        page.addView(text("Kit reminder: flat shoes, shin guards, named water bottle.",
                16, Retro.FADED, false));
    }

    private String countdown(long startMs) {
        long diff = startMs - System.currentTimeMillis();
        if (diff <= 0) return "Happening now / just started";
        long mins = diff / 60000L;
        long days = mins / 1440, hrs = (mins % 1440) / 60, m = mins % 60;
        if (days > 0) return "in " + days + "d " + hrs + "h";
        if (hrs > 0) return "in " + hrs + "h " + m + "m";
        return "in " + m + " min — time to leave soon!";
    }

    // ---------- drive time / LEAVE BY (v2.2.0, geocode fixes v2.4.2/v2.4.3) ----------
    // Tap a location -> approx drive from the home address in Settings
    // (Nominatim geocode + OSRM route, both cached in prefs; no live
    // traffic, no directions). Home address lives only in prefs and is
    // sent only to Nominatim (as the query) on tap; never logged.

    private int arriveBufferMin() {
        int b = prefs.getInt("arrive_buffer_min", 10);
        return Math.max(0, Math.min(120, b));
    }

    private void showLeaveBy(final ICal.Event e) {
        try {
            LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setPadding(dp(24), dp(16), dp(24), dp(8));
            box.addView(text(e.title, 24, Retro.CHOC, true));
            String when = e.allDay
                    ? new SimpleDateFormat("EEEE, MMMM d", Locale.US)
                            .format(new Date(e.startMs)) + " (all day)"
                    : new SimpleDateFormat("EEEE, MMMM d, h:mm a", Locale.US)
                            .format(new Date(e.startMs));
            box.addView(text(when, 18, Retro.FADED, false));
            box.addView(text("📍 " + e.location, 18, Retro.CHOC, false));
            final TextView status = text("", 20, Retro.CHOC, false);
            status.setPadding(0, dp(12), 0, dp(4));
            box.addView(status);
            final TextView leave = text("", 34, Retro.ORANGE_DARK, true);
            box.addView(leave);
            box.addView(text("Approx drive, no live traffic. Add time for "
                    + "weather, parking, and finding the field/court.",
                    14, Retro.FADED, false));

            final String home = prefs.getString("home_address", "").trim();
            AlertDialog.Builder b = new AlertDialog.Builder(this)
                    .setTitle("🚗 LEAVE BY")
                    .setView(box)
                    .setPositiveButton("Close", null);
            if (home.length() == 0) {
                status.setText("Set your home address first: ⚙ Settings → "
                        + "DRIVE TIME / LEAVE BY → Home address → SAVE. "
                        + "Then tap the location again.");
                b.setNegativeButton("Open Settings",
                        new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface d, int w) {
                                showTab(TAB_SET);
                            }
                        });
                b.show();
                return;
            }
            status.setText("Checking drive time from home…");
            final AlertDialog dlg = b.show();
            bg(new Runnable() { public void run() {
                try {
                    final DriveResult r = lookupDrive(home, e.location);
                    ui(new Runnable() { public void run() {
                        if (!dlg.isShowing()) return;
                        fillLeaveBy(e, r, status, leave);
                    } });
                } catch (final Exception ex) {
                    Logg.log("drive lookup failed: " + ex.getMessage());
                    ui(new Runnable() { public void run() {
                        if (!dlg.isShowing()) return;
                        status.setText(ex.getMessage());
                        leave.setText("");
                    } });
                }
            } });
        } catch (Exception ex) {
            Logg.log("leave-by dialog failed: " + ex);
            toast("Drive time failed: " + ex.getMessage());
        }
    }

    private static class DriveResult {
        int minutes;
        double miles;
        boolean straightLine; // fallback estimate, labeled in UI
        boolean cached;
        boolean suspect;      // matched place implausibly far: warn, no leave-by
        double suspectMiles;  // how far the suspect match is
        String matchedName = ""; // short display name of matched place
    }

    private void fillLeaveBy(ICal.Event e, DriveResult r,
                             TextView status, TextView leave) {
        if (r.suspect) {
            // Wrong same-name place almost certainly (v2.4.2: Huston
            // Middle School matched 1,377 mi away). Warn plainly; do
            // NOT present a leave-by time as fact.
            status.setTextColor(Retro.DEEP_RED);
            status.setText("⚠ That matched a place "
                    + DriveTime.fmtMiles(r.suspectMiles) + " away"
                    + (r.matchedName.length() > 0
                            ? " (" + r.matchedName + ")" : "")
                    + " — probably the wrong \"" + e.location + "\".\n"
                    + "Add a city/state to the calendar event's location "
                    + "(e.g. \"" + e.location + ", "
                    + DriveTime.localityFromHome(
                            prefs.getString("home_address", "")) + "\") "
                    + "and tap again.");
            leave.setTextColor(Retro.DEEP_RED);
            leave.setText("Check the location");
            return;
        }
        StringBuilder sb = new StringBuilder();
        sb.append(r.straightLine ? "≈ " : "").append("Drive: ")
          .append(DriveTime.fmtMinutes(r.minutes));
        String mi = DriveTime.fmtMiles(r.miles);
        if (mi.length() > 0) sb.append("  •  ").append(mi);
        if (r.matchedName.length() > 0)
            sb.append("\nMatched: ").append(r.matchedName);
        if (r.straightLine)
            sb.append("\n(routing unavailable — straight-line estimate)");
        int buffer = arriveBufferMin();
        if (buffer > 0) sb.append("\nArrive-early buffer: ").append(buffer)
                .append(" min");
        status.setText(sb.toString());
        if (e.allDay) {
            leave.setText("");
            return;
        }
        long leaveMs = DriveTime.leaveByMs(e.startMs, r.minutes, buffer);
        long now = System.currentTimeMillis();
        String leaveStr = new SimpleDateFormat("h:mm a", Locale.US)
                .format(new Date(leaveMs));
        boolean sameDay = startOfDay(leaveMs) == startOfDay(now);
        if (now >= e.startMs) {
            leave.setTextColor(Retro.DEEP_RED);
            leave.setText("Event already started");
        } else if (now >= leaveMs) {
            long ago = Math.max(1, (now - leaveMs) / 60000L);
            leave.setTextColor(Retro.DEEP_RED);
            leave.setText("⚠ LEAVE NOW\n(leave-by " + leaveStr + " was "
                    + ago + " min ago)");
        } else {
            leave.setTextColor(Retro.ORANGE_DARK);
            leave.setText("Leave by " + leaveStr
                    + (sameDay ? "" : " ("
                        + new SimpleDateFormat("EEE MMM d", Locale.US)
                                .format(new Date(leaveMs)) + ")"));
        }
    }

    /** Cache-first drive lookup. Throws with a plain-English message.
     *  v2.4.2: versioned cache keys (pre-fix wrong routes orphaned),
     *  only sane results cached, suspect matches returned flagged. */
    private DriveResult lookupDrive(String home, String dest) throws Exception {
        String homeKey = DriveTime.normalizeKey(home);
        String destKey = DriveTime.normalizeKey(dest);
        String routePref = DriveTime.routePrefKey(homeKey, destKey);
        String cached = prefs.getString(routePref, "");
        if (cached.length() > 0) {
            try {
                String[] p = cached.split("\\|", -1);
                long ts = Long.parseLong(p[2]);
                double miles = Double.parseDouble(p[1]);
                if (System.currentTimeMillis() - ts < 30L * 86400000L
                        && !DriveTime.isSuspect(Double.NaN, miles)) {
                    DriveResult r = new DriveResult();
                    r.minutes = Integer.parseInt(p[0]);
                    r.miles = miles;
                    r.matchedName = p.length > 3 ? p[3] : "";
                    r.cached = true;
                    return r;
                }
                prefs.edit().remove(routePref).apply(); // stale or suspect
            } catch (Exception ignored) { /* fall through to fresh lookup */ }
        }
        DriveTime.Place from = geocodeHome(home, homeKey);
        DriveTime.Place to = geocodeDest(dest, destKey, home, from);
        double straight = DriveTime.haversineMiles(
                from.lat, from.lon, to.lat, to.lon);
        DriveResult r = new DriveResult();
        r.matchedName = DriveTime.shortDisplayName(to.displayName);
        if (DriveTime.isSuspect(straight, Double.NaN)) {
            r.suspect = true;
            r.suspectMiles = straight;
            Logg.log("drive suspect match rejected: "
                    + Math.round(straight) + " mi straight-line");
            return r; // never cached
        }
        try {
            Http.Resp resp = Http.get(
                    DriveTime.osrmUrl(from.lat, from.lon, to.lat, to.lon), null);
            double[] route = resp.code == 200
                    ? DriveTime.parseOsrm(resp.body) : null;
            if (route == null) throw new Exception("OSRM HTTP " + resp.code);
            r.minutes = DriveTime.driveMinutes(route[0]);
            r.miles = DriveTime.metersToMiles(route[1]);
            if (DriveTime.isSuspect(straight, r.miles)) {
                r.suspect = true;
                r.suspectMiles = r.miles;
                Logg.log("drive suspect route rejected: "
                        + Math.round(r.miles) + " mi routed");
                return r; // never cached
            }
            prefs.edit().putString(routePref, r.minutes + "|" + r.miles
                    + "|" + System.currentTimeMillis() + "|"
                    + r.matchedName.replace("|", "/")).apply();
            Logg.log("drive ok: " + r.minutes + " min");
            return r;
        } catch (Exception ex) {
            // Both points geocoded sanely but routing failed: estimate.
            Logg.log("routing failed, straight-line fallback: " + ex.getMessage());
            r.minutes = DriveTime.straightLineMinutes(straight);
            r.miles = straight * 1.3;
            r.straightLine = true;
            return r;
        }
    }

    /** One Nominatim request (1.1s spacing, usage policy). */
    private List<DriveTime.Place> nominatim(String query, double centerLat,
                                            double centerLon, boolean bounded)
            throws Exception {
        Thread.sleep(1100); // Nominatim: max ~1 request/second
        Http.Resp resp = Http.get(
                DriveTime.nominatimUrl(query, centerLat, centerLon, bounded),
                null);
        if (resp.code != 200)
            throw new Exception("Couldn't look up that place (HTTP "
                    + resp.code + "). Check Wi-Fi and try again.");
        return DriveTime.parseNominatimCandidates(resp.body);
    }

    /** Home geocode: cached (versioned key), bounded around the weather
     *  lat/lon first, then unbounded; nearest candidate wins. */
    private DriveTime.Place geocodeHome(String home, String homeKey)
            throws Exception {
        String pref = DriveTime.geoPrefKey(homeKey);
        DriveTime.Place hit = readGeoCache(pref);
        if (hit != null) return hit;
        double biasLat = parsePrefDouble("lat", 40.56);
        double biasLon = parsePrefDouble("lon", -79.76);
        DriveTime.Place best = DriveTime.nearestPlace(
                nominatim(home, biasLat, biasLon, true), biasLat, biasLon);
        if (best == null)
            best = DriveTime.nearestPlace(
                    nominatim(home, biasLat, biasLon, false), biasLat, biasLon);
        if (best == null)
            throw new Exception("Couldn't find the home address on the map. "
                    + "Try a fuller home address in ⚙ Settings "
                    + "(street, city, state, ZIP).");
        writeGeoCache(pref, best);
        return best;
    }

    /** Destination geocode (v2.4.2/v2.4.3): progressively simplified
     *  query variants, bounded around home first; nearest candidate;
     *  only sane
     *  (<=120 mi straight) results cached. A far-only match is returned
     *  so the caller can warn instead of showing a bogus leave-by. */
    private DriveTime.Place geocodeDest(String dest, String destKey,
                                        String home, DriveTime.Place from)
            throws Exception {
        String pref = DriveTime.geoPrefKey(destKey);
        DriveTime.Place hit = readGeoCache(pref);
        if (hit != null && !DriveTime.isSuspect(DriveTime.haversineMiles(
                from.lat, from.lon, hit.lat, hit.lon), Double.NaN))
            return hit;
        if (hit != null) prefs.edit().remove(pref).apply(); // suspect cache
        DriveTime.Place farthest = null;
        double farMiles = -1;
        for (String[] variant : DriveTime.queryVariants(dest, home)) {
            boolean bounded = "1".equals(variant[1]);
            List<DriveTime.Place> cands = nominatim(
                    variant[0], from.lat, from.lon, bounded);
            DriveTime.Place near = DriveTime.nearestPlace(
                    cands, from.lat, from.lon);
            if (near == null) continue;
            double mi = DriveTime.haversineMiles(
                    from.lat, from.lon, near.lat, near.lon);
            if (!DriveTime.isSuspect(mi, Double.NaN)) {
                writeGeoCache(pref, near);
                return near;
            }
            if (mi > farMiles) { farMiles = mi; farthest = near; }
        }
        if (farthest != null) return farthest; // caller flags suspect
        throw new Exception("Couldn't find the event location on the map. "
                + "Adding a city or street address to the calendar "
                + "event's location usually fixes it.");
    }

    private DriveTime.Place readGeoCache(String pref) {
        String cached = prefs.getString(pref, "");
        if (cached.length() == 0) return null;
        try {
            int bar = cached.indexOf('|');
            String coords = bar >= 0 ? cached.substring(0, bar) : cached;
            String name = bar >= 0 ? cached.substring(bar + 1) : "";
            String[] p = coords.split(",");
            return new DriveTime.Place(Double.parseDouble(p[0]),
                    Double.parseDouble(p[1]), name);
        } catch (Exception ignored) {
            return null; // re-geocode
        }
    }

    private void writeGeoCache(String pref, DriveTime.Place place) {
        prefs.edit().putString(pref, place.lat + "," + place.lon + "|"
                + place.displayName.replace("|", "/")).apply();
    }

    /** Settings button: drop every cached geocode/route, any version. */
    private int clearDriveCache() {
        SharedPreferences.Editor ed = prefs.edit();
        int n = 0;
        for (String key : prefs.getAll().keySet())
            if (DriveTime.isDriveCacheKey(key)) { ed.remove(key); n++; }
        ed.apply();
        return n;
    }

    private double parsePrefDouble(String key, double fallback) {
        try {
            return Double.parseDouble(prefs.getString(key, ""));
        } catch (Exception e) {
            return fallback;
        }
    }

    // ---------- dinner (multi-entry days v2.6.0, notes v2.6.1) ----------
    // A day is a list of entries {name, recipeId?}: linked Recipe Box
    // dishes (📖, underlined, tap opens that recipe) plus manual dishes
    // typed here or in the Sheet, plus free-text cooking NOTES
    // (Sheet column D). Local prefs per day: dinner_entries_i (JSON,
    // the real model), dinner_notes_i, plus dinner_i (joined " + ")
    // and dinner_recipe_i (first linked id) kept in sync for
    // downgrade / old-client compat. Sync: action=dinnerEntries /
    // dinnerNotes / dinnerClearWeek via GoogleSheets, with legacy
    // fallbacks on older scripts.
    // WEEK BEHAVIOR: the 7 days are persistent Mon-Sun slots (prefs
    // *_0..*_6, Sheet rows 2-8). There is no week/date key anywhere
    // and nothing auto-clears or overwrites when a new week starts —
    // last week's menu stays up until someone edits a day, clears a
    // day, or taps CLEAR WEEK. (Matthew asked Dec 20, 2026.)

    private String[] dinnerLocal() {
        String[] d = new String[7];
        for (int i = 0; i < 7; i++) d[i] = prefs.getString("dinner_" + i, "");
        return d;
    }

    /** Recipe Box link per day (v2.5.0); "" = plain text dinner. */
    private String[] dinnerRecipeLocal() {
        String[] d = new String[7];
        for (int i = 0; i < 7; i++)
            d[i] = DinnerLink.cleanId(prefs.getString("dinner_recipe_" + i, ""));
        return d;
    }

    /** Entry list for one day; legacy prefs synthesize a single entry. */
    private List<DinnerLink.Item> dinnerEntriesLocal(int idx) {
        if (prefs.contains("dinner_entries_" + idx)) {
            List<DinnerLink.Item> parsed = DinnerLink.parseEntriesJson(
                    prefs.getString("dinner_entries_" + idx, ""));
            if (parsed != null) return parsed;
        }
        return DinnerLink.legacyEntries(dinnerLocal()[idx],
                dinnerRecipeLocal()[idx]);
    }

    /** Store a day locally: entries JSON + joined/first-link compat. */
    private void saveDinnerLocal(int idx, List<DinnerLink.Item> items) {
        List<DinnerLink.Item> clean = DinnerLink.cleanEntries(items);
        prefs.edit()
                .putString("dinner_entries_" + idx,
                        DinnerLink.entriesJson(clean))
                .putString("dinner_" + idx, DinnerLink.joinedLabel(clean))
                .putString("dinner_recipe_" + idx,
                        DinnerLink.firstRecipeId(clean))
                .apply();
    }

    /** Cooking notes for one day (v2.6.1); "" = none. Independent of
     *  entries: saveDinnerLocal never touches this key, so editing or
     *  clearing dishes keeps the note. */
    private String dinnerNotesLocal(int idx) {
        return DinnerLink.cleanNotes(
                prefs.getString("dinner_notes_" + idx, ""));
    }

    private void saveDinnerNotesLocal(int idx, String notes) {
        prefs.edit().putString("dinner_notes_" + idx,
                DinnerLink.cleanNotes(notes)).apply();
    }

    /** True on a fresh install (no dinner ever saved/pulled): the tab
     *  shows one generic demo day instead of seven blanks. */
    private boolean dinnerNeverSaved() {
        for (int i = 0; i < 7; i++)
            if (prefs.contains("dinner_" + i)
                    || prefs.contains("dinner_entries_" + i)
                    || prefs.contains("dinner_notes_" + i)) return false;
        return true;
    }

    private void renderDinner(LinearLayout page) {
        page.addView(text("WEEKLY DINNER MENU", 22, Retro.ORANGE_DARK, true));
        page.addView(text(GoogleSheets.connected(this)
                ? "Synced with the shared Google Sheet (Dinner tab). EDIT adds/removes dishes (a day can hold several); NOTES holds cooking instructions. Tap a 📖 dish to open its recipe."
                : "Stored on this tablet only. Connect the shared Google Sheet in ⚙ to sync. EDIT adds/removes dishes (a day can hold several); NOTES holds cooking instructions. Tap a 📖 dish to open its recipe.",
                15, Retro.FADED, false));
        boolean showDemo = dinnerNeverSaved()
                && !GoogleSheets.connected(this);
        int todayIdx = (Calendar.getInstance().get(Calendar.DAY_OF_WEEK) + 5) % 7; // Mon=0
        LinearLayout row1 = new LinearLayout(this);
        LinearLayout row2 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < 7; i++) {
            final int idx = i;
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setBackground(rounded(i == todayIdx ? Retro.HARVEST_GOLD : Retro.CARD, 12));
            cell.setPadding(dp(12), dp(10), dp(12), dp(10));
            cell.setMinimumHeight(dp(170));
            cell.addView(text(DAYS_FULL[i].toUpperCase(Locale.US)
                    + (i == todayIdx ? "  • TODAY" : ""), 16,
                    i == todayIdx ? Retro.CHOC : Retro.AVOCADO_DEEP, true));
            boolean demo = showDemo && i == 4; // Friday demo example
            List<DinnerLink.Item> items = demo
                    ? DinnerLink.demoEntries() : dinnerEntriesLocal(i);
            if (demo)
                cell.addView(text("DEMO EXAMPLE — tap EDIT to plan yours",
                        12, Retro.FADED, true));
            if (items.isEmpty()) {
                cell.addView(text("— nothing planned —",
                        19, Retro.FADED, false));
            } else {
                for (DinnerLink.Item item : items) {
                    if (item.hasRecipe() && !demo) {
                        // Linked dish: name is the link — 📖 + underline,
                        // tap opens that exact recipe in Recipe Box.
                        final String recipeId = item.recipeId;
                        TextView link = text(DinnerLink.displayText(item),
                                20, Retro.ORANGE_DARK, true);
                        link.setPaintFlags(link.getPaintFlags()
                                | Paint.UNDERLINE_TEXT_FLAG);
                        link.setPadding(0, dp(3), 0, dp(3));
                        link.setOnClickListener(new View.OnClickListener() {
                            public void onClick(View v) {
                                launchRecipeBox(recipeId);
                            }
                        });
                        cell.addView(link);
                    } else {
                        TextView plain = text(DinnerLink.displayText(item),
                                20, Retro.CHOC, true);
                        plain.setPadding(0, dp(3), 0, dp(3));
                        cell.addView(plain);
                    }
                }
            }
            final String notes = demo ? "" : dinnerNotesLocal(i);
            if (notes.length() > 0) {
                TextView note = text(DinnerLink.notesDisplayText(notes),
                        15, Retro.GREY, false);
                note.setTypeface(Typeface.create(
                        Retro.BODY, Typeface.ITALIC));
                note.setPadding(0, dp(6), 0, dp(2));
                note.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        editDinnerNotes(idx);
                    }
                });
                cell.addView(note);
            }
            // Spacer so EDIT/NOTES pills align at the cell bottom.
            View cellSpacer = new View(this);
            cell.addView(cellSpacer,
                    new LinearLayout.LayoutParams(-1, 0, 1f));
            LinearLayout btnRow = new LinearLayout(this);
            btnRow.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams brlp =
                    new LinearLayout.LayoutParams(-1, -2);
            brlp.setMargins(0, dp(8), 0, 0);
            btnRow.setLayoutParams(brlp);
            Button edit = pillButton("✎ EDIT", false);
            edit.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { editDinner(idx); }
            });
            LinearLayout.LayoutParams elp =
                    new LinearLayout.LayoutParams(0, -2, 1f);
            elp.setMargins(0, 0, dp(4), 0);
            btnRow.addView(edit, elp);
            Button notesBtn = pillButton("📝 NOTES", notes.length() > 0);
            notesBtn.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { editDinnerNotes(idx); }
            });
            LinearLayout.LayoutParams nlp =
                    new LinearLayout.LayoutParams(0, -2, 1f);
            nlp.setMargins(dp(4), 0, 0, 0);
            btnRow.addView(notesBtn, nlp);
            cell.addView(btnRow);
            cell.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { editDinner(idx); }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1f);
            lp.setMargins(dp(4), dp(4), dp(4), dp(4));
            (i < 4 ? row1 : row2).addView(cell, lp);
        }
        // pad row2 so cells match row1 widths
        View spacer = new View(this);
        row2.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));
        page.addView(row1);
        page.addView(row2);
        LinearLayout actionRow = new LinearLayout(this);
        actionRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams arlp =
                new LinearLayout.LayoutParams(-1, -2);
        arlp.setMargins(0, dp(10), 0, 0);
        actionRow.setLayoutParams(arlp);
        Button recipes = bigButton("📖  OPEN RECIPE BOX", Retro.ORANGE_DARK);
        recipes.setTextSize(20);
        recipes.setMinHeight(dp(64));
        recipes.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { launchRecipeBox(); }
        });
        LinearLayout.LayoutParams rlp =
                new LinearLayout.LayoutParams(0, -2, 2f);
        rlp.setMargins(dp(4), 0, dp(4), dp(4));
        actionRow.addView(recipes, rlp);
        Button clearWeek = bigButton("CLEAR WEEK", Retro.DEEP_RED);
        clearWeek.setTextSize(18);
        clearWeek.setMinHeight(dp(64));
        clearWeek.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { confirmClearWeek(); }
        });
        LinearLayout.LayoutParams cwlp =
                new LinearLayout.LayoutParams(0, -2, 1f);
        cwlp.setMargins(dp(4), 0, dp(4), dp(4));
        actionRow.addView(clearWeek, cwlp);
        page.addView(actionRow);
        page.addView(text("Pull the tablet off the fridge and cook from the card. "
                + "Recipe Box has a FRIDGE HUB button to come back. "
                + "Planning a recipe for a day that already has dishes adds to it — nothing is replaced. "
                + "These Mon–Sun slots stay put week to week — nothing auto-clears on Monday; "
                + "edit days as you plan, or CLEAR WEEK for a fresh start.",
                15, Retro.FADED, false));
    }

    /**
     * EDIT dialog for one day (Matthew, Dec 20 2026: "put an edit
     * button on the fridge list to manually edit days" + multiple
     * recipes per day): lists what the day already holds, delete per
     * entry, add a manual dish, clear the day; Save writes the whole
     * list via dinnerEntries. Plain LinearLayout-in-ScrollView form,
     * try/catch + toast on every entry point (Dec 19 dialog lesson).
     */
    private void editDinner(final int idx) {
        try {
            final List<DinnerLink.Item> working =
                    DinnerLink.copyEntries(dinnerEntriesLocal(idx));
            LinearLayout form = new LinearLayout(this);
            form.setOrientation(LinearLayout.VERTICAL);
            form.setPadding(dp(20), dp(8), dp(20), dp(4));
            form.addView(text("Dishes on " + DAYS_FULL[idx]
                    + " — changes apply when you tap Save. "
                    + "📖 dishes stay linked unless you delete them here; "
                    + "dishes typed here are manual (plan from Recipe Box "
                    + "to link a recipe). Clearing dishes keeps the "
                    + "day's NOTES.", 15, Retro.FADED, false));
            final LinearLayout entriesBox = new LinearLayout(this);
            entriesBox.setOrientation(LinearLayout.VERTICAL);
            form.addView(entriesBox);

            final EditText input = new EditText(this);
            input.setHint("Add a dish, e.g. Spanish rice");
            input.setTextSize(19);
            input.setSingleLine(true);
            Button add = bigButton("＋ ADD", Retro.ORANGE_DARK);
            add.setTextSize(16);
            add.setMinHeight(dp(52));
            LinearLayout addRow = new LinearLayout(this);
            addRow.setOrientation(LinearLayout.HORIZONTAL);
            addRow.setGravity(Gravity.CENTER_VERTICAL);
            addRow.addView(input, new LinearLayout.LayoutParams(0, -2, 1f));
            LinearLayout.LayoutParams alp =
                    new LinearLayout.LayoutParams(dp(130), -2);
            alp.setMargins(dp(8), 0, 0, 0);
            addRow.addView(add, alp);
            form.addView(addRow);

            Button clear = bigButton("CLEAR DAY", Retro.DEEP_RED);
            clear.setTextSize(15);
            clear.setMinHeight(dp(46));
            LinearLayout.LayoutParams clp =
                    new LinearLayout.LayoutParams(-1, -2);
            clp.setMargins(0, dp(10), 0, dp(4));
            clear.setLayoutParams(clp);
            form.addView(clear);

            final Runnable rebuild = new Runnable() {
                public void run() {
                    try {
                        entriesBox.removeAllViews();
                        if (working.isEmpty()) {
                            entriesBox.addView(text(
                                    "Nothing planned yet — add a dish below.",
                                    17, Retro.FADED, false));
                        }
                        for (int i = 0; i < working.size(); i++) {
                            final int entryIdx = i;
                            DinnerLink.Item item = working.get(i);
                            LinearLayout row = new LinearLayout(
                                    MainActivity.this);
                            row.setOrientation(LinearLayout.HORIZONTAL);
                            row.setGravity(Gravity.CENTER_VERTICAL);
                            row.setPadding(0, dp(4), 0, dp(4));
                            TextView name = text(
                                    DinnerLink.displayText(item)
                                            + (item.hasRecipe()
                                                    ? "  (linked recipe)"
                                                    : ""),
                                    19, item.hasRecipe()
                                            ? Retro.ORANGE_DARK : Retro.CHOC,
                                    true);
                            row.addView(name, new LinearLayout.LayoutParams(
                                    0, -2, 1f));
                            Button del = bigButton("✕ DELETE",
                                    Retro.DEEP_RED);
                            del.setTextSize(14);
                            del.setMinHeight(dp(44));
                            del.setOnClickListener(
                                    new View.OnClickListener() {
                                public void onClick(View v) {
                                    try {
                                        List<DinnerLink.Item> next =
                                                DinnerLink.removeAt(
                                                        working, entryIdx);
                                        working.clear();
                                        working.addAll(next);
                                        run();
                                    } catch (Exception e) {
                                        Logg.log("dinner delete error: " + e);
                                        toast("Couldn't delete: "
                                                + e.getMessage());
                                    }
                                }
                            });
                            row.addView(del, new LinearLayout.LayoutParams(
                                    dp(140), -2));
                            entriesBox.addView(row);
                        }
                    } catch (Exception e) {
                        Logg.log("dinner edit rebuild error: " + e);
                        toast("Couldn't draw the dish list: "
                                + e.getMessage());
                    }
                }
            };
            rebuild.run();

            add.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    try {
                        String val = input.getText().toString().trim();
                        if (val.length() == 0) {
                            toast("Type a dish name first");
                            return;
                        }
                        List<DinnerLink.Item> next =
                                DinnerLink.addManual(working, val);
                        working.clear();
                        working.addAll(next);
                        input.setText("");
                        rebuild.run();
                    } catch (Exception e) {
                        Logg.log("dinner add error: " + e);
                        toast("Couldn't add: " + e.getMessage());
                    }
                }
            });
            clear.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    try {
                        working.clear();
                        input.setText("");
                        rebuild.run();
                        toast(DAYS_FULL[idx]
                                + " dishes cleared — tap Save to keep it"
                                + " (notes are kept)");
                    } catch (Exception e) {
                        Logg.log("dinner clear error: " + e);
                        toast("Couldn't clear: " + e.getMessage());
                    }
                }
            });

            ScrollView scroll = new ScrollView(this);
            scroll.addView(form, new ScrollView.LayoutParams(-1, -2));
            new AlertDialog.Builder(this)
                    .setTitle(DAYS_FULL[idx] + " dinner")
                    .setView(scroll)
                    .setPositiveButton("Save",
                            new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int w) {
                            try {
                                // Text typed but not ADDed still counts.
                                String pending = input.getText()
                                        .toString().trim();
                                List<DinnerLink.Item> toSave = pending
                                        .length() > 0
                                        ? DinnerLink.addManual(working,
                                                pending)
                                        : DinnerLink.copyEntries(working);
                                saveDinnerLocal(idx, toSave);
                                render();
                                toast(toSave.isEmpty()
                                        ? DAYS_FULL[idx] + " cleared"
                                        : DAYS_FULL[idx] + ": "
                                                + DinnerLink.joinedLabel(
                                                        toSave));
                                pushDinnerEntries(idx, toSave);
                            } catch (Exception e) {
                                Logg.log("dinner save error: " + e);
                                toast("Couldn't save dinner: "
                                        + e.getMessage());
                            }
                        }
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
        } catch (Exception e) {
            Logg.log("dinner edit open error: " + e);
            toast("Couldn't open dinner editor: " + e.getMessage());
        }
    }

    /**
     * NOTES dialog for one day (Matthew, Dec 20 2026: a NOTES button
     * beside EDIT for Kelly's cooking instructions): multiline editor,
     * SAVE / CLEAR NOTE / CANCEL. Notes live apart from dishes —
     * saving or clearing a note never touches the entry list, and
     * entry edits / CLEAR DAY never touch the note. Plain
     * LinearLayout-in-ScrollView, try/catch + toast on open/save.
     */
    private void editDinnerNotes(final int idx) {
        try {
            LinearLayout form = new LinearLayout(this);
            form.setOrientation(LinearLayout.VERTICAL);
            form.setPadding(dp(20), dp(8), dp(20), dp(4));
            form.addView(text("Cooking instructions for "
                    + DAYS_FULL[idx] + " — shown under the dishes on "
                    + "the fridge" + (GoogleSheets.connected(this)
                            ? " and synced to the Sheet (Dinner "
                                    + "column D)."
                            : " (stored on this tablet only until the "
                                    + "Sheet is connected in ⚙)."),
                    15, Retro.FADED, false));
            final EditText input = new EditText(this);
            input.setHint("e.g. Start the rice at 5:30. "
                    + "Chicken is marinating in the fridge.");
            input.setTextSize(19);
            input.setMinLines(4);
            input.setGravity(Gravity.TOP | Gravity.LEFT);
            input.setInputType(InputType.TYPE_CLASS_TEXT
                    | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                    | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            input.setText(dinnerNotesLocal(idx));
            input.setSelection(input.getText().length());
            LinearLayout.LayoutParams ilp =
                    new LinearLayout.LayoutParams(-1, -2);
            ilp.setMargins(0, dp(8), 0, dp(4));
            form.addView(input, ilp);
            ScrollView scroll = new ScrollView(this);
            scroll.addView(form, new ScrollView.LayoutParams(-1, -2));
            new AlertDialog.Builder(this)
                    .setTitle(DAYS_FULL[idx] + " notes")
                    .setView(scroll)
                    .setPositiveButton("Save",
                            new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int w) {
                            try {
                                String notes = DinnerLink.cleanNotes(
                                        input.getText().toString());
                                saveDinnerNotesLocal(idx, notes);
                                render();
                                toast(notes.length() == 0
                                        ? DAYS_FULL[idx] + " note cleared"
                                        : DAYS_FULL[idx] + " note saved");
                                pushDinnerNotes(idx, notes);
                            } catch (Exception e) {
                                Logg.log("dinner notes save error: " + e);
                                toast("Couldn't save note: "
                                        + e.getMessage());
                            }
                        }
                    })
                    .setNeutralButton("Clear note",
                            new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int w) {
                            try {
                                saveDinnerNotesLocal(idx, "");
                                render();
                                toast(DAYS_FULL[idx] + " note cleared");
                                pushDinnerNotes(idx, "");
                            } catch (Exception e) {
                                Logg.log("dinner notes clear error: " + e);
                                toast("Couldn't clear note: "
                                        + e.getMessage());
                            }
                        }
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
        } catch (Exception e) {
            Logg.log("dinner notes open error: " + e);
            toast("Couldn't open notes editor: " + e.getMessage());
        }
    }

    private void pushDinnerNotes(final int idx, final String notes) {
        if (!GoogleSheets.connected(this)) return;
        bg(new Runnable() {
            public void run() {
                try {
                    GoogleSheets.ensureSetup(MainActivity.this);
                    GoogleSheets.writeDinnerNotes(MainActivity.this,
                            idx, notes);
                    Logg.log("dinnerNotes push ok day=" + DAYS[idx]
                            + " len=" + notes.length());
                    pullDinner();
                } catch (Exception e) {
                    if (ShiftEntry.isUnknownAction(e.getMessage())) {
                        // Pre-v2.6.1 Code.gs has no column-D action:
                        // the note is safe locally, say what unlocks
                        // sync instead of pretending it synced.
                        Logg.log("dinnerNotes unknown action (old script)");
                        ui(new Runnable() { public void run() {
                            toast("Note saved on this tablet only — "
                                    + "redeploy Code.gs as a new "
                                    + "version for notes to sync");
                        } });
                        return;
                    }
                    Logg.log("dinnerNotes push failed: " + e.getMessage());
                    ui(new Runnable() { public void run() {
                        toast("Note saved locally; Sheet sync failed");
                    } });
                }
            }
        });
    }

    /**
     * CLEAR WEEK (v2.6.1): the manual fresh-start button, because the
     * Mon-Sun slots deliberately never auto-clear. Confirm first —
     * all 7 days' dishes AND notes go, no undo.
     */
    private void confirmClearWeek() {
        try {
            new AlertDialog.Builder(this)
                    .setTitle("Clear the whole week?")
                    .setMessage("This clears every day's dishes and "
                            + "notes (Mon–Sun)"
                            + (GoogleSheets.connected(this)
                                    ? ", here and in the shared Sheet"
                                    : " on this tablet")
                            + ". There's no undo.\n\n"
                            + "The menu never clears itself on Monday — "
                            + "this button is the fresh start.")
                    .setPositiveButton("Clear week",
                            new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int w) {
                            try {
                                clearDinnerWeek();
                            } catch (Exception e) {
                                Logg.log("clear week error: " + e);
                                toast("Couldn't clear the week: "
                                        + e.getMessage());
                            }
                        }
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
        } catch (Exception e) {
            Logg.log("clear week open error: " + e);
            toast("Couldn't open clear-week confirm: " + e.getMessage());
        }
    }

    private void clearDinnerWeek() {
        for (int i = 0; i < 7; i++) {
            saveDinnerLocal(i, new ArrayList<DinnerLink.Item>());
            saveDinnerNotesLocal(i, "");
        }
        render();
        toast("Week cleared — fresh menu");
        if (!GoogleSheets.connected(this)) return;
        bg(new Runnable() {
            public void run() {
                try {
                    GoogleSheets.ensureSetup(MainActivity.this);
                    GoogleSheets.clearDinnerWeek(MainActivity.this);
                    Logg.log("dinnerClearWeek push ok");
                    pullDinner();
                } catch (Exception e) {
                    if (!ShiftEntry.isUnknownAction(e.getMessage())) {
                        Logg.log("dinnerClearWeek push failed: "
                                + e.getMessage());
                        ui(new Runnable() { public void run() {
                            toast("Week cleared here; Sheet sync failed");
                        } });
                        return;
                    }
                    // Pre-v2.6.1 script: clear each day the legacy way
                    // so the Sheet menu still empties. That script has
                    // no notes action, so any notes already in the
                    // Sheet may remain — say so plainly.
                    Logg.log("dinnerClearWeek unknown action, "
                            + "legacy per-day clear fallback");
                    try {
                        for (int i = 0; i < 7; i++)
                            GoogleSheets.writeDinner(
                                    MainActivity.this, i, "", "");
                        ui(new Runnable() { public void run() {
                            toast("Week cleared in the Sheet the old "
                                    + "way — redeploy Code.gs as a new "
                                    + "version; notes already in the "
                                    + "Sheet may remain until then");
                        } });
                    } catch (Exception e2) {
                        Logg.log("clear week legacy fallback failed: "
                                + e2.getMessage());
                        ui(new Runnable() { public void run() {
                            toast("Week cleared here; Sheet sync failed");
                        } });
                    }
                }
            }
        });
    }

    private void pullDinner() {
        if (!GoogleSheets.connected(this)) return;
        lastSheetPoll = System.currentTimeMillis();
        bg(new Runnable() {
            public void run() {
                try {
                    GoogleSheets.ensureSetup(MainActivity.this);
                    DinnerLink.Entry[] dinner =
                            GoogleSheets.readDinnerEntries(MainActivity.this);
                    SharedPreferences.Editor ed = prefs.edit();
                    boolean changed = false;
                    for (int i = 0; i < 7; i++) {
                        String entriesJson = DinnerLink.entriesJson(
                                dinner[i].entries);
                        if (!entriesJson.equals(prefs.getString(
                                "dinner_entries_" + i, null))
                                || !dinner[i].menu.equals(
                                        prefs.getString("dinner_" + i, ""))
                                || !dinner[i].recipeId.equals(
                                        DinnerLink.cleanId(prefs.getString(
                                                "dinner_recipe_" + i, "")))
                                || (dinner[i].hasNotesField
                                        && !dinner[i].notes.equals(
                                                DinnerLink.cleanNotes(
                                                        prefs.getString(
                                                                "dinner_notes_"
                                                                        + i,
                                                                ""))))) {
                            ed.putString("dinner_entries_" + i, entriesJson);
                            ed.putString("dinner_" + i, dinner[i].menu);
                            ed.putString("dinner_recipe_" + i,
                                    dinner[i].recipeId);
                            // Old script (no notes field): keep the
                            // locally saved note instead of wiping it.
                            if (dinner[i].hasNotesField)
                                ed.putString("dinner_notes_" + i,
                                        dinner[i].notes);
                            changed = true;
                        }
                    }
                    ed.apply();
                    if (changed) ui(new Runnable() {
                        public void run() { if (tab == TAB_DINNER) render(); }
                    });
                } catch (Exception e) {
                    Logg.log("dinner pull failed: " + e.getMessage());
                }
            }
        });
    }

    private void pushDinnerEntries(final int idx,
                                   final List<DinnerLink.Item> items) {
        if (!GoogleSheets.connected(this)) return;
        bg(new Runnable() {
            public void run() {
                try {
                    GoogleSheets.ensureSetup(MainActivity.this);
                    GoogleSheets.writeDinnerEntries(MainActivity.this,
                            idx, items);
                    Logg.log("dinnerEntries push ok day=" + DAYS[idx]
                            + " entries=" + items.size());
                } catch (Exception e) {
                    if (ShiftEntry.isUnknownAction(e.getMessage())) {
                        // Pre-v2.6.0 Code.gs: save the joined text +
                        // first link the old way so nothing is lost,
                        // and say plainly what unlocks multi-dish.
                        Logg.log("dinnerEntries unknown action, "
                                + "legacy fallback push");
                        try {
                            GoogleSheets.writeDinner(MainActivity.this,
                                    idx, DinnerLink.joinedLabel(items),
                                    DinnerLink.firstRecipeId(items));
                            ui(new Runnable() { public void run() {
                                toast("Saved as one line — redeploy "
                                        + "Code.gs as a new version for "
                                        + "multi-dish days");
                            } });
                        } catch (Exception e2) {
                            Logg.log("dinner legacy push failed: "
                                    + e2.getMessage());
                            ui(new Runnable() { public void run() {
                                toast("Dinner saved locally; Sheet sync "
                                        + "failed");
                            } });
                        }
                        return;
                    }
                    Logg.log("dinnerEntries push failed: " + e.getMessage());
                    ui(new Runnable() { public void run() {
                        toast("Dinner saved locally; Sheet sync failed");
                    } });
                }
            }
        });
    }

    // ---------- shopping ----------

    private List<GoogleSheets.Item> localShop() {
        List<GoogleSheets.Item> out = new ArrayList<GoogleSheets.Item>();
        try {
            JSONArray a = new JSONArray(prefs.getString("shop_local", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                GoogleSheets.Item it = new GoogleSheets.Item();
                it.row = 0;
                it.title = o.optString("t");
                it.done = o.optBoolean("d");
                out.add(it);
            }
        } catch (Exception ignored) {}
        return out;
    }

    private void saveLocalShop(List<GoogleSheets.Item> items) {
        try {
            JSONArray a = new JSONArray();
            for (GoogleSheets.Item it : items) {
                JSONObject o = new JSONObject();
                o.put("t", it.title);
                o.put("d", it.done);
                a.put(o);
            }
            prefs.edit().putString("shop_local", a.toString()).apply();
        } catch (Exception ignored) {}
    }

    private void refreshShopping() {
        if (!GoogleSheets.connected(this)) {
            shopItems = localShop();
            shopLoaded = true;
            return;
        }
        lastSheetPoll = System.currentTimeMillis();
        bg(new Runnable() {
            public void run() {
                try {
                    GoogleSheets.ensureSetup(MainActivity.this);
                    final List<GoogleSheets.Item> items =
                            GoogleSheets.readShopping(MainActivity.this);
                    ui(new Runnable() { public void run() {
                        shopItems = items;
                        shopLoaded = true;
                        shopStale = false;
                        saveLocalShop(items); // cache for offline/stale display
                        if (tab == TAB_SHOP) render();
                    } });
                } catch (Exception e) {
                    Logg.log("shopping pull failed: " + e.getMessage());
                    ui(new Runnable() { public void run() {
                        shopStale = true;
                        if (!shopLoaded) { shopItems = localShop(); shopLoaded = true; }
                        toast("Shopping sync failed — showing cached list");
                        if (tab == TAB_SHOP) render();
                    } });
                }
            }
        });
    }

    private void renderShopping(LinearLayout page) {
        boolean connected = GoogleSheets.connected(this);
        page.addView(text("SHOPPING LIST", 22, Retro.ORANGE_DARK, true));
        if (!connected) {
            LinearLayout banner = card();
            banner.setBackground(rounded(Retro.HARVEST_GOLD, 12));
            banner.addView(text("⚠ Local-only list — not synced. Connect the shared "
                    + "Google Sheet in ⚙ Settings so you and Kelly edit the same list.",
                    16, Retro.CHOC, false));
            page.addView(banner);
        }
        if (connected && shopStale) {
            LinearLayout stale = card();
            stale.setBackground(rounded(Retro.HARVEST_GOLD, 12));
            stale.addView(text("⚠ Couldn't reach the Sheet — showing cached list.",
                    16, Retro.CHOC, false));
            page.addView(stale);
        }
        // add row
        LinearLayout addRow = new LinearLayout(this);
        addRow.setOrientation(LinearLayout.HORIZONTAL);
        final EditText input = new EditText(this);
        input.setHint("Add item…");
        input.setTextSize(20);
        input.setBackground(rounded(Retro.CARD, 10));
        input.setPadding(dp(14), dp(10), dp(14), dp(10));
        addRow.addView(input, new LinearLayout.LayoutParams(0, -2, 1f));
        Button add = bigButton("ADD", Retro.AVOCADO);
        add.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                String val = input.getText().toString().trim();
                if (val.length() == 0) return;
                input.setText("");
                addShopItem(val);
            }
        });
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(dp(120), -2);
        alp.setMargins(dp(8), 0, 0, 0);
        addRow.addView(add, alp);
        page.addView(addRow);

        LinearLayout listCard = card();
        if (!shopLoaded && connected)
            listCard.addView(text("Loading…", 19, Retro.FADED, false));
        else if (shopItems.isEmpty())
            listCard.addView(text("List is empty. 🎉", 20, Retro.CHOC, false));
        for (final GoogleSheets.Item it : shopItems) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(6), dp(10), dp(6), dp(10));
            TextView box = text(it.done ? "☑" : "☐", 30,
                    it.done ? Retro.AVOCADO : Retro.CHOC, false);
            row.addView(box, new LinearLayout.LayoutParams(dp(52), -2));
            TextView label = text(it.title
                    + (it.addedBy.length() > 0 ? "  (" + it.addedBy + ")" : ""),
                    22, it.done ? Retro.FADED : Retro.CHOC, false);
            if (it.done) label.setPaintFlags(label.getPaintFlags()
                    | Paint.STRIKE_THRU_TEXT_FLAG);
            row.addView(label, new LinearLayout.LayoutParams(0, -2, 1f));
            row.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { toggleShopItem(it); }
            });
            listCard.addView(row);
        }
        page.addView(listCard);

        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        Button clear = bigButton("Clear checked", Retro.BURNT_ORANGE);
        clear.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { clearShop(); }
        });
        btns.addView(clear, new LinearLayout.LayoutParams(0, -2, 1f));
        Button refresh = bigButton("↻ Refresh", Retro.AVOCADO);
        refresh.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { refreshShopping(); toast("Refreshing…"); }
        });
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(0, -2, 1f);
        rlp.setMargins(dp(8), 0, 0, 0);
        btns.addView(refresh, rlp);
        page.addView(btns);
    }

    private void addShopItem(final String val) {
        if (!GoogleSheets.connected(this)) {
            GoogleSheets.Item it = new GoogleSheets.Item();
            it.title = val;
            shopItems.add(it);
            saveLocalShop(shopItems);
            render();
            return;
        }
        bg(new Runnable() { public void run() {
            try {
                GoogleSheets.ensureSetup(MainActivity.this);
                GoogleSheets.addShopping(MainActivity.this, val, "Fridge");
                refreshShopping();
            } catch (Exception e) {
                Logg.log("shop add failed: " + e.getMessage());
                ui(new Runnable() { public void run() { toast("Add failed: " + e.getMessage()); } });
            }
        } });
    }

    private void toggleShopItem(final GoogleSheets.Item it) {
        it.done = !it.done;
        render(); // instant feedback
        if (!GoogleSheets.connected(this)) { saveLocalShop(shopItems); return; }
        bg(new Runnable() { public void run() {
            try {
                GoogleSheets.setShoppingDone(MainActivity.this, it);
            } catch (Exception e) {
                Logg.log("shop toggle failed: " + e.getMessage());
                refreshShopping();
            }
        } });
    }

    private void clearShop() {
        if (!GoogleSheets.connected(this)) {
            List<GoogleSheets.Item> keep = new ArrayList<GoogleSheets.Item>();
            for (GoogleSheets.Item it : shopItems) if (!it.done) keep.add(it);
            shopItems = keep;
            saveLocalShop(shopItems);
            render();
            return;
        }
        bg(new Runnable() { public void run() {
            try {
                GoogleSheets.clearCompletedShopping(MainActivity.this);
                refreshShopping();
            } catch (Exception e) {
                Logg.log("shop clear failed: " + e.getMessage());
            }
        } });
    }

    // ---------- weather + sports ----------

    private void refreshWeatherSports(final boolean manual) {
        bg(new Runnable() { public void run() {
            boolean any = false;
            try {
                String lat = prefs.getString("lat", "40.56");
                String lon = prefs.getString("lon", "-79.76");
                String url = "https://api.open-meteo.com/v1/forecast?latitude=" + lat
                        + "&longitude=" + lon
                        + "&current=temperature_2m,weather_code,wind_speed_10m"
                        + "&daily=weather_code,temperature_2m_max,temperature_2m_min"
                        + "&temperature_unit=fahrenheit&wind_speed_unit=mph"
                        + "&timezone=auto&forecast_days=5";
                Http.Resp r = Http.get(url, null);
                if (r.code == 200) {
                    JSONObject j = new JSONObject(r.body);
                    if (!j.optBoolean("error")) {
                        weather = j;
                        prefs.edit().putString("wx_cache", r.body).apply();
                        any = true;
                    } else Logg.log("weather API error: " + j.optString("reason"));
                } else Logg.log("weather HTTP " + r.code);
            } catch (Exception e) {
                Logg.log("weather failed: " + e.getMessage());
            }
            try {
                fetchSteelers();
                any = true;
            } catch (Exception e) {
                Logg.log("sports failed: " + e.getMessage());
            }
            if (any) lastWxFetch = System.currentTimeMillis();
            final boolean anyF = any;
            ui(new Runnable() { public void run() {
                if (tab == TAB_WX) render();
                if (manual) toast(anyF ? "Updated" : "Update failed — showing last data");
            } });
        } });
    }

    private void fetchSteelers() throws Exception {
        Http.Resp r = Http.get(
                "https://site.api.espn.com/apis/site/v2/sports/football/nfl/teams/pit/schedule",
                null);
        if (r.code != 200) throw new Exception("ESPN HTTP " + r.code);
        JSONObject j = new JSONObject(r.body);
        JSONObject team = j.optJSONObject("team");
        if (team != null) sportsRecord = team.optString("recordSummary", "");
        JSONArray evs = j.optJSONArray("events");
        if (evs == null) return;
        long now = System.currentTimeMillis();
        String next = "", last = "";
        SimpleDateFormat iso = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm'Z'", Locale.US);
        iso.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
        SimpleDateFormat show = new SimpleDateFormat("EEE MMM d, h:mm a", Locale.US);
        for (int i = 0; i < evs.length(); i++) {
            JSONObject ev = evs.getJSONObject(i);
            long t;
            try { t = iso.parse(ev.optString("date")).getTime(); }
            catch (Exception e) { continue; }
            String name = ev.optString("name");
            String score = "";
            JSONArray comps = ev.optJSONArray("competitions");
            if (comps != null && comps.length() > 0) {
                JSONArray competitors = comps.getJSONObject(0).optJSONArray("competitors");
                if (competitors != null && competitors.length() == 2) {
                    String a = competitors.getJSONObject(0).optJSONObject("team") != null
                            ? competitors.getJSONObject(0).getJSONObject("team")
                                    .optString("abbreviation") : "?";
                    String b = competitors.getJSONObject(1).optJSONObject("team") != null
                            ? competitors.getJSONObject(1).getJSONObject("team")
                                    .optString("abbreviation") : "?";
                    String sa = scoreText(competitors.getJSONObject(0));
                    String sb = scoreText(competitors.getJSONObject(1));
                    if (sa.length() > 0 && sb.length() > 0)
                        score = "  (" + a + " " + sa + " – " + b + " " + sb + ")";
                }
            }
            if (t > now && next.length() == 0)
                next = name + "\n" + show.format(new Date(t));
            if (t <= now) last = name + score + "\n" + show.format(new Date(t));
        }
        if (next.length() > 0) sportsNext = next;
        if (last.length() > 0) sportsLast = last;
        prefs.edit().putString("sports_next", sportsNext)
                .putString("sports_last", sportsLast)
                .putString("sports_record", sportsRecord).apply();
    }

    // ESPN schedule scores arrive either as a plain string ("27") or as an
    // object {"value":27,"displayValue":"27"} depending on endpoint/state.
    // optString() on the object form returns raw JSON — extract properly.
    private String scoreText(JSONObject competitor) {
        Object s = competitor.opt("score");
        if (s == null || s == JSONObject.NULL) return "";
        if (s instanceof JSONObject) {
            JSONObject o = (JSONObject) s;
            String dv = o.optString("displayValue", "");
            if (dv.length() > 0) return dv;
            if (o.has("value") && !o.isNull("value")) {
                double v = o.optDouble("value", Double.NaN);
                if (!Double.isNaN(v)) {
                    if (v == Math.floor(v)) return String.valueOf((long) v);
                    return String.valueOf(v);
                }
                return o.optString("value", "");
            }
            return "";
        }
        return String.valueOf(s).trim();
    }

    private String wxDesc(int code) {
        if (code == 0) return "☀ Clear";
        if (code <= 2) return "🌤 Partly cloudy";
        if (code == 3) return "☁ Overcast";
        if (code == 45 || code == 48) return "🌫 Fog";
        if (code >= 51 && code <= 57) return "🌦 Drizzle";
        if (code >= 61 && code <= 67) return "🌧 Rain";
        if (code >= 71 && code <= 77) return "❄ Snow";
        if (code >= 80 && code <= 82) return "🌦 Showers";
        if (code == 85 || code == 86) return "🌨 Snow showers";
        if (code >= 95) return "⛈ Thunderstorms";
        return "—";
    }

    // ---------- Ambient Weather station (WS-2902) ----------

    private boolean ambientConfigured() {
        return prefs.getString("ambient_api_key", "").trim().length() > 0
                && prefs.getString("ambient_app_key", "").trim().length() > 0;
    }

    private void refreshAmbient(final boolean manual) {
        if (!ambientConfigured()) return;
        lastAmbientFetch = System.currentTimeMillis();
        final String apiKey = prefs.getString("ambient_api_key", "");
        final String appKey = prefs.getString("ambient_app_key", "");
        bg(new Runnable() { public void run() {
            try {
                // Never log this URL: it carries both keys.
                Http.Resp r = Http.get(Ambient.devicesUrl(appKey, apiKey), null);
                if (r.code == 401 || r.code == 403)
                    throw new Exception("Ambient Weather rejected the keys (HTTP "
                            + r.code + ") — re-copy both keys in Settings");
                if (r.code != 200)
                    throw new Exception("Ambient Weather HTTP " + r.code);
                final Ambient.Station st = Ambient.parse(r.body);
                final String body = r.body;
                ui(new Runnable() { public void run() {
                    // Pressure trend: compare against the reading from
                    // at least ~30 min ago, then rotate the stored value.
                    long prevMs = prefs.getLong("ambient_prev_pressure_ms", 0);
                    if (!Double.isNaN(st.pressureIn)
                            && System.currentTimeMillis() - prevMs > 30 * 60000L) {
                        if (station != null && !Double.isNaN(station.pressureIn)) {
                            prevPressure = station.pressureIn;
                            prefs.edit()
                                .putString("ambient_prev_pressure",
                                        String.valueOf(prevPressure))
                                .putLong("ambient_prev_pressure_ms",
                                        System.currentTimeMillis()).apply();
                        }
                    }
                    station = st;
                    stationError = "";
                    stationUpdatedMs = System.currentTimeMillis();
                    prefs.edit().putString("ambient_cache", body)
                            .putLong("ambient_cache_ms", stationUpdatedMs).apply();
                    Logg.log("ambient ok: " + Math.round(st.tempF) + "F");
                    if (tab == TAB_WX) render();
                    updateStatus();
                    if (manual) toast("Backyard weather updated");
                } });
            } catch (final Exception e) {
                Logg.log("ambient failed: " + e.getMessage());
                ui(new Runnable() { public void run() {
                    stationError = e.getMessage();
                    if (tab == TAB_WX) render();
                    if (manual) toast("Station: " + e.getMessage());
                } });
            }
        } });
    }

    private String pressureTrend() {
        if (station == null || Double.isNaN(station.pressureIn)
                || Double.isNaN(prevPressure)) return "";
        double d = station.pressureIn - prevPressure;
        if (d > 0.02) return " ↗ rising";
        if (d < -0.02) return " ↘ falling";
        return " → steady";
    }

    private View metricCell(String label, String value) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(cellBg(Retro.CREAM, Retro.LINE_GREY, 1));
        c.setPadding(dp(12), dp(8), dp(12), dp(8));
        c.addView(text(label, 14, Retro.GREY, true));
        c.addView(text(value, 24, Retro.INK, true));
        return c;
    }

    private void renderBackyard(LinearLayout page) {
        page.addView(text("BACKYARD — YOUR WEATHER STATION", 22, Retro.ORANGE_DARK, true));
        LinearLayout card = card();
        if (!ambientConfigured()) {
            card.addView(text("Connect your Ambient Weather station to see real "
                    + "backyard conditions here.", 20, Retro.INK, true));
            card.addView(text("Get free keys at ambientweather.net → sign in → "
                    + "Settings (gear) → API Keys → create an API key and an "
                    + "application key, then paste both in ⚙ Settings below. "
                    + "Forecast + Steelers still work without it.",
                    16, Retro.GREY, false));
            page.addView(card);
            return;
        }
        if (station == null || !station.hasData()) {
            card.addView(text(stationError.length() > 0
                    ? "Station unavailable: " + stationError
                    : "Contacting your station…", 20, Retro.INK, true));
            page.addView(card);
            return;
        }
        Ambient.Station st = station;
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(text(Math.round(st.tempF) + "°F", 76, Retro.ORANGE_DARK, true));
        LinearLayout sub = new LinearLayout(this);
        sub.setOrientation(LinearLayout.VERTICAL);
        sub.setPadding(dp(16), 0, 0, 0);
        sub.addView(text("Feels like " + Ambient.fmt(st.feelsLike, "°F")
                + "  •  Dew point " + Ambient.fmt(st.dewPoint, "°F"), 20, Retro.INK, false));
        sub.addView(text("Humidity " + Ambient.fmt(st.humidity, "%")
                + "  •  Indoor " + Ambient.fmt(st.tempInF, "°F")
                + " / " + Ambient.fmt(st.humidityIn, "%"), 20, Retro.INK, false));
        String upd = stationUpdatedMs > 0
                ? "Updated " + new SimpleDateFormat("h:mm a", Locale.US)
                        .format(new Date(stationUpdatedMs)) : "";
        if (System.currentTimeMillis() - stationUpdatedMs > 15 * 60000L)
            upd += "  ⚠ may be stale";
        if (stationError.length() > 0) upd += "  ⚠ " + stationError;
        sub.addView(text(upd, 15, Retro.GREY, false));
        top.addView(sub, new LinearLayout.LayoutParams(0, -2, 1f));
        card.addView(top);

        String wind = Ambient.fmt(st.windMph, " mph");
        if (!Double.isNaN(st.gustMph) && st.gustMph > st.windMph)
            wind += " gust " + Math.round(st.gustMph);
        String dir = Ambient.compass(st.windDir);
        if (dir.length() > 0) wind += " " + dir;
        String[][] metrics = {
            {"WIND", wind},
            {"RAIN TODAY", Ambient.fmt2(st.rainDaily, " in")},
            {"RAIN (1 HR)", Ambient.fmt2(st.rainHourly, " in")},
            {"PRESSURE", Ambient.fmt2(st.pressureIn, " inHg") + pressureTrend()},
            {"UV INDEX", Ambient.fmt(st.uv, "")},
            {"SOLAR", Ambient.fmt(st.solar, " W/m²")},
        };
        for (int r = 0; r < 2; r++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (int i = 0; i < 3; i++) {
                View cell = metricCell(metrics[r * 3 + i][0], metrics[r * 3 + i][1]);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
                lp.setMargins(dp(3), dp(3), dp(3), dp(3));
                row.addView(cell, lp);
            }
            card.addView(row);
        }
        page.addView(card);
    }

    private void renderWeather(LinearLayout page) {
        renderBackyard(page);
        LinearLayout cols = new LinearLayout(this);
        cols.setOrientation(LinearLayout.HORIZONTAL);

        LinearLayout wxCol = new LinearLayout(this);
        wxCol.setOrientation(LinearLayout.VERTICAL);
        wxCol.addView(text("WEATHER — NEW KENSINGTON", 20, Retro.BURNT_ORANGE, true));
        LinearLayout wxCard = card();
        if (weather == null) {
            wxCard.addView(text("Weather unavailable right now.", 20, Retro.CHOC, false));
            wxCard.addView(text("Check Wi-Fi, then tap Refresh.", 16, Retro.FADED, false));
        } else {
            try {
                JSONObject cur = weather.getJSONObject("current");
                JSONObject daily = weather.getJSONObject("daily");
                double temp = cur.getDouble("temperature_2m");
                int code = cur.optInt("weather_code", -1);
                wxCard.addView(text(Math.round(temp) + "°F", 64, Retro.CHOC, true));
                wxCard.addView(text(wxDesc(code) + "   •   Wind "
                        + Math.round(cur.optDouble("wind_speed_10m", 0)) + " mph",
                        20, Retro.CHOC, false));
                JSONArray hi = daily.getJSONArray("temperature_2m_max");
                JSONArray lo = daily.getJSONArray("temperature_2m_min");
                JSONArray codes = daily.getJSONArray("weather_code");
                JSONArray times = daily.getJSONArray("time");
                wxCard.addView(text("Today: H " + Math.round(hi.getDouble(0))
                        + "°  L " + Math.round(lo.getDouble(0)) + "°",
                        19, Retro.AVOCADO_DEEP, true));
                SimpleDateFormat in = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
                SimpleDateFormat out = new SimpleDateFormat("EEE", Locale.US);
                for (int i = 1; i < Math.min(5, times.length()); i++) {
                    String day = out.format(in.parse(times.getString(i)));
                    wxCard.addView(text(day + "   " + wxDesc(codes.optInt(i, -1))
                            + "   H " + Math.round(hi.getDouble(i))
                            + "°  L " + Math.round(lo.getDouble(i)) + "°",
                            19, Retro.CHOC, false));
                }
            } catch (Exception e) {
                wxCard.addView(text("Weather data unreadable.", 19, Retro.DEEP_RED, false));
                Logg.log("wx render: " + e.getMessage());
            }
        }
        wxCol.addView(wxCard);
        cols.addView(wxCol, new LinearLayout.LayoutParams(0, -2, 1f));

        LinearLayout spCol = new LinearLayout(this);
        spCol.setOrientation(LinearLayout.VERTICAL);
        spCol.setPadding(dp(14), 0, 0, 0);
        spCol.addView(text("STEELERS" + (sportsRecord.length() > 0
                ? "  (" + sportsRecord + ")" : ""), 20, Retro.BURNT_ORANGE, true));
        LinearLayout spCard = card();
        spCard.setBackground(rounded(Retro.PANEL_DARK, 12));
        spCard.addView(text("NEXT GAME", 16, Retro.HARVEST_GOLD, true));
        spCard.addView(text(sportsNext.length() > 0 ? sportsNext : "Unavailable",
                22, Color.WHITE, true));
        spCard.addView(text("LAST GAME", 16, Retro.HARVEST_GOLD, true));
        spCard.addView(text(sportsLast.length() > 0 ? sportsLast : "Unavailable",
                20, Retro.CREAM, false));
        spCol.addView(spCard);
        cols.addView(spCol, new LinearLayout.LayoutParams(0, -2, 1f));
        page.addView(cols);

        Button refresh = bigButton("↻  Refresh station + forecast + sports", Retro.TEAL);
        refresh.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { refreshWeatherSports(true); refreshAmbient(true); }
        });
        page.addView(refresh);
    }

    // ---------- settings ----------

    private EditText field(LinearLayout parent, String label, String value,
                           String hint, boolean password) {
        parent.addView(text(label, 16, Retro.AVOCADO_DEEP, true));
        EditText e = new EditText(this);
        e.setText(value);
        e.setHint(hint);
        e.setTextSize(17);
        e.setSingleLine(true);
        e.setBackground(rounded(Retro.CARD, 8));
        e.setPadding(dp(12), dp(10), dp(12), dp(10));
        if (password) e.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, dp(2), 0, dp(10));
        parent.addView(e, lp);
        return e;
    }

    private void renderSettings(LinearLayout page) {
        page.addView(text("SETTINGS", 22, Retro.ORANGE_DARK, true));

        LinearLayout cal = card();
        cal.addView(text("CALENDARS (secret iCal URLs)", 18, Retro.CHOC, true));
        cal.addView(text("Google Calendar on a computer → ⚙ Settings → your calendar → "
                + "“Integrate calendar” → copy “Secret address in iCal format”. "
                + "Treat it like a password. Up to 3 calendars.", 14, Retro.FADED, false));
        final EditText[] urlF = new EditText[3];
        final EditText[] labelF = new EditText[3];
        for (int i = 0; i < 3; i++) {
            labelF[i] = field(cal, "Calendar " + (i + 1) + " label",
                    prefs.getString("ical_label_" + i, i == 0 ? "Family" : ""),
                    "e.g. Matthew / Kelly / Futsal", false);
            urlF[i] = field(cal, "Calendar " + (i + 1) + " secret iCal URL",
                    prefs.getString("ical_url_" + i, ""), "https://calendar.google.com/calendar/ical/…", false);
        }
        final EditText kwF = field(cal, "Futsal/soccer keywords (comma separated)",
                prefs.getString("futsal_keywords", "futsal, dragons, lochy, soccer"),
                "futsal, dragons, lochy, soccer", false);
        final EditText keeganKwF = field(cal,
                "Keegan's Work keywords (comma separated)",
                prefs.getString("keegan_keywords", KeeganWork.DEFAULT_KEYWORDS),
                KeeganWork.DEFAULT_KEYWORDS, false);
        final EditText keeganCalF = field(cal,
                "Keegan shift calendar (blank = your primary calendar)",
                prefs.getString("keegan_calendar_target", ""),
                "blank, or exact calendar name / ID", false);
        final EditText keeganLocF = field(cal,
                "Keegan shift default location",
                prefs.getString("keegan_default_location",
                        ShiftEntry.DEFAULT_LOCATION),
                ShiftEntry.DEFAULT_LOCATION, false);
        final EditText inviteF = field(cal,
                "Shift invite email (Kelly — invited to every shift)",
                prefs.getString("shift_invite_email", ""),
                "Kelly's email", false);
        inviteF.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        cal.addView(text("Tap a day on Keegan's Work to add a shift: it is "
                + "written to the calendar above through the Apps Script "
                + "(needs the v2.4.0 Code.gs redeployed as a new version) "
                + "and Kelly is invited so it shows on her phone. Her "
                + "email stays on this tablet only.", 14, Retro.FADED, false));
        cal.addView(text("Keegan's Work tab shows events whose title or "
                + "location contains any of these words. Default is just "
                + "\"Walmart\" — his name alone would pull in dentist "
                + "appointments and everything else (v2.4.1 auto-fixed "
                + "the old \"Keegan, Walmart\" default). Prefix a word "
                + "with - to exclude it, e.g. \"Walmart, -dentist, "
                + "-ortho\". Shifts added on the fridge always show.",
                14, Retro.FADED, false));
        page.addView(cal);

        LinearLayout loc = card();
        loc.addView(text("WEATHER LOCATION", 18, Retro.CHOC, true));
        final EditText latF = field(loc, "Latitude", prefs.getString("lat", "40.56"),
                "40.56", false);
        final EditText lonF = field(loc, "Longitude", prefs.getString("lon", "-79.76"),
                "-79.76", false);
        page.addView(loc);

        LinearLayout drv = card();
        drv.addView(text("DRIVE TIME / LEAVE BY", 18, Retro.CHOC, true));
        drv.addView(text("Tap any event location (Calendar day panel or Futsal "
                + "tab) for an approx drive time from home and a LEAVE BY time. "
                + "No directions, no live traffic. Your home address stays on "
                + "this tablet; it's sent only to OpenStreetMap (Nominatim) to "
                + "look up coordinates when you tap, and results are cached.",
                14, Retro.FADED, false));
        final EditText homeF = field(drv, "Home address",
                prefs.getString("home_address", ""),
                "street, city, state, ZIP", false);
        final EditText bufferF = field(drv, "Arrive-early buffer (minutes)",
                String.valueOf(arriveBufferMin()), "10", false);
        bufferF.setInputType(InputType.TYPE_CLASS_NUMBER);
        drv.addView(text(prefs.getString("home_address", "").trim().length() > 0
                ? "Status: home address saved ✓ — tap an event location to test"
                : "Status: no home address yet — LEAVE BY needs one", 17,
                prefs.getString("home_address", "").trim().length() > 0
                        ? Retro.TEAL_DEEP : Retro.FADED, true));
        Button clearDrive = bigButton("Clear drive-time cache", Retro.TEAL_DEEP);
        clearDrive.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                try {
                    int n = clearDriveCache();
                    Logg.log("drive cache cleared: " + n + " entries");
                    toast("Drive-time cache cleared (" + n
                            + " entries) — next tap re-looks-up");
                } catch (Exception ex) {
                    Logg.log("clear drive cache failed: " + ex);
                    toast("Clear failed: " + ex.getMessage());
                }
            }
        });
        drv.addView(clearDrive);
        drv.addView(text("Use if a drive time ever looks wrong (e.g. matched "
                + "a same-name place far away). Cached lookups are also "
                + "versioned, so app updates drop stale ones automatically.",
                14, Retro.FADED, false));
        page.addView(drv);

        LinearLayout amb = card();
        amb.addView(text("AMBIENT WEATHER STATION (backyard conditions)", 18, Retro.CHOC, true));
        amb.addView(text("Free keys: ambientweather.net → sign in → Settings (gear) "
                + "→ API Keys → create an API key AND an application key. Paste both "
                + "below and SAVE — backyard temp/wind/rain appears on the Weather tab "
                + "and in the header. Keys stay on this tablet only.",
                14, Retro.FADED, false));
        final EditText ambApiF = field(amb, "Ambient API key",
                prefs.getString("ambient_api_key", ""), "paste API key", true);
        final EditText ambAppF = field(amb, "Ambient application key",
                prefs.getString("ambient_app_key", ""), "paste application key", true);
        amb.addView(text(ambientConfigured()
                ? (station != null && station.hasData()
                        ? "Status: CONNECTED ✓ — backyard " + Math.round(station.tempF) + "°F"
                        : "Status: keys saved — station not reached yet"
                                + (stationError.length() > 0 ? " (" + stationError + ")" : ""))
                : "Status: not connected", 17,
                ambientConfigured() ? Retro.TEAL_DEEP : Retro.FADED, true));
        page.addView(amb);

        LinearLayout disp = card();
        disp.addView(text("DISPLAY", 18, Retro.CHOC, true));
        final CheckBox keepOn = new CheckBox(this);
        keepOn.setText("Keep screen on while Fridge Hub is open");
        keepOn.setTextSize(17);
        keepOn.setChecked(prefs.getBoolean("keep_on", true));
        disp.addView(keepOn);
        final CheckBox dim = new CheckBox(this);
        dim.setText("Night dim (10 PM – 6 AM)");
        dim.setTextSize(17);
        dim.setChecked(prefs.getBoolean("night_dim", true));
        disp.addView(dim);
        page.addView(disp);

        Button save = bigButton("SAVE SETTINGS", Retro.BURNT_ORANGE);
        save.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                SharedPreferences.Editor ed = prefs.edit();
                for (int i = 0; i < 3; i++) {
                    ed.putString("ical_url_" + i, urlF[i].getText().toString().trim());
                    ed.putString("ical_label_" + i, labelF[i].getText().toString().trim());
                }
                ed.putString("futsal_keywords", kwF.getText().toString().trim());
                ed.putString("keegan_keywords", keeganKwF.getText().toString().trim());
                ed.putString("keegan_calendar_target", keeganCalF.getText().toString().trim());
                ed.putString("keegan_default_location", keeganLocF.getText().toString().trim());
                ed.putString("shift_invite_email", inviteF.getText().toString().trim());
                ed.putString("lat", latF.getText().toString().trim());
                ed.putString("lon", lonF.getText().toString().trim());
                ed.putString("home_address", homeF.getText().toString().trim());
                int buffer = 10;
                try {
                    buffer = Integer.parseInt(bufferF.getText().toString().trim());
                } catch (Exception ignored) { /* keep default */ }
                ed.putInt("arrive_buffer_min",
                        Math.max(0, Math.min(120, buffer)));
                ed.putString("ambient_api_key", ambApiF.getText().toString().trim());
                ed.putString("ambient_app_key", ambAppF.getText().toString().trim());
                ed.putBoolean("keep_on", keepOn.isChecked());
                ed.putBoolean("night_dim", dim.isChecked());
                ed.apply();
                applyKeepOn();
                applyDim();
                toast("Saved — refreshing");
                lastCalFetch = 0;
                refreshCalendar(true);
                refreshWeatherSports(false);
                refreshAmbient(true);
            }
        });
        page.addView(save);

        // Shared Sheet via Apps Script web app (Shopping + Dinner)
        LinearLayout gt = card();
        gt.addView(text("SHARED GOOGLE SHEET (Shopping + Dinner sync)", 18, Retro.CHOC, true));
        gt.addView(text("One-time setup (full steps in SETUP.txt): 1) Create a Google "
                + "Sheet and Share it with Kelly as Editor. 2) In the sheet: Extensions → "
                + "Apps Script, paste Code.gs, set TOKEN to your secret word. 3) Deploy → "
                + "New deployment → Web app, Execute as Me, Who has access: Anyone → copy "
                + "the /exec URL. 4) Paste that URL + the same token below → CONNECT. "
                + "No Google sign-in on the tablet, nothing expires. The script creates "
                + "“Shopping” and “Dinner” tabs if they're missing.",
                14, Retro.FADED, false));
        final EditText scriptUrlF = field(gt, "Web App URL (ends in /exec)",
                prefs.getString("script_url", ""),
                "https://script.google.com/macros/s/…/exec", false);
        final EditText tokF = field(gt, "Token (same secret word as in Code.gs)",
                prefs.getString("script_token", ""), "your secret word", true);
        if (syncStatus.length() > 0)
            gt.addView(text(syncStatus, 20, Retro.CHOC, true));
        gt.addView(text(GoogleSheets.connected(this)
                ? "Status: CONNECTED ✓ (shopping + dinner syncing)"
                : "Status: not connected", 17,
                GoogleSheets.connected(this) ? Retro.AVOCADO_DEEP : Retro.FADED, true));
        LinearLayout gtBtns = new LinearLayout(this);
        gtBtns.setOrientation(LinearLayout.HORIZONTAL);
        Button connect = bigButton("CONNECT", Retro.AVOCADO);
        connect.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                connectSheet(scriptUrlF.getText().toString(),
                        tokF.getText().toString());
            }
        });
        gtBtns.addView(connect, new LinearLayout.LayoutParams(0, -2, 1f));
        if (GoogleSheets.connected(this)
                || prefs.getString("script_token", "").trim().length() > 0) {
            Button disc = bigButton("DISCONNECT", Retro.DEEP_RED);
            disc.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    GoogleSheets.disconnect(MainActivity.this);
                    syncStatus = "";
                    render();
                    toast("Disconnected — token forgotten");
                }
            });
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(0, -2, 1f);
            dlp.setMargins(dp(8), 0, 0, 0);
            gtBtns.addView(disc, dlp);
        }
        gt.addView(gtBtns);
        page.addView(gt);

        Button export = bigButton("EXPORT LOG (for debugging)", Retro.PANEL_DARK);
        export.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Intent i = new Intent(Intent.ACTION_SEND);
                i.setType("text/plain");
                i.putExtra(Intent.EXTRA_SUBJECT, "Fridge Hub log");
                i.putExtra(Intent.EXTRA_TEXT, Logg.dump());
                startActivity(Intent.createChooser(i, "Send log"));
            }
        });
        page.addView(export);

        Button github = bigButton("VIEW ON GITHUB — github.com/Th1rdm4n/fridge-hub",
                Retro.ORANGE_DARK);
        github.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW,
                            android.net.Uri.parse("https://github.com/Th1rdm4n/fridge-hub")));
                } catch (Exception e) {
                    toast("No browser available for that link");
                }
            }
        });
        page.addView(github);
        page.addView(text("Fridge Hub 2.4.4 • Duet • Calendar 15 min, "
                + "station 5 min, forecast/sports 30 min.", 14, Retro.FADED, false));
    }

    /** Save Web App URL + token, then test with a real read before
     *  calling it connected. Failure leaves sync off and says why. */
    private void connectSheet(String rawUrl, String rawToken) {
        final String url;
        try {
            url = GoogleSheets.normalizeUrl(rawUrl);
        } catch (Exception e) {
            syncStatus = e.getMessage();
            render();
            return;
        }
        final String token = rawToken.trim();
        if (token.length() == 0) {
            syncStatus = "Enter the token — the secret word you set in Code.gs";
            render();
            return;
        }
        prefs.edit().putString("script_url", url)
                .putString("script_token", token)
                .putBoolean("script_ok", false).apply();
        syncStatus = "Testing connection…";
        render();
        bg(new Runnable() { public void run() {
            try {
                final int count = GoogleSheets.testConnection(MainActivity.this);
                prefs.edit().putBoolean("script_ok", true).apply();
                ui(new Runnable() { public void run() {
                    syncStatus = "Connected ✓ — sheet reachable, " + count
                            + (count == 1 ? " shopping item" : " shopping items")
                            + " synced. Shopping + Dinner tabs are ready.";
                    toast("Google Sheet connected");
                    refreshShopping();
                    pullDinner();
                    if (tab == TAB_SET) render();
                    updateStatus();
                } });
            } catch (final Exception e) {
                Logg.log("connect failed: " + e.getMessage());
                ui(new Runnable() { public void run() {
                    syncStatus = "Connect failed: " + e.getMessage();
                    if (tab == TAB_SET) render();
                    updateStatus();
                } });
            }
        } });
    }
}
