package cat.tiquetsdecasa.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cat.tiquetsdecasa.core.*
import cat.tiquetsdecasa.scan.Ocr
import java.time.LocalDate

// ---------- Plantilles ----------
@Composable fun TemplatesTab(ui: Ui) {
    val s = ui.s; var create by remember { mutableStateOf(false) }; var picking by remember { mutableStateOf(false) }; var combine by remember { mutableStateOf<List<String>?>(null) }
    var picked by remember { mutableStateOf(emptyList<String>()) }; val chosen = picked.filter { id -> s.templates.any { it.id == id } }
    Column(Modifier.fillMaxSize()) {
    ScreenColumn(Modifier.weight(1f)) {
        item { Chips {
            FilledTonalButton({ create = true }) { Icon(Icons.Default.Add, null); Text("Crear plantilla") }
            if (s.templates.size > 1) OutlinedButton({ picking = !picking; picked = emptyList() }) { Text(if (picking) "Cancel·lar la selecció" else "Combinar plantilles") }
        } }
        if (picking) item { Hint("Trieu les plantilles, per exemple dilluns i dimarts. Se sumaran en una sola llista, sense repetits.") }
        items(s.templates.sortedBy { it.sort }, key = { it.id }) { t ->
            val items = s.templateItems.filter { it.templateId == t.id }; val on = t.id in chosen; var menu by remember { mutableStateOf(false) }
            fun toggle() { picked = if (on) chosen - t.id else chosen + t.id }
            SectionCard { Row(Modifier.fillMaxWidth().clickable(role = if (picking) Role.Checkbox else Role.Button) { if (picking) toggle() else ui.go("template/${t.id}") }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                if (picking) Checkbox(on, { toggle() })
                Column(Modifier.weight(1f)) { Text(t.name, fontWeight = FontWeight.SemiBold); Hint("${items.size} productes") }
                if (!picking) Box {
                    IconButton({ menu = true }) { Icon(Icons.Default.MoreVert, "Opcions de ${t.name}") }
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem({ Text("Editar") }, { menu = false; ui.go("template/${t.id}") })
                        DropdownMenuItem({ Text("Duplicar") }, { menu = false; ui.vm.save(Shopping.duplicate(s, t), "Plantilla duplicada") })
                        DropdownMenuItem({ Text("Eliminar") }, { menu = false; ui.vm.save(listOf<Synced>(t.copy(deleted = true)) + items.map { it.copy(deleted = true) }, "«${t.name}» eliminada") })
                    }
                }
            } }
        }
    }
    if (picking) Surface(shadowElevation = 6.dp) { Button({ combine = chosen }, Modifier.fillMaxWidth().padding(16.dp, 10.dp), enabled = chosen.isNotEmpty()) { Text(if (chosen.isEmpty()) "Trieu almenys una plantilla" else "Generar la llista (${chosen.size})") } }
    }
    if (create) CreateTemplateSheet(ui) { create = false }
    combine?.let { ids -> CombineSheet(ui, ids, { combine = null }) { combine = null; picking = false; picked = emptyList() } }
}

@Composable fun TemplateScreen(ui: Ui, id: String) {
    val s = ui.s; val vm = ui.vm; val t = s.templates.firstOrNull { it.id == id }
    if (t == null) { Column { TopBar("Plantilla", ui.back); Empty("Aquesta plantilla ja no existeix.") }; return }
    val items = s.templateItems.filter { it.templateId == id }; val chosen = items.filter { it.enabled }.sortedBy { it.sort }
    var menu by remember { mutableStateOf(false) }; var dialog by remember { mutableStateOf("") }; var edit by remember { mutableStateOf<TemplateItem?>(null) }
    val list = s.activeList; val conflicts = list?.let { Shopping.conflicts(s.itemsOf(it.id), chosen) }.orEmpty()
    fun apply(d: Shopping.OnDuplicate) { list?.let { l -> vm.save(Shopping.applyTemplate(s, l.id, chosen, d, ui.prefs.me, System.currentTimeMillis()), "Plantilla afegida a la compra"); ui.go("shopping") } ?: vm.say("Creeu primer una compra activa") }
    Scaffold(topBar = {
        TopBar(t.name, ui.back) {
            IconButton({ menu = true }) { Icon(Icons.Default.MoreVert, "Més opcions") }
            DropdownMenu(menu, { menu = false }) {
                @Composable fun M(x: String, f: () -> Unit) = DropdownMenuItem({ Text(x) }, { menu = false; f() })
                M("Seleccionar-ho tot") { vm.save(items.filter { !it.enabled }.map { it.copy(enabled = true) }, "Tots els productes seleccionats") }
                M("No seleccionar res") { vm.save(items.filter { it.enabled }.map { it.copy(enabled = false) }, "Cap producte seleccionat") }
                M("Canviar el nom") { dialog = "rename" }
                M("Duplicar") { vm.save(Shopping.duplicate(s, t), "Plantilla duplicada") }
                M("Eliminar") { dialog = "delete" }
            }
        }
    }, bottomBar = { Surface(shadowElevation = 6.dp) { Button({ if (conflicts.isEmpty()) apply(Shopping.OnDuplicate.SUM) else dialog = "conflict" }, Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp), enabled = chosen.isNotEmpty()) { Text("Afegir ${chosen.size} productes a la compra") } } }, contentWindowInsets = WindowInsets(0, 0, 0, 0)) { pad ->
        ScreenColumn(Modifier.padding(pad)) {
            item { Hint("Marqueu el que cal comprar. Canviar la compra activa no modifica aquesta plantilla.") }
            items.groupBy { it.section }.toList().sortedBy { (_, l) -> l.minOf { it.sort } }.forEach { (sec, l) ->
                item(key = "s$sec") { Text(sec, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary) }
                items(l.sortedBy { it.sort }, key = { it.id }) { i ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(i.enabled, { v -> vm.save(i.copy(enabled = v)) })
                        Column(Modifier.weight(1f).clickable(role = Role.Button, onClickLabel = "Editar") { edit = i }.padding(vertical = 10.dp)) { Text(i.name); if (i.notes.isNotBlank()) Hint(i.notes) }
                        Text(if (i.qty > 0) Units.format(i.qty, i.unit) else "—", Modifier.padding(end = 8.dp), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            item { FilledTonalButton({ edit = TemplateItem(Ids.new(), id, sort = (items.maxOfOrNull { it.sort } ?: 0) + 1) }) { Icon(Icons.Default.Add, null); Text("Afegir un producte") } }
        }
    }
    edit?.let { e -> TemplateItemDialog(ui, e, items.any { it.id == e.id }, { edit = null }, { ui.vm.save(e.copy(deleted = true), message = "${e.name}: eliminat") }) { ui.vm.save(it) } }
    when (dialog) {
        "rename" -> AskText("Canviar el nom", t.name, onDismiss = { dialog = "" }) { vm.save(t.copy(name = it)) }
        "delete" -> Confirm("Eliminar la plantilla?", "S'eliminarà «${t.name}». La podreu recuperar amb Desfer.", "Eliminar", { dialog = "" }) { vm.save(listOf<Synced>(t.copy(deleted = true)) + items.map { it.copy(deleted = true) }, "Plantilla eliminada"); ui.back() }
        "conflict" -> AlertDialog({ dialog = "" }, title = { Text("${conflicts.size} productes ja són a la llista") }, text = { Column { Text(conflicts.take(6).joinToString { it.template.name } + if (conflicts.size > 6) "…" else ""); Shopping.OnDuplicate.entries.forEach { o -> TextButton({ dialog = ""; apply(o) }) { Text(o.label) } } } }, confirmButton = {}, dismissButton = { TextButton({ dialog = "" }) { Text("Cancel·lar") } })
    }
}

@Composable fun TemplateItemDialog(ui: Ui, item: TemplateItem, exists: Boolean, onDismiss: () -> Unit, onDelete: () -> Unit, onSave: (TemplateItem) -> Unit) {
    var i by remember { mutableStateOf(item) }; var q by remember { mutableStateOf(if (item.qty > 0) Units.qty(item.qty) else "") }; val ok = q.isBlank() || Units.parseQty(q) != null
    AlertDialog(onDismiss, title = { Text(if (exists) "Editar el producte" else "Producte nou") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Field(i.name, { i = i.copy(name = it) }, "Nom")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Field(q, { q = it }, "Quantitat", Modifier.weight(1f), true, !ok); Picker("Unitat", i.unit, MeasureUnit.entries, { it.label }, Modifier.weight(1f)) { i = i.copy(unit = it ?: i.unit) } }
            Picker("Secció", i.section, (ui.s.templateItems.map { it.section } + Sections.all).filter { it.isNotBlank() }.distinct(), { it }) { i = i.copy(section = it ?: "") }
            Field(i.notes, { i = i.copy(notes = it) }, "Observacions")
        }
    }, confirmButton = { TextButton({ onSave(i.copy(name = i.name.trim(), qty = Units.parseQty(q) ?: 0.0, section = i.section.ifBlank { Sections.guess(i.name) })); onDismiss() }, enabled = i.name.isNotBlank() && ok) { Text("Desar") } },
        dismissButton = { Row { if (exists) TextButton({ onDelete(); onDismiss() }) { Text("Eliminar") }; TextButton(onDismiss) { Text("Cancel·lar") } } })
}

// ---------- Compres pendents ----------
@Composable fun WishesTab(ui: Ui) {
    val s = ui.s; var edit by remember { mutableStateOf<Wish?>(null) }; var show by remember { mutableStateOf(WishStatus.PENDING) }; val now = System.currentTimeMillis()
    ScreenColumn {
        item { ChoiceChips(WishStatus.entries, show, { it.label }) { show = it } }
        val l = s.wishes.filter { it.status == show }.sortedWith(compareBy({ it.priority }, { it.plannedDate ?: Long.MAX_VALUE }, { it.createdAt }))
        if (l.isEmpty()) item { Empty("No hi ha res en aquest apartat.", Icons.Default.CardGiftcard) } else if (show == WishStatus.PENDING) item { Hint("Total estimat: ${Money.format(l.sumOf { it.estimateCents ?: 0 })}") }
        items(l, key = { it.id }) { w ->
            val wait = Shopping.waitUntil(w, now)
            SectionCard {
                Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { edit = w }, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text(w.name, fontWeight = FontWeight.SemiBold); Hint(listOfNotNull("Prioritat ${w.priority.label.lowercase()}", w.personId?.let { "per a ${s.personName(it)}" }, w.plannedDate?.let { "previst ${Dates.format(it)}" }, w.notes.ifBlank { null }).joinToString(" · ")) }
                    w.estimateCents?.let { Text(Money.format(it), fontWeight = FontWeight.SemiBold) }
                }
                if (wait != null && w.status == WishStatus.PENDING) { val h = (wait - now + 3_599_999) / 3_600_000; Hint("Espera voluntària: us la podeu repensar durant $h h més.", color = LocalSignal.current.warn) }
                Chips {
                    if (w.status == WishStatus.PENDING) { AssistChip({ ui.vm.save(w.copy(status = WishStatus.BOUGHT), message = "Comprat. Recordeu afegir el tiquet o la despesa.") }, { Text("Comprat") }); AssistChip({ ui.vm.save(w.copy(status = WishStatus.POSTPONED), message = "Ajornat") }, { Text("Ajornar") }); AssistChip({ ui.vm.save(w.copy(status = WishStatus.DISCARDED), message = "Descartat") }, { Text("Descartar") }) }
                    else AssistChip({ ui.vm.save(w.copy(status = WishStatus.PENDING), message = "Torna a estar pendent") }, { Text("Recuperar") })
                    if (w.link.startsWith("http")) AssistChip({ ui.vm.start(Intent(Intent.ACTION_VIEW, Uri.parse(w.link))) }, { Text("Obrir l'enllaç") })
                }
            }
        }
        item { FilledTonalButton({ edit = Wish(Ids.new(), createdAt = now, waitHours = s.config.wishWaitHours) }) { Icon(Icons.Default.Add, null); Text("Afegir") } }
    }
    edit?.let { w -> WishDialog(ui, w, s.wishes.any { it.id == w.id }) { edit = null } }
}

@Composable private fun WishDialog(ui: Ui, wish: Wish, exists: Boolean, onDismiss: () -> Unit) {
    val s = ui.s; var w by remember { mutableStateOf(wish) }; var est by remember { mutableStateOf(wish.estimateCents?.let { Money.input(it) } ?: "") }; val ok = est.isBlank() || Money.parse(est) != null
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u -> if (u != null) ui.vm.work { val b = Ocr.load(ui.app, u, 1600); w = w.copy(photo = ui.app.files.savePhoto(b)) } }
    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(true)) {
        ScreenColumn(Modifier.navigationBarsPadding()) {
            item { Field(w.name, { w = w.copy(name = it) }, "Nom") }
            item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Field(est, { est = it }, "Preu estimat", Modifier.weight(1f), true, !ok, suffix = "€"); Picker("Prioritat", w.priority, WishPriority.entries, { it.label }, Modifier.weight(1f)) { w = w.copy(priority = it ?: w.priority) } } }
            item { Picker("Categoria", s.category(w.categoryId), s.mainCategories, { it.name }, none = "Sense categoria") { w = w.copy(categoryId = it?.id) } }
            item { Picker("Per a qui", s.personById[w.personId], s.persons.filter { !it.archived && it.beneficiary }.sortedBy { it.sort }, { it.name }, none = "Sense indicar") { w = w.copy(personId = it?.id) } }
            item { DateField("Data prevista", w.plannedDate?.let { LocalDate.ofEpochDay(it) }, clearable = true) { w = w.copy(plannedDate = it?.toEpochDay()) } }
            item { Hint("Espera abans de comprar"); ChoiceChips(listOf(0, 24, 48, 72), w.waitHours, { if (it == 0) "Cap" else "$it h" }) { w = w.copy(waitHours = it) } }
            item { Field(w.link, { w = w.copy(link = it.trim()) }, "Enllaç (https://…)") }
            item { Field(w.notes, { w = w.copy(notes = it) }, "Observacions", single = false) }
            item { PhotoStrip(ui, w.photo) { w = w.copy(photo = "") }; TextButton({ pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text(if (w.photo.isBlank()) "Afegir una fotografia" else "Canviar la fotografia") } }
            item { Hint("Afegit el ${Dates.format(java.time.Instant.ofEpochMilli(w.createdAt).atZone(java.time.ZoneId.systemDefault()).toLocalDate())}") }
            item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { if (exists) OutlinedButton({ ui.vm.save(wish.copy(deleted = true), message = "Eliminat"); onDismiss() }) { Text("Eliminar") }; Button({ ui.vm.save(w.copy(name = w.name.trim(), estimateCents = Money.parse(est))); onDismiss() }, Modifier.weight(1f), enabled = w.name.isNotBlank() && ok) { Text("Desar") } } }
        }
    }
}

// ---------- Preus ----------
@Composable fun PricesTab(ui: Ui) {
    val s = ui.s; var q by remember { mutableStateOf("") }; var add by remember { mutableStateOf(false) }
    val data = computed(s) { s.prices.groupBy { it.productId }.mapValues { Prices.summary(it.value) } to Prices.changes(s).take(5) }
    val shown = s.products.filter { p -> TextMatch.norm(q) in TextMatch.norm(p.name + " " + p.brand + " " + s.aliases.filter { it.productId == p.id }.joinToString(" ") { it.text }) }.sortedWith(compareBy({ data?.first?.get(it.id) == null }, { TextMatch.fold(it.name) }))
    ScreenColumn {
        item { Field(q, { q = it }, "Cercar un producte") }
        item { Hint("Els preus surten dels vostres tiquets i del que introduïu a mà. No es consulta cap preu extern.") }
        val ch = data?.second.orEmpty()
        if (q.isBlank() && ch.isNotEmpty()) item { SectionCard("Canvis recents") { ch.forEach { c -> AlertRow("${c.text} ${s.storeName(c.storeId)}, ${Dates.format(c.date)}.", if (c.kind == Prices.ChangeKind.DOWN) 1 else 2) { ui.go("product/${c.productId}") } } } }
        items(shown.take(200), key = { it.id }) { p ->
            val m = data?.first?.get(p.id)
            Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { ui.go("product/${p.id}") }.heightIn(min = 48.dp).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text(p.name); Hint(if (m == null) "Sense preus" else "${s.storeName(m.last.storeId)}, ${Dates.ago(LocalDate.ofEpochDay(m.last.date), ui.today)} · ${m.count} preus") }
                if (m != null) Column(horizontalAlignment = Alignment.End) { Text(m.last.perUnit.format(), fontWeight = FontWeight.SemiBold); Hint("millor ${m.best.perUnit.format()}") }
            }
        }
        item { FilledTonalButton({ add = true }) { Icon(Icons.Default.Add, null); Text("Producte nou") } }
    }
    if (add) AskText("Producte nou", q, onDismiss = { add = false }) { n -> val sec = Sections.guess(n); val c = Sections.category(sec); val p = Product(Seeds.productId(n), n, section = sec, categoryId = c.first, subcategoryId = c.second); if (p.id !in s.productById) ui.vm.save(p); ui.go("product/${p.id}") }
}

@Composable fun ProductScreen(ui: Ui, id: String) {
    val s = ui.s; val p = s.productById[id]; var dialog by remember { mutableStateOf("") }
    if (p == null) { Column { TopBar("Producte", ui.back); Empty("Aquest producte ja no existeix.") }; return }
    val obs = s.prices.filter { it.productId == id }; val sum = Prices.summary(obs)
    Column {
        TopBar(p.name, ui.back) { IconButton({ dialog = "edit" }) { Icon(Icons.Default.Edit, "Editar el producte") } }
        ScreenColumn {
            item { SectionCard {
                if (sum == null) Empty("Encara no hi ha cap preu. Arribaran amb els tiquets o els podeu introduir a mà.") else {
                    StatRow({ Stat("Últim preu", sum.last.perUnit.format(), it) }, { Stat("Millor preu", sum.best.perUnit.format(), it, LocalSignal.current.good) }, { Stat("Preu mitjà", sum.average.format(), it) })
                    Hint("Últim: ${s.storeName(sum.last.storeId)}, ${Dates.format(sum.last.date)}. Millor: ${s.storeName(sum.best.storeId)}, ${Dates.format(sum.best.date)}.")
                    PriceChart(ui, obs)
                }
                FilledTonalButton({ dialog = "price" }) { Text("Introduir un preu") }
            } }
            val by = obs.filter { it.perUnit.dim == sum?.last?.perUnit?.dim }.groupBy { it.storeId }.mapValues { it.value.maxBy { o -> o.date } }.values.sortedBy { it.perUnit.cents }
            if (by.size > 1) item { SectionCard("Últim preu a cada establiment") { by.forEach { o -> Row { Column(Modifier.weight(1f)) { Text(s.storeName(o.storeId)); Hint(Dates.ago(LocalDate.ofEpochDay(o.date), ui.today)) }; Text(o.perUnit.format(), fontWeight = FontWeight.SemiBold) } } } }
            if (obs.isNotEmpty()) item { SectionCard("Historial") { obs.sortedByDescending { it.date }.take(40).forEach { o -> Row(Modifier.fillMaxWidth().then(if (o.expenseId != null) Modifier.clickable { ui.go("expense/${o.expenseId}") } else Modifier).padding(vertical = 4.dp)) {
                Column(Modifier.weight(1f)) { Text("${Dates.format(o.date)} · ${s.storeName(o.storeId)}", style = MaterialTheme.typography.bodyMedium); Hint(Units.format(o.content, o.unit) + if (o.discountCents > 0) " · ${Money.format(o.originalCents)} amb descompte de ${Money.format(o.discountCents)}" else "") }
                Column(horizontalAlignment = Alignment.End) { Text(Money.format(o.finalCents)); Hint(o.perUnit.format()) } } } } }
            val al = s.aliases.filter { it.productId == id }
            if (al.isNotEmpty()) item { SectionCard("Noms als tiquets") { al.forEach { a -> Row(verticalAlignment = Alignment.CenterVertically) { Text("${a.text} · ${a.storeId?.let { s.storeName(it) } ?: "tots"}", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium); IconButton({ ui.vm.save(a.copy(deleted = true), message = "Nom desvinculat") }) { Icon(Icons.Default.Close, "Desvincular") } } } } }
            val f = s.formats.filter { it.productId == id }
            if (f.isNotEmpty()) item { SectionCard("Formats coneguts") { f.forEach { x -> Row(verticalAlignment = Alignment.CenterVertically) { RadioButton(x.usual, { ui.vm.save(f.map { it.copy(usual = it.id == x.id) }) }); Text(Units.format(x.qty, x.unit) + (x.storeId?.let { " · ${s.storeName(it)}" } ?: ""), Modifier.weight(1f)); IconButton({ ui.vm.save(x.copy(deleted = true), message = "Format eliminat") }) { Icon(Icons.Default.Close, "Eliminar el format") } } }; Hint("El format marcat s'usa per calcular quants envasos cal comprar.") } }
        }
    }
    when (dialog) {
        "edit" -> ProductDialog(ui, p) { dialog = "" }
        "price" -> PriceDialog(ui, p) { dialog = "" }
    }
}

/** Gràfica 6: una línia per establiment, amb preus normalitzats. */
@Composable fun PriceChart(ui: Ui, obs: List<PriceObs>) {
    val dim = obs.lastOrNull()?.perUnit?.dim ?: return; val l = obs.filter { it.perUnit.dim == dim }.sortedBy { it.date }
    val palette = listOf(MaterialTheme.colorScheme.primary, androidx.compose.ui.graphics.Color(0xFFEF6C00), androidx.compose.ui.graphics.Color(0xFF5C6BC0), androidx.compose.ui.graphics.Color(0xFFD81B60), androidx.compose.ui.graphics.Color(0xFF8D6E63), androidx.compose.ui.graphics.Color(0xFF0288D1))
    var sel by remember(obs) { mutableStateOf<PriceObs?>(l.last()) }
    val a = l.first().date; val b = maxOf(l.last().date, a + 1); val stores = l.groupBy { it.storeId }.toList()
    val series = stores.mapIndexed { i, (st, o) -> Series(ui.s.storeName(st), palette[i % palette.size], o.map { (it.date - a).toFloat() to it.perUnit.cents.toFloat() }, dots = true) }
    LineChart(series, 0f..(b - a).toFloat(), { Dates.format(a + it.toLong()).take(5) }, "Evolució del preu per ${dim.base}", selected = sel?.let { (it.date - a).toFloat() }, yLabel = { Money.format(it.toLong()) }, zeroBased = false, xTicks = listOf(0f, (b - a) / 2f, (b - a).toFloat())) { x -> sel = l.minByOrNull { kotlin.math.abs(it.date - a - x) } }
    Legend(series.map { it.name to it.color })
    sel?.let { Hint("${Dates.format(it.date)} · ${ui.s.storeName(it.storeId)}: ${it.perUnit.format()} (${Money.format(it.finalCents)} per ${Units.format(it.content, it.unit)})") }
}

@Composable private fun ProductDialog(ui: Ui, product: Product, onDismiss: () -> Unit) {
    val s = ui.s; var p by remember { mutableStateOf(product) }; var merge by remember { mutableStateOf<Product?>(null) }
    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(true)) {
        ScreenColumn(Modifier.navigationBarsPadding()) {
            item { Field(p.name, { p = p.copy(name = it) }, "Nom") }; item { Field(p.brand, { p = p.copy(brand = it) }, "Marca") }
            item { Picker("Secció", p.section, Sections.all, { it }) { p = p.copy(section = it ?: "") } }
            item { CategoryPicker(ui, p.categoryId, p.subcategoryId) { c, sc -> p = p.copy(categoryId = c, subcategoryId = sc) } }
            item { Hint("Classificació habitual"); ChoiceChips(Necessity.entries, p.necessity, { it.label }) { p = p.copy(necessity = it) } }
            item { SwitchRow("Producte essencial", p.essential, "No es proposarà mai eliminar-lo.") { p = p.copy(essential = it) } }
            item { Picker("És el mateix producte que…", merge, s.products.filter { it.id != p.id }.sortedBy { TextMatch.fold(it.name) }, { it.name }, none = "Cap") { merge = it }; Hint("Els preus, noms i tiquets passaran al producte triat.") }
            item { Button({
                val m = merge
                if (m == null) ui.vm.save(p.copy(name = p.name.trim())) else {
                    ui.vm.save(s.lines.filter { it.productId == p.id }.map { it.copy(productId = m.id) } + s.aliases.filter { it.productId == p.id }.map { it.copy(productId = m.id) } + s.formats.filter { it.productId == p.id }.map { it.copy(productId = m.id, usual = false) } + s.manualPrices.filter { it.productId == p.id }.map { it.copy(productId = m.id) } +
                        s.items.filter { it.productId == p.id }.map { it.copy(productId = m.id) } + s.rules.filter { it.productId == p.id }.map { it.copy(productId = m.id) } + s.basket.filter { it.productId == p.id }.map { it.copy(deleted = true) } + p.copy(deleted = true), "Productes unificats"); ui.back()
                }
                onDismiss()
            }, Modifier.fillMaxWidth(), enabled = p.name.isNotBlank()) { Text(if (merge == null) "Desar" else "Unificar") } }
        }
    }
}

@Composable private fun PriceDialog(ui: Ui, p: Product, onDismiss: () -> Unit) {
    val s = ui.s; var store by remember { mutableStateOf<Store?>(null) }; var c by remember { mutableStateOf("") }; var d by remember { mutableStateOf("") }; var q by remember { mutableStateOf("1") }; var u by remember { mutableStateOf(s.prices.lastOrNull { it.productId == p.id }?.unit ?: MeasureUnit.KG) }; var date by remember { mutableStateOf(ui.today) }
    val cents = Money.parse(c) ?: 0; val disc = if (d.isBlank()) 0 else Money.parse(d); val qty = Units.parseQty(q) ?: 0.0
    AlertDialog(onDismiss, title = { Text("Preu de ${p.name}") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Picker("Establiment", store, s.stores.filter { !it.archived }, { it.name }) { store = it }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Field(c, { c = it }, "Preu", Modifier.weight(1f), true, suffix = "€"); Field(d, { d = it }, "Descompte", Modifier.weight(1f), true, disc == null, suffix = "€") }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Field(q, { q = it }, "Contingut", Modifier.weight(1f), true); Picker("Unitat", u, MeasureUnit.entries.filter { it.dim != Dim.CONTAINER }, { it.label }, Modifier.weight(1f)) { u = it ?: u } }
            DateField("Data", date) { date = it ?: date }
            Units.price(cents - (disc ?: 0), qty, u)?.let { Hint("Equival a ${it.format()}") }
        }
    }, confirmButton = { TextButton({ ui.vm.save(ManualPrice(Ids.new(), p.id, store!!.id, date.toEpochDay(), cents, disc ?: 0, qty, u), message = "Preu desat"); onDismiss() }, enabled = store != null && cents > 0 && disc != null && disc in 0..cents && qty > 0) { Text("Desar") } }, dismissButton = { TextButton(onDismiss) { Text("Cancel·lar") } })
}
