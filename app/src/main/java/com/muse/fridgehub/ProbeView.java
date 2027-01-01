package com.muse.fridgehub;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/** MEAT COOK probe diagram (v2.17.0): a Chef iQ probe drawn
 *  after Matthew's photo of his — pointed tip, segmented
 *  silver shaft, black handle with the probe number — with
 *  live callouts: TIP (food temp) at the point, AMBIENT at
 *  the handle, and one TIP <n> callout per probe-tip sensor
 *  HA actually reports (alternating below/above, as in the
 *  approved mockup; tip 1 nearest the point). v2.17.1: the
 *  callouts and the shaft's segment count come from the
 *  DISCOVERED tips only — Matthew's CQ60 has 3 tips, so the
 *  diagram draws 3 zones and TIP 1..3, never an invented
 *  TIP 4; with no tips discovered there are no TIP callouts
 *  and the shaft keeps a generic 5-segment look. A sensor
 *  that isn't reporting shows "—"; nothing here ever
 *  errors. All geometry is proportional to the view size. */
public class ProbeView extends View {
    private final Paint shaftFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shaftLine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint handleFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint darkBand = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint leader = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint value = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint valueOff = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint numPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private ChefIq.Readings readings;

    public ProbeView(Context c) {
        super(c);
        shaftFill.setStyle(Paint.Style.FILL);
        shaftFill.setColor(Color.rgb(0xD8, 0xE0, 0xDB));
        shaftLine.setStyle(Paint.Style.STROKE);
        shaftLine.setColor(Retro.MUTED);
        handleFill.setStyle(Paint.Style.FILL);
        handleFill.setColor(Color.rgb(0x0E, 0x22, 0x27));
        darkBand.setStyle(Paint.Style.FILL);
        darkBand.setColor(Color.rgb(0x0E, 0x22, 0x27));
        leader.setStyle(Paint.Style.STROKE);
        leader.setColor(Retro.MUTED);
        label.setTypeface(Retro.HEAD);
        label.setColor(Retro.INK);
        label.setTextAlign(Paint.Align.CENTER);
        value.setTypeface(Retro.HEAD);
        value.setColor(Retro.ORANGE_DARK);
        value.setTextAlign(Paint.Align.CENTER);
        valueOff.setTypeface(Retro.HEAD);
        valueOff.setColor(Retro.MUTED);
        valueOff.setTextAlign(Paint.Align.CENTER);
        numPaint.setTypeface(Retro.HEAD);
        numPaint.setColor(Color.WHITE);
        numPaint.setTextAlign(Paint.Align.CENTER);
    }

    public void setReadings(ChefIq.Readings r) {
        readings = r;
        invalidate();
    }

    private float clampCenter(float cx, String s, Paint p, float w) {
        float half = p.measureText(s) / 2f + 6f;
        return Math.max(half, Math.min(w - half, cx));
    }

    /** Label + value stacked at (cx, top), leader from the
     *  stack down/up to the probe edge at anchorY. */
    private void callout(Canvas cv, String lab, Double val,
                         float cx, boolean above, float probeEdgeY,
                         float w, float h) {
        float labSize = h * 0.055f;
        float valSize = h * 0.082f;
        label.setTextSize(labSize);
        value.setTextSize(valSize);
        valueOff.setTextSize(valSize);
        String v = ChefIq.fmtTemp(val);
        Paint vp = val == null ? valueOff : value;
        float cxc = clampCenter(cx, lab, label, w);
        float halfV = vp.measureText(v) / 2f + 6f;
        cxc = Math.max(halfV, Math.min(w - halfV, cxc));
        if (above) {
            float labY = h * 0.075f + labSize;
            float valY = labY + valSize * 1.12f;
            cv.drawText(lab, cxc, labY - labSize * 0.72f, label);
            cv.drawText(v, cxc, valY, vp);
            leader.setStrokeWidth(Math.max(1.5f, h * 0.006f));
            cv.drawLine(cx, valY + valSize * 0.25f, cx, probeEdgeY, leader);
        } else {
            float labY = probeEdgeY + h * 0.16f + labSize;
            float valY = labY + valSize * 1.12f;
            leader.setStrokeWidth(Math.max(1.5f, h * 0.006f));
            cv.drawLine(cx, probeEdgeY, cx, labY - labSize * 1.55f, leader);
            cv.drawText(lab, cxc, labY - labSize * 0.72f, label);
            cv.drawText(v, cxc, valY, vp);
        }
    }

    @Override protected void onDraw(Canvas cv) {
        float w = getWidth(), h = getHeight();
        if (w <= 40 || h <= 40) return;
        ChefIq.Readings r = readings;
        Double food = r == null ? null : r.foodF;
        Double amb = r == null ? null : r.ambientF;
        java.util.List<ChefIq.Tip> tips = r == null
                ? java.util.Collections.<ChefIq.Tip>emptyList()
                : r.tips;
        // Shaft zones match the discovered tip count (3 tips
        // -> 3 zones); unknown count keeps the generic
        // 5-segment mockup look.
        int seg = tips.isEmpty() ? 5 : tips.size();

        float x0 = w * 0.035f, x1 = w * 0.965f;
        float probeW = x1 - x0;
        float cy = h * 0.50f;
        float tipW = probeW * 0.045f;
        float shaftX = x0 + tipW;
        float shaftW = probeW * 0.545f;
        float shaftH = Math.max(h * 0.085f, 14f);
        float collarX = shaftX + shaftW;
        float collarW = probeW * 0.022f;
        float handleX = collarX + collarW;
        float handleH = h * 0.20f;

        // Pointed tip.
        Path tip = new Path();
        tip.moveTo(x0, cy);
        tip.lineTo(shaftX, cy - shaftH / 2f);
        tip.lineTo(shaftX, cy + shaftH / 2f);
        tip.close();
        shaftFill.setColor(Color.rgb(0xC3, 0xCF, 0xCA));
        cv.drawPath(tip, shaftFill);
        shaftFill.setColor(Color.rgb(0xD8, 0xE0, 0xDB));
        // Shaft body + segment lines (one zone per tip).
        RectF shaft = new RectF(shaftX, cy - shaftH / 2f,
                collarX, cy + shaftH / 2f);
        cv.drawRect(shaft, shaftFill);
        shaftLine.setStrokeWidth(Math.max(1f, h * 0.004f));
        cv.drawRect(shaft, shaftLine);
        for (int i = 1; i < seg; i++) {
            float sx = shaftX + shaftW * i / (float) seg;
            cv.drawLine(sx, cy - shaftH / 2f, sx, cy + shaftH / 2f,
                    shaftLine);
        }
        // Dark band just behind the tip (the probe's ring).
        cv.drawRect(shaftX + shaftW * 0.015f, cy - shaftH * 0.62f,
                shaftX + shaftW * 0.055f, cy + shaftH * 0.62f, darkBand);
        // Collar.
        shaftFill.setColor(Color.rgb(0xB9, 0xC4, 0xBF));
        cv.drawRect(collarX, cy - shaftH * 0.72f,
                handleX, cy + shaftH * 0.72f, shaftFill);
        shaftFill.setColor(Color.rgb(0xD8, 0xE0, 0xDB));
        // Handle: rounded at the butt end.
        RectF handle = new RectF(handleX, cy - handleH / 2f,
                x1, cy + handleH / 2f);
        float hr = handleH / 2f;
        cv.drawRoundRect(handle, hr * 0.55f, hr * 0.55f, handleFill);
        // Probe number on the handle, when the payload gave
        // us a believable one.
        String num = r == null ? "" : r.probeLabel;
        if (num.length() > 0) {
            numPaint.setTextSize(handleH * 0.58f);
            Paint.FontMetrics fm = numPaint.getFontMetrics();
            cv.drawText(num, handleX + (x1 - handleX) * 0.62f,
                    cy - (fm.ascent + fm.descent) / 2f, numPaint);
        }

        float topEdge = cy - shaftH / 2f;
        float botEdge = cy + shaftH / 2f;
        // Above: TIP (food, at the point) and AMBIENT (handle).
        callout(cv, "TIP", food, x0 + tipW * 0.4f, true, topEdge, w, h);
        callout(cv, "AMBIENT", amb,
                handleX + (x1 - handleX) * 0.45f, true,
                cy - handleH / 2f, w, h);
        // One callout per discovered tip, centred on its
        // shaft zone, tip 1 nearest the point; odd tips
        // below, even tips above (the mockup's alternation).
        for (int i = 0; i < tips.size(); i++) {
            ChefIq.Tip t = tips.get(i);
            float cx = shaftX + shaftW * (i + 0.5f) / (float) seg;
            boolean above = (t.num % 2 == 0);
            callout(cv, "TIP " + t.num, t.f, cx, above,
                    above ? topEdge : botEdge, w, h);
        }
    }
}
