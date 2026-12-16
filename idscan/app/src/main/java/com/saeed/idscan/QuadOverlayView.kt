package com.saeed.idscan

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.view.View

/** Draws the card outline the live detector found, over the camera preview. */
class QuadOverlayView(context: android.content.Context) : View(context) {

    private var quad: List<PointF> = emptyList()
    private var imgW = 0
    private var imgH = 0

    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#2EBD85")
        style = Paint.Style.STROKE
        strokeWidth = dp(3f)
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#262EBD85")
        style = Paint.Style.FILL
    }
    private val corner = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }

    private fun dp(v: Float) = v * resources.displayMetrics.density

    fun show(quad: List<PointF>, imageWidth: Int, imageHeight: Int) {
        this.quad = quad
        this.imgW = imageWidth
        this.imgH = imageHeight
        invalidate()
    }

    fun clear() {
        quad = emptyList()
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (quad.size != 4 || imgW <= 0 || imgH <= 0) return
        val scale = minOf(width.toFloat() / imgW, height.toFloat() / imgH)
        val offX = (width - imgW * scale) / 2f
        val offY = (height - imgH * scale) / 2f
        val path = Path()
        quad.forEachIndexed { i, p ->
            val x = offX + p.x * scale
            val y = offY + p.y * scale
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        canvas.drawPath(path, fill)
        canvas.drawPath(path, line)
        for (p in quad) {
            val x = offX + p.x * scale
            val y = offY + p.y * scale
            canvas.drawCircle(x, y, dp(7f), corner)
        }
    }

    fun quadForBitmap(bmp: Bitmap): List<PointF> = quad
}
