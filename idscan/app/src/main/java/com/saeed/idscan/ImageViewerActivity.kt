package com.saeed.idscan

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import java.io.File
import java.io.InputStream
import kotlin.concurrent.thread

/** The finished page, full screen: pinch to zoom, drag to move, double tap, swipe down to close. */
class ImageViewerActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_PATH = "path"
        const val EXTRA_TITLE = "title"

        fun intent(context: Context, source: String, title: String): Intent =
            Intent(context, ImageViewerActivity::class.java)
                .putExtra(EXTRA_PATH, source)
                .putExtra(EXTRA_TITLE, title)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    private lateinit var image: ZoomableImageView
    private lateinit var loading: TextView
    private lateinit var copyBtn: Button
    private lateinit var chrome: FrameLayout
    private var bitmap: Bitmap? = null
    private var failure: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        val source = intent.getStringExtra(EXTRA_PATH)
        val title = intent.getStringExtra(EXTRA_TITLE) ?: ""
        if (source.isNullOrBlank()) {
            finish()
            return
        }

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
            setPadding(dp(24), dp(12), dp(24), dp(12))
        }
        root.addView(loading, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER
        ))

        copyBtn = Button(this).apply {
            text = "انسخ التفاصيل"
            isAllCaps = false
            visibility = View.GONE
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                cornerRadius = dp(22).toFloat()
                setColor(Color.parseColor("#1F8A70"))
            }
            setOnClickListener {
                if (failure.isNotBlank()) {
                    Errors.copy(this@ImageViewerActivity, failure)
                    Toast.makeText(this@ImageViewerActivity, "اتنسخت", Toast.LENGTH_SHORT).show()
                }
            }
        }
        root.addView(copyBtn, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER
        ).apply { topMargin = dp(90) })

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
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.START or Gravity.CENTER_VERTICAL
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

        // Two steps: a small copy lands almost instantly, then the size the screen can show.
        thread {
            var small: Bitmap? = null
            var problem: Throwable? = null
            try {
                small = decode(source, dp(700))
            } catch (t: Throwable) {
                problem = t
            }
            if (small != null) {
                val first = small
                runOnUiThread {
                    loading.text = "بحمّل التفاصيل…"
                    bitmap = first
                    image.setImageBitmap(first)
                }
            }
            val target = Math.min(Math.max(screenWidth(), screenHeight()), 2048)
            var big: Bitmap? = null
            try {
                big = decode(source, target)
            } catch (t: Throwable) {
                problem = t
            }
            runOnUiThread {
                if (big == null && small == null) {
                    val cause = if (problem != null) Errors.cause(problem) else describeMissing(source)
                    val extra = "opening " + source.take(200)
                    failure = "مش قادر أفتح الصورة — " + cause + "\n\n" + Errors.log(this, "viewer", problem, extra)
                    loading.text = "مش قادر أفتح الصورة\n" + cause
                    loading.setTextColor(Color.parseColor("#FFD9D2"))
                    copyBtn.visibility = View.VISIBLE
                    return@runOnUiThread
                }
                loading.visibility = View.GONE
                if (big != null && big !== bitmap) {
                    val old = bitmap
                    bitmap = big
                    image.setImageBitmap(big)
                    if (old != null && !old.isRecycled) old.recycle()
                }
            }
        }
    }

    /**
     * A plain path or a content:// URI, decoded to at most [maxLongest] pixels on the long
     * side. Never the full 2480×3159 page: that is what froze the phone before.
     */
    private fun decode(source: String, maxLongest: Int): Bitmap? {
        val uri = if (source.startsWith("content://") || source.startsWith("file://")) Uri.parse(source) else null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        stream(uri, source)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        val longest = Math.max(bounds.outWidth, bounds.outHeight)
        while (longest / (sample * 2) >= maxLongest) sample *= 2
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = if (maxLongest > 900) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888
        }
        return try {
            stream(uri, source)?.use { BitmapFactory.decodeStream(it, null, opts) }
        } catch (o: OutOfMemoryError) {
            // one more try at a quarter of the size
            opts.inSampleSize = sample * 2
            stream(uri, source)?.use { BitmapFactory.decodeStream(it, null, opts) }
        }
    }

    private fun screenWidth() = resources.displayMetrics.widthPixels
    private fun screenHeight() = resources.displayMetrics.heightPixels

    private fun stream(uri: Uri?, source: String): InputStream? =
        if (uri != null) contentResolver.openInputStream(uri) else File(source).inputStream()

    private fun describeMissing(source: String): String {
        if (source.startsWith("content://")) return "الصلاحية على الصورة خلصت — اقفل الصورة وافتحها تاني."
        val f = File(source)
        return if (!f.exists()) "الملف مش موجود في " + f.parent + " — غالبًا اتمسح." else "الملف مش صورة صالحة."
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
