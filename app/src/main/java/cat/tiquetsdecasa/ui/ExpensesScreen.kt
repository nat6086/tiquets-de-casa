package cat.tiquetsdecasa.ui

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import cat.tiquetsdecasa.core.*
import cat.tiquetsdecasa.scan.Ocr
import java.time.LocalDate
import java.time.LocalTime

@Composable fun CategoryPicker(ui: Ui, cat: String?, sub: String?, onPick: (String?, String?) -> Unit) {
    val s = ui.s; val c = s.category(cat); val subs = s.subcategories(c?.id)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Picker("Categoria", c, s.mainCategories, { it.name }) { onPick(it?.id, null) }
        if (subs.isNotEmpty()) Picker("Subcategoria", s.category(sub), subs, { it.name }, none = "Sense subcategoria") { onPick(c?.id, it?.id) }
    }
}
@Composable fun StorePicker(ui: Ui, id: String?, onPick: (String?) -> Unit) {
    val s = ui.s
    Picker("Establiment", s.storeById[id], s.stores.filter { !it.archived }.sortedBy { TextMatch.fold(it.name) }, { it.name }, none = "Sense establiment", onAdd = { n -> val st = Store(Ids.of("store", TextMatch.norm(n)), n, aliases = TextMatch.norm(n)); ui.vm.save(st); onPick(st.id) }) { onPick(it?.id) }
}

@Composable fun PhotoStrip(ui: Ui, names: String, onRemove: (() -> Unit)? = null) {
    names.split(',').mapNotNull { ui.app.files.photo(it) }.forEach { f ->
        val img = computed(f.path) { BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = 2 })?.asImageBitmap() }
        if (img != null) Image(img, "Fotografia desada", Modifier.fillMaxWidth().heightIn(max = 420.dp), contentScale = ContentScale.Fit)
        if (onRemove != null) TextButton(onRemove) { Text("Treure la fotografia") }
    }
}

// ---------- Historial ----------
@Composable fun ExpensesScreen(ui: Ui) {
    val s = ui.s; var f by remember { mutableStateOf(ExpenseFilter()) }; var filters by remember { mutableStateOf(false) }; var limit by remember { mutableIntStateOf(100) }
    val found = computed(s, f) { s.entries.filter { f.matches(s, it) } } ?: return
    val total = found.total(); val rows = remember(found) { found.groupBy { it.expense }.toList() }
    val dups = remember(s) { Ledger.pendingDuplicates(s) }
    ScreenColumn {
        item { OutlinedTextField(f.text, { f = f.copy(text = it) }, Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text("Cercar producte, botiga, nota…") }, leadingIcon = { Icon(Icons.Default.Search, null) },
            trailingIcon = { BadgedBox({ if (f.activeCount > 0) Badge { Text("${f.activeCount}") } }) { IconButton({ filters = true }) { Icon(Icons.Default.FilterList, "Filtres") } } }) }
        dups.forEach { (a, b) -> item(key = "dup${a.id}${b.id}") { SectionCard("Possible tiquet duplicat") {
            Text("${Export.title(s, a)}, ${Dates.format(a.date)}, ${Money.format(a.totalCents)}. N'hi ha dos d'iguals i ara compten tots dos.")
            Chips { AssistChip({ ui.go("expense/${a.id}") }, { Text("Veure el 1r") }); AssistChip({ ui.go("expense/${b.id}") }, { Text("Veure el 2n") }); AssistChip({ ui.vm.save(ExpenseOps.delete(s, b), "Duplicat eliminat") }, { Text("Eliminar el 2n") }); AssistChip({ ui.vm.save(a.copy(duplicateOk = true)) }, { Text("Són compres diferents") }) } } } }
        item { Hint("${rows.size} despeses · ${Money.format(total)}" + if (f.activeCount > 0 || f.text.isNotBlank()) " (filtrat)" else "") }
        if (rows.isEmpty()) item { Empty(if (s.expenses.isEmpty()) "Encara no hi ha cap despesa." else "Cap despesa compleix aquests filtres.", Icons.AutoMirrored.Filled.ReceiptLong) }
        items(rows.take(limit), key = { it.first.id }) { (e, l) -> ExpenseRow(ui, e, if (l.size == s.linesByExpense[e.id]?.count { it.kind == LineKind.PRODUCT }) e.totalCents else l.total()) }
        if (rows.size > limit) item { TextButton({ limit += 200 }) { Text("Mostrar-ne més") } }
    }
    if (filters) FilterSheet(ui, f, { filters = false }) { f = it }
}

@Composable fun FilterSheet(ui: Ui, f: ExpenseFilter, onDismiss: () -> Unit, onChange: (ExpenseFilter) -> Unit) {
    val s = ui.s; val people = s.persons.sortedBy { it.sort }
    var min by remember { mutableStateOf(f.minCents?.let { Money.input(it) } ?: "") }; var max by remember { mutableStateOf(f.maxCents?.let { Money.input(it) } ?: "") }
    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(true)) {
        ScreenColumn(Modifier.navigationBarsPadding()) {
            item { Row(verticalAlignment = Alignment.CenterVertically) { Text("Filtres", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge); TextButton({ onChange(ExpenseFilter(text = f.text)); onDismiss() }) { Text("Netejar") } } }
            item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { DateField("Des de", f.from?.let { LocalDate.ofEpochDay(it) }, Modifier.weight(1f), true) { onChange(f.copy(from = it?.toEpochDay())) }; DateField("Fins a", f.to?.let { LocalDate.ofEpochDay(it) }, Modifier.weight(1f), true) { onChange(f.copy(to = it?.toEpochDay())) } } }
            item { Picker("Categoria", s.category(f.categoryId), s.mainCategories, { it.name }, none = "Totes") { onChange(f.copy(categoryId = it?.id, subcategoryId = null)) } }
            if (s.subcategories(f.categoryId).isNotEmpty()) item { Picker("Subcategoria", s.category(f.subcategoryId), s.subcategories(f.categoryId), { it.name }, none = "Totes") { onChange(f.copy(subcategoryId = it?.id)) } }
            item { Picker("Establiment", s.storeById[f.storeId], s.stores.sortedBy { it.name }, { it.name }, none = "Tots") { onChange(f.copy(storeId = it?.id)) } }
            item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Picker("Qui ha pagat", s.personById[f.payerId], people.filter { it.payer }, { it.name }, Modifier.weight(1f), "Tothom") { onChange(f.copy(payerId = it?.id)) }; Picker("Per a qui", s.personById[f.beneficiaryId], people.filter { it.beneficiary }, { it.name }, Modifier.weight(1f), "Tothom") { onChange(f.copy(beneficiaryId = it?.id)) } } }
            item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Picker("Mascota", s.personById[f.petId], people.filter { it.kind == PersonKind.PET }, { it.name }, Modifier.weight(1f), "Totes") { onChange(f.copy(petId = it?.id)) }; Picker("Regal per a", s.personById[f.gifteeId], people.filter { it.kind != PersonKind.THING }, { it.name }, Modifier.weight(1f), "Tothom") { onChange(f.copy(gifteeId = it?.id)) } } }
            item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Field(min, { min = it; onChange(f.copy(minCents = Money.parse(it))) }, "Import mínim", Modifier.weight(1f), true); Field(max, { max = it; onChange(f.copy(maxCents = Money.parse(it))) }, "Import màxim", Modifier.weight(1f), true) } }
            item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Picker("Tipus", f.kind, ExpenseKind.entries, { it.label }, Modifier.weight(1f), "Tots") { onChange(f.copy(kind = it)) }; Picker("Planificació", f.planning, Planning.entries, { it.label }, Modifier.weight(1f), "Totes") { onChange(f.copy(planning = it)) } } }
            item { Button(onDismiss, Modifier.fillMaxWidth()) { Text("Veure els resultats") } }
        }
    }
}

// ---------- Detall ----------
@Composable fun ExpenseScreen(ui: Ui, id: String) {
    val s = ui.s; val e = s.expenseById[id]; var menu by remember { mutableStateOf(false) }; var toTemplate by remember { mutableStateOf(false) }
    if (e == null) { Column { TopBar("Despesa", ui.back); Empty("Aquesta despesa s'ha eliminat.") }; return }
    val lines = s.linesByExpense[id].orEmpty().sortedBy { it.sort }; val products = lines.filter { it.kind == LineKind.PRODUCT }; val multi = lines.size > 1 || e.kind == ExpenseKind.RECEIPT
    Column {
        TopBar(Export.title(s, e), ui.back) {
            IconButton({ ui.go(if (multi) "review/$id" else "manual/$id") }) { Icon(Icons.Default.Edit, "Editar") }
            IconButton({ menu = true }) { Icon(Icons.Default.MoreVert, "Més opcions") }
            DropdownMenu(menu, { menu = false }) {
                DropdownMenuItem({ Text("Duplicar") }, { menu = false; ui.vm.save(ExpenseOps.duplicate(s, e, ui.today.toEpochDay()), "Despesa duplicada amb data d'avui") })
                if (products.any { it.productId != null }) DropdownMenuItem({ Text("Afegir productes a una plantilla") }, { menu = false; toTemplate = true })
                DropdownMenuItem({ Text("Eliminar") }, { menu = false; ui.vm.save(ExpenseOps.delete(s, e), "Despesa eliminada"); ui.back() })
            }
        }
        ScreenColumn {
            item { SectionCard {
                Text(Money.format(e.totalCents), style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
                @Composable fun R(a: String, b: String?) { if (!b.isNullOrBlank()) Row { Hint(a, Modifier.width(120.dp)); Text(b, style = MaterialTheme.typography.bodyMedium) } }
                R("Data", Dates.format(e.date) + (e.minute?.let { " · " + Dates.time(it) } ?: "")); R("Tipus", e.kind.label); R("Establiment", e.storeId?.let { s.storeName(it) }); R("Ha pagat", s.personName(e.payerId)); R("Per a", s.personName(e.beneficiaryId)); R("Pagament", e.payMethod.label); R("Notes", e.notes)
                R("Marques", listOfNotNull("recurrent".takeIf { e.recurring }, "extraordinària".takeIf { e.extraordinary }).joinToString())
            } }
            if (Stats.isShopping(s, e)) item { SectionCard("Compra planificada o d'urgència?") {
                ChoiceChips(Planning.entries, e.planning, { it.label }) { ui.vm.save(e.copy(planning = it, planningConfirmed = it != Planning.NONE)) }
                if (!e.planningConfirmed) Stats.suggestPlanning(s, e, lines).let { if (it.planning != Planning.NONE) Hint("Suggeriment: ${it.planning.label.lowercase()}. ${it.reason}.") }
            } }
            item { SectionCard(if (multi) "Productes" else "Classificació") {
                val net = Ledger.netAmounts(lines)
                products.forEach { l ->
                    var open by remember { mutableStateOf(false) }
                    Column(Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Classificar") { open = !open }.padding(vertical = 6.dp)) {
                        Row { Text(l.name, Modifier.weight(1f)); Text(Money.format(net[l] ?: l.cents), fontWeight = FontWeight.SemiBold) }
                        Hint(listOfNotNull(if (l.qty != 1.0 || l.unit != MeasureUnit.U) Units.format(l.qty, l.unit) else null, s.categoryName(l.categoryId), l.subcategoryId?.let { s.categoryName(it) }, l.petIds.split(',').mapNotNull { s.personById[it]?.name }.joinToString().ifBlank { null }, l.gifteeId?.let { "regal per a ${s.personName(it)}" }, "fora de la llista".takeIf { l.offList }, l.necessity.label.lowercase().takeIf { l.necessity != Necessity.NONE }).joinToString(" · "))
                        if ((net[l] ?: l.cents) != l.cents) Hint("${Money.format(l.cents)} abans de descomptes")
                    }
                    if (open || !multi) ChoiceChips(Necessity.entries, l.necessity, { it.label }) { ui.vm.save(ExpenseOps.classify(l, it)) }
                }
                lines.filter { it.kind != LineKind.PRODUCT }.forEach { l -> Row { Hint(l.name, Modifier.weight(1f)); Hint(Money.format(l.cents)) } }
                if (multi) Hint("Toqueu un producte per dir si era necessari, prescindible o impulsiu.")
            } }
            if (e.photo.isNotBlank()) item { SectionCard("Tiquet original") { PhotoStrip(ui, e.photo) } }
        }
    }
    if (toTemplate) AddToTemplate(ui, products.filter { it.productId != null }) { toTemplate = false }
}

@Composable private fun AddToTemplate(ui: Ui, lines: List<ExpenseLine>, onDismiss: () -> Unit) {
    val s = ui.s; val chosen = remember { mutableStateMapOf<String, Boolean>() }; var t by remember { mutableStateOf(s.templates.minByOrNull { it.sort }) }
    AlertDialog(onDismiss, title = { Text("Afegir a una plantilla") }, text = {
        androidx.compose.foundation.lazy.LazyColumn {
            item { Picker("Plantilla", t, s.templates, { it.name }) { t = it } }
            items(lines) { l -> Row(Modifier.fillMaxWidth().clickable { chosen[l.id] = chosen[l.id] != true }, verticalAlignment = Alignment.CenterVertically) { Checkbox(chosen[l.id] == true, { chosen[l.id] = it }); Text(s.productById[l.productId]?.name ?: l.name) } }
        }
    }, confirmButton = { TextButton({
        val tp = t!!; val ex = s.templateItems.filter { it.templateId == tp.id }; val base = ex.maxOfOrNull { it.sort } ?: 0
        val new = lines.filter { chosen[it.id] == true }.mapNotNull { l -> s.productById[l.productId]?.let { p -> l to p } }.filter { (_, p) -> ex.none { TextMatch.tokens(it.name) == TextMatch.tokens(p.name) } }
            .mapIndexed { i, (l, p) -> TemplateItem(Ids.new(), tp.id, p.name, p.section.ifBlank { Sections.guess(p.name) }, l.qty, l.unit, sort = base + i + 1) }
        ui.vm.save(new, "${new.size} productes nous a «${tp.name}»"); onDismiss()
    }, enabled = t != null && chosen.values.any { it }) { Text("Afegir") } }, dismissButton = { TextButton(onDismiss) { Text("Cancel·lar") } })
}

// ---------- Despesa ràpida ----------
@Composable fun ManualScreen(ui: Ui, id: String) {
    val s = ui.s; val e = remember { s.expenseById[id] }; val l = remember { e?.let { s.linesByExpense[it.id]?.firstOrNull() } }
    if (id != "new" && e == null) { Column { TopBar("Despesa", ui.back); Empty("Aquesta despesa s'ha eliminat.") }; return }
    val now = remember { LocalTime.now() }
    var amount by remember { mutableStateOf(e?.let { Money.input(kotlin.math.abs(it.totalCents)) } ?: "") }
    var m by remember { mutableStateOf(ExpenseOps.Manual(0, l?.categoryId ?: "", l?.subcategoryId, l?.name?.takeIf { it != s.categoryName(l.subcategoryId ?: l.categoryId) } ?: "", e?.storeId, e?.date ?: ui.today.toEpochDay(), if (e != null) e.minute else now.hour * 60 + now.minute, e?.payerId ?: ui.prefs.me,
        e?.beneficiaryId ?: "per_familia", e?.payMethod ?: PayMethod.CARD, e?.notes ?: "", e?.photo ?: "", l?.necessity ?: Necessity.NONE, e?.planning ?: Planning.NONE, e?.recurring ?: false, e?.extraordinary ?: false, l?.petIds?.split(',')?.filter { it.isNotBlank() } ?: emptyList(), l?.gifteeId, e?.kind == ExpenseKind.REFUND, e?.kind == ExpenseKind.INVOICE)) }
    var more by remember { mutableStateOf(e != null) }; val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (e == null) focus.requestFocus() }
    val cents = Money.parse(amount) ?: 0; val people = s.persons.filter { !it.archived }.sortedBy { it.sort }
    val freq = remember(s) { s.entries.asSequence().take(200).groupingBy { it.categoryId }.eachCount() }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u -> if (u != null) ui.vm.work { m = m.copy(photo = ui.app.files.savePhoto(Ocr.load(ui.app, u, 1800))) } }
    Column {
        TopBar(if (e == null) "Despesa ràpida" else "Editar la despesa", ui.back)
        ScreenColumn {
            item { OutlinedTextField(amount, { amount = it }, Modifier.fillMaxWidth().focusRequester(focus), label = { Text("Import") }, suffix = { Text("€") }, singleLine = true, textStyle = MaterialTheme.typography.headlineMedium, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), isError = amount.isNotBlank() && cents <= 0) }
            item { Hint("Categoria"); FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { s.mainCategories.sortedByDescending { freq[it.id] ?: 0 }.forEach { c -> FilterChip(s.category(m.categoryId)?.id == c.id, { m = m.copy(categoryId = c.id, subcategoryId = null) }, { Text(c.name) }, leadingIcon = { Icon(iconOf(c), null, Modifier.size(18.dp)) }) } } }
            val subs = s.subcategories(s.category(m.categoryId)?.id)
            if (subs.isNotEmpty()) item { Hint("Subcategoria (opcional)"); ChoiceChips(subs, s.category(m.subcategoryId), { it.name }) { m = m.copy(subcategoryId = if (m.subcategoryId == it.id) null else it.id) } }
            if (m.categoryId == "cat_mascotes") item { Hint("Per a quines mascotes?"); Chips { people.filter { it.kind == PersonKind.PET }.forEach { p -> FilterChip(p.id in m.petIds, { m = m.copy(petIds = if (p.id in m.petIds) m.petIds - p.id else m.petIds + p.id) }, { Text(p.name) }) } } }
            if (m.categoryId == "cat_regals") item { Picker("Destinatari del regal", s.personById[m.gifteeId], people.filter { it.kind != PersonKind.THING }, { it.name }, none = "Sense indicar", onAdd = { n -> val p = Person(Ids.new(), n, PersonKind.GIFTEE, beneficiary = false, sort = 100); ui.vm.save(p); m = m.copy(gifteeId = p.id) }) { m = m.copy(gifteeId = it?.id) } }
            item { Button({ ui.vm.save(ExpenseOps.save(ui.s, m.copy(cents = cents), e), "Despesa desada"); ui.back() }, Modifier.fillMaxWidth().height(52.dp), enabled = cents > 0 && m.categoryId.isNotBlank()) { Text("Desar") } }
            item { TextButton({ more = !more }) { Text(if (more) "Menys detalls" else "Més detalls (opcional)"); Icon(if (more) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null) } }
            if (more) {
                item { Field(m.name, { n ->
                    // Recorda com es va classificar aquest concepte l'última vegada.
                    val r = s.rules.firstOrNull { it.text == TextMatch.norm(n) && n.isNotBlank() }
                    m = m.copy(name = n).let { x -> if (r?.categoryId != null && x.categoryId.isBlank()) x.copy(categoryId = r.categoryId.orEmpty(), subcategoryId = r.subcategoryId) else x }.let { x -> if (r != null && x.necessity == Necessity.NONE) x.copy(necessity = r.necessity) else x }
                }, "Concepte") }
                item { StorePicker(ui, m.storeId) { m = m.copy(storeId = it) } }
                item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { DateField("Data", LocalDate.ofEpochDay(m.date), Modifier.weight(1.4f)) { m = m.copy(date = (it ?: ui.today).toEpochDay()) }; TimeField(m.minute, Modifier.weight(1f)) { m = m.copy(minute = it) } } }
                item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Picker("Qui ha pagat", s.personById[m.payerId], people.filter { it.payer }, { it.name }, Modifier.weight(1f), "Sense indicar") { m = m.copy(payerId = it?.id) }; Picker("Per a qui", s.personById[m.beneficiaryId], people.filter { it.beneficiary }, { it.name }, Modifier.weight(1f), "Sense indicar") { m = m.copy(beneficiaryId = it?.id) } } }
                item { Hint("Mètode de pagament"); ChoiceChips(PayMethod.entries, m.payMethod, { it.label }) { m = m.copy(payMethod = it) } }
                item { Hint("Era necessari?"); ChoiceChips(Necessity.entries, m.necessity, { it.label }) { m = m.copy(necessity = it) } }
                item { Hint("Planificació"); ChoiceChips(Planning.entries, m.planning, { it.label }) { m = m.copy(planning = it) } }
                item { SwitchRow("Despesa recurrent", m.recurring) { m = m.copy(recurring = it) }; SwitchRow("Puntual i extraordinària", m.extraordinary, "No s'extrapola a la previsió del mes.") { m = m.copy(extraordinary = it) }; SwitchRow("És una devolució", m.refund, "Resta de la despesa.") { m = m.copy(refund = it, invoice = false) }; SwitchRow("És una factura", m.invoice) { m = m.copy(invoice = it, refund = false) } }
                item { Field(m.notes, { m = m.copy(notes = it) }, "Notes", single = false) }
                item { PhotoStrip(ui, m.photo) { m = m.copy(photo = "") }; TextButton({ pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text("Afegir una fotografia") } }
            }
        }
    }
}

@Composable fun TimeField(minute: Int?, modifier: Modifier = Modifier, onChange: (Int?) -> Unit) {
    var t by remember { mutableStateOf(minute?.let { Dates.time(it) } ?: "") }
    val v = Regex("^([01]?\\d|2[0-3])[:.]([0-5]\\d)$").find(t.trim())?.let { it.groupValues[1].toInt() * 60 + it.groupValues[2].toInt() }
    Field(t, { t = it; val x = Regex("^([01]?\\d|2[0-3])[:.]([0-5]\\d)$").find(it.trim()); if (x != null) onChange(x.groupValues[1].toInt() * 60 + x.groupValues[2].toInt()) else if (it.isBlank()) onChange(null) }, "Hora", modifier, error = t.isNotBlank() && v == null)
}
