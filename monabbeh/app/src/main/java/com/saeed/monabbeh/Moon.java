package com.saeed.monabbeh;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.View;

/**
 * The hero at the top of the home screen: a crescent with a soft glow, drawn
 * from the palette rather than shipped as artwork, so swapping the palette
 * changes it too.
 */
public class Moon extends View {

    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint body = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint star = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path crescent = new Path();
    private final Path cut = new Path();

    public Moon(Context c) {
        super(c);
        body.setStyle(Paint.Style.FILL);
        star.setStyle(Paint.Style.FILL);
        glow.setStyle(Paint.Style.FILL);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w == 0 || h == 0) return;
        float cx = w * 0.5f;
        float cy = h * 0.58f;
        float r = Math.min(w, h) * 0.29f;

        glow.setShader(new RadialGradient(cx, cy, r * 2.2f,
                new int[]{Ui.glow(0.5f), Ui.glow(0.10f), Color.TRANSPARENT},
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawCircle(cx, cy, r * 2.2f, glow);

        crescent.reset();
        crescent.addCircle(cx, cy, r, Path.Direction.CW);
        cut.reset();
        cut.addCircle(cx + r * 0.55f, cy - r * 0.28f, r * 0.92f, Path.Direction.CW);
        crescent.op(cut, Path.Op.DIFFERENCE);
        body.setColor(Ui.HERO);
        canvas.drawPath(crescent, body);

        star.setColor(Ui.HERO);
        drawStar(canvas, cx + r * 0.80f, cy - r * 0.60f, r * 0.20f);
        drawStar(canvas, cx + r * 1.10f, cy - r * 0.10f, r * 0.10f);
        drawStar(canvas, cx + r * 0.50f, cy - r * 1.00f, r * 0.08f);
    }

    private void drawStar(Canvas canvas, float x, float y, float r) {
        Path p = new Path();
        for (int i = 0; i < 10; i++) {
            double a = Math.PI / 2 + i * Math.PI / 5;
            float rr = (i % 2 == 0) ? r : r * 0.45f;
            float px = x + (float) Math.cos(a) * rr;
            float py = y - (float) Math.sin(a) * rr;
            if (i == 0) p.moveTo(px, py);
            else p.lineTo(px, py);
        }
        p.close();
        canvas.drawPath(p, star);
    }
}
