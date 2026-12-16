package com.saeed.idscan
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PointF
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import java.io.File
import kotlin.concurrent.thread
/** Lets the user nudge the four corners before the card is flattened. */
class CropActivity : AppCompatActivity() {
    companion object {
        const val EXTRA_IMAGE = "image"
        const val EXTRA_QUAD = "quad"
        const val EXTRA_OUT = "out"
        fun intent(context: Context, image: String, quad: List<PointF>?, out: String): Intent {
            val i = Intent(context, CropActivity::class.java)
            i.putExtra(EXTRA_IMAGE, image)
            i.putExtra(EXTRA_OUT, out)
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (quad != null && quad.size == 4) {
                val arr = FloatArray(8)
                quad.forEachIndexed { idx, p ->
                    arr[idx * 2] = p.x
                    arr[idx * 2 + 1] = p.y
                }
                i.putExtra(EXTRA_QUAD, arr)
            }
            return i
        }
    }
    private lateinit var editor: QuadEditorView
    private lateinit var hint: TextView
    private var bitmap: Bitmap? = null
    private var autoQuad: List<PointF> = emptyList()
    private lateinit var outPath: String
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val source = intent.getStringExtra(EXTRA_IMAGE) ?: run { finish(); return }
        outPath = intent.getStringExtra(EXTRA_OUT) ?: File(cacheDir, "card.jpg").absolutePath
        val passed = intent.getFloatArrayExtra(EXTRA_QUAD)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0B1412"))
        }
        hint = TextView(this).apply {
            text = getString(R.string.crop_hint)
            setTextColor(Color.parseColor("#8FA7A0"))
            textSize = 13f
            gravity = Gravity.CENTER
            setPadding(24, 24, 24, 16)
        }
        editor = QuadEditorView(this)
        val editorHolder = FrameLayout(this)
        editorHolder.addView(editor, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        root.addView(hint)
        root.addView(editorHolder, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(16, 16, 16, 32)
        }
        val reset = Button(this).apply { text = getString(R.string.crop_reset) }
        val cancel = Button(this).apply { text = getString(R.string.crop_cancel) }
        val ok = Button(this).apply {
            text = getString(R.string.crop_ok)
            setBackgroundColor(Color.parseColor("#2EBD85"))
            setTextColor(Color.parseColor("#04150F"))
        }
        row.addView(reset, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(cancel, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(ok, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(row)
        setContentView(root)
        reset.setOnClickListener { if (autoQuad.isNotEmpty()) editor.resetCorners(autoQuad) }
        cancel.setOnClickListener { setResult(Activity.RESULT_CANCELED); finish() }
        ok.setOnClickListener { finishCrop() }
        thread {
            var bmp: Bitmap? = null
            var problem: Throwable? = null
            try {
                bmp = ImageUtil.load(this, source, 3200)
            } catch (t: Throwable) {
                problem = t
            }
            if (bmp == null) {
                val cause = if (problem != null) Errors.cause(problem)
                else if (source.startsWith("content://")) "الصلاحية على الصورة خلصت — اختارها من المعرض تاني"
                else "الملف مش موجود — ممكن اتمسح"
                val detail = Errors.log(this, "crop-open", problem, "opening " + source.take(160))
                runOnUiThread {
                    androidx.appcompat.app.AlertDialog.Builder(this)
                        .setTitle("مش قادر أفتح الصورة")
                        .setMessage(cause)
                        .setPositiveButton("انسخ التفاصيل") { _, _ ->
                            Errors.copy(this, "مش قادر أفتح الصورة — " + cause + "\n\n" + detail)
                            Toast.makeText(this, "اتنسخت", Toast.LENGTH_SHORT).show()
                        }
                        .setNegativeButton("تمام") { _, _ -> }
                        .setOnDismissListener {
                            setResult(Activity.RESULT_CANCELED)
                            finish()
                        }
                        .show()
                }
                return@thread
            }
            val detected = CardDetector.detect(bmp, 1).firstOrNull() ?: CardDetector.wholeImageQuad(bmp)
            val start = if (passed != null && passed.size == 8) {
                (0..3).map { PointF(passed[it * 2], passed[it * 2 + 1]) }
            } else detected
            autoQuad = detected
            runOnUiThread {
                bitmap = bmp
                editor.setImage(bmp, CardDetector.orderCornersF(start))
            }
        }
    }
    private fun finishCrop() {
        val bmp = bitmap ?: return
        val quad = editor.quadInImage()
        thread {
            try {
                val filter = getSharedPreferences("idscan", MODE_PRIVATE).getInt("filter", 0)
                val card = CardDetector.warp(bmp, quad, 2600, filter)
                if (card == null) {
                    runOnUiThread { setResult(Activity.RESULT_CANCELED); finish() }
                    return@thread
                }
                val out = File(outPath)
                ImageUtil.savePng(card, out)
                runOnUiThread {
                    setResult(Activity.RESULT_OK, Intent().putExtra(EXTRA_OUT, out.absolutePath))
                    finish()
                }
            } catch (t: Throwable) {
                val cause = Errors.cause(t)
                val detail = Errors.log(this, "crop-save", t, "writing " + outPath)
                runOnUiThread {
                    androidx.appcompat.app.AlertDialog.Builder(this)
                        .setTitle("القص فشل")
                        .setMessage(cause)
                        .setPositiveButton("انسخ التفاصيل") { _, _ ->
                            Errors.copy(this, "القص فشل — " + cause + "\n\n" + detail)
                            Toast.makeText(this, "اتنسخت", Toast.LENGTH_SHORT).show()
                        }
                        .setNegativeButton("تمام", null)
                        .show()
                }
            }
        }
    }
}
