package cat.tiquetsdecasa.ui

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewModelScope
import cat.tiquetsdecasa.TiquetsApp
import cat.tiquetsdecasa.core.*
import cat.tiquetsdecasa.scan.Corner
import cat.tiquetsdecasa.scan.Ocr
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import kotlin.math.hypot

/** Flux d'escaneig: captura → retall → (més fotografies) → revisió. */
class ScanViewModel(a: Application) : AndroidViewModel(a) {
    private val app = a as TiquetsApp
    var cropping by mutableStateOf<Bitmap?>(null); private set
    var pages by mutableStateOf(emptyList<Pair<Bitmap?, List<TextRow>>>()); private set
    var draft by mutableStateOf<ReceiptDraft?>(null)
    var busy by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null)
    var camera by mutableStateOf(true)

    fun reset() { cropping = null; pages = emptyList(); draft = null; error = null; camera = true }
    private fun work(f: suspend () -> Unit) { viewModelScope.launch { busy = true; error = null; try { f() } catch (e: CancellationException) { throw e } catch (e: Exception) { error = e.localizedMessage ?: "No s'ha pogut llegir el fitxer" } catch (e: OutOfMemoryError) { error = "La imatge és massa gran per a aquest dispositiu" } finally { busy = false } } }

    fun open(uri: Uri, pdf: Boolean) { camera = false; work { if (pdf) { val r = Ocr.pdf(app, uri); pages = r.rows.mapIndexed { i, x -> (if (i == 0) r.firstPage else null) to x }; analyze() } else cropping = Ocr.load(app, uri) } }
    fun captured(b: Bitmap, degrees: Int) = work { cropping = withContext(Dispatchers.Default) { Ocr.rotate(b, degrees) } }
    fun rotate() { cropping?.let { b -> work { cropping = withContext(Dispatchers.Default) { Ocr.rotate(b, 90) } } } }
    fun discardCrop() { cropping = null; camera = true }

    fun accept(corners: List<Corner>, more: Boolean) { cropping?.let { b -> work {
        val w = withContext(Dispatchers.Default) { Ocr.warp(b, corners) }
        pages = pages + (w to Ocr.read(w)); cropping = null
        if (more) camera = true else analyze()
    } } }

    private suspend fun analyze() {
        val rows = Rows.merge(pages.map { it.second }); val s = app.repo.snapshot.filterNotNull().first(); val p = app.prefs.now()
        val parsed = ReceiptParser.parse(rows, s.stores, LocalDate.now())
        if (parsed.lines.isEmpty()) { error = "No s'han reconegut productes ni cap total. Proveu-ho amb més llum i el tiquet ben pla, o introduïu la despesa a mà."; pages = emptyList(); camera = true; return }
        draft = ReceiptBuilder.draft(s, parsed, LocalDate.now(), p.me); camera = false
    }

    /** Desa les fotografies només si l'usuari ho té activat. */
    suspend fun photos(keep: Boolean): String = if (!keep) "" else withContext(Dispatchers.IO) { pages.mapNotNull { it.first }.joinToString(",") { app.files.savePhoto(it) } }
}

@Composable fun ScanScreen(ui: Ui, vm: ScanViewModel) {
    val crop = vm.cropping; val draft = vm.draft; var leave by remember { mutableStateOf(false) }
    BackHandler(draft != null || vm.pages.isNotEmpty()) { leave = true }
    if (leave) Confirm("Descartar el tiquet?", "Encara no s'ha desat res.", "Descartar", { leave = false }) { vm.reset(); ui.back() }
    Column {
        when {
            draft != null -> ReceiptEditor(ui, draft, "Revisar el tiquet", { leave = true }, vm.pages.any { it.first != null }) { d, marks, keep -> ui.vm.work { val ph = vm.photos(keep); ui.vm.app.repo.save(ReceiptBuilder.build(ui.vm.snapshot.value ?: ui.s, d.copy(expense = d.expense.copy(photo = ph)), marks, ui.prefs.me)); ui.vm.say("Tiquet desat: ${Money.format(d.expense.totalCents)}"); ui.back(); vm.reset() } }
            crop != null -> CropView(crop, vm)
            vm.camera -> CameraView(ui, vm)
            else -> { TopBar("Tiquet", ui.back); if (vm.busy) Loading("Llegint el tiquet al dispositiu…") else vm.error?.let { Empty(it, Icons.Default.ErrorOutline, "Fer una fotografia") { vm.error = null; vm.camera = true } } }
        }
    }
}
@Composable private fun Loading(t: String) { Column(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) { CircularProgressIndicator(); Spacer(Modifier.height(12.dp)); Text(t) } }

@Composable private fun CameraView(ui: Ui, vm: ScanViewModel) {
    val ctx = LocalContext.current; val owner = LocalLifecycleOwner.current
    var ok by remember { mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok = it }
    LaunchedEffect(Unit) { if (!ok) ask.launch(Manifest.permission.CAMERA) }
    TopBar(if (vm.pages.isEmpty()) "Fotografiar tiquet" else "Part ${vm.pages.size + 1} del tiquet", ui.back)
    if (!ok) { Empty("Cal permís de càmera per fotografiar tiquets. També podeu importar una fotografia o un PDF.", Icons.Default.PhotoCamera, "Donar permís") { ask.launch(Manifest.permission.CAMERA) }; return }
    val capture = remember { ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY).build() }; val view = remember { PreviewView(ctx) }
    DisposableEffect(owner) {
        val f = ProcessCameraProvider.getInstance(ctx); var provider: ProcessCameraProvider? = null
        f.addListener({
            try { provider = f.get().also { it.unbindAll(); it.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, Preview.Builder().build().also { p -> p.setSurfaceProvider(view.surfaceProvider) }, capture) } } catch (e: Exception) { vm.error = "No s'ha pogut obrir la càmera: ${e.localizedMessage}" }
        }, ContextCompat.getMainExecutor(ctx))
        onDispose { provider?.unbindAll() }
    }
    Box(Modifier.fillMaxSize()) {
        AndroidView({ view }, Modifier.fillMaxSize())
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color.Black.copy(alpha = .55f)).navigationBarsPadding().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(vm.error ?: if (vm.pages.isEmpty()) "Tiquet pla, amb bona llum i sencer. Si és llarg, feu-ne diverses fotografies." else "Repetiu les últimes línies de la part anterior: s'uniran soles.", color = Color.White, textAlign = TextAlign.Center)
            if (vm.busy) CircularProgressIndicator(color = Color.White)
            else FloatingActionButton({
                capture.takePicture(ContextCompat.getMainExecutor(ctx), object : ImageCapture.OnImageCapturedCallback() {
                    override fun onCaptureSuccess(image: ImageProxy) { val d = image.imageInfo.rotationDegrees; val b = image.toBitmap(); image.close(); vm.captured(b, d) }
                    override fun onError(exception: ImageCaptureException) { vm.error = "No s'ha pogut fer la fotografia" }
                })
            }, Modifier.size(72.dp)) { Icon(Icons.Default.PhotoCamera, "Fer la fotografia") }
        }
    }
}

@Composable private fun ColumnScope.CropView(b: Bitmap, vm: ScanViewModel) {
    var c by remember(b) { mutableStateOf(listOf(Corner(.04f, .03f), Corner(.96f, .03f), Corner(.96f, .97f), Corner(.04f, .97f))) }
    val img = remember(b) { b.asImageBitmap() }; val line = MaterialTheme.colorScheme.primary
    TopBar("Ajustar les vores", { vm.discardCrop() }) { IconButton({ vm.rotate() }) { Icon(Icons.AutoMirrored.Filled.RotateRight, "Girar 90 graus") } }
    Hint("Arrossegueu les quatre cantonades fins a les del tiquet. Es corregirà la perspectiva.", Modifier.padding(horizontal = 16.dp))
    Box(Modifier.weight(1f).fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.aspectRatio(b.width / b.height.toFloat(), matchHeightConstraintsFirst = b.height > b.width)) {
            Image(img, "Fotografia del tiquet", Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
            var active by remember { mutableIntStateOf(-1) }
            Canvas(Modifier.fillMaxSize().semantics { contentDescription = "Cantonades de retall" }.pointerInput(b) {
                detectDragGestures(onDragStart = { p -> active = c.indices.minBy { i -> hypot(c[i].x * size.width - p.x, c[i].y * size.height - p.y) } }, onDragEnd = { active = -1 }) { ch, d ->
                    ch.consume(); if (active >= 0) c = c.mapIndexed { i, k -> if (i == active) Corner((k.x + d.x / size.width).coerceIn(0f, 1f), (k.y + d.y / size.height).coerceIn(0f, 1f)) else k }
                }
            }) {
                val p = c.map { Offset(it.x * size.width, it.y * size.height) }
                drawPath(Path().apply { moveTo(p[0].x, p[0].y); p.drop(1).forEach { lineTo(it.x, it.y) }; close() }, line, style = Stroke(3.dp.toPx())); p.forEach { drawCircle(Color.White, 13.dp.toPx(), it); drawCircle(line, 10.dp.toPx(), it) }
            }
        }
    }
    vm.error?.let { Text(it, Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.error) }
    if (vm.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    Row(Modifier.navigationBarsPadding().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton({ vm.accept(c, true) }, Modifier.weight(1f), enabled = !vm.busy) { Text("Falta un tros") }; Button({ vm.accept(c, false) }, Modifier.weight(1f), enabled = !vm.busy) { Text("Llegir el tiquet") }
    }
}

/** Edita un tiquet ja desat amb la mateixa pantalla de revisió. */
@Composable fun EditReceiptScreen(ui: Ui, id: String) {
    val s = ui.s; val e = remember { s.expenseById[id] }
    if (e == null) { Column { TopBar("Tiquet", ui.back); Empty("Aquest tiquet s'ha eliminat.") }; return }
    val d = remember { ReceiptDraft(e, s.linesByExpense[id].orEmpty().filter { it.kind != LineKind.ADJUSTMENT }.sortedBy { it.sort }.map { DraftLine(it, it.name) }, "", e.totalCents, emptyList()) }
    ReceiptEditor(ui, d, "Editar el tiquet", ui.back, false) { x, _, _ ->
        val learned = ReceiptBuilder.build(ui.s, x, emptySet(), null).filter { it is ClassRule || it is Product || it is ProductAlias || it is ProductFormat }
        val built = ReceiptBuilder.build(ui.s, x, emptySet(), null).filterIsInstance<ExpenseLine>()
        ui.vm.save(learned + ExpenseOps.replaceLines(ui.s, x.expense, built), "Tiquet actualitzat"); ui.back()
    }
}

@Composable internal fun ReceiptEditor(ui: Ui, draft: ReceiptDraft, title: String, onBack: () -> Unit, hasPhoto: Boolean, onSave: (ReceiptDraft, Set<String>, Boolean) -> Unit) {
    val s = ui.s; val sig = LocalSignal.current; val isNew = s.expenseById[draft.expense.id] == null
    var e by remember { mutableStateOf(draft.expense) }; var lines by remember { mutableStateOf(draft.lines) }; var total by remember { mutableStateOf(Money.input(draft.expense.totalCents)) }; var typed by remember { mutableStateOf(false) }; var dated by remember { mutableStateOf(draft.dateFound) }
    val marks = remember { mutableStateMapOf<String, Boolean>().apply { draft.lines.forEach { l -> l.matchedItemId?.let { put(it, true) } } } }
    var edit by remember { mutableStateOf<DraftLine?>(null) }; var keep by remember { mutableStateOf(ui.prefs.keepPhotos) }; var askDup by remember { mutableStateOf(false) }; var askDiff by remember { mutableStateOf(false) }
    val tc = Money.parse(total); val sum = lines.sumOf { it.line.cents }; val diff = (tc ?: sum) - sum; val dup = tc?.let { Ledger.duplicatesOf(e.copy(totalCents = it), s.expenses) }.orEmpty(); val low = lines.count { it.line.lowConfidence }
    /** Qualsevol canvi o confirmació de línies passa per aquí: el total segueix les línies revisades. */
    fun reviewed(l: List<DraftLine>) { lines = l; draft.totalAfterReview(l, Money.parse(total), typed)?.let { if (it != Money.parse(total)) total = Money.input(it) } }
    fun useSum() { total = Money.input(sum); typed = true }
    fun finish(dupOk: Boolean) = onSave(draft.copy(expense = e.copy(totalCents = tc!!, duplicateOk = e.duplicateOk || dupOk, kind = if (e.kind == ExpenseKind.RECEIPT && tc < 0) ExpenseKind.REFUND else e.kind), lines = lines.mapIndexed { i, l -> l.copy(line = l.line.copy(sort = i)) }), marks.filterValues { it }.keys.toSet(), keep && hasPhoto)
    fun trySave() { if (diff != 0L) askDiff = true else if (dup.isNotEmpty() && !e.duplicateOk) askDup = true else finish(false) }

    Scaffold(topBar = { TopBar(title, onBack) }, contentWindowInsets = WindowInsets(0, 0, 0, 0), bottomBar = { Surface(shadowElevation = 6.dp) { Column(Modifier.navigationBarsPadding().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (diff == 0L) "Les línies quadren amb el total" else "Diferència de ${Money.format(diff)} entre línies i total", Modifier.weight(1f), color = if (diff == 0L) sig.good else sig.bad, style = MaterialTheme.typography.bodyMedium)
            if (diff != 0L) TextButton({ useSum() }) { Text("Usar ${Money.format(sum)}") }
        }
        Button({ trySave() }, Modifier.fillMaxWidth(), enabled = tc != null && lines.isNotEmpty() && !ui.vm.busy) { Text("Desar ${tc?.let { Money.format(it) } ?: ""}") } } } }) { pad ->
        ScreenColumn(Modifier.padding(pad)) {
            if (isNew) {
                // Els avisos es calculen a cada moment: desapareixen quan el problema està resolt.
                val warnings = buildList {
                    if (e.storeId == null) add("No s'ha reconegut l'establiment. Trieu-lo aquí sota.")
                    if (!dated) add("No s'ha trobat la data. S'ha posat la d'avui.")
                    if (draft.total == null && !typed) add("No s'ha trobat el total: s'ha posat la suma de les línies.")
                    if (diff != 0L) add("Les línies sumen ${Money.format(sum)} i el total és ${Money.format(tc ?: 0)}: hi ha ${Money.format(kotlin.math.abs(diff))} de diferència." + if (draft.totalSure) " El total surt confirmat al tiquet: deu faltar o sobrar alguna línia." else "")
                }
                warnings.forEach { w -> item { AlertRow(w, 2) {} } }
                if (low > 0) item { SectionCard { Text("$low línies per comprovar", fontWeight = FontWeight.SemiBold); Hint("Són les marcades amb ⚠. Compareu-les amb el tiquet i toqueu les que calgui corregir."); FilledTonalButton({ reviewed(lines.map { it.copy(line = it.line.copy(lowConfidence = false)) }) }) { Text("Ja les he comprovat totes") } } }
                 if (draft.parser.isNotBlank()) item { Hint("Lector: ${draft.parser}. Comproveu les dades abans de desar.") } }
            if (dup.isNotEmpty() && !e.duplicateOk) item { AlertRow("Ja hi ha un tiquet amb la mateixa data i import: ${Export.title(s, dup[0])}.", 3) { ui.go("expense/${dup[0].id}") } }
            item { SectionCard {
                StorePicker(ui, e.storeId) { e = e.copy(storeId = it) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { DateField("Data", LocalDate.ofEpochDay(e.date), Modifier.weight(1.4f)) { if (it != null) { e = e.copy(date = it.toEpochDay()); dated = true } }; TimeField(e.minute, Modifier.weight(1f)) { e = e.copy(minute = it) } }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Field(total, { total = it; typed = true }, "Total", Modifier.weight(1f), true, tc == null, suffix = "€"); Picker("Qui ha pagat", s.personById[e.payerId], s.persons.filter { it.payer && !it.archived }.sortedBy { it.sort }, { it.name }, Modifier.weight(1f), "Sense indicar") { e = e.copy(payerId = it?.id) } }
                val read = draft.total
                if (isNew && read != null && tc != read) Row(verticalAlignment = Alignment.CenterVertically) { Hint("Total llegit al tiquet: ${Money.format(read)}", Modifier.weight(1f)); TextButton({ total = Money.input(read); typed = true }) { Text("Recuperar-lo") } }
                Picker("Per a qui", s.personById[e.beneficiaryId], s.persons.filter { it.beneficiary && !it.archived }.sortedBy { it.sort }, { it.name }, none = "Sense indicar") { e = e.copy(beneficiaryId = it?.id) }
                Hint("Planificació"); ChoiceChips(Planning.entries, e.planning, { it.label }) { e = e.copy(planning = it, planningConfirmed = it != Planning.NONE) }
            } }
            item { Row(verticalAlignment = Alignment.CenterVertically) { Text("Línies (${lines.size})", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium); if (low > 0) Hint("$low per revisar", color = sig.warn) } }
            items(lines, key = { it.line.id }) { d -> val l = d.line
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) { Column(Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Editar la línia") { edit = d }.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) { if (l.lowConfidence) Icon(Icons.Default.Warning, "Baixa confiança", Modifier.size(18.dp).padding(end = 4.dp), tint = sig.warn); Text(l.name, Modifier.weight(1f)); Text(Money.format(l.cents), fontWeight = FontWeight.SemiBold, color = if (l.cents < 0) sig.good else Color.Unspecified) }
                    Hint(if (l.kind == LineKind.DISCOUNT) "Descompte" + (lines.firstOrNull { it.line.id == l.discountFor }?.let { " de ${it.line.name}" } ?: " de tot el tiquet") else listOfNotNull(if (l.qty != 1.0 || l.unit != MeasureUnit.U) Units.format(l.qty, l.unit) else null, l.netQty?.let { q -> l.netUnit?.let { Units.format(q, it) } }, s.categoryName(l.categoryId), l.subcategoryId?.let { s.categoryName(it) }, "fora de la llista".takeIf { l.offList }).joinToString(" · "))
                    d.matchedItemId?.let { id -> s.items.firstOrNull { it.id == id }?.let { i -> Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(marks[id] == true, { marks[id] = it }); Hint("Marcar «${i.name}» com a comprat a la llista") } } }
                } } }
            item { Chips {
                AssistChip({ edit = DraftLine(ExpenseLine(Ids.new(), e.id, categoryId = s.storeById[e.storeId]?.categoryId ?: Ledger.OTHER), "") }, { Text("Afegir producte") }, leadingIcon = { Icon(Icons.Default.Add, null) })
                AssistChip({ edit = DraftLine(ExpenseLine(Ids.new(), e.id, kind = LineKind.DISCOUNT, name = "Descompte"), "") }, { Text("Afegir descompte") }) } }
            item { Field(e.notes, { e = e.copy(notes = it) }, "Notes", single = false); SwitchRow("Puntual i extraordinària", e.extraordinary, "No s'extrapola a la previsió del mes.") { e = e.copy(extraordinary = it) }; if (hasPhoto) SwitchRow("Desar la fotografia original", keep, "Es queda en aquest mòbil; no se sincronitza.") { keep = it } }
        }
    }
    edit?.let { d -> LineDialog(ui, d, lines, { edit = null }, { reviewed(lines.filter { it.line.id != d.line.id }.map { if (it.line.discountFor == d.line.id) it.copy(line = it.line.copy(discountFor = null)) else it }); edit = null }) { n -> reviewed(if (lines.any { it.line.id == n.line.id }) lines.map { if (it.line.id == n.line.id) n else it } else lines + n); edit = null } }
    if (askDiff) AlertDialog({ askDiff = false }, title = { Text("Les línies no quadren") }, text = { Text("Hi ha ${Money.format(diff)} de diferència. Podeu desar-ho amb una línia d'ajust, usar la suma de les línies com a total o continuar revisant.") },
        confirmButton = { TextButton({ askDiff = false; if (dup.isNotEmpty() && !e.duplicateOk) askDup = true else finish(false) }) { Text("Desar amb ajust") } }, dismissButton = { Row { TextButton({ askDiff = false }) { Text("Revisar") }; TextButton({ useSum(); askDiff = false }) { Text("Usar la suma") } } })
    if (askDup) AlertDialog({ askDup = false }, title = { Text("Possible duplicat") }, text = { Text("Ja teniu una despesa del mateix dia i import. Si és la mateixa compra, no la deseu: es comptaria dues vegades.") }, confirmButton = { TextButton({ askDup = false; finish(true) }) { Text("És una altra compra") } }, dismissButton = { TextButton({ askDup = false }) { Text("Cancel·lar") } })
}

@Composable private fun LineDialog(ui: Ui, d: DraftLine, all: List<DraftLine>, onDismiss: () -> Unit, onDelete: () -> Unit, onSave: (DraftLine) -> Unit) {
    val s = ui.s; var l by remember { mutableStateOf(d.line) }; var c by remember { mutableStateOf(if (d.line.cents == 0L) "" else Money.input(d.line.cents)) }; var q by remember { mutableStateOf(Units.qty(d.line.qty)) }; var nq by remember { mutableStateOf(d.line.netQty?.let { Units.qty(it) } ?: "") }
    val cents = Money.parse(c); val qty = Units.parseQty(q); val net = Units.parseQty(nq); val disc = l.kind == LineKind.DISCOUNT; val people = s.persons.filter { !it.archived }.sortedBy { it.sort }
    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(true)) {
        ScreenColumn(Modifier.navigationBarsPadding()) {
            item { Field(l.name, { l = l.copy(name = it) }, if (disc) "Descompte" else "Producte") }
            item { Field(c, { c = it }, "Import", number = true, error = c.isNotBlank() && cents == null, suffix = "€") }
            if (disc) item { Picker("S'aplica a", all.firstOrNull { it.line.id == l.discountFor }, all.filter { it.line.kind == LineKind.PRODUCT }, { it.line.name }, none = "Tot el tiquet") { l = l.copy(discountFor = it?.line?.id) } }
            else {
                item { Hint("Una devolució s'escriu amb import negatiu.") }
                item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Field(q, { q = it }, "Quantitat", Modifier.weight(1f), true, (qty ?: 0.0) <= 0); Picker("Unitat", l.unit, MeasureUnit.entries, { it.label }, Modifier.weight(1f)) { l = l.copy(unit = it ?: l.unit) } } }
                if (l.unit.dim == Dim.COUNT || l.unit.dim == Dim.CONTAINER) item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Field(nq, { nq = it }, "Contingut de l'envàs", Modifier.weight(1f), true); Picker("Unitat", l.netUnit ?: MeasureUnit.G, listOf(MeasureUnit.G, MeasureUnit.KG, MeasureUnit.ML, MeasureUnit.L, MeasureUnit.U), { it.label }, Modifier.weight(1f)) { l = l.copy(netUnit = it) } }; Hint("Cal per comparar el preu per kg o litre.") }
                item { CategoryPicker(ui, l.categoryId, l.subcategoryId) { a, b -> l = l.copy(categoryId = a, subcategoryId = b) } }
                item { Picker("Producte del catàleg", s.productById[l.productId], s.products.sortedBy { TextMatch.fold(it.name) }, { it.name }, none = "Automàtic", onAdd = { n -> val p = Product(Seeds.productId(n), n, section = Sections.guess(n), categoryId = l.categoryId, subcategoryId = l.subcategoryId); if (p.id !in s.productById) ui.vm.save(p); l = l.copy(productId = p.id) }) { l = l.copy(productId = it?.id) } }
                item { Hint("Era necessari?"); ChoiceChips(Necessity.entries, l.necessity, { it.label }) { l = l.copy(necessity = it, necessityConfirmed = it != Necessity.NONE) } }
                item { Picker("Per a qui (si és diferent)", s.personById[l.beneficiaryId], people.filter { it.beneficiary }, { it.name }, none = "Com tot el tiquet") { l = l.copy(beneficiaryId = it?.id) } }
                if (s.category(l.categoryId)?.id == "cat_mascotes") item { Chips { people.filter { it.kind == PersonKind.PET }.forEach { p -> val cur = l.petIds.split(',').filter { it.isNotBlank() }; FilterChip(p.id in cur, { l = l.copy(petIds = (if (p.id in cur) cur - p.id else cur + p.id).joinToString(",")) }, { Text(p.name) }) } } }
                if (s.category(l.categoryId)?.id == "cat_regals") item { Picker("Destinatari del regal", s.personById[l.gifteeId], people.filter { it.kind != PersonKind.THING }, { it.name }, none = "Sense indicar") { l = l.copy(gifteeId = it?.id) } }
                item { SwitchRow("No era a la llista", l.offList) { l = l.copy(offList = it) } }
            }
            item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { OutlinedButton(onDelete) { Text("Treure") }; Button({
                val changed = l.categoryId != d.line.categoryId || l.subcategoryId != d.line.subcategoryId || l.productId != d.line.productId || l.necessity != d.line.necessity
                onSave(d.copy(line = l.copy(name = l.name.trim(), cents = if (disc) -kotlin.math.abs(cents!!) else cents!!, qty = qty ?: 1.0, netQty = net?.takeIf { it > 0 }, netUnit = if ((net ?: 0.0) > 0) l.netUnit ?: MeasureUnit.G else null, lowConfidence = false), original = d.original.ifBlank { l.name }, categoryGuessed = d.categoryGuessed && !changed))
            }, Modifier.weight(1f), enabled = cents != null && cents != 0L && l.name.isNotBlank() && (qty ?: 0.0) > 0) { Text("D'acord") } } }
        }
    }
}
