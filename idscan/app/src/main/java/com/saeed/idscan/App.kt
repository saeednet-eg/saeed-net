package com.saeed.idscan

import android.app.Application
import android.content.Intent
import java.io.File

/**
 * Catches anything that would normally close the app, saves it and shows it on screen
 * instead of disappearing.
 */
class App : Application() {

    override fun onCreate() {
        super.onCreate()
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            val text = describe(throwable)
            try {
                File(filesDir, "last-crash.txt").writeText(text)
            } catch (t: Throwable) {
                // nothing else we can do here
            }
            try {
                val intent = Intent(this, CrashActivity::class.java)
                    .putExtra(CrashActivity.EXTRA_TEXT, text)
                    .putExtra("cause", Errors.cause(throwable))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                startActivity(intent)
            } catch (t: Throwable) {
                previous?.uncaughtException(thread, throwable)
            }
        }
    }

    private fun describe(throwable: Throwable): String {
        val sb = StringBuilder()
        sb.append(throwable.javaClass.name)
        sb.append(": ")
        sb.append(throwable.message ?: "(بدون رسالة)")
        sb.append("\n\n")
        throwable.stackTrace.take(12).forEach { sb.append(it.toString()).append("\n") }
        var cause = throwable.cause
        var depth = 0
        while (cause != null && depth < 2) {
            sb.append("\nCaused by: ").append(cause.javaClass.name).append(": ").append(cause.message).append("\n")
            cause.stackTrace.take(5).forEach { sb.append("    ").append(it.toString()).append("\n") }
            cause = cause.cause
            depth++
        }
        return sb.toString()
    }
}
