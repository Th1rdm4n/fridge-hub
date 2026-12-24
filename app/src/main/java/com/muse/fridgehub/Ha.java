package com.muse.fridgehub;

import android.app.Activity;
import android.app.Dialog;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Home Assistant side (v2.13.0, Matthew authorized Dec 23 2026).
 * Locked design: breadcrumb nav (Home > Page, Home > Backyard >
 * Pub Shed), no Live pill, no dock. Bottom row: Lights, Climate,
 * EcoFlow, Printer, Weather, Settings (far right; no Devices tab).
 * REST only, LAN base URL + long-lived token from HA Settings page,
 * stored in app prefs only, never logged. No token = pages render
 * with -- values and an "Add HA token in Settings" state.
 */
public class Ha {
    // ---- verified entity ids (Dec 22-23, 2026) ----
    static final String SENSI = "climate.sensi_thermostat";
    static final String LIVING = "light.living_room_living_room_main_lights";
    static final String DINING = "light.kitchen_dining_room_dining_room_light";
    static final String LOCHLAN = "light.lochlan_s_bedroom_overhead_light";
    static final String KEEGAN = "light.keegan_s_bedroom_overhead_light";
    static final String GAME_F = "light.game_room_overhead_light_front";
    static final String GAME_R = "light.game_room_overhead_light_rear";
    static final String FAMILY = "light.family_room_keegan_side_table";
    static final String MACHINE_RGB = "light.ad5x_ifs_editor_de_color";
    static final String MACHINE_SW = "switch.ad5x_controles_luz_de_impresora";
    static final String FENCE_GARDEN = "switch.backyard_fence_lights_garden";
    static final String FENCE_POOL = "switch.backyard_fence_lights_pool";
    static final String FENCE_OVER = "switch.backyard_fence_lights_overhead";
    static final String POOL_TEMP = "sensor.backyard_pool_thermometer_temperature";
    static final String BAR1 = "switch.shed_bar_signs_1";
    static final String BAR2 = "switch.shed_bar_signs_2";
    static final String BAR_RGB = "light.shed_bar_wall_rbg_lights";
    static final String ECO = "utility_room_delta_3_classic_1351_";
    static final String WX = "backyard_forest_view_park_plan_";

    static int NAVY = Color.rgb(8, 24, 48);
    static int GLASS = Color.argb(178, 10, 26, 48);
    static int ACCENT = Color.rgb(64, 169, 255);
    static int WARM = Color.rgb(255, 176, 84);

    // ---- HA themes (Dec 23, 2026): plate set + card/glow tuning ----
    // Original stays default. Glow/card/leader coordinates never move;
    // only plate art, card styling and glow color/intensity change.
    static class Theme {
        final String id, name;
        final int card, stroke, text, sub, accent, warm, bar, leader;
        final int radius, strokeW, pillRadius, font; // font 0 sans 1 serif 2 mono
        final float glowScale;
        Theme(String id, String name, int card, int stroke, int text,
                int sub, int accent, int warm, int bar, int leader,
                int radius, int strokeW, int pillRadius, int font,
                float glowScale) {
            this.id=id; this.name=name; this.card=card; this.stroke=stroke;
            this.text=text; this.sub=sub; this.accent=accent; this.warm=warm;
            this.bar=bar; this.leader=leader; this.radius=radius;
            this.strokeW=strokeW; this.pillRadius=pillRadius; this.font=font;
            this.glowScale=glowScale;
        }
    }
    static final Theme[] THEMES = {
        new Theme("original","Original",
            Color.argb(178,10,26,48), Color.argb(90,255,255,255),
            Color.WHITE, Color.rgb(205,220,240), Color.rgb(64,169,255),
            Color.rgb(255,176,84), Color.argb(222,8,24,48),
            Color.rgb(140,220,255), 18,1,22,0,1.0f),
        new Theme("frank_miller","Frank Miller",
            Color.argb(238,250,250,246), Color.BLACK,
            Color.BLACK, Color.rgb(70,70,70), Color.rgb(200,20,30),
            Color.WHITE, Color.argb(235,250,250,246),
            Color.rgb(200,20,30), 2,3,2,0,1.25f),
        new Theme("dr_seuss","Dr Seuss",
            Color.argb(242,252,246,224), Color.rgb(30,30,30),
            Color.rgb(30,30,30), Color.rgb(90,80,70), Color.rgb(0,140,150),
            Color.rgb(255,170,80), Color.argb(238,252,246,224),
            Color.rgb(0,140,150), 14,2,14,1,0.7f),
        new Theme("minecraft","Minecraft",
            Color.argb(228,52,52,52), Color.BLACK,
            Color.WHITE, Color.rgb(200,200,200), Color.rgb(85,200,85),
            Color.rgb(255,220,80), Color.argb(235,35,35,35),
            Color.rgb(85,230,85), 0,3,0,2,0.9f),
        new Theme("christmas","Christmas",
            Color.argb(215,18,58,38), Color.rgb(212,175,55),
            Color.rgb(255,248,230), Color.rgb(230,215,180),
            Color.rgb(212,175,55), Color.rgb(255,205,110),
            Color.argb(232,96,18,28), Color.rgb(255,215,120),
            16,2,16,1,1.1f),
        new Theme("fortnite","Fortnite",
            Color.argb(218,42,36,110), Color.rgb(80,220,255),
            Color.WHITE, Color.rgb(215,225,255), Color.rgb(255,210,40),
            Color.rgb(255,150,60), Color.argb(232,30,26,86),
            Color.rgb(80,220,255), 20,2,20,0,1.0f),
        new Theme("silkscreen","Silkscreen",
            Color.argb(242,248,240,218), Color.rgb(35,35,40),
            Color.rgb(35,35,40), Color.rgb(100,95,85), Color.rgb(0,130,140),
            Color.rgb(235,110,60), Color.argb(238,248,240,218),
            Color.rgb(205,60,50), 4,2,4,0,0.8f),
        new Theme("fallout","Fallout",
            Color.argb(222,6,22,10), Color.rgb(60,255,120),
            Color.rgb(120,255,160), Color.rgb(70,190,105),
            Color.rgb(60,255,120), Color.rgb(90,255,140),
            Color.argb(238,4,16,8), Color.rgb(60,255,120),
            6,2,6,2,1.0f),
        new Theme("giger","H.R. Giger",
            Color.argb(222,28,26,22), Color.rgb(190,180,155),
            Color.rgb(232,224,200), Color.rgb(175,165,140),
            Color.rgb(200,190,160), Color.rgb(215,200,165),
            Color.argb(238,16,15,13), Color.rgb(205,195,165),
            10,2,10,1,0.6f),
        new Theme("borderlands","Borderlands",
            Color.argb(228,18,42,50), Color.BLACK,
            Color.WHITE, Color.rgb(210,235,240), Color.rgb(255,140,30),
            Color.rgb(255,160,50), Color.argb(238,14,34,42),
            Color.rgb(255,150,40), 8,4,8,0,1.15f),
    };
    static Theme theme = THEMES[0];
    static void applyTheme(String id) {
        theme = THEMES[0];
        for (Theme t : THEMES) if (t.id.equals(id)) theme = t;
        GLASS = theme.card; ACCENT = theme.accent; WARM = theme.warm;
        NAVY = theme.bar;
    }

    public interface Host { void exitHa(); void scanHaQr(); }

    public static class HaView extends FrameLayout {
        private final Activity act;
        private final SharedPreferences prefs;
        private final Host host;
        private final Handler handler = new Handler();
        private String page = "Home";
        private String lightsFilter = "All";
        private Map<String, JSONObject> states =
                new HashMap<String, JSONObject>();
        private String status = "";
        private boolean interacting = false;
        private boolean polling = false;
        private long lastPoll = 0;
        private BgFrame bg;
        private FrameLayout overlay;
        private Stage stage;
        private LeaderView leaders;

        public HaView(Activity a, SharedPreferences p, Host h) {
            super(a);
            act = a; prefs = p; host = h;
            applyTheme(p.getString("ha_theme", "christmas")); // first-run default: Christmas (Dec 23, welcoming); picker switches anytime
            setBackgroundColor(NAVY);
            // v2.14.1: hidden side must swallow every touch. Without
            // this, taps on non-clickable cards/plate fell through to
            // the Fridge Hub tab bar underneath (Printer card ->
            // Dinner/Shopping, Matthew Dec 23 photo report).
            setClickable(true);
            setFocusable(true);
            bg = new BgFrame(a);
            addView(bg, new LayoutParams(-1, -1));
            overlay = new FrameLayout(a);
            overlay.setClickable(true);
            addView(overlay, new LayoutParams(-1, -1));
            render();
            startPolling();
        }

        // ---------- config ----------
        private String baseUrl() {
            String u = prefs.getString("ha_url", "http://10.0.0.156");
            if (u == null) u = "http://10.0.0.156";
            u = u.trim();
            while (u.endsWith("/")) u = u.substring(0, u.length() - 1);
            return u;
        }
        private String token() {
            String t = prefs.getString("ha_token", "");
            return t == null ? "" : t.trim();
        }
        private int pollSec() {
            int s = 15;
            try { s = prefs.getInt("ha_poll_sec", 15); }
            catch (ClassCastException e) {
                try { s = Integer.parseInt(
                        prefs.getString("ha_poll_sec", "15")); }
                catch (Exception e2) { s = 15; }
            }
            return s < 5 ? 5 : (s > 300 ? 300 : s);
        }
        private int dp(int v) {
            return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
        }
        private boolean portrait() {
            return getResources().getDisplayMetrics().widthPixels
                    < getResources().getDisplayMetrics().heightPixels;
        }

        // ---------- HA REST ----------
        private String http(String method, String path, String body)
                throws Exception {
            HttpURLConnection c = (HttpURLConnection)
                    new URL(baseUrl() + path).openConnection();
            c.setConnectTimeout(6000);
            c.setReadTimeout(8000);
            c.setRequestMethod(method);
            c.setRequestProperty("Authorization", "Bearer " + token());
            c.setRequestProperty("Content-Type", "application/json");
            if (body != null) {
                c.setDoOutput(true);
                OutputStream os = c.getOutputStream();
                os.write(body.getBytes("UTF-8"));
                os.close();
            }
            int code = c.getResponseCode();
            InputStream in = code >= 200 && code < 300
                    ? c.getInputStream() : c.getErrorStream();
            StringBuilder sb = new StringBuilder();
            if (in != null) {
                BufferedReader r = new BufferedReader(
                        new InputStreamReader(in, "UTF-8"));
                String line;
                while ((line = r.readLine()) != null) sb.append(line);
                r.close();
            }
            if (code < 200 || code >= 300)
                throw new Exception("HA HTTP " + code);
            return sb.toString();
        }

        private void startPolling() {
            if (polling) return;
            polling = true;
            handler.post(pollTick);
        }
        public void stopPolling() {
            polling = false;
            handler.removeCallbacks(pollTick);
            handler.removeCallbacks(animTick);
        }
        private final Runnable pollTick = new Runnable() {
            public void run() {
                if (!polling) return;
                if (token().length() > 0
                        && System.currentTimeMillis() - lastPoll
                                >= pollSec() * 1000L) fetchStates();
                handler.postDelayed(this, 1000);
            }
        };
        private final Runnable animTick = new Runnable() {
            public void run() {
                if (bg != null && bg.dynamicActive()) bg.invalidate();
                if (polling) handler.postDelayed(this, 66);
            }
        };

        private void fetchStates() {
            lastPoll = System.currentTimeMillis();
            new Thread(new Runnable() {
                public void run() {
                    try {
                        JSONArray arr = new JSONArray(http("GET",
                                "/api/states", null));
                        final Map<String, JSONObject> m =
                                new HashMap<String, JSONObject>();
                        for (int i = 0; i < arr.length(); i++) {
                            JSONObject o = arr.getJSONObject(i);
                            m.put(o.optString("entity_id"), o);
                        }
                        act.runOnUiThread(new Runnable() {
                            public void run() {
                                states = m;
                                status = "Updated " + new SimpleDateFormat(
                                        "h:mm:ss a", Locale.US)
                                        .format(new Date());
                                if (!interacting) render();
                            }
                        });
                    } catch (final Exception e) {
                        act.runOnUiThread(new Runnable() {
                            public void run() {
                                status = "HA unreachable: " + e.getMessage();
                                if (!interacting) render();
                            }
                        });
                    }
                }
            }).start();
        }

        private void call(final String domain, final String service,
                          final JSONObject data) {
            if (token().length() == 0) {
                toast("Add HA token in Settings first");
                return;
            }
            new Thread(new Runnable() {
                public void run() {
                    try {
                        http("POST", "/api/services/" + domain + "/"
                                + service, data.toString());
                        lastPoll = 0;
                        handler.postDelayed(new Runnable() {
                            public void run() { fetchStates(); }
                        }, 700);
                    } catch (final Exception e) {
                        act.runOnUiThread(new Runnable() {
                            public void run() {
                                toast("HA call failed: " + e.getMessage());
                                status = "HA call failed: " + e.getMessage();
                                render();
                            }
                        });
                    }
                }
            }).start();
        }
        private JSONObject ent(String id) {
            JSONObject d = new JSONObject();
            try { d.put("entity_id", id); } catch (Exception e) { }
            return d;
        }
        private void toast(String s) {
            Toast.makeText(act, s, Toast.LENGTH_LONG).show();
        }

        // ---------- state helpers ----------
        private JSONObject st(String id) { return states.get(id); }
        private String state(String id) {
            JSONObject o = st(id);
            return o == null ? null : o.optString("state", null);
        }
        private boolean isOn(String id) { return "on".equals(state(id)); }
        private JSONObject attrs(String id) {
            JSONObject o = st(id);
            return o == null ? new JSONObject()
                    : o.optJSONObject("attributes") == null
                            ? new JSONObject() : o.optJSONObject("attributes");
        }
        private String findId(String contains) {
            for (String id : states.keySet())
                if (id.contains(contains)) return id;
            return null;
        }
        private String ecoState(String suffix) {
            String id = findId(ECO + suffix);
            return id == null ? null : state(id);
        }
        private String wxState(String suffix) {
            String id = findId(WX + suffix);
            return id == null ? null : state(id);
        }
        private String num(String v, String unit) {
            if (v == null || v.equals("unavailable")
                    || v.equals("unknown") || v.equals("None")) return "--";
            try {
                double d = Double.parseDouble(v);
                String s = Math.abs(d - Math.round(d)) < 0.05
                        ? String.valueOf(Math.round(d))
                        : String.format(Locale.US, "%.1f", d);
                return s + unit;
            } catch (Exception e) { return v + unit; }
        }
        private int brightness(String id) {
            return attrs(id).optInt("brightness", isOn(id) ? 255 : 0);
        }

        // ---------- UI helpers ----------
        private TextView tv(String s, float size, int color, boolean bold) {
            TextView t = new TextView(act);
            t.setText(s);
            t.setTextSize(size);
            // Theme text remap: white -> theme text, translucent
            // white -> theme subtext (alpha preserved).
            if (Color.red(color)==255 && Color.green(color)==255
                    && Color.blue(color)==255) {
                int base = Color.alpha(color) >= 250 ? theme.text : theme.sub;
                color = Color.argb(Color.alpha(color), Color.red(base),
                        Color.green(base), Color.blue(base));
            }
            t.setTextColor(color);
            t.setIncludeFontPadding(false);
            android.graphics.Typeface tf = theme.font == 1
                    ? android.graphics.Typeface.SERIF
                    : theme.font == 2
                    ? android.graphics.Typeface.MONOSPACE
                    : android.graphics.Typeface.DEFAULT;
            t.setTypeface(tf, bold
                    ? android.graphics.Typeface.BOLD
                    : android.graphics.Typeface.NORMAL);
            return t;
        }
        private int solid(int c, int minAlpha) {
            return Color.argb(Math.max(minAlpha, Color.alpha(c)),
                    Color.red(c), Color.green(c), Color.blue(c));
        }
        private int blend(int a, int b, float t) {
            return Color.argb(255,
                (int)(Color.red(a)+(Color.red(b)-Color.red(a))*t),
                (int)(Color.green(a)+(Color.green(b)-Color.green(a))*t),
                (int)(Color.blue(a)+(Color.blue(b)-Color.blue(a))*t));
        }
        private GradientDrawable glassBg() {
            // v2.14.1 store-bought cards: near-opaque so plate art
            // never bleeds through text, soft vertical gradient,
            // hairline border, theme radius kept but tamed.
            int base = solid(theme.card, 232);
            GradientDrawable g = new GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{blend(base, theme.text, 0.07f), base});
            g.setCornerRadius(dp(Math.max(4, Math.min(18, theme.radius))));
            int sw = Math.max(1, Math.min(2, theme.strokeW));
            g.setStroke(dp(sw), Color.argb(
                    theme.strokeW >= 3 ? 200 : 90,
                    Color.red(theme.stroke), Color.green(theme.stroke),
                    Color.blue(theme.stroke)));
            return g;
        }
        private LinearLayout glassCard() {
            LinearLayout c = new LinearLayout(act);
            c.setOrientation(LinearLayout.VERTICAL);
            c.setBackground(glassBg());
            c.setPadding(dp(18), dp(14), dp(18), dp(14));
            c.setElevation(dp(8));
            c.setClickable(true); // consume taps, never fall through
            return c;
        }
        private Button pill(String label, boolean active) {
            Button b = new Button(act);
            b.setText(label);
            b.setTextSize(14.5f);
            b.setAllCaps(false);
            b.setSingleLine(true);
            // v2.14.1: kill Android's 88dp default min-width — it made
            // giant pale pills that crowded/truncated card labels
            // ("Fence Lights — G…", Sensi "Hea"/"Coo").
            b.setMinWidth(0);
            b.setMinimumWidth(0);
            b.setMinHeight(dp(40));
            b.setMinimumHeight(dp(40));
            b.setPadding(dp(14), 0, dp(14), 0);
            b.setIncludeFontPadding(false);
            b.setStateListAnimator(null);
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(dp(Math.max(6,
                    Math.min(20, theme.pillRadius))));
            if (active) {
                g.setColor(theme.accent);
            } else {
                g.setColor(Color.argb(34, Color.red(theme.text),
                        Color.green(theme.text), Color.blue(theme.text)));
                g.setStroke(dp(1), Color.argb(110,
                        Color.red(theme.text), Color.green(theme.text),
                        Color.blue(theme.text)));
            }
            b.setBackground(g);
            // Dark text on light accents (gold/green), white on dark.
            double lum = (0.299*Color.red(theme.accent)
                    + 0.587*Color.green(theme.accent)
                    + 0.114*Color.blue(theme.accent)) / 255.0;
            b.setTextColor(active
                    ? (lum > 0.55 ? Color.rgb(24,24,24) : Color.WHITE)
                    : theme.text);
            if (theme.font == 2) b.setTypeface(
                    android.graphics.Typeface.MONOSPACE,
                    android.graphics.Typeface.BOLD);
            else if (theme.font == 1) b.setTypeface(
                    android.graphics.Typeface.SERIF,
                    android.graphics.Typeface.BOLD);
            return b;
        }
        private LinearLayout rowOf(View... views) {
            LinearLayout r = new LinearLayout(act);
            r.setOrientation(portrait()
                    ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
            for (View v : views) {
                LinearLayout.LayoutParams lp = portrait()
                        ? new LinearLayout.LayoutParams(-1, -2)
                        : new LinearLayout.LayoutParams(0, -2, 1f);
                lp.setMargins(dp(6), dp(6), dp(6), dp(6));
                r.addView(v, lp);
            }
            return r;
        }
        private LinearLayout statCard(String label, String value) {
            LinearLayout c = glassCard();
            TextView lab = tv(label.toUpperCase(Locale.US), 12.5f,
                    Color.argb(200, 255, 255, 255), true);
            lab.setLetterSpacing(0.08f);
            c.addView(lab);
            TextView v = tv(value, 27, Color.WHITE, true);
            v.setSingleLine(true);
            c.addView(v);
            return c;
        }

        /** Slim menu-bar row (like the HA bottom menu) for stat
         *  rows -- Climate + Printer lower rows (Matthew Dec 23). */
        private LinearLayout menuCell(String label, String value) {
            LinearLayout c = new LinearLayout(act);
            c.setOrientation(LinearLayout.VERTICAL);
            c.setGravity(Gravity.CENTER);
            c.setPadding(dp(8), dp(8), dp(8), dp(8));
            TextView lab = tv(label.toUpperCase(Locale.US), 11.5f,
                    Color.argb(190, 255, 255, 255), true);
            lab.setLetterSpacing(0.08f);
            lab.setGravity(Gravity.CENTER);
            c.addView(lab);
            TextView v = tv(value, 21, Color.WHITE, true);
            v.setSingleLine(true);
            v.setGravity(Gravity.CENTER);
            // v2.15.7 fix 1: shrink-to-fit instead of clipping
            // (ETA / nozzle temp were cut mid-value on the
            // Printer row). Autosize is native on API 26+.
            try {
                v.setAutoSizeTextTypeUniformWithConfiguration(
                        12, 21, 1,
                        android.util.TypedValue.COMPLEX_UNIT_SP);
            } catch (Exception e) { /* keep fixed 21sp */ }
            c.addView(v);
            return c;
        }
        private LinearLayout menuBar(View... cells) {
            LinearLayout bar = new LinearLayout(act);
            bar.setOrientation(LinearLayout.HORIZONTAL);
            bar.setGravity(Gravity.CENTER_VERTICAL);
            bar.setClickable(true);
            GradientDrawable g = new GradientDrawable();
            g.setColor(solid(theme.bar, 238));
            g.setCornerRadius(dp(10));
            g.setStroke(dp(1), Color.argb(90,
                    Color.red(theme.text), Color.green(theme.text),
                    Color.blue(theme.text)));
            bar.setBackground(g);
            bar.setElevation(dp(6));
            bar.setPadding(dp(6), dp(2), dp(6), dp(2));
            for (int i = 0; i < cells.length; i++) {
                if (i > 0) {
                    View div = new View(act);
                    div.setBackgroundColor(Color.argb(45,
                            Color.red(theme.text),
                            Color.green(theme.text),
                            Color.blue(theme.text)));
                    bar.addView(div, new LinearLayout.LayoutParams(
                            dp(1), dp(38)));
                }
                bar.addView(cells[i],
                        new LinearLayout.LayoutParams(0, -2, 1f));
            }
            return bar;
        }

        /** Compact iOS-style switch: track + knob + On/Off, fixed
         *  size so it never crowds the label (v2.14.1). */
        class ToggleView extends View {
            final boolean on;
            final String label;
            ToggleView(boolean on, String label) {
                super(act);
                this.on = on; this.label = label;
                setClickable(true);
                setContentDescription(label);
            }
            @Override protected void onMeasure(int w, int h) {
                setMeasuredDimension(dp(72), dp(40));
            }
            @Override protected void onDraw(Canvas canvas) {
                Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
                float W = getWidth(), H = getHeight();
                float r = Math.min(dp(20), H / 2f);
                // track
                p.setStyle(Paint.Style.FILL);
                p.setColor(on ? theme.accent : Color.argb(70,
                        Color.red(theme.text), Color.green(theme.text),
                        Color.blue(theme.text)));
                canvas.drawRoundRect(new RectF(0, 0, W, H), r, r, p);
                if (!on) {
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(dp(1));
                    p.setColor(Color.argb(120, Color.red(theme.text),
                            Color.green(theme.text), Color.blue(theme.text)));
                    canvas.drawRoundRect(new RectF(dp(1), dp(1),
                            W - dp(1), H - dp(1)), r, r, p);
                    p.setStyle(Paint.Style.FILL);
                }
                // knob with soft shadow
                float kr = H / 2f - dp(3);
                float kx = on ? W - H / 2f : H / 2f;
                p.setColor(Color.argb(70, 0, 0, 0));
                canvas.drawCircle(kx, H / 2f + dp(2), kr, p);
                p.setColor(Color.WHITE);
                canvas.drawCircle(kx, H / 2f, kr, p);
                // On/Off word on the empty side
                p.setTextSize(dp(12));
                p.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
                p.setTextAlign(Paint.Align.CENTER);
                double lum = (0.299*Color.red(theme.accent)
                        + 0.587*Color.green(theme.accent)
                        + 0.114*Color.blue(theme.accent)) / 255.0;
                p.setColor(on ? (lum > 0.55 ? Color.rgb(24,24,24)
                        : Color.WHITE) : theme.sub);
                float tx = on ? (W - H) / 2f : W - (W - H) / 2f;
                Paint.FontMetrics fm = p.getFontMetrics();
                canvas.drawText(label, tx,
                        H / 2f - (fm.ascent + fm.descent) / 2f, p);
            }
        }

        /** Light/switch card: tap toggles, optional dim slider + color. */
        private LinearLayout controlCard(final String id, String label,
                final boolean dim, final boolean color) {
            LinearLayout c = glassCard();
            LinearLayout head = new LinearLayout(act);
            head.setOrientation(LinearLayout.HORIZONTAL);
            head.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout titles = new LinearLayout(act);
            titles.setOrientation(LinearLayout.VERTICAL);
            TextView title = tv(label, 17, Color.WHITE, true);
            title.setMaxLines(2);
            titles.addView(title);
            final boolean on = isOn(id);
            String st = state(id);
            String sub = st == null ? "No data"
                    : on ? (dim ? "On · " + Math.round(
                            brightness(id) * 100f / 255f) + "%" : "On")
                    : "Off";
            titles.addView(tv(sub, 13,
                    Color.argb(190, 255, 255, 255), false));
            head.addView(titles, new LinearLayout.LayoutParams(0, -2, 1f));
            ToggleView tog = new ToggleView(on,
                    st == null ? "--" : (on ? "On" : "Off"));
            tog.setOnClickListener(new OnClickListener() {
                public void onClick(View v) { toggle(id); }
            });
            LinearLayout.LayoutParams tlp =
                    new LinearLayout.LayoutParams(dp(72), dp(40));
            tlp.setMargins(dp(12), 0, 0, 0);
            head.addView(tog, tlp);
            c.addView(head);
            c.setOnClickListener(new OnClickListener() {
                public void onClick(View v) { toggle(id); }
            });
            if (dim) {
                SeekBar sb = new SeekBar(act);
                sb.setMax(254);
                sb.setProgress(Math.max(0, brightness(id) - 1));
                sb.setOnSeekBarChangeListener(
                        new SeekBar.OnSeekBarChangeListener() {
                    public void onProgressChanged(SeekBar s, int p,
                            boolean user) { }
                    public void onStartTrackingTouch(SeekBar s) {
                        interacting = true;
                    }
                    public void onStopTrackingTouch(SeekBar s) {
                        interacting = false;
                        JSONObject d = ent(id);
                        try { d.put("brightness", s.getProgress() + 1); }
                        catch (Exception e) { }
                        call("light", "turn_on", d);
                    }
                });
                c.addView(sb);
            }
            if (color) {
                Button cb = pill("Color", false);
                cb.setOnClickListener(new OnClickListener() {
                    public void onClick(View v) { colorDialog(id, label); }
                });
                LinearLayout.LayoutParams lp =
                        new LinearLayout.LayoutParams(-2, -2);
                lp.gravity = Gravity.RIGHT;
                c.addView(cb, lp);
            }
            return c;
        }
        private void toggle(String id) {
            String domain = id.startsWith("switch.") ? "switch" : "light";
            boolean turnOn = !isOn(id);
            // Optimistic local state + immediate render: each
            // switch drives ONLY its own glow, instantly --
            // bar-sign glow must never wait on (or follow)
            // the overhead strand state/poll (Matthew Dec 23:
            // bar glow only appeared with overhead ON).
            try {
                JSONObject o = states.get(id);
                if (o == null) {
                    o = new JSONObject();
                    o.put("entity_id", id);
                    o.put("attributes", new JSONObject());
                    states.put(id, o);
                }
                o.put("state", turnOn ? "on" : "off");
            } catch (Exception e) { }
            render();
            call(domain, turnOn ? "turn_on" : "turn_off", ent(id));
        }

        private void colorDialog(final String id, String label) {
            try {
                final Dialog d = new Dialog(act);
                LinearLayout box = new LinearLayout(act);
                box.setOrientation(LinearLayout.VERTICAL);
                box.setBackground(glassBg());
                box.setPadding(dp(22), dp(18), dp(22), dp(18));
                box.addView(tv(label + " color", 20, Color.WHITE, true));
                final View preview = new View(act);
                preview.setBackgroundColor(Color.HSVToColor(
                        new float[]{200, 1f, 1f}));
                LinearLayout.LayoutParams plp =
                        new LinearLayout.LayoutParams(-1, dp(56));
                plp.setMargins(0, dp(12), 0, dp(12));
                box.addView(preview, plp);
                final SeekBar hue = new SeekBar(act);
                hue.setMax(359);
                hue.setProgress(200);
                hue.setOnSeekBarChangeListener(
                        new SeekBar.OnSeekBarChangeListener() {
                    public void onProgressChanged(SeekBar s, int p,
                            boolean user) {
                        preview.setBackgroundColor(Color.HSVToColor(
                                new float[]{p, 1f, 1f}));
                    }
                    public void onStartTrackingTouch(SeekBar s) { }
                    public void onStopTrackingTouch(SeekBar s) { }
                });
                box.addView(hue);
                LinearLayout btns = new LinearLayout(act);
                btns.setOrientation(LinearLayout.HORIZONTAL);
                Button cancel = pill("Cancel", false);
                cancel.setOnClickListener(new OnClickListener() {
                    public void onClick(View v) { d.dismiss(); }
                });
                Button apply = pill("Apply", true);
                apply.setOnClickListener(new OnClickListener() {
                    public void onClick(View v) {
                        int c = Color.HSVToColor(
                                new float[]{hue.getProgress(), 1f, 1f});
                        JSONObject data = ent(id);
                        try {
                            JSONArray rgb = new JSONArray();
                            rgb.put(Color.red(c));
                            rgb.put(Color.green(c));
                            rgb.put(Color.blue(c));
                            data.put("rgb_color", rgb);
                        } catch (Exception e) { }
                        call("light", "turn_on", data);
                        d.dismiss();
                    }
                });
                btns.addView(cancel, new LinearLayout.LayoutParams(0, -2, 1f));
                btns.addView(apply, new LinearLayout.LayoutParams(0, -2, 1f));
                box.addView(btns);
                d.setContentView(box);
                if (d.getWindow() != null)
                    d.getWindow().setBackgroundDrawable(
                            new android.graphics.drawable.ColorDrawable(
                                    Color.TRANSPARENT));
                d.show();
            } catch (Exception e) {
                toast("Color picker failed: " + e.getMessage());
            }
        }

        /** Sensi control: Heat/Cool pills + 60-80 temp slider. */
        private LinearLayout sensiCard(boolean center) {
            LinearLayout c = glassCard();
            JSONObject a = attrs(SENSI);
            String mode = state(SENSI);
            double cur = a.optDouble("current_temperature", Double.NaN);
            double set = a.optDouble("temperature", Double.NaN);
            c.addView(tv("Sensi  •  " + (Double.isNaN(cur) ? "--"
                    : Math.round(cur) + "°F inside"), center ? 22 : 17,
                    Color.WHITE, true));
            LinearLayout pills = new LinearLayout(act);
            pills.setOrientation(LinearLayout.HORIZONTAL);
            String[] modes = {"heat", "cool", "off"};
            String[] labels = {"Heat", "Cool", "Off"};
            for (int i = 0; i < modes.length; i++) {
                final String m = modes[i];
                Button b = pill(labels[i], m.equals(mode));
                b.setOnClickListener(new OnClickListener() {
                    public void onClick(View v) {
                        JSONObject d = ent(SENSI);
                        try { d.put("hvac_mode", m); }
                        catch (Exception e) { }
                        call("climate", "set_hvac_mode", d);
                    }
                });
                LinearLayout.LayoutParams lp =
                        new LinearLayout.LayoutParams(0, -2, 1f);
                lp.setMargins(dp(4), dp(8), dp(4), dp(4));
                pills.addView(b, lp);
            }
            c.addView(pills);
            final TextView setTv = tv("Set "
                    + (Double.isNaN(set) ? "--" : Math.round(set) + "°F"),
                    17, WARM, true);
            c.addView(setTv);
            SeekBar sb = new SeekBar(act);
            sb.setMax(20);
            sb.setProgress(Double.isNaN(set) ? 10
                    : (int) Math.max(0, Math.min(20, Math.round(set) - 60)));
            sb.setOnSeekBarChangeListener(
                    new SeekBar.OnSeekBarChangeListener() {
                public void onProgressChanged(SeekBar s, int p, boolean user) {
                    setTv.setText("Set " + (60 + p) + "°F");
                }
                public void onStartTrackingTouch(SeekBar s) {
                    interacting = true;
                }
                public void onStopTrackingTouch(SeekBar s) {
                    interacting = false;
                    JSONObject d = ent(SENSI);
                    try { d.put("temperature", 60 + s.getProgress()); }
                    catch (Exception e) { }
                    call("climate", "set_temperature", d);
                }
            });
            c.addView(sb);
            return c;
        }

        // ---------- absolute floaters (v2.13.3) ----------
        // Landscape: cards sit over the plate pointing at the physical
        // device/area they control, with leader lines (Matthew Dec 23).
        // Portrait keeps the stacked scroll layout.
        private boolean absolutePage() {
            return !portrait() && (page.equals("Test") || page.equals("Home")
                    || page.equals("Printer") || page.equals("Backyard")
                    || page.equals("Pub Shed") || page.equals("Climate")
                    || page.equals("EcoFlow"));
        }
        // Plate fraction -> stage fraction (plate is CENTER_CROP full
        // screen; stage sits between breadcrumb and bottom nav).
        private float px(float x) { return (x - 0.05f) / 0.90f; }
        private float py(float y) { return (y - 0.07f) / 0.84f; }
        private void place(View v, float x, float y, float w,
                float tx, float ty) {
            float sx = Math.max(0.005f, Math.min(px(x), 0.995f - w));
            float sy = Math.max(0.005f, Math.min(py(y), 0.97f));
            stage.addFloater(v, sx, sy, w);
            if (tx >= 0 && leaders != null) {
                float gx = px(tx), gy = py(ty);
                // Leader starts at card edge nearest the target.
                float ex = Math.max(sx, Math.min(gx, sx + w));
                float ey = gy > sy + 0.10f ? sy + 0.13f : sy;
                leaders.lines.add(new float[]{ex, ey, gx, gy});
            }
        }
        private void place(View v, float x, float y, float w) {
            place(v, x, y, w, -1, -1);
        }
        /** Full-bleed row: spans the entire screen width
         *  (Matthew Dec 23: printer row must cross the whole
         *  screen, no cropping). y is a plate fraction. */
        private void placeFull(View v, float y) {
            stage.addFloater(v, 0f,
                    Math.max(0.005f, Math.min(py(y), 0.97f)), 1.0f);
        }

        class Stage extends FrameLayout {
            class Entry { View v; float x, y, w; }
            final List<Entry> entries = new ArrayList<Entry>();
            Stage(Activity a) { super(a); }
            void addFloater(View v, float x, float y, float w) {
                Entry e = new Entry(); e.v = v; e.x = x; e.y = y; e.w = w;
                entries.add(e);
                addView(v);
            }
            @Override protected void onLayout(boolean changed, int l,
                    int t, int r, int b) {
                int W = r - l, H = b - t;
                for (int i = 0; i < getChildCount(); i++) {
                    View c = getChildAt(i);
                    boolean floater = false;
                    for (Entry e : entries) if (e.v == c) {
                        floater = true;
                        int cw = (int) (e.w * W);
                        c.measure(MeasureSpec.makeMeasureSpec(cw,
                                MeasureSpec.EXACTLY),
                                MeasureSpec.makeMeasureSpec(H,
                                        MeasureSpec.AT_MOST));
                        int left = (int) (e.x * W);
                        int top = (int) (e.y * H);
                        top = Math.min(top, Math.max(0,
                                H - c.getMeasuredHeight()));
                        c.layout(left, top, left + cw,
                                top + c.getMeasuredHeight());
                    }
                    if (!floater) c.layout(0, 0, W, H);
                }
            }
        }

        class LeaderView extends View {
            final List<float[]> lines = new ArrayList<float[]>();
            private final Paint lp = new Paint(Paint.ANTI_ALIAS_FLAG);
            LeaderView(Activity a) { super(a); setClickable(false); }
            @Override protected void onDraw(Canvas canvas) {
                int W = getWidth(), H = getHeight();
                if (W == 0 || H == 0) return;
                lp.setStyle(Paint.Style.STROKE);
                lp.setStrokeWidth(dp(2));
                for (float[] ln : lines) {
                    float x0 = ln[0] * W, y0 = ln[1] * H;
                    float x1 = ln[2] * W, y1 = ln[3] * H;
                    lp.setColor(Color.argb(70, 0, 0, 0));
                    canvas.drawLine(x0, y0 + dp(2), x1, y1 + dp(2), lp);
                    lp.setColor(Color.argb(220, Color.red(theme.leader), Color.green(theme.leader), Color.blue(theme.leader)));
                    canvas.drawLine(x0, y0, x1, y1, lp);
                    lp.setStyle(Paint.Style.FILL);
                    lp.setColor(Color.argb(235, Color.red(theme.leader), Color.green(theme.leader), Color.blue(theme.leader)));
                    canvas.drawCircle(x1, y1, dp(5), lp);
                    lp.setStyle(Paint.Style.STROKE);
                    lp.setColor(Color.argb(160, 255, 255, 255));
                    canvas.drawCircle(x1, y1, dp(9), lp);
                    lp.setStyle(Paint.Style.STROKE);
                }
            }
        }

        // ---------- shell ----------
        private int bgRes(String p) {
            if (!theme.id.equals("original")) {
                String key = (p.equals("Home") || p.equals("Test")) ? "home"
                        : p.equals("Pub Shed") ? "pubshed"
                        : p.equals("Settings") ? "lights"
                        : p.toLowerCase(Locale.US);
                int id = getResources().getIdentifier(
                        "ha_" + theme.id + "_" + key, "drawable",
                        act.getPackageName());
                if (id != 0) return id;
            }
            if (p.equals("Printer")) return R.drawable.ha_printer;
            if (p.equals("Backyard")) return R.drawable.ha_backyard;
            if (p.equals("Pub Shed")) return R.drawable.ha_pubshed;
            if (p.equals("Weather")) return R.drawable.ha_weather;
            if (p.equals("Climate")) return R.drawable.ha_climate;
            if (p.equals("EcoFlow")) return R.drawable.ha_ecoflow;
            if (p.equals("Lights") || p.equals("Settings"))
                return R.drawable.ha_lights;
            return R.drawable.ha_house;
        }

        // Sky-silhouette masks (v2.15.7 fix 3): one 400x225
        // alpha mask per theme x page, generated from the
        // shipped plates (column skyline trace; themes whose
        // art defeats the trace carry the Original silhouette,
        // geometry is preserved across themes). Cached for the
        // process lifetime; any failure yields null = the disc
        // draws unclipped, exactly like v2.15.6.
        private static final Map<String, android.graphics.Bitmap>
                SKY_CACHE = new HashMap<String, android.graphics.Bitmap>();
        private android.graphics.Bitmap skyMaskFor(String p) {
            String key = (p.equals("Home") || p.equals("Test"))
                    ? "home" : p.toLowerCase(Locale.US);
            if (!(key.equals("home") || key.equals("climate")
                    || key.equals("backyard")
                    || key.equals("weather"))) return null;
            String name = "skymask_" + theme.id + "_" + key;
            if (SKY_CACHE.containsKey(name)) return SKY_CACHE.get(name);
            android.graphics.Bitmap b = null;
            try {
                int id = getResources().getIdentifier(name,
                        "drawable", act.getPackageName());
                if (id == 0 && !theme.id.equals("original"))
                    id = getResources().getIdentifier(
                            "skymask_original_" + key, "drawable",
                            act.getPackageName());
                if (id != 0) b = android.graphics.BitmapFactory
                        .decodeResource(getResources(), id);
            } catch (Throwable t) { b = null; }
            SKY_CACHE.put(name, b);
            return b;
        }

        private void render() {
            try {
                setBackgroundColor(theme.bar);
                bg.setImage(bgRes(page));
                bg.beginFrame();
                // v2.15.7 fix 5: decode the pub photo masks NOW,
                // during page construction inside this try/catch
                // -- never lazily in the draw pass (the v2.15.6
                // Bar Lights #1 OOM crash). Failure just arms the
                // neon fallback inside BgFrame.
                if (page.equals("Pub Shed") || page.equals("Test")) {
                    try { BgFrame.ensureMasks(getResources()); }
                    catch (Throwable t) { /* neon fallback */ }
                }
                // v2.15.7 fix 3: per-page sky-silhouette mask
                // for the sun/moon disc (null = unclipped).
                bg.skyMask = skyMaskFor(page);
                if (page.equals("Home") || page.equals("Backyard")
                        || page.equals("Weather")) {
                    bg.skyBodies = true;
                    applyWeatherRoutine();
                } else if (page.equals("Climate")) {
                    // Moon stays on Climate, moved left clear of
                    // the outdoor temp (Matthew Dec 23).
                    bg.skyBodies = true;
                    bg.moonFx = 0.10f;
                    double elev = attrs("sun.sun")
                            .optDouble("elevation", Double.NaN);
                    if (Double.isNaN(elev)) {
                        int hh = new Date().getHours();
                        elev = (hh >= 8 && hh < 17) ? 25
                                : (hh == 7 || hh == 17) ? 0 : -15;
                    }
                    bg.sunElev = (float) elev;
                    bg.sunAzim = (float) attrs("sun.sun")
                            .optDouble("azimuth", 180);
                    bg.moonAge = moonAgeDays();
                } else if (page.equals("Test")) {
                    bg.skyBodies = true;
                }
                if (!page.equals("Test"))
                    handler.removeCallbacks(testTick);
                overlay.removeAllViews();
                LinearLayout root = new LinearLayout(act);
                root.setOrientation(LinearLayout.VERTICAL);
                root.setClickable(true);
                root.addView(topBar());
                if (absolutePage()) {
                    stage = new Stage(act);
                    leaders = new LeaderView(act);
                    stage.addView(leaders, new LayoutParams(-1, -1));
                    if (token().length() == 0)
                        place(tokenBanner(), 0.32f, 0.09f, 0.36f);
                    buildPage(new LinearLayout(act));
                    root.addView(stage,
                            new LinearLayout.LayoutParams(-1, 0, 1f));
                    root.addView(bottomNav());
                    overlay.addView(root, new LayoutParams(-1, -1));
                    handler.removeCallbacks(animTick);
                    handler.post(animTick);
                    bg.invalidate();
                    return;
                }
                ScrollView sv = new ScrollView(act);
                sv.setFillViewport(true);
                LinearLayout body = new LinearLayout(act);
                body.setOrientation(LinearLayout.VERTICAL);
                body.setPadding(dp(14), dp(8), dp(14), dp(8));
                if (token().length() == 0 && !page.equals("Settings"))
                    body.addView(tokenBanner());
                buildPage(body);
                sv.addView(body, new ScrollView.LayoutParams(-1, -2));
                root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
                root.addView(bottomNav());
                overlay.addView(root, new LayoutParams(-1, -1));
                handler.removeCallbacks(animTick);
                handler.post(animTick);
                bg.invalidate();
            } catch (Exception e) {
                overlay.removeAllViews();
                TextView err = tv("HA page error: " + e.getMessage(),
                        18, Color.WHITE, true);
                err.setPadding(dp(24), dp(24), dp(24), dp(24));
                overlay.addView(err);
            }
        }

        private LinearLayout tokenBanner() {
            LinearLayout c = glassCard();
            c.addView(tv("Add HA token in Settings to go live",
                    18, WARM, true));
            c.addView(tv("Pages below show -- until then. Tap here.",
                    15, Color.WHITE, false));
            c.setOnClickListener(new OnClickListener() {
                public void onClick(View v) { go("Settings"); }
            });
            LinearLayout.LayoutParams lp =
                    new LinearLayout.LayoutParams(-1, -2);
            lp.setMargins(dp(6), dp(6), dp(6), dp(6));
            c.setLayoutParams(lp);
            return c;
        }

        private LinearLayout topBar() {
            LinearLayout bar = new LinearLayout(act);
            bar.setOrientation(LinearLayout.HORIZONTAL);
            bar.setGravity(Gravity.CENTER_VERTICAL);
            bar.setBackgroundColor(theme.bar);
            bar.setPadding(dp(18), dp(6), dp(14), dp(6));
            bar.setClickable(true);
            // Breadcrumb: Home > Page (Home > Backyard > Pub Shed)
            TextView home = tv("⌂ Home", 18, Color.WHITE, true);
            home.setPadding(dp(6), dp(8), dp(6), dp(8));
            home.setOnClickListener(new OnClickListener() {
                public void onClick(View v) { go("Home"); }
            });
            bar.addView(home);
            if (!page.equals("Home")) {
                if (page.equals("Pub Shed")) {
                    TextView mid = tv(" › Backyard", 18,
                            Color.argb(220, 255, 255, 255), false);
                    mid.setPadding(dp(2), dp(8), dp(2), dp(8));
                    mid.setOnClickListener(new OnClickListener() {
                        public void onClick(View v) { go("Backyard"); }
                    });
                    bar.addView(mid);
                }
                bar.addView(tv(" › " + page, 18, Color.WHITE, true));
            }
            TextView st = tv(status, 13,
                    Color.argb(190, 255, 255, 255), false);
            st.setSingleLine(true);
            st.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
            bar.addView(st, new LinearLayout.LayoutParams(0, -2, 1f));
            Button exit = pill("Fridge Hub", false);
            exit.setTextSize(13);
            exit.setMinHeight(dp(36));
            exit.setMinimumHeight(dp(36));
            exit.setOnClickListener(new OnClickListener() {
                public void onClick(View v) {
                    stopPolling();
                    host.exitHa();
                }
            });
            LinearLayout.LayoutParams lp =
                    new LinearLayout.LayoutParams(-2, -2);
            lp.setMargins(dp(10), 0, 0, 0);
            bar.addView(exit, lp);
            return bar;
        }

        private LinearLayout bottomNav() {
            // v2.14.1: slim professional tab bar — solid theme bar,
            // hairline top edge, text tabs with an accent indicator
            // over the selected tab. No giant pale pills.
            String[] tabs = {"Lights", "Climate", "EcoFlow",
                    "Printer", "Weather", "Settings"};
            LinearLayout wrap = new LinearLayout(act);
            wrap.setOrientation(LinearLayout.VERTICAL);
            wrap.setBackgroundColor(solid(theme.bar, 245));
            wrap.setClickable(true);
            View hair = new View(act);
            hair.setBackgroundColor(Color.argb(70,
                    Color.red(theme.text), Color.green(theme.text),
                    Color.blue(theme.text)));
            wrap.addView(hair, new LinearLayout.LayoutParams(-1, dp(1)));
            LinearLayout bar = new LinearLayout(act);
            bar.setOrientation(LinearLayout.HORIZONTAL);
            bar.setPadding(dp(12), 0, dp(12), dp(6));
            for (final String t : tabs) {
                // Home/Backyard/Pub Shed are not bottom tabs:
                // nothing highlighted there (Matthew Dec 23).
                boolean sel = t.equals(page);
                LinearLayout cell = new LinearLayout(act);
                cell.setOrientation(LinearLayout.VERTICAL);
                cell.setGravity(Gravity.CENTER_HORIZONTAL);
                View ind = new View(act);
                ind.setBackgroundColor(sel ? theme.accent
                        : Color.TRANSPARENT);
                LinearLayout.LayoutParams ilp =
                        new LinearLayout.LayoutParams(dp(36), dp(3));
                ilp.setMargins(0, 0, 0, dp(4));
                cell.addView(ind, ilp);
                Button b = new Button(act);
                b.setText(t);
                b.setTextSize(portrait() ? 13 : 15);
                b.setAllCaps(false);
                b.setSingleLine(true);
                b.setMinWidth(0);
                b.setMinimumWidth(0);
                b.setMinHeight(dp(44));
                b.setMinimumHeight(dp(44));
                b.setPadding(dp(6), 0, dp(6), 0);
                b.setIncludeFontPadding(false);
                b.setStateListAnimator(null);
                b.setBackgroundColor(Color.TRANSPARENT);
                b.setTextColor(sel ? theme.text : theme.sub);
                b.setTypeface(theme.font == 2
                        ? android.graphics.Typeface.MONOSPACE
                        : theme.font == 1
                        ? android.graphics.Typeface.SERIF
                        : android.graphics.Typeface.DEFAULT,
                        sel ? android.graphics.Typeface.BOLD
                        : android.graphics.Typeface.NORMAL);
                b.setOnClickListener(new OnClickListener() {
                    public void onClick(View v) { go(t); }
                });
                cell.addView(b, new LinearLayout.LayoutParams(-1, dp(44)));
                bar.addView(cell,
                        new LinearLayout.LayoutParams(0, -2, 1f));
            }
            wrap.addView(bar);
            return wrap;
        }

        private void go(String p) {
            page = p;
            render();
            if (token().length() > 0) fetchStates();
        }

        public void openSettings() { go("Settings"); }

        private android.graphics.Bitmap qrBitmap(String contents)
                throws Exception {
            java.util.Map<com.google.zxing.EncodeHintType, Object> hints =
                    new java.util.EnumMap<com.google.zxing.EncodeHintType,
                            Object>(com.google.zxing.EncodeHintType.class);
            hints.put(com.google.zxing.EncodeHintType.CHARACTER_SET,
                    "UTF-8");
            hints.put(com.google.zxing.EncodeHintType.ERROR_CORRECTION,
                    com.google.zxing.qrcode.decoder.ErrorCorrectionLevel.M);
            hints.put(com.google.zxing.EncodeHintType.MARGIN, 2);
            int size = 1024;
            com.google.zxing.common.BitMatrix m =
                    new com.google.zxing.qrcode.QRCodeWriter().encode(
                            contents,
                            com.google.zxing.BarcodeFormat.QR_CODE,
                            size, size, hints);
            int[] px = new int[size * size];
            for (int y = 0; y < size; y++)
                for (int x = 0; x < size; x++)
                    px[y * size + x] = m.get(x, y)
                            ? Color.BLACK : Color.WHITE;
            android.graphics.Bitmap bmp = android.graphics.Bitmap
                    .createBitmap(size, size,
                            android.graphics.Bitmap.Config.ARGB_8888);
            bmp.setPixels(px, 0, size, 0, 0, size, size);
            return bmp;
        }

        /** Share HA config QR. Password-equivalent: never log it. */
        private void shareHaQr() {
            try {
                if (token().length() == 0) {
                    toast("Save an HA token first, then share");
                    return;
                }
                final String code = SetupCode.encodeHa(
                        baseUrl(), token(), pollSec());
                final Dialog d = new Dialog(act);
                LinearLayout box = new LinearLayout(act);
                box.setOrientation(LinearLayout.VERTICAL);
                box.setBackground(glassBg());
                box.setPadding(dp(22), dp(18), dp(22), dp(18));
                box.addView(tv("Share HA setup — family only", 22,
                        Color.WHITE, true));
                box.addView(tv("\u26a0 Treat this QR like a password: "
                        + "it carries the HA address and token. Anyone "
                        + "with it can control the house. Don't post or "
                        + "screenshot it.",
                        16, Color.rgb(255, 150, 130), true));
                ImageView qr = new ImageView(act);
                qr.setImageBitmap(qrBitmap(code));
                qr.setBackgroundColor(Color.WHITE);
                qr.setPadding(dp(10), dp(10), dp(10), dp(10));
                LinearLayout.LayoutParams qlp =
                        new LinearLayout.LayoutParams(dp(330), dp(330));
                qlp.gravity = Gravity.CENTER_HORIZONTAL;
                qlp.setMargins(0, dp(12), 0, dp(12));
                box.addView(qr, qlp);
                box.addView(tv("On the other device: Fridge Hub \u2192 "
                        + "Home Assistant \u2192 Settings \u2192 Import "
                        + "QR. The full Fridge Hub SHARE SETUP QR also "
                        + "carries HA config now.",
                        15, Color.WHITE, false));
                Button copy = pill("Copy code", false);
                copy.setOnClickListener(new OnClickListener() {
                    public void onClick(View v) {
                        try {
                            android.content.ClipboardManager cm =
                                (android.content.ClipboardManager)
                                act.getSystemService(
                                    android.content.Context
                                            .CLIPBOARD_SERVICE);
                            cm.setPrimaryClip(android.content.ClipData
                                    .newPlainText("HA setup code", code));
                            toast("HA code copied — family devices "
                                    + "only, then clear clipboard");
                        } catch (Exception e) {
                            toast("Copy failed");
                        }
                    }
                });
                box.addView(copy);
                Button close = pill("Close", true);
                close.setOnClickListener(new OnClickListener() {
                    public void onClick(View v) { d.dismiss(); }
                });
                box.addView(close);
                d.setContentView(box);
                if (d.getWindow() != null)
                    d.getWindow().setBackgroundDrawable(
                            new android.graphics.drawable.ColorDrawable(
                                    Color.TRANSPARENT));
                d.show();
            } catch (Exception e) {
                toast("Couldn't build HA QR: " + e.getMessage());
            }
        }

        // ---------- TEST: simulated environment cycle ----------
        private int testStep = 0;
        private final Runnable testTick = new Runnable() {
            public void run() {
                if (!page.equals("Test")) return;
                testStep = (testStep + 1) % TEST_STATES.length;
                render();
                handler.postDelayed(this, 3500);
            }
        };
        // name, plate(0 home 1 backyard 2 pubshed), tint, tintAlpha,
        // precip, precipRate, fog, storm, living, dining, porch,
        // strands, neons, rgb, sunElev, wind
        private static final Object[][] TEST_STATES = {
            {"Dawn - clear, porch on", 0, Color.rgb(255,150,90), 0.16f, 0, 0f, 0f, 0, 0.0f, 0.0f, 1, 0, 0, 0, -2f, 3f},
            {"Day - clear, glows off", 0, Color.rgb(170,205,255), 0.10f, 0, 0f, 0f, 0, 0.0f, 0.0f, 0, 0, 0, 0, 35f, 6f},
            {"Dusk - windows dim, porch on", 0, Color.rgb(255,130,80), 0.16f, 0, 0f, 0f, 0, 0.35f, 0.35f, 1, 0, 0, 0, -2f, 4f},
            {"Night - windows full", 0, Color.rgb(6,12,44), 0.34f, 0, 0f, 0f, 0, 0.95f, 0.8f, 1, 0, 0, 0, -20f, 2f},
            {"Rain - night, wind slant", 0, Color.rgb(30,45,70), 0.30f, 1, 0.25f, 0.15f, 0, 0.85f, 0.85f, 1, 0, 0, 0, -15f, 14f},
            {"Storm - lightning, fog", 0, Color.rgb(25,35,60), 0.32f, 1, 0.6f, 0.3f, 1, 0.85f, 0.6f, 1, 0, 0, 0, -15f, 22f},
            {"Snow - dusk, drifting", 0, Color.rgb(120,110,160), 0.22f, 2, 0.2f, 0.1f, 0, 0.85f, 0.85f, 1, 0, 0, 0, -6f, 5f},
            {"Backyard - strands on, twinkle", 1, Color.rgb(6,12,44), 0.30f, 0, 0f, 0f, 0, 0f, 0f, 0, 1, 0, 0, -18f, 7f},
            {"Backyard - strands off, moon", 1, Color.rgb(6,12,44), 0.34f, 0, 0f, 0.12f, 0, 0f, 0f, 0, 0, 0, 0, -22f, 3f},
            {"Pub Shed - neon strike + RGB", 2, Color.rgb(6,12,44), 0.18f, 0, 0f, 0f, 0, 0f, 0f, 0, 1, 1, 1, -18f, 2f},
            {"Pub Shed - all dark", 2, Color.rgb(6,12,44), 0.22f, 0, 0f, 0f, 0, 0f, 0f, 0, 0, 0, 0, -18f, 2f},
        };
        private void pageTest(LinearLayout body) {
            Object[] st = TEST_STATES[testStep];
            int plate = (Integer) st[1];
            bg.setImage(plate == 1 ? bgRes("Backyard")
                    : plate == 2 ? bgRes("Pub Shed") : bgRes("Home"));
            bg.tintColor = (Integer) st[2];
            bg.tintAlpha = (Float) st[3];
            bg.precip = (Integer) st[4];
            bg.precipRate = (Float) st[5];
            bg.fog = (Float) st[6];
            bg.storm = (Integer) st[7] == 1;
            bg.sunElev = (Float) st[14];
            bg.windMph = (Float) st[15];
            bg.gustMph = bg.windMph * 1.6f;
            bg.moonAge = 14.8f;
            if (plate == 0) {
                bg.windowGlow("living", 0.460f, 0.500f, 0.098f, 0.100f,
                        WARM, (Float) st[8]);
                bg.windowGlow("dining", 0.748f, 0.510f, 0.032f, 0.087f,
                        WARM, (Float) st[9]);
                bg.pointGlow("porch", 0.670f, 0.530f, 0.055f, WARM,
                        (Integer) st[10] == 1 ? 0.85f : 0f);
            } else if (plate == 1) {
                float on = (Integer) st[11] == 1 ? 1f : 0f;
                bg.strand("garden", STR_GARDEN, on);
                bg.strand("overheadA", STR_OVER_A, on);
                bg.strand("overheadB", STR_OVER_B, on);
                bg.strand("pool", STR_POOL, on);
            } else {
                float neon = (Integer) st[12] == 1 ? 1f : 0f;
                bg.photoGlow("bar1a", 1, HaFmt.MASK_RECTS[1][0],
                        HaFmt.MASK_RECTS[1][1], HaFmt.MASK_RECTS[1][2],
                        HaFmt.MASK_RECTS[1][3], neon, -1f, -1f);
                bg.photoGlow("bar1b", 2, HaFmt.MASK_RECTS[2][0],
                        HaFmt.MASK_RECTS[2][1], HaFmt.MASK_RECTS[2][2],
                        HaFmt.MASK_RECTS[2][3], neon, 0.1111f, -1f);
                bg.photoGlow("bar2", 3, 0.6875f, 0.1778f, 0.0300f,
                        0.1700f, neon, -1f, 0.7175f);
                bg.strand("pubover", STR_PUB_EAVE,
                        (Integer) st[11] == 1 ? 1f : 0f);
                bg.rgbStrip((Integer) st[13] == 1 ? 1f : 0f,
                        Color.rgb(255, 0, 180), 0.330f, 0.460f, 0.710f);
            }
            LinearLayout card = glassCard();
            card.addView(tv("TEST  " + (testStep + 1) + "/"
                    + TEST_STATES.length + "  -  " + st[0]
                    + "   (" + theme.name + ")", 22, Color.WHITE, true));
            card.addView(tv("Simulated only - no HA calls. Tap screen "
                    + "to advance, auto-cycles every 3.5s.", 15,
                    Color.argb(210, 255, 255, 255), false));
            LinearLayout btns = new LinearLayout(act);
            btns.setOrientation(LinearLayout.HORIZONTAL);
            Button next = pill("Next effect", true);
            next.setOnClickListener(new OnClickListener() {
                public void onClick(View v) {
                    testStep = (testStep + 1) % TEST_STATES.length;
                    render();
                }
            });
            Button exit = pill("Exit test", false);
            exit.setOnClickListener(new OnClickListener() {
                public void onClick(View v) { go("Settings"); }
            });
            btns.addView(next, new LinearLayout.LayoutParams(0, dp(52), 1f));
            btns.addView(exit, new LinearLayout.LayoutParams(0, dp(52), 1f));
            card.addView(btns);
            if (absolutePage() || !portrait()) {
                place(card, 0.22f, 0.80f, 0.56f);
                stage.setOnClickListener(new OnClickListener() {
                    public void onClick(View v) {
                        testStep = (testStep + 1) % TEST_STATES.length;
                        render();
                    }
                });
            } else body.addView(rowOf(card));
            handler.removeCallbacks(testTick);
            handler.postDelayed(testTick, 3500);
            handler.removeCallbacks(animTick);
            handler.post(animTick);
        }
        private void buildPage(LinearLayout body) {
            if (page.equals("Home")) pageHome(body);
            else if (page.equals("Lights")) pageLights(body);
            else if (page.equals("Climate")) pageClimate(body);
            else if (page.equals("EcoFlow")) pageEcoflow(body);
            else if (page.equals("Printer")) pagePrinter(body);
            else if (page.equals("Weather")) pageWeather(body);
            else if (page.equals("Backyard")) pageBackyard(body);
            else if (page.equals("Pub Shed")) pagePub(body);
            else if (page.equals("Settings")) pageSettings(body);
            else if (page.equals("Test")) pageTest(body);
            else pageHome(body);
        }

        private float glowAlpha(String id) {
            if (!isOn(id)) return 0f;
            return 0.25f + 0.65f * (brightness(id) / 255f);
        }
        private boolean night() {
            String sun = state("sun.sun");
            if (sun != null) return sun.equals("below_horizon");
            int h = new Date().getHours();
            return h < 7 || h >= 19;
        }

        private double wxNum(String suffix, double dflt) {
            try { return Double.parseDouble(wxState(suffix)); }
            catch (Exception e) { return dflt; }
        }
        /** Dynamic weather routine (Matthew Dec 23: "more dynamic").
         *  Station data wins; weather.home supplies condition only.
         *  Drives sky tint, sun/moon, precip, fog, wind sway. */
        private void applyWeatherRoutine() {
            double elev = attrs("sun.sun").optDouble("elevation", Double.NaN);
            if (Double.isNaN(elev)) {
                int h = new Date().getHours();
                elev = (h >= 8 && h < 17) ? 25 : (h == 7 || h == 17) ? 0 : -15;
            }
            bg.sunElev = (float) elev;
            bg.sunAzim = (float) attrs("sun.sun")
                    .optDouble("azimuth", 180);
            // Sky tint by sun elevation: plates are dusk-lit, so day
            // gets a pale lift, dawn/dusk warm, night deep blue.
            if (elev > 18) { bg.tintColor = Color.rgb(170, 205, 255); bg.tintAlpha = 0.10f; }
            else if (elev > 4) { bg.tintColor = Color.rgb(255, 190, 130); bg.tintAlpha = 0.10f; }
            else if (elev > -4) { bg.tintColor = Color.rgb(255, 130, 80); bg.tintAlpha = 0.16f; }
            else if (elev > -12) { bg.tintColor = Color.rgb(50, 60, 130); bg.tintAlpha = 0.22f; }
            else { bg.tintColor = Color.rgb(6, 12, 44); bg.tintAlpha = 0.34f; }
            String cond = state("weather.home");
            double rate = wxNum("precipitation_intensity", 0);
            double temp = wxNum("temperature", 50);
            boolean raining = rate > 0.005
                    || (cond != null && cond.contains("rain"));
            boolean snowing = cond != null && cond.contains("snow");
            boolean storm = cond != null
                    && (cond.contains("lightning") || cond.contains("storm"));
            if (snowing || (raining && temp <= 34)) bg.precip = 2;
            else if (raining || storm) bg.precip = 1;
            bg.precipRate = (float) Math.max(rate,
                    raining ? 0.04 : 0);
            bg.storm = storm;
            double hum = wxNum("humidity", 0);
            double dew = wxNum("dew_point", -99);
            bg.fog = (cond != null && cond.equals("fog")) ? 0.5f
                    : (hum >= 92 && temp - dew <= 3) ? 0.32f : 0f;
            bg.windMph = (float) wxNum("wind_speed", 0);
            bg.gustMph = (float) wxNum("wind_gust", bg.windMph);
            bg.windDir = (float) wxNum("wind_direction", 0);
            bg.moonAge = moonAgeDays();
        }
        private float moonAgeDays() {
            double synodic = 29.53058867;
            double age = ((System.currentTimeMillis() - 947182440000.0)
                    / 86400000.0) % synodic;
            if (age < 0) age += synodic;
            return (float) age;
        }
        // ---- forecast via weather.get_forecasts (return_response);
        // weather.home has no forecast attribute (verified Dec 23).
        private JSONArray forecastDaily = null;
        private long forecastAt = 0;
        private void fetchForecast() {
            if (token().length() == 0) return;
            if (System.currentTimeMillis() - forecastAt < 1800000L
                    && forecastDaily != null) return;
            forecastAt = System.currentTimeMillis();
            new Thread(new Runnable() {
                public void run() {
                    try {
                        JSONObject body = new JSONObject();
                        body.put("entity_id", "weather.home");
                        body.put("type", "daily");
                        String r = http("POST",
                                "/api/services/weather/get_forecasts"
                                + "?return_response", body.toString());
                        JSONObject o = new JSONObject(r);
                        JSONObject sr = o.optJSONObject("service_response");
                        JSONObject wh = sr == null ? null
                                : sr.optJSONObject("weather.home");
                        final JSONArray fc = wh == null ? null
                                : wh.optJSONArray("forecast");
                        act.runOnUiThread(new Runnable() {
                            public void run() {
                                if (fc != null) forecastDaily = fc;
                                if (page.equals("Weather")
                                        && !interacting) render();
                            }
                        });
                    } catch (Exception e) {
                        // No forecast section beats error text.
                        forecastAt = 0;
                    }
                }
            }).start();
        }

        // ---------- pages ----------
        private void pageHome(LinearLayout body) {
            // New blessed plate: every window + porch lantern is
            // dark/unlit in the art. Glow is overlay-only, feathered
            // window fill that fades with dimmer level (no masks).
            bg.windowGlow("living", 0.460f, 0.500f, 0.098f, 0.100f,
                    WARM, glowAlpha(LIVING));
            bg.windowGlow("dining", 0.748f, 0.510f, 0.032f, 0.087f,
                    WARM, glowAlpha(DINING));
            // Master (left long window) stays dark, label only.
            // Porch lantern: dusk/dawn aware warm pool of light.
            double elev = attrs("sun.sun").optDouble("elevation", -10);
            float porch = elev < 2 ? 0.85f : elev < 8 ? 0.35f : 0f;
            bg.pointGlow("porch", 0.670f, 0.530f, 0.055f, WARM, porch);
            LinearLayout backyard = statCard("Backyard",
                    num(wxState("temperature"), "°F") + "  ›");
            backyard.setOnClickListener(new OnClickListener() {
                public void onClick(View v) { go("Backyard"); }
            });
            LinearLayout master = glassCard();
            // Title only -- the "Window dark" subtitle is gone
            // (Matthew Dec 24, v2.15.7 fix 6).
            master.addView(tv("Master Bedroom", 18, Color.WHITE, true));
            if (absolutePage()) {
                place(backyard, 0.06f, 0.15f, 0.18f, 0.10f, 0.68f);
                place(master, 0.20f, 0.23f, 0.18f, 0.28f, 0.52f);
                place(controlCard(LIVING, "Living Room", true, false),
                        0.42f, 0.19f, 0.20f, 0.51f, 0.55f);
                place(controlCard(DINING, "Dining Room", true, false),
                        0.66f, 0.19f, 0.19f, 0.764f, 0.55f);
                // v2.15.9: Sensi moved to the lower-left lawn;
                // the Bronco card mirrors it on the lower
                // right (Matthew's approved mockup, Dec 24).
                // No leader lines on either, per the mockup.
                place(sensiCard(false), 0.035f, 0.636f, 0.26f);
                if (Bronco.present(states.keySet()))
                    place(broncoCard(), 0.753f, 0.686f, 0.212f);
                placeFull(summaryRow(), 0.86f);
                return;
            }
            body.addView(rowOf(backyard, master,
                    controlCard(LIVING, "Living Room", true, false)));
            body.addView(rowOf(
                    controlCard(DINING, "Dining Room", true, false),
                    sensiCard(false)));
            if (Bronco.present(states.keySet()))
                body.addView(rowOf(broncoCard()));
            View spacer = new View(act);
            body.addView(spacer, new LinearLayout.LayoutParams(-1, dp(70)));
            body.addView(summaryRow());
        }
        // ---------- Bronco (v2.15.9, Matthew Dec 24) ----------
        // FordPass entity ids embed the VIN; they are
        // discovered at runtime by domain + suffix via
        // Bronco.find -- the VIN is never hardcoded. No
        // fordpass entities -> no card, Home page unchanged
        // apart from the Sensi move.
        private String fordId(String domain, String suffix) {
            return Bronco.find(states.keySet(), domain, suffix);
        }
        private String fordState(String domain, String suffix) {
            String id = fordId(domain, suffix);
            return id == null ? null : state(id);
        }
        private String broncoStatus() {
            String trk = fordId("device_tracker.", Bronco.TRACKER);
            return Bronco.status(
                    fordState("sensor.", Bronco.IGNITIONSTATUS),
                    fordState("sensor.", Bronco.SPEED),
                    trk == null ? null : state(trk));
        }
        private double[] broncoLatLon() {
            String trk = fordId("device_tracker.", Bronco.TRACKER);
            if (trk != null) {
                JSONObject a = attrs(trk);
                double la = a.optDouble("latitude", Double.NaN);
                double lo = a.optDouble("longitude", Double.NaN);
                if (!Double.isNaN(la) && !Double.isNaN(lo))
                    return new double[]{la, lo};
            }
            return Bronco.parseLatLon(
                    fordState("sensor.", Bronco.GPS));
        }

        /** Home-page Bronco card: title, live status line,
         *  chevron tap hint (approved mockup). Tap opens the
         *  Bronco popup. */
        private LinearLayout broncoCard() {
            LinearLayout c = glassCard();
            LinearLayout head = new LinearLayout(act);
            head.setOrientation(LinearLayout.HORIZONTAL);
            head.setGravity(Gravity.CENTER_VERTICAL);
            head.addView(tv("2025 Ford Bronco", 18, Color.WHITE, true),
                    new LinearLayout.LayoutParams(0, -2, 1f));
            head.addView(tv("›", 26,
                    Color.argb(200, 255, 255, 255), true));
            c.addView(head);
            String status = broncoStatus();
            LinearLayout row = new LinearLayout(act);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.addView(tv("●", 13, status.startsWith("Driving")
                    ? theme.accent : Color.rgb(52, 199, 123), false));
            row.addView(tv("  " + status, 15,
                    Color.argb(210, 255, 255, 255), false));
            LinearLayout.LayoutParams rlp =
                    new LinearLayout.LayoutParams(-2, -2);
            rlp.setMargins(0, dp(6), 0, 0);
            c.addView(row, rlp);
            c.setOnClickListener(new OnClickListener() {
                public void onClick(View v) { broncoDialog(); }
            });
            return c;
        }

        /** One popup stat cell: small caps label + big value
         *  (statCard styling without the nested card). */
        private LinearLayout broncoStat(String label, String value) {
            LinearLayout c = new LinearLayout(act);
            c.setOrientation(LinearLayout.VERTICAL);
            TextView lab = tv(label, 12.5f,
                    Color.argb(200, 255, 255, 255), true);
            lab.setLetterSpacing(0.08f);
            c.addView(lab);
            TextView v = tv(value, 25, Color.WHITE, true);
            v.setSingleLine(true);
            try {
                v.setAutoSizeTextTypeUniformWithConfiguration(
                        13, 25, 1,
                        android.util.TypedValue.COMPLEX_UNIT_SP);
            } catch (Exception e) { /* keep fixed 25sp */ }
            c.addView(v);
            return c;
        }
        private LinearLayout broncoStatRow(String[][] cells) {
            LinearLayout r = new LinearLayout(act);
            r.setOrientation(LinearLayout.HORIZONTAL);
            for (String[] cell : cells) {
                LinearLayout.LayoutParams lp =
                        new LinearLayout.LayoutParams(0, -2, 1f);
                lp.setMargins(0, dp(5), dp(8), dp(5));
                r.addView(broncoStat(cell[0], cell[1]), lp);
            }
            return r;
        }

        /** Bronco popup (approved mockup): header + status
         *  pill, live OSM map pinned on the truck, stat grid,
         *  Lock/Unlock + Remote Start controls. */
        private void broncoDialog() {
            try {
                final Dialog d = new Dialog(act);
                LinearLayout box = new LinearLayout(act);
                box.setOrientation(LinearLayout.VERTICAL);
                box.setBackground(glassBg());
                box.setPadding(dp(24), dp(20), dp(24), dp(20));
                // header: title + status pill
                LinearLayout head = new LinearLayout(act);
                head.setOrientation(LinearLayout.HORIZONTAL);
                head.setGravity(Gravity.CENTER_VERTICAL);
                head.addView(tv("2025 Ford Bronco", 24,
                        Color.WHITE, true),
                        new LinearLayout.LayoutParams(0, -2, 1f));
                String status = broncoStatus();
                TextView pillTv = tv("●  " + status, 15,
                        Color.WHITE, true);
                GradientDrawable pg = new GradientDrawable();
                pg.setCornerRadius(dp(20));
                pg.setColor(Color.argb(40, Color.red(theme.text),
                        Color.green(theme.text),
                        Color.blue(theme.text)));
                pg.setStroke(dp(1), status.startsWith("Driving")
                        ? theme.accent : Color.rgb(52, 199, 123));
                pillTv.setBackground(pg);
                pillTv.setPadding(dp(14), dp(7), dp(14), dp(7));
                head.addView(pillTv);
                box.addView(head);
                // map (loads on open; placeholder if no fix)
                BroncoMapView map = new BroncoMapView(act,
                        broncoLatLon());
                LinearLayout.LayoutParams mlp =
                        new LinearLayout.LayoutParams(-1, dp(290));
                mlp.setMargins(0, dp(14), 0, dp(12));
                box.addView(map, mlp);
                // stat grid, live values, mockup order
                final String lockId = fordId("lock.", Bronco.DOORLOCK);
                final String lockState = lockId == null ? null
                        : state(lockId);
                final String lockSensor = fordState("sensor.",
                        Bronco.DOORLOCK);
                box.addView(broncoStatRow(new String[][]{
                    {"FUEL", Bronco.pct(fordState("sensor.",
                            Bronco.FUEL))},
                    {"RANGE", Bronco.miles(fordState("sensor.",
                            Bronco.FUELRANGE))},
                    {"ODOMETER", Bronco.miles(fordState("sensor.",
                            Bronco.ODOMETER))},
                    {"OIL LIFE", Bronco.pct(fordState("sensor.",
                            Bronco.OIL))}}));
                box.addView(broncoStatRow(new String[][]{
                    {"12V BATTERY", Bronco.pct(fordState("sensor.",
                            Bronco.BATTERY))},
                    {"TIRES", Bronco.tires(fordState("sensor.",
                            Bronco.TIREPRESSURE))},
                    {"DOORS", Bronco.doors(fordState("sensor.",
                            Bronco.DOORSTATUS))},
                    {"LOCK", Bronco.lockLabel(lockState,
                            lockSensor)}}));
                // controls: Lock/Unlock + Remote Start
                View div = new View(act);
                div.setBackgroundColor(Color.argb(45,
                        Color.red(theme.text), Color.green(theme.text),
                        Color.blue(theme.text)));
                LinearLayout.LayoutParams dlp =
                        new LinearLayout.LayoutParams(-1, dp(1));
                dlp.setMargins(0, dp(12), 0, dp(14));
                box.addView(div, dlp);
                LinearLayout controls = new LinearLayout(act);
                controls.setOrientation(LinearLayout.HORIZONTAL);
                controls.setGravity(Gravity.CENTER_VERTICAL);
                final boolean lockedNow = Bronco.locked(lockState,
                        lockSensor);
                Button lockBtn = pill(lockedNow ? "Unlock" : "Lock",
                        true);
                lockBtn.setTextSize(17);
                lockBtn.setOnClickListener(new OnClickListener() {
                    public void onClick(View v) {
                        if (lockId == null) {
                            toast("Lock control not available");
                            return;
                        }
                        call("lock", lockedNow ? "unlock" : "lock",
                                ent(lockId));
                        d.dismiss();
                    }
                });
                controls.addView(lockBtn, new LinearLayout.LayoutParams(
                        0, dp(54), 1.1f));
                final String ignId = fordId("switch.", Bronco.IGNITION);
                final boolean ignOn = ignId != null
                        && isOn(ignId);
                TextView rsLab = tv("   Remote Start", 17,
                        Color.WHITE, false);
                controls.addView(rsLab);
                ToggleView rsTog = new ToggleView(ignOn,
                        ignOn ? "On" : "Off");
                rsTog.setOnClickListener(new OnClickListener() {
                    public void onClick(View v) {
                        if (ignId == null) {
                            toast("Remote start not available");
                            return;
                        }
                        call("switch", ignOn ? "turn_off" : "turn_on",
                                ent(ignId));
                        d.dismiss();
                    }
                });
                LinearLayout.LayoutParams tlp =
                        new LinearLayout.LayoutParams(dp(72), dp(40));
                tlp.setMargins(dp(12), 0, 0, 0);
                controls.addView(rsTog, tlp);
                String rs = fordState("sensor.",
                        Bronco.REMOTESTARTSTATUS);
                if (rs == null || rs.equals("unavailable")
                        || rs.equals("unknown"))
                    rs = ignOn ? "Active" : "Inactive";
                TextView rsState = tv("  " + rs, 15,
                        Color.argb(200, 255, 255, 255), false);
                controls.addView(rsState, new LinearLayout.LayoutParams(
                        0, -2, 1f));
                box.addView(controls);
                Button close = pill("Close", false);
                close.setOnClickListener(new OnClickListener() {
                    public void onClick(View v) { d.dismiss(); }
                });
                LinearLayout.LayoutParams clp =
                        new LinearLayout.LayoutParams(-1, dp(48));
                clp.setMargins(0, dp(14), 0, 0);
                box.addView(close, clp);
                d.setContentView(box);
                if (d.getWindow() != null)
                    d.getWindow().setBackgroundDrawable(
                            new android.graphics.drawable.ColorDrawable(
                                    Color.TRANSPARENT));
                d.show();
                // Dashboard-width popup, not a form-width one.
                if (d.getWindow() != null) {
                    int w = (int) (getResources().getDisplayMetrics()
                            .widthPixels * 0.86f);
                    d.getWindow().setLayout(w,
                            android.view.WindowManager.LayoutParams
                                    .WRAP_CONTENT);
                }
            } catch (Exception e) {
                toast("Bronco popup failed: " + e.getMessage());
            }
        }

        /** Live map for the Bronco popup: OpenStreetMap tiles
         *  at zoom 15 composited around the truck's GPS fix,
         *  orange pin at the exact position. Any failure
         *  (no fix, no network, bad tile) degrades to a
         *  "Location unavailable" panel -- never a crash. */
        class BroncoMapView extends View {
            private final double[] ll; // {lat, lon} or null
            private Bitmap bmp;
            private float pinX = -1, pinY = -1;
            private boolean started = false, failed = false;
            BroncoMapView(Activity a, double[] latLon) {
                super(a);
                ll = latLon;
                setClickable(true);
            }
            private void startLoad() {
                if (started) return;
                started = true;
                if (ll == null) { failed = true; return; }
                new Thread(new Runnable() {
                    public void run() {
                        Bitmap comp = null;
                        try {
                            final int Z = 15, COLS = 4, ROWS = 2;
                            double[] f = Screensaver.tileXY(
                                    ll[0], ll[1], Z);
                            final int x0 = (int) Math.round(f[0]
                                    - COLS / 2.0);
                            final int y0 = (int) Math.round(f[1]
                                    - ROWS / 2.0);
                            comp = Bitmap.createBitmap(COLS * 256,
                                    ROWS * 256,
                                    Bitmap.Config.ARGB_8888);
                            Canvas cv = new Canvas(comp);
                            cv.drawColor(Color.rgb(226, 226, 220));
                            Paint bp = new Paint(
                                    Paint.FILTER_BITMAP_FLAG);
                            int got = 0, maxTile = (1 << Z) - 1;
                            for (int cx = 0; cx < COLS; cx++) {
                                for (int cy = 0; cy < ROWS; cy++) {
                                    int tx = ((x0 + cx) % (maxTile + 1)
                                            + maxTile + 1)
                                            % (maxTile + 1);
                                    int ty = y0 + cy;
                                    if (ty < 0 || ty > maxTile)
                                        continue;
                                    Bitmap t = null;
                                    try {
                                        HttpURLConnection cn =
                                                (HttpURLConnection)
                                                new URL(Bronco.tileUrl(
                                                        Z, tx, ty))
                                                        .openConnection();
                                        cn.setConnectTimeout(6000);
                                        cn.setReadTimeout(8000);
                                        cn.setRequestProperty(
                                                "User-Agent",
                                                "FridgeHub/2.15.9"
                                                + " (home dashboard)");
                                        InputStream in =
                                                cn.getInputStream();
                                        t = BitmapFactory
                                                .decodeStream(in);
                                        in.close();
                                    } catch (Exception e) {
                                        t = null;
                                    }
                                    if (t != null) {
                                        cv.drawBitmap(t, cx * 256,
                                                cy * 256, bp);
                                        got++;
                                    }
                                }
                            }
                            if (got == 0) comp = null;
                            else {
                                pinX = (float) ((f[0] - x0) * 256);
                                pinY = (float) ((f[1] - y0) * 256);
                            }
                        } catch (Throwable t) {
                            comp = null;
                        }
                        final Bitmap done = comp;
                        post(new Runnable() {
                            public void run() {
                                bmp = done;
                                failed = done == null;
                                invalidate();
                            }
                        });
                    }
                }).start();
            }
            @Override protected void onDraw(Canvas canvas) {
                if (!started) startLoad();
                int W = getWidth(), H = getHeight();
                if (W == 0 || H == 0) return;
                Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
                Path clip = new Path();
                RectF all = new RectF(0, 0, W, H);
                clip.addRoundRect(all, dp(14), dp(14),
                        Path.Direction.CW);
                canvas.save();
                canvas.clipPath(clip);
                if (bmp != null) {
                    float scale = Math.max(W / (float) bmp.getWidth(),
                            H / (float) bmp.getHeight());
                    float dx = (W - bmp.getWidth() * scale) / 2f;
                    float dy = (H - bmp.getHeight() * scale) / 2f;
                    canvas.translate(dx, dy);
                    canvas.scale(scale, scale);
                    canvas.drawBitmap(bmp, 0, 0,
                            new Paint(Paint.FILTER_BITMAP_FLAG));
                    canvas.restore();
                    canvas.save();
                    canvas.clipPath(clip);
                    // pin at exact GPS position, screen-sized
                    float sx = dx + pinX * scale;
                    float sy = dy + pinY * scale;
                    float r = dp(13);
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(Color.argb(90, 0, 0, 0));
                    canvas.drawCircle(sx, sy + dp(2), r, p);
                    Path tip = new Path();
                    tip.moveTo(sx - r * 0.62f, sy + r * 0.55f);
                    tip.lineTo(sx + r * 0.62f, sy + r * 0.55f);
                    tip.lineTo(sx, sy + r + dp(9));
                    tip.close();
                    p.setColor(Color.rgb(245, 124, 32));
                    canvas.drawPath(tip, p);
                    canvas.drawCircle(sx, sy, r, p);
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(dp(3));
                    p.setColor(Color.WHITE);
                    canvas.drawCircle(sx, sy, r, p);
                    p.setStyle(Paint.Style.FILL);
                    canvas.drawCircle(sx, sy, dp(6), p);
                    // OSM attribution, bottom-right
                    p.setTextSize(dp(10));
                    p.setTypeface(android.graphics.Typeface
                            .DEFAULT);
                    String attr = "© OpenStreetMap contributors";
                    float tw = p.measureText(attr);
                    p.setColor(Color.argb(170, 255, 255, 255));
                    canvas.drawRect(W - tw - dp(12), H - dp(18),
                            W, H, p);
                    p.setColor(Color.rgb(40, 40, 40));
                    canvas.drawText(attr, W - tw - dp(6),
                            H - dp(6), p);
                } else {
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(Color.rgb(16, 28, 44));
                    canvas.drawRect(all, p);
                    p.setColor(Color.argb(210, 255, 255, 255));
                    p.setTextSize(dp(16));
                    p.setTypeface(android.graphics.Typeface
                            .DEFAULT_BOLD);
                    p.setTextAlign(Paint.Align.CENTER);
                    canvas.drawText(failed
                            ? "Location unavailable" : "Loading map…",
                            W / 2f, H / 2f + dp(6), p);
                    p.setTextAlign(Paint.Align.LEFT);
                }
                canvas.restore();
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(dp(1));
                p.setColor(Color.argb(90, 255, 255, 255));
                canvas.drawRoundRect(all, dp(14), dp(14), p);
            }
        }

        /** Home summary menu row like the bottom bar
         *  (Matthew Dec 23); each cell opens its page. */
        private LinearLayout summaryRow() {
            LinearLayout lights = menuCell("Lights on",
                    String.valueOf(countOn()));
            lights.setClickable(true);
            lights.setOnClickListener(new OnClickListener() {
                public void onClick(View v) { go("Lights"); }
            });
            LinearLayout eco = menuCell("EcoFlow",
                    num(ecoState("battery_level"), "%"));
            eco.setClickable(true);
            eco.setOnClickListener(new OnClickListener() {
                public void onClick(View v) { go("EcoFlow"); }
            });
            LinearLayout printer = menuCell("Printer",
                    printerStatus());
            printer.setClickable(true);
            printer.setOnClickListener(new OnClickListener() {
                public void onClick(View v) { go("Printer"); }
            });
            return menuBar(lights, eco, printer);
        }
        private int countOn() {
            String[] ids = {LIVING, DINING, LOCHLAN, KEEGAN, GAME_F,
                    GAME_R, FAMILY};
            int n = 0;
            for (String id : ids) if (isOn(id)) n++;
            return n;
        }
        private String printerStatus() {
            String s = state("sensor.flashforge_ad5x");
            if (s == null) s = state("sensor.ad5x_estado_detallado");
            return s == null ? "--" : s;
        }

        private void pageLights(LinearLayout body) {
            String[] filters = {"All", "Main Floor", "Outside", "Basement"};
            LinearLayout chips = new LinearLayout(act);
            chips.setOrientation(LinearLayout.HORIZONTAL);
            for (final String f : filters) {
                Button b = pill(f, f.equals(lightsFilter));
                b.setOnClickListener(new OnClickListener() {
                    public void onClick(View v) {
                        lightsFilter = f;
                        render();
                    }
                });
                LinearLayout.LayoutParams lp =
                        new LinearLayout.LayoutParams(0, -2, 1f);
                lp.setMargins(dp(4), dp(4), dp(4), dp(4));
                chips.addView(b, lp);
            }
            body.addView(chips);
            List<View> cards = new ArrayList<View>();
            if (lightsFilter.equals("All")
                    || lightsFilter.equals("Main Floor")) {
                cards.add(controlCard(LIVING, "Living Room", true, false));
                cards.add(controlCard(DINING, "Dining Room", true, false));
                cards.add(controlCard(FAMILY, "Family Room", true, true));
                cards.add(controlCard(LOCHLAN, "Lochlan's Room", true, true));
                cards.add(controlCard(KEEGAN, "Keegan's Room", true, true));
                cards.add(controlCard(GAME_F, "Game Room Front", true, false));
                cards.add(controlCard(GAME_R, "Game Room Rear", true, false));
            }
            if (lightsFilter.equals("All")
                    || lightsFilter.equals("Outside")) {
                cards.add(controlCard(FENCE_GARDEN,
                        "Garden Fence", false, false));
                cards.add(controlCard(FENCE_POOL,
                        "Pool Fence", false, false));
                cards.add(controlCard(FENCE_OVER,
                        "Overhead Strings", false, false));
                cards.add(controlCard(BAR1, "Bar Lights #1", false, false));
                cards.add(controlCard(BAR2, "Bar Lights #2", false, false));
                cards.add(controlCard(BAR_RGB, "Bar Wall RGB", true, true));
            }
            if (lightsFilter.equals("Basement")) {
                LinearLayout c = glassCard();
                c.addView(tv("No basement lights mapped yet", 18,
                        Color.WHITE, true));
                c.addView(tv("Add them in HA and they'll be mapped here.",
                        15, Color.argb(200, 255, 255, 255), false));
                cards.add(c);
            }
            int cols = portrait() ? 1 : 3;
            for (int i = 0; i < cards.size(); i += cols) {
                View[] row = new View[Math.min(cols, cards.size() - i)];
                for (int j = 0; j < row.length; j++) row[j] = cards.get(i + j);
                body.addView(rowOf(row));
            }
            Button allOff = pill("All Off", false);
            allOff.setOnClickListener(new OnClickListener() {
                public void onClick(View v) {
                    String[] ids = {LIVING, DINING, FAMILY, LOCHLAN,
                            KEEGAN, GAME_F, GAME_R, BAR_RGB};
                    for (String id : ids)
                        if (isOn(id)) call("light", "turn_off", ent(id));
                    String[] sw = {FENCE_GARDEN, FENCE_POOL, FENCE_OVER,
                            BAR1, BAR2};
                    for (String id : sw)
                        if (isOn(id)) call("switch", "turn_off", ent(id));
                }
            });
            LinearLayout.LayoutParams lp =
                    new LinearLayout.LayoutParams(-1, dp(54));
            lp.setMargins(dp(6), dp(10), dp(6), dp(6));
            body.addView(allOff, lp);
        }

        private void pageClimate(LinearLayout body) {
            JSONObject a = attrs(SENSI);
            String action = a.optString("hvac_action", "");
            bg.pointGlow("furnace", 0.16f, 0.55f, 0.20f,
                    Color.rgb(255, 120, 40),
                    action.equals("heating") ? 0.55f : 0f);
            bg.pointGlow("condenser", 0.80f, 0.60f, 0.20f, ACCENT,
                    action.equals("cooling") ? 0.55f : 0f);
            // Outdoor temp plain text upper-right, no card.
            TextView out = tv(num(wxState("temperature"), "°F")
                    + "\nOutdoor", 34, Color.WHITE, true);
            out.setGravity(Gravity.RIGHT);
            out.setShadowLayer(dp(3), 0, dp(2), Color.BLACK);
            LinearLayout.LayoutParams olp =
                    new LinearLayout.LayoutParams(-1, -2);
            olp.setMargins(0, 0, dp(10), 0);
            if (absolutePage()) {
                place(out, 0.84f, 0.10f, 0.15f);
                place(sensiCard(true), 0.38f, 0.30f, 0.28f,
                        0.50f, 0.55f);
            } else {
                body.addView(out, olp);
                View sp = new View(act);
                body.addView(sp,
                        new LinearLayout.LayoutParams(-1, dp(60)));
                LinearLayout center = new LinearLayout(act);
                center.setOrientation(LinearLayout.HORIZONTAL);
                center.setGravity(Gravity.CENTER);
                LinearLayout sc = sensiCard(true);
                center.addView(sc, new LinearLayout.LayoutParams(
                        portrait() ? -1 : dp(460), -2));
                body.addView(center);
                View sp2 = new View(act);
                body.addView(sp2,
                        new LinearLayout.LayoutParams(-1, dp(60)));
            }
            String fan = a.optString("fan_mode", "--");
            LinearLayout fanCard = new LinearLayout(act);
            fanCard.setOrientation(LinearLayout.VERTICAL);
            fanCard.setGravity(Gravity.CENTER);
            fanCard.setPadding(dp(8), dp(8), dp(8), dp(8));
            TextView fanLab = tv("FAN", 11.5f,
                    Color.argb(190, 255, 255, 255), true);
            fanLab.setLetterSpacing(0.08f);
            fanLab.setGravity(Gravity.CENTER);
            fanCard.addView(fanLab);
            LinearLayout fanPills = new LinearLayout(act);
            fanPills.setOrientation(LinearLayout.HORIZONTAL);
            String[][] fanModes = {{"on", "On"}, {"auto", "Auto"},
                    {"off", "Off"}};
            for (String[] fm : fanModes) {
                final String m = fm[0];
                Button b = pill(fm[1], m.equals(fan));
                b.setTextSize(13.5f);
                b.setPadding(dp(6), 0, dp(6), 0);
                b.setMinHeight(dp(36));
                b.setMinimumHeight(dp(36));
                b.setOnClickListener(new OnClickListener() {
                    public void onClick(View v) {
                        JSONObject d = ent(SENSI);
                        try { d.put("fan_mode", m); }
                        catch (Exception e) { }
                        call("climate", "set_fan_mode", d);
                    }
                });
                LinearLayout.LayoutParams fplp =
                        new LinearLayout.LayoutParams(0, dp(38), 1f);
                fplp.setMargins(dp(3), dp(4), dp(3), 0);
                fanPills.addView(b, fplp);
            }
            fanCard.addView(fanPills);
            double cur = a.optDouble("current_temperature", Double.NaN);
            double set = a.optDouble("temperature", Double.NaN);
            double hum = a.optDouble("current_humidity", Double.NaN);
            LinearLayout climateRow = menuBar(
                    menuCell("Indoor", Double.isNaN(cur) ? "--"
                            : Math.round(cur) + "°F"),
                    menuCell("Setpoint", Double.isNaN(set) ? "--"
                            : Math.round(set) + "°F"),
                    menuCell("Mode", state(SENSI) == null
                            ? "--" : state(SENSI)),
                    menuCell("Humidity", Double.isNaN(hum) ? "--"
                            : Math.round(hum) + "%"),
                    fanCard,
                    menuCell("Status", action.length() == 0
                            ? "--" : action));
            // Full-bleed like the Printer row (v2.15.7 fix 2:
            // the old place(..., 0.92f) stopped short right).
            if (absolutePage()) placeFull(climateRow, 0.85f);
            else body.addView(climateRow);
        }

        private void pageEcoflow(LinearLayout body) {
            String charging = ecoState("battery_charging_state");
            String inP = ecoState("total_in_power");
            String outP = ecoState("total_out_power");
            boolean active = (charging != null
                    && !charging.equals("unavailable"))
                    || (inP != null && !num(inP, "").equals("--")
                            && !num(inP, "").equals("0"))
                    || (outP != null && !num(outP, "").equals("--")
                            && !num(outP, "").equals("0"));
            bg.pointGlow("ecoflow", 0.24f, 0.44f, 0.15f, ACCENT,
                    active ? 0.5f : 0f);
            if (!active) bg.darkOverlay = 0.30f;
            String timeLeft = ecoState("remaining_time");
            if (timeLeft == null)
                timeLeft = ecoState("discharge_remaining_time");
            if (absolutePage()) {
                // Cards around the unit, leaders to display/outlets.
                place(statCard("Battery",
                        num(ecoState("battery_level"), "%")),
                        0.44f, 0.15f, 0.20f, 0.24f, 0.44f);
                place(statCard("Input", num(inP, " W")),
                        0.70f, 0.15f, 0.20f, 0.20f, 0.56f);
                place(statCard("Output", num(outP, " W")),
                        0.44f, 0.42f, 0.20f, 0.25f, 0.65f);
                place(statCard("Time Left", num(timeLeft, " min")),
                        0.70f, 0.42f, 0.20f, 0.24f, 0.44f);
                place(statCard("AC Out",
                        num(ecoState("ac_out_power"), " W")),
                        0.44f, 0.69f, 0.20f, 0.27f, 0.65f);
                place(statCard("State",
                        charging == null ? "--" : charging),
                        0.70f, 0.69f, 0.20f, 0.31f, 0.55f);
                return;
            }
            View sp = new View(act);
            body.addView(sp, new LinearLayout.LayoutParams(-1, dp(120)));
            body.addView(rowOf(
                    statCard("Battery", num(ecoState("battery_level"), "%")),
                    statCard("Input", num(inP, " W")),
                    statCard("Output", num(outP, " W"))));
            body.addView(rowOf(
                    statCard("Time Left", num(timeLeft, " min")),
                    statCard("AC Out", num(ecoState("ac_out_power"), " W")),
                    statCard("State", charging == null ? "--" : charging)));
        }

        private void pagePrinter(LinearLayout body) {
            String statusP = printerStatus();
            boolean printing = statusP != null
                    && statusP.toLowerCase(Locale.US).contains("print");
            boolean offline = statusP == null || statusP.equals("--")
                    || statusP.equals("unavailable");
            if (offline) bg.darkOverlay = 0.45f;
            // Enclosure glow follows machine light, fades smoothly.
            bg.pointGlow("machine", 0.43f, 0.36f, 0.16f,
                    Color.rgb(180, 230, 255),
                    (isOn(MACHINE_SW) || isOn(MACHINE_RGB)) ? 0.6f : 0f);
            // Hologram scan glow on the bed while printing.
            bg.pointGlow("bed", 0.43f, 0.46f, 0.11f,
                    Color.rgb(0, 220, 255), printing ? 0.8f : 0f);
            bg.scanBed = printing;
            bg.pointGlow("room", 0.5f, 0.3f, 0.5f, WARM,
                    isOn(LOCHLAN)
                        ? 0.18f * brightness(LOCHLAN) / 255f + 0.05f
                        : 0f);
            LinearLayout camera = glassCard();
            camera.addView(tv("Camera", 18, Color.WHITE, true));
            String cam = state("sensor.ad5x_camara_estado");
            camera.addView(tv(cam == null ? "Installing ~Dec 24"
                    : cam, 15, Color.argb(200, 255, 255, 255), false));
            camera.setOnClickListener(new OnClickListener() {
                public void onClick(View v) { cameraDialog(); }
            });
            String file = state("sensor.ad5x_archivo_actual");
            LinearLayout fileCard = statCard("File",
                    file == null ? "--" : file);
            LinearLayout layerCard = statCard("Layer", num(state(
                    "sensor.ad5x_capa_actual"), ""));
            LinearLayout etaCard = statCard("ETA / Time", num(state(
                    "sensor.ad5x_tiempo_de_impresion"), ""));
            if (!absolutePage()) {
                body.addView(rowOf(
                        controlCard(LOCHLAN, "Room Lights", true, true),
                        controlCard(MACHINE_SW, "Machine Light",
                                false, false),
                        camera));
                body.addView(rowOf(fileCard, layerCard, etaCard));
            }
            // Filament type = ONLY the material currently in
            // use/loaded (Matthew Dec 23), from
            // sensor.ad5x_ifs_material_en_impresion
            // ("Slot 2  /  PLA  /  #FFFFFF", verified live).
            // Spool art tinted from IFS color attributes.
            String fil = "--";
            String active = state(
                    "sensor.ad5x_ifs_material_en_impresion");
            if (active != null) {
                String[] parts = active.split("/");
                if (parts.length >= 2
                        && parts[1].trim().length() > 0)
                    fil = parts[1].trim();
            }
            for (int i = 1; i <= 4; i++) {
                String s = state("sensor.ad5x_ifs_slot_" + i);
                String hex = attrs("sensor.ad5x_ifs_slot_" + i)
                        .optString("color", "");
                int col = 0;
                try {
                    if (hex.startsWith("#") && hex.length() == 7
                            && s != null && !s.equals("Empty"))
                        col = Color.parseColor(hex);
                } catch (Exception e) { col = 0; }
                bg.spoolColors[i - 1] = col;
            }
            bg.spoolsSet = true;
            // v2.15.7 fix 1: ETA drops the "/ total" part and
            // seconds, temps round to whole degrees (current /
            // target) -- the raw strings clipped mid-value.
            LinearLayout printerRow = menuBar(
                    menuCell("Progress", num(state(
                            "sensor.ad5x_progreso_impresion"), "%")),
                    menuCell("ETA", HaFmt.shortEta(state(
                            "sensor.ad5x_tiempo_de_impresion"))),
                    menuCell("Filament type", fil),
                    menuCell("Nozzle temp", HaFmt.shortTemp(state(
                            "sensor.ad5x_temperatura_extrusor"), "°C")),
                    menuCell("Bed temp", HaFmt.shortTemp(state(
                            "sensor.ad5x_temperatura_cama"), "°C")),
                    menuCell("Status", statusP == null ? "--" : statusP));
            if (absolutePage()) {
                place(controlCard(LOCHLAN, "Room Lights", true, true),
                        0.07f, 0.12f, 0.22f, 0.25f, 0.18f);
                place(controlCard(MACHINE_SW, "Machine Light",
                        false, false),
                        0.38f, 0.09f, 0.22f, 0.43f, 0.28f);
                place(camera, 0.82f, 0.12f, 0.19f, 0.44f, 0.32f);
                place(layerCard, 0.82f, 0.40f, 0.17f, 0.43f, 0.46f);
                // Long file card lower-left, leader to the bed.
                place(fileCard, 0.07f, 0.64f, 0.42f, 0.43f, 0.47f);
                placeFull(printerRow, 0.86f);
            } else body.addView(printerRow);
        }

        private void cameraDialog() {
            try {
                final Dialog d = new Dialog(act);
                LinearLayout box = new LinearLayout(act);
                box.setOrientation(LinearLayout.VERTICAL);
                box.setBackground(glassBg());
                box.setPadding(dp(22), dp(18), dp(22), dp(18));
                box.addView(tv("AD5X Camera", 22, Color.WHITE, true));
                String cam = state("sensor.ad5x_camara_estado");
                box.addView(tv(cam == null
                        ? "Camera installing ~Dec 24 — no stream yet."
                        : "Camera state: " + cam,
                        16, Color.WHITE, false));
                box.addView(controlCard(MACHINE_SW,
                        "Machine Light", false, false));
                box.addView(controlCard(LOCHLAN,
                        "Room Lights", true, true));
                Button close = pill("Close", true);
                close.setOnClickListener(new OnClickListener() {
                    public void onClick(View v) { d.dismiss(); }
                });
                box.addView(close);
                d.setContentView(box);
                if (d.getWindow() != null)
                    d.getWindow().setBackgroundDrawable(
                            new android.graphics.drawable.ColorDrawable(
                                    Color.TRANSPARENT));
                d.show();
            } catch (Exception e) {
                toast("Camera popup failed: " + e.getMessage());
            }
        }

        /** Weather: text/imagery-led, no cards (Matthew Dec 23).
         *  Station data wins; dynamic sky/precip from the weather
         *  routine; forecast via get_forecasts, omitted if absent
         *  (never error text). */
        private TextView wxText(String s, float size, boolean bold,
                int alpha) {
            // Weather ink is ALWAYS white on a dark scrim -- theme
            // text remap made Frank Miller / Dr Seuss unreadable
            // (dark ink on busy light plates, Matthew Dec 23).
            TextView t = new TextView(act);
            t.setText(s);
            t.setTextSize(size);
            t.setTextColor(Color.argb(alpha, 255, 255, 255));
            t.setIncludeFontPadding(false);
            t.setTypeface(theme.font == 1
                    ? android.graphics.Typeface.SERIF
                    : theme.font == 2
                    ? android.graphics.Typeface.MONOSPACE
                    : android.graphics.Typeface.DEFAULT,
                    bold ? android.graphics.Typeface.BOLD
                    : android.graphics.Typeface.NORMAL);
            t.setShadowLayer(dp(4), 0, dp(2), Color.argb(230, 0, 0, 0));
            return t;
        }
        private void pageWeather(LinearLayout body) {
            fetchForecast();
            String cond = state("weather.home");
            LinearLayout wrap = new LinearLayout(act);
            wrap.setOrientation(LinearLayout.VERTICAL);
            wrap.setPadding(dp(26), dp(14), dp(26), dp(12));
            wrap.setClickable(true);
            GradientDrawable scrim = new GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{Color.argb(168, 4, 10, 22),
                            Color.argb(120, 4, 10, 22)});
            scrim.setCornerRadius(dp(14));
            wrap.setBackground(scrim);
            wrap.addView(wxText("Forest View Park Plan", 17, true, 255));
            LinearLayout hero = new LinearLayout(act);
            hero.setOrientation(LinearLayout.HORIZONTAL);
            hero.setGravity(Gravity.CENTER_VERTICAL);
            hero.addView(wxText(num(wxState("temperature"), "°"),
                    portrait() ? 64 : 88, true, 255));
            LinearLayout heroSide = new LinearLayout(act);
            heroSide.setOrientation(LinearLayout.VERTICAL);
            heroSide.setPadding(dp(22), 0, 0, 0);
            heroSide.addView(wxText(cond == null ? "" : cond, 30,
                    true, 255));
            heroSide.addView(wxText("Feels "
                    + num(wxState("feels_like"), "°F")
                    + "  ·  Humidity " + num(wxState("humidity"), "%")
                    + "  ·  Dew " + num(wxState("dew_point"), "°F"),
                    17, false, 235));
            heroSide.addView(wxText(moonPhase(), 16, false, 220));
            hero.addView(heroSide);
            wrap.addView(hero);
            // Detail lines as plain text columns, no card grid.
            String[][] cols = {
                {"Wind", num(wxState("wind_speed"), " mph")
                    + "  gust " + num(wxState("wind_gust"), " mph")},
                {"Direction", num(wxState("wind_direction"), "°")},
                {"Pressure",
                    num(wxState("relative_pressure"), " inHg")},
                {"Rain today", num(wxState("daily_rain"), " in")
                    + "  rate " + num(wxState(
                            "precipitation_intensity"), " in/h")},
                {"UV / Solar", num(wxState("uv_index"), "")
                    + "  ·  " + num(wxState("irradiance"), " W/m²")},
                {"Indoor", num(wxState("inside_temperature"), "°F")
                    + "  ·  " + num(wxState("humidity_indoor"), "%")},
            };
            int per = portrait() ? 2 : 3;
            for (int i = 0; i < cols.length; i += per) {
                LinearLayout row = new LinearLayout(act);
                row.setOrientation(LinearLayout.HORIZONTAL);
                for (int j = i; j < Math.min(i + per, cols.length); j++) {
                    LinearLayout cell = new LinearLayout(act);
                    cell.setOrientation(LinearLayout.VERTICAL);
                    cell.setPadding(0, dp(10), dp(18), 0);
                    TextView lab = wxText(
                            cols[j][0].toUpperCase(Locale.US),
                            12.5f, true, 210);
                    lab.setLetterSpacing(0.08f);
                    cell.addView(lab);
                    cell.addView(wxText(cols[j][1], 23, true, 255));
                    row.addView(cell,
                            new LinearLayout.LayoutParams(0, -2, 1f));
                }
                wrap.addView(row);
            }
            JSONArray fc = forecastDaily;
            if (fc == null)
                fc = attrs("weather.home").optJSONArray("forecast");
            if (fc != null && fc.length() > 0) {
                TextView lab = wxText("FORECAST", 12.5f, true, 210);
                lab.setLetterSpacing(0.08f);
                lab.setPadding(0, dp(20), 0, dp(4));
                wrap.addView(lab);
                LinearLayout row = new LinearLayout(act);
                row.setOrientation(LinearLayout.HORIZONTAL);
                String[] dows = {"Sun","Mon","Tue","Wed","Thu","Fri","Sat"};
                int shown = 0;
                for (int i = 0; i < fc.length() && shown < 6; i++) {
                    JSONObject d = fc.optJSONObject(i);
                    if (d == null) continue;
                    String day = "";
                    try {
                        java.util.Calendar cal =
                                java.util.Calendar.getInstance();
                        cal.setTime(new SimpleDateFormat(
                                "yyyy-MM-dd'T'HH:mm:ss",
                                Locale.US).parse(
                                d.optString("datetime", "")
                                        .substring(0, 19)));
                        day = dows[cal.get(
                                java.util.Calendar.DAY_OF_WEEK) - 1];
                    } catch (Exception e) { day = ""; }
                    LinearLayout cell = new LinearLayout(act);
                    cell.setOrientation(LinearLayout.VERTICAL);
                    cell.addView(wxText(day, 15, true, 230));
                    cell.addView(wxText(
                            num(String.valueOf(d.optDouble(
                                    "temperature", Double.NaN)), "°")
                            + " / " + num(String.valueOf(d.optDouble(
                                    "templow", Double.NaN)), "°"),
                            20, true, 255));
                    cell.addView(wxText(
                            d.optString("condition", ""), 14,
                            false, 225));
                    row.addView(cell,
                            new LinearLayout.LayoutParams(0, -2, 1f));
                    shown++;
                }
                if (shown > 0) wrap.addView(row);
            }
            body.addView(wrap);
        }

        private String moonPhase() {
            double synodic = 29.53058867;
            double knownNew = 947182440000.0; // Jan 6 2000 new moon
            double age = ((System.currentTimeMillis() - knownNew)
                    / 86400000.0) % synodic;
            if (age < 0) age += synodic;
            String[] names = {"New Moon", "Waxing Crescent",
                    "First Quarter", "Waxing Gibbous", "Full Moon",
                    "Waning Gibbous", "Last Quarter", "Waning Crescent"};
            int idx = (int) Math.floor((age / synodic) * 8 + 0.5) % 8;
            return names[idx]; // no crescent icon (Matthew Dec 23)
        }

        /** String strand along a physical run in the new plate.
         *  Plate bulbs are dark/unlit; overlay lights them in place
         *  with per-bulb variance + gentle twinkle + wind sway. */
        private void strand(String key, String id, float[] pts) {
            bg.strand(key, pts, isOn(id) ? 1f : 0f);
        }
        // Bulb FIXTURE centers extracted from the current
        // plate (original-backyard-v6) by visual grounding,
        // Dec 24 v2.15.7 -- see HaFmt for the arrays. The
        // v2.15.6 arrays were Matthew's markup STROKE samples:
        // they rode the wire, so the orbs lit the line while
        // the real bulbs hung dark below it (his Dec 24
        // close-ups). drawStrands lights EACH point exactly --
        // no arc interpolation, sway capped at 1.5px.
        // Overhead = ONLY the two locked orange-line runs in
        // the shed-gazebo gap, 6 bulbs each (fix 7 regression:
        // v2.15.6 points drifted back over the shed top).
        private static final float[] STR_GARDEN = HaFmt.STR_GARDEN;
        private static final float[] STR_OVER_A = HaFmt.STR_OVER_A;
        private static final float[] STR_OVER_B = HaFmt.STR_OVER_B;
        private static final float[] STR_POOL = HaFmt.STR_POOL;
        // Pub overhead v2.15.6: ONLY the plate's real roof-edge
        // (eave) strand lights -- bulb centers read off the
        // cleaned plate top band. The old corner-sag overlay
        // strands (STR_PUB_L/R) lit the diagonal festoons that
        // Matthew had removed from the plate art; deleted.
        private static final float[] STR_PUB_EAVE = {
            0.009f,0.037f, 0.066f,0.040f, 0.117f,0.038f, 0.150f,0.033f,
            0.170f,0.037f, 0.194f,0.039f, 0.220f,0.036f, 0.280f,0.030f,
            0.340f,0.030f, 0.400f,0.030f, 0.460f,0.030f, 0.520f,0.030f,
            0.580f,0.030f, 0.640f,0.030f, 0.700f,0.030f, 0.760f,0.030f,
            0.767f,0.036f, 0.800f,0.040f, 0.826f,0.038f, 0.853f,0.036f,
            0.889f,0.040f, 0.931f,0.037f, 0.988f,0.033f};

        private void pageBackyard(LinearLayout body) {
            strand("garden", FENCE_GARDEN, STR_GARDEN);
            strand("overheadA", FENCE_OVER, STR_OVER_A);
            strand("overheadB", FENCE_OVER, STR_OVER_B);
            strand("pool", FENCE_POOL, STR_POOL);
            // Temp + moon plain text upper-right, no card.
            TextView t = tv(num(wxState("temperature"), "°F")
                    + "\n" + moonPhase(), 32, Color.WHITE, true);
            t.setGravity(Gravity.RIGHT);
            t.setShadowLayer(dp(3), 0, dp(2), Color.BLACK);
            if (!absolutePage()) {
                body.addView(t, new LinearLayout.LayoutParams(-1, -2));
                body.addView(rowOf(
                        controlCard(FENCE_GARDEN,
                                "Garden Fence", false, false),
                        controlCard(FENCE_OVER,
                                "Overhead Strings", false, false),
                        controlCard(FENCE_POOL,
                                "Pool Fence", false, false)));
            }
            String pool = state(POOL_TEMP);
            LinearLayout poolCard = statCard("Pool Temp",
                    (pool == null || pool.equals("unavailable"))
                            ? "Offline" : num(pool, "°F"));
            LinearLayout pub = glassCard();
            pub.addView(tv("Pub Shed  ›", 22, Color.WHITE, true));
            pub.addView(tv("Bar lights, RGB strip, overhead strands",
                    15, Color.argb(200, 255, 255, 255), false));
            pub.setOnClickListener(new OnClickListener() {
                public void onClick(View v) { go("Pub Shed"); }
            });
            if (absolutePage()) {
                place(t, 0.84f, 0.10f, 0.15f);
                place(controlCard(FENCE_GARDEN,
                        "Garden Fence", false, false),
                        0.06f, 0.28f, 0.24f, 0.35f, 0.76f);
                place(controlCard(FENCE_OVER,
                        "Overhead Strings", false, false),
                        0.39f, 0.16f, 0.26f, 0.58f, 0.52f);
                place(controlCard(FENCE_POOL,
                        "Pool Fence", false, false),
                        0.75f, 0.30f, 0.24f, 0.91f, 0.69f);
                place(pub, 0.30f, 0.40f, 0.20f, 0.46f, 0.58f);
                place(poolCard, 0.52f, 0.72f, 0.17f, 0.69f, 0.79f);
                return;
            }
            View sp = new View(act);
            body.addView(sp, new LinearLayout.LayoutParams(-1, dp(90)));
            body.addView(rowOf(poolCard, pub));
        }

        private void pagePub(LinearLayout body) {
            // v2.15.6: lit signs are PHOTO MASKS extracted from
            // Matthew's own lit-sign photos, placed at his
            // markup-measured coords (mockups v2-v5 approved).
            // Miller full sign incl. underline swoosh; I.C.
            // Light clipped by the door frame at top; bottle
            // clipped by the door frame at right.
            bg.photoGlow("bar1a", 1, HaFmt.MASK_RECTS[1][0],
                    HaFmt.MASK_RECTS[1][1], HaFmt.MASK_RECTS[1][2],
                    HaFmt.MASK_RECTS[1][3],
                    isOn(BAR1) ? 1f : 0f, -1f, -1f);
            bg.photoGlow("bar1b", 2, HaFmt.MASK_RECTS[2][0],
                    HaFmt.MASK_RECTS[2][1], HaFmt.MASK_RECTS[2][2],
                    HaFmt.MASK_RECTS[2][3],
                    isOn(BAR1) ? 1f : 0f, 0.1111f, -1f);
            bg.photoGlow("bar2", 3, HaFmt.MASK_RECTS[3][0],
                    HaFmt.MASK_RECTS[3][1], HaFmt.MASK_RECTS[3][2],
                    HaFmt.MASK_RECTS[3][3],
                    isOn(BAR2) ? 1f : 0f, -1f, 0.7175f);
            strand("pubover", FENCE_OVER, STR_PUB_EAVE);
            // RGB strip under TV shelf: animated flow in HA color.
            JSONArray rgb = attrs(BAR_RGB).optJSONArray("rgb_color");
            int base = (rgb != null && rgb.length() == 3)
                    ? Color.rgb(rgb.optInt(0), rgb.optInt(1),
                            rgb.optInt(2))
                    : Color.rgb(255, 0, 180);
            bg.rgbStrip(isOn(BAR_RGB)
                    ? brightness(BAR_RGB) / 255f : 0f, base,
                    0.330f, 0.460f, 0.710f);
            if (absolutePage()) {
                place(controlCard(BAR1, "Bar Lights #1", false, false),
                        0.07f, 0.14f, 0.21f, 0.36f, 0.22f);
                place(controlCard(FENCE_OVER,
                        "Overhead Strings", false, false),
                        0.80f, 0.12f, 0.21f, 0.90f, 0.06f);
                place(controlCard(BAR2, "Bar Lights #2", false, false),
                        0.80f, 0.42f, 0.21f, 0.70f, 0.26f);
                place(controlCard(BAR_RGB, "Bar Wall RGB", true, true),
                        0.07f, 0.62f, 0.24f, 0.45f, 0.46f);
                return;
            }
            body.addView(rowOf(
                    controlCard(BAR1, "Bar Lights #1", false, false),
                    controlCard(FENCE_OVER,
                            "Overhead Strings", false, false),
                    controlCard(BAR2, "Bar Lights #2", false, false)));
            View sp = new View(act);
            body.addView(sp, new LinearLayout.LayoutParams(-1, dp(150)));
            body.addView(rowOf(
                    controlCard(BAR_RGB, "Bar Wall RGB", true, true)));
        }

        private void pageSettings(LinearLayout body) {
            // Theme picker lives in HA Settings (not Fridge Hub Settings).
            LinearLayout tc = glassCard();
            tc.addView(tv("HA Theme", 24, Color.WHITE, true));
            tc.addView(tv("Plates, cards and glows restyle together. "
                    + "Original is the default.", 15,
                    Color.argb(210, 255, 255, 255), false));
            for (int i = 0; i < THEMES.length; i += 2) {
                LinearLayout row = new LinearLayout(act);
                row.setOrientation(LinearLayout.HORIZONTAL);
                for (int j = i; j < Math.min(i + 2, THEMES.length); j++) {
                    final Theme t = THEMES[j];
                    Button b = pill((t.id.equals(theme.id) ? "\u2713 " : "")
                            + t.name, t.id.equals(theme.id));
                    b.setOnClickListener(new OnClickListener() {
                        public void onClick(View v) {
                            prefs.edit().putString("ha_theme", t.id).apply();
                            applyTheme(t.id);
                            render();
                        }
                    });
                    LinearLayout.LayoutParams lp =
                            new LinearLayout.LayoutParams(0, dp(52), 1f);
                    lp.setMargins(dp(4), dp(4), dp(4), dp(4));
                    row.addView(b, lp);
                }
                tc.addView(row);
            }
            Button testBtn = pill("TEST effects (dawn/day/dusk/night, "
                    + "rain, snow, glows, porch)", true);
            testBtn.setOnClickListener(new OnClickListener() {
                public void onClick(View v) { testStep = 0; go("Test"); }
            });
            LinearLayout.LayoutParams tlp =
                    new LinearLayout.LayoutParams(-1, dp(56));
            tlp.setMargins(dp(4), dp(10), dp(4), dp(4));
            tc.addView(testBtn, tlp);
            body.addView(rowOf(tc));
            LinearLayout c = glassCard();
            c.addView(tv("Home Assistant Settings", 24, Color.WHITE, true));
            c.addView(tv("Config for the HA side only. Token is stored "
                    + "in app prefs on this device, never logged or "
                    + "shared.", 15, Color.argb(210, 255, 255, 255),
                    false));
            c.addView(tv("HA base URL", 16, WARM, true));
            final EditText urlF = new EditText(act);
            urlF.setText(baseUrl());
            urlF.setTextColor(theme.text);
            urlF.setSingleLine(true);
            c.addView(urlF);
            c.addView(tv("Long-lived access token", 16, WARM, true));
            final EditText tokF = new EditText(act);
            tokF.setText(token());
            tokF.setTextColor(theme.text);
            tokF.setSingleLine(true);
            tokF.setInputType(InputType.TYPE_CLASS_TEXT
                    | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            tokF.setHint("Paste token from HA profile > Security");
            tokF.setHintTextColor(Color.argb(160, 255, 255, 255));
            c.addView(tokF);
            c.addView(tv("Poll interval (seconds)", 16, WARM, true));
            final EditText pollF = new EditText(act);
            pollF.setText(String.valueOf(pollSec()));
            pollF.setTextColor(theme.text);
            pollF.setSingleLine(true);
            pollF.setInputType(InputType.TYPE_CLASS_NUMBER);
            c.addView(pollF);
            final TextView result = tv(status, 16, Color.WHITE, false);
            LinearLayout btns = new LinearLayout(act);
            btns.setOrientation(LinearLayout.HORIZONTAL);
            Button save = pill("Save", true);
            save.setOnClickListener(new OnClickListener() {
                public void onClick(View v) {
                    int poll = 15;
                    try {
                        poll = Integer.parseInt(
                                pollF.getText().toString().trim());
                    } catch (Exception e) { }
                    prefs.edit()
                            .putString("ha_url",
                                    urlF.getText().toString().trim())
                            .putString("ha_token",
                                    tokF.getText().toString().trim())
                            .putInt("ha_poll_sec",
                                    Math.max(5, Math.min(300, poll)))
                            .apply();
                    result.setText("Saved.");
                    lastPoll = 0;
                    fetchStates();
                }
            });
            Button test = pill("Test Connection", false);
            test.setOnClickListener(new OnClickListener() {
                public void onClick(View v) {
                    // Save first so the test uses what's on screen.
                    prefs.edit()
                            .putString("ha_url",
                                    urlF.getText().toString().trim())
                            .putString("ha_token",
                                    tokF.getText().toString().trim())
                            .apply();
                    result.setText("Testing…");
                    new Thread(new Runnable() {
                        public void run() {
                            try {
                                String r = http("GET", "/api/", null);
                                JSONObject o = new JSONObject(r);
                                final String msg = "Connected: "
                                        + o.optString("message", "OK");
                                act.runOnUiThread(new Runnable() {
                                    public void run() {
                                        result.setText(msg);
                                        status = msg;
                                        lastPoll = 0;
                                        fetchStates();
                                    }
                                });
                            } catch (final Exception e) {
                                act.runOnUiThread(new Runnable() {
                                    public void run() {
                                        result.setText("Failed: "
                                                + e.getMessage());
                                    }
                                });
                            }
                        }
                    }).start();
                }
            });
            Button clear = pill("Clear Token", false);
            clear.setOnClickListener(new OnClickListener() {
                public void onClick(View v) {
                    prefs.edit().remove("ha_token").apply();
                    tokF.setText("");
                    states.clear();
                    result.setText("Token cleared.");
                }
            });
            btns.addView(save, new LinearLayout.LayoutParams(0, -2, 1f));
            btns.addView(test, new LinearLayout.LayoutParams(0, -2, 1f));
            btns.addView(clear, new LinearLayout.LayoutParams(0, -2, 1f));
            c.addView(btns);
            c.addView(result);
            body.addView(rowOf(c));
            LinearLayout qrCard = glassCard();
            qrCard.addView(tv("QR share / import", 20, Color.WHITE, true));
            qrCard.addView(tv("\u26a0 HA QR codes are password-"
                    + "equivalent (address + token). Family only.",
                    15, Color.rgb(255, 150, 130), true));
            LinearLayout qrBtns = new LinearLayout(act);
            qrBtns.setOrientation(LinearLayout.HORIZONTAL);
            Button shareQr = pill("Share QR", true);
            shareQr.setOnClickListener(new OnClickListener() {
                public void onClick(View v) { shareHaQr(); }
            });
            Button importQr = pill("Import QR (scan)", false);
            importQr.setOnClickListener(new OnClickListener() {
                public void onClick(View v) { host.scanHaQr(); }
            });
            qrBtns.addView(shareQr,
                    new LinearLayout.LayoutParams(0, -2, 1f));
            qrBtns.addView(importQr,
                    new LinearLayout.LayoutParams(0, -2, 1f));
            qrCard.addView(qrBtns);
            final EditText pasteF = new EditText(act);
            pasteF.setHint("…or paste an HA setup code");
            pasteF.setTextColor(Color.WHITE);
            pasteF.setHintTextColor(Color.argb(160, 255, 255, 255));
            pasteF.setSingleLine(true);
            qrCard.addView(pasteF);
            Button importPaste = pill("Import pasted code", false);
            importPaste.setOnClickListener(new OnClickListener() {
                public void onClick(View v) {
                    try {
                        SetupCode.HaPayload hp = SetupCode.decodeHa(
                                pasteF.getText().toString());
                        prefs.edit().putString("ha_url", hp.url)
                                .putString("ha_token", hp.token)
                                .putInt("ha_poll_sec", hp.pollSec)
                                .apply();
                        pasteF.setText("");
                        toast("HA setup imported — testing…");
                        status = "HA setup imported";
                        lastPoll = 0;
                        render();
                        fetchStates();
                    } catch (Exception e) {
                        toast(e.getMessage());
                    }
                }
            });
            qrCard.addView(importPaste);
            // Address-only QR (no token): safe to show anyone on LAN.
            try {
                ImageView addrQr = new ImageView(act);
                addrQr.setImageBitmap(qrBitmap(baseUrl()));
                addrQr.setBackgroundColor(Color.WHITE);
                addrQr.setPadding(dp(8), dp(8), dp(8), dp(8));
                LinearLayout.LayoutParams alp =
                        new LinearLayout.LayoutParams(dp(170), dp(170));
                alp.gravity = Gravity.CENTER_HORIZONTAL;
                alp.setMargins(0, dp(12), 0, dp(4));
                qrCard.addView(addrQr, alp);
                TextView addrCap = tv("HA address only (no token): "
                        + baseUrl(), 14,
                        Color.argb(210, 255, 255, 255), false);
                addrCap.setGravity(Gravity.CENTER);
                qrCard.addView(addrCap);
            } catch (Exception e) { }
            body.addView(rowOf(qrCard));
            LinearLayout map = glassCard();
            map.addView(tv("Entity mapping", 20, Color.WHITE, true));
            map.addView(tv(
                    "Sensi: " + SENSI + "\n"
                    + "Living/Dining: " + LIVING + ", " + DINING + "\n"
                    + "Rooms: Lochlan, Keegan, Game Front/Rear, Family\n"
                    + "Printer: Machine Light " + MACHINE_SW
                    + ", Room Lights " + LOCHLAN + ", sensor.ad5x_*\n"
                    + "Backyard: fence garden/pool/overhead switches, "
                    + "pool temp " + POOL_TEMP + "\n"
                    + "Pub Shed: " + BAR1 + ", " + BAR2 + ", " + BAR_RGB
                    + "\nEcoFlow: " + ECO + "*\n"
                    + "Weather: Forest View Park Plan (" + WX + "*), "
                    + "weather.home",
                    15, Color.argb(220, 255, 255, 255), false));
            body.addView(rowOf(map));
        }
    }

    /** Background plate + dynamic glow/weather overlay engine.
     *  v2.15.0: plates carry every switchable light OFF/unlit;
     *  glow is overlay-only (darkening masks deleted -- visible
     *  rectangles, Matthew Dec 23). Animated values fade between
     *  targets; strands twinkle/sway, neons strike-flicker, RGB
     *  flows, sky/precip/fog follow the weather routine. */
    static class BgFrame extends FrameLayout {
        static class Fx {
            String key; int kind; // 0 point 1 window 2 neon 3 photo mask
            float x, y, w, h, target;
            int color;
            int mask; // photo mask id (kind 3): 1 Miller 2 IC 3 bottle
            float clipTop = -1f, clipRight = -1f; // plate-normalized
        }
        // Photo-mask bitmaps + premultiplied-blur halos, decoded
        // once (v2.15.6 pub signs from Matthew's lit photos).
        // v2.15.7 fix 5: v2.15.6 decoded ~26MB of mask PNGs
        // lazily INSIDE dispatchDraw the first time Bar Lights
        // #1 lit -- OutOfMemoryError is an Error, not an
        // Exception, so nothing caught it and the app closed
        // (and crash-looped on Pub entry while #1 stayed on).
        // Now: assets are downscaled to ~2x display size
        // (~2.2MB total decoded), decode happens up front in
        // ensureMasks (called from render(), inside its
        // try/catch), every failure path catches Throwable,
        // and a failed decode permanently falls back to the
        // pre-v2.15.6 kind-2 neon glow for that sign.
        private static android.graphics.Bitmap[] maskBmp;
        private static android.graphics.Bitmap[] maskHalo;
        private static boolean maskFailed;
        static boolean ensureMasks(android.content.res.Resources res) {
            if (maskBmp != null) return true;
            if (maskFailed) return false;
            try {
                int[] core = {0, R.drawable.mask_miller_lite,
                        R.drawable.mask_ic_light,
                        R.drawable.mask_ic_bottle};
                int[] halo = {0, R.drawable.mask_miller_lite_halo,
                        R.drawable.mask_ic_light_halo,
                        R.drawable.mask_ic_bottle_halo};
                android.graphics.Bitmap[] b =
                        new android.graphics.Bitmap[4];
                android.graphics.Bitmap[] h =
                        new android.graphics.Bitmap[4];
                for (int i = 1; i <= 3; i++) {
                    b[i] = android.graphics.BitmapFactory
                            .decodeResource(res, core[i]);
                    h[i] = android.graphics.BitmapFactory
                            .decodeResource(res, halo[i]);
                    if (b[i] == null) throw new IllegalStateException(
                            "mask decode returned null: " + i);
                }
                maskBmp = b; maskHalo = h;
                return true;
            } catch (Throwable t) {
                maskBmp = null; maskHalo = null;
                maskFailed = true;
                return false;
            }
        }
        private void loadMasks() { ensureMasks(getResources()); }
        /** Pre-v2.15.6 neon colors per mask id, used only if a
         *  photo mask can never load: 1 Miller blue, 2 IC Light
         *  yellow, 3 bottle yellow-orange. */
        private static int maskFallbackColor(int mask) {
            if (mask == 1) return Color.rgb(90, 150, 255);
            if (mask == 3) return Color.rgb(255, 160, 50);
            return Color.rgb(255, 205, 60);
        }
        static class StrandFx {
            String key; float[] pts; float target;
        }
        final List<Fx> fxs = new ArrayList<Fx>();
        final List<StrandFx> strands = new ArrayList<StrandFx>();
        // Animated state persists across renders (poll rebuilds UI
        // but BgFrame lives), so fades don't restart every poll.
        final Map<String, Float> anim = new HashMap<String, Float>();
        final Map<String, Long> onSince = new HashMap<String, Long>();
        float darkOverlay = 0f;
        int tintColor = 0; float tintAlpha = 0f;
        int precip = 0; float precipRate = 0f, fog = 0f;
        boolean storm = false, scanBed = false;
        float sunElev = -20f, sunAzim = 180f, moonAge = 14.8f;
        // Sun/moon only on Climate/Home/Backyard/Weather
        // (Matthew Dec 23: moon was persistent on all pages).
        boolean skyBodies = false;
        float moonFx = 0.86f;
        // Sky-silhouette alpha mask for this page (v2.15.7
        // fix 3); set by HaView.render(), null = unclipped.
        android.graphics.Bitmap skyMask;
        float windMph = 0f, gustMph = 0f, windDir = 0f;
        float rgbTarget = 0f; int rgbBase = Color.rgb(255, 0, 180);
        final int[] spoolColors = new int[4];
        boolean spoolsSet = false;
        float rgbX0 = 0.305f, rgbY = 0.408f, rgbX1 = 0.665f;
        private long lastFrame = 0;
        private final ImageView img;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        BgFrame(Activity a) {
            super(a);
            img = new ImageView(a);
            img.setScaleType(ImageView.ScaleType.CENTER_CROP);
            // New plates are calm/crisp: no desaturation (the old
            // 0.84 grade was for the muddy HDR plates).
            addView(img, new LayoutParams(-1, -1));
            setClickable(false);
        }
        void setImage(int res) {
            try { img.setImageResource(res); }
            catch (Exception e) { img.setImageDrawable(null); }
        }
        void beginFrame() {
            fxs.clear(); strands.clear();
            darkOverlay = 0f; tintAlpha = 0f; precip = 0;
            precipRate = 0f; fog = 0f; storm = false; scanBed = false;
            rgbTarget = 0f; spoolsSet = false;
            skyBodies = false; moonFx = 0.86f;
        }
        // Plate-normalized -> view px through CENTER_CROP of the
        // 16:9 plate, so glow coords land on the art at any stage
        // aspect (strand drift root cause, Dec 23).
        private float dispW(int w, int h) {
            return Math.max(w, h * 16f / 9f);
        }
        private float dispH(int w, int h) {
            return Math.max(h, w * 9f / 16f);
        }
        private float mapX(float x, int w, int h) {
            float dw = dispW(w, h);
            return x * dw - (dw - w) / 2f;
        }
        private float mapY(float y, int w, int h) {
            float dh = dispH(w, h);
            return y * dh - (dh - h) / 2f;
        }
        private void addFx(String key, int kind, float x, float y,
                float w, float h, int color, float target) {
            Fx f = new Fx();
            f.key = key; f.kind = kind; f.x = x; f.y = y;
            f.w = w; f.h = h; f.color = color; f.target = target;
            fxs.add(f);
            if (!anim.containsKey(key)) anim.put(key, 0f);
        }
        void pointGlow(String key, float cx, float cy, float r,
                int color, float target) {
            addFx(key, 0, cx, cy, r, r, color, target);
        }
        void windowGlow(String key, float x, float y, float w, float h,
                int color, float target) {
            addFx(key, 1, x, y, w, h, color, target);
        }
        void neonGlow(String key, float x, float y, float w, float h,
                int color, float target) {
            addFx(key, 2, x, y, w, h, color, target);
        }
        /** Photo-mask lit sign (v2.15.6): real lit-sign photo
         *  cutout at plate coords, optional door-frame clip
         *  (clipTop = min plate y, clipRight = max plate x). */
        void photoGlow(String key, int mask, float x, float y,
                float w, float h, float target, float clipTop,
                float clipRight) {
            Fx f = new Fx();
            f.key = key; f.kind = 3; f.x = x; f.y = y; f.w = w;
            f.h = h; f.target = target; f.mask = mask;
            f.clipTop = clipTop; f.clipRight = clipRight;
            fxs.add(f);
            if (!anim.containsKey(key)) anim.put(key, 0f);
        }
        void strand(String key, float[] pts, float target) {
            StrandFx st = new StrandFx();
            st.key = key; st.pts = pts; st.target = target;
            strands.add(st);
            if (!anim.containsKey(key)) anim.put(key, 0f);
        }
        void rgbStrip(float target, int base, float x0, float y,
                float x1) {
            rgbTarget = target; rgbBase = base;
            rgbX0 = x0; rgbY = y; rgbX1 = x1;
            if (!anim.containsKey("rgb")) anim.put("rgb", 0f);
        }
        boolean dynamicActive() {
            if (precip > 0 || fog > 0.02f || scanBed) return true;
            for (Fx f : fxs) {
                float cur = anim.containsKey(f.key)
                        ? anim.get(f.key) : 0f;
                if (Math.abs(cur - f.target) > 0.01f) return true;
                if (f.target > 0.02f) return true; // shimmer/twinkle
            }
            for (StrandFx st : strands)
                if (st.target > 0.02f || anim.get(st.key) > 0.02f)
                    return true;
            return rgbTarget > 0.02f
                    || (anim.containsKey("rgb") && anim.get("rgb") > 0.02f);
        }
        private float step(String key, float target, float dt,
                float rate) {
            float cur = anim.containsKey(key) ? anim.get(key) : 0f;
            float k = 1f - (float) Math.exp(-dt * rate);
            cur += (target - cur) * k;
            if (Math.abs(target - cur) < 0.004f) cur = target;
            anim.put(key, cur);
            // Neon strike timing: stamp when crossing on.
            if (target > 0.5f && cur < 0.9f
                    && !onSince.containsKey(key))
                onSince.put(key, System.currentTimeMillis());
            if (target <= 0.5f) onSince.remove(key);
            return cur;
        }
        private int withAlpha(int color, float a) {
            return Color.argb((int) (Math.max(0f, Math.min(1f, a)) * 255),
                    Color.red(color), Color.green(color),
                    Color.blue(color));
        }
        @Override protected void dispatchDraw(Canvas canvas) {
            super.dispatchDraw(canvas);
            int w = getWidth(), h = getHeight();
            if (w == 0 || h == 0) return;
            long now = System.currentTimeMillis();
            float dt = lastFrame == 0 ? 0.066f
                    : Math.min(0.25f, (now - lastFrame) / 1000f);
            lastFrame = now;
            // Sky tint gradient (stronger up top).
            if (tintAlpha > 0.01f) {
                paint.setShader(new android.graphics.LinearGradient(
                        0, 0, 0, h,
                        withAlpha(tintColor, tintAlpha),
                        withAlpha(tintColor, tintAlpha * 0.35f),
                        Shader.TileMode.CLAMP));
                paint.setStyle(Paint.Style.FILL);
                canvas.drawRect(0, 0, w, h, paint);
                paint.setShader(null);
            }
            drawSunMoon(canvas, w, h);
            // Glows.
            for (Fx f : fxs) {
                float a = step(f.key, f.target, dt,
                        f.kind == 2 || f.kind == 3 ? 7f : 3.2f)
                        * theme.glowScale;
                if (a <= 0.01f) continue;
                if (f.kind == 2 || f.kind == 3)
                    a *= neonFlicker(f.key, now);
                if (a <= 0.01f) continue;
                if (f.kind == 3) {
                    // Photo mask: premultiplied-blur halo layer
                    // (expanded, dimmer) + core cutout, with
                    // door-frame clipping -- mockup v2-v5 method.
                    // v2.15.7 fix 5: the whole block is guarded
                    // by catch (Throwable) -- a decode/draw Error
                    // here must NEVER kill the process again; it
                    // disables photo masks and falls back to the
                    // kind-2 neon glow for this sign.
                    boolean drawn = false;
                    try {
                        loadMasks();
                        android.graphics.Bitmap core =
                                !maskFailed && maskBmp != null
                                        && f.mask >= 1 && f.mask <= 3
                                        ? maskBmp[f.mask] : null;
                        if (core != null) {
                            android.graphics.Bitmap halo =
                                    maskHalo[f.mask];
                            float x0 = mapX(f.x, w, h),
                                    y0 = mapY(f.y, w, h);
                            float x1 = mapX(f.x + f.w, w, h);
                            float y1 = mapY(f.y + f.h, w, h);
                            canvas.save();
                            float cl = 0f, ct = 0f, cr = w, cb = h;
                            if (f.clipTop > 0f)
                                ct = mapY(f.clipTop, w, h);
                            if (f.clipRight > 0f)
                                cr = mapX(f.clipRight, w, h);
                            canvas.clipRect(cl, ct, cr, cb);
                            if (halo != null) {
                                float ex = (x1 - x0) * 0.10f;
                                float ey = (y1 - y0) * 0.10f;
                                paint.setAlpha((int) (Math.min(1f, a)
                                        * 0.55f * 255));
                                canvas.drawBitmap(halo, null,
                                        new RectF(x0 - ex, y0 - ey,
                                                x1 + ex, y1 + ey), paint);
                            }
                            paint.setAlpha((int) (Math.min(1f, a)
                                    * 255));
                            canvas.drawBitmap(core, null,
                                    new RectF(x0, y0, x1, y1), paint);
                            paint.setAlpha(255);
                            canvas.restore();
                            drawn = true;
                        }
                    } catch (Throwable t) {
                        maskFailed = true;
                        try { canvas.restore(); }
                        catch (Throwable t2) { /* no save pending */ }
                    }
                    if (!drawn) {
                        Fx fb = new Fx();
                        fb.x = f.x; fb.y = f.y; fb.w = f.w; fb.h = f.h;
                        fb.color = maskFallbackColor(f.mask);
                        drawNeon(canvas, fb, a, w, h);
                    }
                } else if (f.kind == 0) {
                    float cx = mapX(f.x, w, h), cy = mapY(f.y, w, h);
                    float r = f.w * dispW(w, h);
                    paint.setShader(new RadialGradient(cx, cy, r,
                            withAlpha(f.color, a * 0.75f),
                            Color.TRANSPARENT, Shader.TileMode.CLAMP));
                    paint.setStyle(Paint.Style.FILL);
                    canvas.drawCircle(cx, cy, r, paint);
                    paint.setShader(null);
                    paint.setColor(withAlpha(Color.rgb(255, 240, 210),
                            a * 0.9f));
                    canvas.drawCircle(cx, cy, Math.max(2.5f, w * 0.004f),
                            paint);
                } else if (f.kind == 2) {
                    drawNeon(canvas, f, a, w, h);
                } else {
                    // Feathered rect fill: layered insets, no hard
                    // rectangle edge ever (mask complaint).
                    float x0 = mapX(f.x, w, h), y0 = mapY(f.y, w, h);
                    float x1 = mapX(f.x + f.w, w, h);
                    float y1 = mapY(f.y + f.h, w, h);
                    float cx = (x0 + x1) / 2f, cy = (y0 + y1) / 2f;
                    float r = Math.max(x1 - x0, y1 - y0) * 0.85f;
                    paint.setShader(new RadialGradient(cx, cy, r,
                            withAlpha(f.color, a * 0.62f),
                            Color.TRANSPARENT, Shader.TileMode.CLAMP));
                    paint.setStyle(Paint.Style.FILL);
                    canvas.drawRect(x0 - r * 0.35f, y0 - r * 0.35f,
                            x1 + r * 0.35f, y1 + r * 0.35f, paint);
                    paint.setShader(null);
                    int layers = 5;
                    for (int i = layers; i >= 1; i--) {
                        float t = i / (float) layers;
                        float inset = (1f - t) * Math.min(x1 - x0,
                                y1 - y0) * 0.30f;
                        float rad = Math.min(x1 - x0, y1 - y0) * 0.10f;
                        paint.setColor(withAlpha(
                                Color.rgb(255, 214, 150),
                                a * 0.20f));
                        canvas.drawRoundRect(new RectF(
                                x0 + inset, y0 + inset,
                                x1 - inset, y1 - inset),
                                rad, rad, paint);
                    }
                }
            }
            if (spoolsSet) drawSpools(canvas, w, h);
            drawStrands(canvas, w, h, now, dt);
            drawRgb(canvas, w, h, now, dt);
            if (scanBed) { // printer hologram scan line sweep
                float t = (now % 2400) / 2400f;
                float y = mapY(0.38f + t * 0.16f, w, h);
                paint.setColor(withAlpha(Color.rgb(0, 220, 255), 0.55f));
                paint.setStrokeWidth(Math.max(2f, h / 300f));
                paint.setStyle(Paint.Style.STROKE);
                canvas.drawLine(mapX(0.345f, w, h), y,
                        mapX(0.515f, w, h), y, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            drawPrecip(canvas, w, h, now);
            if (fog > 0.02f) {
                paint.setShader(new android.graphics.LinearGradient(
                        0, h * 0.35f, 0, h,
                        Color.TRANSPARENT,
                        withAlpha(Color.rgb(210, 220, 235), fog),
                        Shader.TileMode.CLAMP));
                canvas.drawRect(0, 0, w, h, paint);
                paint.setShader(null);
            }
            if (storm) { // rare subtle lightning flash
                long slot = now / 7000;
                java.util.Random r = new java.util.Random(slot * 7919);
                if (r.nextFloat() < 0.45f) {
                    long ph = now % 7000;
                    if (ph < 90 || (ph > 170 && ph < 240)) {
                        paint.setColor(withAlpha(
                                Color.rgb(220, 230, 255), 0.20f));
                        canvas.drawRect(0, 0, w, h, paint);
                    }
                }
            }
            if (darkOverlay > 0.01f) {
                paint.setColor(withAlpha(Color.rgb(4, 10, 24),
                        darkOverlay));
                canvas.drawRect(0, 0, w, h, paint);
            }
        }
        /** Tint printer spool windings to loaded filament colors.
         *  Slots 1-4 CCW from upper left on the plate. */
        private void drawSpools(Canvas canvas, int w, int h) {
            // Slots 1-4 CCW from upper left, seated on the
            // winding bands (grid-traced; plate windings are
            // neutral grey/white so the tint IS the color).
            float[][] pos = {
                {0.502f, 0.360f}, {0.495f, 0.500f},
                {0.552f, 0.465f}, {0.557f, 0.345f}};
            float dw = dispW(w, h), dh = dispH(w, h);
            for (int i = 0; i < 4; i++) {
                int col = spoolColors[i];
                float cx = mapX(pos[i][0], w, h);
                float cy = mapY(pos[i][1], w, h);
                float rx = dw * 0.020f, ry = dh * 0.052f;
                paint.setStyle(Paint.Style.FILL);
                if (col == 0) { // empty slot: dark hub shadow
                    paint.setColor(Color.argb(120, 10, 10, 12));
                    canvas.drawOval(new RectF(cx - rx, cy - ry,
                            cx + rx, cy + ry), paint);
                    continue;
                }
                paint.setColor(withAlpha(col, 0.52f));
                canvas.drawOval(new RectF(cx - rx, cy - ry,
                        cx + rx, cy + ry), paint);
                // Winding ridges: darker arcs for texture.
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(Math.max(1f, dw / 900f));
                for (int k = -2; k <= 2; k++) {
                    float t = k / 3f;
                    paint.setColor(withAlpha(
                            Color.rgb((int)(Color.red(col) * 0.55f),
                                    (int)(Color.green(col) * 0.55f),
                                    (int)(Color.blue(col) * 0.55f)),
                            0.45f));
                    canvas.drawOval(new RectF(
                            cx - rx * (1f - Math.abs(t) * 0.35f),
                            cy - ry + ry * t * 0.55f,
                            cx + rx * (1f - Math.abs(t) * 0.35f),
                            cy + ry + ry * t * 0.55f), paint);
                }
                paint.setStyle(Paint.Style.FILL);
            }
        }
        /** Neon glow (kind 2): tube-hugging elliptical radial
         *  falloff only -- NO rect fill, NO outline stroke
         *  (boxy blue/yellow masks, Matthew Dec 23). Also the
         *  fallback when a kind-3 photo mask can't load. */
        private void drawNeon(Canvas canvas, Fx f, float a,
                int w, int h) {
            float x0 = mapX(f.x, w, h), y0 = mapY(f.y, w, h);
            float x1 = mapX(f.x + f.w, w, h);
            float y1 = mapY(f.y + f.h, w, h);
            float cx = (x0 + x1) / 2f, cy = (y0 + y1) / 2f;
            float rx = Math.max(8f, (x1 - x0) * 0.58f);
            float ry = Math.max(8f, (y1 - y0) * 0.58f);
            for (int i = 0; i < 3; i++) {
                float bx = x0 + (x1 - x0) * (0.22f + 0.28f * i);
                canvas.save();
                canvas.translate(bx, cy);
                canvas.scale(1f, ry / rx);
                paint.setShader(new RadialGradient(0, 0, rx,
                        withAlpha(f.color, a * 0.40f),
                        Color.TRANSPARENT,
                        Shader.TileMode.CLAMP));
                paint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(0, 0, rx, paint);
                canvas.restore();
            }
            paint.setShader(null);
            // Hot tube core: soft white center wash.
            canvas.save();
            canvas.translate(cx, cy);
            canvas.scale(1f, (ry * 0.45f) / (rx * 0.8f));
            paint.setShader(new RadialGradient(0, 0, rx * 0.8f,
                    withAlpha(Color.WHITE, a * 0.20f),
                    Color.TRANSPARENT, Shader.TileMode.CLAMP));
            canvas.drawCircle(0, 0, rx * 0.8f, paint);
            canvas.restore();
            paint.setShader(null);
        }
        private float neonFlicker(String key, long now) {
            Long since = onSince.get(key);
            if (since == null) return 0.97f
                    + 0.03f * (float) Math.sin(now / 90.0);
            long e = now - since;
            if (e > 700) return 0.97f
                    + 0.03f * (float) Math.sin(now / 90.0);
            // Strike-on: stutter, then catch.
            float[] pat = {0.1f, 0.9f, 0.15f, 0.7f, 0.2f, 1f, 0.5f, 1f};
            int i = (int) (e / 90);
            return i < pat.length ? pat[i] : 1f;
        }
        private void drawSunMoon(Canvas canvas, int w, int h) {
            if (!skyBodies) return;
            // Sun disc by azimuth/elevation when up; moon at
            // night with phase shadow. Subtle, top of frame.
            // v2.15.7 fix 3: the disc is clipped to the page's
            // sky silhouette (skyMask) so it passes BEHIND the
            // tree canopy, rooflines and chimneys instead of
            // floating over them; the daytime disc is now a
            // warm golden sun (it read as a pale moon).
            paint.setStyle(Paint.Style.FILL);
            boolean sun = sunElev > -1f;
            boolean moon = !sun && sunElev < -6f;
            if (!sun && !moon) return;
            float cx, cy, r, haloR;
            if (sun) {
                float fx = Math.max(0.06f, Math.min(0.94f,
                        (sunAzim - 60f) / 240f));
                float fy = Math.max(0.05f,
                        0.34f - sunElev / 130f);
                cx = fx * w; cy = fy * h; r = w * 0.020f;
                haloR = r * 3.2f;
            } else {
                cx = moonFx * w; cy = 0.11f * h; r = w * 0.016f;
                haloR = r * 2.6f;
            }
            if (skyMask == null) {
                drawDisc(canvas, w, h, sun, cx, cy, r);
                return;
            }
            try {
                RectF box = new RectF(cx - haloR, cy - haloR,
                        cx + haloR, cy + haloR);
                int saved = canvas.saveLayer(box, null);
                drawDisc(canvas, w, h, sun, cx, cy, r);
                Paint mp = new Paint();
                mp.setXfermode(new android.graphics.PorterDuffXfermode(
                        android.graphics.PorterDuff.Mode.DST_IN));
                canvas.drawBitmap(skyMask, null, new RectF(
                        mapX(0f, w, h), mapY(0f, w, h),
                        mapX(1f, w, h), mapY(1f, w, h)), mp);
                canvas.restoreToCount(saved);
            } catch (Throwable t) {
                // Mask path must never break the frame: fall
                // back to the unclipped disc.
                try { drawDisc(canvas, w, h, sun, cx, cy, r); }
                catch (Throwable t2) { /* give up quietly */ }
            }
        }
        private void drawDisc(Canvas canvas, int w, int h,
                boolean sun, float cx, float cy, float r) {
            paint.setStyle(Paint.Style.FILL);
            if (sun) {
                // Warm golden halo + hot core with a golden
                // rim -- unmistakably the sun (v2.15.7 fix 3;
                // the old pale cream disc read as the moon).
                paint.setShader(new RadialGradient(cx, cy,
                        r * 3.2f, withAlpha(Color.rgb(255, 196, 92),
                                0.55f), Color.TRANSPARENT,
                        Shader.TileMode.CLAMP));
                canvas.drawCircle(cx, cy, r * 3.2f, paint);
                paint.setShader(null);
                paint.setShader(new RadialGradient(
                        cx - r * 0.25f, cy - r * 0.25f, r * 1.45f,
                        withAlpha(Color.rgb(255, 246, 205), 0.98f),
                        withAlpha(Color.rgb(255, 183, 64), 0.98f),
                        Shader.TileMode.CLAMP));
                canvas.drawCircle(cx, cy, r, paint);
                paint.setShader(null);
            } else {
                paint.setShader(new RadialGradient(cx, cy,
                        r * 2.6f, withAlpha(Color.rgb(200, 215, 255),
                                0.35f), Color.TRANSPARENT,
                        Shader.TileMode.CLAMP));
                canvas.drawCircle(cx, cy, r * 2.6f, paint);
                paint.setShader(null);
                // Textured disc: limb shading + craters (flat
                // white disc complaint, Matthew Dec 23).
                paint.setShader(new RadialGradient(
                        cx - r * 0.35f, cy - r * 0.35f, r * 1.5f,
                        withAlpha(Color.rgb(245, 248, 255), 0.96f),
                        withAlpha(Color.rgb(168, 180, 205), 0.96f),
                        Shader.TileMode.CLAMP));
                canvas.drawCircle(cx, cy, r, paint);
                paint.setShader(null);
                canvas.save();
                Path clip = new Path();
                clip.addCircle(cx, cy, r, Path.Direction.CW);
                canvas.clipPath(clip);
                float[][] craters = {
                    {-0.35f,-0.20f,0.20f},{0.15f,-0.42f,0.14f},
                    {0.38f,0.05f,0.24f},{-0.08f,0.28f,0.17f},
                    {-0.48f,0.38f,0.12f},{0.30f,0.48f,0.13f},
                    {0.02f,-0.05f,0.10f}};
                for (float[] cr : craters) {
                    paint.setColor(withAlpha(
                            Color.rgb(150, 162, 190), 0.38f));
                    canvas.drawCircle(cx + cr[0] * r,
                            cy + cr[1] * r, cr[2] * r, paint);
                    paint.setColor(withAlpha(Color.WHITE, 0.20f));
                    canvas.drawCircle(cx + cr[0] * r - cr[2] * r * 0.3f,
                            cy + cr[1] * r - cr[2] * r * 0.3f,
                            cr[2] * r * 0.55f, paint);
                }
                canvas.restore();
                // Phase shadow: soft offset dark disc by moon age.
                float frac = moonAge / 29.53f;
                float off = (frac < 0.5f ? (0.5f - frac) : (frac - 0.5f))
                        * 2f;
                float dir = frac < 0.5f ? -1f : 1f;
                if (off > 0.04f) {
                    for (int i = 3; i >= 1; i--) {
                        paint.setColor(withAlpha(
                                Color.rgb(18, 26, 54), 0.30f));
                        canvas.drawCircle(
                                cx + dir * off * r * 1.15f
                                        + dir * i * r * 0.05f,
                                cy, r * 0.96f, paint);
                    }
                }
            }
        }
        private void drawStrands(Canvas canvas, int w, int h,
                long now, float dt) {
            // Sway capped tiny: alignment beats motion --
            // lit bulbs must stay seated on the dark bulbs.
            float swayAmp = Math.min(1.5f, gustMph * 0.08f);
            for (StrandFx st : strands) {
                float a = step(st.key, st.target, dt, 3.2f)
                        * theme.glowScale;
                if (a <= 0.01f) continue; // plate bulbs stay dark
                float[] pts = st.pts;
                // pts ARE the dark bulb centers extracted from
                // the plate: light each one exactly in place.
                for (int b = 0; b + 1 < pts.length; b += 2) {
                    float bx = mapX(pts[b], w, h);
                    float by = mapY(pts[b + 1], w, h);
                    bx += (float) Math.sin(now / 900.0 + b * 0.7)
                            * swayAmp;
                    float variance = 0.82f + 0.18f
                            * (((b / 2) * 2654435761L % 100) / 100f);
                    float twinkle = 0.92f + 0.08f * (float) Math.sin(
                            now / 620.0 + b * 1.93);
                    float ba = a * variance * twinkle;
                    int warm = theme.warm;
                    paint.setShader(new RadialGradient(bx, by,
                            w * 0.013f, withAlpha(warm, ba * 0.55f),
                            Color.TRANSPARENT, Shader.TileMode.CLAMP));
                    paint.setStyle(Paint.Style.FILL);
                    canvas.drawCircle(bx, by, w * 0.013f, paint);
                    paint.setShader(null);
                    paint.setColor(withAlpha(Color.rgb(255, 230, 175),
                            Math.min(1f, ba)));
                    canvas.drawCircle(bx, by, w * 0.0038f, paint);
                }
            }
        }
        private void drawRgb(Canvas canvas, int w, int h, long now,
                float dt) {
            float a = step("rgb", rgbTarget, dt, 3.2f);
            if (a <= 0.01f) return;
            float x0 = mapX(rgbX0, w, h), x1 = mapX(rgbX1, w, h);
            float y = mapY(rgbY, w, h);
            float[] hsv = new float[3];
            Color.colorToHSV(rgbBase, hsv);
            int segs = 24;
            float phase = (now % 6000) / 6000f;
            paint.setStyle(Paint.Style.FILL);
            for (int i = 0; i < segs; i++) {
                float hue = (hsv[0] + ((i / (float) segs) + phase)
                        * 140f - 70f + 360f) % 360f;
                int col = Color.HSVToColor(
                        new float[]{hue, Math.max(0.55f, hsv[1]), 1f});
                float sx = x0 + (x1 - x0) * i / segs;
                float segW = (x1 - x0) / segs;
                paint.setColor(withAlpha(col, a * 0.95f));
                canvas.drawRect(sx, y, sx + segW + 1, y + h * 0.010f,
                        paint);
                paint.setShader(new RadialGradient(
                        sx + segW / 2, y + h * 0.02f, w * 0.022f,
                        withAlpha(col, a * 0.38f), Color.TRANSPARENT,
                        Shader.TileMode.CLAMP));
                canvas.drawCircle(sx + segW / 2, y + h * 0.02f,
                        w * 0.022f, paint);
                paint.setShader(null);
            }
        }
        private void drawPrecip(Canvas canvas, int w, int h, long now) {
            if (precip == 0) return;
            int count = precip == 1
                    ? (int) Math.min(320, 90 + precipRate * 500)
                    : 200;
            float slant = Math.max(-26f, Math.min(26f,
                    windMph * 1.5f
                    * (float) Math.sin(Math.toRadians(windDir))));
            java.util.Random rnd = new java.util.Random(42);
            paint.setStyle(Paint.Style.STROKE);
            for (int i = 0; i < count; i++) {
                float fx = rnd.nextFloat(), fy = rnd.nextFloat();
                float depth = 0.5f + rnd.nextFloat();
                if (precip == 1) {
                    float speed = 0.75f * depth;
                    float yy = ((fy + (now % 10000) / 10000f * speed)
                            % 1f) * h;
                    float xx = (fx * w + yy * slant / 90f) % w;
                    if (xx < 0) xx += w;
                    // Thin translucent streaks, varied length --
                    // not white dashes (Matthew Dec 23).
                    float len = (26f + 44f * depth)
                            * (0.7f + 0.6f * ((i * 37 % 10) / 10f));
                    paint.setColor(withAlpha(Color.rgb(175, 205, 245),
                            0.10f + 0.22f * depth));
                    paint.setStrokeWidth(0.7f + 0.7f * depth);
                    paint.setStrokeCap(Paint.Cap.ROUND);
                    canvas.drawLine(xx, yy,
                            xx - slant * len / 90f, yy + len, paint);
                } else {
                    float speed = 0.10f * depth;
                    float yy = ((fy + (now % 20000) / 20000f * speed)
                            % 1f) * h;
                    float xx = fx * w + (float) Math.sin(
                            now / 800.0 + i * 1.7) * (8f + windMph)
                            + yy * slant / 220f;
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(withAlpha(Color.WHITE,
                            0.30f + 0.40f * depth));
                    canvas.drawCircle(xx, yy, 1.2f + 2.0f * depth,
                            paint);
                    paint.setStyle(Paint.Style.STROKE);
                }
            }
            paint.setStyle(Paint.Style.FILL);
        }
    }
}
