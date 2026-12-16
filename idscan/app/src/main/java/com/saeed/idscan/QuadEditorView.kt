package com.saeed.idscan
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import kotlin.math.hypot
import kotlin.math.min
/** Shows the photo with the four card corners, each one draggable. */
class QuadEditorView(context: Context) : View(context) {
    private var bmp: Bitmap? = null
    private val quad = Array(4) { PointF() }
    private var dragIndex = -1
    private var scale = 1f
    private var offX = 0f
    private var offY = 0f
    private var zoom = 1f
    private var panX = 0f
    private var panY = 0f
    private var panning = false
    private var lastX = 0f
    private var lastY = 0f
    private val scaleDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                val next = (zoom * detector.scaleFactor).coerceIn(1f, 8f)
                val applied = next / zoom
                if (applied == 1f) return true
                zoom = next
                panX = detector.focusX - offX - (detector.focusX - offX - panX) * applied
                panY = detector.focusY - offY - (detector.focusY - offY - panY) * applied
                clampPan()
                invalidate()
                return true
            }
        }
    )
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#2EBD85")
        style = Paint.Style.STROKE
        strokeWidth = dp(3f)
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#332EBD85")
        style = Paint.Style.FILL
    }
    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }
    private val handleRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#2EBD85")
        style = Paint.Style.STROKE
        strokeWidth = dp(3f)
    }
    private fun dp(v: Float) = v * resources.displayMetrics.density
    fun setImage(bitmap: Bitmap, corners: List<PointF>) {
        bmp = bitmap
        corners.take(4).forEachIndexed { i, p -> quad[i].set(p.x, p.y) }
        requestLayout()
        invalidate()
    }
    fun resetCorners(corners: List<PointF>) {
        corners.take(4).forEachIndexed { i, p -> quad[i].set(p.x, p.y) }
        invalidate()
    }
    private fun recompute() {
        val b = bmp ?: return
        val availW = width.toFloat()
        val availH = height.toFloat()
        if (availW <= 0f || availH <= 0f) return
        scale = min(availW / b.width, availH / b.height)
        offX = (availW - b.width * scale) / 2f
        offY = (availH - b.height * scale) / 2f
    }
    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        recompute()
    }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val b = bmp ?: return
        recompute()
        val eff = scale * zoom
        val dx = offX + panX
        val dy = offY + panY
        val dst = android.graphics.RectF(dx, dy, dx + b.width * eff, dy + b.height * eff)
        canvas.drawBitmap(b, null, dst, Paint(Paint.FILTER_BITMAP_FLAG))
        val path = Path()
        for (i in 0..3) {
            val vx = dx + quad[i].x * eff
            val vy = dy + quad[i].y * eff
            if (i == 0) path.moveTo(vx, vy) else path.lineTo(vx, vy)
        }
        path.close()
        canvas.drawPath(path, fillPaint)
        canvas.drawPath(path, linePaint)
        for (i in 0..3) {
            val vx = dx + quad[i].x * eff
            val vy = dy + quad[i].y * eff
            canvas.drawCircle(vx, vy, dp(11f), handlePaint)
            canvas.drawCircle(vx, vy, dp(11f), handleRing)
        }
    }
    private fun clampPan() {
        val b = bmp ?: return
        val eff = scale * zoom
        val imgW = b.width * eff
        val imgH = b.height * eff
        val vw = width.toFloat()
        val vh = height.toFloat()
        val minX = min(0f, vw - imgW - offX)
        val maxX = maxOf(0f, vw - imgW - offX)
        val minY = min(0f, vh - imgH - offY)
        val maxY = maxOf(0f, vh - imgH - offY)
        panX = panX.coerceIn(minX, maxX)
        panY = panY.coerceIn(minY, maxY)
    }
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (bmp == null) return false
        scaleDetector.onTouchEvent(event)
        if (scaleDetector.isInProgress) {
            dragIndex = -1
            panning = false
            return true
        }
        val eff = scale * zoom
        val dx = offX + panX
        val dy = offY + panY
        val touchRadius = dp(34f)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                var best = -1
                var bestDist = touchRadius
                for (i in 0..3) {
                    val vx = dx + quad[i].x * eff
                    val vy = dy + quad[i].y * eff
                    val d = hypot(event.x - vx, event.y - vy)
                    if (d < bestDist) { bestDist = d; best = i }
                }
                dragIndex = best
                panning = best < 0
                lastX = event.x
                lastY = event.y
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val i = dragIndex
                if (i >= 0) {
                    val b = bmp ?: return false
                    val ix = ((event.x - dx) / eff).coerceIn(0f, b.width.toFloat())
                    val iy = ((event.y - dy) / eff).coerceIn(0f, b.height.toFloat())
                    quad[i].set(ix, iy)
                    invalidate()
                    return true
                }
                if (panning) {
                    panX += event.x - lastX
                    panY += event.y - lastY
                    lastX = event.x
                    lastY = event.y
                    clampPan()
                    invalidate()
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                dragIndex = -1
                panning = false
            }
        }
        return true
    }
    fun quadInImage(): List<PointF> = quad.map { PointF(it.x, it.y) }
}
