package com.saeed.idscan
import android.content.Context
import android.graphics.Bitmap
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.googlecode.tesseract.android.TessBaseAPI
import java.io.File
import java.util.concurrent.TimeUnit
/** What one card's text gave us, with how sure the reader was. */
data class CardOcr(
    val name: String = "",
    val mobile: String = "",
    val nationalId: String = "",
    val nameConfidence: Int = 0,
    val numberConfidence: Int = 0,
    val rawArabic: String = "",
    val rawLatin: String = ""
) {
    val hasAnything: Boolean
        get() = name.isNotEmpty() || mobile.isNotEmpty() || nationalId.isNotEmpty()
    /** Fields the user should look at by hand before saving. */
    fun doubts(): List<String> {
        val out = ArrayList<String>()
        if (name.isNotEmpty() && nameConfidence < 70) out.add("الاسم")
        if (nationalId.isNotEmpty() && numberConfidence < 70) out.add("الرقم القومي")
        if (mobile.isNotEmpty() && numberConfidence < 70) out.add("الموبايل")
        if (name.isEmpty() && nationalId.isEmpty()) out.add("مفيش قراءة واضحة")
        return out
    }
}
/**
 * Reads a card on the phone. Arabic (the name) comes from Tesseract, because ML Kit has no
 * Arabic model at all; the numbers come from ML Kit's Latin model, which reads digits far
 * better than Tesseract does. Nothing leaves the device.
 */
object Ocr {
    private const val TESS_DIR = "tessdata"
    private val FILES = arrayOf("ara.traineddata")
    @Volatile private var tess: TessBaseAPI? = null
    @Volatile private var failed = false
    /** Arabic-Indic digits show up on printed cards, so normalise them first. */
    private fun normalise(text: String): String {
        val sb = StringBuilder(text.length)
        for (ch in text) {
            val code = ch.code
            when {
                code in 0x0660..0x0669 -> sb.append(('0' + (code - 0x0660)))
                code in 0x06F0..0x06F9 -> sb.append(('0' + (code - 0x06F0)))
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }
    private fun hasArabic(text: String): Boolean = text.any { it.code in 0x0600..0x06FF }
    @Synchronized
    private fun engine(context: Context): TessBaseAPI? {
        tess?.let { return it }
        if (failed) return null
        return try {
            val dir = File(context.filesDir, TESS_DIR)
            if (!dir.exists()) dir.mkdirs()
            for (name in FILES) {
                val target = File(dir, name)
                if (!target.exists() || target.length() < 1024) {
                    context.assets.open("$TESS_DIR/$name").use { input ->
                        target.outputStream().use { output -> input.copyTo(output) }
                    }
                }
            }
            val api = TessBaseAPI()
            api.init(dir.absolutePath, "ara")
            api.setPageSegMode(TessBaseAPI.PageSegMode.PSM_AUTO)
            tess = api
            api
        } catch (t: Throwable) {
            failed = true
            null
        }
    }
    /** Runs both readers and pulls the fields out of whatever came back. */
    fun recognise(context: Context, card: Bitmap): CardOcr {
        var arabic = ""
        var arabicConfidence = 0
        try {
            val api = engine(context)
            if (api != null) {
                api.setImage(card)
                arabic = api.getUTF8Text() ?: ""
                val words = api.wordConfidences()
                if (words != null && words.isNotEmpty()) {
                    var sum = 0
                    var n = 0
                    for (c in words) if (c >= 0) {
                        sum += c
                        n++
                    }
                    arabicConfidence = if (n == 0) 0 else sum / n
                }
            }
        } catch (t: Throwable) {
            // fall through to the Latin reader
        }
        var latin = ""
        var digitConfidence = 0
        try {
            val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            val image = InputImage.fromBitmap(card, 0)
            val result = Tasks.await(recognizer.process(image), 25, TimeUnit.SECONDS)
            val sb = StringBuilder()
            var best = -1
            for (block in result.textBlocks) {
                for (line in block.lines) {
                    sb.append(line.text).append('\n')
                    for (element in line.elements) {
                        val value = normalise(element.text)
                        if (Regex("^\\d{11,14}$").matches(value.replace(" ", ""))) {
                            val c = (element.confidence * 100).toInt()
                            if (c > best) best = c
                        }
                    }
                }
            }
            latin = sb.toString()
            if (best >= 0) digitConfidence = best
        } catch (t: Throwable) {
            // the Arabic text may still be usable
        }
        val everything = normalise(arabic + "\n" + latin)
        val national = Regex("(?<!\\d)(\\d{14})(?!\\d)").find(everything)?.groupValues?.get(1) ?: ""
        val mobile = Regex("(?<!\\d)(01\\d{9})(?!\\d)").find(everything)?.groupValues?.get(1) ?: ""
        if (mobile.isEmpty() && national.length == 11 && national.startsWith("01")) {
            // a lone 11 digit number is the mobile, not the national id
        }
        val name = pickName(arabic)
        if (name.isEmpty() && digitConfidence == 0) digitConfidence = arabicConfidence
        return CardOcr(
            name = name,
            mobile = mobile,
            nationalId = national,
            nameConfidence = if (name.isEmpty()) 0 else arabicConfidence.coerceIn(0, 100),
            numberConfidence = digitConfidence.coerceIn(0, 100),
            rawArabic = arabic.trim(),
            rawLatin = latin.trim()
        )
    }
    private val HEADERS = listOf(
        "جمهورية مصر العربية", "بطاقة تحقيق شخصية", "وزارة الداخلية",
        "بطاقة رقم قومي", "الرقم القومي", "بطاقة تحقيق"
    )
    /** The name is the longest Arabic line that has no digits and is not a printed header. */
    private fun pickName(arabic: String): String {
        var best = ""
        for (raw in arabic.split('\n')) {
            val line = raw.trim().replace(Regex("\\s+"), " ")
            if (line.length < 5) continue
            if (line.any { it.isDigit() }) continue
            if (!hasArabic(line)) continue
            if (HEADERS.any { line.contains(it) }) continue
            val arabicCount = line.count { it.code in 0x0600..0x06FF }
            if (arabicCount < 5) continue
            if (line.length > best.length) best = line
        }
        return best
    }
}
