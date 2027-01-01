package com.muse.fridgehub;

import android.app.Activity;
import android.app.Dialog;
import android.Manifest;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.text.InputType;
import android.text.SpannableString;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.text.style.RelativeSizeSpan;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.content.res.Configuration;
import android.widget.ImageView;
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
 * Fridge Hub — kitchen kiosk for the Lenovo Chromebook Duet
 * (1920x1200 landscape, minSdk 26). v2.11.0: presence-sensing
 * screensaver (Duet only; front-camera face/motion wake,
 * selectable styles incl. real flight/weather radar, ISS,
 * constellation, Pittsburgh Game Mode; settings regrouped).
 * v2.15.9: HA Home Bronco card + popup (FordPass discovered by
 * suffix at runtime, VIN never hardcoded; live OSM map, stat
 * grid, lock + remote start; Sensi card moved lower-left).
 * v2.15.8: plain-text Samsung fridge stats (fridge/freezer temp,
 * filter life left, watts) beside the Calendar header's Prev
 * button, polled from HA every 60s while the Calendar page
 * shows; shows nothing when HA is unconfigured/unreachable.
 * v2.10.8: add-shift form
 * compacted to fit Duet dialog cap unscrolled (dp budget in
 * showAddShift). v2.10.6: FridgeDialog polish (dim scrim actually flagged on,
stroked/elevated card, size-to-content capped height; add-shift
form restructured). v2.10.5: custom FridgeDialog
 * (transparent window, own card, TextView buttons) replaces
 * AlertDialog everywhere -- square-top dialog buttons persisted
 * through v2.10.4. v2.10.0: Duet two-row bottom
 * ticker (NFL/MLB/NBA scores + WORLD/US/PGH headlines, tap pause,
 * night-dim pause, Settings toggle). v2.9.0: Duet B one-screen profile (bottom tabs, today rail,
 * dinner+shopping combined, Steelers/Penguins/Pirates by season);
 * phone UI frozen. v2.8.2: QR scan moved from an
 * AlertDialog to full-screen QrScanActivity (Recipe Box's working
 * scanner; the dialog version failed on Matthew's Pixel), IMPORT
 * dialog buttons stack/single-line on phones. v2.8.1 phone layout: narrow
 * widths get short single-line scrollable tabs, compact header,
 * stacked columns; orientation unlocked for phone portrait.
 * v2.8.0 QR setup sharing
 * (SHARE/IMPORT SETUP in Settings, ZXing); v2.7.0 commercial UI polish:
 * one design system (Retro tokens + helpers below) on every surface.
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
    private View[] tabIndicators = new View[TAB_NAMES.length];
    private HorizontalScrollView tabScroll;
    private int tab = TAB_CAL;
    private final Handler handler = new Handler();

    private List<ICal.Event> events = new ArrayList<ICal.Event>();
    private boolean eventsStale = false, eventsDemo = false, fetchingCal = false;
    private long lastCalFetch = 0, lastWxFetch = 0;
    private JSONObject weather;
    private String sportsNext = "", sportsLast = "", sportsRecord = "";
    private List<Sports.Team> sportsTeams = new ArrayList<Sports.Team>();
    private List<GoogleSheets.Item> shopItems = new ArrayList<GoogleSheets.Item>();
    private boolean shopLoaded = false, shopStale = false;
    private long lastSheetPoll = 0;
    private String syncStatus = "";
    // v2.8.0 QR setup sharing state (v2.8.2: scan runs in
    // QrScanActivity, launched for result; permission asked here
    // first, same as Recipe Box)
    private static final int REQ_CAMERA = 2801, REQ_SCAN = 2802;
    private EditText setupUrlField, setupTokField;
    private FridgeDialog importDialog;
    // v2.0 month view state
    private int calYear, calMonth; // month 0-11
    private long selectedDayMs = 0;
    // Ambient Weather station
    private Ambient.Station station;
    private long lastAmbientFetch = 0, stationUpdatedMs = 0;
    private String stationError = "";
    private double prevPressure = Double.NaN;
    // v2.10.0 Duet ticker state
    private TickerView tickerScoresView, tickerNewsView;
    private long lastTickerScoresFetch = 0, lastTickerNewsFetch = 0;
    private boolean tickerLive = false, fetchingTickerScores = false,
            fetchingTickerNews = false;
    // v2.11.0 presence screensaver state (Duet only)
    private static final int REQ_PRESENCE = 2803;
    private FrameLayout saverOverlay;
    private ScreensaverView saverView;
    private Presence presence;
    private boolean saverShowing = false, saverPreview = false;
    private long lastPresenceMs = 0, lastTouchMs = 0, saverSinceMs = 0;
    private String presenceStatus = "Not started";
    private long lastRadarFetch = 0, lastIssFetch = 0,
            lastWxRadarFetch = 0, lastGameFetch = 0;
    private boolean fetchingRadar = false, fetchingIss = false,
            fetchingWxRadar = false, fetchingGame = false;
    private Screensaver.LiveGame liveGame = null;
    // v2.13.0 Home Assistant side overlay; v2.13.2 full-screen
    // hidden side above content+tabs+ticker, below screensaver.
    private FrameLayout rootWrap;
    private Ha.HaView haView;
    private boolean haShowing = false;
    private boolean haScanPending = false;

    // v2.15.8: plain-text Samsung fridge stats beside the
    // Calendar header's Prev button (Matthew Dec 24 2026).
    // Live from HA (same ha_url/ha_token config as the hidden
    // HA side); empty string = show nothing at all.
    private TextView fridgeStatsView;
    private String fridgeStatsText = "";
    private boolean fridgeStatsFetching = false;
    private boolean fridgeStatsTicking = false;
    private long lastFridgeStatsFetch = 0;
    // v2.17.0 MEAT COOK (Chef iQ probe, live via HA).
    private boolean meatShowing = false;
    private ChefIq.Readings chefReadings;
    private boolean chefFetchOk = false, chefFetching = false,
            chefTicking = false;
    private boolean chefDotLive = false, chefDotFetching = false;
    private long lastChefDotFetch = 0;
    private MeatIconView meatIcon;
    private ProbeView probeView;
    private TextView meatFoodView, meatAmbientView, meatBatteryView,
            meatStatusView, meatHintView;

    // ---------- lifecycle / shell ----------

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        prefs = GoogleSheets.prefs(this);
        Logg.log("Fridge Hub start");
        Retro.init(this); // v2.16.0: bundled Inter, before any view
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
        refreshTicker(false);
        lastPresenceMs = lastTouchMs = System.currentTimeMillis();
        handler.postDelayed(tick, 30000);
        handler.postDelayed(saverTick, 1000);
        syncPresence();
    }

    @Override protected void onDestroy() {
        handler.removeCallbacks(tick);
        handler.removeCallbacks(saverTick);
        handler.removeCallbacks(fridgeStatsTick);
        if (presence != null) presence.stop();
        super.onDestroy();
    }

    @Override protected void onResume() {
        super.onResume();
        hideSystemBars();
        lastTouchMs = System.currentTimeMillis();
        applyDim(); // also re-kicks the ticker crawl
        syncPresence();
    }

    @Override protected void onPause() {
        if (presence != null) presence.stop();
        super.onPause();
    }

    /** Any touch counts as presence; a tap on the screensaver
     *  wakes it and is consumed (never clicks through). */
    @Override public boolean dispatchTouchEvent(MotionEvent ev) {
        if (ev.getAction() == MotionEvent.ACTION_DOWN) {
            lastTouchMs = System.currentTimeMillis();
            if (saverShowing) {
                hideSaver();
                return true;
            }
        }
        return super.dispatchTouchEvent(ev);
    }

    @Override public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        // Rotation / window resize: rebuild shell so narrow/wide
        // layout (tabs, header, columns) matches the new width.
        buildShell();
        showTab(tab);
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
        int flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY;
        // v2.10.1: on the Duet (ChromeOS) the missing LAYOUT_*
        // flags left a system-bar inset under the root layout --
        // the cream/white band below the ticker in Matthew's
        // Dec 21 photo (window background showing through).
        // Duet profile lays out full-window so the ticker anchors
        // at the true bottom edge; phones keep the inset behavior
        // (Fire OS nav-bar lesson above).
        boolean duetProfile = prefs != null && duet();
        if (duetProfile) {
            flags |= View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN;
        }
        getWindow().getDecorView().setFitsSystemWindows(!duetProfile);
        getWindow().getDecorView().setSystemUiVisibility(flags);
    }

    private final Runnable tick = new Runnable() {
        public void run() {
            updateClock();
            applyDim();
            long now = System.currentTimeMillis();
            if (now - lastCalFetch > 15 * 60000L) refreshCalendar(false);
            if (now - lastWxFetch > 30 * 60000L) refreshWeatherSports(false);
            if (now - lastAmbientFetch > 5 * 60000L) refreshAmbient(false);
            if (duet() && prefs.getBoolean("ticker_on", true)) {
                long scoresEvery = tickerLive ? 60000L : 5 * 60000L;
                if (now - lastTickerScoresFetch > scoresEvery)
                    refreshTickerScores();
                // Alerts check every 5 min; headlines inside are
                // gated to 15 min (see refreshTickerNews).
                if (now - lastTickerNewsFetch > 5 * 60000L)
                    refreshTickerNews();
            }
            if ((tab == TAB_SHOP || tab == TAB_DINNER)
                    && GoogleSheets.connected(MainActivity.this)
                    && now - lastSheetPoll > 3 * 60000L) {
                lastSheetPoll = now;
                if (tab == TAB_SHOP) refreshShopping(); else pullDinner();
            }
            if (!haShowing && ((duet() && tab != TAB_DINNER
                    && tab != TAB_SHOP && tab != TAB_SET)
                    || tab == TAB_CAL || tab == TAB_KEEGAN
                    || tab == TAB_FUTSAL)) render();
            handler.postDelayed(this, 30000);
        }
    };

    private int widthDp() {
        android.util.DisplayMetrics dm =
                getResources().getDisplayMetrics();
        return (int) (dm.widthPixels / dm.density);
    }
    private int heightDp() {
        android.util.DisplayMetrics dm =
                getResources().getDisplayMetrics();
        return (int) (dm.heightPixels / dm.density);
    }
    /** Duet B profile (v2.9.0): auto on large landscape, Settings override. */
    private boolean duet() {
        return Duet.useDuet(Duet.cleanPref(
                prefs.getString("layout_profile", Duet.AUTO)),
                widthDp(), heightDp());
    }
    private boolean narrow() { return Responsive.narrow(widthDp()); }
    private boolean compact() { return Responsive.compact(widthDp()); }

    /** v2.16.0: the deep-teal ground — subtle vertical gradient,
     *  top #0D474E -> bottom #062A2F (badge palette). */
    private GradientDrawable bgGradient() {
        GradientDrawable g = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{Retro.BG_TOP, Retro.BG_BOT});
        return g;
    }

    private void buildShell() {
        if (duet()) { buildDuetShell(); return; }
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(bgGradient());

        // orange wave accent band (wall-calendar inspiration);
        // slimmer on phones so content starts higher (v2.8.1:
        // Matthew — whole UI sat low, tab labels clipped).
        final boolean narrow = narrow();
        final boolean compact = compact();
        root.addView(new WaveView(this),
                new LinearLayout.LayoutParams(-1, dp(narrow ? 8 : 14)));

        // Header. Wide (Duet): title | clock/date | status, clock
        // centered by equal 240dp sides. Narrow (phone): one compact
        // row title+clock, then a single status line — no tall
        // three-column block pushing content down.
        if (!narrow) {
            LinearLayout header = new LinearLayout(this);
            header.setOrientation(LinearLayout.HORIZONTAL);
            header.setGravity(Gravity.CENTER_VERTICAL);
            header.setPadding(dp(20), dp(4), dp(20), dp(0));
            TextView title = text("FRIDGE HUB", 25, Retro.ORANGE, true);
            title.setLetterSpacing(0.08f);
            title.setGravity(Gravity.CENTER_VERTICAL);
            title.setSingleLine(true);
            header.addView(title, new LinearLayout.LayoutParams(dp(240), -2));
            LinearLayout mid = new LinearLayout(this);
            mid.setOrientation(LinearLayout.VERTICAL);
            mid.setGravity(Gravity.CENTER);
            clockView = text("", 32, Retro.ON_BG, true);
            clockView.setGravity(Gravity.CENTER);
            clockView.setSingleLine(true);
            dateView = text("", 15, Retro.ON_BG_MUTED, false);
            dateView.setGravity(Gravity.CENTER);
            dateView.setSingleLine(true);
            mid.addView(clockView);
            mid.addView(dateView);
            header.addView(mid, new LinearLayout.LayoutParams(0, -2, 1f));
            statusView = text("", 15, Retro.ON_BG_MUTED, false);
            statusView.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
            statusView.setLineSpacing(0, 1.15f);
            header.addView(statusView, new LinearLayout.LayoutParams(dp(200), -2));
            header.addView(haButton());
            root.addView(header);
        } else {
            LinearLayout header = new LinearLayout(this);
            header.setOrientation(LinearLayout.VERTICAL);
            header.setPadding(dp(14), dp(2), dp(14), dp(0));
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            TextView title = text("FRIDGE HUB", compact ? 20 : 22,
                    Retro.ORANGE, true);
            title.setLetterSpacing(0.06f);
            title.setSingleLine(true);
            row.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
            clockView = text("", compact ? 22 : 24, Retro.ON_BG, true);
            clockView.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
            clockView.setSingleLine(true);
            row.addView(clockView);
            LinearLayout.LayoutParams haLp2 = new LinearLayout.LayoutParams(-2, -2);
            haLp2.setMargins(dp(10), 0, 0, 0);
            Button haBtn = haButton(); haBtn.setText("\u2302 HA");
            row.addView(haBtn, haLp2);
            header.addView(row);
            LinearLayout row2 = new LinearLayout(this);
            row2.setOrientation(LinearLayout.HORIZONTAL);
            row2.setGravity(Gravity.CENTER_VERTICAL);
            dateView = text("", 13, Retro.ON_BG_MUTED, false);
            dateView.setSingleLine(true);
            dateView.setEllipsize(android.text.TextUtils.TruncateAt.END);
            row2.addView(dateView, new LinearLayout.LayoutParams(0, -2, 1f));
            statusView = text("", 13, Retro.ON_BG_MUTED, false);
            statusView.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
            statusView.setSingleLine(true);
            statusView.setEllipsize(android.text.TextUtils.TruncateAt.END);
            row2.addView(statusView, new LinearLayout.LayoutParams(0, -2, 1.4f));
            header.addView(row2);
            root.addView(header);
        }
        updateClock();

        // Tab bar: single-line labels only (wrapped second lines
        // clipped at the fixed 56dp height on phones). Narrow uses
        // short labels in a horizontal scroller; the gear is pinned
        // outside the scroller so Settings is always reachable.
        // Wide keeps equal-weight full labels filling the Duet width.
        LinearLayout tabBar = new LinearLayout(this);
        tabBar.setOrientation(LinearLayout.HORIZONTAL);
        tabBar.setGravity(Gravity.CENTER_VERTICAL);
        tabBar.setPadding(dp(narrow ? 8 : 14), dp(narrow ? 4 : 6),
                dp(narrow ? 8 : 14), dp(narrow ? 6 : 10));
        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setGravity(Gravity.CENTER_VERTICAL);
        for (int i = 0; i < TAB_NAMES.length; i++) {
            final int idx = i;
            Button b = new Button(this);
            b.setText(Responsive.tabLabel(i, narrow));
            b.setTextSize(i == TAB_SET ? 22 : (narrow ? 14 : 15));
            b.setTypeface(Retro.HEAD);
            b.setAllCaps(false);
            b.setLetterSpacing(0.03f);
            b.setSingleLine(true);
            b.setGravity(Gravity.CENTER);
            b.setIncludeFontPadding(false);
            b.setMinHeight(dp(narrow ? 48 : 56));
            b.setMinimumHeight(dp(narrow ? 48 : 56));
            b.setPadding(dp(narrow ? 14 : 6), 0, dp(narrow ? 14 : 6), 0);
            b.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { showTab(idx); }
            });
            tabButtons[i] = b;
            if (i == TAB_SET) continue; // pinned after the scroller
            tabs.addView(tabCell(i, b, narrow), narrow
                    ? new LinearLayout.LayoutParams(-2, -2)
                    : new LinearLayout.LayoutParams(0, -2, 1f));
        }
        tabScroll = new HorizontalScrollView(this);
        tabScroll.setHorizontalScrollBarEnabled(false);
        tabScroll.addView(tabs, new HorizontalScrollView.LayoutParams(-2, -2));
        tabBar.addView(tabScroll, new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout.LayoutParams gearLp = new LinearLayout.LayoutParams(
                dp(narrow ? 52 : 64), dp(narrow ? 48 : 56));
        gearLp.setMargins(dp(3), 0, dp(3), 0);
        tabBar.addView(tabButtons[TAB_SET], gearLp);
        root.addView(tabBar);

        content = new FrameLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(-1, 0, 1f));
        saverOverlay = null; // screensaver is Duet-only
        saverView = null;
        saverShowing = false;
        rootWrap = new FrameLayout(this);
        rootWrap.addView(root, new FrameLayout.LayoutParams(-1, -1));
        setContentView(rootWrap, new android.view.ViewGroup.LayoutParams(
                -1, -1));
        hideSystemBars();
    }

    /** Duet shell: teal ground, one-screen content, bottom tabs. */
    private void buildDuetShell() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(bgGradient());
        // v2.16.0: the old 6dp orange strip is recolored to the
        // gradient's top tone — it disappears into the ground
        // without moving anything by a pixel.
        View strip = new View(this);
        strip.setBackgroundColor(Retro.BG_TOP);
        root.addView(strip, new LinearLayout.LayoutParams(-1, dp(6)));
        content = new FrameLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(-1, 0, 1f));
        // v2.15.0: slim tab bar like the HA bottom menu Matthew
        // liked. v2.16.0: frosted glass — translucent ice over the
        // teal ground (no backdrop blur in a plain view hierarchy;
        // the translucency + hairline reads as frost), selected tab
        // carries a solid ice pill (see showTab).
        LinearLayout tabWrap = new LinearLayout(this);
        tabWrap.setOrientation(LinearLayout.VERTICAL);
        tabWrap.setBackgroundColor(Retro.FROST);
        View hair = new View(this);
        hair.setBackgroundColor(Retro.FROST_LINE);
        tabWrap.addView(hair, new LinearLayout.LayoutParams(-1, dp(1)));
        LinearLayout tabBar = new LinearLayout(this);
        tabBar.setOrientation(LinearLayout.HORIZONTAL);
        tabBar.setGravity(Gravity.CENTER_VERTICAL);
        tabBar.setPadding(dp(14), 0, dp(14), dp(4));
        for (int i = 0; i < TAB_NAMES.length; i++) {
            final int idx = i;
            Button b = new Button(this);
            // v2.9.1: DINNER+SHOPPING one tab on Duet (redundant
            // pair); weighted widths + 15sp so WEATHER + SPORTS
            // no longer clips its final S.
            b.setText(Responsive.duetTabLabel(i));
            b.setTextSize(i == TAB_SET ? 24 : 15);
            b.setTypeface(Retro.HEAD);
            b.setAllCaps(false);
            b.setLetterSpacing(0f);
            b.setSingleLine(true);
            b.setGravity(Gravity.CENTER);
            b.setIncludeFontPadding(false);
            b.setPadding(dp(2), 0, dp(2), 0);
            b.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { showTab(idx); }
            });
            tabButtons[i] = b;
            if (!Responsive.duetTabVisible(i)) continue;
            tabBar.addView(tabCell(i, b, false),
                    new LinearLayout.LayoutParams(0, -2,
                            Responsive.duetTabWeight(i)));
        }
        tabScroll = null;
        tabWrap.addView(tabBar);
        root.addView(tabWrap);
        // v2.10.0: two-row ticker below the tab bar (variant B),
        // using the dead bottom band; content weight above shrinks,
        // one-screen rule holds. Duet only; phone shell untouched.
        tickerScoresView = null;
        tickerNewsView = null;
        if (prefs.getBoolean("ticker_on", true))
            root.addView(buildTickerBand());
        // Phone header views unused in Duet profile; keep non-null.
        clockView = text("", 1, Retro.INK, false);
        dateView = text("", 1, Retro.INK, false);
        statusView = text("", 1, Retro.INK, false);
        // Screensaver overlay covers EVERYTHING edge-to-edge
        // (Matthew Dec 23: all savers must fill the screen --
        // HA bottom bar / ticker were showing underneath).
        // Rebuilt with the shell; a showing saver is dismissed
        // by the rebuild.
        saverShowing = false;
        FrameLayout wrap = new FrameLayout(this);
        rootWrap = wrap;
        wrap.addView(root, new FrameLayout.LayoutParams(-1, -1));
        saverView = new ScreensaverView(this);
        saverOverlay = new FrameLayout(this);
        saverOverlay.setBackgroundColor(Color.BLACK);
        saverOverlay.addView(saverView,
                new FrameLayout.LayoutParams(-1, -1));
        saverOverlay.setVisibility(View.GONE);
        wrap.addView(saverOverlay,
                new FrameLayout.LayoutParams(-1, -1));
        setContentView(wrap, new android.view.ViewGroup.LayoutParams(
                -1, -1));
        hideSystemBars();
    }

    /** Slim tab cell: indicator bar over a plain text tab. */
    private LinearLayout tabCell(int i, Button b, boolean narrow) {
        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER_HORIZONTAL);
        View ind = new View(this);
        ind.setBackgroundColor(Color.TRANSPARENT);
        tabIndicators[i] = ind;
        LinearLayout.LayoutParams ilp =
                new LinearLayout.LayoutParams(dp(40), dp(3));
        ilp.setMargins(0, 0, 0, dp(3));
        cell.addView(ind, ilp);
        b.setBackgroundColor(Color.TRANSPARENT);
        b.setStateListAnimator(null);
        b.setElevation(0);
        cell.addView(b, new LinearLayout.LayoutParams(
                narrow ? -2 : -1, dp(narrow ? 44 : 48)));
        return cell;
    }

    private void showTab(int t) {
        meatShowing = false;
        if (haShowing) {
            if (haView != null) {
                haView.stopPolling();
                if (haView.getParent() instanceof android.view.ViewGroup)
                    ((android.view.ViewGroup) haView.getParent()).removeView(haView);
            }
            haView = null; haShowing = false;
        }
        tab = t;
        for (int i = 0; i < tabButtons.length; i++) {
            boolean sel = i == t || (duet() && i == TAB_DINNER
                    && t == TAB_SHOP);
            // v2.16.0 Ice Cards: selected tab is a solid ice pill
            // with ink text; the rest are quiet ice-on-teal labels.
            // The indicator view stays in the cell (layout is
            // unchanged) but no longer paints.
            if (sel) {
                tabButtons[i].setBackground(rounded(Retro.SURFACE, 20));
                tabButtons[i].setTextColor(Retro.INK);
            } else {
                tabButtons[i].setBackgroundColor(Color.TRANSPARENT);
                tabButtons[i].setTextColor(Retro.TAB_OFF);
            }
            tabButtons[i].setElevation(0);
            if (tabIndicators[i] != null)
                tabIndicators[i].setBackgroundColor(Color.TRANSPARENT);
        }
        if (tabScroll != null && t != TAB_SET) {
            final Button selBtn = tabButtons[t];
            tabScroll.post(new Runnable() {
                public void run() {
                    int x = Math.max(0, selBtn.getLeft() - dp(12));
                    tabScroll.smoothScrollTo(x, 0);
                }
            });
        }
        if (t == TAB_SHOP) refreshShopping();
        if (t == TAB_DINNER) pullDinner();
        if (duet() && (t == TAB_DINNER || t == TAB_SHOP)) {
            refreshShopping(); pullDinner();
        }
        render();
    }

    /** HA logo tap: toggle the Home Assistant side overlay. */
    private void toggleHa() {
        try {
            if (haShowing) { exitHa(); return; }
            haView = new Ha.HaView(this, prefs, new Ha.Host() {
                public void exitHa() { MainActivity.this.exitHa(); }
                public void scanHaQr() {
                    haScanPending = true;
                    startScanFlow();
                }
            });
            // v2.13.2: hidden side -- full-screen over content,
            // tab bar and ticker; screensaver stays above it.
            haView.setClickable(true);
            rootWrap.addView(haView, new FrameLayout.LayoutParams(-1, -1));
            haView.bringToFront();
            if (saverOverlay != null) saverOverlay.bringToFront();
            haShowing = true;
        } catch (Exception e) {
            Logg.log("HA open error: " + e);
            Toast.makeText(this, "HA failed to open: " + e.getMessage(),
                    Toast.LENGTH_LONG).show();
        }
    }
    private void exitHa() {
        if (haView != null) {
            haView.stopPolling();
            if (haView.getParent() instanceof android.view.ViewGroup)
                ((android.view.ViewGroup) haView.getParent()).removeView(haView);
            haView = null;
        }
        haShowing = false;
        render();
    }
    /** Small HA logo+text button (top-right; clock nudges left). */
    private Button haButton() {
        Button b = new Button(this);
        b.setText("\u2302 Home Assistant");
        b.setTextSize(15);
        b.setAllCaps(false);
        b.setSingleLine(true);
        b.setTextColor(Color.WHITE);
        GradientDrawable g = rounded(Color.rgb(3, 169, 244), 22);
        b.setBackground(g);
        b.setMinHeight(dp(44));
        b.setMinimumHeight(dp(44));
        b.setPadding(dp(16), 0, dp(16), 0);
        b.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { toggleHa(); }
        });
        return b;
    }

    private void render() {
        content.removeAllViews();
        // v2.15.8: the calendar renderers re-seat this; clearing
        // it here stops the fridge-stats poll on other tabs.
        fridgeStatsView = null;
        meatIcon = null;
        probeView = null;
        if (duet() && tab != TAB_SET) {
            LinearLayout page = new LinearLayout(this);
            page.setOrientation(LinearLayout.VERTICAL);
            page.setPadding(dp(18), dp(4), dp(18), dp(4));
            content.addView(page);
            try {
                // v2.17.0: MEAT COOK is a sub-page of DINNER —
                // same shell, tab bar and ticker; the DINNER
                // tab stays selected because tab never changes.
                if (meatShowing) renderDuetMeat(page);
                else renderDuet(page);
            } catch (Exception e) {
                Logg.log("duet render error: " + e);
                page.addView(text("Something went wrong drawing this tab: "
                        + e.getMessage(), 18, Retro.DEEP_RED, true));
            }
            return;
        }
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        int pad = Responsive.pagePaddingDp(widthDp());
        // Bottom padding clears the nav bar without a fixed 64dp
        // dead zone on phones (content sat low / cut, v2.8.1).
        page.setPadding(dp(pad), dp(narrow() ? 2 : 6), dp(pad),
                dp(narrow() ? 28 : 64));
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
            LinearLayout err = card();
            err.addView(text("Something went wrong drawing this tab.",
                    20, Retro.DEEP_RED, true));
            err.addView(text(String.valueOf(e.getMessage()),
                    16, Retro.FADED, false));
            page.addView(err);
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
        String st = sb.toString();
        if (narrow()) st = st.replace("\n", " · ");
        statusView.setText(st);
    }

    private void applyKeepOn() {
        if (prefs.getBoolean("keep_on", true))
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    private void applyDim() {
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        boolean dim = Duet.nightDimActive(
                prefs.getBoolean("night_dim", true),
                Calendar.getInstance().get(Calendar.HOUR_OF_DAY));
        // Night dim + screensaver dim brightness only (never
        // screen-off). v2.11.1: neither pauses the ticker --
        // v2.11.0 lifted the night pause only while the saver
        // showed, so waking at night froze the crawl (Matthew
        // Dec 22 12:32 AM). Kick both rows so wake / preview
        // exit / saver show always resumes scrolling.
        lp.screenBrightness = (dim || saverShowing) ? 0.08f : -1f;
        getWindow().setAttributes(lp);
        if (tickerScoresView != null) tickerScoresView.kick();
        if (tickerNewsView != null) tickerNewsView.kick();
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
        if (size <= 16) t.setLineSpacing(0, 1.12f);
        return t;
    }

    private GradientDrawable rounded(int color, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    private GradientDrawable cardBg() {
        // v2.16.0: ice card, generous radius, NO outline — the
        // card is defined by its elevation shadow on the teal
        // ground, Apple-style.
        return rounded(Retro.CARD, 24);
    }

    private GradientDrawable cellBg(int fill, int strokeColor, int strokeDp) {
        GradientDrawable g = rounded(fill, 12);
        if (strokeDp > 0) g.setStroke(dp(strokeDp), strokeColor);
        return g;
    }

    // ---------- design system (v2.7.0; reskinned v2.16.0) ----------
    // Radii: cards/heroes/dialogs 24, buttons/cells 12, chips 9,
    // pills fully round. Ice Cards: no outline strokes anywhere —
    // cards are ice fills floating on 6dp elevation shadows over
    // the deep-teal ground. Buttons: primary = filled orange
    // gradient, secondary = orange-outline on ice, destructive =
    // muted-red outline (never a filled red slab). Every tappable
    // surface ripples. Touch targets >= 48dp.

    /** Wrap a background so taps ripple inside its rounded shape. */
    private Drawable pressable(Drawable content, int radiusDp, int ripple) {
        return new RippleDrawable(ColorStateList.valueOf(ripple),
                content, rounded(Color.WHITE, radiusDp));
    }

    /** Filled-primary gradient: deep enough for white text (5.2:1
     *  at the dark end) while keeping the vivid orange identity. */
    private GradientDrawable primaryBg(int radiusDp) {
        GradientDrawable g = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{Retro.ORANGE_DARK, Retro.ORANGE_DEEP});
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    /** Hero gradient (dark charcoal or teal) at card radius. */
    private GradientDrawable heroBg(int dark, int light) {
        GradientDrawable g = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR, new int[]{light, dark});
        g.setCornerRadius(dp(24));
        return g;
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(cardBg());
        c.setElevation(dp(6));
        c.setPadding(dp(18), dp(14), dp(18), dp(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, dp(5), 0, dp(5));
        c.setLayoutParams(lp);
        return c;
    }

    /** Small tracked-out label above a hero/section value. */
    private TextView eyebrow(String s, int color) {
        TextView t = text(s, 14, color, true);
        t.setLetterSpacing(0.12f);
        return t;
    }

    /** Page title, same on every tab. Sits on the teal ground,
     *  so it takes the on-ground ice color (v2.16.0). */
    private TextView pageTitle(String s) {
        TextView t = text(s, 24, Retro.ON_BG, true);
        t.setLetterSpacing(0.02f);
        t.setPadding(0, 0, 0, dp(2));
        return t;
    }

    /** Settings section title: ink, above field labels in hierarchy. */
    private TextView sectionTitle(String s) {
        TextView t = text(s, 18, Retro.CHOC, true);
        t.setLetterSpacing(0.04f);
        t.setPadding(0, 0, 0, dp(4));
        return t;
    }

    private View divider() {
        View v = new View(this);
        v.setBackgroundColor(Retro.LINE_GREY);
        LinearLayout.LayoutParams lp =
                new LinearLayout.LayoutParams(-1, Math.max(1, dp(1)));
        lp.setMargins(0, dp(4), 0, dp(4));
        v.setLayoutParams(lp);
        return v;
    }

    private Button baseButton(String label) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(17);
        b.setTypeface(Retro.HEAD);
        b.setAllCaps(false);
        b.setLetterSpacing(0.02f);
        b.setMinHeight(dp(56));
        b.setMinimumHeight(dp(56));
        b.setPadding(dp(18), dp(6), dp(18), dp(6));
        return b;
    }

    /** Primary action: filled orange gradient, white text, lift. */
    private Button primaryButton(String label) {
        Button b = baseButton(label);
        b.setTag("primary");
        b.setTextColor(Color.WHITE);
        b.setBackground(pressable(primaryBg(12), 12,
                Color.argb(70, 255, 255, 255)));
        b.setElevation(dp(2));
        return b;
    }

    /** Secondary action: ice, orange border + text. */
    private Button secondaryButton(String label) {
        Button b = baseButton(label);
        b.setTag("secondary");
        b.setTextColor(Retro.ORANGE_DARK);
        GradientDrawable bg = rounded(Retro.SURFACE, 12);
        bg.setStroke(dp(2), Retro.ORANGE_DARK);
        b.setBackground(pressable(bg, 12, Color.argb(36, 249, 115, 22)));
        return b;
    }

    /** Destructive action: muted-red outline, never a red slab. */
    private Button destructiveButton(String label) {
        Button b = baseButton(label);
        b.setTag("destructive");
        b.setTextColor(Retro.RED_DEEP);
        GradientDrawable bg = rounded(Retro.SURFACE, 12);
        bg.setStroke(dp(2), Retro.RED_DEEP);
        b.setBackground(pressable(bg, 12, Color.argb(36, 185, 28, 28)));
        return b;
    }

    /**
     * Compact orange-outline pill (dinner EDIT / NOTES): ice fill,
     * orange text + border, 48dp tall for fridge-distance tapping.
     * filled = soft-orange tint (a note exists on that day).
     */
    private Button pillButton(String label, boolean filled) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(15);
        b.setTypeface(Retro.HEAD);
        b.setAllCaps(false);
        b.setLetterSpacing(0.03f);
        b.setTextColor(Retro.ORANGE_DARK);
        GradientDrawable bg = rounded(
                filled ? Retro.ORANGE_SOFT : Retro.SURFACE, 24);
        bg.setStroke(dp(2), Retro.ORANGE_DARK);
        b.setBackground(pressable(bg, 24, Color.argb(36, 249, 115, 22)));
        b.setMinHeight(dp(48));
        b.setMinimumHeight(dp(48));
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setPadding(dp(6), dp(4), dp(6), dp(4));
        return b;
    }

    /** One input style everywhere: ice, visible border, 56dp.
     *  (Settings fields were white-on-white with no border.) */
    private void styleField(EditText e) {
        GradientDrawable bg = rounded(Retro.SURFACE, 12);
        bg.setStroke(dp(1), Retro.LINE_GREY);
        e.setBackground(bg);
        e.setTextColor(Retro.INK);
        e.setHintTextColor(Retro.MUTED);
        e.setPadding(dp(14), dp(12), dp(14), dp(12));
        e.setMinHeight(dp(56));
    }

    /** Compact field for height-capped form dialogs (add-shift):
     *  44dp instead of 56, tighter padding. */
    private void styleFieldCompact(EditText e) {
        styleField(e);
        e.setPadding(dp(12), dp(8), dp(12), dp(8));
        e.setMinHeight(dp(44));
    }

    private void styleCheck(CheckBox c) {
        c.setTextColor(Retro.INK);
        c.setTextSize(17);
        c.setMinHeight(dp(52));
        c.setButtonTintList(new ColorStateList(
                new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{Retro.ORANGE_DARK, Retro.MUTED}));
    }

    // ---------- custom dialogs (v2.10.5) ----------
    // AlertDialog is gone entirely. Matthew's Dec 21 photos showed
    // filled dialog buttons (Save / +ADD / SAVE SHIFT) with square
    // top corners through v2.10.2 (inset+ripple), v2.10.3 and
    // v2.10.4 (plain drawable, no elevation/animator/tint) -- both
    // the AlertDialog button bar AND in-content Buttons (+ADD)
    // clipped, while identical non-dialog primaries (TODAY,
    // + ADD SHIFT) render fully rounded. Common factor left: the
    // AlertDialog window/decor/button machinery itself. So every
    // dialog is now a plain Dialog with a transparent window, our
    // own rounded card root with generous padding, title fixed at
    // top, body in the middle, and a custom button row INSIDE the
    // content. Every dialog button (row + in-content) is a
    // TextView with the exact pressable(primaryBg/secondary)
    // backgrounds the working non-dialog buttons use -- no Button
    // theme insets, no elevation, no animator, no tint.
    // clipChildren/clipToPadding are off up the whole chain
    // (ScrollViews keep clipping so forms can't paint over the
    // title/button row while scrolling).

    private static final int BTN_PRIMARY = 0;      // filled orange
    private static final int BTN_TEXT = 1;         // orange text
    private static final int BTN_TEXT_RED = 2;     // red text
    private static final int BTN_DESTRUCTIVE = 3;  // filled red
    private static final int BTN_SECONDARY = 4;    // outline
    private static final int BTN_DESTRUCTIVE_OUTLINE = 5;

    /** Dialog button as a TextView: same look as primaryButton /
     *  secondaryButton / destructiveButton, none of the Button
     *  theme machinery that clipped inside AlertDialog. */
    private TextView dialogButton(String label, int kind) {
        TextView b = new TextView(this);
        b.setText(label);
        b.setTextSize(16);
        b.setTypeface(Retro.HEAD);
        b.setAllCaps(false);
        b.setLetterSpacing(0.02f);
        b.setGravity(Gravity.CENTER);
        b.setClickable(true);
        b.setFocusable(true);
        b.setMinHeight(dp(52));
        b.setMinimumHeight(dp(52));
        b.setMinWidth(dp(120));
        b.setMinimumWidth(dp(120));
        b.setPadding(dp(18), dp(10), dp(18), dp(10));
        if (kind == BTN_PRIMARY) {
            b.setTextColor(Color.WHITE);
            b.setBackground(pressable(primaryBg(12), 12,
                    Color.argb(70, 255, 255, 255)));
        } else if (kind == BTN_DESTRUCTIVE) {
            b.setTextColor(Color.WHITE);
            b.setBackground(pressable(rounded(Retro.RED_DEEP, 12), 12,
                    Color.argb(70, 255, 255, 255)));
        } else if (kind == BTN_SECONDARY) {
            b.setTextColor(Retro.ORANGE_DARK);
            GradientDrawable bg = rounded(Retro.SURFACE, 12);
            bg.setStroke(dp(2), Retro.ORANGE_DARK);
            b.setBackground(pressable(bg, 12,
                    Color.argb(36, 249, 115, 22)));
        } else if (kind == BTN_DESTRUCTIVE_OUTLINE) {
            b.setTextColor(Retro.RED_DEEP);
            GradientDrawable bg = rounded(Retro.SURFACE, 12);
            bg.setStroke(dp(2), Retro.RED_DEEP);
            b.setBackground(pressable(bg, 12,
                    Color.argb(36, 185, 28, 28)));
        } else {
            b.setTextColor(kind == BTN_TEXT_RED
                    ? Retro.RED_DEEP : Retro.ORANGE_DARK);
            b.setBackground(pressable(rounded(Color.TRANSPARENT, 12),
                    12, Color.argb(36, 249, 115, 22)));
        }
        return b;
    }

    private class FridgeDialog {
        final Dialog dialog;
        final LinearLayout card, body, buttonRow;
        TextView primaryBtn;
        boolean tall;
        // v2.17.0: text-entry dialogs anchor to the top of the
        // screen (see show()); set there, not by callers.
        boolean topAnchor;
        double widthFraction = -1;
        // v2.16.2: visible-frame tracking for the IME. frameCapH
        // caps the window height at the display area NOT covered
        // by the keyboard; -1 = no cap seen yet.
        int frameCapH = -1;
        int lastFrameH = -1;
        ViewTreeObserver.OnGlobalLayoutListener frameListener;

        FridgeDialog(String title) {
            dialog = new Dialog(MainActivity.this,
                    android.R.style.Theme_Translucent_NoTitleBar);
            card = new LinearLayout(MainActivity.this);
            card.setOrientation(LinearLayout.VERTICAL);
            // v2.10.6: popups must read as popups -- real
            // elevation shadow over a dimmed scrim (dinner/notes
            // blended into the page panels). v2.16.0: the warm
            // tinted stroke is gone with the rest of the outlines;
            // ice fill + shadow carries it.
            GradientDrawable cardBg = rounded(Retro.PAPER, 24);
            card.setBackground(cardBg);
            card.setElevation(dp(24));
            card.setPadding(dp(24), dp(20), dp(24), dp(16));
            // v2.10.7: card/body CLIP. With clip off, a height-
            // capped dialog let body content (add-shift email
            // field) paint over the fixed button row.
            card.setClipChildren(true);
            card.setClipToPadding(true);
            if (title != null && title.length() > 0) {
                TextView t = text(title, 22, Retro.INK, true);
                t.setPadding(0, 0, 0, dp(8));
                card.addView(t);
            }
            body = new LinearLayout(MainActivity.this);
            body.setOrientation(LinearLayout.VERTICAL);
            body.setClipChildren(true);
            body.setClipToPadding(true);
            card.addView(body, new LinearLayout.LayoutParams(-1, -2));
            buttonRow = new LinearLayout(MainActivity.this);
            buttonRow.setOrientation(LinearLayout.HORIZONTAL);
            buttonRow.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            buttonRow.setPadding(0, dp(12), 0, 0);
            buttonRow.setClipChildren(false);
            buttonRow.setClipToPadding(false);
            // Hairline above the button row: separates actions
            // from form content (add-shift photo read as one blob).
            View rule = new View(MainActivity.this);
            rule.setBackgroundColor(Retro.LINE_GREY);
            LinearLayout.LayoutParams rlp =
                    new LinearLayout.LayoutParams(-1, Math.max(1, dp(1)));
            rlp.setMargins(0, dp(10), 0, 0);
            card.addView(rule, rlp);
            card.addView(buttonRow,
                    new LinearLayout.LayoutParams(-1, -2));
            // Transparent padded wrapper so the card shadow has
            // room to fall instead of clipping at the window edge.
            FrameLayout wrap = new FrameLayout(MainActivity.this);
            wrap.setPadding(dp(20), dp(20), dp(20), dp(20));
            wrap.setClipChildren(false);
            wrap.setClipToPadding(false);
            wrap.addView(card, new FrameLayout.LayoutParams(-1, -2));
            dialog.setContentView(wrap);
            dialog.setCanceledOnTouchOutside(true);
            if (dialog.getWindow() != null) {
                dialog.getWindow().setBackgroundDrawable(
                        new ColorDrawable(Color.TRANSPARENT));
                // dimAmount alone does nothing without the flag --
                // that is why v2.10.5 popups had no scrim at all.
                dialog.getWindow().addFlags(WindowManager.LayoutParams
                        .FLAG_DIM_BEHIND);
                dialog.getWindow().setDimAmount(0.45f);
                dialog.getWindow().setSoftInputMode(
                        WindowManager.LayoutParams
                                .SOFT_INPUT_ADJUST_RESIZE);
            }
        }

        FridgeDialog message(String msg) {
            TextView m = text(msg, 17, Retro.INK, false);
            m.setLineSpacing(0, 1.15f);
            body.addView(m);
            return this;
        }

        FridgeDialog view(View v) {
            body.addView(v, new LinearLayout.LayoutParams(-1, -2));
            return this;
        }

        /** Form dialogs: body may scroll between the fixed title
         *  and button row when content exceeds the height cap
         *  (size-to-content since v2.10.6; IME resizes). */
        FridgeDialog tall() { tall = true; return this; }

        FridgeDialog widthFraction(double f) {
            widthFraction = f;
            return this;
        }

        /** Buttons added left-to-right. dismissAfter=false keeps
         *  the dialog open (validation / async save). */
        FridgeDialog button(String label, int kind,
                            final Runnable action,
                            final boolean dismissAfter) {
            final TextView b = dialogButton(label, kind);
            if (kind == BTN_PRIMARY || kind == BTN_DESTRUCTIVE)
                primaryBtn = b;
            b.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    if (dismissAfter) dialog.dismiss();
                    if (action != null) action.run();
                }
            });
            LinearLayout.LayoutParams lp =
                    new LinearLayout.LayoutParams(-2, -2);
            lp.setMargins(dp(6), dp(6), dp(6), dp(6));
            buttonRow.addView(b, lp);
            return this;
        }

        FridgeDialog button(String label, int kind, Runnable action) {
            return button(label, kind, action, true);
        }

        /** Does this dialog's content include a text field?
         *  (Any EditText in the card tree — form dialogs build
         *  their content before show(), so the walk is final.) */
        private boolean containsEditText(View v) {
            if (v instanceof EditText) return true;
            if (v instanceof ViewGroup) {
                ViewGroup g = (ViewGroup) v;
                for (int i = 0; i < g.getChildCount(); i++)
                    if (containsEditText(g.getChildAt(i))) return true;
            }
            return false;
        }

        void show() {
            // v2.17.0 (Matthew's Dec 28 suggestion, parked in
            // the bug list since): dialogs that raise the
            // keyboard — NOTES editor, dinner EDIT, Add Shift,
            // Calendar Add Event, Import Setup — anchor to the
            // TOP of the screen instead of the centre. Centred,
            // the window shrank and reflowed every time the IME
            // opened (v2.16.2/v2.16.3 managed that dance; this
            // ends it): top-anchored, the keyboard opens
            // underneath and the dialog never moves, while the
            // v2.16.2 sizing still caps the height at the
            // visible frame and the body scrolls inside it.
            // Dialogs without a text field (confirmations,
            // info, pickers) stay centred, untouched.
            topAnchor = containsEditText(card);
            // Narrow screens: 3+ buttons stack full-width instead
            // of squeezing/wrapping labels mid-word.
            if (narrow() && buttonRow.getChildCount() >= 3) {
                buttonRow.setOrientation(LinearLayout.VERTICAL);
                buttonRow.setGravity(Gravity.CENTER);
                for (int i = 0; i < buttonRow.getChildCount(); i++) {
                    LinearLayout.LayoutParams lp =
                            new LinearLayout.LayoutParams(-1, -2);
                    lp.setMargins(dp(6), dp(4), dp(6), dp(4));
                    buttonRow.getChildAt(i).setLayoutParams(lp);
                }
            }
            dialog.setOnDismissListener(
                    new DialogInterface.OnDismissListener() {
                        public void onDismiss(DialogInterface d) {
                            detachFrameListener();
                        }
                    });
            dialog.show();
            if (topAnchor && dialog.getWindow() != null) {
                // Gravity survives resize()'s setLayout(w, h),
                // which only rewrites width/height.
                WindowManager.LayoutParams lp =
                        dialog.getWindow().getAttributes();
                lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
                lp.y = dp(14);
                dialog.getWindow().setAttributes(lp);
            }
            resize();
            attachFrameListener();
        }

        /** v2.16.2 (Matthew's Dec 28 dinner-edit photos): the
         *  window is explicitly sized once at show() time, with
         *  the keyboard down. When the IME opened, nothing re-ran
         *  the sizing, and a body that fit under the cap at show
         *  time kept its wrap-content height -- so inside the
         *  keyboard-shrunk card the fixed title + full-height
         *  body + button row overflowed the bottom edge, the
         *  card clipped its children, and Cancel/Save sat below
         *  the visible area: unreachable, "Can't save." Watch
         *  the visible display frame; whenever it really changes
         *  (IME up/down), re-size with the frame as the height
         *  cap so the dialog always fits above the keyboard,
         *  then pull the focused field into view inside its
         *  ScrollView. */
        void attachFrameListener() {
            if (dialog.getWindow() == null) return;
            final View decor = dialog.getWindow().getDecorView();
            frameListener =
                    new ViewTreeObserver.OnGlobalLayoutListener() {
                public void onGlobalLayout() {
                    Rect rf = new Rect();
                    decor.getWindowVisibleDisplayFrame(rf);
                    int fh = rf.height();
                    if (fh <= 0 || fh == lastFrameH) return;
                    lastFrameH = fh;
                    frameCapH = fh;
                    resize();
                    final View f = decor.findFocus();
                    if (f != null) {
                        f.post(new Runnable() {
                            public void run() {
                                try {
                                    // v2.16.3: scroll only when
                                    // the focused field is
                                    // actually clipped by the
                                    // visible frame, and jump
                                    // (immediate) instead of
                                    // animating. The listener
                                    // fires repeatedly during
                                    // the IME slide-up; each
                                    // animated "minimal" scroll
                                    // started from wherever the
                                    // last one had drifted to,
                                    // so they accumulated and
                                    // the form could come to
                                    // rest scrolled past its
                                    // description (Sunday-
                                    // dinner photo, Dec 28).
                                    Rect vf = new Rect();
                                    decor.getWindowVisibleDisplayFrame(
                                            vf);
                                    int[] loc = new int[2];
                                    f.getLocationOnScreen(loc);
                                    boolean clipped =
                                            loc[1] < vf.top
                                            || loc[1] + f.getHeight()
                                                    > vf.bottom;
                                    if (clipped) {
                                        f.requestRectangleOnScreen(
                                                new Rect(0, 0,
                                                        f.getWidth(),
                                                        f.getHeight()),
                                                true);
                                    }
                                } catch (Exception ignored) { }
                            }
                        });
                    }
                }
            };
            decor.getViewTreeObserver()
                    .addOnGlobalLayoutListener(frameListener);
        }

        void detachFrameListener() {
            try {
                if (frameListener != null
                        && dialog.getWindow() != null) {
                    dialog.getWindow().getDecorView()
                            .getViewTreeObserver()
                            .removeOnGlobalLayoutListener(
                                    frameListener);
                }
            } catch (Exception ignored) { }
            frameListener = null;
        }

        /** v2.12.2: re-measure + resize after content changes
         *  post-show (LEAVE BY fills status async; the window was
         *  sized for "Checking..." and the Close button clipped
         *  to a red sliver — Matthew Dec 22 photo). */
        void resize() {
            if (dialog.getWindow() != null) {
                android.util.DisplayMetrics dm =
                        getResources().getDisplayMetrics();
                double frac = widthFraction > 0 ? widthFraction
                        : (narrow() ? 0.94 : 0.78);
                int w = (int) (dm.widthPixels * frac);
                if (!narrow()) w = Math.min(w, dp(760));
                // v2.10.6: size to content, cap at 92% of screen
                // height. tall() used to force 92% always, which
                // stretched the add-shift email field over the
                // button row and left dinner edit mostly empty.
                // Measure the card at final width; only when the
                // content truly exceeds the cap does the body
                // become the weighted scrolling region.
                int maxH = (int) (dm.heightPixels * 0.92);
                // v2.16.2: never taller than the visible frame --
                // with the IME up that is the area above the
                // keyboard, so the button row stays on screen.
                if (frameCapH > 0) maxH = Math.min(maxH, frameCapH);
                card.measure(
                        View.MeasureSpec.makeMeasureSpec(
                                w - dp(40), View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(
                                0, View.MeasureSpec.UNSPECIFIED));
                int desired = card.getMeasuredHeight() + dp(40);
                int h = Math.min(desired, maxH);
                // v2.10.7: card must FILL the window height.
                // Wrap-height card + weighted body inside a
                // capped window overflowed: body kept its full
                // measured height and painted over the button
                // row (add-shift email behind Cancel/SAVE).
                card.setLayoutParams(
                        new FrameLayout.LayoutParams(-1, -1));
                // v2.16.2: a ScrollView body is ALWAYS the
                // flexible region, not only when content exceeds
                // the cap at show() time. Keyboard down there is
                // no slack (the window is sized to content), but
                // when the IME shrinks the frame it is the
                // ScrollView -- never the pinned title or button
                // row -- that gives up the height, and the form
                // scrolls inside what remains.
                boolean scrollBody = body.getChildCount() == 1
                        && body.getChildAt(0) instanceof ScrollView;
                if (scrollBody || desired > maxH) {
                    body.setLayoutParams(
                            new LinearLayout.LayoutParams(-1, 0, 1f));
                    if (scrollBody) {
                        ScrollView bodySv =
                                (ScrollView) body.getChildAt(0);
                        bodySv.setLayoutParams(
                                new LinearLayout.LayoutParams(-1, -1));
                        bodySv.setClipChildren(true);
                        bodySv.setClipToPadding(true);
                        bodySv.setFillViewport(false);
                    }
                }
                dialog.getWindow().setLayout(w, h);
                View decor = dialog.getWindow().getDecorView();
                if (decor instanceof ViewGroup) {
                    ((ViewGroup) decor).setClipChildren(false);
                    ((ViewGroup) decor).setClipToPadding(false);
                }
            }
        }

        void dismiss() { dialog.dismiss(); }
        boolean isShowing() { return dialog.isShowing(); }
    }

    /** One-button info dialog (OK / Close). */
    private void infoDialog(String title, String msg, String okLabel) {
        new FridgeDialog(title).message(msg)
                .button(okLabel, BTN_PRIMARY, null).show();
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
        if (sportsTeams.isEmpty())
            for (int i = 0; i < Sports.TEAMS.length; i++)
                sportsTeams.add(Sports.blank(i));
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
        TextView title = text(e.title, big ? 24 : 20, Retro.CHOC, true);
        col.addView(title);
        col.addView(text(timeRange(e), big ? 17 : 16, Retro.FADED, false));
        if (e.location.length() > 0)
            col.addView(locationLink(e, big ? 17 : 15, Retro.ORANGE_DARK));
        row.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));
        return row;
    }

    /** Tappable location line: opens the LEAVE BY drive-time dialog. */
    private TextView locationLink(final ICal.Event e, float size, int color) {
        return locationLink(e, size, color, 48);
    }
    private TextView locationLink(final ICal.Event e, float size, int color,
                                  int minHeightDp) {
        TextView t = text("📍 " + e.location + "  · drive time ›",
                size, color, true);
        t.setPaintFlags(t.getPaintFlags() | Paint.UNDERLINE_TEXT_FLAG);
        // Real 48dp tap target (was ~text height + 6dp); Duet
        // compact rows pass a smaller floor to fit one screen.
        t.setMinHeight(dp(minHeightDp));
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setPadding(0, dp(6), 0, dp(6));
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
        // v2.10.2: selection moves with the month (clamped by
        // Calendar) so the selected-day rail always shows a day
        // in the displayed month. TODAY resets both.
        if (selectedDayMs > 0) {
            Calendar c = Calendar.getInstance();
            c.setTimeInMillis(selectedDayMs);
            c.add(Calendar.MONTH, delta);
            selectedDayMs = startOfDay(c.getTimeInMillis());
        }
        render();
    }

    // ---------- v2.15.8 fridge stats (Calendar header) ----------

    private String haBaseUrl() {
        String u = prefs.getString("ha_url", "http://10.0.0.158");
        if (u == null) u = "http://10.0.0.158";
        u = u.trim();
        while (u.endsWith("/")) u = u.substring(0, u.length() - 1);
        return u;
    }

    private String haToken() {
        String t = prefs.getString("ha_token", "");
        return t == null ? "" : t.trim();
    }

    private final Runnable fridgeStatsTick = new Runnable() {
        public void run() {
            if (tab != TAB_CAL || fridgeStatsView == null
                    || !fridgeStatsView.isAttachedToWindow()) {
                fridgeStatsTicking = false;
                return;
            }
            refreshFridgeStats();
            handler.postDelayed(this, 60000);
        }
    };

    /** Called by both calendar renderers: fetch now if stale,
     *  then poll every 60s while the Calendar page is shown. */
    private void startFridgeStats() {
        if (System.currentTimeMillis() - lastFridgeStatsFetch > 60000L)
            refreshFridgeStats();
        if (!fridgeStatsTicking) {
            fridgeStatsTicking = true;
            handler.postDelayed(fridgeStatsTick, 60000);
        }
    }

    private void refreshFridgeStats() {
        final String tok = haToken();
        if (tok.length() == 0 || fridgeStatsFetching) return;
        fridgeStatsFetching = true;
        lastFridgeStatsFetch = System.currentTimeMillis();
        final String base = haBaseUrl();
        new Thread(new Runnable() {
            public void run() {
                final String[] ids = {FridgeStats.FRIDGE_TEMP,
                        FridgeStats.FREEZER_TEMP, FridgeStats.FILTER_USAGE,
                        FridgeStats.POWER};
                final String[] vals = new String[ids.length];
                for (int i = 0; i < ids.length; i++) {
                    try {
                        Http.Resp r = Http.get(base + "/api/states/"
                                + ids[i], tok);
                        if (r.code >= 200 && r.code < 300)
                            vals[i] = new JSONObject(r.body)
                                    .optString("state", null);
                    } catch (Exception e) { vals[i] = null; }
                }
                runOnUiThread(new Runnable() {
                    public void run() {
                        fridgeStatsFetching = false;
                        fridgeStatsText = FridgeStats.format(
                                vals[0], vals[1], vals[2], vals[3]);
                        if (fridgeStatsView != null)
                            fridgeStatsView.setText(fridgeStatsText);
                    }
                });
            }
        }).start();
    }

    // ---------- v2.17.0 MEAT COOK (Chef iQ probe via HA) ----------

    private void openMeat() {
        meatShowing = true;
        render();
    }

    private final Runnable chefTick = new Runnable() {
        public void run() {
            if (!meatShowing || probeView == null
                    || !probeView.isAttachedToWindow()) {
                chefTicking = false;
                return;
            }
            refreshChef();
            handler.postDelayed(this, 10000);
        }
    };

    /** Fetch now, then poll every 10s while the MEAT COOK page
     *  is shown (fridge-stats lifecycle pattern: the tick
     *  stops itself once the page's views detach). */
    private void startChefPoll() {
        refreshChef();
        if (!chefTicking) {
            chefTicking = true;
            handler.postDelayed(chefTick, 10000);
        }
    }

    /** Full /api/states pull — the shaft-tip sensors are
     *  discovered from the payload, so single-entity fetches
     *  can't substitute. Parsed by ChefIq off the UI thread. */
    private void refreshChef() {
        final String tok = haToken();
        if (tok.length() == 0 || chefFetching) { applyChef(); return; }
        chefFetching = true;
        final String base = haBaseUrl();
        new Thread(new Runnable() {
            public void run() {
                boolean ok = false;
                ChefIq.Readings r = null;
                try {
                    Http.Resp resp = Http.get(base + "/api/states", tok);
                    if (resp.code >= 200 && resp.code < 300) {
                        r = ChefIq.parse(resp.body);
                        ok = true;
                    }
                } catch (Exception e) { ok = false; }
                final boolean fok = ok;
                final ChefIq.Readings fr = r;
                runOnUiThread(new Runnable() {
                    public void run() {
                        chefFetching = false;
                        chefFetchOk = fok;
                        if (fr != null) chefReadings = fr;
                        applyChef();
                    }
                });
            }
        }).start();
    }

    private void applyChef() {
        ChefIq.Readings r = chefReadings;
        if (probeView != null && r != null) probeView.setReadings(r);
        if (meatFoodView != null)
            meatFoodView.setText(r == null ? "—"
                    : ChefIq.fmtTempF(r.foodF));
        if (meatAmbientView != null)
            meatAmbientView.setText(r == null ? "—"
                    : ChefIq.fmtTemp(r.ambientF));
        if (meatBatteryView != null)
            meatBatteryView.setText(r != null && r.batteryPct != null
                    ? "BATTERY " + r.batteryPct + "%" : "BATTERY —");
        if (meatStatusView != null) {
            String s;
            if (r != null && r.reporting()) s = "";
            else if (!chefFetchOk && r == null)
                s = "Home Assistant not reachable — readings appear "
                        + "when it answers.";
            else
                s = "Probe not reporting — it may be asleep on its "
                        + "charging dock.";
            meatStatusView.setText(s);
            meatStatusView.setVisibility(s.length() == 0
                    ? View.GONE : View.VISIBLE);
        }
        if (meatHintView != null) {
            boolean hint = chefFetchOk && r != null && !r.tipsPresent;
            meatHintView.setVisibility(hint ? View.VISIBLE : View.GONE);
        }
    }

    /** Header-icon live dot: one cheap single-entity fetch
     *  when the dinner page renders (30s throttle), same
     *  shape as the fridge-stats fetch. Dot lights only when
     *  the food sensor parses to a real temperature. */
    private void refreshChefDot() {
        long now = System.currentTimeMillis();
        if (chefDotFetching || now - lastChefDotFetch < 30000L) return;
        final String tok = haToken();
        if (tok.length() == 0) return;
        chefDotFetching = true;
        lastChefDotFetch = now;
        final String base = haBaseUrl();
        new Thread(new Runnable() {
            public void run() {
                Boolean live = null;
                try {
                    Http.Resp resp = Http.get(base + "/api/states/"
                            + ChefIq.FOOD, tok);
                    if (resp.code >= 200 && resp.code < 300)
                        live = Boolean.valueOf(FridgeStats.num(
                                new JSONObject(resp.body)
                                        .optString("state", null))
                                != null);
                } catch (Exception e) { live = null; }
                final Boolean fl = live;
                runOnUiThread(new Runnable() {
                    public void run() {
                        chefDotFetching = false;
                        if (fl != null) {
                            chefDotLive = fl.booleanValue();
                            if (meatIcon != null)
                                meatIcon.setLive(chefDotLive);
                        }
                    }
                });
            }
        }).start();
    }

    // --- MEAT COOK page: live probe diagram + safe temps ---
    private void renderDuetMeat(LinearLayout page) {
        page.addView(duetHeader("MEAT COOK",
                "Chef iQ probe  •  live via Home Assistant"));
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.HORIZONTAL);

        // Left: the live probe.
        LinearLayout left = duetPanel(Retro.SURFACE);
        LinearLayout lHead = new LinearLayout(this);
        lHead.setOrientation(LinearLayout.HORIZONTAL);
        lHead.setGravity(Gravity.CENTER_VERTICAL);
        lHead.addView(eyebrow("LIVE PROBE", Retro.ORANGE_DARK),
                new LinearLayout.LayoutParams(0, -2, 1f));
        meatBatteryView = dtext("BATTERY —", 14, Color.WHITE, true);
        meatBatteryView.setBackground(rounded(Retro.PANEL_DARK, 20));
        meatBatteryView.setPadding(dp(14), dp(6), dp(14), dp(6));
        lHead.addView(meatBatteryView);
        left.addView(lHead);
        meatStatusView = dtext("", 15, Retro.MUTED, false);
        LinearLayout.LayoutParams stLp =
                new LinearLayout.LayoutParams(-1, -2);
        stLp.setMargins(0, dp(8), 0, 0);
        left.addView(meatStatusView, stLp);
        probeView = new ProbeView(this);
        LinearLayout.LayoutParams pvLp =
                new LinearLayout.LayoutParams(-1, 0, 1f);
        pvLp.setMargins(0, dp(4), 0, dp(2));
        left.addView(probeView, pvLp);
        LinearLayout stats = new LinearLayout(this);
        stats.setOrientation(LinearLayout.HORIZONTAL);
        stats.setGravity(Gravity.BOTTOM);
        LinearLayout foodCol = new LinearLayout(this);
        foodCol.setOrientation(LinearLayout.VERTICAL);
        foodCol.addView(eyebrow("FOOD TEMP", Retro.MUTED));
        meatFoodView = dtext("—", 52, Retro.ORANGE_DARK, true);
        foodCol.addView(meatFoodView);
        stats.addView(foodCol, new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout ambCol = new LinearLayout(this);
        ambCol.setOrientation(LinearLayout.VERTICAL);
        ambCol.addView(eyebrow("AMBIENT", Retro.MUTED));
        meatAmbientView = dtext("—", 30, Retro.INK, true);
        ambCol.addView(meatAmbientView);
        stats.addView(ambCol);
        left.addView(stats);
        meatHintView = dtext("Shaft sensors: the Probe tip temperature "
                + "sensors can be enabled in Home Assistant "
                + "(Settings → Devices → Chef iQ) to light up "
                + "the TIP readings along the shaft.",
                13, Retro.MUTED, false);
        LinearLayout.LayoutParams hLp =
                new LinearLayout.LayoutParams(-1, -2);
        hLp.setMargins(0, dp(8), 0, 0);
        meatHintView.setVisibility(View.GONE);
        left.addView(meatHintView, hLp);
        LinearLayout.LayoutParams leftLp =
                new LinearLayout.LayoutParams(0, -1, 1.35f);
        leftLp.setMargins(0, 0, dp(7), 0);
        body.addView(left, leftLp);

        // Right: safe cooking temperatures (static reference).
        // v2.17.1: the column lives in a ScrollView inside the
        // panel — the v2.17.0 fixed-height column overflowed
        // and clipped the footer note at the card's bottom
        // edge. It fits without scrolling at Duet size; the
        // scroll is the guarantee, not the expectation.
        LinearLayout right = duetPanel(Retro.SURFACE);
        ScrollView rScroll = new ScrollView(this);
        rScroll.setVerticalScrollBarEnabled(false);
        LinearLayout rCol = new LinearLayout(this);
        rCol.setOrientation(LinearLayout.VERTICAL);
        rScroll.addView(rCol, new ViewGroup.LayoutParams(-1, -2));
        right.addView(rScroll,
                new LinearLayout.LayoutParams(-1, 0, 1f));
        rCol.addView(eyebrow("SAFE COOKING TEMPERATURES",
                Retro.ORANGE_DARK));
        LinearLayout th = new LinearLayout(this);
        th.setOrientation(LinearLayout.HORIZONTAL);
        th.setPadding(0, dp(12), 0, dp(2));
        TextView thM = dtext("MEAT", 12, Retro.MUTED, true);
        thM.setLetterSpacing(0.1f);
        th.addView(thM, new LinearLayout.LayoutParams(dp(128), -2));
        TextView thT = dtext("TEMP °F", 12, Retro.MUTED, true);
        thT.setLetterSpacing(0.1f);
        th.addView(thT, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView thR = dtext("REST", 12, Retro.MUTED, true);
        thR.setLetterSpacing(0.1f);
        thR.setGravity(Gravity.RIGHT);
        th.addView(thR, new LinearLayout.LayoutParams(dp(62), -2));
        rCol.addView(th);
        meatTempRow(rCol, "Beef", "steaks, roasts, chops",
                new String[][]{
                        {"Rare ", "125", " · Med rare ", "135",
                                " · Medium ", "145"},
                        {"Med well ", "150", " · Well ", "160"}},
                "3–5 min");
        meatTempRow(rCol, "Poultry", "chicken, turkey, duck",
                new String[][]{{"All poultry ", "165"}}, "3–5 min");
        meatTempRow(rCol, "Pork", "chops, roasts, tenderloin",
                new String[][]{{"USDA ", "145", " · Well ", "160"}},
                "3 min");
        meatTempRow(rCol, "Ground meats", "beef, pork, veal",
                new String[][]{{"All ground ", "160"}}, "3 min");
        meatTempRow(rCol, "Lamb", "steaks, chops, roasts",
                new String[][]{{"Rare ", "130", " · Medium ", "140",
                        " · Well ", "160"}}, "3–5 min");
        meatTempRow(rCol, "Fish & seafood", "",
                new String[][]{{"Fish ", "145", " · Shellfish ", "145"}},
                "None");
        TextView note = dtext("USDA minimums: beef & pork 145° with "
                + "a 3-minute rest · ground meats 160° · poultry "
                + "165°. Meat keeps rising about 5° while it rests "
                + "(carryover) — that's expected. Put the probe tip "
                + "in the thickest part, away from bone.",
                13.5f, Retro.MUTED, false);
        LinearLayout.LayoutParams nLp =
                new LinearLayout.LayoutParams(-1, -2);
        nLp.setMargins(0, dp(12), 0, 0);
        rCol.addView(note, nLp);
        LinearLayout.LayoutParams rightLp =
                new LinearLayout.LayoutParams(0, -1, 1f);
        rightLp.setMargins(dp(7), 0, 0, 0);
        body.addView(right, rightLp);

        page.addView(body, new LinearLayout.LayoutParams(-1, 0, 1f));
        applyChef();
        startChefPoll();
    }

    /** One safe-temps row: name + sub | temperature lines |
     *  rest time, over a hairline. v2.17.1 layout fix: the
     *  v2.17.0 row built each line from per-segment TextViews
     *  in a horizontal row — when the segments overflowed,
     *  "Medium" broke mid-word, the Lamb "160" clipped away
     *  and the REST column slid off the card's right edge.
     *  Now each line is ONE TextView (see tempLine), the
     *  name/rest columns are narrower, and the temp text is
     *  a touch smaller, so the TEMP column gets the width. */
    private void meatTempRow(LinearLayout parent, String name,
                             String sub, String[][] lines, String rest) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(9), 0, dp(9));
        LinearLayout nameCol = new LinearLayout(this);
        nameCol.setOrientation(LinearLayout.VERTICAL);
        nameCol.addView(dtext(name, 16, Retro.INK, true));
        if (sub.length() > 0)
            nameCol.addView(dtext(sub, 13, Retro.MUTED, false));
        row.addView(nameCol, new LinearLayout.LayoutParams(dp(128), -2));
        LinearLayout tempCol = new LinearLayout(this);
        tempCol.setOrientation(LinearLayout.VERTICAL);
        for (String[] line : lines)
            tempCol.addView(tempLine(line));
        row.addView(tempCol, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView restV = dtext(rest, 15, Retro.MUTED, false);
        restV.setGravity(Gravity.RIGHT);
        row.addView(restV, new LinearLayout.LayoutParams(dp(62), -2));
        parent.addView(row);
        View hair = new View(this);
        hair.setBackgroundColor(Retro.LINE_GREY);
        parent.addView(hair, new LinearLayout.LayoutParams(
                -1, Math.max(1, dp(1))));
    }

    /** One safe-temps line as a single TextView: segment
     *  pairs (label, number) with the number orange-dark +
     *  bold. Spaces INSIDE a segment are non-breaking and
     *  the only breakable spaces are the ones around the
     *  " · " separators, so a line that has to wrap can only
     *  break between segments — never mid-word, and no
     *  segment can be clipped off the row. */
    private TextView tempLine(String[] line) {
        SpannableStringBuilder sb = new SpannableStringBuilder();
        for (int i = 0; i + 1 < line.length; i += 2) {
            String lab = line[i];
            if (lab.startsWith(" · ")) {
                sb.append(" · ");
                lab = lab.substring(3);
            }
            sb.append(lab.replace(' ', '\u00A0'));
            int s = sb.length();
            sb.append(line[i + 1]);
            sb.setSpan(new ForegroundColorSpan(Retro.ORANGE_DARK),
                    s, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.setSpan(new StyleSpan(Typeface.BOLD),
                    s, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        TextView t = dtext("", 15, Retro.INK, false);
        t.setText(sb);
        return t;
    }

    private Button navButton(String label) {
        Button b = secondaryButton(label);
        b.setMinHeight(dp(52));
        b.setMinimumHeight(dp(52));
        b.setPadding(dp(18), 0, dp(18), 0);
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
        TextView monthTitle = text(monthNames[calMonth].toUpperCase(Locale.US),
                narrow() ? 28 : 38,
                Retro.ON_BG, true);
        monthTitle.setLetterSpacing(0.02f);
        head.addView(monthTitle);
        TextView yearTitle = text("  " + calYear, narrow() ? 28 : 38,
                Retro.ORANGE, true);
        head.addView(yearTitle);
        View spacer = new View(this);
        head.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));
        // v2.15.8: fridge stats, plain text only (no card/bg),
        // beside Prev. Empty until/unless HA answers.
        fridgeStatsView = text(fridgeStatsText, narrow() ? 12 : 15,
                Retro.ON_BG_MUTED, false);
        fridgeStatsView.setGravity(Gravity.RIGHT
                | Gravity.CENTER_VERTICAL);
        fridgeStatsView.setEllipsize(
                android.text.TextUtils.TruncateAt.END);
        if (narrow()) {
            fridgeStatsView.setMaxLines(2);
            LinearLayout.LayoutParams fslp =
                    new LinearLayout.LayoutParams(0, -2, 1f);
            fslp.setMargins(0, 0, dp(8), 0);
            head.addView(fridgeStatsView, fslp);
        } else {
            fridgeStatsView.setSingleLine(true);
            LinearLayout.LayoutParams fslp =
                    new LinearLayout.LayoutParams(-2, -2);
            fslp.setMargins(0, 0, dp(10), 0);
            head.addView(fridgeStatsView, fslp);
        }
        startFridgeStats();
        Button prev = navButton("‹ Prev");
        prev.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { shiftCalMonth(-1); }
        });
        head.addView(prev);
        Button todayBtn = primaryButton("TODAY");
        todayBtn.setMinHeight(dp(52));
        todayBtn.setMinimumHeight(dp(52));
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
        page.addView(new WaveView(this), new LinearLayout.LayoutParams(-1, dp(14)));

        // Main row: month grid (left) + selected-day panel (right)
        LinearLayout main = new LinearLayout(this);
        main.setOrientation(narrow() ? LinearLayout.VERTICAL
                : LinearLayout.HORIZONTAL);
        LinearLayout gridCol = new LinearLayout(this);
        gridCol.setOrientation(LinearLayout.VERTICAL);

        String[] dow = {"SUN","MON","TUE","WED","THU","FRI","SAT"};
        LinearLayout chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < 7; i++) {
            // v2.16.1: uniform ice chips, muted labels — the red
            // weekend chips retired (fought the Ice Cards palette).
            TextView chip = text(dow[i], narrow() ? 13 : 16, Retro.MUTED, true);
            chip.setGravity(Gravity.CENTER);
            chip.setLetterSpacing(0.08f);
            chip.setBackground(rounded(Retro.SURFACE, 9));
            chip.setPadding(0, dp(6), 0, dp(6));
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, -2, 1f);
            clp.setMargins(dp(2), dp(2), dp(2), dp(4));
            chips.addView(chip, clp);
        }
        gridCol.addView(chips);

        int heightDp = (int) (getResources().getDisplayMetrics().heightPixels
                / getResources().getDisplayMetrics().density);
        int cellH = narrow()
                ? Math.max(52, Math.min(72, (heightDp - 240) / 6))
                : Math.max(52, Math.min(92, (heightDp - 290) / 6));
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
                cell.setPadding(dp(narrow() ? 5 : 8), dp(5),
                        dp(narrow() ? 5 : 8), dp(5));
                int fill = inMonth ? Retro.SURFACE : Retro.CREAM;
                if (isToday) {
                    cell.setBackground(pressable(primaryBg(12), 12,
                            Color.argb(70, 255, 255, 255)));
                    cell.setElevation(dp(2));
                } else {
                    // Selected = orange ring (teal clashed with the
                    // orange system and read as a different state).
                    cell.setBackground(pressable(cellBg(fill,
                            isSelected ? Retro.ORANGE_DARK : Retro.LINE_GREY,
                            isSelected ? 3 : 1), 12,
                            Color.argb(36, 249, 115, 22)));
                }
                TextView num = text(String.valueOf(dayNum), 19,
                        isToday ? Color.WHITE
                                : (!inMonth ? Retro.GREY : Retro.INK), true);
                cell.addView(num);
                List<ICal.Event> dayEvents = eventsOnDay(dayMs);
                int shown = Math.min(maxTitles, dayEvents.size());
                for (int i = 0; i < shown; i++) {
                    ICal.Event e = dayEvents.get(i);
                    // Colored dot, ink title: full-color 11sp titles
                    // (orange-on-white 2.8:1) were unreadable at
                    // fridge distance. 12sp, dot carries the color.
                    SpannableString label =
                            new SpannableString("● " + e.title);
                    label.setSpan(new ForegroundColorSpan(
                            isToday ? Color.WHITE : e.color),
                            0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    TextView et = text(label.toString(), 12,
                            isToday ? Color.WHITE
                                    : (inMonth ? Retro.INK : Retro.MUTED),
                            true);
                    et.setText(label);
                    et.setSingleLine(true);
                    et.setEllipsize(android.text.TextUtils.TruncateAt.END);
                    cell.addView(et);
                }
                if (dayEvents.size() > shown) {
                    cell.addView(text("+" + (dayEvents.size() - shown) + " more", 12,
                            isToday ? Color.WHITE : Retro.MUTED, true));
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
        main.addView(gridCol, narrow()
                ? new LinearLayout.LayoutParams(-1, -2)
                : new LinearLayout.LayoutParams(0, -2, 2.6f));

        // Selected-day panel + next-month mini calendar
        LinearLayout side = new LinearLayout(this);
        side.setOrientation(LinearLayout.VERTICAL);
        side.setPadding(narrow() ? 0 : dp(12), narrow() ? dp(8) : 0, 0, 0);
        LinearLayout dayCard = card();
        String dayTitle = new SimpleDateFormat("EEEE, MMMM d", Locale.US)
                .format(new Date(selectedDayMs));
        TextView dayHead = text(dayTitle.toUpperCase(Locale.US), 17,
                Retro.ORANGE_DARK, true);
        dayHead.setLetterSpacing(0.06f);
        dayCard.addView(dayHead);
        List<ICal.Event> sel = eventsOnDay(selectedDayMs);
        if (sel.isEmpty()) {
            TextView none = text("Nothing scheduled.", 19, Retro.MUTED, false);
            none.setPadding(0, dp(8), 0, dp(4));
            dayCard.addView(none);
        } else {
            for (int i = 0; i < sel.size(); i++) {
                if (i > 0) dayCard.addView(divider());
                dayCard.addView(eventRow(sel.get(i), false));
            }
        }
        side.addView(dayCard);
        side.addView(miniMonthCard());
        Button refresh = secondaryButton("↻  Refresh calendar");
        refresh.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { refreshCalendar(true); toast("Refreshing…"); }
        });
        side.addView(refresh);
        main.addView(side, narrow()
                ? new LinearLayout.LayoutParams(-1, -2)
                : new LinearLayout.LayoutParams(0, -2, 1f));
        page.addView(main);
    }

    private View miniMonthCard() {
        int[] ym = MonthGrid.shiftMonth(calYear, calMonth, 1);
        String[] monthNames = {"January","February","March","April","May","June",
                "July","August","September","October","November","December"};
        LinearLayout c = card();
        TextView head = text(monthNames[ym[1]] + " " + ym[0], 17,
                Retro.ORANGE_DARK, true);
        head.setLetterSpacing(0.04f);
        c.addView(head);
        long today = startOfDay(System.currentTimeMillis());
        String[] dow = {"S", "M", "T", "W", "T", "F", "S"};
        LinearLayout chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < 7; i++) {
            TextView chip = text(dow[i], 12, Retro.MUTED, true);
            chip.setGravity(Gravity.CENTER);
            chips.addView(chip, new LinearLayout.LayoutParams(0, -2, 1f));
        }
        c.addView(chips);
        // Real grid (was a monospace text block whose [today] brackets
        // broke column alignment): today = filled orange pill.
        for (int row = 0; row < 6; row++) {
            boolean anyInMonth = false;
            for (int col = 0; col < 7; col++)
                if (MonthGrid.inMonth(MonthGrid.cellDayMs(ym[0], ym[1], row, col),
                        ym[0], ym[1])) anyInMonth = true;
            if (!anyInMonth) continue;
            LinearLayout week = new LinearLayout(this);
            week.setOrientation(LinearLayout.HORIZONTAL);
            for (int col = 0; col < 7; col++) {
                long dayMs = MonthGrid.cellDayMs(ym[0], ym[1], row, col);
                boolean inMonth = MonthGrid.inMonth(dayMs, ym[0], ym[1]);
                Calendar dc = Calendar.getInstance();
                dc.setTimeInMillis(dayMs);
                TextView n = text(inMonth
                        ? String.valueOf(dc.get(Calendar.DAY_OF_MONTH)) : "",
                        14, dayMs == today ? Color.WHITE : Retro.INK,
                        dayMs == today);
                n.setGravity(Gravity.CENTER);
                n.setPadding(0, dp(2), 0, dp(2));
                if (dayMs == today && inMonth)
                    n.setBackground(rounded(Retro.ORANGE_DARK, 12));
                LinearLayout.LayoutParams lp =
                        new LinearLayout.LayoutParams(0, -2, 1f);
                lp.setMargins(dp(2), dp(1), dp(2), dp(1));
                week.addView(n, lp);
            }
            c.addView(week);
        }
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
        head.setOrientation(narrow() ? LinearLayout.VERTICAL
                : LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout headCol = new LinearLayout(this);
        headCol.setOrientation(LinearLayout.VERTICAL);
        headCol.addView(pageTitle("KEEGAN'S WORK — WALMART"));
        headCol.addView(text("This pay week (Sat\u2013Fri): " + week.shifts
                + (week.shifts == 1 ? " shift" : " shifts") + " · "
                + KeeganWork.fmtHours(week.hours) + " hrs · "
                + KeeganWork.fmtHours(week.paidHours)
                + " hrs paid (after 1h lunch/shift)"
                + "   •   Tap a day to add a shift", 16, Retro.MUTED, false));
        head.addView(headCol, narrow()
                ? new LinearLayout.LayoutParams(-1, -2)
                : new LinearLayout.LayoutParams(0, -2, 1f));
        Button addBtn = primaryButton("+ ADD SHIFT");
        addBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                showAddShift(startOfDay(System.currentTimeMillis()));
            }
        });
        LinearLayout.LayoutParams addLp = narrow()
                ? new LinearLayout.LayoutParams(-1, -2)
                : new LinearLayout.LayoutParams(dp(220), -2);
        if (narrow()) addLp.setMargins(0, dp(8), 0, 0);
        head.addView(addBtn, addLp);
        page.addView(head);

        if (shifts.isEmpty()) {
            LinearLayout c = card();
            c.addView(text("No upcoming shifts yet.", 21, Retro.CHOC, true));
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
            hero.setBackground(heroBg(Retro.PANEL_DARK,
                    Color.rgb(0x1D, 0x4A, 0x52)));
            hero.setElevation(dp(4));
            hero.setPadding(dp(20), dp(14), dp(20), dp(14));
            hero.addView(eyebrow(inProgress ? "ON SHIFT NOW" : "NEXT SHIFT",
                    Retro.HARVEST_GOLD));
            hero.addView(text(next.title, 28, Color.WHITE, true));
            String when = new SimpleDateFormat("EEEE MMM d", Locale.US)
                    .format(new Date(next.startMs)) + "  •  " + timeRange(next);
            String dur = KeeganWork.durationLabel(next);
            if (dur.length() > 0) when += "  (" + dur + ")";
            if (next.pending) when += "  •  just added";
            hero.addView(text(when, 19, Retro.CREAM, false));
            if (next.location.length() > 0)
                hero.addView(locationLink(next, 17, Retro.HARVEST_GOLD));
            TextView count = text(inProgress
                    ? "Ends " + new SimpleDateFormat("h:mm a", Locale.US)
                            .format(new Date(next.endMs))
                    : countdown(next.startMs), 20, Retro.HARVEST_GOLD, true);
            count.setBackground(rounded(Color.argb(38, 255, 255, 255), 20));
            count.setPadding(dp(14), dp(6), dp(14), dp(6));
            LinearLayout.LayoutParams countLp =
                    new LinearLayout.LayoutParams(-2, -2);
            countLp.setMargins(0, dp(6), 0, 0);
            hero.addView(count, countLp);
            page.addView(hero);
        }

        // Mini month (tap a day to add) + upcoming list, side by side.
        LinearLayout main = new LinearLayout(this);
        main.setOrientation(narrow() ? LinearLayout.VERTICAL
                : LinearLayout.HORIZONTAL);
        main.addView(keeganMonthGrid(allMatched), narrow()
                ? new LinearLayout.LayoutParams(-1, -2)
                : new LinearLayout.LayoutParams(0, -2, 1.05f));

        LinearLayout upCol = new LinearLayout(this);
        upCol.setOrientation(LinearLayout.VERTICAL);
        upCol.setPadding(narrow() ? 0 : dp(12), narrow() ? dp(10) : 0, 0, 0);
        TextView upHead = text("UPCOMING SHIFTS", 17, Retro.ORANGE_DARK, true);
        upHead.setLetterSpacing(0.06f);
        upCol.addView(upHead);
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
            if (shown > 1) c.addView(divider());
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(6), dp(6), dp(6), dp(6));
            row.setMinimumHeight(dp(60));
            row.setBackground(pressable(rounded(Color.TRANSPARENT, 12), 12,
                    Color.argb(36, 249, 115, 22)));
            row.addView(text(dayFmt.format(new Date(e.startMs)), 18,
                    Retro.ORANGE_DARK, true),
                    new LinearLayout.LayoutParams(dp(narrow() ? 96 : 124), -2));
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.addView(text(e.title, 20, Retro.CHOC, true));
            String tr = timeRange(e);
            String d = KeeganWork.durationLabel(e);
            if (d.length() > 0) tr += "  (" + d + ")";
            if (e.pending) tr += "  •  just added";
            col.addView(text(tr, 16, Retro.FADED, false));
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
        main.addView(upCol, narrow()
                ? new LinearLayout.LayoutParams(-1, -2)
                : new LinearLayout.LayoutParams(0, -2, 1f));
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
            TextView chip = text(dow[i], 13, Retro.MUTED, true);
            chip.setGravity(Gravity.CENTER);
            chip.setLetterSpacing(0.08f);
            chip.setBackground(rounded(Retro.SURFACE, 9));
            chip.setPadding(0, dp(5), 0, dp(5));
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
                cell.setPadding(dp(8), dp(5), dp(8), dp(5));
                int fill = inMonth ? Retro.SURFACE : Retro.CREAM;
                if (isToday) {
                    cell.setBackground(pressable(primaryBg(12), 12,
                            Color.argb(70, 255, 255, 255)));
                    cell.setElevation(dp(2));
                } else {
                    cell.setBackground(pressable(
                            cellBg(fill, Retro.LINE_GREY, 1), 12,
                            Color.argb(36, 249, 115, 22)));
                }
                cell.addView(text(String.valueOf(
                        dc.get(Calendar.DAY_OF_MONTH)), 18,
                        isToday ? Color.WHITE
                                : (!inMonth ? Retro.GREY : Retro.INK), true));
                if (!dayShifts.isEmpty()) {
                    String label = "● " + hourFmt.format(
                            new Date(dayShifts.get(0).startMs));
                    if (dayShifts.size() > 1)
                        label += " +" + (dayShifts.size() - 1);
                    TextView dot = text(label, 13,
                            isToday ? Retro.ORANGE_DARK : Retro.ORANGE_DARK, true);
                    dot.setBackground(rounded(isToday
                            ? Color.WHITE : Retro.ORANGE_SOFT, 9));
                    dot.setPadding(dp(6), dp(2), dp(6), dp(2));
                    dot.setSingleLine(true);
                    dot.setEllipsize(android.text.TextUtils.TruncateAt.END);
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
            box.setPadding(0, dp(4), 0, dp(4));
            boolean firstRow = true;
            for (final ICal.Event e : dayShifts) {
                if (!firstRow) box.addView(divider());
                firstRow = false;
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
                        Retro.RED_DEEP, true));
                row.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) { showShiftOptions(e); }
                });
                box.addView(row);
            }
            String title = new SimpleDateFormat("EEEE, MMMM d", Locale.US)
                    .format(new Date(dayMs));
            new FridgeDialog(title).view(box)
                    .button("Close", BTN_TEXT, null)
                    .button("+ ADD ANOTHER SHIFT", BTN_PRIMARY,
                            new Runnable() {
                                public void run() {
                                    showAddShift(dayMs);
                                }
                            })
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
        TextView t = text(label, 11, Retro.FADED, true);
        t.setLetterSpacing(0.08f);
        t.setGravity(Gravity.CENTER);
        col.addView(t);
        col.addView(p, new LinearLayout.LayoutParams(dp(84), dp(84)));
        return col;
    }

    /** Tap-a-day add-shift dialog: title/location, start+end time
     *  wheels, invite-Kelly toggle, SAVE writes via Apps Script.
     *  v2.10.8 dp budget (Duet logical window 1080x675dp at
     *  Matthew's display setting; dialog cap 92% of 675 = 621dp
     *  window, minus 40 wrap padding, 36 card padding, ~35 title,
     *  11 rule, ~76 button row = ~423dp body -- the old ~512dp
     *  body overflowed by ~89dp, clipping checkbox label + email).
     *  Compact body now ~380dp: labels 15+21, fields 44+44, wheels
     *  ~136, summary 23, invite 44, email 48, padding 4; empty
     *  status GONE. Fits unscrolled with ~43dp slack; ScrollView
     *  remains for phone/IME/error status. */
    private void showAddShift(final long dayMs) {
        try {
            LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setPadding(0, dp(2), 0, dp(2));

            final EditText titleF = new EditText(this);
            titleF.setText(ShiftEntry.DEFAULT_TITLE);
            titleF.setTextSize(17);
            titleF.setSingleLine(true);
            styleFieldCompact(titleF);
            box.addView(eyebrow("TITLE", Retro.FADED));
            box.addView(titleF,
                    new LinearLayout.LayoutParams(-1, -2));
            final EditText locF = new EditText(this);
            locF.setText(prefs.getString("keegan_default_location",
                    ShiftEntry.DEFAULT_LOCATION));
            locF.setTextSize(17);
            locF.setSingleLine(true);
            styleFieldCompact(locF);
            TextView locLab = eyebrow("LOCATION", Retro.FADED);
            locLab.setPadding(0, dp(6), 0, 0);
            box.addView(locLab);
            box.addView(locF,
                    new LinearLayout.LayoutParams(-1, -2));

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
            startCol.setBackground(cellBg(Retro.CREAM, Retro.LINE_GREY, 1));
            startCol.setPadding(dp(10), dp(6), dp(10), dp(6));
            TextView sLab = eyebrow("START", Retro.ORANGE_DARK);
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
            endCol.setBackground(cellBg(Retro.CREAM, Retro.LINE_GREY, 1));
            endCol.setPadding(dp(10), dp(6), dp(10), dp(6));
            TextView eLab = eyebrow("END", Retro.ORANGE_DARK);
            eLab.setGravity(Gravity.CENTER);
            endCol.addView(eLab);
            LinearLayout eRow = new LinearLayout(this);
            eRow.setOrientation(LinearLayout.HORIZONTAL);
            eRow.addView(wheelCol("Hour", eHour));
            eRow.addView(wheelCol("Min", eMin));
            eRow.addView(wheelCol("", eAmPm));
            endCol.addView(eRow);
            wheels.addView(endCol);
            LinearLayout.LayoutParams wheelsLp =
                    new LinearLayout.LayoutParams(-1, -2);
            wheelsLp.setMargins(0, dp(8), 0, dp(4));
            box.addView(wheels, wheelsLp);

            final TextView summary = text("", 19, Retro.CHOC, true);
            summary.setGravity(Gravity.CENTER);
            box.addView(summary);
            final TextView status = text("", 15, Retro.DEEP_RED, false);
            status.setGravity(Gravity.CENTER);
            // Empty status must not eat a line of the height budget.
            status.setVisibility(View.GONE);
            box.addView(status);

            final CheckBox invite = new CheckBox(this);
            invite.setText("Invite Kelly (shows on her phone)");
            styleCheck(invite);
            invite.setChecked(true);
            invite.setTextSize(16);
            invite.setMinHeight(dp(40));
            LinearLayout.LayoutParams invLp =
                    new LinearLayout.LayoutParams(-1, -2);
            invLp.setMargins(0, dp(4), 0, 0);
            box.addView(invite, invLp);
            final EditText inviteF = new EditText(this);
            inviteF.setText(prefs.getString("shift_invite_email", ""));
            inviteF.setHint("Kelly's email");
            inviteF.setTextSize(16);
            inviteF.setSingleLine(true);
            inviteF.setInputType(InputType.TYPE_CLASS_TEXT
                    | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
            styleFieldCompact(inviteF);
            // Email on its own full-width row, explicit wrap height
            // so it can never stretch over the button row again.
            LinearLayout.LayoutParams emailLp =
                    new LinearLayout.LayoutParams(-1, -2);
            emailLp.setMargins(0, dp(2), 0, dp(2));
            box.addView(inviteF, emailLp);

            final Runnable refreshSummary = new Runnable() {
                public void run() {
                    ShiftEntry.Times t = ShiftEntry.buildTimes(dayMs,
                            sHour.getValue(), sMin.getValue() * 15,
                            sAmPm.getValue() == 1,
                            eHour.getValue(), eMin.getValue() * 15,
                            eAmPm.getValue() == 1);
                    summary.setText(ShiftEntry.summary(t));
                    status.setText(t.error);
                    status.setVisibility(t.error.length() > 0
                            ? View.VISIBLE : View.GONE);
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
            sv.setClipChildren(true);
            sv.setClipToPadding(true);
            sv.setFillViewport(false);
            box.setClipChildren(true);
            sv.addView(box, new ScrollView.LayoutParams(-1, -2));
            String title = "Add shift — " + new SimpleDateFormat(
                    "EEEE, MMMM d", Locale.US).format(new Date(dayMs));
            final FridgeDialog dlg = new FridgeDialog(title)
                    .view(sv).tall()
                    .widthFraction(narrow() ? 0.94 : 0.72)
                    .button("Cancel", BTN_TEXT, null)
                    .button("SAVE SHIFT", BTN_PRIMARY, null, false);
            final TextView save = dlg.primaryBtn;
            save.setOnClickListener(new View.OnClickListener() {
                        public void onClick(View v) {
                            ShiftEntry.Times t = ShiftEntry.buildTimes(dayMs,
                                    sHour.getValue(), sMin.getValue() * 15,
                                    sAmPm.getValue() == 1,
                                    eHour.getValue(), eMin.getValue() * 15,
                                    eAmPm.getValue() == 1);
                            if (t.error.length() > 0) {
                                status.setVisibility(View.VISIBLE);
                                status.setText(t.error);
                                return;
                            }
                            String inviteEmail =
                                    inviteF.getText().toString().trim();
                            if (invite.isChecked()
                                    && !ShiftEntry.looksLikeEmail(inviteEmail)) {
                                status.setVisibility(View.VISIBLE);
                                status.setText("Enter Kelly's email to "
                                        + "invite her, or uncheck the invite.");
                                return;
                            }
                            if (!GoogleSheets.connected(MainActivity.this)) {
                                status.setVisibility(View.VISIBLE);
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
                            status.setVisibility(View.GONE);
                            saveShift(dlg, save, status,
                                    titleF.getText().toString(),
                                    locF.getText().toString(), t,
                                    invite.isChecked() ? inviteEmail : "",
                                    invite.isChecked());
                        }
                    });
            dlg.show();
        } catch (Exception e) {
            Logg.log("add shift dialog error: " + e);
            toast("Couldn't open add-shift: " + e.getMessage());
        }
    }

    private void saveShift(final FridgeDialog dlg, final TextView save,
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
                    status.setVisibility(View.VISIBLE);
                    if (ShiftEntry.isUnknownAction(e.getMessage())) {
                        status.setText("Apps Script needs the new Code.gs "
                                + "— see the popup.");
                        infoDialog("One-time Apps Script update",
                                ShiftEntry.REDEPLOY_HELP, "OK");
                    } else {
                        status.setText("Couldn't add shift: "
                                + e.getMessage());
                    }
                } });
            }
        } });
    }

    /** Add Event (v2.15.7 fix 8, Matthew Dec 24): the "+"
     *  button in the Calendar TODAY box. Same form language and
     *  the SAME Apps Script save path as Add Shift (addShift
     *  action -> Google Calendar, Kelly invited the same way);
     *  the notes field rides the event description. One screen
     *  on the Duet: compact fields, wheels for times, ‹ ›
     *  steppers for the date. */
    private void showAddEvent(final long dayMs) {
        try {
            LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setPadding(0, dp(2), 0, dp(2));

            final EditText titleF = new EditText(this);
            titleF.setHint("Event title");
            titleF.setTextSize(17);
            titleF.setSingleLine(true);
            styleFieldCompact(titleF);
            box.addView(eyebrow("TITLE", Retro.FADED));
            box.addView(titleF,
                    new LinearLayout.LayoutParams(-1, -2));

            // Date stepper row (the form opens on the focused
            // calendar day; steppers move it a day at a time).
            final long[] evDay = {startOfDay(dayMs)};
            TextView dateLab = eyebrow("DATE", Retro.FADED);
            dateLab.setPadding(0, dp(6), 0, 0);
            box.addView(dateLab);
            LinearLayout dateRow = new LinearLayout(this);
            dateRow.setOrientation(LinearLayout.HORIZONTAL);
            dateRow.setGravity(Gravity.CENTER_VERTICAL);
            dateRow.setBackground(cellBg(Retro.CREAM, Retro.LINE_GREY, 1));
            dateRow.setPadding(dp(8), dp(4), dp(8), dp(4));
            final TextView dateVal = text("", 18, Retro.CHOC, true);
            dateVal.setGravity(Gravity.CENTER);
            TextView prevD = text("‹", 30, Retro.ORANGE_DARK, true);
            prevD.setGravity(Gravity.CENTER);
            prevD.setClickable(true);
            prevD.setPadding(dp(14), dp(2), dp(14), dp(2));
            TextView nextD = text("›", 30, Retro.ORANGE_DARK, true);
            nextD.setGravity(Gravity.CENTER);
            nextD.setClickable(true);
            nextD.setPadding(dp(14), dp(2), dp(14), dp(2));
            dateRow.addView(prevD);
            dateRow.addView(dateVal,
                    new LinearLayout.LayoutParams(0, -2, 1f));
            dateRow.addView(nextD);
            box.addView(dateRow);

            final EditText locF = new EditText(this);
            locF.setHint("Location (optional)");
            locF.setTextSize(17);
            locF.setSingleLine(true);
            styleFieldCompact(locF);
            TextView locLab = eyebrow("LOCATION", Retro.FADED);
            locLab.setPadding(0, dp(6), 0, 0);
            box.addView(locLab);
            box.addView(locF,
                    new LinearLayout.LayoutParams(-1, -2));

            final EditText notesF = new EditText(this);
            notesF.setHint("Notes (optional)");
            notesF.setTextSize(17);
            notesF.setSingleLine(true);
            styleFieldCompact(notesF);
            TextView notesLab = eyebrow("NOTES", Retro.FADED);
            notesLab.setPadding(0, dp(6), 0, 0);
            box.addView(notesLab);
            box.addView(notesF,
                    new LinearLayout.LayoutParams(-1, -2));

            String[] mins = {"00", "15", "30", "45"};
            String[] ampm = {"AM", "PM"};
            final NumberPicker sHour = wheel(1, 12, 6, null);
            final NumberPicker sMin = wheel(0, 3, 0, mins);
            final NumberPicker sAmPm = wheel(0, 1, 1, ampm);
            final NumberPicker eHour = wheel(1, 12, 7, null);
            final NumberPicker eMin = wheel(0, 3, 0, mins);
            final NumberPicker eAmPm = wheel(0, 1, 1, ampm);

            LinearLayout wheels = new LinearLayout(this);
            wheels.setOrientation(LinearLayout.HORIZONTAL);
            wheels.setGravity(Gravity.CENTER);
            LinearLayout startCol = new LinearLayout(this);
            startCol.setOrientation(LinearLayout.VERTICAL);
            startCol.setBackground(cellBg(Retro.CREAM, Retro.LINE_GREY, 1));
            startCol.setPadding(dp(10), dp(6), dp(10), dp(6));
            TextView sLab = eyebrow("START", Retro.ORANGE_DARK);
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
            endCol.setBackground(cellBg(Retro.CREAM, Retro.LINE_GREY, 1));
            endCol.setPadding(dp(10), dp(6), dp(10), dp(6));
            TextView eLab = eyebrow("END", Retro.ORANGE_DARK);
            eLab.setGravity(Gravity.CENTER);
            endCol.addView(eLab);
            LinearLayout eRow = new LinearLayout(this);
            eRow.setOrientation(LinearLayout.HORIZONTAL);
            eRow.addView(wheelCol("Hour", eHour));
            eRow.addView(wheelCol("Min", eMin));
            eRow.addView(wheelCol("", eAmPm));
            endCol.addView(eRow);
            wheels.addView(endCol);
            LinearLayout.LayoutParams wheelsLp =
                    new LinearLayout.LayoutParams(-1, -2);
            wheelsLp.setMargins(0, dp(8), 0, dp(4));
            box.addView(wheels, wheelsLp);

            final TextView summary = text("", 19, Retro.CHOC, true);
            summary.setGravity(Gravity.CENTER);
            box.addView(summary);
            final TextView status = text("", 15, Retro.DEEP_RED, false);
            status.setGravity(Gravity.CENTER);
            status.setVisibility(View.GONE);
            box.addView(status);

            final CheckBox invite = new CheckBox(this);
            invite.setText("Invite Kelly (shows on her phone)");
            styleCheck(invite);
            invite.setChecked(true);
            invite.setTextSize(16);
            invite.setMinHeight(dp(40));
            LinearLayout.LayoutParams invLp =
                    new LinearLayout.LayoutParams(-1, -2);
            invLp.setMargins(0, dp(4), 0, 0);
            box.addView(invite, invLp);
            final EditText inviteF = new EditText(this);
            inviteF.setText(prefs.getString("shift_invite_email", ""));
            inviteF.setHint("Kelly's email");
            inviteF.setTextSize(16);
            inviteF.setSingleLine(true);
            inviteF.setInputType(InputType.TYPE_CLASS_TEXT
                    | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
            styleFieldCompact(inviteF);
            LinearLayout.LayoutParams emailLp =
                    new LinearLayout.LayoutParams(-1, -2);
            emailLp.setMargins(0, dp(2), 0, dp(2));
            box.addView(inviteF, emailLp);

            final Runnable refreshSummary = new Runnable() {
                public void run() {
                    dateVal.setText(new SimpleDateFormat(
                            "EEEE, MMMM d, yyyy", Locale.US)
                            .format(new Date(evDay[0])));
                    ShiftEntry.Times t = ShiftEntry.buildTimes(evDay[0],
                            sHour.getValue(), sMin.getValue() * 15,
                            sAmPm.getValue() == 1,
                            eHour.getValue(), eMin.getValue() * 15,
                            eAmPm.getValue() == 1);
                    summary.setText(ShiftEntry.summary(t));
                    status.setText(t.error);
                    status.setVisibility(t.error.length() > 0
                            ? View.VISIBLE : View.GONE);
                }
            };
            prevD.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    evDay[0] -= 86400000L; refreshSummary.run();
                } });
            nextD.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    evDay[0] += 86400000L; refreshSummary.run();
                } });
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
            sv.setClipChildren(true);
            sv.setClipToPadding(true);
            sv.setFillViewport(false);
            box.setClipChildren(true);
            sv.addView(box, new ScrollView.LayoutParams(-1, -2));
            final FridgeDialog dlg = new FridgeDialog("Add event")
                    .view(sv).tall()
                    .widthFraction(narrow() ? 0.94 : 0.72)
                    .button("Cancel", BTN_TEXT, null)
                    .button("SAVE EVENT", BTN_PRIMARY, null, false);
            final TextView save = dlg.primaryBtn;
            // Not connected: say so IN the form and disable
            // save, instead of failing silently (fix 8 spec).
            final boolean connected = GoogleSheets.connected(this);
            if (!connected) {
                save.setEnabled(false);
                status.setVisibility(View.VISIBLE);
                status.setText("Google Sheet isn't connected — "
                        + "⚙ Settings → SHARED GOOGLE SHEET → CONNECT. "
                        + "Events save to the family calendar through "
                        + "that connection.");
            }
            save.setOnClickListener(new View.OnClickListener() {
                        public void onClick(View v) {
                            String title =
                                    titleF.getText().toString().trim();
                            if (title.length() == 0) {
                                status.setVisibility(View.VISIBLE);
                                status.setText("Give the event a title.");
                                return;
                            }
                            ShiftEntry.Times t = ShiftEntry.buildTimes(
                                    evDay[0],
                                    sHour.getValue(), sMin.getValue() * 15,
                                    sAmPm.getValue() == 1,
                                    eHour.getValue(), eMin.getValue() * 15,
                                    eAmPm.getValue() == 1);
                            if (t.error.length() > 0) {
                                status.setVisibility(View.VISIBLE);
                                status.setText(t.error);
                                return;
                            }
                            String inviteEmail =
                                    inviteF.getText().toString().trim();
                            if (invite.isChecked()
                                    && !ShiftEntry.looksLikeEmail(inviteEmail)) {
                                status.setVisibility(View.VISIBLE);
                                status.setText("Enter Kelly's email to "
                                        + "invite her, or uncheck the invite.");
                                return;
                            }
                            if (!GoogleSheets.connected(MainActivity.this)) {
                                status.setVisibility(View.VISIBLE);
                                status.setText("Google Sheet isn't "
                                        + "connected — ⚙ Settings → SHARED "
                                        + "GOOGLE SHEET → CONNECT first.");
                                return;
                            }
                            prefs.edit().putString("shift_invite_email",
                                    inviteEmail).apply();
                            save.setEnabled(false);
                            save.setText("SAVING…");
                            status.setText("");
                            status.setVisibility(View.GONE);
                            saveEvent(dlg, save, status, title,
                                    locF.getText().toString(),
                                    notesF.getText().toString(), t,
                                    invite.isChecked() ? inviteEmail : "",
                                    invite.isChecked());
                        }
                    });
            dlg.show();
        } catch (Exception e) {
            Logg.log("add event dialog error: " + e);
            toast("Couldn't open add-event: " + e.getMessage());
        }
    }

    private void saveEvent(final FridgeDialog dlg, final TextView save,
                           final TextView status, final String title,
                           final String location, final String notes,
                           final ShiftEntry.Times t,
                           final String inviteEmail,
                           final boolean sendInvites) {
        final String calendar =
                prefs.getString("keegan_calendar_target", "").trim();
        bg(new Runnable() { public void run() {
            try {
                String body = GoogleSheets.addShift(MainActivity.this,
                        title, t.startMs, t.endMs, location, calendar,
                        inviteEmail, sendInvites,
                        notes.trim().length() == 0
                                ? ShiftEntry.DESCRIPTION
                                : notes.trim() + "\n"
                                        + ShiftEntry.DESCRIPTION);
                final String calName = ShiftEntry.parseCalendarName(body);
                ui(new Runnable() { public void run() {
                    dlg.dismiss();
                    toast("Event added to Google Calendar"
                            + (calName.length() > 0
                                    ? " (" + calName + ")" : "")
                            + (sendInvites ? " — Kelly invited" : "")
                            + ". The calendar feed may take a while "
                            + "to catch up.");
                    Logg.log("event added via add-event");
                    refreshCalendar(true);
                    render();
                } });
            } catch (final Exception e) {
                Logg.log("add event failed: " + e.getMessage());
                ui(new Runnable() { public void run() {
                    save.setEnabled(true);
                    save.setText("SAVE EVENT");
                    status.setVisibility(View.VISIBLE);
                    if (ShiftEntry.isUnknownAction(e.getMessage())) {
                        status.setText("Apps Script needs the new "
                                + "Code.gs — see the popup.");
                        infoDialog("One-time Apps Script update",
                                ShiftEntry.REDEPLOY_HELP, "OK");
                    } else {
                        status.setText("Couldn't add event: "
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
            // Close = primary; DELETE SHIFT = red text (was the
            // same orange as every safe action).
            new FridgeDialog(e.title).message(msg)
                    .button("DELETE SHIFT", BTN_TEXT_RED,
                            new Runnable() {
                                public void run() {
                                    confirmDeleteShift(e);
                                }
                            })
                    .button("Close", BTN_PRIMARY, null)
                    .show();
        } catch (Exception ex) {
            Logg.log("shift options error: " + ex);
            toast("Couldn't open that shift: " + ex.getMessage());
        }
    }

    private void confirmDeleteShift(final ICal.Event e) {
        new FridgeDialog("Delete this shift?")
                .message(e.title + "\n"
                        + new SimpleDateFormat("EEEE, MMMM d, h:mm a",
                                Locale.US).format(new Date(e.startMs))
                        + "\n\nRemoves it from Google Calendar (and from "
                        + "Kelly's calendar if she was invited; Google "
                        + "may not send a cancellation email).")
                .button("Keep it", BTN_TEXT, null)
                .button("DELETE", BTN_DESTRUCTIVE, new Runnable() {
                    public void run() { deleteShift(e); }
                })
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
                        infoDialog("One-time Apps Script update",
                                ShiftEntry.REDEPLOY_HELP, "OK");
                    } else if (e.pending) {
                        new FridgeDialog(
                                "Couldn't delete on Google Calendar")
                                .message(ex.getMessage()
                                        + "\n\nRemove it from this tablet "
                                        + "only? (It would stay on Google "
                                        + "Calendar if it's really there.)")
                                .button("Keep it", BTN_TEXT, null)
                                .button("Remove from tablet",
                                        BTN_DESTRUCTIVE, new Runnable() {
                                            public void run() {
                                                afterShiftDeleted(e);
                                            }
                                        })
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
                infoDialog("Recipe Box",
                        "Recipe Box isn't installed on this device.\n\n"
                                + "Install Recipe-Box.apk on the Duet, then "
                                + (id.length() > 0
                                        ? "tapping a 📖 dinner opens its recipe "
                                                + "right from the dinner menu."
                                        : "this button opens it right from the "
                                                + "dinner menu."),
                        "OK");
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
            c.addView(text("No upcoming futsal/soccer events found.", 21, Retro.CHOC, true));
            c.addView(text("Keywords (⚙ Settings): "
                    + prefs.getString("futsal_keywords", "futsal, dragons, lochy, soccer"),
                    16, Retro.FADED, false));
            page.addView(c);
            return;
        }
        ICal.Event next = fut.get(0);
        LinearLayout hero = card();
        hero.setBackground(heroBg(Retro.TEAL_DEEP, Retro.TEAL));
        hero.setElevation(dp(4));
        hero.setPadding(dp(20), dp(14), dp(20), dp(14));
        hero.addView(eyebrow("NEXT UP", Retro.HARVEST_GOLD));
        TextView t = text(next.title, 28, Color.WHITE, true);
        hero.addView(t);
        String when = new SimpleDateFormat("EEEE MMM d, h:mm a", Locale.US)
                .format(new Date(next.startMs));
        hero.addView(text(when, 19, Retro.CREAM, false));
        if (next.location.length() > 0)
            hero.addView(locationLink(next, 17, Retro.HARVEST_GOLD));
        TextView count = text(countdown(next.startMs), 20,
                Retro.HARVEST_GOLD, true);
        count.setBackground(rounded(Color.argb(38, 255, 255, 255), 20));
        count.setPadding(dp(14), dp(6), dp(14), dp(6));
        LinearLayout.LayoutParams countLp =
                new LinearLayout.LayoutParams(-2, -2);
        countLp.setMargins(0, dp(6), 0, 0);
        hero.addView(count, countLp);
        page.addView(hero);

        TextView upHead = text("UPCOMING", 17, Retro.ORANGE_DARK, true);
        upHead.setLetterSpacing(0.06f);
        upHead.setPadding(0, dp(6), 0, 0);
        page.addView(upHead);
        SimpleDateFormat dayFmt = new SimpleDateFormat("EEE MMM d", Locale.US);
        LinearLayout c = card();
        boolean firstFut = true;
        for (ICal.Event e : fut) {
            if (!firstFut) c.addView(divider());
            firstFut = false;
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(6), dp(6), dp(6), dp(6));
            row.setMinimumHeight(dp(60));
            TextView d = text(dayFmt.format(new Date(e.startMs)), 18, Retro.AVOCADO_DEEP, true);
            row.addView(d, new LinearLayout.LayoutParams(
                    dp(narrow() ? 92 : 120), -2));
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.addView(text(e.title, 20, Retro.CHOC, true));
            col.addView(text(timeRange(e), 16, Retro.FADED, false));
            if (e.location.length() > 0)
                col.addView(locationLink(e, 16, Retro.ORANGE_DARK));
            row.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));
            c.addView(row);
        }
        page.addView(c);
        LinearLayout kit = card();
        kit.setBackground(cellBg(Retro.ORANGE_SOFT, Retro.ORANGE, 1));
        kit.addView(text("Kit reminder — flat shoes · shin guards · "
                + "named water bottle.", 17, Retro.CHOC, true));
        page.addView(kit);
    }

    private String countdown(long startMs) {
        long diff = startMs - System.currentTimeMillis();
        // v2.12.2: short form — the long pill pushed LEAVE BY
        // off the Duet rail edge (Matthew Dec 22 photo).
        if (diff <= 0) return "Happening now";
        long mins = diff / 60000L;
        long days = mins / 1440, hrs = (mins % 1440) / 60, m = mins % 60;
        if (days > 0) return "in " + days + "d " + hrs + "h";
        if (hrs > 0) return "in " + hrs + "h " + m + "m";
        return "in " + m + " min";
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
            box.setPadding(0, dp(4), 0, dp(4));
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
                    15, Retro.FADED, false));

            final String home = prefs.getString("home_address", "").trim();
            ScrollView boxSv = new ScrollView(this);
            boxSv.setVerticalScrollBarEnabled(false);
            boxSv.addView(box, new ScrollView.LayoutParams(-1, -2));
            FridgeDialog b = new FridgeDialog("🚗 LEAVE BY").view(boxSv);
            if (home.length() == 0) {
                status.setText("Set your home address first: ⚙ Settings → "
                        + "DRIVE TIME / LEAVE BY → Home address → SAVE. "
                        + "Then tap the location again.");
                b.button("Open Settings", BTN_TEXT, new Runnable() {
                            public void run() { showTab(TAB_SET); }
                        })
                        .button("Close", BTN_PRIMARY, null)
                        .show();
                return;
            }
            status.setText("Checking drive time from home…");
            final FridgeDialog dlg = b
                    .button("Close", BTN_PRIMARY, null);
            dlg.show();
            bg(new Runnable() { public void run() {
                try {
                    final DriveResult r = lookupDrive(home, e.location);
                    ui(new Runnable() { public void run() {
                        if (!dlg.isShowing()) return;
                        fillLeaveBy(e, r, status, leave);
                        dlg.resize();
                    } });
                } catch (final Exception ex) {
                    Logg.log("drive lookup failed: " + ex.getMessage());
                    ui(new Runnable() { public void run() {
                        if (!dlg.isShowing()) return;
                        status.setText(ex.getMessage());
                        leave.setText("");
                        dlg.resize();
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
        page.addView(pageTitle("WEEKLY DINNER MENU"));
        page.addView(text(GoogleSheets.connected(this)
                ? "Synced with the shared Google Sheet (Dinner tab). EDIT adds/removes dishes (a day can hold several); NOTES holds cooking instructions. Tap a 📖 dish to open its recipe."
                : "Stored on this tablet only. Connect the shared Google Sheet in ⚙ to sync. EDIT adds/removes dishes (a day can hold several); NOTES holds cooking instructions. Tap a 📖 dish to open its recipe.",
                15, Retro.ON_BG_MUTED, false));
        boolean showDemo = dinnerNeverSaved()
                && !GoogleSheets.connected(this);
        int todayIdx = (Calendar.getInstance().get(Calendar.DAY_OF_WEEK) + 5) % 7; // Mon=0
        final int dinnerCols = Responsive.dinnerColumns(widthDp());
        java.util.List<LinearLayout> dinnerRows =
                new java.util.ArrayList<LinearLayout>();
        for (int i = 0; i < 7; i++) {
            final int idx = i;
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            // Today: soft-orange tint + orange ring. Other days:
            // white card with border (was borderless, unlike every
            // other card in the app).
            GradientDrawable cellFill = rounded(i == todayIdx
                    ? Retro.ORANGE_SOFT : Retro.SURFACE, 16);
            cellFill.setStroke(dp(i == todayIdx ? 2 : 1),
                    i == todayIdx ? Retro.ORANGE : Retro.LINE_GREY);
            cell.setBackground(pressable(cellFill, 16,
                    Color.argb(36, 249, 115, 22)));
            cell.setElevation(dp(2));
            cell.setPadding(dp(14), dp(12), dp(14), dp(12));
            cell.setMinimumHeight(dp(narrow() ? 150 : 180));
            LinearLayout dayRow = new LinearLayout(this);
            dayRow.setOrientation(LinearLayout.HORIZONTAL);
            dayRow.setGravity(Gravity.CENTER_VERTICAL);
            TextView dayLab = text(DAYS_FULL[i].toUpperCase(Locale.US), 16,
                    i == todayIdx ? Retro.ORANGE_DARK : Retro.CHOC, true);
            dayLab.setLetterSpacing(0.06f);
            dayRow.addView(dayLab);
            if (i == todayIdx) {
                TextView chip = text("TODAY", 12, Color.WHITE, true);
                chip.setLetterSpacing(0.08f);
                chip.setBackground(rounded(Retro.ORANGE_DARK, 12));
                chip.setPadding(dp(10), dp(3), dp(10), dp(3));
                LinearLayout.LayoutParams chipLp =
                        new LinearLayout.LayoutParams(-2, -2);
                chipLp.setMargins(dp(8), 0, 0, 0);
                dayRow.addView(chip, chipLp);
            }
            cell.addView(dayRow);
            boolean demo = showDemo && i == 4; // Friday demo example
            List<DinnerLink.Item> items = demo
                    ? DinnerLink.demoEntries() : dinnerEntriesLocal(i);
            if (demo) {
                TextView demoLab = text("DEMO EXAMPLE — tap EDIT to plan yours",
                        12, Retro.ORANGE_DARK, true);
                demoLab.setLetterSpacing(0.04f);
                demoLab.setPadding(0, dp(4), 0, 0);
                cell.addView(demoLab);
            }
            if (items.isEmpty()) {
                TextView empty = text("Nothing planned yet", 18,
                        Retro.MUTED, false);
                empty.setTypeface(android.graphics.Typeface.create(
                        Retro.BODY, android.graphics.Typeface.ITALIC));
                empty.setPadding(0, dp(8), 0, 0);
                cell.addView(empty);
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
                        link.setMinHeight(dp(44));
                        link.setGravity(Gravity.CENTER_VERTICAL);
                        link.setPadding(0, dp(4), 0, dp(4));
                        link.setOnClickListener(new View.OnClickListener() {
                            public void onClick(View v) {
                                launchRecipeBox(recipeId);
                            }
                        });
                        cell.addView(link);
                    } else {
                        TextView plain = text(DinnerLink.displayText(item),
                                20, Retro.CHOC, true);
                        plain.setPadding(0, dp(5), 0, dp(5));
                        cell.addView(plain);
                    }
                }
            }
            final String notes = demo ? "" : dinnerNotesLocal(i);
            if (notes.length() > 0) {
                // Notes sit in a cream inset so they read as a
                // separate layer from the dishes, with a real tap
                // target.
                TextView note = text(DinnerLink.notesDisplayText(notes),
                        15, Retro.INK, false);
                note.setTypeface(Typeface.create(
                        Retro.BODY, Typeface.ITALIC));
                note.setBackground(pressable(
                        cellBg(Retro.CREAM, Retro.LINE_GREY, 1), 12,
                        Color.argb(36, 249, 115, 22)));
                note.setMinHeight(dp(48));
                note.setGravity(Gravity.CENTER_VERTICAL);
                LinearLayout.LayoutParams noteLp =
                        new LinearLayout.LayoutParams(-1, -2);
                noteLp.setMargins(0, dp(8), 0, 0);
                note.setLayoutParams(noteLp);
                note.setPadding(dp(10), dp(8), dp(10), dp(8));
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
            int rowIdx = i / dinnerCols;
            while (dinnerRows.size() <= rowIdx) {
                LinearLayout r = new LinearLayout(this);
                r.setOrientation(LinearLayout.HORIZONTAL);
                dinnerRows.add(r);
            }
            dinnerRows.get(rowIdx).addView(cell, lp);
        }
        // Pad the last row so cells match the rows above.
        LinearLayout lastRow = dinnerRows.get(dinnerRows.size() - 1);
        int inLast = 7 - (dinnerRows.size() - 1) * dinnerCols;
        for (int k = inLast; k < dinnerCols; k++) {
            View spacer = new View(this);
            lastRow.addView(spacer,
                    new LinearLayout.LayoutParams(0, 1, 1f));
        }
        for (LinearLayout r : dinnerRows) page.addView(r);
        LinearLayout actionRow = new LinearLayout(this);
        actionRow.setOrientation(compact() ? LinearLayout.VERTICAL
                : LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams arlp =
                new LinearLayout.LayoutParams(-1, -2);
        arlp.setMargins(0, dp(10), 0, 0);
        actionRow.setLayoutParams(arlp);
        Button recipes = primaryButton("📖  OPEN RECIPE BOX");
        recipes.setTextSize(20);
        recipes.setMinHeight(dp(64));
        recipes.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { launchRecipeBox(); }
        });
        LinearLayout.LayoutParams rlp =
                new LinearLayout.LayoutParams(0, -2, 2f);
        rlp.setMargins(dp(4), 0, dp(4), dp(4));
        actionRow.addView(recipes, rlp);
        Button clearWeek = destructiveButton("CLEAR WEEK");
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
                14, Retro.ON_BG_MUTED, false));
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
            form.setPadding(0, dp(4), 0, dp(4));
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
            styleField(input);
            TextView add = dialogButton("+ ADD", BTN_PRIMARY);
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

            TextView clear = dialogButton("CLEAR DAY", BTN_DESTRUCTIVE_OUTLINE);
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
                            if (i > 0) entriesBox.addView(divider());
                            row.setPadding(0, dp(4), 0, dp(4));
                            row.setMinimumHeight(dp(56));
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
                            TextView del = dialogButton("✕ DELETE", BTN_DESTRUCTIVE_OUTLINE);
                            del.setTextSize(14);
                            del.setMinHeight(dp(48));
                            del.setMinimumHeight(dp(48));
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
                            LinearLayout.LayoutParams delLp =
                                    new LinearLayout.LayoutParams(dp(136), -2);
                            delLp.setMargins(dp(10), 0, 0, 0);
                            row.addView(del, delLp);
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
            new FridgeDialog(DAYS_FULL[idx] + " dinner")
                    .view(scroll).tall()
                    .button("Cancel", BTN_TEXT, null)
                    .button("Save", BTN_PRIMARY, new Runnable() {
                        public void run() {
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
            form.setPadding(0, dp(4), 0, dp(4));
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
            styleField(input);
            input.setText(dinnerNotesLocal(idx));
            input.setSelection(input.getText().length());
            LinearLayout.LayoutParams ilp =
                    new LinearLayout.LayoutParams(-1, -2);
            ilp.setMargins(0, dp(8), 0, dp(4));
            form.addView(input, ilp);
            ScrollView scroll = new ScrollView(this);
            scroll.addView(form, new ScrollView.LayoutParams(-1, -2));
            new FridgeDialog(DAYS_FULL[idx] + " notes")
                    .view(scroll)
                    .button("Clear note", BTN_TEXT_RED, new Runnable() {
                        public void run() {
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
                    .button("Cancel", BTN_TEXT, null)
                    .button("Save", BTN_PRIMARY, new Runnable() {
                        public void run() {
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
            new FridgeDialog("Clear the whole week?")
                    .message("This clears every day's dishes and "
                            + "notes (Mon–Sun)"
                            + (GoogleSheets.connected(this)
                                    ? ", here and in the shared Sheet"
                                    : " on this tablet")
                            + ". There's no undo.\n\n"
                            + "The menu never clears itself on Monday — "
                            + "this button is the fresh start.")
                    .button("Cancel", BTN_TEXT, null)
                    .button("Clear week", BTN_DESTRUCTIVE,
                            new Runnable() {
                        public void run() {
                            try {
                                clearDinnerWeek();
                            } catch (Exception e) {
                                Logg.log("clear week error: " + e);
                                toast("Couldn't clear the week: "
                                        + e.getMessage());
                            }
                        }
                    })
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
                        public void run() { if (tab == TAB_DINNER || (duet() && tab == TAB_SHOP)) render(); }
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
                        if (tab == TAB_SHOP || (duet() && tab == TAB_DINNER)) render();
                    } });
                } catch (Exception e) {
                    Logg.log("shopping pull failed: " + e.getMessage());
                    ui(new Runnable() { public void run() {
                        shopStale = true;
                        if (!shopLoaded) { shopItems = localShop(); shopLoaded = true; }
                        toast("Shopping sync failed — showing cached list");
                        if (tab == TAB_SHOP || (duet() && tab == TAB_DINNER)) render();
                    } });
                }
            }
        });
    }

    private void renderShopping(LinearLayout page) {
        boolean connected = GoogleSheets.connected(this);
        page.addView(pageTitle("SHOPPING LIST"));
        if (!connected) {
            LinearLayout banner = card();
            banner.setBackground(cellBg(Retro.ORANGE_SOFT, Retro.ORANGE, 1));
            banner.addView(text("⚠ Local-only list — not synced. Connect the shared "
                    + "Google Sheet in ⚙ Settings so you and Kelly edit the same list.",
                    16, Retro.CHOC, false));
            page.addView(banner);
        }
        if (connected && shopStale) {
            LinearLayout stale = card();
            stale.setBackground(cellBg(Retro.ORANGE_SOFT, Retro.ORANGE, 1));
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
        styleField(input);
        addRow.addView(input, new LinearLayout.LayoutParams(0, -2, 1f));
        Button add = primaryButton("ADD");
        add.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                String val = input.getText().toString().trim();
                if (val.length() == 0) return;
                input.setText("");
                addShopItem(val);
            }
        });
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(dp(132), -2);
        alp.setMargins(dp(8), 0, 0, 0);
        addRow.addView(add, alp);
        page.addView(addRow);

        LinearLayout listCard = card();
        if (!shopLoaded && connected)
            listCard.addView(text("Loading…", 19, Retro.FADED, false));
        else if (shopItems.isEmpty())
            listCard.addView(text("List is empty — add the first item above.",
                    19, Retro.MUTED, false));
        boolean firstItem = true;
        for (final GoogleSheets.Item it : shopItems) {
            if (!firstItem) listCard.addView(divider());
            firstItem = false;
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(8), dp(8), dp(8), dp(8));
            row.setMinimumHeight(dp(60));
            row.setBackground(pressable(rounded(Color.TRANSPARENT, 12), 12,
                    Color.argb(36, 249, 115, 22)));
            TextView box = text(it.done ? "☑" : "☐", 30,
                    it.done ? Retro.TEAL_DEEP : Retro.MUTED, false);
            box.setGravity(Gravity.CENTER);
            row.addView(box, new LinearLayout.LayoutParams(dp(52), -2));
            // Added-by as a quiet suffix, not same-size shouting.
            String suffix = it.addedBy.length() > 0
                    ? "  (" + it.addedBy + ")" : "";
            SpannableString labelText =
                    new SpannableString(it.title + suffix);
            if (suffix.length() > 0) {
                labelText.setSpan(new ForegroundColorSpan(Retro.MUTED),
                        it.title.length(), labelText.length(),
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                labelText.setSpan(new RelativeSizeSpan(0.68f),
                        it.title.length(), labelText.length(),
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            TextView label = text(it.title, 22,
                    it.done ? Retro.FADED : Retro.CHOC, false);
            label.setText(labelText);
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
        Button clear = secondaryButton("Clear checked");
        clear.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { clearShop(); }
        });
        btns.addView(clear, new LinearLayout.LayoutParams(0, -2, 1f));
        Button refresh = secondaryButton("↻ Refresh");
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
                fetchSports();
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

    private void fetchSports() throws Exception {
        List<Sports.Team> teams = new ArrayList<Sports.Team>();
        Exception lastErr = null;
        for (int i = 0; i < Sports.TEAMS.length; i++) {
            try {
                Http.Resp r = Http.get(Sports.TEAMS[i][4], null);
                if (r.code != 200) throw new Exception("ESPN HTTP " + r.code);
                teams.add(Sports.parse(i, r.body, System.currentTimeMillis()));
            } catch (Exception e) {
                Logg.log("sports " + Sports.TEAMS[i][0] + " failed: "
                        + e.getMessage());
                lastErr = e;
                teams.add(Sports.blank(i));
            }
        }
        sportsTeams = teams;
        Sports.Team steelers = teams.get(0);
        sportsRecord = steelers.record;
        sportsNext = steelers.nextLine;
        sportsLast = steelers.lastLine;
        prefs.edit().putString("sports_next", sportsNext)
                .putString("sports_last", sportsLast)
                .putString("sports_record", sportsRecord).apply();
        if (lastErr != null && steelers.record.length() == 0) throw lastErr;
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
        c.setPadding(dp(14), dp(10), dp(14), dp(10));
        c.addView(eyebrow(label, Retro.MUTED));
        c.addView(text(value, 24, Retro.INK, true));
        return c;
    }

    private void renderBackyard(LinearLayout page) {
        page.addView(pageTitle("BACKYARD — YOUR WEATHER STATION"));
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
        top.setOrientation(compact() ? LinearLayout.VERTICAL
                : LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(text(Math.round(st.tempF) + "°F",
                narrow() ? 56 : 72, Retro.ORANGE_DARK, true));
        LinearLayout sub = new LinearLayout(this);
        sub.setOrientation(LinearLayout.VERTICAL);
        sub.setPadding(compact() ? 0 : dp(16), 0, 0, 0);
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
        // v2.12.0 phone fix: weighted child in a VERTICAL parent
        // needs width MATCH_PARENT — width 0 collapsed the feels-
        // like/humidity lines to invisible on phones (Matthew's
        // Dec 22 photo: 44F alone in a tall empty card).
        top.addView(sub, compact()
                ? new LinearLayout.LayoutParams(-1, -2)
                : new LinearLayout.LayoutParams(0, -2, 1f));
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
        int metricCols = Responsive.metricColumns(widthDp());
        for (int r = 0; r * metricCols < metrics.length; r++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (int i = 0; i < metricCols
                    && r * metricCols + i < metrics.length; i++) {
                View cell = metricCell(metrics[r * metricCols + i][0],
                        metrics[r * metricCols + i][1]);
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
        cols.setOrientation(narrow() ? LinearLayout.VERTICAL
                : LinearLayout.HORIZONTAL);

        LinearLayout wxCol = new LinearLayout(this);
        wxCol.setOrientation(LinearLayout.VERTICAL);
        TextView wxHead = text("WEATHER — NEW KENSINGTON", 20,
                Retro.ORANGE_DARK, true);
        wxHead.setLetterSpacing(0.03f);
        wxCol.addView(wxHead);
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
                wxCard.addView(text(Math.round(temp) + "°F", 60, Retro.CHOC, true));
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
                    wxCard.addView(divider());
                    // Aligned columns (was one ragged text line).
                    LinearLayout fRow = new LinearLayout(this);
                    fRow.setOrientation(LinearLayout.HORIZONTAL);
                    fRow.setGravity(Gravity.CENTER_VERTICAL);
                    fRow.setMinimumHeight(dp(48));
                    fRow.addView(text(day, 19, Retro.CHOC, true),
                            new LinearLayout.LayoutParams(dp(64), -2));
                    fRow.addView(text(wxDesc(codes.optInt(i, -1)), 19,
                            Retro.CHOC, false),
                            new LinearLayout.LayoutParams(0, -2, 1f));
                    TextView hl = text("H " + Math.round(hi.getDouble(i))
                            + "°   L " + Math.round(lo.getDouble(i)) + "°",
                            19, Retro.CHOC, true);
                    hl.setGravity(Gravity.RIGHT);
                    fRow.addView(hl);
                    wxCard.addView(fRow);
                }
            } catch (Exception e) {
                wxCard.addView(text("Weather data unreadable.", 19, Retro.DEEP_RED, false));
                Logg.log("wx render: " + e.getMessage());
            }
        }
        wxCol.addView(wxCard);
        cols.addView(wxCol, narrow()
                ? new LinearLayout.LayoutParams(-1, -2)
                : new LinearLayout.LayoutParams(0, -2, 1f));

        LinearLayout spCol = new LinearLayout(this);
        spCol.setOrientation(LinearLayout.VERTICAL);
        spCol.setPadding(narrow() ? 0 : dp(14), narrow() ? dp(10) : 0, 0, 0);
        TextView spHead = text("STEELERS" + (sportsRecord.length() > 0
                ? "  (" + sportsRecord + ")" : ""), 20, Retro.ORANGE_DARK, true);
        spHead.setLetterSpacing(0.03f);
        spCol.addView(spHead);
        LinearLayout spCard = card();
        spCard.setBackground(heroBg(Retro.PANEL_DARK,
                Color.rgb(0x1D, 0x4A, 0x52)));
        spCard.setElevation(dp(4));
        spCard.addView(eyebrow("NEXT GAME", Retro.HARVEST_GOLD));
        spCard.addView(text(sportsNext.length() > 0 ? sportsNext : "Unavailable",
                22, Color.WHITE, true));
        TextView lastLab = eyebrow("LAST GAME", Retro.HARVEST_GOLD);
        lastLab.setPadding(0, dp(14), 0, 0);
        spCard.addView(lastLab);
        spCard.addView(text(sportsLast.length() > 0 ? sportsLast : "Unavailable",
                20, Retro.CREAM, false));
        spCol.addView(spCard);
        cols.addView(spCol, narrow()
                ? new LinearLayout.LayoutParams(-1, -2)
                : new LinearLayout.LayoutParams(0, -2, 1f));
        page.addView(cols);

        Button refresh = secondaryButton("↻  Refresh station + forecast + sports");
        refresh.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { refreshWeatherSports(true); refreshAmbient(true); }
        });
        page.addView(refresh);
    }



    // ---------- presence screensaver (v2.11.0, Duet only) ----------

    private boolean wakeOnApproach() {
        return prefs.getBoolean("saver_wake_on", false);
    }
    private String saverStylePref() {
        return Screensaver.cleanStyle(
                prefs.getString("saver_style", Screensaver.MINIMAL));
    }
    private double saverLat() {
        try { return Double.parseDouble(prefs.getString(
                "saver_lat", prefs.getString("lat", "40.56"))); }
        catch (Exception e) { return 40.56; }
    }
    private double saverLon() {
        try { return Double.parseDouble(prefs.getString(
                "saver_lon", prefs.getString("lon", "-79.76"))); }
        catch (Exception e) { return -79.76; }
    }

    /** Start/stop the camera to match toggle + permission +
     *  profile. Presence never runs when the toggle is off. */
    private void syncPresence() {
        try {
            boolean want = duet() && wakeOnApproach()
                    && checkSelfPermission(Manifest.permission.CAMERA)
                            == PackageManager.PERMISSION_GRANTED;
            if (want) {
                if (presence == null) {
                    presence = new Presence(this,
                            new Presence.Listener() {
                        public void onPresence(boolean face,
                                               boolean motionOnly) {
                            lastPresenceMs =
                                    System.currentTimeMillis();
                            presenceStatus = (face ? "Face seen "
                                    : "Motion seen ")
                                    + new SimpleDateFormat("h:mm:ss a",
                                            Locale.US).format(new Date())
                                    + " via " + presence.cameraLabel();
                            if (saverShowing && !saverPreview)
                                ui(new Runnable() {
                                    public void run() { hideSaver(); }
                                });
                        }
                        public void onError(final String message) {
                            presenceStatus = "⚠ " + message;
                            Logg.log("presence: " + message);
                            ui(new Runnable() { public void run() {
                                toast(message
                                        + " — tap still wakes the hub");
                                if (tab == TAB_SET) render();
                            } });
                        }
                        public void onStatus(String status) {
                            presenceStatus = status
                                    + " (on-device only, "
                                    + "nothing recorded)";
                        }
                    });
                }
                presence.start();
            } else if (presence != null) {
                presence.stop();
                if (!wakeOnApproach())
                    presenceStatus = "Off — enable Wake on approach";
            }
        } catch (Exception e) {
            Logg.log("syncPresence: " + e);
            presenceStatus = "⚠ Presence unavailable: " + e.getMessage();
        }
    }

    private final Runnable saverTick = new Runnable() {
        public void run() {
            try { saverTickOnce(); }
            catch (Exception e) { Logg.log("saverTick: " + e); }
            handler.postDelayed(this, 1000);
        }
    };

    private void saverTickOnce() {
        if (!duet() || saverOverlay == null) return;
        long now = System.currentTimeMillis();
        if (!saverShowing) {
            if (!wakeOnApproach()) return;
            long timeoutMs = Screensaver.cleanTimeoutMin(
                    prefs.getInt("saver_timeout_min", 2)) * 60000L;
            if (now - lastPresenceMs > timeoutMs
                    && now - lastTouchMs > timeoutMs)
                showSaver(false);
            return;
        }
        // Showing: rotate styles, refresh live data on cadence.
        String pref = saverStylePref();
        if (liveGame != null && gameModeEnabledFor(liveGame.teamKey)) {
            if (!Screensaver.GAME.equals(saverView.getStyle()))
                saverView.setStyle(Screensaver.GAME);
        } else if (Screensaver.ROTATE.equals(pref)) {
            String cur = Screensaver.rotateStyleAt(now - saverSinceMs);
            if (!cur.equals(saverView.getStyle())) {
                saverView.setStyle(cur);
                refreshSaverData(true);
            }
        }
        refreshSaverData(false);
        if (now - lastGameFetch > 30000L) refreshGameMode();
    }

    private boolean gameModeEnabledFor(String teamKey) {
        return prefs.getBoolean("saver_game_on", true)
                && prefs.getBoolean("saver_game_" + teamKey, true);
    }

    private void showSaver(boolean preview) {
        try {
            if (!duet() || saverOverlay == null) {
                toast("Screensaver is Duet-only");
                return;
            }
            saverPreview = preview;
            saverShowing = true;
            saverSinceMs = System.currentTimeMillis();
            String pref = saverStylePref();
            String style = Screensaver.ROTATE.equals(pref)
                    ? Screensaver.rotateStyleAt(0) : pref;
            if (liveGame != null
                    && gameModeEnabledFor(liveGame.teamKey))
                style = Screensaver.GAME;
            saverView.game = liveGame;
            saverView.setStyle(style);
            updateSaverStaticData();
            saverOverlay.setVisibility(View.VISIBLE);
            saverOverlay.bringToFront(); // above HA side too
            saverView.startAnim();
            applyDim();
            refreshSaverData(true);
            refreshGameMode();
            Logg.log("screensaver on (" + style
                    + (preview ? ", preview" : "") + ")");
        } catch (Exception e) {
            Logg.log("showSaver: " + e);
            toast("Couldn't start screensaver: " + e.getMessage());
            saverShowing = false;
        }
    }

    private void hideSaver() {
        if (!saverShowing) return;
        saverShowing = false;
        saverPreview = false;
        lastTouchMs = System.currentTimeMillis();
        lastPresenceMs = lastTouchMs;
        if (saverOverlay != null)
            saverOverlay.setVisibility(View.GONE);
        if (saverView != null) saverView.stopAnim();
        applyDim();
    }

    /** Next-event + temp lines from data already in the app.
     *  Unavailable = omitted, never invented. */
    private void updateSaverStaticData() {
        long now = System.currentTimeMillis();
        List<ICal.Event> upcoming = new ArrayList<ICal.Event>();
        for (ICal.Event e : events)
            if (e.endMs > now && !e.allDay) upcoming.add(e);
        Collections.sort(upcoming, new Comparator<ICal.Event>() {
            public int compare(ICal.Event a, ICal.Event b) {
                return a.startMs < b.startMs ? -1
                        : a.startMs > b.startMs ? 1 : 0;
            }
        });
        String temp = "";
        if (station != null && station.hasData()
                && !Double.isNaN(station.tempF))
            temp = Math.round(station.tempF) + "° backyard";
        else if (weather != null) {
            try {
                double t = weather.getJSONObject("current")
                        .getDouble("temperature_2m");
                temp = Math.round(t) + "°";
            } catch (Exception ignored) {}
        }
        String next = "";
        if (!upcoming.isEmpty()) {
            ICal.Event e = upcoming.get(0);
            next = "Next: " + e.title + " "
                    + new SimpleDateFormat("EEE h:mm a", Locale.US)
                            .format(new Date(e.startMs));
        }
        saverView.nextLine = next.length() > 0 && temp.length() > 0
                ? next + "  •  " + temp
                : next.length() > 0 ? next : temp;
        // Split-flap rows: NOW + next events (real calendar).
        List<String[]> rows = new ArrayList<String[]>();
        rows.add(new String[]{
                new SimpleDateFormat("HH:mm", Locale.US)
                        .format(new Date(now)),
                new SimpleDateFormat("EEEE MMM d", Locale.US)
                        .format(new Date(now)).toUpperCase(Locale.US),
                temp, ""});
        for (int i = 0; i < Math.min(4, upcoming.size()); i++) {
            ICal.Event e = upcoming.get(i);
            // Full title; the view ellipsis-fits it to its
            // column (v2.11.2 split-flap columns).
            String title = e.title.toUpperCase(Locale.US);
            rows.add(new String[]{
                    new SimpleDateFormat("EEE HH:mm", Locale.US)
                            .format(new Date(e.startMs))
                            .toUpperCase(Locale.US),
                    title,
                    shortPlace(e.location).toUpperCase(Locale.US),
                    i == 0 ? "NEXT" : ""});
        }
        saverView.flapRows = rows;
        saverView.homeLat = saverLat();
        saverView.homeLon = saverLon();
        saverView.radarMiles = Screensaver.cleanRadarMiles(
                prefs.getInt("saver_radar_miles", 100));
    }

    /** Poll only what the visible style needs, on its cadence. */
    private void refreshSaverData(boolean force) {
        if (!saverShowing || saverView == null) return;
        String style = saverView.getStyle();
        long now = System.currentTimeMillis();
        if (Screensaver.RADAR.equals(style)
                && (force || now - lastRadarFetch > 20000L))
            refreshRadar();
        if (Screensaver.ISS.equals(style)
                && (force || now - lastIssFetch > 20000L))
            refreshIss();
        if (Screensaver.WXRADAR.equals(style)
                && (force || now - lastWxRadarFetch > 5 * 60000L))
            refreshWxRadar();
        if (Screensaver.MINIMAL.equals(style)
                || Screensaver.SPLITFLAP.equals(style)
                || Screensaver.LAVA.equals(style))
            updateSaverStaticData();
    }

    private void refreshRadar() {
        if (fetchingRadar) return;
        fetchingRadar = true;
        lastRadarFetch = System.currentTimeMillis();
        final double lat = saverLat(), lon = saverLon();
        final int miles = Screensaver.cleanRadarMiles(
                prefs.getInt("saver_radar_miles", 100));
        bg(new Runnable() { public void run() {
            try {
                Http.Resp r = Http.get(
                        Screensaver.adsbUrl(lat, lon, miles), null);
                if (r.code != 200) throw new Exception(
                        "adsb.lol HTTP " + r.code);
                final List<Screensaver.Aircraft> ac =
                        Screensaver.parseAdsb(r.body);
                ui(new Runnable() { public void run() {
                    if (saverView == null) return;
                    saverView.aircraft = ac;
                    saverView.radarStatus = ac.isEmpty()
                            ? "No aircraft in range right now"
                            : ac.size() + " aircraft · updated "
                                    + new SimpleDateFormat("h:mm:ss a",
                                            Locale.US).format(new Date());
                    saverView.invalidate();
                } });
            } catch (final Exception e) {
                Logg.log("radar fetch: " + e);
                ui(new Runnable() { public void run() {
                    if (saverView == null) return;
                    saverView.radarStatus =
                            "Flight data unavailable ("
                            + e.getMessage() + ")";
                    saverView.invalidate();
                } });
            } finally { fetchingRadar = false; }
        } });
    }

    private void refreshIss() {
        if (fetchingIss) return;
        fetchingIss = true;
        lastIssFetch = System.currentTimeMillis();
        bg(new Runnable() { public void run() {
            try {
                Http.Resp r = Http.get(Screensaver.ISS_URL, null);
                if (r.code != 200) throw new Exception(
                        "ISS API HTTP " + r.code);
                final Screensaver.Iss iss =
                        Screensaver.parseIss(r.body);
                ui(new Runnable() { public void run() {
                    if (saverView == null) return;
                    saverView.iss = iss;
                    saverView.issStatus = "Live position · updated "
                            + new SimpleDateFormat("h:mm:ss a",
                                    Locale.US).format(new Date());
                    saverView.invalidate();
                } });
            } catch (final Exception e) {
                Logg.log("iss fetch: " + e);
                ui(new Runnable() { public void run() {
                    if (saverView == null) return;
                    saverView.issStatus = "ISS position unavailable ("
                            + e.getMessage() + ")";
                    saverView.invalidate();
                } });
            } finally { fetchingIss = false; }
        } });
    }

    /** RainViewer: latest frame, 3x3 tiles at z7 (free-tier
     *  max zoom; z8+ returns "Zoom Level Not Supported"
     *  placeholders, verified live Dec 22, 2026) composited
     *  around home; timestamp labeled honestly in the view. */
    private void refreshWxRadar() {
        if (fetchingWxRadar) return;
        fetchingWxRadar = true;
        lastWxRadarFetch = System.currentTimeMillis();
        final double lat = saverLat(), lon = saverLon();
        bg(new Runnable() { public void run() {
            try {
                Http.Resp r = Http.get(
                        Screensaver.RAINVIEWER_URL, null);
                if (r.code != 200) throw new Exception(
                        "RainViewer HTTP " + r.code);
                Screensaver.RainFrame frame =
                        Screensaver.parseRainViewer(r.body);
                if (frame == null)
                    throw new Exception("no radar frame published");
                final int zoom = Screensaver.RAIN_ZOOM, tile = 512;
                double[] xy = Screensaver.tileXY(lat, lon, zoom);
                int cx = (int) Math.floor(xy[0]);
                int cy = (int) Math.floor(xy[1]);
                Bitmap composite = Bitmap.createBitmap(
                        tile * 3, tile * 3, Bitmap.Config.ARGB_8888);
                android.graphics.Canvas cv =
                        new android.graphics.Canvas(composite);
                cv.drawColor(Color.rgb(16, 22, 28));
                android.graphics.Paint tp =
                        new android.graphics.Paint();
                int got = 0;
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dx = -1; dx <= 1; dx++) {
                        byte[] png = Http.getBytes(
                                Screensaver.rainTileUrl(frame, zoom,
                                        cx + dx, cy + dy));
                        if (png == null) continue;
                        Bitmap b = android.graphics.BitmapFactory
                                .decodeByteArray(png, 0, png.length);
                        if (b == null) continue;
                        cv.drawBitmap(b, (dx + 1) * tile,
                                (dy + 1) * tile, tp);
                        b.recycle();
                        got++;
                    }
                }
                if (got == 0) throw new Exception("radar tiles failed");
                final float centerX = (float) ((xy[0] - (cx - 1)) / 3.0);
                final float centerY = (float) ((xy[1] - (cy - 1)) / 3.0);
                final List<String[]> cities =
                        new ArrayList<String[]>();
                String[][] known = {
                    {"PITTSBURGH", "40.44", "-79.99"},
                    {"NEW KENSINGTON", "40.56", "-79.76"},
                    {"GREENSBURG", "40.30", "-79.54"},
                    {"BUTLER", "40.86", "-79.90"},
                    {"MONROEVILLE", "40.43", "-79.79"},
                };
                for (String[] city : known) {
                    double[] cxy = Screensaver.tileXY(
                            Double.parseDouble(city[1]),
                            Double.parseDouble(city[2]), zoom);
                    cities.add(new String[]{city[0],
                            String.valueOf((cxy[0] - (cx - 1)) / 3.0),
                            String.valueOf((cxy[1] - (cy - 1)) / 3.0)});
                }
                boolean anyPrecip = false;
                for (int py = 0; py < composite.getHeight()
                        && !anyPrecip; py += 16)
                    for (int px = 0; px < composite.getWidth();
                            px += 16)
                        if (Color.alpha(composite.getPixel(px, py))
                                > 0) { anyPrecip = true; break; }
                final String label = "Precip radar "
                        + new SimpleDateFormat("h:mm a", Locale.US)
                                .format(new Date(frame.timeSec * 1000L))
                        + " · RainViewer"
                        + (anyPrecip ? "" : " · no precip in view");
                final Bitmap bmp = composite;
                ui(new Runnable() { public void run() {
                    if (saverView == null) return;
                    saverView.wxBitmap = bmp;
                    saverView.wxCenterX = centerX;
                    saverView.wxCenterY = centerY;
                    saverView.wxCities = cities;
                    saverView.wxLabel = label;
                    saverView.invalidate();
                } });
            } catch (final Exception e) {
                Logg.log("wx radar fetch: " + e);
                ui(new Runnable() { public void run() {
                    if (saverView == null) return;
                    if (saverView.wxBitmap == null)
                        saverView.wxLabel =
                                "Weather radar unavailable ("
                                + e.getMessage() + ")";
                    saverView.invalidate();
                } });
            } finally { fetchingWxRadar = false; }
        } });
    }

    /** Game Mode: check the three Pittsburgh scoreboards for a
     *  live PIT game; if live, pull summary plays/win%. Only
     *  called while the screensaver shows (30s cadence). */
    private void refreshGameMode() {
        if (fetchingGame || !saverShowing) return;
        if (!prefs.getBoolean("saver_game_on", true)) {
            if (liveGame != null) {
                liveGame = null;
                if (saverView != null) saverView.game = null;
            }
            return;
        }
        fetchingGame = true;
        lastGameFetch = System.currentTimeMillis();
        bg(new Runnable() { public void run() {
            Screensaver.LiveGame found = null;
            try {
                for (int i = 0; i < Screensaver.GAME_TEAMS.length
                        && found == null; i++) {
                    String key = Screensaver.GAME_TEAMS[i][0];
                    if (!prefs.getBoolean("saver_game_" + key, true))
                        continue;
                    try {
                        Http.Resp r = Http.get(
                                Screensaver.GAME_TEAMS[i][3], null);
                        if (r.code != 200) continue;
                        found = Screensaver.parsePitLive(i, r.body);
                    } catch (Exception e) {
                        Logg.log("game scoreboard " + key + ": " + e);
                    }
                }
                if (found != null && found.eventId.length() > 0) {
                    try {
                        int idx = 0;
                        for (int i = 0;
                                i < Screensaver.GAME_TEAMS.length; i++)
                            if (Screensaver.GAME_TEAMS[i][0]
                                    .equals(found.teamKey)) idx = i;
                        Http.Resp r = Http.get(
                                Screensaver.GAME_TEAMS[idx][4]
                                        + found.eventId, null);
                        if (r.code == 200)
                            Screensaver.applySummary(found, r.body);
                    } catch (Exception e) {
                        Logg.log("game summary: " + e);
                    }
                }
            } finally {
                fetchingGame = false;
                final Screensaver.LiveGame result = found;
                ui(new Runnable() { public void run() {
                    liveGame = result;
                    if (saverView == null || !saverShowing) return;
                    saverView.game = result;
                    if (result != null) {
                        saverView.setStyle(Screensaver.GAME);
                    } else if (Screensaver.GAME.equals(
                            saverView.getStyle())) {
                        // Game ended: back to the chosen style.
                        String pref = saverStylePref();
                        saverView.setStyle(
                                Screensaver.ROTATE.equals(pref)
                                        ? Screensaver.rotateStyleAt(
                                                System.currentTimeMillis()
                                                        - saverSinceMs)
                                        : pref);
                        refreshSaverData(true);
                    }
                    saverView.invalidate();
                } });
            }
        } });
    }

    // ---------- Duet ticker (v2.10.0, variant B two-row) ----------

    private LinearLayout buildTickerBand() {
        LinearLayout band = new LinearLayout(this);
        band.setOrientation(LinearLayout.VERTICAL);
        band.setBackgroundColor(Retro.TICKER_BG);
        View rule = new View(this);
        rule.setBackgroundColor(Retro.ORANGE);
        band.addView(rule, new LinearLayout.LayoutParams(-1, dp(3)));
        tickerScoresView = new TickerView(this, 17, 42);
        tickerNewsView = new TickerView(this, 16, 38);
        band.addView(tickerRow("SCORES", tickerScoresView));
        View div = new View(this);
        div.setBackgroundColor(Retro.TICKER_DIV);
        band.addView(div, new LinearLayout.LayoutParams(-1, dp(1)));
        band.addView(tickerRow("NEWS", tickerNewsView));
        // Tap band: pause/resume both rows.
        band.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                boolean p = !(tickerScoresView != null
                        && tickerScoresView.isUserPaused());
                if (tickerScoresView != null)
                    tickerScoresView.setUserPaused(p);
                if (tickerNewsView != null)
                    tickerNewsView.setUserPaused(p);
                toast(p ? "Ticker paused — tap to resume"
                        : "Ticker resumed");
            }
        });
        List<String> scores = cachedSegments("ticker_scores_cache");
        tickerScoresView.setSegments(scores.isEmpty()
                ? java.util.Collections.singletonList("Scores updating…")
                : scores);
        List<String> news = cachedSegments("ticker_news_cache");
        tickerNewsView.setSegments(news.isEmpty()
                ? java.util.Collections.singletonList("Headlines updating…")
                : news);
        applyDim();
        return band;
    }

    private LinearLayout tickerRow(String label, TickerView view) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackgroundColor(Retro.TICKER_BG);
        TextView lab = text(label, 14, Retro.ORANGE, true);
        lab.setGravity(Gravity.CENTER);
        lab.setSingleLine(true);
        lab.setLetterSpacing(0.08f);
        row.addView(lab, new LinearLayout.LayoutParams(dp(92), dp(36)));
        row.addView(view, new LinearLayout.LayoutParams(0, dp(36), 1f));
        return row;
    }

    private List<String> cachedSegments(String key) {
        List<String> out = new ArrayList<String>();
        String raw = prefs.getString(key, "");
        if (raw.length() == 0) return out;
        for (String part : raw.split("\n"))
            if (part.trim().length() > 0) out.add(part);
        return out;
    }

    private void cacheSegments(String key, List<String> segs) {
        StringBuilder sb = new StringBuilder();
        for (String sgm : segs) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(sgm.replace('\n', ' '));
        }
        prefs.edit().putString(key, sb.toString()).apply();
    }

    private void refreshTicker(boolean force) {
        if (!duet() || !prefs.getBoolean("ticker_on", true)) return;
        long now = System.currentTimeMillis();
        if (force || now - lastTickerScoresFetch > 60000L)
            refreshTickerScores();
        if (force || now - lastTickerNewsFetch > 15 * 60000L)
            refreshTickerNews();
    }

    private void refreshTickerScores() {
        if (fetchingTickerScores) return;
        fetchingTickerScores = true;
        lastTickerScoresFetch = System.currentTimeMillis();
        new Thread(new Runnable() {
            public void run() {
                final List<Ticker.Game> games =
                        new ArrayList<Ticker.Game>();
                int ok = 0;
                for (String[] league : Ticker.LEAGUES) {
                    try {
                        Http.Resp r = Http.get(league[1], null);
                        if (r.code == 200) {
                            games.addAll(Ticker.parseScoreboard(
                                    league[0], r.body));
                            ok++;
                        }
                    } catch (Exception e) {
                        Logg.log("ticker scores " + league[0] + ": " + e);
                    }
                }
                fetchingTickerScores = false;
                if (ok == 0) return; // keep cached row
                final List<String> segs = Ticker.scoreSegments(
                        games, System.currentTimeMillis());
                final boolean live = Ticker.anyLive(games);
                handler.post(new Runnable() {
                    public void run() {
                        tickerLive = live;
                        if (!segs.isEmpty()) {
                            cacheSegments("ticker_scores_cache", segs);
                            if (tickerScoresView != null)
                                tickerScoresView.setSegments(segs);
                        }
                    }
                });
            }
        }).start();
    }

    private long lastTickerHeadlinesFetch = 0;

    private void refreshTickerNews() {
        if (fetchingTickerNews) return;
        fetchingTickerNews = true;
        lastTickerNewsFetch = System.currentTimeMillis();
        final boolean headlinesDue = System.currentTimeMillis()
                - lastTickerHeadlinesFetch > 15 * 60000L;
        if (headlinesDue)
            lastTickerHeadlinesFetch = System.currentTimeMillis();
        new Thread(new Runnable() {
            public void run() {
                // Official NWS alerts first (Allegheny+Westmoreland);
                // zero active alerts contributes nothing.
                List<String> alerts = null;
                try {
                    Http.Resp r = Http.get(Ticker.ALERT_URL, null);
                    if (r.code == 200)
                        alerts = Ticker.parseNwsAlerts(r.body);
                } catch (Exception e) {
                    Logg.log("ticker alerts: " + e);
                }
                final List<List<String>> perFeed =
                        new ArrayList<List<String>>();
                int ok = 0;
                if (headlinesDue) {
                    for (String[] feed : Ticker.FEEDS) {
                        List<String> headlines = new ArrayList<String>();
                        try {
                            Http.Resp r = Http.get(feed[1], null);
                            if (r.code == 200) {
                                headlines = Ticker.parseRss(
                                        r.body, Ticker.PER_FEED);
                                if (!headlines.isEmpty()) ok++;
                            }
                        } catch (Exception e) {
                            Logg.log("ticker news " + feed[0] + ": " + e);
                        }
                        perFeed.add(headlines);
                    }
                }
                fetchingTickerNews = false;
                final List<String> alertSegs = alerts;
                final boolean headlinesOk = ok > 0;
                handler.post(new Runnable() {
                    public void run() {
                        List<String> headlineSegs = headlinesOk
                                ? Ticker.newsSegments(perFeed)
                                : cachedSegments("ticker_headlines_cache");
                        if (headlinesOk)
                            cacheSegments("ticker_headlines_cache",
                                    headlineSegs);
                        List<String> alertList = alertSegs != null
                                ? alertSegs
                                : cachedSegments("ticker_alerts_cache");
                        if (alertSegs != null)
                            cacheSegments("ticker_alerts_cache", alertList);
                        List<String> segs = new ArrayList<String>();
                        segs.addAll(alertList);
                        segs.addAll(headlineSegs);
                        if (!segs.isEmpty()) {
                            cacheSegments("ticker_news_cache", segs);
                            if (tickerNewsView != null)
                                tickerNewsView.setSegments(segs);
                        }
                    }
                });
            }
        }).start();
    }

    // ---------- Duet B profile (v2.9.0; v2.9.1 photo fixes) ----------
    // One-screen rule: fixed header + content + bottom tabs. No page
    // scroll; growable lists scroll inside their panel only.

    private LinearLayout duetPanel(int fill) {
        LinearLayout p = new LinearLayout(this);
        p.setOrientation(LinearLayout.VERTICAL);
        // v2.16.0: same Ice Cards treatment as cardBg() — big
        // radius, no outline stroke, shadow does the defining.
        GradientDrawable bg = rounded(fill, 24);
        p.setBackground(bg);
        p.setElevation(dp(6));
        p.setPadding(dp(16), dp(12), dp(16), dp(12));
        return p;
    }

    private TextView dtext(String s, float size, int color, boolean bold) {
        TextView t = text(s, size, color, bold);
        t.setIncludeFontPadding(false);
        return t;
    }

    private LinearLayout duetHeader(String title, String subtitle) {
        return duetHeader(title, subtitle, true);
    }

    /** showClock=false on Calendar: the rail already carries the
     *  big clock, the header copy was a duplicate (v2.9.1). */
    private LinearLayout duetHeader(String title, String subtitle,
                                    boolean showClock) {
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(4), dp(2), dp(4), dp(4));
        TextView logo = dtext("▣", 26, Retro.ORANGE, true);
        head.addView(logo);
        TextView brand = dtext(" Fridge Hub", 16, Retro.ON_BG, true);
        brand.setSingleLine(true);
        head.addView(brand);
        LinearLayout mid = new LinearLayout(this);
        mid.setOrientation(LinearLayout.VERTICAL);
        mid.setPadding(dp(22), 0, 0, 0);
        TextView tt = dtext(title, 28, Retro.ON_BG, true);
        tt.setSingleLine(true);
        tt.setEllipsize(android.text.TextUtils.TruncateAt.END);
        mid.addView(tt);
        if (subtitle.length() > 0) {
            TextView st = dtext(subtitle, 14, Retro.ON_BG_MUTED, false);
            st.setSingleLine(true);
            st.setEllipsize(android.text.TextUtils.TruncateAt.END);
            mid.addView(st);
        }
        head.addView(mid, new LinearLayout.LayoutParams(0, -2, 1f));
        // v2.14.1 (Matthew): no HA button on the Calendar page;
        // it stays in the header of every other Duet page + phone.
        if (!showClock) {
            if (tab != TAB_CAL) head.addView(haButton());
            return head;
        }
        // v2.17.0: MEAT COOK button on the DINNER + SHOPPING
        // page only, immediately left of the analog clock
        // (approved mockup, Jan 1 2027). The orange dot lights
        // when the Chef iQ probe is reporting in HA.
        if ((tab == TAB_DINNER || tab == TAB_SHOP) && !meatShowing) {
            meatIcon = new MeatIconView(this);
            meatIcon.setLive(chefDotLive);
            meatIcon.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { openMeat(); }
            });
            LinearLayout.LayoutParams ilp =
                    new LinearLayout.LayoutParams(dp(54), dp(54));
            ilp.setMargins(0, 0, dp(10), 0);
            head.addView(meatIcon, ilp);
            refreshChefDot();
        }
        head.addView(new AnalogClockView(this, true),
                new LinearLayout.LayoutParams(dp(58), dp(58)));
        LinearLayout clk = new LinearLayout(this);
        clk.setOrientation(LinearLayout.VERTICAL);
        clk.setPadding(dp(10), 0, 0, 0);
        Date now = new Date();
        clk.addView(dtext(new SimpleDateFormat("h:mm a", Locale.US).format(now),
                28, Retro.ON_BG, true));
        String sub = new SimpleDateFormat("EEE MMM d", Locale.US).format(now);
        if (station != null && station.hasData())
            sub += "  •  Backyard " + Math.round(station.tempF) + "°F";
        clk.addView(dtext(sub, 14, Retro.ON_BG_MUTED, false));
        head.addView(clk);
        // v2.13.0: HA logo top-right, clock nudged left of it.
        LinearLayout.LayoutParams haLp =
                new LinearLayout.LayoutParams(-2, -2);
        haLp.setMargins(dp(14), 0, 0, 0);
        head.addView(haButton(), haLp);
        return head;
    }

    private ScrollView panelScroll(LinearLayout inner) {
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        // v2.10.1: no visible scrollbar on Duet panels (rail bar
        // in Dec 21 photo); fading edge still hints scrollability.
        sv.setVerticalScrollBarEnabled(false);
        sv.setHorizontalScrollBarEnabled(false);
        sv.setVerticalFadingEdgeEnabled(true);
        sv.setFadingEdgeLength(dp(28));
        sv.addView(inner, new ScrollView.LayoutParams(-1, -2));
        return sv;
    }

    private String shortPlace(String loc) {
        if (loc == null) return "";
        String s = loc.trim();
        int comma = s.indexOf(',');
        return comma > 0 ? s.substring(0, comma) : s;
    }

    private void renderDuet(LinearLayout page) {
        switch (tab) {
            case TAB_CAL: renderDuetCalendar(page); break;
            case TAB_KEEGAN: renderDuetKeegan(page); break;
            case TAB_FUTSAL: renderDuetFutsal(page); break;
            case TAB_DINNER:
            case TAB_SHOP: renderDuetDinnerShopping(page); break;
            case TAB_WX: renderDuetWeather(page); break;
            default: renderSettings(page); break;
        }
    }

    // --- Calendar B: grid + today rail ---
    private void renderDuetCalendar(LinearLayout page) {
        String[] monthNames = {"January","February","March","April","May",
                "June","July","August","September","October","November","December"};
        LinearLayout head = duetHeader(
                monthNames[calMonth].toUpperCase(Locale.US) + " " + calYear,
                "Tap a day for details  •  " + (GoogleSheets.connected(this)
                        ? "Sheet connected" : "Sheet not connected"), false);
        Button prev = secondaryButton("‹ Prev");
        prev.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { shiftCalMonth(-1); } });
        Button todayBtn = primaryButton("TODAY");
        todayBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Calendar n = Calendar.getInstance();
                calYear = n.get(Calendar.YEAR);
                calMonth = n.get(Calendar.MONTH);
                selectedDayMs = startOfDay(System.currentTimeMillis());
                render();
            } });
        Button next = secondaryButton("Next ›");
        next.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { shiftCalMonth(1); } });
        // v2.15.8: fridge stats, plain text only (no card/bg),
        // beside Prev. Empty until/unless HA answers.
        fridgeStatsView = dtext(fridgeStatsText, 16, Retro.ON_BG_MUTED, false);
        fridgeStatsView.setSingleLine(true);
        fridgeStatsView.setEllipsize(
                android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams fsLp =
                new LinearLayout.LayoutParams(-2, -2);
        fsLp.setMargins(dp(12), 0, dp(4), 0);
        head.addView(fridgeStatsView, fsLp);
        startFridgeStats();
        // No header clock on this tab (rail clock stays): nav right.
        LinearLayout.LayoutParams navLp =
                new LinearLayout.LayoutParams(dp(96), dp(46));
        navLp.setMargins(dp(6), 0, 0, 0);
        head.addView(prev, navLp);
        LinearLayout.LayoutParams todayLp =
                new LinearLayout.LayoutParams(dp(110), dp(46));
        todayLp.setMargins(dp(6), 0, 0, 0);
        head.addView(todayBtn, todayLp);
        LinearLayout.LayoutParams nextLp =
                new LinearLayout.LayoutParams(dp(96), dp(46));
        nextLp.setMargins(dp(6), 0, 0, 0);
        head.addView(next, nextLp);
        page.addView(head);

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout gridCol = new LinearLayout(this);
        gridCol.setOrientation(LinearLayout.VERTICAL);
        String[] dow = {"SUN","MON","TUE","WED","THU","FRI","SAT"};
        LinearLayout dowRow = new LinearLayout(this);
        dowRow.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < 7; i++) {
            // v2.16.1: uniform ice chips, muted labels — the
            // orange weekend chips retired with the red ones.
            TextView chip = dtext(dow[i], 13, Retro.MUTED, true);
            chip.setGravity(Gravity.CENTER);
            chip.setBackground(rounded(Retro.SURFACE, 10));
            chip.setPadding(0, dp(4), 0, dp(4));
            LinearLayout.LayoutParams lp =
                    new LinearLayout.LayoutParams(0, -2, 1f);
            lp.setMargins(dp(2), 0, dp(2), dp(2));
            dowRow.addView(chip, lp);
        }
        gridCol.addView(dowRow);
        long today = startOfDay(System.currentTimeMillis());
        for (int row = 0; row < 6; row++) {
            LinearLayout r = new LinearLayout(this);
            r.setOrientation(LinearLayout.HORIZONTAL);
            for (int col = 0; col < 7; col++) {
                final long dayMs = MonthGrid.cellDayMs(calYear, calMonth, row, col);
                boolean inMonth = MonthGrid.inMonth(dayMs, calYear, calMonth);
                boolean isToday = dayMs == today;
                boolean weekend = col == 0 || col == 6;
                Calendar dc = Calendar.getInstance();
                dc.setTimeInMillis(dayMs);
                LinearLayout cell = new LinearLayout(this);
                cell.setOrientation(LinearLayout.VERTICAL);
                int fill = isToday ? Retro.ORANGE
                        : !inMonth ? Retro.CREAM
                        : weekend ? Retro.ORANGE_SOFT : Retro.SURFACE;
                GradientDrawable bg = rounded(fill, 12);
                bg.setStroke(dp(dayMs == selectedDayMs && !isToday ? 2 : 1),
                        dayMs == selectedDayMs ? Retro.ORANGE_DARK : Retro.LINE_GREY);
                cell.setBackground(pressable(bg, 12,
                        Color.argb(40, 249, 115, 22)));
                cell.setPadding(dp(6), dp(2), dp(6), dp(2));
                LinearLayout numRow = new LinearLayout(this);
                numRow.setOrientation(LinearLayout.HORIZONTAL);
                TextView num = dtext(String.valueOf(dc.get(Calendar.DAY_OF_MONTH)),
                        15, isToday ? Color.WHITE
                                : inMonth ? Retro.INK
                                : Retro.MUTED, true);
                numRow.addView(num, new LinearLayout.LayoutParams(0, -2, 1f));
                if (isToday) numRow.addView(dtext("TODAY", 11, Color.WHITE, true));
                cell.addView(numRow);
                List<ICal.Event> dayEvents = eventsOnDay(dayMs);
                int shown = Duet.cellChips(dayEvents.size());
                // v2.9.1: single-line chips. The old two-line chip
                // (~36dp) x2 + day number overflowed the ~97dp cell,
                // so the 2nd event (Dec 22 futsal) clipped away.
                for (int i = 0; i < shown; i++) {
                    ICal.Event e = dayEvents.get(i);
                    String when = e.allDay ? "All day"
                            : new SimpleDateFormat("h:mm a", Locale.US)
                                    .format(new Date(e.startMs));
                    TextView chip = dtext(when + "  " + e.title, 11,
                            Retro.INK, true);
                    chip.setSingleLine(true);
                    chip.setEllipsize(android.text.TextUtils.TruncateAt.END);
                    chip.setBackground(rounded(
                            isToday ? Color.argb(235, 255, 255, 255)
                                    : Retro.CREAM, 7));
                    chip.setPadding(dp(6), dp(1), dp(6), dp(1));
                    LinearLayout.LayoutParams clp =
                            new LinearLayout.LayoutParams(-1, -2);
                    clp.setMargins(0, dp(1), 0, 0);
                    cell.addView(chip, clp);
                }
                int more = Duet.cellMore(dayEvents.size());
                if (more > 0) {
                    TextView m = dtext("+" + more + " more", 10,
                            isToday ? Color.WHITE : Retro.ORANGE_DARK, true);
                    m.setPadding(dp(2), 0, 0, 0);
                    cell.addView(m);
                }
                cell.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        selectedDayMs = dayMs;
                        render();
                    } });
                LinearLayout.LayoutParams lp =
                        new LinearLayout.LayoutParams(0, -1, 1f);
                lp.setMargins(dp(2), dp(2), dp(2), dp(2));
                r.addView(cell, lp);
            }
            gridCol.addView(r, new LinearLayout.LayoutParams(-1, 0, 1f));
        }
        body.addView(gridCol, new LinearLayout.LayoutParams(0, -1, 2.55f));

        // v2.10.2 selected-day rail (Matthew Dec 21): ONLY the
        // selected day -- its date, its dinner (+notes), its
        // events. TONIGHT/TOMORROW/COMING UP multi-day sections
        // removed; they crowded the rail and truncated titles.
        // Default selection is today; tapping a day re-renders.
        LinearLayout rail = duetPanel(Retro.SURFACE);
        LinearLayout.LayoutParams railLp =
                new LinearLayout.LayoutParams(0, -1, 1f);
        railLp.setMargins(dp(12), 0, 0, 0);
        long focusDay = selectedDayMs > 0 ? selectedDayMs : today;
        boolean focusToday = focusDay == today;
        Calendar focusCal = Calendar.getInstance();
        focusCal.setTimeInMillis(focusDay);
        rail.addView(eyebrow(focusToday ? "TODAY" : "SELECTED DAY",
                Retro.ORANGE_DARK));
        rail.addView(dtext(new SimpleDateFormat("EEEE", Locale.US)
                .format(new Date(focusDay)), 30, Retro.INK, true));
        rail.addView(dtext(new SimpleDateFormat("MMMM d, yyyy", Locale.US)
                .format(new Date(focusDay)), 20, Retro.MUTED, false));
        rail.addView(divider());

        // Selected day's dinner (weekly plan, Mon=0..Sun=6)
        int focusIdx = (focusCal.get(Calendar.DAY_OF_WEEK) + 5) % 7;
        List<DinnerLink.Item> dinner = dinnerEntriesLocal(focusIdx);
        LinearLayout dinnerBox = new LinearLayout(this);
        dinnerBox.setOrientation(LinearLayout.VERTICAL);
        dinnerBox.setBackground(rounded(Retro.ORANGE_SOFT, 14));
        dinnerBox.setPadding(dp(16), dp(12), dp(16), dp(12));
        dinnerBox.addView(eyebrow("DINNER", Retro.ORANGE_DARK));
        if (dinner.isEmpty()) {
            dinnerBox.addView(dtext("Not planned yet", 22, Retro.INK, true));
        } else {
            for (final DinnerLink.Item item : dinner) {
                // Full dish names wrap; no ellipsis.
                TextView t = dtext(DinnerLink.displayText(item)
                        + (item.hasRecipe() ? "  \u203a" : ""),
                        22, Retro.INK, true);
                if (item.hasRecipe()) {
                    final String rid = item.recipeId;
                    t.setOnClickListener(new View.OnClickListener() {
                        public void onClick(View v) { launchRecipeBox(rid); } });
                }
                dinnerBox.addView(t);
            }
            boolean anyRecipe = false;
            for (DinnerLink.Item item : dinner)
                if (item.hasRecipe()) anyRecipe = true;
            if (anyRecipe)
                dinnerBox.addView(dtext("Tap a dish to open its recipe \u203a",
                        14, Retro.MUTED, false));
        }
        String notes = dinnerNotesLocal(focusIdx);
        if (notes.length() > 0) {
            TextView n = dtext("📝 " + notes, 17, Retro.INK, false);
            n.setTypeface(Typeface.create(Retro.BODY, Typeface.ITALIC));
            n.setPadding(0, dp(6), 0, 0);
            dinnerBox.addView(n);
        }
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-1, -2);
        dlp.setMargins(0, dp(4), 0, dp(12));
        rail.addView(dinnerBox, dlp);

        rail.addView(eyebrow("EVENTS", Retro.ORANGE_DARK));
        LinearLayout agenda = new LinearLayout(this);
        agenda.setOrientation(LinearLayout.VERTICAL);
        List<ICal.Event> focus = eventsOnDay(focusDay);
        if (focus.isEmpty()) {
            agenda.addView(dtext("Nothing scheduled", 22, Retro.INK, true));
            agenda.addView(dtext("Enjoy the quiet day.", 16,
                    Retro.MUTED, false));
        } else {
            for (final ICal.Event e : focus) {
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.VERTICAL);
                row.setBackground(cellBg(Retro.CREAM, Retro.LINE_GREY, 1));
                row.setPadding(dp(14), dp(10), dp(14), dp(10));
                String when = e.allDay ? "All day"
                        : new SimpleDateFormat("h:mm a", Locale.US)
                                .format(new Date(e.startMs))
                        + (e.endMs > e.startMs
                            ? " \u2013 " + new SimpleDateFormat("h:mm a",
                                    Locale.US).format(new Date(e.endMs))
                            : "");
                row.addView(dtext(when, 16, Retro.ORANGE_DARK, true));
                // Full title wraps; no maxLines/ellipsis.
                row.addView(dtext(e.title, 21, Retro.INK, true));
                if (e.location != null && e.location.trim().length() > 0)
                    row.addView(locationLink(e, 16, Retro.ORANGE_DARK));
                LinearLayout.LayoutParams rlp =
                        new LinearLayout.LayoutParams(-1, -2);
                rlp.setMargins(0, dp(4), 0, dp(4));
                agenda.addView(row, rlp);
            }
        }
        // Internal scroll only when the selected day is packed;
        // the page itself stays one screen.
        rail.addView(panelScroll(agenda),
                new LinearLayout.LayoutParams(-1, 0, 1f));
        // v2.15.7 fix 8: Add Event icon in the bottom-right
        // corner of the TODAY / selected-day box (Matthew
        // Dec 24). Floats over the rail via a FrameLayout wrap;
        // opens the add-event form for the focused day.
        FrameLayout railWrap = new FrameLayout(this);
        railWrap.addView(rail, new FrameLayout.LayoutParams(-1, -1));
        final long evDay = focusDay;
        TextView addEv = dtext("+", 30, Color.WHITE, true);
        addEv.setGravity(Gravity.CENTER);
        addEv.setBackground(rounded(Retro.ORANGE, 26));
        addEv.setElevation(dp(6));
        addEv.setClickable(true);
        addEv.setContentDescription("Add event");
        addEv.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showAddEvent(evDay); } });
        FrameLayout.LayoutParams alp =
                new FrameLayout.LayoutParams(dp(52), dp(52));
        alp.gravity = Gravity.BOTTOM | Gravity.RIGHT;
        alp.setMargins(0, 0, dp(14), dp(14));
        railWrap.addView(addEv, alp);
        body.addView(railWrap, railLp);
        page.addView(body, new LinearLayout.LayoutParams(-1, 0, 1f));
    }

    // --- Keegan B ---
    private void renderDuetKeegan(LinearLayout page) {
        page.addView(duetHeader("KEEGAN'S WORK",
                "Walmart Pittsburgh Mills  •  Kelly invited to every shift"));
        List<String> keys = KeeganWork.parseKeywords(prefs.getString(
                "keegan_keywords", KeeganWork.DEFAULT_KEYWORDS));
        List<ICal.Event> merged = keeganMerged();
        final List<ICal.Event> all = new ArrayList<ICal.Event>();
        for (ICal.Event e : merged)
            if (KeeganWork.isShift(e, keys)) all.add(e);
        List<ICal.Event> upcoming = KeeganWork.upcoming(merged, keys,
                System.currentTimeMillis());
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.HORIZONTAL);

        LinearLayout main = duetPanel(Retro.SURFACE);
        LinearLayout mainHead = new LinearLayout(this);
        mainHead.setOrientation(LinearLayout.HORIZONTAL);
        mainHead.addView(eyebrow("UPCOMING SHIFTS", Retro.ORANGE_DARK),
                new LinearLayout.LayoutParams(0, -2, 1f));
        mainHead.addView(dtext("Tap a shift to edit / delete", 13,
                Retro.MUTED, false));
        main.addView(mainHead);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        if (upcoming.isEmpty())
            list.addView(dtext("No upcoming shifts — tap ADD SHIFT.",
                    18, Retro.MUTED, false));
        for (final ICal.Event e : upcoming) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackground(pressable(cellBg(Retro.CREAM, Retro.LINE_GREY, 1),
                    14, Color.argb(36, 249, 115, 22)));
            row.setPadding(dp(12), dp(7), dp(12), dp(7));
            LinearLayout dateBox = new LinearLayout(this);
            dateBox.setOrientation(LinearLayout.VERTICAL);
            dateBox.setGravity(Gravity.CENTER);
            dateBox.setBackground(rounded(Retro.PANEL_DARK, 12));
            dateBox.setPadding(dp(10), dp(5), dp(10), dp(5));
            dateBox.addView(dtext(new SimpleDateFormat("EEE", Locale.US)
                    .format(new Date(e.startMs)).toUpperCase(Locale.US),
                    13, Color.rgb(0xFB, 0xBF, 0x24), true));
            dateBox.addView(dtext(new SimpleDateFormat("MMM d", Locale.US)
                    .format(new Date(e.startMs)), 16, Color.WHITE, true));
            row.addView(dateBox, new LinearLayout.LayoutParams(dp(96), -2));
            LinearLayout mid = new LinearLayout(this);
            mid.setOrientation(LinearLayout.VERTICAL);
            mid.setPadding(dp(16), 0, 0, 0);
            mid.addView(dtext(timeRange(e), 22, Retro.INK, true));
            if (e.location != null && e.location.trim().length() > 0)
                mid.addView(locationLink(e, 14, Retro.ORANGE_DARK, 34));
            row.addView(mid, new LinearLayout.LayoutParams(0, -2, 1f));
            row.addView(dtext(KeeganWork.durationLabel(e), 20,
                    Retro.TEAL_DEEP, true));
            row.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { showShiftOptions(e); } });
            LinearLayout.LayoutParams rlp =
                    new LinearLayout.LayoutParams(-1, -2);
            rlp.setMargins(0, dp(4), 0, dp(4));
            list.addView(row, rlp);
        }
        main.addView(panelScroll(list),
                new LinearLayout.LayoutParams(-1, 0, 1f));
        // Three-week strip (v2.9.1): this pay week + following two
        // — Keegan usually knows his schedule two weeks out.
        // Saturday-first (v2.10.3: his pay week runs Sat-Fri);
        // labels match weekStartMs (Saturday) or every date sits
        // under the wrong weekday (the v2.9.0 bug).
        // Shift days are filled navy with the shift time in-cell.
        main.addView(eyebrow("TAP A DAY TO ADD A SHIFT", Retro.ORANGE_DARK));
        long weekStart = KeeganWork.weekStartMs(System.currentTimeMillis());
        long today = startOfDay(System.currentTimeMillis());
        String[] weekNames = {"THIS PAY WEEK", "NEXT PAY WEEK", null};
        for (int w = 0; w < 3; w++) {
            long wStart = Duet.stripDayMs(weekStart, w, 0);
            String wLabel = weekNames[w] != null ? weekNames[w]
                    : "PAY WEEK OF " + new SimpleDateFormat("MMM d", Locale.US)
                            .format(new Date(wStart)).toUpperCase(Locale.US);
            TextView wl = dtext(wLabel, 12, Retro.MUTED, true);
            wl.setLetterSpacing(0.1f);
            wl.setPadding(dp(2), dp(w == 0 ? 2 : 6), 0, 0);
            main.addView(wl);
            LinearLayout strip = new LinearLayout(this);
            strip.setOrientation(LinearLayout.HORIZONTAL);
            for (int i = 0; i < 7; i++) {
                final long dayMs = Duet.stripDayMs(weekStart, w, i);
                Calendar dc = Calendar.getInstance();
                dc.setTimeInMillis(dayMs);
                List<ICal.Event> dayShifts = shiftsOnDay(all, dayMs);
                boolean hasShift = !dayShifts.isEmpty();
                boolean isToday = dayMs == today;
                boolean past = dayMs < today;
                LinearLayout cell = new LinearLayout(this);
                cell.setOrientation(LinearLayout.VERTICAL);
                cell.setGravity(Gravity.CENTER);
                int fill = isToday ? Retro.ORANGE
                        : hasShift ? Retro.PANEL_DARK : Retro.CREAM;
                GradientDrawable bg = rounded(fill, 12);
                bg.setStroke(dp(hasShift || isToday ? 2 : 1),
                        hasShift && !isToday
                                ? Color.rgb(0xFB, 0xBF, 0x24)
                                : Retro.LINE_GREY);
                cell.setBackground(pressable(bg, 12,
                        Color.argb(40, 249, 115, 22)));
                cell.setPadding(dp(2), dp(4), dp(2), dp(4));
                int dowColor = isToday || hasShift ? Color.WHITE
                        : past ? Retro.LINE_GREY : Retro.MUTED;
                cell.addView(dtext(Duet.dowSatFirst(i), 11, dowColor, true));
                cell.addView(dtext(String.valueOf(
                        dc.get(Calendar.DAY_OF_MONTH)), 20,
                        isToday || hasShift ? Color.WHITE
                                : past ? Retro.MUTED : Retro.INK, true));
                String sub;
                int subColor;
                if (hasShift) {
                    ICal.Event sh = dayShifts.get(0);
                    sub = new SimpleDateFormat("h:mm", Locale.US)
                            .format(new Date(sh.startMs)) + "\u2013"
                            + new SimpleDateFormat("h:mm a", Locale.US)
                                    .format(new Date(sh.endMs));
                    if (dayShifts.size() > 1)
                        sub += " +" + (dayShifts.size() - 1);
                    subColor = Color.rgb(0xFB, 0xBF, 0x24);
                } else {
                    sub = past ? "\u00b7" : "+ add";
                    subColor = past ? Retro.LINE_GREY : Retro.MUTED;
                }
                TextView subT = dtext(sub, 12, subColor, true);
                subT.setSingleLine(true);
                subT.setEllipsize(android.text.TextUtils.TruncateAt.END);
                cell.addView(subT);
                cell.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) { showAddShift(dayMs); } });
                LinearLayout.LayoutParams lp =
                        new LinearLayout.LayoutParams(0, dp(62), 1f);
                lp.setMargins(dp(3), dp(2), dp(3), 0);
                strip.addView(cell, lp);
            }
            main.addView(strip);
        }
        body.addView(main, new LinearLayout.LayoutParams(0, -1, 1.9f));

        LinearLayout rail = duetPanel(Retro.PANEL_DARK);
        LinearLayout.LayoutParams railLp =
                new LinearLayout.LayoutParams(0, -1, 1f);
        railLp.setMargins(dp(12), 0, 0, 0);
        rail.addView(eyebrow("NEXT SHIFT", Color.rgb(0xFB, 0xBF, 0x24)));
        if (upcoming.isEmpty()) {
            rail.addView(dtext("No shifts scheduled", 26, Color.WHITE, true));
        } else {
            final ICal.Event next = upcoming.get(0);
            long now = System.currentTimeMillis();
            String rel = startOfDay(next.startMs) == today ? "Today"
                    : startOfDay(next.startMs) == today + 86400000L ? "Tomorrow"
                    : new SimpleDateFormat("EEEE", Locale.US)
                            .format(new Date(next.startMs));
            rail.addView(dtext(rel, 36, Color.WHITE, true));
            rail.addView(dtext(new SimpleDateFormat("EEEE, MMM d", Locale.US)
                    .format(new Date(next.startMs)), 17,
                    Color.rgb(0xCB, 0xD5, 0xE1), false));
            TextView times = dtext(timeRange(next), 28, Color.WHITE, true);
            times.setPadding(0, dp(10), 0, 0);
            rail.addView(times);
            rail.addView(dtext(KeeganWork.durationLabel(next) + "  •  "
                    + shortPlace(next.location), 16,
                    Color.rgb(0xCB, 0xD5, 0xE1), false));
            LinearLayout pills = new LinearLayout(this);
            pills.setOrientation(LinearLayout.HORIZONTAL);
            pills.setPadding(0, dp(8), 0, 0);
            TextView count = dtext(countdown(next.startMs).toUpperCase(Locale.US),
                    15, Color.WHITE, true);
            count.setBackground(rounded(Retro.ORANGE, 16));
            count.setPadding(dp(14), dp(6), dp(14), dp(6));
            pills.addView(count);
            if (next.location != null && next.location.trim().length() > 0) {
                Button leave = secondaryButton("LEAVE BY ›");
                leave.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) { showLeaveBy(next); } });
                LinearLayout.LayoutParams llp =
                        new LinearLayout.LayoutParams(-2, dp(42));
                llp.setMargins(dp(10), 0, 0, 0);
                pills.addView(leave, llp);
            }
            rail.addView(pills);
        }
        rail.addView(divider());
        KeeganWork.Week week = KeeganWork.thisWeek(all,
                System.currentTimeMillis());
        // v2.12.1 (Matthew Dec 22 photo): split the cell evenly —
        // THIS PAY WEEK | HOURS PAID side by side. Paid = Sat-Fri
        // scheduled hours minus 1.0h unpaid lunch per shift.
        LinearLayout payRow = new LinearLayout(this);
        payRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout payCol = new LinearLayout(this);
        payCol.setOrientation(LinearLayout.VERTICAL);
        payCol.addView(eyebrow("THIS PAY WEEK",
                Color.rgb(0xFB, 0xBF, 0x24)));
        payCol.addView(dtext(KeeganWork.fmtHours(week.hours) + " hrs",
                30, Color.WHITE, true));
        payCol.addView(dtext(week.shifts
                + (week.shifts == 1 ? " shift" : " shifts"),
                15, Color.rgb(0xCB, 0xD5, 0xE1), false));
        payRow.addView(payCol, new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout paidCol = new LinearLayout(this);
        paidCol.setOrientation(LinearLayout.VERTICAL);
        paidCol.addView(eyebrow("HOURS PAID",
                Color.rgb(0xFB, 0xBF, 0x24)));
        paidCol.addView(dtext(KeeganWork.fmtHours(week.paidHours)
                + " hrs", 30, Color.WHITE, true));
        paidCol.addView(dtext("after 1h lunch/shift", 15,
                Color.rgb(0xCB, 0xD5, 0xE1), false));
        payRow.addView(paidCol,
                new LinearLayout.LayoutParams(0, -2, 1f));
        rail.addView(payRow);
        View spacer = new View(this);
        rail.addView(spacer, new LinearLayout.LayoutParams(-1, 0, 1f));
        Button add = primaryButton("+  ADD SHIFT");
        add.setTextSize(22);
        add.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                showAddShift(startOfDay(System.currentTimeMillis())); } });
        rail.addView(add, new LinearLayout.LayoutParams(-1, dp(72)));
        TextView hint = dtext("Tap any day in the Sat\u2013Fri strip to add by date.\n"
                + "Kelly gets the calendar invite.", 14,
                Color.rgb(0xCB, 0xD5, 0xE1), false);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(0, dp(10), 0, 0);
        rail.addView(hint);
        body.addView(rail, railLp);
        page.addView(body, new LinearLayout.LayoutParams(-1, 0, 1f));
    }

    // --- Futsal B ---
    private void renderDuetFutsal(LinearLayout page) {
        page.addView(duetHeader("DRAGONS FUTSAL", "Lochy  •  U12 Red  •  #4"));
        List<ICal.Event> upcoming = new ArrayList<ICal.Event>();
        long now = System.currentTimeMillis();
        for (ICal.Event e : futsalEvents())
            if (e.endMs > now) upcoming.add(e);
        Collections.sort(upcoming, new Comparator<ICal.Event>() {
            public int compare(ICal.Event a, ICal.Event b) {
                return Long.compare(a.startMs, b.startMs); } });
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout main = duetPanel(Retro.SURFACE);
        LinearLayout mainHead = new LinearLayout(this);
        mainHead.setOrientation(LinearLayout.HORIZONTAL);
        mainHead.addView(eyebrow("UPCOMING", Retro.ORANGE_DARK),
                new LinearLayout.LayoutParams(0, -2, 1f));
        mainHead.addView(dtext("Tap a location for LEAVE BY", 13,
                Retro.MUTED, false));
        main.addView(mainHead);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        if (upcoming.isEmpty())
            list.addView(dtext("No upcoming futsal on the calendar.",
                    18, Retro.MUTED, false));
        for (final ICal.Event e : upcoming) {
            boolean game = e.title.toLowerCase(Locale.US).contains(" vs")
                    || e.title.toLowerCase(Locale.US).contains("game");
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackground(cellBg(Retro.CREAM, Retro.LINE_GREY, 1));
            row.setPadding(dp(12), dp(10), dp(12), dp(10));
            LinearLayout dateBox = new LinearLayout(this);
            dateBox.setOrientation(LinearLayout.VERTICAL);
            dateBox.setGravity(Gravity.CENTER);
            dateBox.setBackground(rounded(game ? Retro.ORANGE_DEEP
                    : Retro.TEAL_DEEP, 12));
            dateBox.setPadding(dp(10), dp(6), dp(10), dp(6));
            dateBox.addView(dtext(new SimpleDateFormat("EEE", Locale.US)
                    .format(new Date(e.startMs)).toUpperCase(Locale.US),
                    13, Color.WHITE, true));
            dateBox.addView(dtext(new SimpleDateFormat("MMM d", Locale.US)
                    .format(new Date(e.startMs)), 16, Color.WHITE, true));
            row.addView(dateBox, new LinearLayout.LayoutParams(dp(96), -2));
            LinearLayout mid = new LinearLayout(this);
            mid.setOrientation(LinearLayout.VERTICAL);
            mid.setPadding(dp(16), 0, 0, 0);
            LinearLayout topRow = new LinearLayout(this);
            topRow.setOrientation(LinearLayout.HORIZONTAL);
            topRow.setGravity(Gravity.CENTER_VERTICAL);
            TextView badge = dtext(game ? "GAME" : "PRACTICE", 12,
                    Color.WHITE, true);
            badge.setBackground(rounded(game ? Retro.ORANGE_DEEP
                    : Retro.TEAL_DEEP, 12));
            badge.setPadding(dp(10), dp(3), dp(10), dp(3));
            topRow.addView(badge);
            TextView times = dtext("  " + timeRange(e), 20, Retro.INK, true);
            topRow.addView(times);
            mid.addView(topRow);
            TextView title = dtext(e.title, 19, Retro.INK, true);
            title.setSingleLine(true);
            title.setEllipsize(android.text.TextUtils.TruncateAt.END);
            mid.addView(title);
            if (e.location != null && e.location.trim().length() > 0)
                mid.addView(locationLink(e, 14, Retro.ORANGE_DARK, 34));
            row.addView(mid, new LinearLayout.LayoutParams(0, -2, 1f));
            LinearLayout.LayoutParams rlp =
                    new LinearLayout.LayoutParams(-1, -2);
            rlp.setMargins(0, dp(4), 0, dp(4));
            list.addView(row, rlp);
        }
        main.addView(panelScroll(list),
                new LinearLayout.LayoutParams(-1, 0, 1f));
        int games = 0;
        for (ICal.Event e : upcoming) {
            String t = e.title.toLowerCase(Locale.US);
            if (t.contains(" vs") || t.contains("game")) games++;
        }
        TextView foot = dtext("Season: " + games
                + (games == 1 ? " game" : " games") + " remaining on calendar",
                16, Retro.INK, true);
        foot.setBackground(rounded(Retro.ORANGE_SOFT, 12));
        foot.setPadding(dp(14), dp(10), dp(14), dp(10));
        main.addView(foot);
        body.addView(main, new LinearLayout.LayoutParams(0, -1, 1.9f));

        LinearLayout rail = duetPanel(Retro.TEAL_DEEP);
        LinearLayout.LayoutParams railLp =
                new LinearLayout.LayoutParams(0, -1, 1f);
        railLp.setMargins(dp(12), 0, 0, 0);
        rail.addView(eyebrow("NEXT UP", Color.rgb(0xFB, 0xBF, 0x24)));
        if (upcoming.isEmpty()) {
            rail.addView(dtext("Nothing scheduled", 28, Color.WHITE, true));
        } else {
            final ICal.Event next = upcoming.get(0);
            boolean game = next.title.toLowerCase(Locale.US).contains(" vs")
                    || next.title.toLowerCase(Locale.US).contains("game");
            rail.addView(dtext(game ? "Game" : "Practice", 34, Color.WHITE, true));
            long today = startOfDay(now);
            String rel = startOfDay(next.startMs) == today ? "Today"
                    : startOfDay(next.startMs) == today + 86400000L ? "Tomorrow"
                    : new SimpleDateFormat("EEEE", Locale.US)
                            .format(new Date(next.startMs));
            rail.addView(dtext(rel + "  •  "
                    + new SimpleDateFormat("EEE MMM d", Locale.US)
                            .format(new Date(next.startMs)),
                    17, Color.rgb(0xCC, 0xFB, 0xF1), false));
            TextView times = dtext(timeRange(next), 25, Color.WHITE, true);
            times.setPadding(0, dp(6), 0, 0);
            rail.addView(times);
            TextView title = dtext(next.title, 16,
                    Color.rgb(0xCC, 0xFB, 0xF1), false);
            title.setMaxLines(2);
            title.setEllipsize(android.text.TextUtils.TruncateAt.END);
            rail.addView(title);
            LinearLayout pills = new LinearLayout(this);
            pills.setOrientation(LinearLayout.HORIZONTAL);
            pills.setPadding(0, dp(12), 0, 0);
            TextView count = dtext(countdown(next.startMs).toUpperCase(Locale.US),
                    15, Color.WHITE, true);
            count.setBackground(rounded(Retro.ORANGE, 16));
            count.setPadding(dp(14), dp(6), dp(14), dp(6));
            pills.addView(count);
            if (next.location != null && next.location.trim().length() > 0) {
                Button leave = secondaryButton("LEAVE BY ›");
                leave.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) { showLeaveBy(next); } });
                LinearLayout.LayoutParams llp =
                        new LinearLayout.LayoutParams(-2, dp(44));
                llp.setMargins(dp(10), 0, 0, 0);
                pills.addView(leave, llp);
            }
            rail.addView(pills);
        }
        rail.addView(divider());
        rail.addView(eyebrow("KIT CHECK", Color.rgb(0xFB, 0xBF, 0x24)));
        String[] kit = {"Flat shoes", "Shin guards", "Named water bottle",
                "U12 Red jersey"};
        for (int i = 0; i < kit.length; i++) {
            final String key = "kit_" + i;
            final CheckBox cb = new CheckBox(this);
            cb.setText(kit[i]);
            // v2.9.1: 48dp rows starved the rail and clipped the
            // SportsYou button to an empty white bar.
            cb.setTextSize(17);
            cb.setTextColor(Color.WHITE);
            cb.setChecked(prefs.getBoolean(key, false));
            cb.setMinHeight(dp(40));
            cb.setMinimumHeight(dp(40));
            cb.setPadding(dp(4), 0, 0, 0);
            cb.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    prefs.edit().putBoolean(key, cb.isChecked()).apply(); } });
            rail.addView(cb);
        }
        View spacer = new View(this);
        rail.addView(spacer, new LinearLayout.LayoutParams(-1, 0, 1f));
        Button sportsYou = secondaryButton("SPORTSYOU  ›");
        sportsYou.setTextSize(18);
        sportsYou.setMinHeight(dp(56));
        sportsYou.setMinimumHeight(dp(56));
        sportsYou.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                try {
                    Intent launch = getPackageManager()
                            .getLaunchIntentForPackage("com.sportsyou.app");
                    if (launch != null) startActivity(launch);
                    else startActivity(new Intent(Intent.ACTION_VIEW,
                            android.net.Uri.parse("https://sportsyou.com")));
                } catch (Exception ex) {
                    toast("Couldn't open SportsYou: " + ex.getMessage());
                }
            } });
        rail.addView(sportsYou, new LinearLayout.LayoutParams(-1, dp(56)));
        body.addView(rail, railLp);
        page.addView(body, new LinearLayout.LayoutParams(-1, 0, 1f));
    }

    // --- Dinner + Shopping combined ---
    private void renderDuetDinnerShopping(LinearLayout page) {
        page.addView(duetHeader("DINNER + SHOPPING",
                "Week menu stays until you change it  •  "
                + (GoogleSheets.connected(this) ? "Sheet connected"
                        : "Sheet not connected")));
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.HORIZONTAL);

        LinearLayout dinnerPanel = duetPanel(Retro.SURFACE);
        LinearLayout dHead = new LinearLayout(this);
        dHead.setOrientation(LinearLayout.HORIZONTAL);
        dHead.setGravity(Gravity.CENTER_VERTICAL);
        dHead.addView(eyebrow("THIS WEEK", Retro.ORANGE_DARK),
                new LinearLayout.LayoutParams(0, -2, 1f));
        Button clearWeek = pillButton("CLEAR WEEK", false);
        clearWeek.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { confirmClearWeek(); } });
        dHead.addView(clearWeek);
        dinnerPanel.addView(dHead);
        int todayIdx = (Calendar.getInstance().get(Calendar.DAY_OF_WEEK) + 5) % 7;
        long monday = startOfDay(System.currentTimeMillis())
                - todayIdx * 86400000L;
        boolean showDemo = dinnerNeverSaved() && !GoogleSheets.connected(this);
        for (int i = 0; i < 7; i++) {
            final int idx = i;
            boolean isToday = i == todayIdx;
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            GradientDrawable bg = rounded(isToday ? Retro.ORANGE_SOFT
                    : Retro.CREAM, 14);
            bg.setStroke(dp(isToday ? 2 : 1),
                    isToday ? Retro.ORANGE : Retro.LINE_GREY);
            row.setBackground(bg);
            row.setPadding(dp(10), dp(6), dp(10), dp(6));
            Calendar dc = Calendar.getInstance();
            dc.setTimeInMillis(monday + i * 86400000L);
            LinearLayout dateBox = new LinearLayout(this);
            dateBox.setOrientation(LinearLayout.VERTICAL);
            dateBox.setGravity(Gravity.CENTER);
            dateBox.setBackground(rounded(isToday ? Retro.ORANGE
                    : Retro.PANEL_DARK, 10));
            dateBox.setPadding(dp(8), dp(4), dp(8), dp(4));
            dateBox.addView(dtext(DAYS[i].toUpperCase(Locale.US), 12,
                    Color.WHITE, true));
            dateBox.addView(dtext(String.valueOf(dc.get(Calendar.DAY_OF_MONTH)),
                    18, isToday ? Color.WHITE
                            : Color.rgb(0xFB, 0xBF, 0x24), true));
            row.addView(dateBox, new LinearLayout.LayoutParams(dp(72), -2));
            LinearLayout mid = new LinearLayout(this);
            mid.setOrientation(LinearLayout.VERTICAL);
            mid.setPadding(dp(14), 0, dp(8), 0);
            boolean demo = showDemo && i == 4;
            List<DinnerLink.Item> items = demo
                    ? DinnerLink.demoEntries() : dinnerEntriesLocal(i);
            if (items.isEmpty()) {
                mid.addView(dtext("— not planned yet —", 17, Retro.MUTED, false));
            } else {
                for (final DinnerLink.Item item : items) {
                    TextView t = dtext(DinnerLink.displayText(item)
                            + (item.hasRecipe() && !demo ? "  › recipe" : ""),
                            18, Retro.INK, true);
                    t.setSingleLine(true);
                    t.setEllipsize(android.text.TextUtils.TruncateAt.END);
                    if (item.hasRecipe() && !demo) {
                        final String rid = item.recipeId;
                        t.setTextColor(Retro.ORANGE_DARK);
                        t.setOnClickListener(new View.OnClickListener() {
                            public void onClick(View v) {
                                launchRecipeBox(rid); } });
                    }
                    mid.addView(t);
                }
            }
            String notes = demo ? "" : dinnerNotesLocal(i);
            if (notes.length() > 0) {
                TextView n = dtext("Note: " + notes, 14, Retro.ORANGE_DARK, false);
                n.setTypeface(Typeface.create(Retro.BODY, Typeface.ITALIC));
                n.setSingleLine(true);
                n.setEllipsize(android.text.TextUtils.TruncateAt.END);
                mid.addView(n);
            }
            row.addView(mid, new LinearLayout.LayoutParams(0, -2, 1f));
            Button edit = pillButton("EDIT", false);
            edit.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { editDinner(idx); } });
            row.addView(edit);
            Button notesBtn = pillButton("NOTES", notes.length() > 0);
            notesBtn.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { editDinnerNotes(idx); } });
            LinearLayout.LayoutParams nlp =
                    new LinearLayout.LayoutParams(-2, -2);
            nlp.setMargins(dp(8), 0, 0, 0);
            row.addView(notesBtn, nlp);
            LinearLayout.LayoutParams rlp =
                    new LinearLayout.LayoutParams(-1, 0, 1f);
            rlp.setMargins(0, dp(3), 0, dp(3));
            dinnerPanel.addView(row, rlp);
        }
        body.addView(dinnerPanel, new LinearLayout.LayoutParams(0, -1, 1.55f));

        LinearLayout shopPanel = duetPanel(Retro.SURFACE);
        LinearLayout.LayoutParams shopLp =
                new LinearLayout.LayoutParams(0, -1, 1f);
        shopLp.setMargins(dp(12), 0, 0, 0);
        int doneCount = 0;
        for (GoogleSheets.Item it : shopItems) if (it.done) doneCount++;
        LinearLayout sHead = new LinearLayout(this);
        sHead.setOrientation(LinearLayout.HORIZONTAL);
        sHead.addView(eyebrow("SHOPPING", Retro.ORANGE_DARK),
                new LinearLayout.LayoutParams(0, -2, 1f));
        sHead.addView(dtext(doneCount + " of " + shopItems.size(), 15,
                Retro.MUTED, true));
        shopPanel.addView(sHead);
        // progress bar
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setBackground(rounded(Retro.ORANGE_SOFT, 8));
        float frac = shopItems.isEmpty() ? 0f
                : (float) doneCount / shopItems.size();
        View fillBar = new View(this);
        fillBar.setBackground(rounded(Retro.TEAL_DEEP, 8));
        bar.addView(fillBar, new LinearLayout.LayoutParams(0, dp(12),
                Math.max(0.001f, frac)));
        bar.addView(new View(this), new LinearLayout.LayoutParams(0, dp(12),
                Math.max(0.001f, 1f - frac)));
        LinearLayout.LayoutParams barLp =
                new LinearLayout.LayoutParams(-1, -2);
        barLp.setMargins(0, dp(4), 0, dp(8));
        shopPanel.addView(bar, barLp);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, 0, 0, dp(14));
        list.setClipToPadding(false);
        if (!shopLoaded && GoogleSheets.connected(this))
            list.addView(dtext("Loading…", 17, Retro.MUTED, false));
        else if (shopItems.isEmpty())
            list.addView(dtext("List is empty — add the first item below.",
                    17, Retro.MUTED, false));
        for (final GoogleSheets.Item it : shopItems) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(dp(48));
            row.setBackground(pressable(rounded(Color.TRANSPARENT, 12), 12,
                    Color.argb(36, 249, 115, 22)));
            TextView box = dtext(it.done ? "☑" : "☐", 25,
                    it.done ? Retro.TEAL_DEEP : Retro.MUTED, false);
            box.setGravity(Gravity.CENTER);
            row.addView(box, new LinearLayout.LayoutParams(dp(42), -2));
            // v2.9.1: drop "(Recipe Box)" tag + collapse (( )) so
            // the ingredient itself stops truncating.
            TextView label = dtext(Duet.cleanShopTitle(it.title)
                    + Duet.shopSuffix(it.addedBy), 18,
                    it.done ? Retro.FADED : Retro.INK, false);
            label.setSingleLine(true);
            label.setEllipsize(android.text.TextUtils.TruncateAt.END);
            if (it.done) label.setPaintFlags(label.getPaintFlags()
                    | Paint.STRIKE_THRU_TEXT_FLAG);
            row.addView(label, new LinearLayout.LayoutParams(0, -2, 1f));
            row.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { toggleShopItem(it); } });
            list.addView(row);
        }
        shopPanel.addView(panelScroll(list),
                new LinearLayout.LayoutParams(-1, 0, 1f));
        LinearLayout addRow = new LinearLayout(this);
        addRow.setOrientation(LinearLayout.HORIZONTAL);
        final EditText input = new EditText(this);
        input.setHint("Add an item…");
        input.setTextSize(18);
        styleField(input);
        addRow.addView(input, new LinearLayout.LayoutParams(0, dp(56), 1f));
        Button add = primaryButton("+");
        add.setTextSize(24);
        add.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                String val = input.getText().toString().trim();
                if (val.length() == 0) return;
                input.setText("");
                addShopItem(val);
            } });
        LinearLayout.LayoutParams alp =
                new LinearLayout.LayoutParams(dp(72), dp(56));
        alp.setMargins(dp(8), 0, 0, 0);
        addRow.addView(add, alp);
        shopPanel.addView(addRow);
        Button clear = primaryButton("CLEAR CHECKED");
        clear.setTextSize(18);
        clear.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { clearShop(); } });
        LinearLayout.LayoutParams clp =
                new LinearLayout.LayoutParams(-1, dp(60));
        clp.setMargins(0, dp(10), 0, 0);
        shopPanel.addView(clear, clp);
        body.addView(shopPanel, shopLp);
        page.addView(body, new LinearLayout.LayoutParams(-1, 0, 1f));
    }

    // --- Weather + Sports B ---
    private void renderDuetWeather(LinearLayout page) {
        page.addView(duetHeader("WEATHER + SPORTS",
                "Backyard station first  •  Pittsburgh teams by season"));
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.HORIZONTAL);

        LinearLayout wx = duetPanel(Retro.PANEL_DARK);
        wx.addView(eyebrow("BACKYARD NOW", Color.rgb(0xFB, 0xBF, 0x24)));
        if (station != null && station.hasData()) {
            Ambient.Station st = station;
            LinearLayout top = new LinearLayout(this);
            top.setOrientation(LinearLayout.HORIZONTAL);
            top.setGravity(Gravity.CENTER_VERTICAL);
            top.addView(dtext(Math.round(st.tempF) + "°", 84, Color.WHITE, true));
            LinearLayout sub = new LinearLayout(this);
            sub.setOrientation(LinearLayout.VERTICAL);
            sub.setPadding(dp(14), 0, 0, 0);
            sub.addView(dtext("Feels like " + Ambient.fmt(st.feelsLike, "°F")
                    + "  •  Dew point " + Ambient.fmt(st.dewPoint, "°F"),
                    17, Color.WHITE, false));
            sub.addView(dtext("Indoor " + Ambient.fmt(st.tempInF, "°F")
                    + " / " + Ambient.fmt(st.humidityIn, "%")
                    + (stationUpdatedMs > 0 ? "  •  Updated "
                            + new SimpleDateFormat("h:mm a", Locale.US)
                                    .format(new Date(stationUpdatedMs)) : ""),
                    15, Color.rgb(0xCB, 0xD5, 0xE1), false));
            top.addView(sub, new LinearLayout.LayoutParams(0, -2, 1f));
            wx.addView(top);
            String wind = Ambient.compass(st.windDir);
            wind = (wind.length() > 0 ? wind + " " : "")
                    + Ambient.fmt(st.windMph, " mph");
            String[][] metrics = {
                {"HUMIDITY", Ambient.fmt(st.humidity, "%")},
                {"WIND", wind},
                {"GUST", Ambient.fmt(st.gustMph, " mph")},
                {"RAIN TODAY", Ambient.fmt2(st.rainDaily, " in")},
                {"PRESSURE", Ambient.fmt2(st.pressureIn, " in") + pressureTrend()},
                {"UV INDEX", Ambient.fmt(st.uv, "")},
                {"SOLAR", Ambient.fmt(st.solar, " W/m²")},
                {"RAIN RATE", Ambient.fmt2(st.rainHourly, " in/hr")},
            };
            for (int r = 0; r < 4; r++) {
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                for (int i = 0; i < 2; i++) {
                    LinearLayout cell = new LinearLayout(this);
                    cell.setOrientation(LinearLayout.VERTICAL);
                    cell.setBackground(rounded(Color.rgb(0x14, 0x50, 0x5A), 12));
                    cell.setPadding(dp(14), dp(8), dp(14), dp(8));
                    cell.addView(eyebrow(metrics[r * 2 + i][0],
                            Color.rgb(0xFB, 0xBF, 0x24)));
                    TextView v = dtext(metrics[r * 2 + i][1], 21,
                            Color.WHITE, true);
                    v.setSingleLine(true);
                    v.setEllipsize(android.text.TextUtils.TruncateAt.END);
                    cell.addView(v);
                    LinearLayout.LayoutParams lp =
                            new LinearLayout.LayoutParams(0, -1, 1f);
                    lp.setMargins(dp(3), dp(3), dp(3), dp(3));
                    row.addView(cell, lp);
                }
                wx.addView(row, new LinearLayout.LayoutParams(-1, 0, 1f));
            }
        } else {
            wx.addView(dtext(ambientConfigured()
                    ? (stationError.length() > 0
                            ? "Station unavailable: " + stationError
                            : "Contacting your station…")
                    : "Connect your Ambient Weather station in ⚙ Settings.",
                    19, Color.WHITE, true));
            View sp = new View(this);
            wx.addView(sp, new LinearLayout.LayoutParams(-1, 0, 1f));
        }
        // Forecast strip
        wx.addView(eyebrow("NEXT DAYS", Color.rgb(0xFB, 0xBF, 0x24)));
        LinearLayout fc = new LinearLayout(this);
        fc.setOrientation(LinearLayout.HORIZONTAL);
        try {
            JSONObject daily = weather.getJSONObject("daily");
            JSONArray hi = daily.getJSONArray("temperature_2m_max");
            JSONArray lo = daily.getJSONArray("temperature_2m_min");
            JSONArray codes = daily.getJSONArray("weather_code");
            JSONArray times = daily.getJSONArray("time");
            SimpleDateFormat in = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
            SimpleDateFormat out = new SimpleDateFormat("EEE", Locale.US);
            for (int i = 0; i < Math.min(5, times.length()); i++) {
                LinearLayout cell = new LinearLayout(this);
                cell.setOrientation(LinearLayout.VERTICAL);
                cell.setGravity(Gravity.CENTER);
                cell.setBackground(rounded(Color.WHITE, 12));
                cell.setPadding(dp(4), dp(8), dp(4), dp(8));
                cell.addView(dtext(out.format(in.parse(times.getString(i)))
                        .toUpperCase(Locale.US), 13, Retro.MUTED, true));
                TextView desc = dtext(Duet.shortWx(wxDesc(codes.optInt(i, -1))), 12,
                        Retro.ORANGE_DARK, true);
                desc.setSingleLine(true);
                desc.setEllipsize(android.text.TextUtils.TruncateAt.END);
                cell.addView(desc);
                cell.addView(dtext(Math.round(hi.getDouble(i)) + "°/"
                        + Math.round(lo.getDouble(i)) + "°", 16,
                        Retro.INK, true));
                LinearLayout.LayoutParams lp =
                        new LinearLayout.LayoutParams(0, -2, 1f);
                lp.setMargins(dp(3), dp(4), dp(3), 0);
                fc.addView(cell, lp);
            }
        } catch (Exception e) {
            fc.addView(dtext("Forecast unavailable", 16,
                    Color.rgb(0xCB, 0xD5, 0xE1), false));
        }
        wx.addView(fc);
        body.addView(wx, new LinearLayout.LayoutParams(0, -1, 1f));

        // Team cards: active full, offseason strip
        LinearLayout teams = new LinearLayout(this);
        teams.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams teamsLp =
                new LinearLayout.LayoutParams(0, -1, 1.45f);
        teamsLp.setMargins(dp(12), 0, 0, 0);
        List<Sports.Team> sorted = new ArrayList<Sports.Team>(sportsTeams);
        Collections.sort(sorted, new Comparator<Sports.Team>() {
            public int compare(Sports.Team a, Sports.Team b) {
                int d = Integer.compare(b.state, a.state);
                return d != 0 ? d : Integer.compare(a.order, b.order);
            } });
        for (Sports.Team t : sorted) {
            boolean full = Duet.fullCard(t.state);
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            GradientDrawable bg = rounded(full ? Color.rgb(0x11, 0x11, 0x11)
                    : Retro.CREAM, 18);
            bg.setStroke(dp(t.state == Duet.LIVE ? 4 : 2),
                    Color.rgb(0xFB, 0xBF, 0x24));
            card.setBackground(bg);
            card.setElevation(dp(3));
            card.setPadding(dp(18), dp(12), dp(18), dp(12));
            LinearLayout headRow = new LinearLayout(this);
            headRow.setOrientation(LinearLayout.HORIZONTAL);
            headRow.setGravity(Gravity.CENTER_VERTICAL);
            TextView badge = dtext("PIT", full ? 20 : 16,
                    full ? Color.BLACK : Retro.MUTED, true);
            badge.setGravity(Gravity.CENTER);
            GradientDrawable badgeBg = rounded(full
                    ? Color.rgb(0xFB, 0xBF, 0x24) : Retro.LINE_GREY, 40);
            badge.setBackground(badgeBg);
            headRow.addView(badge, new LinearLayout.LayoutParams(
                    dp(full ? 72 : 56), dp(full ? 72 : 56)));
            LinearLayout nameCol = new LinearLayout(this);
            nameCol.setOrientation(LinearLayout.VERTICAL);
            nameCol.setPadding(dp(16), 0, 0, 0);
            nameCol.addView(dtext(t.name.toUpperCase(Locale.US),
                    full ? 30 : 22, full ? Color.WHITE : Retro.MUTED, true));
            TextView subLine = dtext(t.league + "  •  " + t.division, 14,
                    full ? Color.rgb(0xCB, 0xD5, 0xE1) : Retro.MUTED, false);
            subLine.setSingleLine(true);
            subLine.setEllipsize(android.text.TextUtils.TruncateAt.END);
            nameCol.addView(subLine);
            headRow.addView(nameCol, new LinearLayout.LayoutParams(0, -2, 1f));
            LinearLayout recCol = new LinearLayout(this);
            recCol.setOrientation(LinearLayout.VERTICAL);
            recCol.setGravity(Gravity.RIGHT);
            TextView rec = dtext(t.record.length() > 0 ? t.record : "—",
                    full ? 28 : 20, full ? Color.rgb(0xFB, 0xBF, 0x24)
                            : Retro.MUTED, true);
            rec.setGravity(Gravity.RIGHT);
            recCol.addView(rec);
            TextView state = dtext(Duet.stateLabel(t.state), 13,
                    t.state == Duet.OFFSEASON ? Retro.MUTED : Color.BLACK, true);
            state.setBackground(rounded(t.state == Duet.OFFSEASON
                    ? Retro.LINE_GREY : Color.rgb(0xFB, 0xBF, 0x24), 14));
            state.setPadding(dp(12), dp(4), dp(12), dp(4));
            recCol.addView(state);
            headRow.addView(recCol);
            card.addView(headRow);
            if (full) {
                if (t.state == Duet.LIVE && t.liveLine.length() > 0) {
                    TextView live = dtext(t.liveLine, 30,
                            Color.rgb(0xFB, 0xBF, 0x24), true);
                    live.setPadding(0, dp(8), 0, 0);
                    card.addView(live);
                }
                card.addView(teamLine("NEXT", t.nextLine));
                card.addView(teamLine("LAST", t.lastLine));
                if (t.watchLine.length() > 0)
                    card.addView(teamLine("WATCH", t.watchLine));
            } else {
                card.addView(teamLineDim("RETURNS",
                        t.nextLine.length() > 0 ? t.nextLine
                                : "Schedule not posted yet"));
            }
            LinearLayout.LayoutParams clp =
                    new LinearLayout.LayoutParams(-1, 0, full ? 1f : 0.42f);
            clp.setMargins(0, dp(5), 0, dp(5));
            teams.addView(card, clp);
        }
        body.addView(teams, teamsLp);
        page.addView(body, new LinearLayout.LayoutParams(-1, 0, 1f));
    }

    private LinearLayout teamLine(String label, String value) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(6), 0, 0);
        row.addView(dtext(label, 14, Color.rgb(0xFB, 0xBF, 0x24), true),
                new LinearLayout.LayoutParams(dp(78), -2));
        TextView v = dtext(value.length() > 0 ? value : "—", 18,
                Color.WHITE, true);
        v.setSingleLine(true);
        v.setEllipsize(android.text.TextUtils.TruncateAt.END);
        row.addView(v, new LinearLayout.LayoutParams(0, -2, 1f));
        return row;
    }

    private LinearLayout teamLineDim(String label, String value) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(6), 0, 0);
        row.addView(dtext(label, 14, Retro.MUTED, true),
                new LinearLayout.LayoutParams(dp(78), -2));
        TextView v = dtext(value, 17, Retro.MUTED, true);
        v.setSingleLine(true);
        v.setEllipsize(android.text.TextUtils.TruncateAt.END);
        row.addView(v, new LinearLayout.LayoutParams(0, -2, 1f));
        return row;
    }


    // ---------- settings ----------

    private EditText field(LinearLayout parent, String label, String value,
                           String hint, boolean password) {
        // Label quieter than the section title (was teal 16 bold
        // shouting over ink 18 titles); field gets a visible border.
        TextView lab = text(label, 15, Retro.CHOC, true);
        lab.setPadding(0, dp(6), 0, dp(2));
        parent.addView(lab);
        EditText e = new EditText(this);
        e.setText(value);
        e.setHint(hint);
        e.setTextSize(17);
        e.setSingleLine(true);
        styleField(e);
        if (password) e.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, dp(2), 0, dp(10));
        parent.addView(e, lp);
        return e;
    }


    // ---------- screensaver settings (v2.11.0) ----------

    private interface PickerCallback { void picked(int index); }

    /** FridgeDialog list picker (style/timeout/range). */
    private void showListPicker(String title, String[] labels,
                                int selected,
                                final PickerCallback cb) {
        try {
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            ScrollView sv = new ScrollView(this);
            sv.setVerticalScrollBarEnabled(false);
            sv.addView(col);
            final FridgeDialog dlg = new FridgeDialog(title)
                    .view(sv).tall()
                    .button("CANCEL", BTN_TEXT, null);
            for (int i = 0; i < labels.length; i++) {
                final int idx = i;
                TextView row = dialogButton(
                        (i == selected ? "●  " : "○  ") + labels[i],
                        i == selected ? BTN_PRIMARY : BTN_SECONDARY);
                row.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
                row.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        dlg.dismiss();
                        try { cb.picked(idx); }
                        catch (Exception e) {
                            Logg.log("picker: " + e);
                            toast("Couldn't apply that choice");
                        }
                    }
                });
                LinearLayout.LayoutParams lp =
                        new LinearLayout.LayoutParams(-1, -2);
                lp.setMargins(0, dp(4), 0, dp(4));
                col.addView(row, lp);
            }
            dlg.show();
        } catch (Exception e) {
            Logg.log("showListPicker: " + e);
            toast("Couldn't open picker: " + e.getMessage());
        }
    }

    private Button saverRowButton(String label) {
        Button b = secondaryButton(label);
        LinearLayout.LayoutParams lp =
                new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, dp(4), 0, dp(4));
        b.setLayoutParams(lp);
        return b;
    }

    /** SCREENSAVER & PRESENCE card. Controls apply immediately
     *  (no SAVE needed); Duet-only controls gated on phones. */
    private LinearLayout buildSaverSettingsCard() {
        LinearLayout card = card();
        card.addView(sectionTitle("SCREENSAVER & PRESENCE"));
        if (!duet()) {
            card.addView(text("Presence screensaver runs on the "
                    + "fridge Duet profile only — open Settings "
                    + "there to set it up.", 15, Retro.FADED, false));
            return card;
        }
        card.addView(text("When nobody's in the kitchen, the hub "
                + "dims to a screensaver (ticker keeps crawling); "
                + "a face, movement, or tap wakes it instantly. "
                + "Camera analysis is on-device only — nothing is "
                + "recorded or sent anywhere.", 14, Retro.FADED,
                false));

        final CheckBox wake = new CheckBox(this);
        wake.setText("Wake on approach (front camera)");
        styleCheck(wake);
        wake.setChecked(wakeOnApproach());
        wake.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                try {
                    if (wake.isChecked()) {
                        if (checkSelfPermission(
                                Manifest.permission.CAMERA)
                                == PackageManager.PERMISSION_GRANTED) {
                            prefs.edit().putBoolean("saver_wake_on",
                                    true).apply();
                            lastPresenceMs = lastTouchMs =
                                    System.currentTimeMillis();
                            syncPresence();
                            toast("Wake on approach on");
                        } else {
                            wake.setChecked(false);
                            requestPermissions(new String[]{
                                    Manifest.permission.CAMERA},
                                    REQ_PRESENCE);
                        }
                    } else {
                        prefs.edit().putBoolean("saver_wake_on",
                                false).apply();
                        syncPresence();
                        toast("Wake on approach off");
                    }
                    render();
                } catch (Exception e) {
                    Logg.log("wake toggle: " + e);
                    toast("Couldn't change Wake on approach");
                }
            }
        });
        card.addView(wake);
        card.addView(text("Status: " + presenceStatus, 15,
                presenceStatus.startsWith("⚠")
                        ? Retro.RED_DEEP : Retro.TEAL_DEEP, true));

        Button styleBtn = saverRowButton("Screensaver style: "
                + Screensaver.styleLabel(saverStylePref()));
        styleBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                String[] labels =
                        new String[Screensaver.STYLES.length];
                int sel = 0;
                for (int i = 0; i < labels.length; i++) {
                    labels[i] = Screensaver.STYLES[i][1];
                    if (Screensaver.STYLES[i][0]
                            .equals(saverStylePref())) sel = i;
                }
                showListPicker("Screensaver style", labels, sel,
                        new PickerCallback() {
                    public void picked(int idx) {
                        prefs.edit().putString("saver_style",
                                Screensaver.STYLES[idx][0]).apply();
                        toast("Screensaver: "
                                + Screensaver.STYLES[idx][1]);
                        render();
                    }
                });
            }
        });
        card.addView(styleBtn);

        Button timeoutBtn = saverRowButton("Start after no one "
                + "seen for: " + Screensaver.cleanTimeoutMin(
                        prefs.getInt("saver_timeout_min", 2))
                + " min");
        timeoutBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                String[] labels =
                        new String[Screensaver.TIMEOUT_MIN.length];
                int sel = 1;
                for (int i = 0; i < labels.length; i++) {
                    labels[i] = Screensaver.TIMEOUT_MIN[i]
                            + (Screensaver.TIMEOUT_MIN[i] == 1
                                    ? " minute" : " minutes");
                    if (Screensaver.TIMEOUT_MIN[i]
                            == Screensaver.cleanTimeoutMin(prefs
                                    .getInt("saver_timeout_min", 2)))
                        sel = i;
                }
                showListPicker("Screensaver timeout", labels, sel,
                        new PickerCallback() {
                    public void picked(int idx) {
                        prefs.edit().putInt("saver_timeout_min",
                                Screensaver.TIMEOUT_MIN[idx]).apply();
                        lastPresenceMs = lastTouchMs =
                                System.currentTimeMillis();
                        render();
                    }
                });
            }
        });
        card.addView(timeoutBtn);

        Button rangeBtn = saverRowButton("Flight radar range: "
                + Screensaver.cleanRadarMiles(
                        prefs.getInt("saver_radar_miles", 100))
                + " miles");
        rangeBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                String[] labels =
                        new String[Screensaver.RADAR_MILES.length];
                int sel = 2;
                for (int i = 0; i < labels.length; i++) {
                    labels[i] = Screensaver.RADAR_MILES[i] + " miles";
                    if (Screensaver.RADAR_MILES[i]
                            == Screensaver.cleanRadarMiles(prefs
                                    .getInt("saver_radar_miles", 100)))
                        sel = i;
                }
                showListPicker("Flight radar range", labels, sel,
                        new PickerCallback() {
                    public void picked(int idx) {
                        prefs.edit().putInt("saver_radar_miles",
                                Screensaver.RADAR_MILES[idx]).apply();
                        lastRadarFetch = 0;
                        render();
                    }
                });
            }
        });
        card.addView(rangeBtn);

        final EditText saverLatF = field(card,
                "Radar / sky center latitude",
                prefs.getString("saver_lat",
                        prefs.getString("lat", "40.56")),
                "40.56", false);
        final EditText saverLonF = field(card,
                "Radar / sky center longitude",
                prefs.getString("saver_lon",
                        prefs.getString("lon", "-79.76")),
                "-79.76", false);
        Button centerBtn = saverRowButton("Save radar center");
        centerBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                try {
                    double la = Double.parseDouble(
                            saverLatF.getText().toString().trim());
                    double lo = Double.parseDouble(
                            saverLonF.getText().toString().trim());
                    if (la < -90 || la > 90 || lo < -180 || lo > 180)
                        throw new Exception("out of range");
                    prefs.edit()
                            .putString("saver_lat", String.valueOf(la))
                            .putString("saver_lon", String.valueOf(lo))
                            .apply();
                    lastRadarFetch = lastWxRadarFetch = 0;
                    toast("Radar center saved");
                } catch (Exception e) {
                    toast("Enter a valid latitude/longitude");
                }
            }
        });
        card.addView(centerBtn);

        card.addView(divider());
        card.addView(text("GAME MODE — when a Pittsburgh team is "
                + "live, the screensaver becomes a live game board "
                + "(score, clock, win %, latest plays), then "
                + "returns to your style at the final.",
                14, Retro.FADED, false));
        final CheckBox gameOn = new CheckBox(this);
        gameOn.setText("Game Mode override");
        styleCheck(gameOn);
        gameOn.setChecked(prefs.getBoolean("saver_game_on", true));
        gameOn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                prefs.edit().putBoolean("saver_game_on",
                        gameOn.isChecked()).apply();
                render();
            }
        });
        card.addView(gameOn);
        for (int i = 0; i < Screensaver.GAME_TEAMS.length; i++) {
            final String key = Screensaver.GAME_TEAMS[i][0];
            final CheckBox team = new CheckBox(this);
            team.setText("  " + Screensaver.GAME_TEAMS[i][1]
                    + " (" + Screensaver.GAME_TEAMS[i][2] + ")");
            styleCheck(team);
            team.setChecked(prefs.getBoolean(
                    "saver_game_" + key, true));
            team.setEnabled(gameOn.isChecked());
            team.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    prefs.edit().putBoolean("saver_game_" + key,
                            team.isChecked()).apply();
                }
            });
            card.addView(team);
        }

        Button preview = primaryButton("PREVIEW SCREENSAVER NOW");
        LinearLayout.LayoutParams plp =
                new LinearLayout.LayoutParams(-1, -2);
        plp.setMargins(0, dp(10), 0, dp(4));
        preview.setLayoutParams(plp);
        preview.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                toast("Tap anywhere to wake");
                showSaver(true);
            }
        });
        card.addView(preview);
        card.addView(text("Preview ignores presence — tap to "
                + "return. With Wake on approach on, walking away "
                + "for the timeout starts it for real.",
                14, Retro.FADED, false));
        return card;
    }

    private void renderSettings(LinearLayout page) {
        page.addView(pageTitle("SETTINGS"));

        LinearLayout cal = card();
        cal.addView(sectionTitle("CALENDAR & FAMILY"));
        cal.addView(text("Google Calendar on a computer → ⚙ Settings → your calendar → "
                + "“Integrate calendar” → copy “Secret address in iCal format”. "
                + "Treat it like a password. Up to 3 calendars.", 15, Retro.FADED, false));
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
                + "email stays on this tablet only.", 15, Retro.FADED, false));
        cal.addView(text("Keegan's Work tab shows events whose title or "
                + "location contains any of these words. Default is just "
                + "\"Walmart\" — his name alone would pull in dentist "
                + "appointments and everything else (v2.4.1 auto-fixed "
                + "the old \"Keegan, Walmart\" default). Prefix a word "
                + "with - to exclude it, e.g. \"Walmart, -dentist, "
                + "-ortho\". Shifts added on the fridge always show.",
                14, Retro.FADED, false));

        LinearLayout loc = card();
        loc.addView(sectionTitle("WEATHER LOCATION"));
        final EditText latF = field(loc, "Latitude", prefs.getString("lat", "40.56"),
                "40.56", false);
        final EditText lonF = field(loc, "Longitude", prefs.getString("lon", "-79.76"),
                "-79.76", false);

        LinearLayout drv = card();
        drv.addView(sectionTitle("DRIVE TIME / LEAVE BY"));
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
        Button clearDrive = secondaryButton("Clear drive-time cache");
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

        LinearLayout amb = card();
        amb.addView(sectionTitle("AMBIENT WEATHER STATION (backyard conditions)"));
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

        LinearLayout disp = card();
        disp.addView(sectionTitle("DISPLAY"));
        final CheckBox keepOn = new CheckBox(this);
        keepOn.setText("Keep screen on while Fridge Hub is open");
        styleCheck(keepOn);
        keepOn.setChecked(prefs.getBoolean("keep_on", true));
        disp.addView(keepOn);
        disp.addView(text("Layout: Auto uses the Duet one-screen profile "
                + "on a large landscape screen (the fridge) and the phone "
                + "layout elsewhere. Force Phone or Duet to override.",
                14, Retro.FADED, false));
        final String[] profileVals = {Duet.AUTO, Duet.PHONE, Duet.DUET};
        final String[] profileLabels = {"Auto", "Phone", "Duet"};
        final Button[] profileBtns = new Button[3];
        final String[] profileSel = {Duet.cleanPref(
                prefs.getString("layout_profile", Duet.AUTO))};
        LinearLayout profileRow = new LinearLayout(this);
        profileRow.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            Button b = secondaryButton(profileLabels[i]);
            b.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    profileSel[0] = profileVals[idx];
                    for (int k = 0; k < 3; k++) {
                        boolean sel = profileVals[k].equals(profileSel[0]);
                        profileBtns[k].setBackground(sel
                                ? pressable(primaryBg(14), 14,
                                        Color.argb(70, 255, 255, 255))
                                : pressable(cellBg(Retro.SURFACE,
                                        Retro.LINE_GREY, 1), 14,
                                        Color.argb(36, 249, 115, 22)));
                        profileBtns[k].setTextColor(sel
                                ? Color.WHITE : Retro.CHOC);
                    }
                } });
            profileBtns[i] = b;
            LinearLayout.LayoutParams plp =
                    new LinearLayout.LayoutParams(0, dp(56), 1f);
            plp.setMargins(dp(4), dp(4), dp(4), dp(4));
            profileRow.addView(b, plp);
        }
        // paint initial selection
        for (int k = 0; k < 3; k++) {
            boolean sel = profileVals[k].equals(profileSel[0]);
            profileBtns[k].setBackground(sel
                    ? pressable(primaryBg(14), 14,
                            Color.argb(70, 255, 255, 255))
                    : pressable(cellBg(Retro.SURFACE, Retro.LINE_GREY, 1),
                            14, Color.argb(36, 249, 115, 22)));
            profileBtns[k].setTextColor(sel ? Color.WHITE : Retro.CHOC);
        }
        disp.addView(profileRow);
        final CheckBox ticker = new CheckBox(this);
        ticker.setText("Bottom ticker on Duet (scores + headlines)");
        styleCheck(ticker);
        ticker.setChecked(prefs.getBoolean("ticker_on", true));
        disp.addView(ticker);
        final CheckBox dim = new CheckBox(this);
        dim.setText("Night dim (10 PM – 6 AM)");
        styleCheck(dim);
        dim.setChecked(prefs.getBoolean("night_dim", true));
        disp.addView(dim);
        // v2.11.0 settings regroup: DISPLAY, SCREENSAVER &
        // PRESENCE, CALENDAR & FAMILY, WEATHER (location +
        // station), DRIVE TIME, then SAVE, SYNC, ABOUT below.
        // Every pre-existing row is kept, only reordered.
        page.addView(disp);
        page.addView(buildSaverSettingsCard());
        page.addView(cal);
        page.addView(loc);
        page.addView(amb);
        page.addView(drv);

        Button save = primaryButton("SAVE SETTINGS");
        save.setTextSize(18);
        save.setMinHeight(dp(60));
        save.setMinimumHeight(dp(60));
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
                ed.putString("layout_profile", profileSel[0]);
                ed.putBoolean("night_dim", dim.isChecked());
                ed.putBoolean("ticker_on", ticker.isChecked());
                ed.apply();
                buildShell(); showTab(tab);
                applyKeepOn();
                applyDim();
                toast("Saved — refreshing");
                lastCalFetch = 0;
                refreshCalendar(true);
                refreshWeatherSports(false);
                refreshAmbient(true);
                refreshTicker(true);
            }
        });
        page.addView(save);

        // Shared Sheet via Apps Script web app (Shopping + Dinner)
        LinearLayout gt = card();
        gt.addView(sectionTitle("SYNC — SHARED GOOGLE SHEET (Shopping + Dinner)"));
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
        Button connect = primaryButton("CONNECT");
        connect.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                connectSheet(scriptUrlF.getText().toString(),
                        tokF.getText().toString());
            }
        });
        gtBtns.addView(connect, new LinearLayout.LayoutParams(0, -2, 1f));
        if (GoogleSheets.connected(this)
                || prefs.getString("script_token", "").trim().length() > 0) {
            Button disc = destructiveButton("DISCONNECT");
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
        setupUrlField = scriptUrlF;
        setupTokField = tokF;
        // v2.8.0: QR / paste setup sharing with Recipe Box + family
        // devices (shared payload spec in SetupCode).
        gt.addView(divider());
        gt.addView(sectionTitle("SET UP ANOTHER DEVICE (QR)"));
        final boolean canShare =
                prefs.getString("script_url", "").trim().length() > 0
                && prefs.getString("script_token", "").trim().length() > 0;
        gt.addView(text(canShare
                ? "SHARE SETUP shows a QR + copyable code so Recipe Box "
                  + "or another Fridge Hub can connect without retyping. "
                  + "For Fridge Hub it also carries calendars, weather "
                  + "location + station keys, and home address, so one "
                  + "set-up device provisions the rest. IMPORT SETUP "
                  + "pastes/scans a code from another family device, "
                  + "then fills, tests, and saves it here. The code is "
                  + "password-equivalent — family only."
                : "SHARE SETUP unlocks after you CONNECT above — it "
                  + "shares the saved /exec URL + token as a QR / code "
                  + "for Recipe Box or another Fridge Hub. IMPORT SETUP "
                  + "works now: paste/scan a code from another family "
                  + "device and it fills, tests, and saves here.",
                14, Retro.FADED, false));
        LinearLayout qrBtns = new LinearLayout(this);
        qrBtns.setOrientation(LinearLayout.HORIZONTAL);
        Button shareBtn = secondaryButton("SHARE SETUP");
        shareBtn.setEnabled(canShare);
        shareBtn.setAlpha(canShare ? 1f : 0.45f);
        shareBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showShareSetup(); }
        });
        qrBtns.addView(shareBtn, new LinearLayout.LayoutParams(0, -2, 1f));
        Button importBtn = secondaryButton("IMPORT SETUP");
        importBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showImportSetup(); }
        });
        LinearLayout.LayoutParams ilp =
                new LinearLayout.LayoutParams(0, -2, 1f);
        ilp.setMargins(dp(8), 0, 0, 0);
        qrBtns.addView(importBtn, ilp);
        gt.addView(qrBtns);
        page.addView(gt);

        LinearLayout about = card();
        about.addView(sectionTitle("ABOUT"));
        page.addView(about);
        Button export = secondaryButton("EXPORT LOG (for debugging)");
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

        Button github = secondaryButton(
                "VIEW ON GITHUB — github.com/Th1rdm4n/fridge-hub");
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
        TextView footer = text("Fridge Hub 2.12.2 • Duet • Calendar 15 min, "
                + "station 5 min, forecast/sports 30 min, ticker scores "
                + "1-5 min, headlines 15 min.", 15, Retro.FADED, false);
        footer.setGravity(Gravity.CENTER);
        footer.setPadding(0, dp(12), 0, 0);
        page.addView(footer);
        TextView qrNote = text("QR codes by ZXing (Apache License 2.0) "
                + "— see THIRD_PARTY_NOTICES.md in the repo.",
                13, Retro.FADED, false);
        qrNote.setGravity(Gravity.CENTER);
        page.addView(qrNote);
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

    // ---------- QR setup sharing (v2.8.0) ----------
    // Payload spec in SetupCode (shared with Recipe Box). A setup
    // code is password-equivalent: never log it, the URL, or token.

    private void showShareSetup() {
        try {
            String url = prefs.getString("script_url", "").trim();
            String token = prefs.getString("script_token", "").trim();
            if (url.length() == 0 || token.length() == 0) {
                toast("Connect the Sheet first — then SHARE SETUP "
                        + "can share it");
                return;
            }
            if (setupUrlField != null
                    && (!setupUrlField.getText().toString().trim().equals(url)
                        || !setupTokField.getText().toString().trim()
                                .equals(token))) {
                toast("Fields were edited — tap CONNECT first so the "
                        + "shared code matches what's saved and tested");
                return;
            }
            // v2.12.0: carry family config (calendars, weather,
            // Ambient keys, home address) so one set-up device
            // provisions the rest. Recipe Box ignores cfg.
            java.util.Map<String, String> cfg =
                    new java.util.LinkedHashMap<String, String>();
            for (String k : SetupCode.CFG_KEYS) {
                String v = k.equals("ha_poll_sec")
                        ? String.valueOf(prefs.getInt(k, 15))
                        : prefs.getString(k, "");
                if (v != null && v.trim().length() > 0)
                    cfg.put(k, v.trim());
            }
            final String code = SetupCode.encode(url, token, cfg);
            final int cfgCount = cfg.size();

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(0, dp(4), 0, dp(4));
            ImageView qr = new ImageView(this);
            qr.setImageBitmap(qrBitmap(code, 1024));
            qr.setBackgroundColor(Color.WHITE);
            qr.setPadding(dp(10), dp(10), dp(10), dp(10));
            qr.setContentDescription("Setup QR code");
            row.addView(qr, new LinearLayout.LayoutParams(dp(330), dp(330)));

            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setPadding(dp(18), 0, 0, 0);
            col.addView(text("⚠ Treat this like a password — family "
                    + "only. Anyone with this QR/code can read and "
                    + "change the shared shopping list, dinner menu, "
                    + "and recipes"
                    + (cfgCount > 0
                        ? ", and it also carries this device's "
                          + "calendar links, weather station keys, "
                          + "and home address (" + cfgCount
                          + " settings) so the other device sets "
                          + "itself up" : "")
                    + ". Don't post or screenshot it.",
                    16, Retro.RED_DEEP, true));
            col.addView(text("On the other device: Recipe Box or "
                    + "Fridge Hub → ⚙ Settings → IMPORT SETUP → scan "
                    + "this QR, or paste the code below. It fills, "
                    + "tests, and saves the connection there.",
                    15, Retro.FADED, false));
            if (!GoogleSheets.connected(this))
                col.addView(text("Note: this connection hasn't passed "
                        + "its test yet — CONNECT first if the other "
                        + "device fails to connect.",
                        15, Retro.RED_DEEP, true));
            TextView codeView = text(code, 14, Retro.INK, false);
            codeView.setTypeface(Retro.MONO);
            codeView.setTextIsSelectable(true);
            codeView.setPadding(dp(12), dp(10), dp(12), dp(10));
            GradientDrawable codeBg = rounded(Retro.SURFACE, 12);
            codeBg.setStroke(dp(1), Retro.LINE_GREY);
            codeView.setBackground(codeBg);
            ScrollView codeScroll = new ScrollView(this);
            codeScroll.addView(codeView);
            LinearLayout.LayoutParams cslp =
                    new LinearLayout.LayoutParams(-1, dp(120));
            cslp.setMargins(0, dp(10), 0, dp(10));
            col.addView(codeScroll, cslp);
            TextView copy = dialogButton("COPY CODE", BTN_PRIMARY);
            copy.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    try {
                        ClipboardManager cm = (ClipboardManager)
                                getSystemService(Context.CLIPBOARD_SERVICE);
                        cm.setPrimaryClip(ClipData.newPlainText(
                                "Fridge Hub setup code", code));
                        toast("Setup code copied — paste it only into "
                                + "family devices, then clear your "
                                + "clipboard");
                    } catch (Exception e) {
                        toast("Copy failed — long-press the code to "
                                + "select it instead");
                    }
                }
            });
            col.addView(copy);
            row.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));

            new FridgeDialog("SHARE SETUP — family only")
                    .view(row).widthFraction(0.94)
                    .button("CLOSE", BTN_PRIMARY, null)
                    .show();
        } catch (Exception e) {
            Logg.log("share setup failed: "
                    + QrScanActivity.detail(e));
            toast("Couldn't build the setup QR — check the Sheet "
                    + "connection in Settings");
        }
    }

    /** ZXing QR bitmap: black on white, quiet zone included. */
    private Bitmap qrBitmap(String contents, int size) throws Exception {
        java.util.Map<com.google.zxing.EncodeHintType, Object> hints =
                new java.util.EnumMap<com.google.zxing.EncodeHintType,
                        Object>(com.google.zxing.EncodeHintType.class);
        hints.put(com.google.zxing.EncodeHintType.CHARACTER_SET, "UTF-8");
        hints.put(com.google.zxing.EncodeHintType.ERROR_CORRECTION,
                com.google.zxing.qrcode.decoder.ErrorCorrectionLevel.M);
        hints.put(com.google.zxing.EncodeHintType.MARGIN, 2);
        com.google.zxing.common.BitMatrix m =
                new com.google.zxing.qrcode.QRCodeWriter().encode(
                        contents, com.google.zxing.BarcodeFormat.QR_CODE,
                        size, size, hints);
        int[] px = new int[size * size];
        for (int y = 0; y < size; y++)
            for (int x = 0; x < size; x++)
                px[y * size + x] = m.get(x, y) ? Color.BLACK : Color.WHITE;
        Bitmap bmp = Bitmap.createBitmap(size, size,
                Bitmap.Config.ARGB_8888);
        bmp.setPixels(px, 0, size, 0, 0, size, size);
        return bmp;
    }

    private void showImportSetup() {
        try {
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setPadding(0, dp(4), 0, dp(4));
            col.addView(text("Paste a setup code from Fridge Hub or "
                    + "Recipe Box (⚙ Settings → SHARE SETUP on a "
                    + "connected family device), or scan its QR. "
                    + "Import fills the URL + token, tests the "
                    + "connection, and saves. On the Duet the camera "
                    + "is awkward to aim — paste is the easy path here.",
                    15, Retro.FADED, false));
            final EditText paste = new EditText(this);
            paste.setHint(SetupCode.PREFIX + "…");
            paste.setTextSize(15);
            paste.setTypeface(Retro.MONO);
            paste.setMinLines(3);
            paste.setGravity(Gravity.TOP);
            styleField(paste);
            LinearLayout.LayoutParams plp =
                    new LinearLayout.LayoutParams(-1, -2);
            plp.setMargins(0, dp(10), 0, dp(6));
            col.addView(paste, plp);
            final TextView err = text("", 15, Retro.RED_DEEP, true);
            err.setVisibility(View.GONE);
            col.addView(err);
            // v2.8.2: single-line labels always; below 600dp the
            // buttons stack full-width (side by side wrapped
            // "IMPORT & TEST CONNECTION" mid-word on phones).
            boolean stacked =
                    Responsive.importButtonsStacked(widthDp());
            LinearLayout btns = new LinearLayout(this);
            btns.setOrientation(stacked
                    ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
            TextView scan = dialogButton("SCAN QR", BTN_SECONDARY);
            scan.setSingleLine(true);
            scan.setMinWidth(0);
            scan.setMinimumWidth(0);
            scan.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { startScanFlow(); }
            });
            btns.addView(scan, stacked
                    ? new LinearLayout.LayoutParams(-1, -2)
                    : new LinearLayout.LayoutParams(0, -2, 1f));
            TextView imp = dialogButton("IMPORT & TEST CONNECTION", BTN_PRIMARY);
            imp.setSingleLine(true);
            imp.setMinWidth(0);
            imp.setMinimumWidth(0);
            imp.setTextSize(15);
            imp.setLetterSpacing(0f);
            imp.setPadding(dp(10), dp(6), dp(10), dp(6));
            imp.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    try {
                        SetupCode.Payload p = SetupCode.decode(
                                paste.getText().toString());
                        if (importDialog != null) importDialog.dismiss();
                        applySetupPayload(p);
                    } catch (Exception e) {
                        err.setText(e.getMessage());
                        err.setVisibility(View.VISIBLE);
                    }
                }
            });
            LinearLayout.LayoutParams blp = stacked
                    ? new LinearLayout.LayoutParams(-1, -2)
                    : new LinearLayout.LayoutParams(0, -2, 1f);
            if (stacked) blp.setMargins(0, dp(8), 0, 0);
            else blp.setMargins(dp(8), 0, 0, 0);
            btns.addView(imp, blp);
            col.addView(btns);

            // v2.16.2: the paste field raises the IME; wrap the
            // column in a ScrollView like every other form dialog
            // so the shared FridgeDialog flexible-body sizing
            // applies (it was the one EditText dialog whose body
            // could not scroll at all, so the keyboard covered
            // its in-content actions and pushed CANCEL out too).
            ScrollView sv = new ScrollView(this);
            sv.setClipChildren(true);
            sv.setClipToPadding(true);
            sv.addView(col, new ScrollView.LayoutParams(-1, -2));
            importDialog = new FridgeDialog("IMPORT SETUP")
                    .view(sv)
                    .widthFraction(narrow() ? 0.92 : 0.8)
                    .button("CANCEL", BTN_TEXT, null);
            importDialog.show();
        } catch (Exception e) {
            Logg.log("import setup failed: "
                    + QrScanActivity.detail(e));
            toast("Couldn't open IMPORT SETUP");
        }
    }

    /** SCAN QR: permission first (here, as in Recipe Box), then the
     *  full-screen QrScanActivity for result. Denial/error/cancel all
     *  land back on the paste dialog — same result, no camera. */
    private void startScanFlow() {
        if (checkSelfPermission(Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED) {
            launchScanner();
        } else {
            requestPermissions(
                    new String[]{Manifest.permission.CAMERA}, REQ_CAMERA);
        }
    }

    private void launchScanner() {
        try {
            if (importDialog != null && importDialog.isShowing())
                importDialog.dismiss();
            startActivityForResult(
                    new Intent(this, QrScanActivity.class), REQ_SCAN);
        } catch (Exception e) {
            Logg.log("scan launch failed: " + QrScanActivity.detail(e));
            toast("Couldn't open the camera (" + QrScanActivity.detail(e)
                    + ") — paste the setup code instead");
            showImportSetup();
        }
    }

    @Override public void onRequestPermissionsResult(int requestCode,
            String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions,
                grantResults);
        boolean granted = grantResults.length > 0
                && grantResults[0] == PackageManager.PERMISSION_GRANTED;
        if (requestCode == REQ_PRESENCE) {
            if (granted) {
                prefs.edit().putBoolean("saver_wake_on", true).apply();
                lastPresenceMs = lastTouchMs =
                        System.currentTimeMillis();
                syncPresence();
                toast("Wake on approach on — walk away and back "
                        + "to test");
            } else {
                prefs.edit().putBoolean("saver_wake_on", false).apply();
                presenceStatus = "Camera permission denied";
                toast("Camera permission denied — Wake on approach "
                        + "stays off; tap still wakes");
            }
            if (tab == TAB_SET) render();
            return;
        }
        if (requestCode != REQ_CAMERA) return;
        if (granted) {
            launchScanner();
        } else if (haScanPending) {
            haScanPending = false;
            toast("Camera permission denied — paste the HA code "
                    + "in HA Settings instead");
        } else {
            toast("Camera permission denied — paste the setup code "
                    + "instead");
            if (importDialog == null || !importDialog.isShowing())
                showImportSetup();
        }
    }

    @Override protected void onActivityResult(int requestCode,
            int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_SCAN) return;
        String code = data == null ? null
                : data.getStringExtra(QrScanActivity.EXTRA_CODE);
        String error = data == null ? null
                : data.getStringExtra(QrScanActivity.EXTRA_ERROR);
        if (resultCode == RESULT_OK && code != null
                && SetupCode.looksLikeHaCode(code)) {
            haScanPending = false;
            try {
                SetupCode.HaPayload hp = SetupCode.decodeHa(code);
                prefs.edit().putString("ha_url", hp.url)
                        .putString("ha_token", hp.token)
                        .putInt("ha_poll_sec", hp.pollSec).apply();
                toast("HA setup imported");
                if (!haShowing) toggleHa();
                if (haView != null) haView.openSettings();
            } catch (Exception e) {
                toast(e.getMessage());
            }
            return;
        }
        if (haScanPending) {
            haScanPending = false;
            if (error != null) toast(error);
            if (!haShowing) toggleHa();
            if (haView != null) haView.openSettings();
            return;
        }
        if (resultCode == RESULT_OK && code != null) {
            try {
                applySetupPayload(SetupCode.decode(code));
            } catch (Exception e) {
                // Scanner only returns prefix-matching codes, so this
                // is a damaged code; message never echoes the payload.
                toast(e.getMessage() + " — paste the setup code instead");
                showImportSetup();
            }
        } else if (error != null) {
            toast(error);
            showImportSetup();
        } else {
            // Plain cancel: back to paste, no nagging toast.
            showImportSetup();
        }
    }

    /** Fill the Settings fields, then save + test via CONNECT flow.
     *  v2.12.0: cfg (calendars/weather/Ambient/home) is saved too
     *  and everything refreshes, so a fresh device comes up fully
     *  configured from one scan. */
    private void applySetupPayload(SetupCode.Payload p) {
        if (setupUrlField != null) setupUrlField.setText(p.url);
        if (setupTokField != null) setupTokField.setText(p.token);
        int n = 0;
        if (p.cfg != null && !p.cfg.isEmpty()) {
            SharedPreferences.Editor ed = prefs.edit();
            for (java.util.Map.Entry<String, String> e
                    : p.cfg.entrySet()) {
                if (e.getKey().equals("ha_poll_sec")) {
                    try {
                        ed.putInt(e.getKey(), Math.max(5, Math.min(300,
                                Integer.parseInt(e.getValue()))));
                    } catch (Exception ex) { }
                } else ed.putString(e.getKey(), e.getValue());
                n++;
            }
            ed.apply();
            lastCalFetch = 0;
            refreshCalendar(true);
            refreshWeatherSports(false);
            refreshAmbient(true);
        }
        toast(n > 0
                ? "Setup imported (" + n + " settings) — testing…"
                : "Setup imported — testing connection…");
        connectSheet(p.url, p.token);
    }
}
