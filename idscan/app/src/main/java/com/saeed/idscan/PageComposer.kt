package com.saeed.idscan
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
/**
 * Puts the two flattened cards on the sheet Saeed approved.
 *
 * The default page is that sheet itself, bundled unmodified in assets (a scan with
 * the paper grain and the dark strip already in it). The cards go back at the
 * place, size and tilt they have on his reference, stored as fractions of the
 * page so they scale with it.
 */
object PageComposer {
    /** The blank sheets Saeed scans on. Both are bundled unmodified, upscaled to 2480 px wide. */
    data class Sheet(val asset: String, val label: String)

    val SHEETS = listOf(
        Sheet("page_template_2.jpg", "ورقة 1"),
        Sheet("page_template.jpg", "ورقة 2")
    )
    /** Same proportions as the bundled sheet, at 2480 px wide for print quality. */
    const val PAGE_W = 2480
    const val PAGE_H = 3159
    /** Real ID-1 card: 85.6 x 53.98 mm. */
    private const val CARD_ASPECT = 85.6f / 53.98f
    /** centre x, centre y (fractions of the page), card width (fraction), tilt in degrees. */
    private data class Slot(val cx: Float, val cy: Float, val wFrac: Float, val angle: Float)
    // Same place and tilt as the approved page. Both cards now share one width, taken
    // from the sheet width, so neither card depends on how big it looked in the photo.
    private val CARD_WIDTH = 0.4012f
    private val FRONT = Slot(0.4716f, 0.2022f, CARD_WIDTH, 6.84f)
    private val BACK = Slot(0.4830f, 0.8086f, CARD_WIDTH, 0.0f)
    /** Keep this much clear space between a card and any dark area of the sheet. */
    private const val CLEARANCE = 0.04f
    private const val EDGE = 0.01f
    fun compose(
        context: Context,
        sheetIndex: Int = 0,
        front: Bitmap? = null,
        back: Bitmap? = null,
        whitePage: Boolean = false,
        frontTiltDelta: Float = 0f,
        backTiltDelta: Float = 0f
    ): Bitmap {
        val sheet = SHEETS.getOrElse(sheetIndex) { SHEETS[0] }
        val template = loadSheet(context, sheet.asset)
        val pageW = PAGE_W
        val pageH = if (template != null && template.width > 0) {
            Math.round(pageW.toFloat() * template.height / template.width)
        } else PAGE_H
        val page = Bitmap.createBitmap(pageW, pageH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(page)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        if (whitePage || template == null) {
            canvas.drawColor(Color.WHITE)
        } else {
            canvas.drawBitmap(template, null, RectF(0f, 0f, pageW.toFloat(), pageH.toFloat()), paint)
        }
        val frontSlot = if (template != null && !whitePage) avoidDarkAreas(template, FRONT, pageW, pageH) else FRONT
        val backSlot = if (template != null && !whitePage) avoidDarkAreas(template, BACK, pageW, pageH) else BACK
        front?.let { drawCard(canvas, it, frontSlot, frontTiltDelta, paint, pageW, pageH) }
        back?.let { drawCard(canvas, it, backSlot, backTiltDelta, paint, pageW, pageH) }
        return page
    }
    /**
     * Nudges a card out of any dark strip or shadow on the sheet, so the strip never
     * shows as a smudge under the card. Cards are only moved along the page, and the
     * measured reference placement on the approved sheet comes back untouched.
     */
    private fun avoidDarkAreas(template: Bitmap, slot: Slot, pageW: Int, pageH: Int): Slot {
        val pw = 240
        val ph = Math.max(1, Math.round(template.height * pw.toFloat() / template.width))
        val small = Bitmap.createScaledBitmap(template, pw, ph, true)
        val px = IntArray(pw * ph)
        small.getPixels(px, 0, pw, 0, 0, pw, ph)
        val rowDark = DoubleArray(ph)
        val rowMean = DoubleArray(ph)
        for (y in 0 until ph) {
            var dark = 0
            var sum = 0L
            for (x in 0 until pw) {
                val p = px[y * pw + x]
                val lum = (((p shr 16) and 0xFF) * 299 + ((p shr 8) and 0xFF) * 587 + (p and 0xFF) * 114) / 1000
                sum += lum
                if (lum < 210) dark++
            }
            rowDark[y] = dark.toDouble() / pw
            rowMean[y] = sum.toDouble() / pw
        }
        val meanAll = rowMean.average()
        val runs = ArrayList<FloatArray>()
        var start = -1
        for (y in 0..ph) {
            val dirty = y < ph && (rowDark[y] > 0.02 || rowMean[y] < meanAll * 0.94)
            if (dirty && start < 0) start = y
            if (!dirty && start >= 0) {
                if (y - start > ph * 0.005) {
                    runs.add(floatArrayOf(start.toFloat() / ph, y.toFloat() / ph))
                }
                start = -1
            }
        }
        if (runs.isEmpty()) return slot
        val w = slot.wFrac * pageW
        val h = w / CARD_ASPECT
        val rad = Math.toRadians(slot.angle.toDouble())
        val halfH = (abs(h / 2 * cos(rad)) + abs(w / 2 * sin(rad))).toFloat() / pageH
        var cy = slot.cy
        val ordered = runs.sortedBy { abs((it[0] + it[1]) / 2 - cy) }
        for (run in ordered) {
            val overlaps = cy + halfH > run[0] - CLEARANCE && cy - halfH < run[1] + CLEARANCE
            if (overlaps) {
                cy = if (cy < (run[0] + run[1]) / 2) run[0] - CLEARANCE - halfH
                else run[1] + CLEARANCE + halfH
            }
        }
        cy = cy.coerceIn(halfH + EDGE, 1f - halfH - EDGE)
        return slot.copy(cy = cy)
    }
    fun loadSheet(context: Context, asset: String): Bitmap? = try {
        context.assets.open(asset).use { BitmapFactory.decodeStream(it) }
    } catch (t: Throwable) {
        null
    }
    private fun drawCard(
        canvas: Canvas,
        card: Bitmap,
        slot: Slot,
        tiltDelta: Float,
        paint: Paint,
        pageW: Int,
        pageH: Int
    ) {
        val w = slot.wFrac * pageW
        val h = w / CARD_ASPECT
        val cx = slot.cx * pageW
        val cy = slot.cy * pageH
        val rad = Math.toRadians((slot.angle + tiltDelta).toDouble())
        val c = cos(rad).toFloat()
        val s = sin(rad).toFloat()
        val src = floatArrayOf(
            0f, 0f,
            card.width.toFloat(), 0f,
            card.width.toFloat(), card.height.toFloat(),
            0f, card.height.toFloat()
        )
        val corners = floatArrayOf(-w / 2f, -h / 2f, w / 2f, -h / 2f, w / 2f, h / 2f, -w / 2f, h / 2f)
        val dst = FloatArray(8)
        for (i in 0 until 4) {
            val x = corners[i * 2]
            val y = corners[i * 2 + 1]
            dst[i * 2] = cx + x * c - y * s
            dst[i * 2 + 1] = cy + x * s + y * c
        }
        val matrix = Matrix()
        matrix.setPolyToPoly(src, 0, dst, 0, 4)
        canvas.drawBitmap(card, matrix, paint)
    }
    fun saveJpeg(page: Bitmap, file: File, quality: Int = 95) {
        file.parentFile?.mkdirs()
        FileOutputStream(file).use { out -> page.compress(Bitmap.CompressFormat.JPEG, quality, out) }
    }
    fun savePdf(page: Bitmap, file: File) {
        savePdfPages(listOf(page), file)
    }
    /** One PDF with a page per image, for a batch of cards. */
    fun savePdfPages(pages: List<Bitmap>, file: File) {
        file.parentFile?.mkdirs()
        val doc = PdfDocument()
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        pages.forEachIndexed { index, page ->
            val wPt = 595
            val hPt = (595.0 * page.height / page.width).toInt()
            val info = PdfDocument.PageInfo.Builder(wPt, hPt, index + 1).create()
            val pdfPage = doc.startPage(info)
            pdfPage.canvas.drawBitmap(
                page, null, RectF(0f, 0f, wPt.toFloat(), hPt.toFloat()), paint
            )
            doc.finishPage(pdfPage)
        }
        FileOutputStream(file).use { out -> doc.writeTo(out) }
        doc.close()
    }
    /**
     * Same PDF built from JPEG files, one page at a time, so a long batch never holds
     * every page in memory at once.
     */
    fun savePdfFromFiles(files: List<File>, out: File) {
        out.parentFile?.mkdirs()
        val doc = PdfDocument()
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        files.forEachIndexed { index, file ->
            val page = BitmapFactory.decodeFile(file.absolutePath) ?: return@forEachIndexed
            val wPt = 595
            val hPt = (595.0 * page.height / page.width).toInt()
            val info = PdfDocument.PageInfo.Builder(wPt, hPt, index + 1).create()
            val pdfPage = doc.startPage(info)
            pdfPage.canvas.drawBitmap(
                page, null, RectF(0f, 0f, wPt.toFloat(), hPt.toFloat()), paint
            )
            doc.finishPage(pdfPage)
            page.recycle()
        }
        FileOutputStream(out).use { stream -> doc.writeTo(stream) }
        doc.close()
    }
    fun loadCard(path: String): Bitmap? = try { BitmapFactory.decodeFile(path) } catch (t: Throwable) { null }
}
