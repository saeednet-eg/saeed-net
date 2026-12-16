package com.saeed.idscan

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.drawable.Drawable
import android.net.Uri
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import androidx.appcompat.widget.AppCompatImageView
import kotlin.math.min

/**
 * An image the user can pinch to zoom and drag around to inspect details.
 *
 * Only the view is transformed, never the bitmap, so exports and the manual corner
 * editor keep working on the untouched image.
 */
class ZoomableImageView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyle: Int = 0
) : AppCompatImageView(context, attrs, defStyle) {

    private val matrix = Matrix()
    private var fitScale = 1f
    private var zoom = 1f
    private var lastX = 0f
    private var lastY = 0f
    private var panning = false
    private var dragStartY = 0f
    private var draggingDown = false
    /** A single tap, used by the preview to open the full-screen view. */
    var onTap: (() -> Unit)? = null
    /** A downward drag while the image is not zoomed, for swipe-to-dismiss. */
    var onSwipeDown: ((dy: Float) -> Unit)? = null
    var onSwipeDownEnd: ((dy: Float) -> Unit)? = null

    private val scaleDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                val next = (zoom * detector.scaleFactor).coerceIn(1f, 8f)
                val applied = next / zoom
                if (applied == 1f) return true
                zoom = next
                matrix.postScale(applied, applied, detector.focusX, detector.focusY)
                constrain()
                imageMatrix = matrix
                return true
            }
        }
    )

    private val tapDetector = GestureDetector(
        context,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onDoubleTap(e: MotionEvent): Boolean {
                val target = if (zoom > 1.5f) 1f else 2.5f
                applyZoom(target / zoom, e.x, e.y)
                return true
            }
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                onTap?.invoke()
                return onTap != null
            }
        }
    )
    init {
        scaleType = ScaleType.MATRIX
    }
    /** Zooms in around the middle of the view, for the on-screen + button. */
    fun zoomIn() = applyZoom(1.45f, width / 2f, height / 2f)
    /** Zooms out around the middle of the view, for the on-screen - button. */
    fun zoomOut() = applyZoom(1f / 1.45f, width / 2f, height / 2f)
    private fun applyZoom(factor: Float, focusX: Float, focusY: Float) {
        if (drawable == null) return
        val next = (zoom * factor).coerceIn(1f, 8f)
        val applied = next / zoom
        if (applied == 1f) return
        zoom = next
        matrix.postScale(applied, applied, focusX, focusY)
        constrain()
        imageMatrix = matrix
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        fit()
    }

    override fun setImageDrawable(drawable: Drawable?) {
        super.setImageDrawable(drawable)
        post { fit() }
    }

    override fun setImageBitmap(bm: Bitmap?) {
        super.setImageBitmap(bm)
        post { fit() }
    }

    override fun setImageURI(uri: Uri?) {
        super.setImageURI(uri)
        post { fit() }
    }

    /** Fits the image inside the view again and drops any zoom the user applied. */
    fun fit() {
        val d = drawable ?: return
        val vw = width.toFloat()
        val vh = height.toFloat()
        val iw = d.intrinsicWidth.toFloat()
        val ih = d.intrinsicHeight.toFloat()
        if (vw <= 0f || vh <= 0f || iw <= 0f || ih <= 0f) return
        fitScale = min(vw / iw, vh / ih)
        zoom = 1f
        matrix.reset()
        matrix.postScale(fitScale, fitScale)
        matrix.postTranslate((vw - iw * fitScale) / 2f, (vh - ih * fitScale) / 2f)
        imageMatrix = matrix
    }

    private fun dp(v: Float) = v * resources.displayMetrics.density
    private fun constrain() {
        val d = drawable ?: return
        val vw = width.toFloat()
        val vh = height.toFloat()
        if (vw <= 0f || vh <= 0f) return
        val values = FloatArray(9)
        matrix.getValues(values)
        val tx = values[Matrix.MTRANS_X]
        val ty = values[Matrix.MTRANS_Y]
        val dw = d.intrinsicWidth * values[Matrix.MSCALE_X]
        val dh = d.intrinsicHeight * values[Matrix.MSCALE_Y]
        var dx = 0f
        var dy = 0f
        if (dw <= vw) {
            dx = (vw - dw) / 2f - tx
        } else {
            if (tx > 0f) dx = -tx
            if (tx + dw < vw) dx = vw - (tx + dw)
        }
        if (dh <= vh) {
            dy = (vh - dh) / 2f - ty
        } else {
            if (ty > 0f) dy = -ty
            if (ty + dh < vh) dy = vh - (ty + dh)
        }
        if (dx != 0f || dy != 0f) matrix.postTranslate(dx, dy)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            parent?.requestDisallowInterceptTouchEvent(true)
        }
        tapDetector.onTouchEvent(event)
        scaleDetector.onTouchEvent(event)
        if (scaleDetector.isInProgress) {
            panning = false
            return true
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastX = event.x
                lastY = event.y
                dragStartY = event.y
                draggingDown = false
                panning = zoom > 1.01f
            }
            MotionEvent.ACTION_MOVE -> {
                if (panning) {
                    matrix.postTranslate(event.x - lastX, event.y - lastY)
                    constrain()
                    imageMatrix = matrix
                    lastX = event.x
                    lastY = event.y
                } else if (onSwipeDown != null && zoom <= 1.01f) {
                    val dy = event.y - dragStartY
                    if (dy > dp(10f)) {
                        draggingDown = true
                        onSwipeDown?.invoke(dy)
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (draggingDown) {
                    onSwipeDownEnd?.invoke(event.y - dragStartY)
                    draggingDown = false
                }
                panning = false
            }
        }
        return true
    }
}
