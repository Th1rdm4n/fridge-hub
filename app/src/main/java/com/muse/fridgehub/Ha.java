package com.muse.fridgehub;

import android.app.Activity;
import android.app.Dialog;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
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
            bg = new BgFrame(a);
            addView(bg, new LayoutParams(-1, -1));
            overlay = new FrameLayout(a);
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
                if (bg != null && (bg.rgbOn || bg.precip > 0)) bg.invalidate();
                if (polling) handler.postDelayed(this, 120);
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
        private GradientDrawable glassBg() {
            GradientDrawable g = new GradientDrawable();
            g.setColor(theme.card);
            g.setCornerRadius(dp(theme.radius));
            g.setStroke(dp(theme.strokeW), theme.stroke);
            return g;
        }
        private LinearLayout glassCard() {
            LinearLayout c = new LinearLayout(act);
            c.setOrientation(LinearLayout.VERTICAL);
            c.setBackground(glassBg());
            c.setPadding(dp(16), dp(12), dp(16), dp(12));
            c.setElevation(dp(4));
            return c;
        }
        private Button pill(String label, boolean active) {
            Button b = new Button(act);
            b.setText(label);
            b.setTextSize(15);
            b.setAllCaps(false);
            b.setSingleLine(true);
            b.setMinHeight(dp(44));
            b.setMinimumHeight(dp(44));
            b.setPadding(dp(16), 0, dp(16), 0);
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(dp(theme.pillRadius));
            g.setColor(active ? theme.accent
                    : Color.argb(90, Color.red(theme.text),
                            Color.green(theme.text), Color.blue(theme.text)));
            if (theme.strokeW >= 3) g.setStroke(dp(2), theme.stroke);
            b.setBackground(g);
            b.setTextColor(active ? Color.WHITE : theme.text);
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
            c.addView(tv(label, 14, Color.argb(200, 255, 255, 255), false));
            TextView v = tv(value, 26, Color.WHITE, true);
            v.setSingleLine(true);
            c.addView(v);
            return c;
        }

        /** Light/switch card: tap toggles, optional dim slider + color. */
        private LinearLayout controlCard(final String id, String label,
                final boolean dim, final boolean color) {
            LinearLayout c = glassCard();
            LinearLayout head = new LinearLayout(act);
            head.setOrientation(LinearLayout.HORIZONTAL);
            head.setGravity(Gravity.CENTER_VERTICAL);
            TextView title = tv(label, 18, Color.WHITE, true);
            title.setSingleLine(true);
            head.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
            final boolean on = isOn(id);
            String st = state(id);
            Button tog = pill(st == null ? "--"
                    : (on ? "On" : "Off"), on);
            tog.setOnClickListener(new OnClickListener() {
                public void onClick(View v) { toggle(id); }
            });
            head.addView(tog);
            c.addView(head);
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
            call(domain, isOn(id) ? "turn_off" : "turn_on", ent(id));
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
                    : Math.round(cur) + "°F inside"), center ? 22 : 18,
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

        private void render() {
            try {
                setBackgroundColor(theme.bar);
                bg.setImage(bgRes(page));
                bg.glows.clear();
                bg.rgbOn = false;
                bg.darkOverlay = 0f;
                bg.tintAlpha = 0f; bg.precip = 0;
                if (!page.equals("Test"))
                    handler.removeCallbacks(testTick);
                overlay.removeAllViews();
                LinearLayout root = new LinearLayout(act);
                root.setOrientation(LinearLayout.VERTICAL);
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
                    if (bg.rgbOn || bg.precip > 0) handler.post(animTick);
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
                if (bg.rgbOn || bg.precip > 0) handler.post(animTick);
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
            bar.setPadding(dp(16), dp(8), dp(16), dp(8));
            // Breadcrumb: Home > Page (Home > Backyard > Pub Shed)
            TextView home = tv("⌂ Home", 20, Color.WHITE, true);
            home.setPadding(dp(6), dp(8), dp(6), dp(8));
            home.setOnClickListener(new OnClickListener() {
                public void onClick(View v) { go("Home"); }
            });
            bar.addView(home);
            if (!page.equals("Home")) {
                if (page.equals("Pub Shed")) {
                    TextView mid = tv(" › Backyard", 20,
                            Color.argb(220, 255, 255, 255), false);
                    mid.setPadding(dp(2), dp(8), dp(2), dp(8));
                    mid.setOnClickListener(new OnClickListener() {
                        public void onClick(View v) { go("Backyard"); }
                    });
                    bar.addView(mid);
                }
                bar.addView(tv(" › " + page, 20, Color.WHITE, true));
            }
            TextView st = tv(status, 13,
                    Color.argb(190, 255, 255, 255), false);
            st.setSingleLine(true);
            st.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
            bar.addView(st, new LinearLayout.LayoutParams(0, -2, 1f));
            Button exit = pill("Fridge Hub", false);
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
            String[] tabs = {"Lights", "Climate", "EcoFlow",
                    "Printer", "Weather", "Settings"};
            LinearLayout bar = new LinearLayout(act);
            bar.setOrientation(LinearLayout.HORIZONTAL);
            bar.setBackgroundColor(theme.bar);
            bar.setPadding(dp(10), dp(8), dp(10), dp(10));
            for (final String t : tabs) {
                Button b = pill(t, t.equals(page));
                b.setTextSize(portrait() ? 13 : 16);
                b.setOnClickListener(new OnClickListener() {
                    public void onClick(View v) { go(t); }
                });
                LinearLayout.LayoutParams lp =
                        new LinearLayout.LayoutParams(0, dp(52), 1f);
                lp.setMargins(dp(4), 0, dp(4), 0);
                bar.addView(b, lp);
            }
            return bar;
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
        // name, tint, tintAlpha, precip(0/1 rain/2 snow), living, dining, porch
        private static final Object[][] TEST_STATES = {
            {"Dawn - clear, porch on", Color.rgb(255,150,90), 0.18f, 0, 0.0f, 0.0f, 1},
            {"Day - clear, glows off", Color.rgb(140,190,255), 0.10f, 0, 0.0f, 0.0f, 0},
            {"Dusk - porch on, glows dim", Color.rgb(90,60,140), 0.22f, 0, 0.35f, 0.35f, 1},
            {"Night - glows on full", Color.rgb(6,12,40), 0.38f, 0, 0.95f, 0.95f, 1},
            {"Night - glows dim", Color.rgb(6,12,40), 0.38f, 0, 0.30f, 0.30f, 1},
            {"Night - glows off, porch on", Color.rgb(6,12,40), 0.42f, 0, 0.0f, 0.0f, 1},
            {"Rain - night, glows on", Color.rgb(30,45,70), 0.35f, 1, 0.85f, 0.85f, 1},
            {"Snow - dusk, glows on", Color.rgb(120,110,160), 0.25f, 2, 0.85f, 0.85f, 1},
            {"Clear night - glows on", Color.rgb(4,8,32), 0.30f, 0, 0.95f, 0.95f, 1},
        };
        private void pageTest(LinearLayout body) {
            Object[] st = TEST_STATES[testStep];
            bg.tintColor = (Integer) st[1];
            bg.tintAlpha = (Float) st[2];
            bg.precip = (Integer) st[3];
            bg.glows.add(new BgFrame.Glow(0.49f, 0.51f, 0.16f, 0.18f,
                    WARM, (Float) st[4]));
            bg.glows.add(new BgFrame.Glow(0.745f, 0.515f, 0.09f, 0.16f,
                    WARM, (Float) st[5]));
            bg.glows.add(new BgFrame.Glow(0.27f, 0.505f, 0.15f, 0.14f,
                    Color.BLACK, 0.55f));
            if ((Integer) st[6] == 1)
                bg.glows.add(new BgFrame.Glow(0.655f, 0.50f, 0.08f, 0.14f,
                        WARM, 0.75f));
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
                // tap anywhere on stage advances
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

        // ---------- pages ----------
        private void pageHome(LinearLayout body) {
            // Window glows: living porch picture, dining small right.
            // Master (left long window) stays dark, label only.
            bg.glows.add(new BgFrame.Glow(0.49f, 0.51f, 0.16f, 0.18f,
                    WARM, glowAlpha(LIVING)));
            bg.glows.add(new BgFrame.Glow(0.745f, 0.515f, 0.09f, 0.16f,
                    WARM, glowAlpha(DINING)));
            // Master window stays dark over the lit plate art.
            bg.glows.add(new BgFrame.Glow(0.27f, 0.505f, 0.15f, 0.14f,
                    Color.BLACK, 0.55f));
            if (night()) // porch light static dusk/dawn
                bg.glows.add(new BgFrame.Glow(0.655f, 0.50f, 0.08f, 0.14f,
                        WARM, 0.75f));
            LinearLayout backyard = statCard("Backyard",
                    num(wxState("temperature"), "°F") + "  ›");
            backyard.setOnClickListener(new OnClickListener() {
                public void onClick(View v) { go("Backyard"); }
            });
            LinearLayout master = glassCard();
            master.addView(tv("Master Bedroom", 18, Color.WHITE, true));
            master.addView(tv("Window dark", 14,
                    Color.argb(190, 255, 255, 255), false));
            if (absolutePage()) {
                place(backyard, 0.06f, 0.15f, 0.18f, 0.10f, 0.68f);
                place(master, 0.20f, 0.23f, 0.18f, 0.27f, 0.505f);
                place(controlCard(LIVING, "Living Room", true, false),
                        0.42f, 0.19f, 0.20f, 0.49f, 0.51f);
                place(controlCard(DINING, "Dining Room", true, false),
                        0.66f, 0.19f, 0.19f, 0.745f, 0.515f);
                place(sensiCard(false), 0.83f, 0.40f, 0.20f,
                        0.59f, 0.52f);
                place(rowOf(
                        statCard("Lights on", String.valueOf(countOn())),
                        statCard("EcoFlow",
                                num(ecoState("battery_level"), "%")),
                        statCard("Printer", printerStatus())),
                        0.07f, 0.86f, 0.86f);
                return;
            }
            body.addView(rowOf(backyard, master,
                    controlCard(LIVING, "Living Room", true, false)));
            body.addView(rowOf(
                    controlCard(DINING, "Dining Room", true, false),
                    sensiCard(false)));
            View spacer = new View(act);
            body.addView(spacer, new LinearLayout.LayoutParams(-1, dp(70)));
            body.addView(rowOf(
                    statCard("Lights on", String.valueOf(countOn())),
                    statCard("EcoFlow", num(ecoState("battery_level"), "%")),
                    statCard("Printer", printerStatus())));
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
                        "Fence Lights — Garden", false, false));
                cards.add(controlCard(FENCE_POOL,
                        "Fence Lights — Pool", false, false));
                cards.add(controlCard(FENCE_OVER,
                        "Overhead String Lights", false, false));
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
            if (action.equals("heating"))
                bg.glows.add(new BgFrame.Glow(0.16f, 0.55f, 0.36f, 0.7f,
                        Color.rgb(255, 120, 40), 0.55f));
            if (action.equals("cooling"))
                bg.glows.add(new BgFrame.Glow(0.80f, 0.60f, 0.36f, 0.6f,
                        ACCENT, 0.55f));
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
            LinearLayout fanCard = glassCard();
            fanCard.addView(tv("Fan", 14,
                    Color.argb(200, 255, 255, 255), false));
            LinearLayout fanPills = new LinearLayout(act);
            fanPills.setOrientation(LinearLayout.HORIZONTAL);
            String[][] fanModes = {{"on", "On"}, {"auto", "Auto"},
                    {"off", "Off"}};
            for (String[] fm : fanModes) {
                final String m = fm[0];
                Button b = pill(fm[1], m.equals(fan));
                b.setTextSize(14);
                b.setOnClickListener(new OnClickListener() {
                    public void onClick(View v) {
                        JSONObject d = ent(SENSI);
                        try { d.put("fan_mode", m); }
                        catch (Exception e) { }
                        call("climate", "set_fan_mode", d);
                    }
                });
                fanPills.addView(b, new LinearLayout.LayoutParams(0, -2, 1f));
            }
            fanCard.addView(fanPills);
            double cur = a.optDouble("current_temperature", Double.NaN);
            double set = a.optDouble("temperature", Double.NaN);
            double hum = a.optDouble("current_humidity", Double.NaN);
            LinearLayout climateRow = rowOf(
                    statCard("Indoor", Double.isNaN(cur) ? "--"
                            : Math.round(cur) + "°F"),
                    statCard("Setpoint", Double.isNaN(set) ? "--"
                            : Math.round(set) + "°F"),
                    statCard("Mode", state(SENSI) == null
                            ? "--" : state(SENSI)),
                    statCard("Humidity", Double.isNaN(hum) ? "--"
                            : Math.round(hum) + "%"),
                    fanCard,
                    statCard("Status", action.length() == 0
                            ? "--" : action));
            if (absolutePage()) place(climateRow, 0.07f, 0.84f, 0.86f);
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
            if (active)
                bg.glows.add(new BgFrame.Glow(0.24f, 0.44f, 0.26f, 0.4f,
                        ACCENT, 0.45f));
            else bg.darkOverlay = 0.35f;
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
            if (isOn(MACHINE_SW) || isOn(MACHINE_RGB))
                bg.glows.add(new BgFrame.Glow(0.43f, 0.36f, 0.28f, 0.45f,
                        Color.rgb(180, 230, 255), 0.6f));
            if (printing) // hologram glow on the bed
                bg.glows.add(new BgFrame.Glow(0.43f, 0.46f, 0.18f, 0.22f,
                        Color.rgb(0, 220, 255), 0.8f));
            if (isOn(LOCHLAN))
                bg.glows.add(new BgFrame.Glow(0.5f, 0.3f, 0.9f, 0.6f,
                        WARM, 0.18f * brightness(LOCHLAN) / 255f + 0.05f));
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
            StringBuilder fil = new StringBuilder();
            for (int i = 1; i <= 4; i++) {
                String s = state("sensor.ad5x_ifs_slot_" + i);
                if (i > 1) fil.append("  •  ");
                fil.append(i).append(": ").append(s == null ? "--" : s);
            }
            LinearLayout printerRow = rowOf(
                    statCard("Progress", num(state(
                            "sensor.ad5x_progreso_impresion"), "%")),
                    statCard("Nozzle", num(state(
                            "sensor.ad5x_temperatura_extrusor"), "°C")),
                    statCard("Bed", num(state(
                            "sensor.ad5x_temperatura_cama"), "°C")),
                    statCard("Filament (1-4 CCW)", fil.toString()),
                    statCard("Status", statusP == null ? "--" : statusP));
            if (absolutePage()) {
                place(controlCard(LOCHLAN, "Room Lights", true, true),
                        0.07f, 0.12f, 0.22f, 0.25f, 0.18f);
                place(controlCard(MACHINE_SW, "Machine Light",
                        false, false),
                        0.38f, 0.09f, 0.22f, 0.43f, 0.28f);
                place(camera, 0.82f, 0.12f, 0.19f, 0.44f, 0.32f);
                place(layerCard, 0.82f, 0.40f, 0.17f, 0.43f, 0.46f);
                place(etaCard, 0.82f, 0.60f, 0.17f, 0.43f, 0.50f);
                // Long file card lower-left, leader to the bed.
                place(fileCard, 0.07f, 0.64f, 0.42f, 0.43f, 0.47f);
                place(printerRow, 0.07f, 0.86f, 0.86f);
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

        private void pageWeather(LinearLayout body) {
            String cond = state("weather.home");
            LinearLayout hero = glassCard();
            hero.addView(tv("Forest View Park Plan", 16, WARM, true));
            hero.addView(tv(num(wxState("temperature"), "°F")
                    + (cond == null ? "" : "  •  " + cond),
                    40, Color.WHITE, true));
            hero.addView(tv("Feels " + num(wxState("feels_like"), "°F")
                    + "  •  Humidity " + num(wxState("humidity"), "%")
                    + "  •  Dew " + num(wxState("dew_point"), "°F"),
                    17, Color.WHITE, false));
            body.addView(rowOf(hero));
            body.addView(rowOf(
                    statCard("Wind", num(wxState("wind_speed"), " mph")),
                    statCard("Gust", num(wxState("wind_gust"), " mph")),
                    statCard("Direction",
                            num(wxState("wind_direction"), "°")),
                    statCard("Pressure",
                            num(wxState("relative_pressure"), " inHg"))));
            body.addView(rowOf(
                    statCard("Rain Today", num(wxState("daily_rain"), " in")),
                    statCard("Rain Rate",
                            num(wxState("precipitation_intensity"), " in/h")),
                    statCard("UV", num(wxState("uv_index"), "")),
                    statCard("Solar", num(wxState("irradiance"), " W/m²")),
                    statCard("Indoor",
                            num(wxState("inside_temperature"), "°F"))));
            // Forecast from weather.home attributes if present.
            JSONArray fc = attrs("weather.home").optJSONArray("forecast");
            if (fc != null && fc.length() > 0) {
                List<View> days = new ArrayList<View>();
                for (int i = 0; i < Math.min(7, fc.length()); i++) {
                    JSONObject d = fc.optJSONObject(i);
                    if (d == null) continue;
                    String label = d.optString("datetime", "");
                    if (label.length() >= 10) label = label.substring(5, 10);
                    days.add(statCard(label,
                            num(String.valueOf(d.optDouble(
                                    "temperature", Double.NaN)), "°")
                            + " " + d.optString("condition", "")));
                }
                if (!days.isEmpty())
                    body.addView(rowOf(days.toArray(new View[0])));
            } else {
                body.addView(rowOf(statCard("Forecast",
                        "-- (weather.home has no forecast data)")));
            }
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
            return "☾ " + names[idx];
        }

        private void pageBackyard(LinearLayout body) {
            if (isOn(FENCE_GARDEN))
                bg.glows.add(new BgFrame.Glow(0.33f, 0.72f, 0.36f, 0.3f,
                        WARM, 0.55f));
            if (isOn(FENCE_OVER))
                bg.glows.add(new BgFrame.Glow(0.58f, 0.60f, 0.26f, 0.24f,
                        WARM, 0.55f));
            if (isOn(FENCE_POOL))
                bg.glows.add(new BgFrame.Glow(0.88f, 0.64f, 0.24f, 0.36f,
                        WARM, 0.55f));
            // Temp + moon plain text upper-right, no card.
            TextView t = tv(num(wxState("temperature"), "°F")
                    + "\n" + moonPhase(), 32, Color.WHITE, true);
            t.setGravity(Gravity.RIGHT);
            t.setShadowLayer(dp(3), 0, dp(2), Color.BLACK);
            if (!absolutePage()) {
                body.addView(t, new LinearLayout.LayoutParams(-1, -2));
                body.addView(rowOf(
                        controlCard(FENCE_GARDEN,
                                "Fence Lights — Garden", false, false),
                        controlCard(FENCE_OVER,
                                "Overhead String Lights", false, false),
                        controlCard(FENCE_POOL,
                                "Fence Lights — Pool", false, false)));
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
                        "Fence Lights — Garden", false, false),
                        0.07f, 0.28f, 0.22f, 0.30f, 0.70f);
                place(controlCard(FENCE_OVER,
                        "Overhead String Lights", false, false),
                        0.40f, 0.16f, 0.24f, 0.58f, 0.60f);
                place(controlCard(FENCE_POOL,
                        "Fence Lights — Pool", false, false),
                        0.79f, 0.30f, 0.22f, 0.88f, 0.64f);
                place(pub, 0.30f, 0.44f, 0.20f, 0.48f, 0.62f);
                place(poolCard, 0.54f, 0.72f, 0.17f, 0.68f, 0.79f);
                return;
            }
            View sp = new View(act);
            body.addView(sp, new LinearLayout.LayoutParams(-1, dp(90)));
            body.addView(rowOf(poolCard, pub));
        }

        private void pagePub(LinearLayout body) {
            if (isOn(BAR1)) // neons bright
                bg.glows.add(new BgFrame.Glow(0.43f, 0.20f, 0.42f, 0.26f,
                        Color.rgb(90, 160, 255), 0.65f));
            else bg.darkOverlay = Math.max(bg.darkOverlay, 0.12f);
            if (isOn(BAR2)) // bottle sign + blue glow right interior
                bg.glows.add(new BgFrame.Glow(0.695f, 0.30f, 0.22f, 0.4f,
                        Color.rgb(40, 90, 255), 0.65f));
            if (isOn(FENCE_OVER))
                bg.glows.add(new BgFrame.Glow(0.5f, 0.06f, 0.95f, 0.18f,
                        WARM, 0.5f));
            bg.rgbOn = isOn(BAR_RGB); // animated moving RGB under shelf
            if (absolutePage()) {
                place(controlCard(BAR1, "Bar Lights #1", false, false),
                        0.07f, 0.14f, 0.21f, 0.40f, 0.20f);
                place(controlCard(FENCE_OVER,
                        "Overhead String Lights", false, false),
                        0.80f, 0.12f, 0.21f, 0.86f, 0.06f);
                place(controlCard(BAR2, "Bar Lights #2", false, false),
                        0.80f, 0.42f, 0.21f, 0.695f, 0.27f);
                place(controlCard(BAR_RGB, "Bar Wall RGB", true, true),
                        0.07f, 0.62f, 0.24f, 0.40f, 0.47f);
                return;
            }
            body.addView(rowOf(
                    controlCard(BAR1, "Bar Lights #1", false, false),
                    controlCard(FENCE_OVER,
                            "Overhead String Lights", false, false),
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

    /** Background plate + fractional glow overlays + animated RGB. */
    static class BgFrame extends FrameLayout {
        static class Glow {
            final float x, y, w, h, alpha;
            final int color;
            Glow(float x, float y, float w, float h, int color, float a) {
                this.x = x; this.y = y; this.w = w; this.h = h;
                this.color = color; this.alpha = a;
            }
        }
        final List<Glow> glows = new ArrayList<Glow>();
        boolean rgbOn = false;
        float darkOverlay = 0f;
        int tintColor = 0; float tintAlpha = 0f; int precip = 0;
        private final ImageView img;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        BgFrame(Activity a) {
            super(a);
            img = new ImageView(a);
            img.setScaleType(ImageView.ScaleType.CENTER_CROP);
            addView(img, new LayoutParams(-1, -1));
        }
        void setImage(int res) {
            try { img.setImageResource(res); }
            catch (Exception e) { img.setImageDrawable(null); }
        }
        @Override protected void dispatchDraw(Canvas canvas) {
            super.dispatchDraw(canvas);
            int w = getWidth(), h = getHeight();
            if (w == 0 || h == 0) return;
            for (Glow g : glows) {
                if (g.alpha <= 0.01f) continue;
                float cx = g.x * w, cy = g.y * h;
                float r = Math.max(g.w * w, g.h * h) / 2f;
                int center = Color.argb(
                        (int) (Math.min(1f, g.alpha * theme.glowScale) * 200), Color.red(g.color),
                        Color.green(g.color), Color.blue(g.color));
                paint.setShader(new RadialGradient(cx, cy, r,
                        center, Color.TRANSPARENT, Shader.TileMode.CLAMP));
                canvas.drawCircle(cx, cy, r, paint);
            }
            paint.setShader(null);
            if (tintAlpha > 0.01f) {
                paint.setColor(Color.argb((int)(tintAlpha*255),
                        Color.red(tintColor), Color.green(tintColor),
                        Color.blue(tintColor)));
                canvas.drawRect(0, 0, w, h, paint);
            }
            if (precip > 0) {
                long t = System.currentTimeMillis();
                java.util.Random rnd = new java.util.Random(42);
                for (int i = 0; i < 160; i++) {
                    float fx = rnd.nextFloat(), fy = rnd.nextFloat();
                    float speed = precip == 1 ? 0.55f : 0.12f;
                    float yy = ((fy + (t % 10000) / 10000f * speed
                            * (0.6f + rnd.nextFloat())) % 1f) * h;
                    float xx = fx * w + (precip == 2
                            ? (float) Math.sin(t / 700f + i) * 14f : yy * 0.08f);
                    if (precip == 1) {
                        paint.setColor(Color.argb(150, 180, 210, 255));
                        paint.setStrokeWidth(2f);
                        canvas.drawLine(xx, yy, xx - 6, yy + 26, paint);
                    } else {
                        paint.setColor(Color.argb(220, 255, 255, 255));
                        canvas.drawCircle(xx, yy, 3.5f, paint);
                    }
                }
            }
            if (rgbOn) {
                // Moving rainbow strip under the TV shelf (pub shed).
                float x0 = 0.33f * w, x1 = 0.66f * w, y = 0.465f * h;
                int segs = 15;
                float phase = (System.currentTimeMillis() % 3000) / 3000f;
                for (int i = 0; i < segs; i++) {
                    float hue = ((i / (float) segs) + phase) % 1f * 360f;
                    int col = Color.HSVToColor(new float[]{hue, 1f, 1f});
                    paint.setColor(Color.argb(190, Color.red(col),
                            Color.green(col), Color.blue(col)));
                    float sx = x0 + (x1 - x0) * i / segs;
                    canvas.drawRect(sx, y, sx + (x1 - x0) / segs + 1,
                            y + h * 0.018f, paint);
                    paint.setColor(Color.argb(70, Color.red(col),
                            Color.green(col), Color.blue(col)));
                    canvas.drawCircle(sx + (x1 - x0) / segs / 2,
                            y + h * 0.03f, w * 0.02f, paint);
                }
            }
            if (darkOverlay > 0.01f) {
                paint.setColor(Color.argb(
                        (int) (darkOverlay * 255), 4, 10, 24));
                canvas.drawRect(0, 0, w, h, paint);
            }
        }
    }
}
