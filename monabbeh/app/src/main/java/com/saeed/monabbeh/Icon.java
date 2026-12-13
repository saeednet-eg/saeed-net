package com.saeed.monabbeh;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/** Four small line icons for the floating bar, drawn from the palette. */
public class Icon extends View {

    public static final int BELL = 0, BED = 1, BOOK = 2, GRID = 3;

    private final int kind;
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);

    public Icon(Context c, int kind, int color) {
        super(c);
        this.kind = kind;
        float d = c.getResources().getDisplayMetrics().density;
        stroke.setColor(color);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(d * 1.7f);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        fill.setColor(color);
        fill.setStyle(Paint.Style.FILL);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth(), h = getHeight();
        float cx = w / 2f, cy = h / 2f;
        float r = Math.min(w, h) * 0.34f;

        if (kind == BELL) {
            // dome + skirt + clapper
            Path dome = new Path();
            dome.addArc(new RectF(cx - r * 0.85f, cy - r, cx + r * 0.85f, cy + r * 0.7f), 180, 180);
            canvas.drawPath(dome, stroke);
            canvas.drawLine(cx - r * 0.85f, cy, cx - r * 0.85f, cy + r * 0.55f, stroke);
            canvas.drawLine(cx + r * 0.85f, cy, cx + r * 0.85f, cy + r * 0.55f, stroke);
            canvas.drawLine(cx - r, cy + r * 0.55f, cx + r, cy + r * 0.55f, stroke);
            canvas.drawCircle(cx, cy + r * 0.95f, r * 0.16f, fill);
        } else if (kind == BED) {
            // a filled crescent for sleep: the same shape as the hero, unmistakable
            Path moon = new Path();
            moon.addCircle(cx, cy, r, Path.Direction.CW);
            Path bite = new Path();
            bite.addCircle(cx + r * 0.58f, cy - r * 0.30f, r * 0.90f, Path.Direction.CW);
            moon.op(bite, Path.Op.DIFFERENCE);
            canvas.drawPath(moon, fill);
            canvas.drawCircle(cx + r * 0.62f, cy - r * 0.72f, r * 0.10f, fill);
        } else if (kind == BOOK) {
            // prayer beads: a ring of dots with a tassel, so it can never read as "pause"
            int n = 9;
            for (int i = 0; i < n; i++) {
                double a = Math.toRadians(-90 + i * (360.0 / n));
                float bx = cx + (float) Math.cos(a) * r * 0.78f;
                float by = cy + (float) Math.sin(a) * r * 0.78f;
                canvas.drawCircle(bx, by, r * 0.17f, fill);
            }
            canvas.drawCircle(cx, cy + r * 1.05f, r * 0.20f, fill);
            canvas.drawLine(cx, cy + r * 0.62f, cx, cy + r * 0.85f, stroke);
        } else {
            float s = r * 0.62f;
            float gap = r * 0.18f;
            for (int i = 0; i < 4; i++) {
                float x = cx + ((i % 2 == 0) ? -1 : 1) * (s / 2 + gap / 2);
                float y = cy + ((i < 2) ? -1 : 1) * (s / 2 + gap / 2);
                canvas.drawRoundRect(new RectF(x - s / 2, y - s / 2, x + s / 2, y + s / 2),
                        s * 0.28f, s * 0.28f, fill);
            }
        }
    }
}
