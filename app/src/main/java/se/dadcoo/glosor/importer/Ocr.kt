package se.dadcoo.glosor.importer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import com.googlecode.tesseract.android.TessBaseAPI
import java.io.File

/**
 * Textigenkänning helt på telefonen med Tesseract. Språkfilerna ligger i appens assets
 * och kopieras till intern lagring första gången. Inget nätverk används.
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

    /**
     * Returnerar textrader. Där det finns ett tydligt mellanrum mellan två kolumner
     * (ord till vänster, översättning till höger) sätts en tabb in.
     */
    fun recognize(ctx: Context, bitmap: Bitmap, lang: String): List<String> {
        val root = ensureData(ctx)
        val langs = if (lang == "swe") "swe" else "swe+$lang"
        val tess = TessBaseAPI()
        try {
            if (!tess.init(root.absolutePath, langs, TessBaseAPI.OEM_LSTM_ONLY)) {
                throw IllegalStateException("Kunde inte starta textigenkänningen")
            }
            tess.setPageSegMode(TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK)
            tess.setVariable("preserve_interword_spaces", "1")
            tess.setImage(bitmap)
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
