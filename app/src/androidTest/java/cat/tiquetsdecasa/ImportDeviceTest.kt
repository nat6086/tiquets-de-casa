package cat.tiquetsdecasa

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cat.tiquetsdecasa.core.*
import cat.tiquetsdecasa.scan.Ocr
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.test.*

/** Lectura real de PDF al dispositiu: amb text (PDFBox) i escanejat (OCR). El document és inventat, amb dues columnes i un dia per pàgina. */
@RunWith(AndroidJUnit4::class)
class ImportDeviceTest {
    private val inst = InstrumentationRegistry.getInstrumentation(); private val ctx = inst.targetContext
    private val pdf = File(ctx.cacheDir, "dies.pdf").apply { inst.context.assets.open("dies.pdf").use { i -> outputStream().use { i.copyTo(it) } } }
    private fun read(f: File) = runBlocking { TemplateImport.parse(Ocr.pdfWords(ctx, Uri.fromFile(f)).flatMap { PageLayout.lines(it) }) }
    private fun TemplateImport.Group.show() = items.filter { it.enabled }.map { it.name + " " + Units.format(it.qty, it.unit) }

    @Test fun pdfAmbTextPerDies() {
        val d = read(pdf); assertTrue(d.byDay); assertEquals(listOf("Dilluns", "Dimarts"), d.groups.map { it.name })
        assertEquals(listOf("Patates 500 g", "Bròquil 400 g", "Pit de pollastre 600 g", "Ous 4 u", "Mató 150 g", "Llet normal 350 ml", "Llet d'ametlles sense sucre 100 ml", "Suc de poma 2 u"), d.groups[0].show())
        assertEquals(listOf("Patates 250 g", "Enciam 30 g", "Pit de pollastre 0,5 kg", "Ous 2 u", "Nata per cuinar al 20% 80 ml", "Llet normal 1 L"), d.groups[1].show())
        assertEquals(listOf("Sal", "Pebre", "Canyella"), d.groups[0].items.filter { !it.enabled }.map { it.name }); assertEquals("Lactis i formatges", d.groups[0].items.first { it.name == "Mató" }.section)
    }

    @Test fun pdfEscanejat() {
        // Cada pàgina es converteix en imatge: el PDF nou no té cap text.
        val scan = File(ctx.cacheDir, "scan.pdf"); val doc = PdfDocument()
        PdfRenderer(ParcelFileDescriptor.open(pdf, ParcelFileDescriptor.MODE_READ_ONLY)).use { r -> repeat(r.pageCount) { i -> r.openPage(i).use { p ->
            val b = Bitmap.createBitmap(p.width * 3, p.height * 3, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }; p.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            val o = doc.startPage(PdfDocument.PageInfo.Builder(p.width, p.height, i + 1).create()); o.canvas.scale(1 / 3f, 1 / 3f); o.canvas.drawBitmap(b, 0f, 0f, null); doc.finishPage(o)
        } } }
        scan.outputStream().use { doc.writeTo(it) }; doc.close()
        val d = read(scan); println("OCR: " + d.groups.map { g -> g.name to g.show() } + " ignorat " + d.ignored)
        assertEquals(listOf("Dilluns", "Dimarts"), d.groups.map { it.name }, d.toString())
        val expected = read(pdf); expected.groups.zip(d.groups).forEach { (e, g) -> val ok = e.items.filter { it.enabled }.count { x -> g.items.any { TextMatch.key(it.name) == TextMatch.key(x.name) && it.qty == x.qty && it.unit == x.unit } }; assertTrue(ok >= e.show().size - 2, "${e.name}: ${g.show()}") }
    }
}
