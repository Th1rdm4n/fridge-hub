package com.muse.fridgehub;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/** MEAT COOK header button (v2.17.0): a steak outline in ice
 *  with an orange thermometer over it, on a dark rounded
 *  square — drawn after the mockup Matthew approved Jan 1,
 *  2027. Lives in the Duet header on the DINNER + SHOPPING
 *  page only, immediately left of the analog clock. The small
 *  orange dot at the corner lights when the Chef iQ probe is
 *  reporting in Home Assistant. */
public class MeatIconView extends View {
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ice = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint orange = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean live;

    public MeatIconView(Context c) {
        super(c);
        setContentDescription("Meat cook — Chef iQ probe");
        fill.setStyle(Paint.Style.FILL);
        stroke.setStyle(Paint.Style.STROKE);
        ice.setStyle(Paint.Style.STROKE);
        ice.setColor(Retro.ON_BG);
        ice.setStrokeCap(Paint.Cap.ROUND);
        orange.setStyle(Paint.Style.STROKE);
        orange.setColor(Retro.ORANGE);
        orange.setStrokeCap(Paint.Cap.ROUND);
        dotPaint.setStyle(Paint.Style.FILL);
    }

    public void setLive(boolean live) {
        if (this.live != live) {
            this.live = live;
            invalidate();
        }
    }

    public boolean isLive() { return live; }

    @Override protected void drawableStateChanged() {
        super.drawableStateChanged();
        invalidate();
    }

    @Override protected void onDraw(Canvas cv) {
        float w = getWidth(), h = getHeight();
        if (w <= 8 || h <= 8) return;
        float d = getResources().getDisplayMetrics().density;
        float inset = 2f * d;
        RectF sq = new RectF(inset, inset, w - inset, h - inset);
        // Dark rounded square (pressed = one lift lighter).
        fill.setColor(isPressed() ? Retro.TEAL_DEEP : Retro.PANEL_DARK);
        float rad = Math.min(w, h) * 0.26f;
        cv.drawRoundRect(sq, rad, rad, fill);
        stroke.setColor(0x59EEF5F2); // ice at ~35%
        stroke.setStrokeWidth(Math.max(1f, 1f * d));
        cv.drawRoundRect(sq, rad, rad, stroke);

        float cx = w / 2f, cy = h / 2f;
        float sw = w * 0.62f, sh = h * 0.50f;   // steak size
        // Steak outline: a plump rounded slab, slightly
        // kidney-bent, drawn as four cubics.
        Path steak = new Path();
        float l = cx - sw / 2f, rgt = cx + sw / 2f;
        float t = cy - sh / 2f, b = cy + sh / 2f;
        steak.moveTo(l + sw * 0.10f, t + sh * 0.16f);
        steak.cubicTo(l + sw * 0.30f, t - sh * 0.10f,
                rgt - sw * 0.28f, t - sh * 0.06f,
                rgt - sw * 0.06f, t + sh * 0.22f);
        steak.cubicTo(rgt + sw * 0.05f, cy,
                rgt - sw * 0.10f, b - sh * 0.10f,
                cx + sw * 0.05f, b);
        steak.cubicTo(l + sw * 0.18f, b + sh * 0.08f,
                l - sw * 0.05f, b - sh * 0.28f,
                l + sw * 0.10f, t + sh * 0.16f);
        steak.close();
        ice.setStrokeWidth(Math.max(2f, 2.2f * d));
        cv.drawPath(steak, ice);
        // Bone/fat oval inside, lower-left of centre.
        ice.setStrokeWidth(Math.max(1.5f, 1.6f * d));
        cv.drawOval(new RectF(cx - sw * 0.30f, cy - sh * 0.05f,
                cx - sw * 0.08f, cy + sh * 0.22f), ice);

        // Orange thermometer: stem down the middle into a bulb.
        float stemTop = t + sh * 0.10f;
        float bulbCy = cy + sh * 0.16f;
        float bulbR = sh * 0.17f;
        orange.setStrokeWidth(Math.max(2.5f, 3f * d));
        cv.drawLine(cx + sw * 0.16f, stemTop,
                cx + sw * 0.16f, bulbCy, orange);
        Paint bulb = new Paint(Paint.ANTI_ALIAS_FLAG);
        bulb.setStyle(Paint.Style.FILL);
        bulb.setColor(Retro.ORANGE);
        cv.drawCircle(cx + sw * 0.16f, bulbCy, bulbR, bulb);

        // Live dot at the top-right corner.
        if (live) {
            float dr = Math.max(4f, 5f * d);
            float dx = w - inset - dr * 0.55f, dy = inset + dr * 0.55f;
            dotPaint.setColor(Retro.PANEL_DARK);
            cv.drawCircle(dx, dy, dr + 1.6f * d, dotPaint);
            dotPaint.setColor(Retro.ORANGE);
            cv.drawCircle(dx, dy, dr, dotPaint);
        }
    }
}
