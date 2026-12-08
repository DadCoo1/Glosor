package se.dadcoo.glosor.importer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import com.googlecode.tesseract.android.TessBaseAPI
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Textigenkänning helt på telefonen med Tesseract.
 *
 * Förbehandling (avgörande för skärmdumpar och foton av gloslistor):
 *  1. Förstora så att texten blir tillräckligt stor (Tesseract vill ha ca 30 px höga bokstäver).
 *  2. Gråskala + lokal tröskel – klarar ojämnt ljus i foton.
 *  3. Hitta och ta bort tabellinjer (vanliga i utskrivna gloslistor).
 *  4. Finns ett rutnät läses varje cell för sig, annars hela bilden med kolumnigenkänning.
 */
object Ocr {

    private fun ensureData(ctx: Context): File {
        val root = File(ctx.filesDir, "ocr")
        val dir = File(root, "tessdata")
        dir.mkdirs()
        ctx.assets.list("tessdata")?.forEach { name ->
            val out = File(dir, name)
            if (!out.exists() || out.length() == 0L) {
                ctx.assets.open("tessdata/$name").use { input -> out.outputStream().use { input.copyTo(it) } }
            }
        }
        return root
    }

    /** Svartvit bild: true = mörk pixel. */
    private class Mono(val w: Int, val h: Int, val dark: BooleanArray) {
        operator fun get(x: Int, y: Int) = dark[y * w + x]
    }

    private fun preprocess(src: Bitmap): Mono {
        // 1. Förstora (men håll minnet rimligt)
        var f = (2400f / src.width).coerceIn(1f, 3f)
        val maxPixels = 9_000_000f
        if (src.width * src.height * f * f > maxPixels) f = max(1f, sqrt(maxPixels / (src.width * src.height)))
        val w = (src.width * f).toInt()
        val h = (src.height * f).toInt()
        val scaled = if (f == 1f) src else Bitmap.createScaledBitmap(src, w, h, true)

        // 2. Gråskala
        val gray = ByteArray(w * h)
        val row = IntArray(w)
        for (y in 0 until h) {
            scaled.getPixels(row, 0, w, 0, y, w, 1)
            for (x in 0 until w) {
                val c = row[x]
                val l = (((c shr 16) and 0xFF) * 299 + ((c shr 8) and 0xFF) * 587 + (c and 0xFF) * 114) / 1000
                gray[y * w + x] = l.toByte()
            }
        }
        if (scaled !== src) scaled.recycle()

        // Lokalt medelvärde beräknat på en nedskalad bild (snålt med minne)
        val s = 4
        val sw = (w + s - 1) / s
        val sh = (h + s - 1) / s
        val small = IntArray(sw * sh)
        val cnt = IntArray(sw * sh)
        for (y in 0 until h) for (x in 0 until w) {
            val i = (y / s) * sw + (x / s)
            small[i] += gray[y * w + x].toInt() and 0xFF
            cnt[i]++
        }
        for (i in small.indices) small[i] = small[i] / max(1, cnt[i])
        val ii = LongArray((sw + 1) * (sh + 1))
        for (y in 0 until sh) {
            var rowSum = 0L
            for (x in 0 until sw) {
                rowSum += small[y * sw + x]
                ii[(y + 1) * (sw + 1) + (x + 1)] = ii[y * (sw + 1) + (x + 1)] + rowSum
            }
        }
        val r = max(4, sw / 40)
        val mean = IntArray(sw * sh)
        for (y in 0 until sh) for (x in 0 until sw) {
            val x0 = max(0, x - r); val x1 = min(sw, x + r + 1)
            val y0 = max(0, y - r); val y1 = min(sh, y + r + 1)
            val sum = ii[y1 * (sw + 1) + x1] - ii[y0 * (sw + 1) + x1] - ii[y1 * (sw + 1) + x0] + ii[y0 * (sw + 1) + x0]
            mean[y * sw + x] = (sum / ((x1 - x0) * (y1 - y0))).toInt()
        }
        val dark = BooleanArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            val g = gray[y * w + x].toInt() and 0xFF
            dark[y * w + x] = g < mean[(y / s) * sw + (x / s)] - 12
        }
        return Mono(w, h, dark)
    }

    /** Gruppera närliggande index (en tjock linje = flera pixelrader). */
    private fun group(idx: List<Int>): List<IntRange> {
        val out = mutableListOf<IntRange>()
        for (i in idx) {
            if (out.isNotEmpty() && i - out.last().last <= 3) out[out.size - 1] = out.last().first..i
            else out += i..i
        }
        return out
    }

    private class Grid(val rows: List<IntRange>, val cols: List<IntRange>)

    /** Hitta tabellinjer och ta bort dem ur bilden. Returnerar rutnätet om det finns ett. */
    private fun removeLinesFindGrid(m: Mono): Grid? {
        val w = m.w; val h = m.h
        // Vågräta linjer: lång obruten mörk körning
        val hRows = mutableListOf<Int>()
        for (y in 0 until h) {
            var cur = 0; var best = 0
            for (x in 0 until w) { if (m[x, y]) { cur++; if (cur > best) best = cur } else cur = 0 }
            if (best > w * 0.3) hRows += y
        }
        val hLines = group(hRows)

        // Längsta kedja av vågräta linjer med jämnt avstånd = tabellens rader
        val centers = hLines.map { (it.first + it.last) / 2 }
        var bestChain = emptyList<Int>()
        for (start in centers.indices) for (next in start + 1 until centers.size) {
            val gap = centers[next] - centers[start]
            if (gap < 20 || gap > h / 4) continue
            val chain = mutableListOf(start, next)
            var last = next
            for (k in next + 1 until centers.size) {
                val g = centers[k] - centers[last]
                if (abs(g - gap) <= gap * 0.25) { chain += k; last = k } else if (g > gap * 1.25) break
            }
            if (chain.size > bestChain.size) bestChain = chain
        }

        // Lodräta linjer
        val vCols = mutableListOf<Int>()
        val hasRows = bestChain.size >= 3
        val top = if (hasRows) centers[bestChain.first()] else 0
        val bottom = if (hasRows) centers[bestChain.last()] else h - 1
        val span = bottom - top
        for (x in 0 until w) {
            var cur = 0; var best = 0
            for (y in top..bottom) { if (m[x, y]) { cur++; if (cur > best) best = cur } else cur = 0 }
            if (best > (if (hasRows) span * 0.6 else h * 0.25)) vCols += x
        }
        val vLines = group(vCols)

        // Ta bort linjerna (med lite marginal för kantutjämning)
        for (line in hLines) for (y in max(0, line.first - 2)..min(h - 1, line.last + 2)) {
            java.util.Arrays.fill(m.dark, y * w, y * w + w, false)
        }
        for (line in vLines) for (x in max(0, line.first - 2)..min(w - 1, line.last + 2)) {
            for (y in 0 until h) m.dark[y * w + x] = false
        }

        if (!hasRows || vLines.size < 2) return null
        return Grid(bestChain.map { hLines[it] }, vLines)
    }

    private fun bytes(m: Mono, x0: Int, y0: Int, x1: Int, y1: Int, pad: Int): Triple<ByteArray, Int, Int> {
        val cw = x1 - x0 + 2 * pad
        val ch = y1 - y0 + 2 * pad
        val out = ByteArray(cw * ch) { 0xFF.toByte() }
        for (y in y0 until y1) for (x in x0 until x1) {
            if (m.dark[y * m.w + x]) out[(y - y0 + pad) * cw + (x - x0 + pad)] = 0
        }
        return Triple(out, cw, ch)
    }

    /**
     * Returnerar textrader. Ord och översättning skiljs åt med tabb när
     * det finns ett rutnät eller ett tydligt mellanrum mellan kolumnerna.
     */
    fun recognize(ctx: Context, bitmap: Bitmap, lang: String): List<String> {
        val root = ensureData(ctx)
        val langs = if (lang == "swe") "swe" else "swe+$lang"
        val mono = preprocess(bitmap)
        val grid = removeLinesFindGrid(mono)
        val tess = TessBaseAPI()
        try {
            if (!tess.init(root.absolutePath, langs, TessBaseAPI.OEM_LSTM_ONLY)) {
                throw IllegalStateException("Kunde inte starta textigenkänningen")
            }
            tess.setVariable("preserve_interword_spaces", "1")

            if (grid != null) {
                // Läs cell för cell – säkrast för tabeller
                tess.setPageSegMode(TessBaseAPI.PageSegMode.PSM_SINGLE_LINE)
                val lines = mutableListOf<String>()
                for (i in 0 until grid.rows.size - 1) {
                    val y0 = grid.rows[i].last + 3
                    val y1 = grid.rows[i + 1].first - 3
                    if (y1 - y0 < 10) continue
                    val cells = mutableListOf<String>()
                    for (j in 0 until grid.cols.size - 1) {
                        val x0 = grid.cols[j].last + 3
                        val x1 = grid.cols[j + 1].first - 3
                        if (x1 - x0 < 10) continue
                        val (b, cw, ch) = bytes(mono, x0, y0, x1, y1, 20)
                        tess.setImage(b, cw, ch, 1, cw)
                        cells += (tess.getUTF8Text() ?: "").trim()
                    }
                    if (cells.any { it.isNotBlank() }) lines += cells.joinToString("\t")
                }
                if (lines.isNotEmpty()) return lines
            }

            tess.setPageSegMode(TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK)
            val (b, cw, ch) = bytes(mono, 0, 0, mono.w, mono.h, 0)
            tess.setImage(b, cw, ch, 1, cw)
            val plain = tess.getUTF8Text() ?: ""
            val lines = linesWithColumns(tess)
            return if (lines.isNotEmpty()) lines else plain.lines()
        } finally {
            tess.recycle()
        }
    }

    private data class W(val text: String, val r: Rect)

    private fun linesWithColumns(tess: TessBaseAPI): List<String> {
        val iter = tess.resultIterator ?: return emptyList()
        val lines = mutableListOf<MutableList<W>>()
        try {
            iter.begin()
            do {
                val text = iter.getUTF8Text(TessBaseAPI.PageIteratorLevel.RIL_WORD) ?: continue
                val rect = iter.getBoundingRect(TessBaseAPI.PageIteratorLevel.RIL_WORD) ?: continue
                if (lines.isEmpty() || iter.isAtBeginningOf(TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE)) lines.add(mutableListOf())
                lines.last().add(W(text, rect))
            } while (iter.next(TessBaseAPI.PageIteratorLevel.RIL_WORD))
        } finally {
            iter.delete()
        }
        if (lines.isEmpty()) return emptyList()
        val heights = lines.flatten().map { it.r.height() }.sorted()
        val h = heights[heights.size / 2].coerceAtLeast(8)
        return lines.map { line ->
            if (line.size < 2) return@map line.joinToString(" ") { it.text }
            var splitAt = -1
            var bestGap = 0
            for (i in 1 until line.size) {
                val g = line[i].r.left - line[i - 1].r.right
                if (g > h * 1.3 && g > bestGap) { bestGap = g; splitAt = i }
            }
            if (splitAt < 0) line.joinToString(" ") { it.text }
            else line.subList(0, splitAt).joinToString(" ") { it.text } + "\t" +
                line.subList(splitAt, line.size).joinToString(" ") { it.text }
        }
    }
}
