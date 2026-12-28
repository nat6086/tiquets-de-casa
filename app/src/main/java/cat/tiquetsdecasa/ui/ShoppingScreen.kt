package cat.tiquetsdecasa.ui

import android.content.ClipboardManager
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import cat.tiquetsdecasa.core.*

/** El menú central demana el focus del camp ràpid. */
object ShoppingFocus { var request by mutableStateOf(false); /** Torna a la pestanya de la compra activa sense obrir el teclat. */ var showList by mutableStateOf(false) }

@Composable fun ShoppingScreen(ui: Ui) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(ShoppingFocus.request) { if (ShoppingFocus.request) tab = 0 }
    LaunchedEffect(ShoppingFocus.showList) { if (ShoppingFocus.showList) { tab = 0; ShoppingFocus.showList = false } }
    Column {
        ScrollableTabRow(tab, edgePadding = 8.dp, containerColor = MaterialTheme.colorScheme.background) { listOf("Compra activa", "Plantilles", "Compres pendents", "Preus").forEachIndexed { i, t -> Tab(tab == i, { tab = i }, text = { Text(t) }) } }
        when (tab) { 0 -> ActiveList(ui); 1 -> TemplatesTab(ui); 2 -> WishesTab(ui); else -> PricesTab(ui) }
    }
}

@Composable private fun ActiveList(ui: Ui) {
    val s = ui.s; val vm = ui.vm; val list = s.activeList
    if (list == null) { Empty("No hi ha cap compra activa.", Icons.Default.ShoppingCart, "Crear una compra") { vm.save(ShoppingList(Ids.new(), "Compra de casa", createdAt = System.currentTimeMillis())) }; return }
    val all = s.itemsOf(list.id)
    var store by rememberSaveable { mutableStateOf<String?>(null) }
    var edit by remember { mutableStateOf<ShoppingItem?>(null) }
    var menu by remember { mutableStateOf(false) }
    var dialog by remember { mutableStateOf("") }
    val costs = computed(s) { Shopping.costs(s, all) }
    val hints = computed(s) { all.associate { it.id to (Prices.packHint(s, it) to Prices.estimate(s, it)) } }.orEmpty()
    val shown = all.filter { store == null || it.storeId == store || it.storeId == null }
    val pending = shown.filter { !it.bought }.groupBy { it.section.ifBlank { "Altres" } }.toSortedMap(compareBy<String> { Sections.order(it) }.thenBy { it })
    val bought = shown.filter { it.bought }

    fun add(l: List<ShoppingText.Parsed>) {
        if (l.isEmpty()) { vm.say("No s'ha trobat cap producte"); return }
        val now = System.currentTimeMillis(); val out = LinkedHashMap<String, ShoppingItem>(); val cur = all.toMutableList()
        l.forEachIndexed { i, p ->
            // Si ja hi és, en suma la quantitat en lloc de duplicar-lo.
            val ex = Shopping.find(cur, p.name, null); val conv = ex?.let { Units.convert(p.qty, p.unit, it.unit) }
            val item = if (ex != null && conv != null) ex.copy(qty = ex.qty + conv) else Shopping.newItem(s, list.id, p, ui.prefs.me, now + i).copy(storeId = store)
            cur.removeAll { it.id == item.id }; cur += item; out[item.id] = item
        }
        vm.save(out.values.toList(), if (l.size == 1) "Afegit: ${l[0].name}" else "${l.size} productes afegits")
    }

    ScreenColumn {
        item { QuickAdd(ui) { add(it) } }
        if (all.isNotEmpty()) item {
            SectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val done = all.count { it.bought }
                    Column(Modifier.weight(1f)) { Text("$done de ${all.size} comprats", fontWeight = FontWeight.SemiBold); LinearProgressIndicator(progress = { done / all.size.toFloat() }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) }
                    Box {
                        IconButton({ menu = true }) { Icon(Icons.Default.MoreVert, "Més opcions") }
                        DropdownMenu(menu, { menu = false }) {
                            @Composable fun M(t: String, f: () -> Unit) = DropdownMenuItem({ Text(t) }, { menu = false; f() })
                            M("Compartir per WhatsApp") { vm.start(ui.app.files.shareWhatsApp(ShoppingText.share(s, list))) }
                            M("Compartir com a text") { vm.start(ui.app.files.shareText(ShoppingText.share(s, list))) }
                            M("Exportar a PDF") { vm.work { vm.start(ui.app.files.shareFile("compra.pdf", "application/pdf") { ui.app.files.pdf(ui.app.files.listRows(s, list), it) }) } }
                            M("Desar com a plantilla") { dialog = "template" }
                            M("Finalitzar la compra") { dialog = "finish" }
                            M("Compres anteriors") { ui.go("lists") }
                        }
                    }
                }
                costs?.let { c ->
                    StatRow({ Stat("Total estimat", Money.format(c.total), it) }, { Stat("Pendent", Money.format(c.pending), it) }, { Stat("Marcat", Money.format(c.marked), it) })
                    if (c.unknown > 0) Hint("${c.unknown} productes sense preu conegut: no hi sumen.")
                }
            }
        }
        val used = all.mapNotNull { it.storeId }.distinct()
        if (used.isNotEmpty()) item { ChoiceChips(listOf<String?>(null) + used, store, { it?.let { id -> s.storeName(id) } ?: "Tots" }) { store = it } }
        if (all.isEmpty()) item { Empty("La llista és buida. Escriviu un producte o carregueu una plantilla.", Icons.Default.ShoppingCart, "Compres anteriors") { ui.go("lists") } }
        pending.forEach { (sec, l) ->
            item(key = "s_$sec") { Text(sec, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary) }
            items(l.sortedBy { TextMatch.fold(it.name) }, key = { it.id }) { i -> ItemRow(ui, i, hints[i.id]?.first, hints[i.id]?.second) { edit = i } }
        }
        if (bought.isNotEmpty()) {
            item(key = "bought") { Text("Comprats", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(bought.sortedBy { TextMatch.fold(it.name) }, key = { it.id }) { i -> ItemRow(ui, i, hints[i.id]?.first, hints[i.id]?.second) { edit = i } }
            item { Button({ dialog = "finish" }, Modifier.fillMaxWidth()) { Text("Finalitzar la compra") } }
        }
    }
    edit?.let { i -> ItemDialog(ui, s.items.firstOrNull { it.id == i.id } ?: i) { edit = null } }
    when (dialog) {
        "template" -> AskText("Desar com a plantilla", list.name, onDismiss = { dialog = "" }) { vm.save(Shopping.toTemplate(s, list.id, it), "Plantilla desada") }
        "finish" -> AlertDialog({ dialog = "" }, title = { Text("Finalitzar la compra") }, text = { Text("S'arxivarà amb la previsió actual. Això no crea cap despesa: es comptarà quan importeu el tiquet." + if (all.any { !it.bought }) "\n\nQuè voleu fer amb el que queda pendent?" else "") },
            confirmButton = { TextButton({ dialog = ""; vm.save(Shopping.finish(s, list, true, System.currentTimeMillis()), "Compra arxivada") }) { Text(if (all.any { !it.bought }) "Passar-ho a la següent" else "Finalitzar") } },
            dismissButton = { Row { TextButton({ dialog = "" }) { Text("Cancel·lar") }; if (all.any { !it.bought }) TextButton({ dialog = ""; vm.save(Shopping.finish(s, list, false, System.currentTimeMillis()), "Compra arxivada") }) { Text("Descartar-ho") } } })
    }
}

@Composable private fun QuickAdd(ui: Ui, onAdd: (List<ShoppingText.Parsed>) -> Unit) {
    val s = ui.s; var t by rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val names = remember(s.products, s.items, s.templateItems) { (s.items.map { it.name } + s.products.map { it.name } + s.templateItems.map { it.name }).groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }.distinctBy { TextMatch.norm(it) } }
    val word = TextMatch.norm(ShoppingText.line(t)?.name ?: t)
    val sug = if (word.length < 2) emptyList() else names.filter { n -> TextMatch.norm(n).split(" ").any { it.startsWith(word) } || TextMatch.norm(n).startsWith(word) }.take(6)
    fun submit(x: String = t) { if (x.isNotBlank()) { onAdd(ShoppingText.parse(x)); t = "" } }
    val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r -> r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { t = it } }
    LaunchedEffect(ShoppingFocus.request) { if (ShoppingFocus.request) { ShoppingFocus.request = false; focus.requestFocus() } }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedTextField(t, { v -> if ('\n' in v) submit(v) else t = v }, Modifier.fillMaxWidth().focusRequester(focus), placeholder = { Text("Afegir: 2 kg de patates") }, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { submit() }),
            trailingIcon = {
                Row {
                    if (t.isBlank()) {
                        IconButton({
                            val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ca-ES").putExtra(RecognizerIntent.EXTRA_PROMPT, "Digueu un producte i la quantitat")
                            try { voice.launch(i) } catch (e: android.content.ActivityNotFoundException) { ui.vm.say("Aquest dispositiu no té reconeixement de veu") }
                        }) { Icon(Icons.Default.Mic, "Afegir per veu") }
                        IconButton({
                            val c = ui.app.getSystemService(ClipboardManager::class.java).primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(ui.app)?.toString().orEmpty()
                            if (c.isBlank()) ui.vm.say("El porta-retalls és buit") else onAdd(ShoppingText.parse(c).take(200))
                        }) { Icon(Icons.Default.ContentPaste, "Enganxar una llista") }
                    } else IconButton({ submit() }) { Icon(Icons.Default.Add, "Afegir") }
                }
            })
        if (sug.isNotEmpty()) Chips { sug.forEach { n -> SuggestionChip({ val p = ShoppingText.line(t); onAdd(listOf(ShoppingText.Parsed(n, p?.qty ?: 1.0, p?.unit ?: MeasureUnit.U, p?.hasQty == true))); t = "" }, { Text(n) }) } }
    }
}

@Composable private fun ItemRow(ui: Ui, i: ShoppingItem, pack: String?, est: Prices.Estimate?, onEdit: () -> Unit) {
    val s = ui.s; val o = est?.obs
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Row(Modifier.fillMaxWidth().padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Checkbox(i.bought, { v -> ui.vm.save(i.copy(bought = v, boughtBy = if (v) ui.prefs.me else null), message = if (v) "${i.name}: comprat" else null) })
            Column(Modifier.weight(1f).clickable(role = Role.Button, onClickLabel = "Editar", onClick = onEdit).padding(vertical = 10.dp)) {
                Text(i.name + if (i.brand.isNotBlank()) " · ${i.brand}" else "", textDecoration = if (i.bought) TextDecoration.LineThrough else null)
                val info = listOfNotNull(est?.let { Money.format(it.cents) }, pack?.let { "comprar $it" }, o?.let { "${it.perUnit.format()}, ${Dates.ago(java.time.LocalDate.ofEpochDay(it.date), ui.today)}" }, i.storeId?.let { s.storeName(it) }, i.notes.ifBlank { null }, if (i.bought) i.boughtBy?.let { "comprat per ${s.personName(it)}" } else null)
                if (info.isNotEmpty()) Hint(info.joinToString(" · "))
            }
            if (i.bought) Hint(Units.format(i.qty, i.unit), Modifier.padding(end = 12.dp))
            else Stepper(Units.format(i.qty, i.unit), { if (i.qty > i.unit.step()) ui.vm.save(i.copy(qty = i.qty - i.unit.step())) else ui.vm.save(i.copy(deleted = true), message = "${i.name}: eliminat") }, { ui.vm.save(i.copy(qty = i.qty + i.unit.step())) }, onEdit)
        }
    }
}

@Composable private fun ItemDialog(ui: Ui, item: ShoppingItem, onDismiss: () -> Unit) {
    val s = ui.s; var i by remember { mutableStateOf(item) }
    var q by remember { mutableStateOf(Units.qty(item.qty)) }; var est by remember { mutableStateOf(item.estimateCents?.let { Money.input(it) } ?: "") }
    val fmt = s.formats.firstOrNull { it.productId == item.productId && it.usual }
    var pq by remember { mutableStateOf(fmt?.let { Units.qty(it.qty) } ?: "") }; var pu by remember { mutableStateOf(fmt?.unit ?: if (item.unit.dim == Dim.VOLUME) MeasureUnit.ML else MeasureUnit.G) }
    val okQ = (Units.parseQty(q) ?: 0.0) > 0; val okE = est.isBlank() || Money.parse(est) != null
    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(true)) {
        ScreenColumn(Modifier.navigationBarsPadding()) {
            item { Field(i.name, { i = i.copy(name = it) }, "Nom", error = i.name.isBlank()) }
            item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Field(q, { q = it }, "Quantitat", Modifier.weight(1f), true, !okQ); Picker("Unitat", i.unit, MeasureUnit.entries, { it.label }, Modifier.weight(1f)) { i = i.copy(unit = it ?: i.unit) } } }
            item { Picker("Secció", i.section, Sections.all, { it }) { i = i.copy(section = it ?: "") } }
            item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Field(i.brand, { i = i.copy(brand = it) }, "Marca", Modifier.weight(1f)); Field(est, { est = it }, "Preu estimat", Modifier.weight(1f), true, !okE, suffix = "€") } }
            item { Picker("Supermercat preferit", s.storeById[i.storeId], s.stores.filter { !it.archived }, { it.name }, none = "Qualsevol") { i = i.copy(storeId = it?.id) } }
            item { Hint("Format habitual de l'envàs, si el coneixeu: serveix per suggerir quants paquets cal comprar.") }
            item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Field(pq, { pq = it }, "Contingut", Modifier.weight(1f), true); Picker("Unitat de l'envàs", pu, listOf(MeasureUnit.G, MeasureUnit.KG, MeasureUnit.ML, MeasureUnit.L, MeasureUnit.U), { it.label }, Modifier.weight(1f)) { pu = it ?: pu } } }
            item { Field(i.notes, { i = i.copy(notes = it) }, "Observacions", single = false) }
            item { val o = s.prices.lastOrNull { it.productId == i.productId && i.productId != null }; if (o != null) Hint("Últim preu pagat: ${Money.format(o.finalCents)} (${o.perUnit.format()}) a ${s.storeName(o.storeId)}, ${Dates.format(o.date)}") }
            item { Hint(listOfNotNull(i.addedBy?.let { "Afegit per ${s.personName(it)}" }, i.boughtBy?.let { "Comprat per ${s.personName(it)}" }).joinToString(" · ")) }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton({ ui.vm.save(item.copy(deleted = true), message = "${item.name}: eliminat"); onDismiss() }) { Text("Eliminar") }
                    Button({
                        val out = mutableListOf<Synced>(); var pid = i.productId
                        if (i.name != item.name) pid = ReceiptBuilder.productFor(s, i.name, null)
                        val c = Units.parseQty(pq)
                        if (c != null && c > 0) {
                            // Un format necessita un producte del catàleg a qui associar-lo.
                            if (pid == null) { pid = Seeds.productId(i.name); val cat = Sections.category(i.section); out += Product(pid, i.name.trim(), section = i.section, categoryId = cat.first, subcategoryId = cat.second) }
                            s.formats.filter { it.productId == pid && it.usual }.forEach { out += it.copy(usual = false) }
                            out += ProductFormat(Ids.of("fmt", "$pid|usual"), pid, null, c, pu, true)
                        }
                        out += i.copy(name = i.name.trim(), qty = Units.parseQty(q)!!, estimateCents = Money.parse(est), productId = pid)
                        ui.vm.save(out.distinctBy { it::class to it.id }.let { l -> l.filterNot { it is ProductFormat && !it.usual && l.any { o -> o is ProductFormat && o.usual && o.id == it.id } } }); onDismiss()
                    }, Modifier.weight(1f), enabled = okQ && okE && i.name.isNotBlank()) { Text("Desar") }
                }
            }
        }
    }
}

@Composable fun ListHistoryScreen(ui: Ui) {
    val s = ui.s
    Column {
        TopBar("Compres anteriors", ui.back)
        ScreenColumn {
            val l = s.lists.filter { it.status == ListStatus.ARCHIVED }.sortedByDescending { it.finishedAt }
            if (l.isEmpty()) item { Empty("Encara no heu finalitzat cap compra.") }
            items(l, key = { it.id }) { x ->
                val plan = remember(x) { Shopping.planned(x) }; val cmp = remember(s, x) { Shopping.compare(s, x) }
                SectionCard(x.name) {
                    Hint("${x.finishedAt?.let { Dates.format(java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneId.systemDefault()).toLocalDate()) } ?: ""} · ${plan.size} productes previstos, ${plan.count { it.bought }} comprats")
                    if (cmp == null) Hint("Cap tiquet vinculat: no es pot comparar amb la despesa real.") else {
                        StatRow({ Stat("Previst", Money.format(cmp.plannedCents), it) }, { Stat("Real", Money.format(cmp.realCents), it) })
                        if (cmp.unknownPrices > 0) Hint("${cmp.unknownPrices} productes previstos no tenien preu conegut.")
                        if (cmp.extra.isNotEmpty()) Hint("Fora de la llista: " + cmp.extra.joinToString()); if (cmp.missing.isNotEmpty()) Hint("No comprats: " + cmp.missing.joinToString())
                    }
                    TextButton({ s.activeList?.let { a -> val now = System.currentTimeMillis(); ui.vm.save(plan.filter { p -> Shopping.find(s.itemsOf(a.id), p.name, null) == null }.mapIndexed { i, p -> Shopping.newItem(s, a.id, ShoppingText.Parsed(p.name, p.qty, p.unit, true), ui.prefs.me, now + i) }, "Productes afegits a la compra activa") } }) { Text("Repetir aquesta compra") }
                }
            }
        }
    }
}
