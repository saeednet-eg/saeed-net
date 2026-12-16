package com.saeed.idscan

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Turns a technical failure into a sentence a person can act on, keeps a small local log
 * (no names, no card data), and puts the whole thing on the clipboard when asked.
 */
object Errors {

    private const val LOG = "errors.log"
    private const val MAX_BYTES = 200_000L

    /** The plain-Arabic cause for the failures this app actually hits. */
    fun cause(t: Throwable): String {
        val msg = (t.message ?: "").lowercase(Locale.US)
        return when {
            t is OutOfMemoryError -> "الذاكرة مش كفاية للصورة دي. جرّب صورة أصغر."
            t is SecurityException -> "التطبيق مش مسموح له يقرأ الملف ده (صلاحية مرفوضة)."
            t is java.io.FileNotFoundException || msg.contains("enoent") ->
                "الملف مش موجود — ممكن اتمسح أو اتنقل من مكانه."
            msg.contains("enospc") || msg.contains("no space") ->
                "مفيش مساحة فاضية على التخزين."
            msg.contains("eacces") || msg.contains("permission denied") ->
                "مفيش صلاحية قراءة أو كتابة في المكان ده."
            msg.contains("erofs") || msg.contains("read-only") -> "التخزين للقراءة فقط."
            t is IllegalArgumentException -> "بيانات غير صالحة: " + (t.message ?: "")
            t is java.io.IOException -> "مشكلة في التخزين: " + (t.message ?: "")
            else -> t.javaClass.simpleName + (if (t.message.isNullOrBlank()) "" else ": " + t.message)
        }
    }

    /** Type, message, first frames, and the device facts that actually matter. */
    fun detail(context: Context, t: Throwable?, extra: String = ""): String {
        val sb = StringBuilder()
        if (extra.isNotBlank()) sb.append(extra).append('\n')
        if (t != null) {
            sb.append(t.javaClass.name).append(": ").append(t.message ?: "").append('\n')
            t.stackTrace.take(8).forEach { sb.append("  at ").append(it.toString()).append('\n') }
            var c = t.cause
            var depth = 0
            while (c != null && depth < 2) {
                sb.append("caused by ").append(c.javaClass.name).append(": ").append(c.message ?: "").append('\n')
                c = c.cause
                depth++
            }
        }
        val version = try {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        } catch (e: Throwable) {
            "?"
        }
        sb.append("app ").append(version)
        sb.append(" · android ").append(android.os.Build.VERSION.SDK_INT)
        sb.append(" · ").append(android.os.Build.MANUFACTURER).append(' ').append(android.os.Build.MODEL)
        sb.append(" · free ").append(context.filesDir.usableSpace / (1024 * 1024)).append("MB")
        return sb.toString()
    }

    /** Writes one entry to the local log and returns the detail text for the copy button. */
    fun log(context: Context, tag: String, t: Throwable?, extra: String = ""): String {
        val d = detail(context, t, extra)
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        val entry = "[" + stamp + "] " + tag + "\n" + d + "\n\n"
        try {
            val f = File(context.filesDir, LOG)
            if (f.length() > MAX_BYTES) f.delete()
            f.appendText(entry)
        } catch (e: Throwable) {
            // a log that cannot be written must never break the app
        }
        return d
    }

    fun read(context: Context): String = try {
        val f = File(context.filesDir, LOG)
        if (f.exists()) f.readText() else ""
    } catch (e: Throwable) {
        ""
    }

    fun clear(context: Context) {
        try {
            File(context.filesDir, LOG).delete()
        } catch (e: Throwable) {
        }
    }

    fun copy(context: Context, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("S can", text))
    }
}
