package com.saeed.idscan
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.drawable.GradientDrawable
import android.media.ExifInterface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Executors
/**
 * In-app camera: shows the card outline live while pointing at the card, then hands the
 * captured photo back so the normal detect -> crop -> page flow can run on it.
 *
 * The photo is only handed back after the saved file has been read back, decoded, turned
 * upright and checked for brightness, so a black frame is retried and then reported to the
 * user instead of being passed on as a black card.
 */
class ScanCameraActivity : AppCompatActivity() {
    companion object {
        const val EXTRA_OUT = "out"
        const val EXTRA_STATS = "stats"
        const val EXTRA_BATCH = "batch"
        const val EXTRA_LIST = "list"
        /** Mean brightness under which a photo counts as black. */
        private const val DARK_LUMA = 12f
        fun intent(context: Context, out: String, batch: Boolean = false): Intent =
            Intent(context, ScanCameraActivity::class.java)
                .putExtra(EXTRA_OUT, out)
                .putExtra(EXTRA_BATCH, batch)
    }
    private lateinit var previewView: PreviewView
    private lateinit var overlay: QuadOverlayView
    private lateinit var hint: TextView
    private lateinit var banner: TextView
    private lateinit var shutterBtn: Button
    private var imageCapture: ImageCapture? = null
    private var camera: Camera? = null
    private var lensFacing = CameraSelector.LENS_FACING_BACK
    private var busy = false
    private var streamReady = false
    private var retried = false
    private var batch = false
    private val shots = ArrayList<String>()
    private lateinit var doneBtn: Button
    private lateinit var undoBtn: Button
    private var lastAnalysisAt = 0L
    private var lastSignature: IntArray? = null
    private var stableSince = 0L
    private var lastFailWasSoft = false
    private lateinit var outPath: String
    private val worker = Executors.newSingleThreadExecutor()
    private val analysisExecutor = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val galleryLauncher =
        registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri == null) return@registerForActivityResult
            if (batch) {
                shots.add(uri.toString())
                updateBatchUi()
                hint.text = shots.size.toString() + " صورة اتلقطت — كمّل أو دوس «خلص»"
            } else {
                finishWith(uri.toString(), "")
            }
        }
    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) startCamera() else {
                Toast.makeText(this, "التطبيق محتاج إذن الكاميرا", Toast.LENGTH_LONG).show()
                finish()
            }
        }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        outPath = intent.getStringExtra(EXTRA_OUT) ?: File(cacheDir, "scan.jpg").absolutePath
        batch = intent.getBooleanExtra(EXTRA_BATCH, false)
        val root = FrameLayout(this).apply { setBackgroundColor(Color.parseColor("#101917")) }
        previewView = PreviewView(this).apply {
            scaleType = PreviewView.ScaleType.FIT_CENTER
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        root.addView(previewView)
        overlay = QuadOverlayView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        root.addView(overlay)
        hint = TextView(this).apply {
            text = "بجهّز الكاميرا…"
            setTextColor(Color.parseColor("#F4F6F4"))
            textSize = 14f
            gravity = Gravity.CENTER
            setPadding(24, 44, 24, 24)
            setShadowLayer(6f, 0f, 2f, Color.BLACK)
        }
        root.addView(hint, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP
        ))
        banner = TextView(this).apply {
            visibility = View.GONE
            setTextColor(Color.parseColor("#FFD9D2"))
            textSize = 15f
            gravity = Gravity.CENTER
            setPadding(28, 22, 28, 22)
            background = GradientDrawable().apply {
                cornerRadius = 18f * resources.displayMetrics.density
                setColor(Color.parseColor("#CC3A1F1B"))
                setStroke((1.5f * resources.displayMetrics.density).toInt(), Color.parseColor("#8A5A4E"))
            }
        }
        root.addView(banner, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER
        ).apply { leftMargin = 40; rightMargin = 40 })
        val bottomBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16, 10, 16, 32)
            setBackgroundColor(Color.parseColor("#B3101917"))
        }
        undoBtn = quietButton("تراجع") { undoLast() }
        doneBtn = primaryButton("خلص (0)") { finishBatch() }
        if (batch) {
            val batchBar = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
            }
            undoBtn.visibility = View.GONE
            batchBar.addView(undoBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(6) })
            batchBar.addView(doneBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.4f))
            bottomBox.addView(batchBar)
        }
        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(6, 6, 6, 6)
        }
        bottom.addView(quietButton("استيراد") { pickFromGallery() },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        shutterBtn = primaryButton("تصوير") { shutter() }
        shutterBtn.isEnabled = false
        bottom.addView(shutterBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.3f))
        bottom.addView(quietButton("تبديل") { switchCamera() },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        bottomBox.addView(bottom)
        root.addView(bottomBox, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM
        ))
        setContentView(root)
        // Never shoot before the preview really has frames: a capture taken too early is
        // one of the ways a phone hands back a black photo.
        previewView.previewStreamState.observe(this) { state ->
            streamReady = state == PreviewView.StreamState.STREAMING
            if (streamReady) {
                if (!busy) shutterBtn.isEnabled = true
                if (hint.text.toString() == "بجهّز الكاميرا…") {
                    hint.text = "وجّه الكاميرا على البطاقة — الإطار بيظهر لوحده"
                }
            }
        }
        if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.CAMERA) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            startCamera()
        } else {
            permissionLauncher.launch(android.Manifest.permission.CAMERA)
        }
    }
    private fun primaryButton(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        textSize = 16f
        setTextColor(Color.parseColor("#F4F6F4"))
        background = GradientDrawable().apply {
            cornerRadius = 16f * resources.displayMetrics.density
            setColor(Color.parseColor("#1F8A70"))
        }
        setOnClickListener { onClick() }
    }
    private fun quietButton(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        textSize = 15f
        setTextColor(Color.parseColor("#CFE3DB"))
        background = GradientDrawable().apply {
            cornerRadius = 16f * resources.displayMetrics.density
            setColor(Color.parseColor("#1C2A26"))
            setStroke((1.5f * resources.displayMetrics.density).toInt(), Color.parseColor("#33433D"))
        }
        setOnClickListener { onClick() }
    }
    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            try {
                bind(future.get())
            } catch (t: Throwable) {
                Toast.makeText(this, "مش قادر أفتح الكاميرا", Toast.LENGTH_LONG).show()
                finish()
            }
        }, ContextCompat.getMainExecutor(this))
    }
    private fun bind(provider: ProcessCameraProvider) {
        val preview = Preview.Builder().build().also {
            it.setSurfaceProvider(previewView.surfaceProvider)
        }
        val capture = ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
            .setTargetRotation(previewView.display?.rotation ?: android.view.Surface.ROTATION_0)
            .build()
        imageCapture = capture
        val analysis = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setTargetResolution(android.util.Size(640, 480))
            .build()
        analysis.setAnalyzer(analysisExecutor) { proxy -> analyse(proxy) }
        val selector = CameraSelector.Builder().requireLensFacing(lensFacing).build()
        try {
            provider.unbindAll()
            camera = provider.bindToLifecycle(this, selector, preview, capture, analysis)
        } catch (t: Throwable) {
            // Some phones refuse preview + capture + analysis together. The live outline is
            // a nicety; the camera itself has to keep working.
            try {
                provider.unbindAll()
                camera = provider.bindToLifecycle(this, selector, preview, capture)
                Toast.makeText(this, "الكاميرا شغالة من غير الإطار التلقائي", Toast.LENGTH_SHORT).show()
            } catch (t2: Throwable) {
                Toast.makeText(this, "مش قادر أشغّل الكاميرا", Toast.LENGTH_LONG).show()
                finish()
            }
        }
    }
    /** Light detection on a tiny frame, a few times a second, just for the outline. */
    private fun analyse(proxy: ImageProxy) {
        val now = System.currentTimeMillis()
        if (busy || now - lastAnalysisAt < 250L) {
            proxy.close()
            return
        }
        lastAnalysisAt = now
        try {
            val bmp = proxy.toBitmap()
            val rotated = rotateFor(proxy.imageInfo.rotationDegrees, bmp)
            val quads = CardDetector.detect(rotated, 1, relaxed = true)
            val q = quads.firstOrNull()
            main.post {
                if (q != null) overlay.show(q, rotated.width, rotated.height) else overlay.clear()
            }
            considerAutoCapture(rotated, q != null)
        } catch (t: Throwable) {
            // the live outline is a nicety; never let it stop the preview
        } finally {
            proxy.close()
        }
    }
    /**
     * Takes the photo by itself once the card sits still in the frame. The shutter button
     * keeps working the whole time, and the setting turns this off.
     */
    private fun considerAutoCapture(frame: Bitmap, cardFound: Boolean) {
        val enabled = try {
            getSharedPreferences("idscan", MODE_PRIVATE).getBoolean("autoCapture", true)
        } catch (t: Throwable) {
            true
        }
        if (!enabled) return
        val signature = signatureOf(frame)
        val previous = lastSignature
        lastSignature = signature
        if (!cardFound || previous == null || busy || !streamReady) {
            stableSince = 0L
            return
        }
        var diff = 0
        for (i in signature.indices) diff += Math.abs(signature[i] - previous[i])
        val average = diff.toDouble() / signature.size
        if (average > 7.0) {
            stableSince = 0L
            return
        }
        val now = System.currentTimeMillis()
        if (stableSince == 0L) {
            stableSince = now
            return
        }
        if (now - stableSince > 700L) {
            stableSince = 0L
            main.post { if (!busy && streamReady) shutter() }
        }
    }
    /** A coarse 12x12 brightness grid, enough to tell "still" from "moving". */
    private fun signatureOf(frame: Bitmap): IntArray {
        val grid = 12
        val out = IntArray(grid * grid)
        for (gy in 0 until grid) {
            for (gx in 0 until grid) {
                val x = (frame.width * (gx + 0.5) / grid).toInt().coerceIn(0, frame.width - 1)
                val y = (frame.height * (gy + 0.5) / grid).toInt().coerceIn(0, frame.height - 1)
                val p = frame.getPixel(x, y)
                out[gy * grid + gx] =
                    (((p shr 16) and 0xFF) * 299 + ((p shr 8) and 0xFF) * 587 + (p and 0xFF) * 114) / 1000
            }
        }
        return out
    }
    private fun rotateFor(degrees: Int, src: Bitmap): Bitmap {
        if (degrees == 0) return src
        val m = Matrix().apply { postRotate(degrees.toFloat()) }
        return Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
    }
    private fun shutter() {
        val capture = imageCapture ?: return
        if (busy) return
        if (!streamReady) {
            Toast.makeText(this, "استنى لحظة، الكاميرا لسه بتجهّز", Toast.LENGTH_SHORT).show()
            return
        }
        busy = true
        banner.visibility = View.GONE
        shutterBtn.isEnabled = false
        hint.text = "جاري التصوير…"
        capture.targetRotation = previewView.display?.rotation ?: android.view.Surface.ROTATION_0
        capture.flashMode = if (retried && camera?.cameraInfo?.hasFlashUnit() == true) {
            ImageCapture.FLASH_MODE_AUTO
        } else {
            ImageCapture.FLASH_MODE_OFF
        }
        // In a batch every shot needs its own file, otherwise each one overwrites the last.
        val file = if (batch) {
            val base = File(outPath).parentFile ?: cacheDir
            base.mkdirs()
            File(base, "batch_" + System.currentTimeMillis() + ".jpg")
        } else {
            File(outPath)
        }
        file.parentFile?.mkdirs()
        if (file.exists()) file.delete()
        val options = ImageCapture.OutputFileOptions.Builder(file).build()
        capture.takePicture(options, ContextCompat.getMainExecutor(this),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                    // The file is written and closed by now; decoding happens off the UI thread.
                    worker.execute { inspect(file) }
                }
                override fun onError(exception: ImageCaptureException) {
                    busy = false
                    shutterBtn.isEnabled = streamReady
                    hint.text = "وجّه الكاميرا على البطاقة — الإطار بيظهر لوحده"
                    val why = exception.imageCaptureError.toString() + " / " + (exception.message ?: "")
                    Errors.log(this@ScanCameraActivity, "capture", exception, why)
                    showBanner("التصوير فشل (" + exception.imageCaptureError + ") — اضغط طويل على الرسالة عشان تنسخ التفاصيل")
                }
            })
    }
    /** Reads the saved photo back, turns it upright and refuses a black frame. */
    private fun inspect(file: File) {
        val outcome = try {
            prepare(file)
        } catch (t: Throwable) {
            null
        }
        main.post {
            if (outcome != null) {
                busy = false
                if (batch) {
                    shots.add(outcome.first)
                    retried = false
                    updateBatchUi()
                    shutterBtn.isEnabled = streamReady
                    hint.text = shots.size.toString() + " صورة اتلقطت — كمّل أو دوس «خلص»"
                    return@post
                }
                finishWith(outcome.first, outcome.second)
                return@post
            }
            busy = false
            shutterBtn.isEnabled = streamReady
            hint.text = "وجّه الكاميرا على البطاقة — الإطار بيظهر لوحده"
            if (!retried) {
                // One automatic second try, this time letting the phone use its flash.
                retried = true
                showBanner("الصورة طلعت سودة — بحاول تاني…")
                main.postDelayed({ if (!isFinishing && !isDestroyed) shutter() }, 450L)
            } else {
                showBanner(
                    if (lastFailWasSoft) "الصورة مش واضحة (مهزوزة) — ثبّت الإيد وجرّب تاني"
                    else "الصورة طلعت سودة، جرّب تاني — قرّب البطاقة وخلي النور عليها"
                )
            }
        }
    }
    /**
     * Verifies and normalises the capture. Returns (path, stats) or null when the file is
     * missing, unreadable, or too dark to be a real photo.
     */
    private fun prepare(file: File): Pair<String, String>? {
        if (!file.exists() || file.length() < 1024L) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        val longest = Math.max(bounds.outWidth, bounds.outHeight)
        while (longest / sample > 4000) sample *= 2
        val decoded = BitmapFactory.decodeFile(
            file.absolutePath,
            BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
        ) ?: return null
        val degrees = exifDegrees(file)
        val upright = if (degrees == 0) decoded else rotateFor(degrees, decoded)
        val luma = ImageUtil.meanLuma(upright)
        val sharpness = CardDetector.blurScore(upright)
        lastFailWasSoft = sharpness in 0.1..25.0
        var path = file
        if (degrees != 0) {
            val fixed = File(file.parentFile, file.nameWithoutExtension + "-up.jpg")
            FileOutputStream(fixed).use { upright.compress(Bitmap.CompressFormat.JPEG, 97, it) }
            path = fixed
        }
        val stats = upright.width.toString() + "x" + upright.height +
                " · إضاءة " + String.format("%.0f", luma) +
                " · حدّة " + String.format("%.0f", sharpness) +
                " · " + (file.length() / 1024) + "KB"
        if (upright !== decoded) upright.recycle()
        decoded.recycle()
        if (luma < DARK_LUMA) return null
        // A soft photo gets one more try, then it is accepted with a note: the user may
        // know better than the blur score.
        if (lastFailWasSoft && !retried) return null
        return Pair(path.absolutePath, stats)
    }
    private fun exifDegrees(file: File): Int = try {
        val exif = ExifInterface(file.absolutePath)
        when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90
            ExifInterface.ORIENTATION_ROTATE_180 -> 180
            ExifInterface.ORIENTATION_ROTATE_270 -> 270
            else -> 0
        }
    } catch (t: Throwable) {
        0
    }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun updateBatchUi() {
        if (!batch) return
        doneBtn.text = "خلص (" + shots.size + ")"
        undoBtn.visibility = if (shots.isEmpty()) View.GONE else View.VISIBLE
    }
    /** Drops the last shot, so a bad frame does not have to poison the whole batch. */
    private fun undoLast() {
        if (busy || shots.isEmpty()) return
        val last = shots.removeAt(shots.size - 1)
        try {
            if (!last.startsWith("content://")) File(last).delete()
        } catch (t: Throwable) {
        }
        updateBatchUi()
        hint.text = if (shots.isEmpty()) {
            "وجّه الكاميرا على البطاقة — الإطار بيظهر لوحده"
        } else {
            shots.size.toString() + " صورة اتلقطت — كمّل أو دوس «خلص»"
        }
    }
    private fun finishBatch() {
        if (shots.isEmpty()) {
            Toast.makeText(this, "لسه مفيش صور", Toast.LENGTH_SHORT).show()
            return
        }
        setResult(Activity.RESULT_OK, Intent().putStringArrayListExtra(EXTRA_LIST, shots))
        finish()
    }
    private fun showBanner(text: String) {
        banner.text = text
        banner.visibility = View.VISIBLE
        banner.setOnLongClickListener {
            Errors.copy(this, text)
            Toast.makeText(this, "اتنسخ", Toast.LENGTH_SHORT).show()
            true
        }
    }
    private fun pickFromGallery() {
        galleryLauncher.launch(
            androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }
    private fun switchCamera() {
        lensFacing = if (lensFacing == CameraSelector.LENS_FACING_BACK) {
            CameraSelector.LENS_FACING_FRONT
        } else {
            CameraSelector.LENS_FACING_BACK
        }
        streamReady = false
        shutterBtn.isEnabled = false
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            try {
                bind(future.get())
            } catch (t: Throwable) {
                Toast.makeText(this, "مش قادر أبدّل الكاميرا", Toast.LENGTH_SHORT).show()
            }
        }, ContextCompat.getMainExecutor(this))
    }
    private fun finishWith(source: String, stats: String) {
        val data = Intent().putExtra(EXTRA_OUT, source).putExtra(EXTRA_STATS, stats)
        setResult(Activity.RESULT_OK, data)
        finish()
    }
    override fun onDestroy() {
        super.onDestroy()
        worker.shutdown()
        analysisExecutor.shutdown()
    }
}
