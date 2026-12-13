package com.saeed.monabbeh;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** A small bar chart: one bar per day, drawn with the app palette. */
public class ChartView extends View {
    private final int[] values;
    private final Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int color;
    private final RectF full = new RectF();
    private final RectF filled = new RectF();

    public ChartView(Context c, int[] values, int color) {
        super(c);
        this.values = values == null ? new int[0] : values;
        this.color = color;
    }

    @Override
    protected void onMeasure(int w, int h) {
        super.onMeasure(w, h);
        setMeasuredDimension(getMeasuredWidth(), Ui.dp(getContext(), 90));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int n = values.length;
        if (n == 0) return;
        int max = 1;
        for (int v : values) if (v > max) max = v;
        float gap = Ui.dp(getContext(), 6);
        float barW = (getWidth() - gap * (n + 1)) / n;
        float radius = Math.min(barW / 2f, Ui.dp(getContext(), 6));
        track.setColor(Ui.CARD2);
        bar.setColor(color);
        for (int i = 0; i < n; i++) {
            float left = gap + i * (barW + gap);
            full.set(left, 0, left + barW, getHeight());
            canvas.drawRoundRect(full, radius, radius, track);
            float h = getHeight() * values[i] / (float) max;
            if (h > 0) {
                filled.set(left, getHeight() - h, left + barW, getHeight());
                canvas.drawRoundRect(filled, radius, radius, bar);
            }
        }
    }
}
