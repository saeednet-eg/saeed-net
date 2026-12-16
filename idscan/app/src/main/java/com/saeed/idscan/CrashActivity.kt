package com.saeed.idscan

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

/** Shown instead of the app closing: the error text, with a copy button. */
class CrashActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_TEXT = "text"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val crashText = intent.getStringExtra(EXTRA_TEXT)
            ?: runCatching { java.io.File(filesDir, "last-crash.txt").readText() }.getOrNull()
            ?: "مفيش تفاصيل"

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0B1412"))
            setPadding(dp(20), dp(24), dp(20), dp(24))
        }
        root.addView(TextView(this).apply {
            text = "التطبيق حصل فيه خطأ"
            setTextColor(Color.parseColor("#FF8A80"))
            textSize = 22f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        })
        root.addView(TextView(this).apply {
            text = "السبب المحتمل: " + intent.getStringExtra("cause").orEmpty().ifBlank { "مش معروف" }
            setTextColor(Color.parseColor("#FFD9D2"))
            textSize = 14f
            setPadding(0, dp(8), 0, dp(4))
        })
        root.addView(TextView(this).apply {
            text = "الكود ده هو السبب — ابعتهولي وأنا أصلحه:"
            setTextColor(Color.parseColor("#8FA7A0"))
            textSize = 13f
            setPadding(0, dp(6), 0, dp(12))
        })

        val body = TextView(this).apply {
            this.text = crashText
            setTextColor(Color.parseColor("#E9F7F0"))
            textSize = 12f
            setTextIsSelectable(true)
            typeface = android.graphics.Typeface.MONOSPACE
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(Color.parseColor("#14231E"))
            }
        }
        root.addView(body, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(14), 0, 0)
        }
        row.addView(Button(this).apply {
            text = "انسخ"
            isAllCaps = false
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#2EBD85"))
            setOnClickListener {
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("crash", body.text))
                Toast.makeText(this@CrashActivity, "اتنسخ", Toast.LENGTH_SHORT).show()
            }
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(6) })
        row.addView(Button(this).apply {
            text = "اقفل التطبيق"
            isAllCaps = false
            setTextColor(Color.parseColor("#E9F7F0"))
            setBackgroundColor(Color.parseColor("#14231E"))
            setOnClickListener { finishAffinity() }
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dp(6) })
        root.addView(row)

        setContentView(root)
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
