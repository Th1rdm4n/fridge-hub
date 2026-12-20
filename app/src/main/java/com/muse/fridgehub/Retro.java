package com.muse.fridgehub;

import android.graphics.Color;
import android.graphics.Typeface;

/** v2.0 wall-calendar palette: warm paper background, charcoal ink,
 *  vivid orange pops, soft red weekends, muted teal secondary.
 *  Clean and high-contrast for reading at fridge distance in bright
 *  kitchen light. Legacy names kept so existing tabs restyle in place. */
public final class Retro {
    // v2.0 palette
    public static final int PAPER = Color.rgb(0xFA, 0xF7, 0xF2);
    public static final int INK = Color.rgb(0x26, 0x32, 0x38);
    public static final int ORANGE = Color.rgb(0xF9, 0x73, 0x16);
    public static final int ORANGE_DARK = Color.rgb(0xEA, 0x58, 0x0C);
    public static final int ORANGE_SOFT = Color.rgb(0xFF, 0xED, 0xD5);
    public static final int RED = Color.rgb(0xD6, 0x45, 0x45);
    public static final int TEAL = Color.rgb(0x2A, 0x9D, 0x8F);
    public static final int TEAL_DEEP = Color.rgb(0x1F, 0x76, 0x6E);
    public static final int GREY = Color.rgb(0x6B, 0x72, 0x80);
    public static final int LINE_GREY = Color.rgb(0xE5, 0xE0, 0xD8);

    // Legacy aliases (existing call sites)
    public static final int CREAM = Color.rgb(0xF3, 0xEE, 0xE6);
    public static final int CREAM_PANEL = PAPER;
    public static final int CARD = Color.WHITE;
    public static final int BURNT_ORANGE = ORANGE;
    public static final int DEEP_RED = RED;
    public static final int HARVEST_GOLD = ORANGE_SOFT;
    public static final int MUSTARD = Color.rgb(0xD9, 0x77, 0x06);
    public static final int AVOCADO = TEAL;
    public static final int AVOCADO_DEEP = TEAL_DEEP;
    public static final int CHOC = INK;
    public static final int PANEL_DARK = Color.rgb(0x1F, 0x29, 0x33);
    public static final int FADED = GREY;
    public static final int LINE = LINE_GREY;

    public static final Typeface HEAD = Typeface.create("sans-serif", Typeface.BOLD);
    public static final Typeface BODY = Typeface.create("sans-serif", Typeface.NORMAL);
    public static final Typeface MONO = Typeface.MONOSPACE;

    private Retro() {}
}
