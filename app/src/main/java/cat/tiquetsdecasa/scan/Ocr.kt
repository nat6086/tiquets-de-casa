package cat.tiquetsdecasa.scan

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.pdf.PdfRenderer
import android.media.ExifInterface
import android.net.Uri
import cat.tiquetsdecasa.core.OcrWord
import cat.tiquetsdecasa.core.Rows
import cat.tiquetsdecasa.core.TextRow
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.hypot
import kotlin.math.max

suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { c ->
    addOnCompleteListener { t ->
        val e = t.exception
        if (e != null) c.resumeWithException(e) else if (t.isCanceled) c.cancel() else @Suppress("UNCHECKED_CAST") c.resume(t.result as T)
    }
}

/** Cantonada normalitzada (0..1) sobre la fotografia. */
data class Corner(val x: Float, val y: Float)

/** OCR local amb el model llatí integrat a l'APK: cap imatge surt del dispositiu. */
object Ocr {
    suspend fun read(b: Bitmap): List<TextRow> { val w = words(b); return withContext(Dispatchers.Default) { Rows.build(w) } }

    private suspend fun words(b: Bitmap): List<OcrWord> {
        val client = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            val text = client.process(InputImage.fromBitmap(b, 0)).await()
            return text.textBlocks.flatMap { it.lines }.flatMap { it.elements }.mapNotNull { e -> e.boundingBox?.let { r -> OcrWord(e.text, r.left, r.top, r.right, r.bottom, e.confidence) } }
        } finally { client.close() }
    }

    /** Paraules de cada pàgina amb la seva posició: el text propi del PDF o, si és escanejat, el reconegut a la imatge. */
    suspend fun pdfWords(ctx: Context, uri: Uri): List<List<OcrWord>> = withContext(Dispatchers.IO) {
        val direct = runCatching {
            PDFBoxResourceLoader.init(ctx)
            (ctx.contentResolver.openInputStream(uri) ?: error("No es pot obrir el PDF")).use { i -> PDDocument.load(i).use { d -> WordStripper().read(d) } }
        }.getOrDefault(emptyList())
        if (direct.sumOf { p -> p.sumOf { w -> w.text.count { it.isLetterOrDigit() } } } >= 40) direct else render(ctx, uri, 15).map { words(it) }
    }

    private class WordStripper : PDFTextStripper() {
        private val pages = sortedMapOf<Int, MutableList<OcrWord>>()
        init { sortByPosition = true }
        fun read(d: PDDocument): List<List<OcrWord>> { getText(d); return pages.values.toList() }
        override fun writeString(text: String, positions: List<TextPosition>) {
            val word = mutableListOf<TextPosition>()
            fun flush() {
                val t = word.joinToString("") { it.unicode.orEmpty() }.trim()
                if (t.isNotEmpty()) {
                    // L'alçada surt de la mida de lletra, no del dibuix: així "·" i "g" són a la mateixa fila.
                    val f = word.maxOf { it.fontSizeInPt }.takeIf { it > 0f } ?: 10f; val y = word.first().yDirAdj
                    pages.getOrPut(currentPageNo) { mutableListOf() } += OcrWord(t, (word.first().xDirAdj * 10).toInt(), ((y - f * .75f) * 10).toInt(), ((word.last().xDirAdj + word.last().widthDirAdj) * 10).toInt(), ((y + f * .2f) * 10).toInt())
                }
                word.clear()
            }
            positions.forEach { if (it.unicode.isNullOrBlank()) flush() else word += it }; flush()
        }
    }

    /** Llegeix respectant l'orientació EXIF i limitant la mida per no esgotar la memòria. */
    suspend fun load(ctx: Context, uri: Uri, maxSide: Int = 3000): Bitmap = withContext(Dispatchers.IO) {
        fun open() = ctx.contentResolver.openInputStream(uri) ?: error("No es pot obrir la imatge")
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open().use { BitmapFactory.decodeStream(it, null, o) }
        require(o.outWidth > 0) { "El fitxer no és una imatge vàlida" }
        val opt = BitmapFactory.Options().apply { inSampleSize = 1; while (max(o.outWidth, o.outHeight) / (inSampleSize * 2) >= maxSide) inSampleSize *= 2 }
        val b = open().use { BitmapFactory.decodeStream(it, null, opt) } ?: error("No es pot llegir la imatge")
        val deg = when (open().use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) }) { ExifInterface.ORIENTATION_ROTATE_90 -> 90; ExifInterface.ORIENTATION_ROTATE_180 -> 180; ExifInterface.ORIENTATION_ROTATE_270 -> 270; else -> 0 }
        rotate(b, deg)
    }

    fun rotate(b: Bitmap, degrees: Int): Bitmap = if (degrees % 360 == 0) b else Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(degrees.toFloat()) }, true)

    /** Retalla i corregeix la perspectiva: les quatre cantonades (dalt-esq., dalt-dreta, baix-dreta, baix-esq.) passen a ser un rectangle. */
    fun warp(b: Bitmap, c: List<Corner>): Bitmap {
        val p = c.map { it.x.coerceIn(0f, 1f) * b.width to it.y.coerceIn(0f, 1f) * b.height }
        fun d(i: Int, j: Int) = hypot(p[i].first - p[j].first, p[i].second - p[j].second)
        val w = max(d(0, 1), d(3, 2)).toInt().coerceIn(32, 4000); val h = max(d(0, 3), d(1, 2)).toInt().coerceIn(32, 6000)
        val m = Matrix()
        val ok = m.setPolyToPoly(p.flatMap { listOf(it.first, it.second) }.toFloatArray(), 0, floatArrayOf(0f, 0f, w.toFloat(), 0f, w.toFloat(), h.toFloat(), 0f, h.toFloat()), 0, 4)
        if (!ok) return b
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { out -> Canvas(out).apply { drawColor(Color.WHITE); drawBitmap(b, m, Paint(Paint.FILTER_BITMAP_FLAG)) } }
    }

    data class PdfPages(val rows: List<List<TextRow>>, val firstPage: Bitmap?, /** true si ha calgut reconèixer la imatge. */ val scanned: Boolean)

    /** Primer prova el text propi del PDF; si no en té, en reconeix les pàgines com a imatges. */
    suspend fun pdf(ctx: Context, uri: Uri): PdfPages = withContext(Dispatchers.IO) {
        val direct = runCatching {
            PDFBoxResourceLoader.init(ctx)
            (ctx.contentResolver.openInputStream(uri) ?: error("No es pot obrir el PDF")).use { i ->
                PDDocument.load(i).use { d -> PDFTextStripper().apply { sortByPosition = true }.getText(d) }
            }
        }.getOrDefault("")
        val text = direct.lines().filter { it.isNotBlank() }.map { TextRow(it.trim()) }
        val useText = text.sumOf { r -> r.text.count { it.isLetterOrDigit() } } >= 40
        val images = render(ctx, uri, if (useText) 1 else 15)
        if (useText) PdfPages(listOf(text), images.firstOrNull(), false) else PdfPages(images.map { read(it) }, images.firstOrNull(), true)
    }

    private fun render(ctx: Context, uri: Uri, maxPages: Int): List<Bitmap> = (ctx.contentResolver.openFileDescriptor(uri, "r") ?: error("No es pot obrir el PDF")).use { fd ->
        PdfRenderer(fd).use { r ->
            (0 until minOf(r.pageCount, maxPages)).map { i ->
                r.openPage(i).use { p ->
                    val k = (2200f / max(p.width, p.height)).coerceIn(1f, 4f)
                    Bitmap.createBitmap((p.width * k).toInt(), (p.height * k).toInt(), Bitmap.Config.ARGB_8888).also { it.eraseColor(Color.WHITE); p.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY) }
                }
            }
        }
    }
}
