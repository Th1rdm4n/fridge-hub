package com.muse.fridgehub;

import android.os.Build;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** In-memory log buffer for EXPORT LOG debugging on the old tablet. */
public final class Logg {
    private static final List<String> LINES = new ArrayList<String>();
    private static final SimpleDateFormat TS =
            new SimpleDateFormat("MM-dd HH:mm:ss", Locale.US);

    public static synchronized void log(String msg) {
        String line = TS.format(new Date()) + " " + msg;
        LINES.add(line);
        if (LINES.size() > 800) LINES.remove(0);
        android.util.Log.i("FridgeHub", msg);
    }

    public static synchronized String dump() {
        StringBuilder sb = new StringBuilder();
        sb.append("Fridge Hub 2.8.0 log\nDevice: ").append(Build.MANUFACTURER)
          .append(' ').append(Build.MODEL)
          .append("\nAndroid: ").append(Build.VERSION.RELEASE)
          .append(" (API ").append(Build.VERSION.SDK_INT).append(")\n\n");
        for (String l : LINES) sb.append(l).append('\n');
        return sb.toString();
    }

    private Logg() {}
}
