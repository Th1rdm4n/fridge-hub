package com.muse.fridgehub;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;

/**
 * Fridge Hub design system (v2.16.0 "Ice Cards" reskin): the badge
 * palette — deep teal ground, ice cards floating on soft shadows,
 * orange rationed to meaning. Fridge side only; the HA side has
 * its own styling and never reads these tokens.
 *
 * Layout, behavior and data are unchanged from v2.15.x — this is
 * colors, type and card styling only. Legacy names kept so every
 * existing call site restyles in place.
 *
 * Contrast (WCAG, computed at the polish pass):
 *   INK #0B353B on ice 12.9:1 · MUTED #476E66 on ice 5.1:1
 *   (brief's #5B7F7A measured 4.0:1 — darkened one step so small
 *   text stays AA on ice) · ORANGE_DARK #C2410C on ice 4.6:1 ·
 *   ON_BG ice on mid-teal 10.4:1 · ON_BG_MUTED #9CC2BA on
 *   mid-teal 5.9:1. Vivid ORANGE #F26B1D is a fill/accent only —
 *   white text on it is ~2.9:1, so filled primaries keep the
 *   ORANGE_DARK -> ORANGE_DEEP gradient (white 7.3:1 at the
 *   deep end) and small orange text uses ORANGE_DARK.
 */
public final class Retro {
    // Ground: deep teal gradient (top -> bottom), set on the
    // shell roots by MainActivity.bgGradient().
    public static final int BG_TOP = Color.rgb(0x0D, 0x47, 0x4E);
    public static final int BG_BOT = Color.rgb(0x06, 0x2A, 0x2F);
    // Text that sits directly on the teal ground (headers,
    // page titles, tab labels).
    public static final int ON_BG = Color.rgb(0xEE, 0xF5, 0xF2);
    public static final int ON_BG_MUTED = Color.rgb(0x9C, 0xC2, 0xBA);
    // Frosted tab bar: translucent ice over the teal ground.
    public static final int FROST = Color.argb(41, 0xEE, 0xF5, 0xF2);
    public static final int FROST_LINE = Color.argb(56, 0xFF, 0xFF, 0xFF);
    public static final int TAB_OFF = Color.argb(190, 0xEE, 0xF5, 0xF2);
    // Ticker band: near-black teal (was pure black).
    public static final int TICKER_BG = Color.rgb(0x04, 0x22, 0x2A);
    public static final int TICKER_DIV = Color.rgb(0x1C, 0x3D, 0x44);
    // Phone wave band fill (one lift above BG_TOP).
    public static final int WAVE_FILL = Color.rgb(0x14, 0x56, 0x5F);

    // Core palette
    public static final int PAPER = Color.rgb(0xEE, 0xF5, 0xF2);   // ice
    public static final int SURFACE = Color.rgb(0xEE, 0xF5, 0xF2); // ice cards
    public static final int INK = Color.rgb(0x0B, 0x35, 0x3B);
    public static final int MUTED = Color.rgb(0x47, 0x6E, 0x66);
    public static final int ORANGE = Color.rgb(0xF2, 0x6B, 0x1D);
    public static final int ORANGE_DARK = Color.rgb(0xC2, 0x41, 0x0C);
    public static final int ORANGE_DEEP = Color.rgb(0x9A, 0x34, 0x12);
    public static final int ORANGE_SOFT = Color.rgb(0xFD, 0xEB, 0xD8);
    public static final int RED = Color.rgb(0xC9, 0x3A, 0x3A);
    public static final int RED_DEEP = Color.rgb(0xB9, 0x1C, 0x1C);
    public static final int TEAL = Color.rgb(0x1B, 0x7F, 0x8C);
    public static final int TEAL_DEEP = Color.rgb(0x0B, 0x55, 0x63);
    public static final int LINE_GREY = Color.rgb(0xBF, 0xD5, 0xCC);

    // Legacy aliases (existing call sites)
    public static final int CREAM = Color.rgb(0xDC, 0xE9, 0xE4);
    public static final int CREAM_PANEL = PAPER;
    public static final int CARD = SURFACE;
    public static final int BURNT_ORANGE = ORANGE_DARK;
    public static final int DEEP_RED = RED_DEEP;
    public static final int HARVEST_GOLD = ORANGE_SOFT;
    public static final int MUSTARD = Color.rgb(0xB4, 0x53, 0x09);
    public static final int AVOCADO = TEAL;
    public static final int AVOCADO_DEEP = TEAL_DEEP;
    public static final int CHOC = INK;
    public static final int PANEL_DARK = Color.rgb(0x07, 0x32, 0x3A);
    public static final int GREY = MUTED;
    public static final int FADED = MUTED;
    public static final int LINE = LINE_GREY;

    // One type family everywhere: Inter (bundled, assets/fonts),
    // loaded by init() from MainActivity.onCreate before any view
    // is built. Defaults keep plain sans-serif if assets fail, so
    // a font problem can never break the app.
    public static Typeface HEAD = Typeface.create("sans-serif", Typeface.BOLD);
    public static Typeface BODY = Typeface.create("sans-serif", Typeface.NORMAL);
    public static final Typeface MONO = Typeface.MONOSPACE;

    public static void init(Context ctx) {
        try {
            Typeface regular = Typeface.createFromAsset(
                    ctx.getAssets(), "fonts/inter_regular.ttf");
            Typeface bold = Typeface.createFromAsset(
                    ctx.getAssets(), "fonts/inter_bold.ttf");
            if (regular != null) BODY = regular;
            if (bold != null) HEAD = bold;
        } catch (Exception e) {
            // Keep the sans-serif defaults.
        }
    }

    private Retro() {}
}
