package com.saeed.idscan
import android.graphics.Bitmap
import android.graphics.PointF
import org.opencv.android.OpenCVLoader
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfDouble
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
/** Finds the card in a photo and flattens it. Everything runs on the phone. */
object CardDetector {
    /** ID-1 card at 300 dpi: 85.6 x 53.98 mm. */
    const val OUT_W = 1011
    const val OUT_H = 638

    /** Real ID-1 card proportions. */
    private const val CARD_ASPECT = 85.6f / 53.98f

    /** Corner radius as a share of the card width, like a real card. */
    private const val CORNER_RADIUS_FRAC = 0.035f
    @Volatile private var loaded = false
    fun ensureLoaded(): Boolean {
        if (loaded) return true
        loaded = try { OpenCVLoader.initLocal() } catch (t: Throwable) { false }
        return loaded
    }
    /** One detection attempt: edge kind, pre-processing and morphology. */
    private data class Pass(
        val name: String,
        val kind: Int,
        val clahe: Boolean,
        val a: Double,
        val b: Double,
        val dilate: Double,
        val external: Boolean
    )
    private val passes = listOf(
        Pass("clahe+canny20/60", 0, true, 20.0, 60.0, 21.0, true),
        Pass("clahe+canny10/40", 0, true, 10.0, 40.0, 21.0, true),
        Pass("gray+canny20/60", 0, false, 20.0, 60.0, 15.0, true),
        Pass("gray+canny60/180", 0, false, 60.0, 180.0, 3.0, false),
        Pass("clahe+adaptive51", 1, true, 51.0, 10.0, 7.0, true),
        Pass("clahe+adaptive31", 1, true, 31.0, 8.0, 5.0, true),
        Pass("gray+otsu", 2, false, 0.0, 0.0, 5.0, true)
    )
    /** Short description of the last detection, for the on-screen diagnostic line. */
    @Volatile
    var lastReport: String = ""
    fun detect(bitmap: Bitmap, maxQuads: Int = 1, relaxed: Boolean = false): List<List<PointF>> {
        if (!ensureLoaded()) return emptyList()
        return try { detectInner(bitmap, maxQuads, relaxed) } catch (t: Throwable) { emptyList() }
    }
    private fun detectInner(bitmap: Bitmap, maxQuads: Int, relaxed: Boolean): List<List<PointF>> {
        val src = Mat()
        Utils.bitmapToMat(bitmap, src)
        val scale = min(1.0, 1200.0 / max(src.cols(), src.rows()))
        val small = Mat()
        Imgproc.resize(src, small, Size(src.cols() * scale, src.rows() * scale))
        val gray = Mat()
        Imgproc.cvtColor(small, gray, Imgproc.COLOR_RGBA2GRAY)
        Imgproc.GaussianBlur(gray, gray, Size(5.0, 5.0), 0.0)
        val lifted = Mat()
        Imgproc.createCLAHE(3.0, Size(8.0, 8.0)).apply(gray, lifted)
        val area = small.cols().toDouble() * small.rows().toDouble()
        val scores = ArrayList<Double>()
        val names = ArrayList<String>()
        val cands = ArrayList<List<PointF>>()
        // Several passes: a phone photo on a table needs the lifted image and a low
        // Canny threshold, a clean flat scan works with plain gray and a light blur.
        val startedAt = System.currentTimeMillis()
        for (p in passes) {
            // Keep the whole detection short on a slow phone: stop after 2.5 s, or after a
            // single strategy takes more than 600 ms.
            if (System.currentTimeMillis() - startedAt > 2500L) break
            val passStart = System.currentTimeMillis()
            val img = if (p.clahe) lifted else gray
            val edges = Mat()
            when (p.kind) {
                1 -> {
                    val block = if (p.a.toInt() % 2 == 0) p.a.toInt() + 1 else p.a.toInt()
                    Imgproc.adaptiveThreshold(
                        img, edges, 255.0,
                        Imgproc.ADAPTIVE_THRESH_GAUSSIAN_C, Imgproc.THRESH_BINARY_INV, block, p.b
                    )
                }
                2 -> Imgproc.threshold(img, edges, 0.0, 255.0, Imgproc.THRESH_BINARY_INV + Imgproc.THRESH_OTSU)
                else -> Imgproc.Canny(img, edges, p.a, p.b)
            }
            val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(p.dilate, p.dilate))
            Imgproc.dilate(edges, edges, kernel)
            val mode = if (p.external) Imgproc.RETR_EXTERNAL else Imgproc.RETR_LIST
            val contours = ArrayList<MatOfPoint>()
            Imgproc.findContours(edges, contours, Mat(), mode, Imgproc.CHAIN_APPROX_SIMPLE)
            if (System.currentTimeMillis() - passStart > 600L && cands.isNotEmpty()) break
            if (System.currentTimeMillis() - passStart > 600L && cands.isNotEmpty()) break
            val sorted = contours.sortedByDescending { Imgproc.contourArea(it) }
            for (c in sorted.take(8)) {
                val pts = c.toArray()
                if (pts.size < 4) continue
                val poly = MatOfPoint2f(*pts)
                val peri = Imgproc.arcLength(poly, true)
                if (peri < 100.0) continue
                for (eps in doubleArrayOf(0.02, 0.03, 0.05)) {
                    val ap = MatOfPoint2f()
                    Imgproc.approxPolyDP(poly, ap, eps * peri, true)
                    val quad = ap.toArray().toList()
                    if (quad.size != 4) continue
                    if (!Imgproc.isContourConvex(MatOfPoint(*quad.toTypedArray()))) continue
                    val a = abs(Imgproc.contourArea(ap))
                    if (a < area * (if (relaxed) 0.01 else 0.02)) continue
                    val ordered = orderCorners(quad)
                    val w = (dist(ordered[0], ordered[1]) + dist(ordered[3], ordered[2])) / 2.0
                    val h = (dist(ordered[0], ordered[3]) + dist(ordered[1], ordered[2])) / 2.0
                    if (w < 1.0 || h < 1.0) continue
                    val ratio = max(w, h) / min(w, h)
                    if (relaxed) {
                        if (ratio < 1.15 || ratio > 2.60) continue
                    } else if (ratio < 1.30 || ratio > 2.00) continue
                    val score = (a / area) * (1.0 - min(abs(ratio - CARD_ASPECT.toDouble()), 0.5) / 0.5)
                    cands.add(ordered.map { PointF((it.x / scale).toFloat(), (it.y / scale).toFloat()) })
                    scores.add(score)
                    names.add(p.name)
                    break
                }
            }
        }
        // A clearly card-shaped, sizeable candidate is good enough: stop early.
        if (cands.isNotEmpty() && scores.max() >= 0.06) {
            val best = scores.indexOf(scores.max())
            if (best >= 0) {
                lastReport = cands.size.toString() + " مرشح خام / 1 مقبول — " + names[best]
                return listOf(cands[best])
            }
        }
        // A clearly card-shaped, sizeable candidate is good enough when only one card is
        // wanted: stop early. When two are wanted we must keep looking.
        if (maxQuads <= 1 && cands.isNotEmpty()) {
            val bestScore = scores.max()
            if (bestScore >= 0.06) {
                val best = scores.indexOf(bestScore)
                lastReport = cands.size.toString() + " مرشح خام / 1 مقبول — " + names[best]
                return listOf(cands[best])
            }
        }
        val order = cands.indices.sortedByDescending { scores[it] }
        val out = ArrayList<List<PointF>>()
        val used = ArrayList<String>()
        for (i in order) {
            if (out.size >= maxQuads) break
            val q = cands[i]
            if (out.any { samePlace(it, q) }) continue
            out.add(q)
            used.add(names[i])
        }
        lastReport = if (out.isEmpty()) {
            "${cands.size} مرشح خام / 0 مقبول — مفيش حدود واضحة في 7 استراتيجيات"
        } else {
            "${cands.size} مرشح خام / ${out.size} مقبول — " + used.joinToString(" + ")
        }
        return out
    }
    /**
     * Looks for a second card after the first one was found: the first card is painted
     * out of a small copy of the photo and the detector runs again on what is left.
     */
    fun detectSecond(bitmap: Bitmap, first: List<PointF>): List<PointF>? {
        if (!ensureLoaded() || first.size != 4) return null
        return try {
            val w = bitmap.width
            val h = bitmap.height
            val scale = min(1.0, 1200.0 / max(w, h))
            val small = Bitmap.createScaledBitmap(
                bitmap, (w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1), true
            )
            val copy = small.copy(Bitmap.Config.ARGB_8888, true) ?: return null
            val canvas = android.graphics.Canvas(copy)
            val path = android.graphics.Path()
            val sf = scale.toFloat()
            first.forEachIndexed { i, p ->
                val x = p.x * sf
                val y = p.y * sf
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
            val paint = android.graphics.Paint().apply {
                color = android.graphics.Color.WHITE
                style = android.graphics.Paint.Style.FILL
            }
            canvas.drawPath(path, paint)
            val found = detect(copy, 1, relaxed = true)
            copy.recycle()
            if (small !== bitmap) small.recycle()
            val q = found.firstOrNull() ?: return null
            val back = q.map { PointF((it.x / scale).toFloat(), (it.y / scale).toFloat()) }
            val c1x = first.map { it.x.toDouble() }.average()
            val c1y = first.map { it.y.toDouble() }.average()
            val c2x = back.map { it.x.toDouble() }.average()
            val c2y = back.map { it.y.toDouble() }.average()
            fun gap(a: PointF, b: PointF): Double =
                Math.hypot((a.x - b.x).toDouble(), (a.y - b.y).toDouble())
            val firstWidth = (gap(first[0], first[1]) + gap(first[3], first[2])) / 2.0
            if (Math.hypot(c2x - c1x, c2y - c1y) < firstWidth * 0.5) null else back
        } catch (t: Throwable) {
            null
        }
    }
    private fun samePlace(a: List<PointF>, b: List<PointF>): Boolean {
        val ax = a.map { it.x.toDouble() }.average()
        val ay = a.map { it.y.toDouble() }.average()
        val bx = b.map { it.x.toDouble() }.average()
        val by = b.map { it.y.toDouble() }.average()
        val ra = a.map { sqrt((it.x - ax) * (it.x - ax) + (it.y - ay) * (it.y - ay)) }.average()
        return sqrt((ax - bx) * (ax - bx) + (ay - by) * (ay - by)) < ra * 0.6
    }
    /** Laplacian variance: low means a soft, shaky photo. 0 when OpenCV is missing. */
    fun blurScore(bitmap: Bitmap): Double {
        return try {
            if (!ensureLoaded() || bitmap.width <= 0 || bitmap.height <= 0) {
                0.0
            } else {
                val src = Mat()
                Utils.bitmapToMat(bitmap, src)
                val gray = Mat()
                Imgproc.cvtColor(src, gray, Imgproc.COLOR_RGBA2GRAY)
                val small = Mat()
                val h = (600.0 * bitmap.height / bitmap.width).coerceAtLeast(1.0)
                Imgproc.resize(gray, small, Size(600.0, h))
                val lap = Mat()
                Imgproc.Laplacian(small, lap, org.opencv.core.CvType.CV_64F)
                val mean = MatOfDouble()
                val std = MatOfDouble()
                Core.meanStdDev(lap, mean, std)
                val value = std.get(0, 0)[0]
                src.release(); gray.release(); small.release(); lap.release()
                value * value
            }
        } catch (t: Throwable) {
            0.0
        }
    }

    private fun lumaOf(rgb: Mat): Double {
        return try {
            val g = Mat()
            Imgproc.cvtColor(rgb, g, Imgproc.COLOR_RGB2GRAY)
            val m = Core.mean(g)
            g.release()
            m.`val`[0]
        } catch (t: Throwable) {
            255.0
        }
    }
    private fun dist(a: Point, b: Point): Double =
        sqrt((a.x - b.x) * (a.x - b.x) + (a.y - b.y) * (a.y - b.y))
    fun orderCorners(points: List<Point>): List<Point> {
        val bySum = points.sortedBy { it.x + it.y }
        val tl = bySum.first()
        val br = bySum.last()
        val byDiff = points.sortedBy { it.y - it.x }
        val tr = byDiff.first()
        val bl = byDiff.last()
        return listOf(tl, tr, br, bl)
    }
    fun orderCornersF(points: List<PointF>): List<PointF> =
        orderCorners(points.map { Point(it.x.toDouble(), it.y.toDouble()) })
            .map { PointF(it.x.toFloat(), it.y.toFloat()) }
    /**
     * Flattens the quad into an upright card crop, with a gentle brightness lift.
     * The crop keeps the resolution the card actually has in the photo (no
     * downscale), and its corners are rounded like a real ID-1 card.
     */
    /** Output looks: 0 colour, 1 black and white, 2 document (text-like, bright paper). */
    fun warp(bitmap: Bitmap, quadIn: List<PointF>, maxOutW: Int = 2600, filter: Int = 0): Bitmap? {
        if (!ensureLoaded() || quadIn.size != 4) return null
        val clean = sanitiseQuad(quadIn, bitmap.width, bitmap.height)
        val cropped = clean?.let { warpWith(bitmap, it, maxOutW, filter) }
        if (cropped != null) return cropped
        // The outline was unusable (degenerate, off the photo, or it flattened to black).
        // The whole photo still makes a usable card-shaped crop; the user can nudge the
        // corners afterwards. A black photo itself fails here too and the caller reports it.
        return warpWith(bitmap, wholeImageQuad(bitmap), maxOutW, filter)
    }
    /**
     * Rejects an outline that cannot be a card: points pushed back inside the photo, a
     * real area, no hair-thin sides, and card-like proportions. A bad quad handed to
     * warpPerspective samples mostly outside the photo, which comes out black.
     */
    private fun sanitiseQuad(q: List<PointF>, w: Int, h: Int): List<PointF>? {
        if (q.size != 4 || w <= 0 || h <= 0) return null
        val ordered = orderCornersF(q)
        val pts = ordered.map {
            PointF(
                it.x.coerceIn(0f, (w - 1).toFloat()),
                it.y.coerceIn(0f, (h - 1).toFloat())
            )
        }
        var area = 0.0
        for (i in 0 until 4) {
            val a = pts[i]
            val b = pts[(i + 1) % 4]
            area += a.x.toDouble() * b.y.toDouble() - b.x.toDouble() * a.y.toDouble()
        }
        area = abs(area) / 2.0
        if (area < w.toDouble() * h.toDouble() * 0.02) return null
        val sides = (0 until 4).map { dist2(pts[it], pts[(it + 1) % 4]) }
        if (sides.min() < 24.0) return null
        val ratio = sides.max() / sides.min()
        if (ratio < 0.9 || ratio > 3.2) return null
        // convex check: every turn has the same sign
        var sign = 0
        for (i in 0 until 4) {
            val a = pts[i]
            val b = pts[(i + 1) % 4]
            val c = pts[(i + 2) % 4]
            val cross = (b.x - a.x) * (c.y - b.y) - (b.y - a.y) * (c.x - b.x)
            val s = if (cross > 0) 1 else if (cross < 0) -1 else 0
            if (s != 0) {
                if (sign == 0) sign = s else if (s != sign) return null
            }
        }
        return pts
    }
    private fun warpWith(bitmap: Bitmap, quad: List<PointF>, maxOutW: Int, filter: Int = 0): Bitmap? {
        return try {
            val src = Mat()
            Utils.bitmapToMat(bitmap, src)
            val srcPts = MatOfPoint2f(*quad.map { Point(it.x.toDouble(), it.y.toDouble()) }.toTypedArray())
            val w = (dist2(quad[0], quad[1]) + dist2(quad[3], quad[2])) / 2.0
            val h = (dist2(quad[0], quad[3]) + dist2(quad[1], quad[2])) / 2.0
            val natural = max(w, h).toInt()
            val outW = Math.max(1200, natural).coerceIn(1200, maxOutW)
            val outH = (outW / CARD_ASPECT).toInt()
            val dstPts = MatOfPoint2f(
                Point(0.0, 0.0), Point(outW - 1.0, 0.0),
                Point(outW - 1.0, outH - 1.0), Point(0.0, outH - 1.0)
            )
            val m = Imgproc.getPerspectiveTransform(srcPts, dstPts)
            val warped = Mat()
            val interpolation = if (outW > natural) Imgproc.INTER_LANCZOS4 else Imgproc.INTER_CUBIC
            Imgproc.warpPerspective(
                src, warped, m, Size(outW.toDouble(), outH.toDouble()), interpolation, Core.BORDER_REPLICATE
            )
            val rgb = Mat()
            when (warped.channels()) {
                4 -> Imgproc.cvtColor(warped, rgb, Imgproc.COLOR_RGBA2RGB)
                1 -> Imgproc.cvtColor(warped, rgb, Imgproc.COLOR_GRAY2RGB)
                else -> warped.copyTo(rgb)
            }
            // A crop that came out black is a failed capture, not a card.
            if (lumaOf(rgb) < 6.0) {
                src.release(); warped.release(); rgb.release()
                return null
            }
            val lab = Mat()
            Imgproc.cvtColor(rgb, lab, Imgproc.COLOR_RGB2Lab)
            val channels = ArrayList<Mat>()
            Core.split(lab, channels)
            if (channels.size >= 1) {
                val clahe = Imgproc.createCLAHE(1.6, Size(8.0, 8.0))
                clahe.apply(channels[0], channels[0])
                Core.merge(channels, lab)
            }
            val enhanced = Mat()
            Imgproc.cvtColor(lab, enhanced, Imgproc.COLOR_Lab2RGB)
            // Optional look for the finished card. The colour one is left exactly as it was.
            if (filter == 1) {
                val gray = Mat()
                Imgproc.cvtColor(enhanced, gray, Imgproc.COLOR_RGB2GRAY)
                Imgproc.cvtColor(gray, enhanced, Imgproc.COLOR_GRAY2RGB)
                gray.release()
            } else if (filter == 2) {
                val gray = Mat()
                Imgproc.cvtColor(enhanced, gray, Imgproc.COLOR_RGB2GRAY)
                val clean = Mat()
                Imgproc.adaptiveThreshold(
                    gray, clean, 255.0, Imgproc.ADAPTIVE_THRESH_GAUSSIAN_C,
                    Imgproc.THRESH_BINARY, 41, 12.0
                )
                Imgproc.cvtColor(clean, enhanced, Imgproc.COLOR_GRAY2RGB)
                gray.release()
                clean.release()
            }
            // A gentle unsharp mask: small printed text on a card is soft after the warp.
            val blurred = Mat()
            Imgproc.GaussianBlur(enhanced, blurred, Size(0.0, 0.0), 1.2)
            Core.addWeighted(enhanced, 1.35, blurred, -0.35, 0.0, enhanced)
            blurred.release()
            val rgba = Mat()
            Imgproc.cvtColor(enhanced, rgba, Imgproc.COLOR_RGB2RGBA)
            val flat = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
            Utils.matToBitmap(rgba, flat)
            // The detected outline sits a few pixels outside the card, so the warp keeps a
            // sliver of the table and the card's own shadow. Trim that border off evenly on
            // all four sides, otherwise it shows as a thin line under the card on the page.
            val trimmed = trimBackgroundBorder(flat)
            val tw = trimmed.width
            val th = trimmed.height
            val rounded = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(rounded)
            val radius = tw * CORNER_RADIUS_FRAC
            val path = android.graphics.Path().apply {
                addRoundRect(
                    android.graphics.RectF(0f, 0f, tw.toFloat(), th.toFloat()),
                    radius, radius, android.graphics.Path.Direction.CW
                )
            }
            canvas.clipPath(path)
            canvas.drawBitmap(flat, 0f, 0f, android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG or android.graphics.Paint.ANTI_ALIAS_FLAG))
            rounded
        } catch (t: Throwable) {
            null
        }
    }

    /** Cuts the even border of background pixels the detected outline left around the card. */
    private fun trimBackgroundBorder(src: Bitmap): Bitmap {
        val w = src.width
        val h = src.height
        if (w < 40 || h < 40) return src
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)
        fun lum(p: Int): Int =
            (((p shr 16) and 0xFF) * 299 + ((p shr 8) and 0xFF) * 587 + (p and 0xFF) * 114) / 1000
        fun rowMean(y: Int): Double {
            var s = 0L
            for (x in 0 until w) s += lum(px[y * w + x])
            return s.toDouble() / w
        }
        fun colMean(x: Int): Double {
            var s = 0L
            for (y in 0 until h) s += lum(px[y * w + x])
            return s.toDouble() / h
        }
        val cap = Math.max(1, (w * 0.03f).toInt())
        fun countFrom(limit: Int, at: (Int) -> Double): Int {
            var n = 0
            while (n < cap && n < limit && at(n) > 251.5) n++
            return n
        }
        val top = countFrom(h / 4) { rowMean(it) }
        val bottom = countFrom(h / 4) { rowMean(h - 1 - it) }
        val left = countFrom(w / 4) { colMean(it) }
        val right = countFrom(w / 4) { colMean(w - 1 - it) }
        val k = Math.min(cap, maxOf(top, bottom, left, right))
        if (k <= 0 || w - 2 * k < 40 || h - 2 * k < 40) return src
        return Bitmap.createBitmap(src, k, k, w - 2 * k, h - 2 * k)
    }
    private fun dist2(a: PointF, b: PointF): Double =
        sqrt(((a.x - b.x) * (a.x - b.x) + (a.y - b.y) * (a.y - b.y)).toDouble())
    fun wholeImageQuad(bitmap: Bitmap): List<PointF> {
        val dx = bitmap.width * 0.02f
        val dy = bitmap.height * 0.02f
        return listOf(
            PointF(dx, dy),
            PointF(bitmap.width - dx, dy),
            PointF(bitmap.width - dx, bitmap.height - dy),
            PointF(dx, bitmap.height - dy)
        )
    }
}
