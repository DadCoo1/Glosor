package se.dadcoo.glosor.importer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import androidx.exifinterface.media.ExifInterface

/** Läser in en bild, PDF eller textfil och ger tillbaka textrader. */
object Sources {

    fun mimeOf(ctx: Context, uri: Uri): String = ctx.contentResolver.getType(uri) ?: run {
        val p = uri.toString().lowercase()
        when {
            p.endsWith(".pdf") -> "application/pdf"
            p.endsWith(".txt") || p.endsWith(".csv") || p.endsWith(".tsv") -> "text/plain"
            else -> "image/*"
        }
    }

    fun readLines(ctx: Context, uri: Uri, lang: String, progress: (String) -> Unit): List<String> {
        val mime = mimeOf(ctx, uri)
        return when {
            mime.startsWith("text/") || mime.contains("csv") -> {
                progress("Läser filen …")
                ctx.contentResolver.openInputStream(uri)!!.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    .lines().map { line ->
                        // CSV/semikolon: gör om första avgränsaren till tabb
                        if ('\t' !in line && (line.count { it == ';' } == 1)) line.replaceFirst(';', '\t')
                        else if ('\t' !in line && line.count { it == ',' } == 1 && mime.contains("csv")) line.replaceFirst(',', '\t')
                        else line
                    }
            }
            mime == "application/pdf" -> {
                val out = mutableListOf<String>()
                ctx.contentResolver.openFileDescriptor(uri, "r")!!.use { pfd ->
                    PdfRenderer(pfd).use { pdf ->
                        for (i in 0 until pdf.pageCount.coerceAtMost(10)) {
                            progress("Läser sida ${i + 1} av ${pdf.pageCount} …")
                            pdf.openPage(i).use { page ->
                                val scale = 2000f / page.width
                                val bmp = Bitmap.createBitmap((page.width * scale).toInt(), (page.height * scale).toInt(), Bitmap.Config.ARGB_8888)
                                Canvas(bmp).drawColor(Color.WHITE)
                                page.render(bmp, null, Matrix().apply { setScale(scale, scale) }, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                out += Ocr.recognize(ctx, bmp, lang)
                                bmp.recycle()
                            }
                        }
                    }
                }
                out
            }
            else -> {
                progress("Läser bilden …")
                val bmp = loadBitmap(ctx, uri)
                progress("Känner igen texten …")
                Ocr.recognize(ctx, bmp, lang).also { bmp.recycle() }
            }
        }
    }

    fun loadBitmap(ctx: Context, uri: Uri, maxSide: Int = 2400): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = Bitmap.Config.ARGB_8888 }
        val raw = ctx.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, opts) }
            ?: throw IllegalArgumentException("Kunde inte läsa bilden")
        val rotation = try {
            ctx.contentResolver.openInputStream(uri)!!.use {
                when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            }
        } catch (e: Exception) { 0f }
        val rotated = if (rotation == 0f) raw else
            Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, Matrix().apply { postRotate(rotation) }, true).also { if (it != raw) raw.recycle() }
        return if (rotated.config == Bitmap.Config.ARGB_8888) rotated else rotated.copy(Bitmap.Config.ARGB_8888, false)
    }
}
