package cat.tiquetsdecasa.ui

import android.app.Application
import android.content.ClipboardManager
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import cat.tiquetsdecasa.core.*
import cat.tiquetsdecasa.scan.Ocr
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Plantilles en preparació. Viu fora de la pantalla perquè girar el mòbil no faci perdre les correccions. */
class ImportViewModel(a: Application) : AndroidViewModel(a) {
    var text by mutableStateOf(""); var draft by mutableStateOf<TemplateImport.Draft?>(null); private set
    var busy by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null); private set

    fun reset() { text = ""; draft = null; error = null }
    fun read() = load { withContext(Dispatchers.Default) { TemplateImport.parseText(text) } }
    fun txt(uri: Uri) = load { withContext(Dispatchers.IO) {
        val b = (getApplication<Application>().contentResolver.openInputStream(uri) ?: error("No es pot obrir el fitxer")).use { i -> i.readNBytesCompat(MAX + 1) }
        check(b.size <= MAX) { "El fitxer és massa gran per ser una llista de compra" }
        TemplateImport.parseText(TemplateImport.decode(b))
    } }
    fun pdf(uri: Uri) = load { val pages = Ocr.pdfWords(getApplication(), uri); withContext(Dispatchers.Default) { TemplateImport.parse(pages.flatMap { PageLayout.lines(it) }) } }

    private fun load(f: suspend () -> TemplateImport.Draft) { viewModelScope.launch {
        busy = true; error = null; draft = null
        try { val d = f(); if (d.groups.isEmpty()) error = "No s'hi ha trobat cap producte. Podeu enganxar la llista com a text i provar-ho." else draft = d }
        catch (e: CancellationException) { throw e } catch (e: Exception) { error = e.localizedMessage ?: "No s'ha pogut llegir el fitxer" } catch (e: OutOfMemoryError) { error = "El fitxer és massa gran per a aquest dispositiu" } finally { busy = false }
    } }
    fun update(f: (TemplateImport.Draft) -> TemplateImport.Draft) { draft = draft?.let(f) }
    fun group(id: String, f: (TemplateImport.Group) -> TemplateImport.Group) = update { d -> d.copy(groups = d.groups.map { if (it.id == id) f(it) else it }) }

    private fun java.io.InputStream.readNBytesCompat(n: Int): ByteArray { val o = java.io.ByteArrayOutputStream(); val buf = ByteArray(8192); while (o.size() < n) { val k = read(buf, 0, minOf(buf.size, n - o.size())); if (k < 0) break; o.write(buf, 0, k) }; return o.toByteArray() }
    private companion object { const val MAX = 1_000_000 }
}
@Composable private fun importModel(): ImportViewModel = viewModel(viewModelStoreOwner = LocalContext.current as ComponentActivity)

@Composable fun CreateTemplateSheet(ui: Ui, onDismiss: () -> Unit) {
    val m = importModel(); var manual by remember { mutableStateOf(false) }
    val txt = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u -> if (u != null) { m.reset(); m.txt(u); ui.go("import") }; onDismiss() }
    val pdf = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u -> if (u != null) { m.reset(); m.pdf(u); ui.go("import") }; onDismiss() }
    if (manual) AskText("Nom de la plantilla", onDismiss = onDismiss) { n -> val t = Template(Ids.new(), n, (ui.s.templates.maxOfOrNull { it.sort } ?: 0) + 1); ui.vm.save(t); ui.go("template/${t.id}") }
    else ModalBottomSheet(onDismiss) { Column(Modifier.navigationBarsPadding().padding(bottom = 12.dp)) {
        Text("Crear plantilla", Modifier.padding(horizontal = 24.dp, vertical = 8.dp), style = MaterialTheme.typography.titleLarge)
        AddRow(Icons.Default.Edit, "Crear manualment") { manual = true }
        AddRow(Icons.Default.ContentPaste, "Enganxar una llista de text") { m.reset(); ui.go("import"); onDismiss() }
        AddRow(Icons.Default.Description, "Importar un fitxer TXT") { txt.launch(arrayOf("text/plain", "text/*", "application/octet-stream")) }
        AddRow(Icons.Default.PictureAsPdf, "Importar un PDF") { pdf.launch(arrayOf("application/pdf")) }
    } }
}

@Composable fun ImportScreen(ui: Ui) {
    val m = importModel(); val d = m.draft; var leave by remember { mutableStateOf(false) }
    BackHandler(d != null) { leave = true }
    if (leave) Confirm("Descartar les plantilles?", "Encara no s'han desat.", "Descartar", { leave = false }) { m.reset(); ui.back() }
    if (d != null) Review(ui, m, d) { leave = true }
    else Column {
        TopBar("Crear plantilla", { m.reset(); ui.back() })
        if (m.busy) Column(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) { CircularProgressIndicator(); Spacer(Modifier.height(12.dp)); Text("Llegint la llista…") }
        else ScreenColumn {
            m.error?.let { e -> item { AlertRow(e, 2) {} } }
            item { Hint("Una línia per producte. Si hi escriviu els dies (Dilluns, Dimarts…), es crearà una plantilla per a cada un.") }
            item { OutlinedTextField(m.text, { m.text = it }, Modifier.fillMaxWidth().heightIn(min = 240.dp), label = { Text("Llista") }, placeholder = { Text("Pit de pollastre 600 g\nOus 4 u\nLlet normal 350 ml") }) }
            item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ val c = ui.app.getSystemService(ClipboardManager::class.java).primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(ui.app)?.toString().orEmpty(); if (c.isBlank()) ui.vm.say("El porta-retalls és buit") else m.text = if (m.text.isBlank()) c else m.text + "\n" + c }) { Text("Enganxar") }
                Button({ m.read() }, Modifier.weight(1f), enabled = m.text.isNotBlank()) { Text("Continuar") }
            } }
        }
    }
}

@Composable private fun Review(ui: Ui, m: ImportViewModel, d: TemplateImport.Draft, onBack: () -> Unit) {
    var sel by remember { mutableStateOf(d.groups.first().id) }; val g = d.groups.firstOrNull { it.id == sel } ?: d.groups.first(); val many = d.groups.size > 1
    var edit by remember { mutableStateOf<TemplateImport.Item?>(null) }; var joinAsk by remember { mutableStateOf(false) }; var showIgnored by remember { mutableStateOf(false) }
    val ready = d.groups.filter { it.include && it.items.isNotEmpty() }; val doubts = g.items.count { it.doubt }
    Scaffold(topBar = { TopBar("Revisar abans de desar", onBack) }, contentWindowInsets = WindowInsets(0, 0, 0, 0), bottomBar = { Surface(shadowElevation = 6.dp) {
        Button({ ui.vm.save(TemplateImport.toEntities(ui.s, d.groups), if (ready.size == 1) "Plantilla desada" else "${ready.size} plantilles desades"); m.reset(); ui.back() }, Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp), enabled = ready.isNotEmpty() && ready.all { it.name.isNotBlank() }) { Text(if (ready.size == 1) "Desar la plantilla" else "Desar ${ready.size} plantilles") } } }) { pad ->
        ScreenColumn(Modifier.padding(pad)) {
            if (many) {
                item { Hint(if (d.byDay) "S'han trobat ${d.groups.size} dies. Cada dia serà una plantilla." else "S'han trobat ${d.groups.size} llistes."); ChoiceChips(d.groups, g, { (if (it.include) "" else "✕ ") + it.name }) { sel = it.id } }
                item { TextButton({ joinAsk = true }) { Text("Ajuntar-ho tot en una sola plantilla") } }
            }
            item(key = "head" + g.id) { SectionCard {
                Field(g.name, { n -> m.group(g.id) { it.copy(name = n) } }, "Nom de la plantilla", error = g.name.isBlank())
                if (many) SwitchRow("Desar aquesta plantilla", g.include) { v -> m.group(g.id) { it.copy(include = v) } }
                Hint("${g.items.size} productes" + if (doubts > 0) ", $doubts sense quantitat" else "", color = if (doubts > 0) LocalSignal.current.warn else MaterialTheme.colorScheme.onSurfaceVariant)
                g.items.count { !it.enabled }.let { if (it > 0) Hint("$it productes «per comprovar al rebost» queden desmarcats: no s'afegiran sols a la compra.") }
            } }
            g.items.groupBy { it.section }.toSortedMap(compareBy<String> { Sections.order(it) }.thenBy { it }).forEach { (sec, l) ->
                item(key = g.id + sec) { Text(sec, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary) }
                items(l, key = { it.id }) { i -> Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(i.enabled, { v -> m.group(g.id) { x -> x.copy(items = x.items.map { if (it.id == i.id) it.copy(enabled = v) else it }) } })
                    Column(Modifier.weight(1f).clickable(role = Role.Button, onClickLabel = "Corregir") { edit = i }.padding(vertical = 8.dp)) { Text(i.name); if (i.notes.isNotBlank() || i.doubt) Hint(if (i.doubt) "Sense quantitat: toqueu per indicar-la" else i.notes, color = if (i.doubt) LocalSignal.current.warn else MaterialTheme.colorScheme.onSurfaceVariant) }
                    Text(if (i.qty > 0) Units.format(i.qty, i.unit) else "—", style = MaterialTheme.typography.bodyMedium)
                    IconButton({ m.group(g.id) { x -> x.copy(items = x.items.filter { it.id != i.id }) } }) { Icon(Icons.Default.Close, "Treure ${i.name}") }
                } }
            }
            item { FilledTonalButton({ edit = TemplateImport.Item(Ids.new(), "", 0.0, MeasureUnit.U, "") }) { Icon(Icons.Default.Add, null); Text("Afegir un producte") } }
            if (d.ignored.isNotEmpty()) item { SectionCard("Línies no importades (${d.ignored.size})", action = { TextButton({ showIgnored = !showIgnored }) { Text(if (showIgnored) "Amagar" else "Veure") } }) {
                Hint("No semblen productes. Si n'hi ha cap que ho sigui, afegiu-lo a «${g.name}».")
                if (showIgnored) d.ignored.forEach { l -> Row(verticalAlignment = Alignment.CenterVertically) { Text(l, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall); IconButton({ edit = TemplateImport.Item(Ids.new(), l.take(60), 0.0, MeasureUnit.U, "") }) { Icon(Icons.Default.Add, "Afegir-la com a producte") } } }
            } }
        }
    }
    edit?.let { e -> val exists = g.items.any { it.id == e.id }
        TemplateItemDialog(ui, TemplateItem(e.id, "", e.name, e.section, e.qty, e.unit, e.notes), exists, { edit = null }, { m.group(g.id) { x -> x.copy(items = x.items.filter { it.id != e.id }) } }) { n ->
            val i = e.copy(name = n.name, qty = n.qty, unit = n.unit, section = n.section, notes = n.notes, doubt = false); m.group(g.id) { x -> x.copy(items = if (exists) x.items.map { if (it.id == i.id) i else it } else x.items + i) } } }
    if (joinAsk) AskText("Una sola plantilla", "Compra setmanal", onDismiss = { joinAsk = false }) { n -> m.update { x -> x.copy(groups = listOf(TemplateImport.joined(x.copy(groups = x.groups.filter { it.include }), n)), byDay = false) } }
}

/** Resultat de sumar diverses plantilles, abans de passar-lo a la compra. */
@Composable fun CombineSheet(ui: Ui, ids: List<String>, onDismiss: () -> Unit, onDone: () -> Unit) {
    val s = ui.s; val all = computed(s, ids) { Shopping.combineTemplates(s, ids) } ?: return; var off by remember { mutableStateOf(emptySet<String>()) }
    val chosen = all.map { it.item }.filter { it.id !in off }; val active = s.activeList; val waiting = active?.let { a -> s.itemsOf(a.id).size } ?: 0; val now = System.currentTimeMillis()
    fun done(l: List<Synced>, t: String) { ui.vm.save(l, t); onDone(); ShoppingFocus.showList = true }
    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(true)) { ScreenColumn(Modifier.navigationBarsPadding()) {
        item { Text("Llista combinada", style = MaterialTheme.typography.titleLarge); Hint("${chosen.size} productes de ${ids.mapNotNull { id -> s.templates.firstOrNull { it.id == id }?.name }.joinToString(" + ")}. Els coincidents ja estan sumats.") }
        if (all.isEmpty()) item { Empty("Aquestes plantilles no tenen cap producte seleccionat.") }
        if (all.any { it.mixed }) item { Hint("Alguns productes surten dues vegades perquè tenen unitats que no es poden sumar, com ara peces i grams.", color = LocalSignal.current.warn) }
        items(all, key = { it.item.id }) { c -> val i = c.item; Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Checkbox(i.id !in off, { v -> off = if (v) off - i.id else off + i.id }); Column(Modifier.weight(1f)) { Text(i.name); Hint(c.sources.joinToString(" + ")) }; Text(if (i.qty > 0) Units.format(i.qty, i.unit) else "—", fontWeight = FontWeight.SemiBold) } }
        item { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (active == null || waiting == 0) Button({ done(if (active == null) Shopping.startNew(s, chosen, ui.prefs.me, now) else Shopping.applyTemplate(s, active.id, chosen, Shopping.OnDuplicate.SUM, ui.prefs.me, now), "Llista de compra creada") }, Modifier.fillMaxWidth(), enabled = chosen.isNotEmpty()) { Text("Generar la llista de compra") }
            else {
                Hint("La compra actual té $waiting productes.")
                Button({ done(Shopping.applyTemplate(s, active.id, chosen, Shopping.OnDuplicate.SUM, ui.prefs.me, now), "Sumat a la compra actual") }, Modifier.fillMaxWidth(), enabled = chosen.isNotEmpty()) { Text("Sumar-ho a la compra actual") }
                OutlinedButton({ done(Shopping.startNew(s, chosen, ui.prefs.me, now), "Llista nova creada; l'anterior és a Compres anteriors") }, Modifier.fillMaxWidth(), enabled = chosen.isNotEmpty()) { Text("Crear una llista nova i arxivar l'actual") }
            }
        } }
    } }
}
