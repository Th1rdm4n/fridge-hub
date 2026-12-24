package com.muse.fridgehub;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.View;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Screensaver renderer (v2.11.0, Duet only). One custom view
 * drawing every selectable style + Game Mode; the ticker band
 * below it is the shell's existing ticker (keeps crawling).
 * Data (aircraft/ISS/radar bitmap/game/next events/temp) is
 * pushed in by MainActivity; this view only draws + animates.
 * Dimming is window brightness in MainActivity — never screen-off.
 */
public class ScreensaverView extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private String style = Screensaver.MINIMAL;
    private boolean animating = false;
    private long startedMs = 0;

    // Data pushed from MainActivity (honest: empty = not shown).
    public List<String[]> flapRows = new ArrayList<String[]>();
    public String nextLine = "";      // "Next: Futsal 7:30 PM · 38°"
    public List<Screensaver.Aircraft> aircraft =
            new ArrayList<Screensaver.Aircraft>();
    public String radarStatus = "";
    public int radarMiles = 100;
    public Screensaver.Iss iss = null;
    public String issStatus = "";
    public double homeLat = 40.56, homeLon = -79.76;
    public Bitmap wxBitmap = null;
    public float wxCenterX = 0.5f, wxCenterY = 0.5f; // in bitmap
    public String wxLabel = "";
    public List<String[]> wxCities = new ArrayList<String[]>();
    // {label, xFraction, yFraction} in bitmap space
    public Screensaver.LiveGame game = null;

    private final Runnable frame = new Runnable() {
        public void run() {
            if (!animating) return;
            invalidate();
            postDelayed(this, 100);
        }
    };

    public ScreensaverView(Context ctx) {
        super(ctx);
        setBackgroundColor(Color.BLACK);
    }

    public void setStyle(String s) {
        style = s;
        startedMs = System.currentTimeMillis();
        invalidate();
    }
    public String getStyle() { return style; }

    public void startAnim() {
        if (animating) return;
        animating = true;
        startedMs = System.currentTimeMillis();
        postDelayed(frame, 100);
    }
    public void stopAnim() {
        animating = false;
        removeCallbacks(frame);
    }
    @Override protected void onDetachedFromWindow() {
        stopAnim();
        super.onDetachedFromWindow();
    }

    private float u() { return Math.min(getWidth(), getHeight()) / 100f; }
    private void text(Canvas c, String s, float x, float y,
                      float size, int color, boolean bold,
                      Paint.Align align) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(color);
        p.setTextSize(size);
        p.setTypeface(Typeface.create("sans-serif",
                bold ? Typeface.BOLD : Typeface.NORMAL));
        p.setTextAlign(align);
        c.drawText(s, x, y, p);
    }
    private void mono(Canvas c, String s, float x, float y,
                      float size, int color, boolean bold,
                      Paint.Align align) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(color);
        p.setTextSize(size);
        p.setTypeface(Typeface.create("monospace",
                bold ? Typeface.BOLD : Typeface.NORMAL));
        p.setTextAlign(align);
        c.drawText(s, x, y, p);
    }
    private String timeStr() {
        return new SimpleDateFormat("h:mm", Locale.US).format(new Date());
    }
    private String timeAmPm() {
        return new SimpleDateFormat("h:mm a", Locale.US).format(new Date());
    }
    private String dateStr() {
        return new SimpleDateFormat("EEEE, MMMM d", Locale.US)
                .format(new Date());
    }

    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;
        long now = System.currentTimeMillis();
        try {
            // v2.11.2: dispatch through the tested mapping.
            // (Was: BRIGHT_STARS.equals(style) -- array vs
            // String, always false, Constellation silently
            // fell through to Minimal.)
            String r = Screensaver.rendererFor(style);
            if (Screensaver.GAME.equals(r) && game != null)
                drawGame(c, w, h);
            else if (Screensaver.GAME.equals(r)) {
                drawMinimal(c, w, h);
                text(c, "Game Mode: no live Pittsburgh game",
                        w / 2f, h * 0.90f, u() * 4,
                        Color.rgb(255, 190, 110), false,
                        Paint.Align.CENTER);
            }
            else if (Screensaver.SPLITFLAP.equals(r))
                drawSplitFlap(c, w, h, now);
            else if (Screensaver.WORD.equals(r))
                drawWord(c, w, h);
            else if (Screensaver.LAVA.equals(r))
                drawLava(c, w, h, now);
            else if (Screensaver.RADAR.equals(r))
                drawRadar(c, w, h, now);
            else if (Screensaver.ISS.equals(r))
                drawIss(c, w, h, now);
            else if (Screensaver.WXRADAR.equals(r))
                drawWx(c, w, h);
            else if (Screensaver.STARS.equals(r))
                drawStars(c, w, h, now);
            else if (Screensaver.OFF.equals(r))
                drawOff(c, w, h);
            else if (Screensaver.MINIMAL.equals(r))
                drawMinimal(c, w, h);
            else {
                // Surface, never silently substitute a style.
                Logg.log("screensaver unknown style: " + style);
                c.drawColor(Color.BLACK);
                text(c, timeStr(), w / 2f, h * 0.46f, u() * 18,
                        Color.WHITE, true, Paint.Align.CENTER);
                text(c, "Unknown screensaver style: " + style,
                        w / 2f, h * 0.60f, u() * 4.5f,
                        Color.rgb(255, 120, 90), true,
                        Paint.Align.CENTER);
            }
        } catch (Exception e) {
            Logg.log("screensaver draw " + style + ": " + e);
            c.drawColor(Color.BLACK);
            text(c, timeStr(), w / 2f, h * 0.46f, u() * 18,
                    Color.WHITE, true, Paint.Align.CENTER);
            text(c, Screensaver.styleLabel(style)
                    + " failed: " + e.getMessage(),
                    w / 2f, h * 0.60f, u() * 4.5f,
                    Color.rgb(255, 120, 90), true,
                    Paint.Align.CENTER);
        }
    }

    private void drawOff(Canvas c, int w, int h) {
        c.drawColor(Color.BLACK);
        text(c, timeAmPm(), w / 2f, h / 2f, u() * 7,
                Color.rgb(70, 74, 84), false, Paint.Align.CENTER);
    }

    private void drawMinimal(Canvas c, int w, int h) {
        c.drawColor(Color.rgb(8, 10, 16));
        text(c, timeStr(), w / 2f, h * 0.52f, u() * 34,
                Color.rgb(235, 238, 245), true, Paint.Align.CENTER);
        text(c, dateStr(), w / 2f, h * 0.66f, u() * 7,
                Color.rgb(150, 160, 180), false, Paint.Align.CENTER);
        if (nextLine.length() > 0)
            text(c, nextLine, w / 2f, h * 0.78f, u() * 5,
                    Retro.ORANGE, true, Paint.Align.CENTER);
    }

    /** Fit text to a column with the real paint metrics,
     *  ellipsis when truncated (v2.11.2 split-flap columns). */
    private String fitMono(String s, float colW, float size,
                           boolean bold) {
        if (s == null) return "";
        String out = Screensaver.flapFit(s, colW, size);
        p.setTextSize(size);
        p.setTypeface(Typeface.create("monospace",
                bold ? Typeface.BOLD : Typeface.NORMAL));
        while (out.length() > 1 && p.measureText(out) > colW)
            out = out.substring(0, out.length() - 2).trim()
                    + "\u2026";
        return out;
    }

    private void drawSplitFlap(Canvas c, int w, int h, long now) {
        // v2.11.2 (Matthew's Dec 22 photo): fixed columns
        // time | title | location | status, each measured and
        // ellipsis-truncated to its column, smaller type,
        // rows clipped to their band -- no overlap, nothing
        // runs off the right edge.
        c.drawColor(Color.rgb(12, 12, 12));
        float pad = w * 0.035f;
        mono(c, "HIRTZ HOUSE  \u00b7  DEPARTURES", pad, h * 0.10f,
                w / 160f * 4.2f, Color.rgb(255, 190, 0), true,
                Paint.Align.LEFT);
        mono(c, timeAmPm(), w - pad, h * 0.10f, w / 160f * 4.2f,
                Color.rgb(255, 190, 0), true, Paint.Align.RIGHT);
        List<String[]> rows = flapRows;
        if (rows.isEmpty()) {
            rows = new ArrayList<String[]>();
            rows.add(new String[]{timeStr(), dateStr().toUpperCase(
                    Locale.US), "", ""});
        }
        float[][] cols = Screensaver.FLAP_COLS;
        float fu = w / 160f; // width-based unit (see Screensaver)
        float[] sizes = {fu * Screensaver.FLAP_TIME_U,
                fu * Screensaver.FLAP_TITLE_U,
                fu * Screensaver.FLAP_LOC_U,
                fu * Screensaver.FLAP_STATUS_U};
        int[] colors = {Color.rgb(255, 190, 0),
                Color.rgb(235, 235, 235), Color.rgb(165, 165, 165),
                Color.rgb(90, 220, 120)};
        boolean[] bolds = {true, true, false, true};
        float top = h * 0.15f;
        float rowH = Screensaver.flapRowH(h, rows.size());
        float gap = h * 0.015f;
        for (int i = 0; i < rows.size(); i++) {
            String[] r = rows.get(i);
            float y = top + i * (rowH + gap);
            // Simple flip shimmer: rows settle one after another.
            float phase = ((now - startedMs) / 350f) - i;
            float squash = phase < 0 ? 0.25f
                    : phase > 1 ? 1f : 0.25f + 0.75f * phase;
            p.setStyle(Paint.Style.FILL);
            p.setColor(Color.rgb(24, 24, 24));
            c.drawRect(pad, y, w - pad, y + rowH, p);
            p.setColor(Color.BLACK);
            c.drawRect(pad, y + rowH / 2 - 2, w - pad,
                    y + rowH / 2 + 2, p);
            c.save();
            c.clipRect(pad, y, w - pad, y + rowH);
            c.translate(0, y + rowH / 2);
            c.scale(1, squash);
            c.translate(0, -(y + rowH / 2));
            float base = y + rowH / 2 + sizes[1] * 0.35f;
            for (int col = 0; col < 4; col++) {
                String cell = r.length > col ? r[col] : "";
                if (cell.length() == 0) continue;
                float colX = cols[col][0] * w;
                float colW = cols[col][1] * w;
                String fitted = fitMono(cell, colW, sizes[col],
                        bolds[col]);
                if (col == 3)
                    mono(c, fitted, colX + colW, base, sizes[col],
                            colors[col], bolds[col],
                            Paint.Align.RIGHT);
                else
                    mono(c, fitted, colX, base, sizes[col],
                            colors[col], bolds[col],
                            Paint.Align.LEFT);
            }
            c.restore();
        }
    }

    private void drawWord(Canvas c, int w, int h) {
        c.drawColor(Color.rgb(10, 10, 14));
        Calendar cal = Calendar.getInstance();
        Set<String> lit = Screensaver.wordClockLit(
                cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE));
        float size = u() * 10.5f;
        float y = h * 0.14f;
        for (int r = 0; r < Screensaver.WORD_GRID.length; r++) {
            float x = w * 0.13f;
            for (int col = 0; col < Screensaver.WORD_GRID[r].length;
                    col++) {
                String word = Screensaver.WORD_GRID[r][col];
                boolean on = lit.contains(r + "," + col);
                text(c, word, x, y, size,
                        on ? Retro.ORANGE : Color.rgb(45, 50, 62),
                        true, Paint.Align.LEFT);
                p.setTextSize(size);
                p.setTypeface(Typeface.create("sans-serif",
                        Typeface.BOLD));
                x += p.measureText(word) + u() * 6;
            }
            y += h * 0.105f;
        }
    }

    private void drawLava(Canvas c, int w, int h, long now) {
        c.drawColor(Color.rgb(10, 6, 18));
        int[][] cols = {{255, 110, 0}, {255, 60, 120},
                {120, 60, 255}, {0, 180, 255}};
        double t = now / 1000.0;
        for (int i = 0; i < 22; i++) {
            double seed = i * 137.5;
            float x = (float) (w * (0.5 + 0.55
                    * Math.sin(seed + t * 0.05 * (1 + i % 3))));
            float y = (float) (h * (0.5 + 0.55
                    * Math.cos(seed * 1.7 + t * 0.04 * (1 + i % 4))));
            float r = u() * (10 + (i * 7) % 26);
            int[] col = cols[i % cols.length];
            p.setStyle(Paint.Style.FILL);
            p.setColor(Color.argb(52, col[0], col[1], col[2]));
            c.drawCircle(x, y, r, p);
        }
        text(c, timeStr(), w / 2f, h * 0.55f, u() * 30,
                Color.WHITE, true, Paint.Align.CENTER);
        text(c, dateStr(), w / 2f, h * 0.68f, u() * 6.5f,
                Color.rgb(235, 225, 255), false, Paint.Align.CENTER);
        if (nextLine.length() > 0)
            text(c, nextLine, w / 2f, h * 0.79f, u() * 4.8f,
                    Color.rgb(255, 190, 140), false, Paint.Align.CENTER);
    }

    private void drawRadar(Canvas c, int w, int h, long now) {
        // v2.11.1 (Matthew's Dec 22 photo): scope is a true
        // circle from the min dimension, dark disc (dim-saver
        // friendly), smooth wedge sweep (no fan lines), labels
        // decluttered to nearest 8 with collision-checked
        // offsets + leader lines.
        c.drawColor(Color.rgb(2, 8, 6));
        float rMax = Math.min(h * 0.44f, w * 0.30f);
        float cx = rMax + u() * 5f, cy = h / 2f;
        double rangeNm = Screensaver.milesToNm(radarMiles);
        // Dark scope disc.
        p.setStyle(Paint.Style.FILL);
        p.setShader(null);
        p.setColor(Color.rgb(3, 20, 13));
        c.drawCircle(cx, cy, rMax, p);
        // Sweep wedge: layered pie slices, low alpha, fading
        // behind the leading edge -- smooth, no fan artifact.
        double sweep = (now % 8000) / 8000.0 * 360.0;
        RectF scope = new RectF(cx - rMax, cy - rMax,
                cx + rMax, cy + rMax);
        for (int i = 0; i < 24; i++) {
            int alpha = (int) (64 * (1 - i / 24.0));
            p.setColor(Color.argb(alpha, 0, 220, 130));
            // Canvas arc angles: 0 = east, clockwise. Bearing
            // sweep (0 = north) -> canvas sweep - 90.
            c.drawArc(scope, (float) (sweep - 90 - (i + 1) * 2.5),
                    2.5f, true, p);
        }
        double lead = Math.toRadians(sweep - 90);
        p.setStyle(Paint.Style.STROKE);
        p.setColor(Color.argb(200, 90, 255, 170));
        p.setStrokeWidth(2.5f);
        c.drawLine(cx, cy, cx + (float) Math.cos(lead) * rMax,
                cy + (float) Math.sin(lead) * rMax, p);
        // Rings + cross, dim.
        for (int i = 1; i <= 4; i++) {
            p.setColor(Color.argb(i == 4 ? 200 : 110, 0, 150, 90));
            p.setStrokeWidth(i == 4 ? 2.5f : 1.5f);
            c.drawCircle(cx, cy, rMax * i / 4f, p);
            mono(c, (radarMiles * i / 4) + "mi", cx + 6,
                    cy - rMax * i / 4f + u() * 3.2f, u() * 3.0f,
                    Color.rgb(0, 160, 95), false, Paint.Align.LEFT);
        }
        p.setColor(Color.argb(90, 0, 140, 85));
        p.setStrokeWidth(1.5f);
        c.drawLine(cx - rMax, cy, cx + rMax, cy, p);
        c.drawLine(cx, cy - rMax, cx, cy + rMax, p);
        mono(c, "N", cx, cy - rMax - u() * 1.5f, u() * 4,
                Color.rgb(120, 255, 180), true, Paint.Align.CENTER);
        // Home marker.
        p.setStyle(Paint.Style.FILL);
        p.setColor(Color.rgb(255, 200, 90));
        c.drawCircle(cx, cy, u() * 1.1f, p);
        // Blips for all; labels only nearest 8 (list is
        // distance-sorted by parseAdsb), collision-checked.
        java.util.List<RectF> placed =
                new ArrayList<RectF>();
        float labelSize = u() * 2.6f;
        p.setTextSize(labelSize);
        p.setTypeface(Typeface.create("monospace",
                Typeface.NORMAL));
        int labeled = 0;
        for (Screensaver.Aircraft a : aircraft) {
            double[] xy = Screensaver.radarXY(a.dstNm, a.dirDeg,
                    rangeNm);
            float x = cx + (float) xy[0] * rMax;
            float y = cy + (float) xy[1] * rMax;
            double diff = ((sweep - a.dirDeg) % 360 + 360) % 360;
            int alpha = diff < 180 ? 255 - (int) (diff * 0.7) : 130;
            p.setStyle(Paint.Style.FILL);
            p.setColor(Color.argb(Math.max(110, alpha),
                    170, 255, 205));
            c.drawCircle(x, y, u() * 1.0f, p);
            if (!Double.isNaN(a.track)) {
                double tr = Math.toRadians(a.track - 90);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(2.5f);
                c.drawLine(x, y, x + (float) Math.cos(tr) * u() * 3.2f,
                        y + (float) Math.sin(tr) * u() * 3.2f, p);
                p.setStyle(Paint.Style.FILL);
            }
            if (labeled >= 8) continue;
            String label = a.label();
            float lw = p.measureText(label);
            // Candidate label boxes: right, left, above, below.
            float[][] cand = {
                {x + u() * 1.8f, y - labelSize * 0.4f},
                {x - u() * 1.8f - lw, y - labelSize * 0.4f},
                {x - lw / 2f, y - u() * 3.6f},
                {x - lw / 2f, y + u() * 2.2f}};
            for (float[] xy2 : cand) {
                RectF box = new RectF(xy2[0], xy2[1],
                        xy2[0] + lw, xy2[1] + labelSize);
                boolean hit = false;
                for (RectF q : placed)
                    if (RectF.intersects(box, q)) { hit = true; break; }
                if (hit) continue;
                placed.add(box);
                // Leader line blip -> label, then label with a
                // dark offset copy so it reads over the wedge.
                p.setStyle(Paint.Style.STROKE);
                p.setColor(Color.argb(140, 120, 230, 170));
                p.setStrokeWidth(1.5f);
                c.drawLine(x, y, box.left + lw / 2f,
                        box.top + labelSize / 2f, p);
                p.setStyle(Paint.Style.FILL);
                float base = box.top + labelSize * 0.85f;
                mono(c, label, box.left + 1.5f, base + 1.5f,
                        labelSize, Color.argb(200, 0, 0, 0),
                        false, Paint.Align.LEFT);
                mono(c, label, box.left, base, labelSize,
                        Color.argb(Math.max(170, alpha),
                                210, 255, 225),
                        false, Paint.Align.LEFT);
                labeled++;
                break;
            }
        }
        float tx = cx + rMax + u() * 7f;
        mono(c, timeStr(), tx, h * 0.34f, u() * 15,
                Color.rgb(120, 255, 180), true, Paint.Align.LEFT);
        mono(c, dateStr().toUpperCase(Locale.US), tx, h * 0.47f,
                u() * 5.2f, Color.rgb(0, 190, 110), true,
                Paint.Align.LEFT);
        mono(c, "NEW KENSINGTON \u00b7 " + radarMiles + " MI", tx,
                h * 0.57f, u() * 4.2f, Color.rgb(0, 150, 90), false,
                Paint.Align.LEFT);
        String status = radarStatus.length() > 0 ? radarStatus
                : aircraft.size() + " aircraft in range";
        mono(c, status, tx, h * 0.66f, u() * 4.2f,
                Color.rgb(0, 150, 90), false, Paint.Align.LEFT);
        mono(c, "live ADS-B \u00b7 adsb.lol", tx, h * 0.75f,
                u() * 3.4f, Color.rgb(0, 110, 70), false,
                Paint.Align.LEFT);
    }

    private void drawIss(Canvas c, int w, int h, long now) {
        c.drawColor(Color.rgb(4, 6, 18));
        // Stars (stable pseudo-random).
        p.setStyle(Paint.Style.FILL);
        for (int i = 0; i < 180; i++) {
            float x = (i * 7919 % 1000) / 1000f * w;
            float y = (i * 104729 % 700) / 1000f * h;
            p.setColor(Color.rgb(190, 205, 255));
            c.drawCircle(x, y, 1.6f, p);
        }
        // Earth arc.
        p.setColor(Color.rgb(14, 50, 110));
        c.drawOval(new RectF(-w * 0.2f, h * 0.62f, w * 1.2f,
                h * 1.75f), p);
        p.setStyle(Paint.Style.STROKE);
        p.setColor(Color.rgb(90, 170, 255));
        p.setStrokeWidth(3);
        c.drawOval(new RectF(-w * 0.2f, h * 0.62f, w * 1.2f,
                h * 1.75f), p);
        p.setStyle(Paint.Style.FILL);
        text(c, timeStr(), w * 0.05f, h * 0.24f, u() * 17,
                Color.rgb(240, 245, 255), true, Paint.Align.LEFT);
        text(c, dateStr(), w * 0.05f, h * 0.34f, u() * 5.5f,
                Color.rgb(160, 180, 220), false, Paint.Align.LEFT);
        if (iss == null) {
            text(c, issStatus.length() > 0 ? issStatus
                    : "Locating the ISS…", w * 0.05f, h * 0.46f,
                    u() * 5, Color.rgb(255, 190, 110), false,
                    Paint.Align.LEFT);
            return;
        }
        // Marker: x from longitude, y from latitude (map-ish).
        float ix = (float) ((iss.lon + 180) / 360.0) * w;
        float iy = (float) (h * 0.48 - iss.lat / 90.0 * h * 0.22);
        // Orbit path hint.
        p.setStyle(Paint.Style.STROKE);
        p.setColor(Color.rgb(255, 180, 60));
        p.setStrokeWidth(3);
        android.graphics.Path path = new android.graphics.Path();
        for (int x = 0; x <= w; x += 24) {
            float yy = (float) (h * 0.48 - Math.sin(
                    (x / (double) w) * Math.PI * 2
                    + Math.toRadians(iss.lon)) * h * 0.10);
            if (x == 0) path.moveTo(x, yy); else path.lineTo(x, yy);
        }
        c.drawPath(path, p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(Color.rgb(230, 235, 245));
        c.drawRect(ix - u() * 6, iy - u() * 1.1f, ix + u() * 6,
                iy + u() * 1.1f, p);
        p.setColor(Color.rgb(70, 120, 220));
        c.drawRect(ix - u() * 11, iy - u() * 2.4f, ix - u() * 7,
                iy + u() * 2.4f, p);
        c.drawRect(ix + u() * 7, iy - u() * 2.4f, ix + u() * 11,
                iy + u() * 2.4f, p);
        p.setColor(Color.rgb(255, 180, 60));
        c.drawCircle(ix, iy, u() * 1.2f, p);
        double dist = Screensaver.haversineMiles(homeLat, homeLon,
                iss.lat, iss.lon);
        double brg = Screensaver.bearingDeg(homeLat, homeLon,
                iss.lat, iss.lon);
        String[] lines = {
            String.format(Locale.US, "ISS · %,.0f MPH · %,.0f MI UP",
                    iss.velMph(), iss.altMiles()),
            String.format(Locale.US, "Lat %.2f°  Lon %.2f°  ·  %s",
                    iss.lat, iss.lon,
                    "eclipsed".equals(iss.visibility)
                            ? "in Earth's shadow" : "in sunlight"),
            String.format(Locale.US, "%,.0f mi %s of New Kensington",
                    dist, Screensaver.compass(brg)),
        };
        float y = h * 0.46f;
        for (String line : lines) {
            text(c, line, w * 0.05f, y, u() * 5,
                    Color.rgb(255, 200, 110), false, Paint.Align.LEFT);
            y += h * 0.085f;
        }
        if (issStatus.length() > 0)
            text(c, issStatus, w * 0.05f, y, u() * 3.8f,
                    Color.rgb(140, 160, 200), false, Paint.Align.LEFT);
    }

    private void drawWx(Canvas c, int w, int h) {
        c.drawColor(Color.rgb(10, 14, 18));
        if (wxBitmap != null && !wxBitmap.isRecycled()) {
            // v2.11.2: tiles are z7 (RainViewer free max; z8+
            // is a "Zoom Level Not Supported" placeholder), so
            // view the 3x3 composite cropped to a regional span.
            float scale = Math.max(w / (float) wxBitmap.getWidth(),
                    h / (float) wxBitmap.getHeight())
                    * Screensaver.WX_VIEW_SCALE;
            float dw = wxBitmap.getWidth() * scale;
            float dh = wxBitmap.getHeight() * scale;
            float dx = w / 2f - wxCenterX * dw;
            float dy = h / 2f - wxCenterY * dh;
            p.setStyle(Paint.Style.FILL);
            p.setAlpha(255);
            c.drawBitmap(wxBitmap, null,
                    new RectF(dx, dy, dx + dw, dy + dh), p);
            // City labels in bitmap space.
            for (String[] city : wxCities) {
                float x = dx + Float.parseFloat(city[1]) * dw;
                float y = dy + Float.parseFloat(city[2]) * dh;
                if (x < 0 || x > w || y < 0 || y > h) continue;
                p.setColor(Color.WHITE);
                c.drawCircle(x, y, u() * 0.7f, p);
                text(c, city[0], x + u() * 1.6f + 2, y + u() * 1.2f + 2,
                        u() * 3.6f, Color.argb(200, 0, 0, 0), true,
                        Paint.Align.LEFT);
                text(c, city[0], x + u() * 1.6f, y + u() * 1.2f,
                        u() * 3.6f, Color.rgb(220, 228, 238), true,
                        Paint.Align.LEFT);
            }
            // Home marker + range rings (precip tiles carry
            // no basemap, so rings/cities give the geography).
            float hx = w / 2f, hy = h / 2f;
            float pxPerMile = (float) (dw
                    / Screensaver.wxCompositeMiles(homeLat));
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2);
            for (int mi : new int[]{25, 50, 75}) {
                p.setColor(Color.argb(90, 160, 185, 210));
                c.drawCircle(hx, hy, mi * pxPerMile, p);
                text(c, mi + " mi", hx + mi * pxPerMile * 0.71f,
                        hy - mi * pxPerMile * 0.71f, u() * 3.2f,
                        Color.rgb(150, 175, 200), false,
                        Paint.Align.LEFT);
            }
            p.setColor(Retro.ORANGE);
            p.setStyle(Paint.Style.FILL);
            c.drawCircle(hx, hy, u() * 1.2f, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(3);
            c.drawCircle(hx, hy, u() * 2.6f, p);
            p.setStyle(Paint.Style.FILL);
        } else {
            text(c, wxLabel.length() > 0 ? wxLabel
                    : "Loading weather radar…", w / 2f, h / 2f,
                    u() * 6, Color.rgb(180, 195, 215), false,
                    Paint.Align.CENTER);
        }
        // Clock panel.
        p.setColor(Color.argb(205, 0, 0, 0));
        c.drawRoundRect(new RectF(w * 0.68f, h * 0.05f, w * 0.97f,
                h * 0.30f), u() * 2, u() * 2, p);
        text(c, timeAmPm(), w * 0.71f, h * 0.17f, u() * 8,
                Color.WHITE, true, Paint.Align.LEFT);
        text(c, dateStr(), w * 0.71f, h * 0.245f, u() * 4.4f,
                Color.rgb(180, 190, 200), false, Paint.Align.LEFT);
        if (wxLabel.length() > 0)
            text(c, wxLabel, w * 0.03f, h * 0.95f, u() * 4,
                    Color.rgb(200, 215, 230), true, Paint.Align.LEFT);
    }

    private void drawStars(Canvas c, int w, int h, long now) {
        c.drawColor(Color.rgb(5, 7, 20));
        // Faint background stars.
        p.setStyle(Paint.Style.FILL);
        for (int i = 0; i < 220; i++) {
            float x = (i * 6151 % 1000) / 1000f * w;
            float y = (i * 99991 % 900) / 1000f * h;
            p.setColor(Color.rgb(150, 165, 210));
            c.drawCircle(x, y, 1.4f, p);
        }
        // Project real stars: x by azimuth (E left, S center,
        // W right, like looking up facing south), y by altitude.
        java.util.Map<String, float[]> pos =
                new java.util.HashMap<String, float[]>();
        for (Screensaver.Star s : Screensaver.BRIGHT_STARS) {
            double[] aa = Screensaver.altAz(s.raH, s.decDeg,
                    homeLat, homeLon, now);
            if (aa[0] < 2) continue; // below horizon
            float x = (float) (w * (0.5 - (aa[1] - 180) / 360.0));
            float y = (float) (h * 0.92 - aa[0] / 90.0 * h * 0.84);
            pos.put(s.name, new float[]{x, y});
        }
        p.setStyle(Paint.Style.STROKE);
        p.setColor(Color.argb(150, 120, 150, 230));
        p.setStrokeWidth(2);
        for (String[] line : Screensaver.STAR_LINES) {
            float[] a = pos.get(line[0]), b = pos.get(line[1]);
            if (a != null && b != null)
                c.drawLine(a[0], a[1], b[0], b[1], p);
        }
        p.setStyle(Paint.Style.FILL);
        for (Screensaver.Star s : Screensaver.BRIGHT_STARS) {
            float[] xy = pos.get(s.name);
            if (xy == null) continue;
            float r = Math.max(2f, u() * (1.5f - (float) s.mag * 0.32f));
            p.setColor(Color.rgb(255, 240, 210));
            c.drawCircle(xy[0], xy[1], r, p);
            if (s.mag < 1.2)
                text(c, s.name, xy[0] + u() * 1.6f, xy[1] - u() * 0.8f,
                        u() * 3.2f, Color.rgb(170, 190, 240), false,
                        Paint.Align.LEFT);
        }
        mono(c, "E", w * 0.03f, h * 0.95f, u() * 4.5f,
                Color.rgb(140, 160, 220), true, Paint.Align.LEFT);
        mono(c, "S", w / 2f, h * 0.95f, u() * 4.5f,
                Color.rgb(140, 160, 220), true, Paint.Align.CENTER);
        mono(c, "W", w * 0.97f, h * 0.95f, u() * 4.5f,
                Color.rgb(140, 160, 220), true, Paint.Align.RIGHT);
        text(c, timeStr(), w * 0.05f, h * 0.22f, u() * 15,
                Color.rgb(240, 245, 255), true, Paint.Align.LEFT);
        text(c, dateStr() + " · sky over New Kensington",
                w * 0.05f, h * 0.30f, u() * 4.4f,
                Color.rgb(150, 170, 220), false, Paint.Align.LEFT);
    }

    private void drawGame(Canvas c, int w, int h) {
        Screensaver.LiveGame g = game;
        int gold = Color.rgb(255, 182, 18);
        c.drawColor(Color.rgb(10, 10, 10));
        p.setStyle(Paint.Style.FILL);
        p.setColor(gold);
        c.drawRect(0, 0, w, h * 0.13f, p);
        text(c, g.teamName + "  ·  LIVE", w * 0.04f, h * 0.095f,
                u() * 7, Color.rgb(10, 10, 10), true, Paint.Align.LEFT);
        text(c, timeAmPm(), w * 0.96f, h * 0.095f, u() * 5.5f,
                Color.rgb(10, 10, 10), true, Paint.Align.RIGHT);
        // Scorebug card.
        p.setColor(Color.rgb(24, 24, 24));
        c.drawRoundRect(new RectF(w * 0.04f, h * 0.18f, w * 0.96f,
                h * 0.50f), u() * 3, u() * 3, p);
        p.setStyle(Paint.Style.STROKE);
        p.setColor(Color.rgb(70, 70, 70));
        p.setStrokeWidth(2);
        c.drawRoundRect(new RectF(w * 0.04f, h * 0.18f, w * 0.96f,
                h * 0.50f), u() * 3, u() * 3, p);
        p.setStyle(Paint.Style.FILL);
        text(c, "PIT", w * 0.08f, h * 0.36f, u() * 11, gold, true,
                Paint.Align.LEFT);
        mono(c, g.pitScore(), w * 0.26f, h * 0.38f, u() * 15,
                Color.WHITE, true, Paint.Align.LEFT);
        text(c, "—", w * 0.42f, h * 0.36f, u() * 10,
                Color.rgb(140, 140, 140), true, Paint.Align.LEFT);
        text(c, g.oppAbbr(), w * 0.50f, h * 0.36f, u() * 11,
                Color.rgb(200, 200, 200), true, Paint.Align.LEFT);
        mono(c, g.oppScore(), w * 0.68f, h * 0.38f, u() * 15,
                Color.WHITE, true, Paint.Align.LEFT);
        text(c, g.periodLabel(), w * 0.93f, h * 0.32f, u() * 8,
                Color.rgb(255, 90, 60), true, Paint.Align.RIGHT);
        mono(c, g.clock, w * 0.93f, h * 0.43f, u() * 7.5f,
                Color.WHITE, true, Paint.Align.RIGHT);
        if (g.situation.length() > 0)
            text(c, g.situation, w * 0.08f, h * 0.47f, u() * 5,
                    gold, true, Paint.Align.LEFT);
        float y = h * 0.58f;
        if (g.pitWinPct >= 0) {
            text(c, "WIN PROBABILITY", w * 0.04f, y, u() * 4,
                    Color.rgb(160, 160, 160), true, Paint.Align.LEFT);
            float barY = y + h * 0.02f, barH = h * 0.055f;
            p.setColor(Color.rgb(60, 60, 60));
            c.drawRoundRect(new RectF(w * 0.04f, barY, w * 0.96f,
                    barY + barH), u() * 2, u() * 2, p);
            p.setColor(gold);
            float fillW = (float) (w * 0.92 * g.pitWinPct / 100.0);
            if (fillW > u() * 4)
                c.drawRoundRect(new RectF(w * 0.04f, barY,
                        w * 0.04f + fillW, barY + barH),
                        u() * 2, u() * 2, p);
            text(c, "PIT " + Math.round(g.pitWinPct) + "%",
                    w * 0.06f, barY + barH * 0.72f, u() * 4.4f,
                    Color.rgb(10, 10, 10), true, Paint.Align.LEFT);
            y = barY + barH + h * 0.07f;
        }
        if (!g.plays.isEmpty()) {
            text(c, "LATEST PLAYS", w * 0.04f, y, u() * 4,
                    Color.rgb(160, 160, 160), true, Paint.Align.LEFT);
            y += h * 0.065f;
            for (String play : g.plays) {
                String line = "▸ " + play;
                p.setTextSize(u() * 4.8f);
                p.setTypeface(Typeface.create("sans-serif",
                        Typeface.NORMAL));
                while (p.measureText(line) > w * 0.92f
                        && line.length() > 10)
                    line = line.substring(0, line.length() - 2);
                text(c, line, w * 0.04f, y, u() * 4.8f,
                        Color.rgb(230, 230, 230), false,
                        Paint.Align.LEFT);
                y += h * 0.075f;
            }
        }
    }
}
