package com.muse.fridgehub;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.View;
import java.util.ArrayList;
import java.util.List;

/**
 * One scrolling ticker row (v2.10.0). Custom-drawn marquee:
 * segments in white, orange dot separators, slow constant
 * speed, wraps seamlessly. Static when content fits. Only a
 * user tap pauses it (v2.11.1: night dim dims brightness but
 * never freezes the crawl, hub or screensaver).
 */
public class TickerView extends View {
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private List<String> segments = new ArrayList<String>();
    private float offset = 0f;
    private long lastFrameMs = 0;
    private boolean userPaused = false;
    private final float speedPxPerSec;
    private final float sepWidth;

    private final Runnable frame = new Runnable() {
        public void run() {
            if (!shouldScroll()) {
                // Self-heal: a transient not-shown / zero-width
                // moment (window hidden for a permission dialog,
                // shell rebuild) must not kill the crawl for good
                // -- the old code returned here and nothing ever
                // reposted. Keep checking unless tap-paused or
                // the content genuinely fits.
                if (!userPaused && totalWidth() > 0)
                    postDelayed(this, 500);
                return;
            }
            long now = System.currentTimeMillis();
            if (lastFrameMs > 0) {
                float dt = (now - lastFrameMs) / 1000f;
                offset += speedPxPerSec * dt;
                float total = totalWidth();
                if (total > 0 && offset >= total) offset -= total;
            }
            lastFrameMs = now;
            invalidate();
            postDelayed(this, 50);
        }
    };

    public TickerView(Context ctx, float textSizeSp, float speedDpPerSec) {
        super(ctx);
        float density = getResources().getDisplayMetrics().density;
        float scaled = getResources().getDisplayMetrics().scaledDensity;
        textPaint.setColor(Color.WHITE);
        textPaint.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        textPaint.setTextSize(textSizeSp * scaled);
        dotPaint.setColor(Retro.ORANGE);
        dotPaint.setTypeface(textPaint.getTypeface());
        dotPaint.setTextSize(textSizeSp * scaled);
        speedPxPerSec = speedDpPerSec * density;
        sepWidth = dotPaint.measureText("  ●  ");
        setBackgroundColor(Retro.TICKER_BG);
    }

    public void setSegments(List<String> segs) {
        segments = segs == null
                ? new ArrayList<String>() : new ArrayList<String>(segs);
        offset = 0f;
        lastFrameMs = 0;
        invalidate();
        restart();
    }

    public void setUserPaused(boolean p) {
        userPaused = p;
        lastFrameMs = 0;
        restart();
    }
    public boolean isUserPaused() { return userPaused; }

    /** Re-kick the crawl after wake / preview exit / resume. */
    public void kick() {
        lastFrameMs = 0;
        restart();
    }

    private boolean shouldScroll() {
        return Duet.tickerScrolls(userPaused, isShown(),
                totalWidth(), getWidth());
    }

    private void restart() {
        removeCallbacks(frame);
        if (shouldScroll()) postDelayed(frame, 50);
        else invalidate();
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        restart();
    }
    @Override protected void onDetachedFromWindow() {
        removeCallbacks(frame);
        super.onDetachedFromWindow();
    }
    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        restart();
    }
    @Override protected void onVisibilityChanged(View v, int vis) {
        super.onVisibilityChanged(v, vis);
        restart();
    }
    @Override protected void onWindowVisibilityChanged(int vis) {
        super.onWindowVisibilityChanged(vis);
        // Window hide/show (permission dialog, app switch) does
        // NOT fire onVisibilityChanged -- without this the frame
        // runnable died while hidden and never resumed.
        if (vis == View.VISIBLE) kick();
    }

    private float totalWidth() {
        float t = 0;
        for (String s : segments) t += textPaint.measureText(s) + sepWidth;
        return t;
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (segments.isEmpty()) return;
        Paint.FontMetrics fm = textPaint.getFontMetrics();
        float baseline = (getHeight() - fm.ascent - fm.descent) / 2f;
        float total = totalWidth();
        float x = -offset;
        // Draw enough copies to cover the width (seamless wrap).
        while (x < getWidth()) {
            for (String s : segments) {
                if (x + textPaint.measureText(s) > 0)
                    canvas.drawText(s, x, baseline, textPaint);
                x += textPaint.measureText(s);
                if (x + sepWidth > 0 && x < getWidth())
                    canvas.drawText("  ●  ", x, baseline, dotPaint);
                x += sepWidth;
                if (x >= getWidth() && total > getWidth()) break;
            }
            if (total <= getWidth()) break; // fits: draw once, static
        }
    }
}
