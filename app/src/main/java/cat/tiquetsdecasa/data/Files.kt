package cat.tiquetsdecasa.data

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.FileProvider
import cat.tiquetsdecasa.BuildConfig
import cat.tiquetsdecasa.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Fotografies, còpies de seguretat, exportacions i compartició. Tot és a l'emmagatzematge privat de l'aplicació. */
class Files(private val ctx: Context, private val prefs: Prefs, folder: File = ctx.filesDir) {
    val photos = File(folder, "photos").apply { mkdirs() }
    private val backups = File(folder, "backups").apply { mkdirs() }

    fun savePhoto(b: Bitmap): String {
        val name = Ids.new() + ".jpg"
        File(photos, name).outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 82, it) }
        return name
    }
    fun photo(name: String): File? = File(photos, File(name).name).takeIf { name.isNotBlank() && it.isFile }

    // ----- Còpies -----
    /** ZIP amb "dades.json" (format versionat) i, si existeixen, les fotografies. */
    suspend fun writeBackup(repo: Repo, out: OutputStream) = withContext(Dispatchers.IO) {
        val all = repo.everything(); val house = prefs.now().dataHouse
        ZipOutputStream(out).use { z ->
            z.putNextEntry(ZipEntry(DATA)); z.write(Backup.create(all, BuildConfig.VERSION_NAME, System.currentTimeMillis(), house).toByteArray()); z.closeEntry()
            val used = all.filter { !it.deleted }.mapNotNull { (it as? Expense)?.photo ?: (it as? Wish)?.photo }.flatMap { it.split(',') }.toSet()
            used.mapNotNull { photo(it) }.forEach { f -> z.putNextEntry(ZipEntry("photos/" + f.name)); f.inputStream().use { it.copyTo(z) }; z.closeEntry() }
        }
    }

    /** Còpia interna automàtica abans d'operacions que substitueixen o fusionen dades. En conserva les deu últimes. */
    suspend fun autoBackup(repo: Repo): File = withContext(Dispatchers.IO) {
        val f = File(backups, "auto-${System.currentTimeMillis()}.zip")
        val tmp = File(backups, f.name + ".tmp")
        tmp.outputStream().use { writeBackup(repo, it) }
        check(tmp.renameTo(f)) { "No s'ha pogut desar la còpia automàtica" }
        autoBackups().drop(10).forEach { it.delete() }
        f
    }
    fun autoBackups(): List<File> = backups.listFiles { f -> f.name.endsWith(".zip") }.orEmpty().sortedByDescending { it.name }

    class Loaded(val check: Backup.Check, internal val images: Map<String, ByteArray>)

    /** Llegeix i valida sense modificar res. Accepta el ZIP o només el JSON. */
    suspend fun readBackup(input: InputStream): Loaded = withContext(Dispatchers.IO) { parseBackup(input.use { it.readBytes() }) }
    private fun parseBackup(bytes: ByteArray): Loaded {
        if (bytes.size < 2 || bytes[0] != 'P'.code.toByte() || bytes[1] != 'K'.code.toByte()) return Loaded(Backup.validate(String(bytes)), emptyMap())
        var data: String? = null
        val images = HashMap<String, ByteArray>()
        val broken = runCatching {
            ZipInputStream(bytes.inputStream()).use { z ->
                while (true) {
                    val e = z.nextEntry ?: break
                    // Només el nom del fitxer: una còpia manipulada no pot escriure fora de la carpeta.
                    if (e.name == DATA) data = String(z.readBytes()) else if (e.name.startsWith("photos/") && !e.isDirectory) images[File(e.name).name] = z.readBytes()
                }
            }
        }.isFailure
        return Loaded(if (broken) Backup.Check.Invalid("El fitxer ZIP està malmès.") else data?.let { Backup.validate(it) } ?: Backup.Check.Invalid("El ZIP no conté cap còpia de Tiquets de casa."), images)
    }
    suspend fun restore(repo: Repo, l: Loaded) {
        val ok = l.check as? Backup.Check.Ok ?: error("Còpia no vàlida")
        val p = prefs.now()
        check(ok.house.isBlank() || p.houseId.isBlank() || ok.house == p.houseId) { OTHER_HOUSE }
        autoBackup(repo)
        l.images.forEach { (n, b) -> File(photos, n).writeBytes(b) }
        repo.restore(ok.entities)
        if (p.houseId.isBlank() && ok.house.isNotBlank()) prefs.update { it.copy(dataHouse = ok.house) }
    }

    /** Deixa el mòbil com acabat d'instal·lar. Cal haver fet abans una còpia. */
    suspend fun wipe(repo: Repo) = withContext(Dispatchers.IO) { repo.reset(); photos.listFiles().orEmpty().forEach { it.delete() } }

    // ----- Compartir -----
    suspend fun shareFile(name: String, mime: String, write: (OutputStream) -> Unit): Intent = withContext(Dispatchers.IO) {
        val dir = File(ctx.cacheDir, "shared").apply { mkdirs() }
        val f = File(dir, name)
        f.outputStream().use(write)
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
        chooser(Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = ClipData.newRawUri(name, uri) })
    }
    fun shareText(text: String): Intent = chooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text))
    /** WhatsApp si hi és; si no, el selector general. */
    fun shareWhatsApp(text: String): Intent {
        val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        val pkg = listOf("com.whatsapp", "com.whatsapp.w4b").firstOrNull { ctx.packageManager.getLaunchIntentForPackage(it) != null }
        return if (pkg != null) i.setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) else chooser(i)
    }
    private fun chooser(i: Intent) = Intent.createChooser(i, "Compartir").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
    fun open(uri: Uri): InputStream = ctx.contentResolver.openInputStream(uri) ?: error("No es pot obrir el fitxer")

    // ----- PDF -----
    fun pdf(rows: List<Export.ReportRow>, out: OutputStream) {
        val doc = PdfDocument()
        val w = 595; val h = 842; val margin = 44f
        var number = 0
        var page: PdfDocument.Page? = null
        var y = 0f
        fun paint(size: Float, bold: Boolean = false, color: Int = Color.rgb(33, 43, 41)) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = size; this.color = color; typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT }
        val small = paint(9f, color = Color.GRAY)
        fun canvas(space: Float): Canvas {
            val p = page
            if (p != null && y + space <= h - margin) return p.canvas
            if (p != null) doc.finishPage(p)
            number++
            val n = doc.startPage(PdfDocument.PageInfo.Builder(w, h, number).create())
            n.canvas.drawText("Tiquets de casa · pàgina $number", margin, h - 22f, small)
            page = n; y = margin
            return n.canvas
        }
        rows.forEach { r ->
            when (r.style) {
                0 -> { val c = canvas(60f); c.drawText(r.left, margin, y + 22, paint(22f, true, Color.rgb(0, 105, 92))); c.drawText(r.right, margin, y + 40, paint(12f)); y += 58 }
                1 -> { val c = canvas(56f); c.drawText(r.left, margin, y + 24, paint(13f, true, Color.rgb(0, 105, 92))); y += 32 }
                else -> {
                    val c = canvas(19f); val p = paint(11f); val rw = p.measureText(r.right)
                    c.drawText(TextUtils.ellipsize(r.left, p, w - 2 * margin - rw - 12, TextUtils.TruncateAt.END).toString(), margin, y + 12, p); c.drawText(r.right, w - margin - rw, y + 12, p); y += 19
                }
            }
        }
        if (page == null) canvas(1f)
        page?.let { doc.finishPage(it) }
        val b = ByteArrayOutputStream(); doc.writeTo(b); doc.close(); out.write(b.toByteArray())
    }

    fun listRows(s: Snapshot, l: ShoppingList): List<Export.ReportRow> = listOf(Export.ReportRow(0, l.name, Dates.format(java.time.LocalDate.now()))) +
        s.itemsOf(l.id).groupBy { it.section.ifBlank { "Altres" } }.toSortedMap(compareBy { Sections.order(it) }).flatMap { (sec, items) ->
            listOf(Export.ReportRow(1, sec)) + items.map { Export.ReportRow(2, (if (it.bought) "☑ " else "☐ ") + it.name + (if (it.notes.isNotBlank()) " (${it.notes})" else ""), Units.format(it.qty, it.unit)) }
        }

    companion object {
        private const val DATA = "dades.json"
        const val OTHER_HOUSE = "Aquesta còpia és d'una altra casa. Per no barrejar dades de dues famílies, desvinculeu primer aquest mòbil."
    }
}
