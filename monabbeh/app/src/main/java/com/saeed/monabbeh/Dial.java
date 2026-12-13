package com.saeed.monabbeh;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

/**
 * The sleep dial: drag around the ring to choose how long to sleep. It is a real
 * control, not decoration: every drag reports the chosen hours back.
 */
public class Dial extends View {

    public interface OnChange {
        void onHours(double hours);
    }

    private static final double MIN = 4.0, MAX = 10.0;
    private double hours = 7.5;
    private OnChange listener;

    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint handle = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint big = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint small = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();

    public Dial(Context c) {
        super(c);
        float d = c.getResources().getDisplayMetrics().density;
        track.setStyle(Paint.Style.STROKE);
        track.setStrokeWidth(d * 12);
        track.setColor(Ui.CARD2);
        arc.setStyle(Paint.Style.STROKE);
        arc.setStrokeWidth(d * 12);
        arc.setStrokeCap(Paint.Cap.ROUND);
        arc.setColor(Ui.ACCENT);
        handle.setStyle(Paint.Style.FILL);
        handle.setColor(Ui.ACCENT);
        big.setColor(Ui.TEXT);
        big.setTextAlign(Paint.Align.CENTER);
        big.setTextSize(d * 34);
        big.setFakeBoldText(true);
        small.setColor(Ui.DIM);
        small.setTextAlign(Paint.Align.CENTER);
        small.setTextSize(d * 12);
    }

    public void setHours(double h) {
        hours = Math.max(MIN, Math.min(MAX, h));
        invalidate();
    }

    public double hours() {
        return hours;
    }

    public void setOnChange(OnChange l) {
        listener = l;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth(), h = getHeight();
        float pad = getResources().getDisplayMetrics().density * 14;
        float r = Math.min(w, h) / 2f - pad;
        box.set(w / 2f - r, h / 2f - r, w / 2f + r, h / 2f + r);

        canvas.drawArc(box, 0, 360, false, track);
        float sweep = (float) (360.0 * (hours - MIN) / (MAX - MIN));
        canvas.drawArc(box, -90, sweep, false, arc);

        double a = Math.toRadians(-90 + sweep);
        float hx = (float) (w / 2f + Math.cos(a) * r);
        float hy = (float) (h / 2f + Math.sin(a) * r);
        canvas.drawCircle(hx, hy, getResources().getDisplayMetrics().density * 9, handle);

        int hh = (int) Math.floor(hours);
        int mm = (int) Math.round((hours - hh) * 60);
        String line = String.format(java.util.Locale.US, "%02d", hh);
        canvas.drawText(line, w / 2f, h / 2f + big.getTextSize() * 0.30f, big);
        canvas.drawText(mm == 0 ? Tr.t("ساعة كاملة") : (mm + " " + Tr.t("دقيقة")),
                w / 2f, h / 2f + big.getTextSize() * 0.30f + small.getTextSize() * 1.6f, small);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getAction() != MotionEvent.ACTION_DOWN && e.getAction() != MotionEvent.ACTION_MOVE) {
            return e.getAction() == MotionEvent.ACTION_UP;
        }
        float w = getWidth(), h = getHeight();
        double angle = Math.toDegrees(Math.atan2(e.getY() - h / 2f, e.getX() - w / 2f)) + 90;
        if (angle < 0) angle += 360;
        double raw = MIN + (angle / 360.0) * (MAX - MIN);
        double snapped = Math.round(raw * 4) / 4.0;   // quarter of an hour
        if (snapped != hours) {
            hours = Math.max(MIN, Math.min(MAX, snapped));
            invalidate();
            if (listener != null) listener.onHours(hours);
        }
        return true;
    }
}
