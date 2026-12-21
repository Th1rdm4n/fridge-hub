package com.muse.fridgehub;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.View;
import java.util.Calendar;

/** Graphical analog clock for the Duet B header/rail (v2.9.0). */
public class AnalogClockView extends View {
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tick = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint hour = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint minute = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final boolean dark;

    public AnalogClockView(Context c, boolean dark) {
        super(c);
        this.dark = dark;
        ring.setStyle(Paint.Style.STROKE);
        ring.setColor(Retro.ORANGE);
        tick.setColor(dark ? Color.WHITE : Retro.MUTED);
        hour.setColor(dark ? Color.WHITE : Retro.INK);
        hour.setStrokeCap(Paint.Cap.ROUND);
        minute.setColor(Retro.ORANGE);
        minute.setStrokeCap(Paint.Cap.ROUND);
    }

    @Override protected void onDraw(Canvas cv) {
        float w = getWidth(), h = getHeight();
        float cx = w / 2f, cy = h / 2f, r = Math.min(w, h) / 2f - 3f;
        if (r <= 4) return;
        ring.setStrokeWidth(Math.max(3f, r * 0.07f));
        cv.drawCircle(cx, cy, r, ring);
        tick.setStrokeWidth(Math.max(2f, r * 0.045f));
        for (int i = 0; i < 12; i++) {
            double a = i * Math.PI / 6;
            float r1 = r * (i % 3 == 0 ? 0.80f : 0.88f);
            cv.drawLine(cx + (float) Math.sin(a) * r1,
                    cy - (float) Math.cos(a) * r1,
                    cx + (float) Math.sin(a) * r * 0.94f,
                    cy - (float) Math.cos(a) * r * 0.94f, tick);
        }
        Calendar now = Calendar.getInstance();
        double ha = ((now.get(Calendar.HOUR) % 12)
                + now.get(Calendar.MINUTE) / 60.0) * Math.PI / 6;
        double ma = (now.get(Calendar.MINUTE)
                + now.get(Calendar.SECOND) / 60.0) * Math.PI / 30;
        hour.setStrokeWidth(Math.max(4f, r * 0.11f));
        cv.drawLine(cx, cy, cx + (float) Math.sin(ha) * r * 0.52f,
                cy - (float) Math.cos(ha) * r * 0.52f, hour);
        minute.setStrokeWidth(Math.max(3f, r * 0.07f));
        cv.drawLine(cx, cy, cx + (float) Math.sin(ma) * r * 0.78f,
                cy - (float) Math.cos(ma) * r * 0.78f, minute);
        Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
        dot.setColor(Retro.ORANGE_DARK);
        cv.drawCircle(cx, cy, Math.max(3f, r * 0.09f), dot);
    }
}
