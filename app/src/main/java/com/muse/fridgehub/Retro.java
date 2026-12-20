package com.muse.fridgehub;

import android.graphics.Color;
import android.graphics.Typeface;

/** Retro-70s palette shared with AD5X Monitor. Cream/light base: a fridge
 *  screen is read in bright kitchen light at arm's length, where dark UI
 *  washes out and reflects; cream + chocolate text stays legible. */
public final class Retro {
    public static final int CREAM = Color.rgb(0xF2, 0xE3, 0xC4);
    public static final int CREAM_PANEL = Color.rgb(0xF7, 0xEC, 0xD2);
    public static final int CARD = Color.rgb(0xFF, 0xFD, 0xF4);
    public static final int BURNT_ORANGE = Color.rgb(0xD9, 0x5D, 0x27);
    public static final int DEEP_RED = Color.rgb(0xB3, 0x3F, 0x1F);
    public static final int HARVEST_GOLD = Color.rgb(0xE3, 0xA7, 0x2F);
    public static final int MUSTARD = Color.rgb(0xC9, 0x8A, 0x1B);
    public static final int AVOCADO = Color.rgb(0x6C, 0x7A, 0x3A);
    public static final int AVOCADO_DEEP = Color.rgb(0x47, 0x55, 0x1F);
    public static final int CHOC = Color.rgb(0x3E, 0x24, 0x17);
    public static final int PANEL_DARK = Color.rgb(0x4A, 0x2F, 0x23);
    public static final int FADED = Color.rgb(0x8A, 0x74, 0x5C);
    public static final int LINE = Color.rgb(0xDD, 0xC9, 0xA3);

    public static final Typeface HEAD = Typeface.create("sans-serif-condensed", Typeface.BOLD);
    public static final Typeface BODY = Typeface.create("sans-serif-condensed", Typeface.NORMAL);
    public static final Typeface MONO = Typeface.MONOSPACE;

    private Retro() {}
}
