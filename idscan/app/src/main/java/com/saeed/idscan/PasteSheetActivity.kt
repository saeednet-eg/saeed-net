package com.saeed.idscan

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Paste a block of text (name / mobile / national id in any order) and turn it into rows
 * that can be exported as an Excel sheet.
 */
class PasteSheetActivity : AppCompatActivity() {

    private val cBg = Color.parseColor("#F6F8F7")
    private val cSurf = Color.WHITE
    private val cPri = Color.parseColor("#12A66A")
    private val cTxt = Color.parseColor("#12211C")
    private val cMut = Color.parseColor("#6B7B75")
    private val cBord = Color.parseColor("#E3EAE7")

    private lateinit var input: EditText
    private lateinit var preview: LinearLayout
    private lateinit var status: TextView
    private var rows: MutableList<CardRecord> = ArrayList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(cBg)
            setPadding(dp(20), dp(20), dp(20), dp(24))
        }
        root.addView(TextView(this).apply {
            text = "لزق نص وتحويله شيت"
            setTextColor(cTxt)
            textSize = 24f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        })
        root.addView(TextView(this).apply {
            text = "الصق أي عدد من السطور — التطبيق يعرف الموبايل (11 رقم يبدأ بـ01) والرقم القومي (14 رقم) والاسم لوحده."
            setTextColor(cMut)
            textSize = 13f
            setPadding(0, dp(6), 0, dp(12))
        })

        input = EditText(this).apply {
            hint = """
01000000000
اسم تجريبي للعرض
30001010000000
""".trim()
            setTextColor(cTxt)
            setHintTextColor(cMut)
            textSize = 15f
            minLines = 6
            gravity = Gravity.TOP or Gravity.RIGHT
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            background = round(cSurf, 20, cBord, 1)
            setPadding(dp(14), dp(14), dp(14), dp(14))
        }
        root.addView(input, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(200)))

        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(12), 0, 0)
        }
        actions.addView(primary("حوّل") { parse() }, LinearLayout.LayoutParams(0, dp(50), 1f).apply { rightMargin = dp(6) })
        actions.addView(quiet("تصدير Excel") { export() }, LinearLayout.LayoutParams(0, dp(50), 1f).apply { leftMargin = dp(6) })
        root.addView(actions)

        status = TextView(this).apply {
            setTextColor(cMut)
            textSize = 13f
            setPadding(0, dp(10), 0, dp(6))
        }
        root.addView(status)

        preview = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(preview)

        val scroll = ScrollView(this).apply { addView(root) }
        setContentView(scroll)
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun round(color: Int, radiusDp: Int, stroke: Int? = null, strokeDp: Int = 0) =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(radiusDp).toFloat()
            setColor(color)
            if (stroke != null) setStroke(dp(strokeDp), stroke)
        }

    private fun primary(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        setTextColor(Color.WHITE)
        background = round(cPri, 24)
        setOnClickListener { onClick() }
    }

    private fun quiet(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        setTextColor(cTxt)
        background = round(cSurf, 24, cBord, 1)
        setOnClickListener { onClick() }
    }

    private fun parse() {
        rows = Parser.parse(input.text.toString())
        preview.removeAllViews()
        if (rows.isEmpty()) {
            status.text = "مفيش سطور مفهومة — جرب تلزق تاني"
            return
        }
        status.text = rows.size.toString() + " صف"
        rows.forEachIndexed { i, r ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = round(cSurf, 18, cBord, 1)
                setPadding(dp(14), dp(10), dp(14), dp(10))
            }
            card.addView(TextView(this).apply {
                text = (i + 1).toString() + ". " + (if (r.name.isEmpty()) "(من غير اسم)" else r.name)
                setTextColor(cTxt)
                textSize = 15f
            })
            card.addView(TextView(this).apply {
                text = "موبايل: " + (if (r.mobile.isEmpty()) "—" else r.mobile) +
                    "   ·   قومي: " + (if (r.nationalId.isEmpty()) "—" else r.nationalId)
                setTextColor(cMut)
                textSize = 13f
                setPadding(0, dp(4), 0, 0)
            })
            preview.addView(card, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) })
        }
    }

    private fun export() {
        if (rows.isEmpty()) parse()
        if (rows.isEmpty()) {
            Toast.makeText(this, "مفيش صفوف للتصدير", Toast.LENGTH_SHORT).show()
            return
        }
        status.text = "بيتصدّر…"
        Thread {
            try {
                doExport()
            } catch (t: Throwable) {
                runOnUiThread { status.text = "التصدير فشل: " + t.javaClass.simpleName }
            }
        }.start()
    }
    private fun doExport() {
        if (rows.isEmpty()) parse()
        if (rows.isEmpty()) {
            Toast.makeText(this, "مفيش صفوف للتصدير", Toast.LENGTH_SHORT).show()
            return
        }
        val all = CardStore.load(this)
        all.addAll(rows)
        CardStore.save(this, all)
        val file = File(filesDir, "cards-" + stamp() + ".xlsx")
        val table = ArrayList<List<String>>()
        table.add(listOf("الاسم", "الموبايل", "الرقم القومي", "الملف", "التاريخ"))
        all.forEach { r -> table.add(listOf(r.name, r.mobile, r.nationalId, r.file, r.date)) }
        XlsxWriter.write(file, "بطاقات", table)
        runOnUiThread {
            share(file)
            status.text = "اتصدّر " + all.size + " صف"
        }
    }

    private fun share(file: File) {
        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
        val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            putExtra(android.content.Intent.EXTRA_STREAM, uri)
            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(android.content.Intent.createChooser(intent, "ابعت الشيت"))
    }

    private fun stamp(): String = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())

    /** Turns a pasted block into rows, whatever order the three values arrive in. */
    object Parser {

        fun parse(text: String): MutableList<CardRecord> {
            val out = ArrayList<CardRecord>()
            var name = ""
            var mobile = ""
            var nid = ""

            fun flush() {
                if (name.isEmpty() && mobile.isEmpty() && nid.isEmpty()) return
                out.add(CardRecord(name = name, mobile = mobile, nationalId = nid))
                name = ""
                mobile = ""
                nid = ""
            }

            text.split('\n', '\r', '\t').forEach { raw ->
                val line = raw.trim()
                if (line.isEmpty()) return@forEach
                val digits = toAsciiDigits(line).replace(Regex("[^0-9]"), "")
                when {
                    digits.length == 11 && digits.startsWith("01") -> {
                        if (mobile.isNotEmpty()) flush()
                        mobile = digits
                    }
                    digits.length == 14 -> {
                        if (nid.isNotEmpty()) flush()
                        nid = digits
                    }
                    digits.length >= 6 && digits.length == line.replace(Regex("[^0-9٠-٩۰-۹]"), "").length -> {
                        // a bare number we cannot classify: keep it out of the name
                        if (nid.isEmpty()) nid = digits else if (mobile.isEmpty()) mobile = digits
                    }
                    else -> {
                        if (name.isNotEmpty()) flush()
                        name = line
                    }
                }
            }
            flush()
            return out
        }

        private fun toAsciiDigits(s: String): String {
            val sb = StringBuilder()
            for (ch in s) {
                sb.append(
                    when (ch) {
                        in '\u0660'..'\u0669' -> ('0' + (ch - '\u0660'))
                        in '\u06F0'..'\u06F9' -> ('0' + (ch - '\u06F0'))
                        else -> ch
                    }
                )
            }
            return sb.toString()
        }
    }
}
