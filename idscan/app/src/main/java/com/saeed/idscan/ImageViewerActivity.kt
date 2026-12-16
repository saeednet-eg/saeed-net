package com.saeed.idscan
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import kotlin.concurrent.thread
/** The finished page, full screen: pinch to zoom, drag to move, double tap, swipe down to close. */
class ImageViewerActivity : AppCompatActivity() {
    companion object {
        const val EXTRA_PATH = "path"
        const val EXTRA_TITLE = "title"
        fun intent(context: Context, path: String, title: String): Intent =
            Intent(context, ImageViewerActivity::class.java)
                .putExtra(EXTRA_PATH, path)
                .putExtra(EXTRA_TITLE, title)
    }
    private lateinit var image: ZoomableImageView
    private lateinit var loading: TextView
    private lateinit var chrome: FrameLayout
    private var bitmap: Bitmap? = null
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        val path = intent.getStringExtra(EXTRA_PATH) ?: run { finish(); return }
        val title = intent.getStringExtra(EXTRA_TITLE) ?: ""
        val root = FrameLayout(this).apply { setBackgroundColor(Color.parseColor("#101917")) }
        image = ZoomableImageView(this).apply {
            scaleType = android.widget.ImageView.ScaleType.MATRIX
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        root.addView(image)
        loading = TextView(this).apply {
            text = "بفتح الصورة…"
            setTextColor(Color.parseColor("#CFE3DB"))
            textSize = 15f
            gravity = Gravity.CENTER
        }
        root.addView(loading, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER
        ))
        chrome = FrameLayout(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        val bar = FrameLayout(this)
        val titleView = TextView(this).apply {
            text = title
            setTextColor(Color.parseColor("#F4F6F4"))
            textSize = 15f
            setPadding(dp(18), dp(16), dp(18), dp(16))
            setShadowLayer(6f, 0f, 2f, Color.BLACK)
        }
        bar.addView(titleView, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.START or Gravity.CENTER_VERTICAL
        ))
        val close = TextView(this).apply {
            text = "✕"
            setTextColor(Color.parseColor("#F4F6F4"))
            textSize = 18f
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#991C2A26"))
                setStroke(dp(1), Color.parseColor("#4D6B7B75"))
            }
            setOnClickListener { finish() }
        }
        bar.addView(close, FrameLayout.LayoutParams(dp(44), dp(44), Gravity.END or Gravity.CENTER_VERTICAL).apply {
            rightMargin = dp(14)
            topMargin = dp(10)
            bottomMargin = dp(10)
        })
        chrome.addView(bar, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP
        ))
        val hint = TextView(this).apply {
            text = "دبل تاتش يكبّر، واسحب لتحت للإغلاق"
            setTextColor(Color.parseColor("#9BB0A8"))
            textSize = 13f
            gravity = Gravity.CENTER
            setPadding(0, dp(14), 0, dp(22))
            setShadowLayer(6f, 0f, 2f, Color.BLACK)
        }
        chrome.addView(hint, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM
        ))
        root.addView(chrome)
        setContentView(root)
        image.onSwipeDown = { dy ->
            image.translationY = dy
            chrome.alpha = (1f - dy / Math.max(1f, root.height.toFloat())).coerceIn(0.15f, 1f)
        }
        image.onSwipeDownEnd = { dy ->
            if (dy > dp(110)) {
                finish()
            } else {
                image.animate().translationY(0f).setDuration(150).start()
                chrome.animate().alpha(1f).setDuration(150).start()
            }
        }
        image.onTap = { chrome.visibility = if (chrome.visibility == View.VISIBLE) View.GONE else View.VISIBLE }
        thread {
            val bmp = load(path)
            runOnUiThread {
                loading.visibility = View.GONE
                if (bmp == null) {
                    loading.text = getString(R.string.error_open)
                    loading.visibility = View.VISIBLE
                    return@runOnUiThread
                }
                bitmap = bmp
                image.setImageBitmap(bmp)
            }
        }
    }
    private fun load(path: String): Bitmap? = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        var sample = 1
        val longest = Math.max(bounds.outWidth, bounds.outHeight)
        while (longest / sample > 3000) sample *= 2
        BitmapFactory.decodeFile(
            path,
            BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
        )
    } catch (t: Throwable) {
        null
    }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    override fun onDestroy() {
        super.onDestroy()
        val bmp = bitmap
        image.setImageDrawable(null)
        if (bmp != null && !bmp.isRecycled) bmp.recycle()
        bitmap = null
    }
}
