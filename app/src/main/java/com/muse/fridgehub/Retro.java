package com.muse.fridgehub;

import android.graphics.Color;
import android.graphics.Typeface;

/**
 * Fridge Hub design system (v2.7.0 commercial polish): refined
 * paper/orange. One palette, one type family, consistent radii.
 *
 * Contrast (WCAG, on paper/white): INK 12.3:1, MUTED 6.3:1,
 * ORANGE_DARK (text orange) 5.2:1, RED_DEEP 6.5:1, TEAL_DEEP 5.4:1.
 * Vivid ORANGE is a fill/accent only — white text on it is 2.8:1,
 * so filled primaries gradient ORANGE_DARK -> ORANGE_DEEP and
 * small orange text always uses ORANGE_DARK.
 * Legacy names kept so existing call sites restyle in place.
 */
public final class Retro {
    // Core palette
    public static final int PAPER = Color.rgb(0xFA, 0xF7, 0xF2);
    public static final int SURFACE = Color.WHITE;
    public static final int INK = Color.rgb(0x26, 0x32, 0x38);
    public static final int MUTED = Color.rgb(0x52, 0x5D, 0x68);
    public static final int ORANGE = Color.rgb(0xF9, 0x73, 0x16);
    public static final int ORANGE_DARK = Color.rgb(0xC2, 0x41, 0x0C);
    public static final int ORANGE_DEEP = Color.rgb(0x9A, 0x34, 0x12);
    public static final int ORANGE_SOFT = Color.rgb(0xFF, 0xED, 0xD5);
    public static final int RED = Color.rgb(0xC9, 0x3A, 0x3A);
    public static final int RED_DEEP = Color.rgb(0xB9, 0x1C, 0x1C);
    public static final int TEAL = Color.rgb(0x2A, 0x9D, 0x8F);
    public static final int TEAL_DEEP = Color.rgb(0x1F, 0x76, 0x6E);
    public static final int LINE_GREY = Color.rgb(0xDC, 0xD3, 0xC4);

    // Legacy aliases (existing call sites)
    public static final int CREAM = Color.rgb(0xF5, 0xEF, 0xE4);
    public static final int CREAM_PANEL = PAPER;
    public static final int CARD = SURFACE;
    public static final int BURNT_ORANGE = ORANGE_DARK;
    public static final int DEEP_RED = RED_DEEP;
    public static final int HARVEST_GOLD = ORANGE_SOFT;
    public static final int MUSTARD = Color.rgb(0xB4, 0x53, 0x09);
    public static final int AVOCADO = TEAL;
    public static final int AVOCADO_DEEP = TEAL_DEEP;
    public static final int CHOC = INK;
    public static final int PANEL_DARK = Color.rgb(0x1F, 0x29, 0x33);
    public static final int GREY = MUTED;
    public static final int FADED = MUTED;
    public static final int LINE = LINE_GREY;

    // One type family everywhere (dialogs included, via theme).
    public static final Typeface HEAD = Typeface.create("sans-serif", Typeface.BOLD);
    public static final Typeface BODY = Typeface.create("sans-serif", Typeface.NORMAL);
    public static final Typeface MONO = Typeface.MONOSPACE;

    private Retro() {}
}
