package com.muse.fridgehub;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

/** Wave accent band, after the wall-calendar inspiration:
 *  a soft teal swell with a vivid orange crest line (v2.16.0:
 *  the swell is one lift above the deep-teal ground). */
public class WaveView extends View {
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint crest = new Paint(Paint.ANTI_ALIAS_FLAG);

    public WaveView(Context ctx) {
        super(ctx);
        fill.setColor(Retro.WAVE_FILL);
        fill.setStyle(Paint.Style.FILL);
        crest.setColor(Retro.ORANGE);
        crest.setStyle(Paint.Style.STROKE);
        crest.setStrokeWidth(5f);
        crest.setStrokeCap(Paint.Cap.ROUND);
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        Path wave = new Path();
        wave.moveTo(0, h);
        wave.cubicTo(w * 0.18f, h * 0.05f, w * 0.34f, h * 0.10f, w * 0.52f, h * 0.62f);
        wave.cubicTo(w * 0.68f, h * 1.05f, w * 0.84f, h * 0.55f, w, h * 0.18f);
        wave.lineTo(w, h);
        wave.close();
        canvas.drawPath(wave, fill);
        Path line = new Path();
        line.moveTo(0, h);
        line.cubicTo(w * 0.18f, h * 0.05f, w * 0.34f, h * 0.10f, w * 0.52f, h * 0.62f);
        line.cubicTo(w * 0.68f, h * 1.05f, w * 0.84f, h * 0.55f, w, h * 0.18f);
        canvas.drawPath(line, crest);
    }
}
