package com.saeed.idscan
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import java.io.File
import java.io.FileOutputStream
object ImageUtil {
    /**
     * Loads a photo from a file path or a content URI, always as ARGB_8888 and always
     * upright: phones and other apps save the rotation in EXIF instead of turning the
     * pixels, and a sideways card is much harder to find.
     */
    fun load(context: Context, source: String, maxDim: Int = 2400): Bitmap? = try {
        val raw = if (source.startsWith("content://")) {
            val uri = Uri.parse(source)
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            val sample = sampleFor(opts.outWidth, opts.outHeight, maxDim)
            val opts2 = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts2) }
        } else {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(source, opts)
            val sample = sampleFor(opts.outWidth, opts.outHeight, maxDim)
            val opts2 = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            BitmapFactory.decodeFile(source, opts2)
        }
        raw?.let { upright(context, source, it) }
    } catch (t: Throwable) {
        null
    }
    private fun upright(context: Context, source: String, bmp: Bitmap): Bitmap {
        val orientation = try {
            if (source.startsWith("content://")) {
                context.contentResolver.openInputStream(Uri.parse(source))?.use {
                    ExifInterface(it).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL
                    )
                } ?: ExifInterface.ORIENTATION_NORMAL
            } else {
                ExifInterface(source).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL
                )
            }
        } catch (t: Throwable) {
            ExifInterface.ORIENTATION_NORMAL
        }
        val degrees = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        if (degrees == 0f) return bmp
        return try {
            val m = Matrix().apply { postRotate(degrees) }
            val out = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
            if (out !== bmp) bmp.recycle()
            out
        } catch (t: Throwable) {
            bmp
        }
    }
    /** Average brightness 0..255, sampled so it stays cheap on a big photo. */
    fun meanLuma(bitmap: Bitmap): Float {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0 || bitmap.isRecycled) return 0f
        val stepX = Math.max(1, w / 96)
        val stepY = Math.max(1, h / 96)
        var sum = 0.0
        var n = 0
        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                val p = bitmap.getPixel(x, y)
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF
                sum += (r * 299 + g * 587 + b * 114) / 1000.0
                n++
                x += stepX
            }
            y += stepY
        }
        return if (n == 0) 0f else (sum / n).toFloat()
    }
    private fun sampleFor(w: Int, h: Int, maxDim: Int): Int {
        var s = 1
        val long = maxOf(w, h)
        if (long <= 0) return 1
        while (long / s > maxDim) s *= 2
        return s
    }
    /** Cards carry transparent rounded corners, so they are written as PNG. */
    fun savePng(bitmap: Bitmap, file: File) {
        file.parentFile?.mkdirs()
        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    fun save(bitmap: Bitmap, file: File, quality: Int = 95) {
        file.parentFile?.mkdirs()
        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.JPEG, quality, it) }
    }
}
