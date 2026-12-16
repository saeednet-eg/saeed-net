package com.saeed.idscan
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.widget.ImageView
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Executors
/**
 * Small, cached pictures for the lists and slots.
 *
 * A full card is up to 2600 px wide and the sheets are 2480 px, so setting them straight
 * into a 130 dp box meant decoding megabytes on the UI thread on every refresh. This keeps
 * a memory cache plus a small copy on disk, and every decode runs off the UI thread.
 */
object ThumbCache {
    private val memory = object : LruCache<String, Bitmap>(
        Math.max(4, (Runtime.getRuntime().maxMemory() / 1024 / 8).toInt())
    ) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
    }
    private val io = Executors.newFixedThreadPool(2)
    private val main = Handler(Looper.getMainLooper())
    /**
     * Loads a thumbnail of [source] into [view]. [source] is a file path, a content://
     * URI, or "asset:<name>". A newer source file always wins over the cached copy.
     */
    fun load(context: Context, source: String, view: ImageView, w: Int = 240, h: Int = 320) {
        val request = source + "@" + w + "x" + h
        view.tag = request
        memory.get(request)?.let {
            view.setImageBitmap(it)
            return
        }
        view.setImageDrawable(null)
        val app = context.applicationContext
        io.execute {
            val stamp = stampOf(app, source)
            val key = request + "#" + stamp
            var bmp = memory.get(key)
            if (bmp == null) {
                bmp = readDisk(app, key) ?: decode(app, source, w, h)?.also { writeDisk(app, key, it) }
            }
            if (bmp == null) return@execute
            memory.put(key, bmp)
            memory.put(request, bmp)
            main.post { if (view.tag == request) view.setImageBitmap(bmp) }
        }
    }
    /** Decodes a file at most [maxLongest] pixels on its long side, off the UI thread. */
    fun decodeFile(file: File, maxLongest: Int): Bitmap? = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            null
        } else {
            var sample = 1
            while (Math.max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxLongest) sample *= 2
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            BitmapFactory.decodeFile(file.absolutePath, opts)
        }
    } catch (t: Throwable) {
        null
    }

    /** Forgets a source, so a rewritten card file shows its new picture. */
    fun invalidate(source: String) {
        val snapshot = memory.snapshot()
        for (key in snapshot.keys) {
            if (key.startsWith(source + "@")) memory.remove(key)
        }
    }
    private fun stampOf(context: Context, source: String): Long = try {
        when {
            source.startsWith("asset:") -> 1L
            source.startsWith("content://") -> 1L
            else -> File(source).lastModified()
        }
    } catch (t: Throwable) {
        0L
    }
    private fun decode(context: Context, source: String, w: Int, h: Int): Bitmap? = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open(context, source)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            null
        } else {
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= w && bounds.outHeight / (sample * 2) >= h) sample *= 2
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val raw = open(context, source)?.use { BitmapFactory.decodeStream(it, null, opts) } ?: return null
            val scale = Math.min(w.toFloat() / raw.width, h.toFloat() / raw.height)
            if (scale >= 1f) {
                raw
            } else {
                val out = Bitmap.createScaledBitmap(
                    raw,
                    Math.max(1, (raw.width * scale).toInt()),
                    Math.max(1, (raw.height * scale).toInt()),
                    true
                )
                if (out !== raw) raw.recycle()
                out
            }
        }
    } catch (t: Throwable) {
        null
    }
    private fun open(context: Context, source: String) = when {
        source.startsWith("asset:") -> context.assets.open(source.removePrefix("asset:"))
        source.startsWith("content://") -> context.contentResolver.openInputStream(Uri.parse(source))
        else -> File(source).inputStream()
    }
    private fun dir(context: Context): File =
        File(context.cacheDir, "thumbs").apply { if (!exists()) mkdirs() }
    private fun diskFile(context: Context, key: String): File =
        File(dir(context), Integer.toHexString(key.hashCode()) + "-" + key.length + ".jpg")
    private fun readDisk(context: Context, key: String): Bitmap? = try {
        val f = diskFile(context, key)
        if (f.exists() && f.length() > 0) BitmapFactory.decodeFile(f.absolutePath) else null
    } catch (t: Throwable) {
        null
    }
    private fun writeDisk(context: Context, key: String, bmp: Bitmap) {
        try {
            val f = diskFile(context, key)
            FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.JPEG, 88, it) }
            prune(context)
        } catch (t: Throwable) {
            // a missing cache copy only costs a decode next time
        }
    }
    private fun prune(context: Context) {
        try {
            val files = dir(context).listFiles() ?: return
            if (files.size <= 120) return
            files.sortedBy { it.lastModified() }.take(files.size - 120).forEach { it.delete() }
        } catch (t: Throwable) {
        }
    }
}
