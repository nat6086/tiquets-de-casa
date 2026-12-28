package cat.tiquetsdecasa.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cat.tiquetsdecasa.BuildConfig
import cat.tiquetsdecasa.core.*
import cat.tiquetsdecasa.data.ThemeMode
import cat.tiquetsdecasa.work.BudgetWorker
import java.time.LocalDate

private data class Section(val id: String, val title: String, val hint: String, val icon: ImageVector)
private val sections = listOf(
    Section("profile", "Perfil i aspecte", "Qui fa servir aquest mòbil, mode clar i fosc", Icons.Default.Person), Section("people", "Família i persones", "Qui paga, per a qui i regals", Icons.Default.Groups), Section("pets", "Mascotes", "Crear i editar mascotes", Icons.Default.Pets),
    Section("budgets", "Pressupostos", "Mensuals, anuals i avisos", Icons.Default.Savings), Section("categories", "Categories", "Crear, fusionar, ordenar i arxivar", Icons.Default.Category), Section("stores", "Establiments", "Supermercats i textos dels tiquets", Icons.Default.Store),
    Section("templates", "Plantilles", "Compres habituals", Icons.Default.Checklist), Section("period", "Període i càlculs", "Inici del mes, cobrament i llindars", Icons.Default.CalendarMonth), Section("ants", "Detector de despeses formiga", "Imports, repeticions i dies", Icons.Default.Search),
    Section("notifications", "Notificacions", "Avisos de pressupost", Icons.Default.Notifications), Section("sync", "Casa compartida", "Sincronitzar amb un altre mòbil", Icons.Default.Sync), Section("backup", "Còpies i exportació", "Desar, restaurar, Excel, CSV i PDF", Icons.Default.Backup),
    Section("privacy", "Privacitat", "Què es desa i on", Icons.Default.Lock), Section("about", "Informació", "Versió i demostració", Icons.Default.Info),
)

@Composable fun SettingsScreen(ui: Ui, section: String) {
    val sec = sections.firstOrNull { it.id == section }
    Column {
        TopBar(sec?.title ?: "Configuració", ui.back)
        when (section) {
            "profile" -> Profile(ui); "people" -> People(ui, false); "pets" -> People(ui, true); "budgets" -> Budgets(ui); "categories" -> Categories(ui); "stores" -> Stores(ui); "templates" -> TemplatesTab(ui); "period" -> PeriodSettings(ui); "ants" -> AntSettings(ui)
            "notifications" -> Notifications(ui); "sync" -> SyncSettings(ui); "backup" -> BackupSettings(ui); "privacy" -> Privacy(ui); "about" -> About(ui)
            else -> ScreenColumn { sections.forEach { x -> item(key = x.id) { Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { ui.go("settings/${x.id}") }.heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) { Icon(x.icon, null, tint = MaterialTheme.colorScheme.primary); Column(Modifier.weight(1f)) { Text(x.title); Hint(x.hint) }; Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) } } } }
        }
    }
}

@Composable private fun Profile(ui: Ui) = ScreenColumn {
    item { SectionCard("Aquest mòbil és de…") { ChoiceChips(ui.s.persons.filter { it.payer && it.kind == PersonKind.ADULT && !it.archived }.sortedBy { it.sort }, ui.s.personById[ui.prefs.me], { it.name }) { p -> ui.vm.setPrefs { it.copy(me = p.id) } }; Hint("S'usa com a pagador per defecte i per indicar qui afegeix o compra cada producte. Podeu canviar els noms a Família i persones.") } }
    item { SectionCard("Aspecte") { ChoiceChips(ThemeMode.entries, ui.prefs.theme, { it.label }) { m -> ui.vm.setPrefs { it.copy(theme = m) } } } }
    item { SectionCard("Tiquets") { SwitchRow("Desar les fotografies per defecte", ui.prefs.keepPhotos, "Es queden en aquest mòbil.") { v -> ui.vm.setPrefs { it.copy(keepPhotos = v) } } } }
    item { SectionCard("Moneda") { Hint("Euros (€), amb format 1.234,56 € i dates DD/MM/AAAA.") } }
}

@Composable private fun People(ui: Ui, pets: Boolean) {
    val s = ui.s; var edit by remember { mutableStateOf<Person?>(null) }
    ScreenColumn {
        s.persons.filter { (it.kind == PersonKind.PET) == pets }.sortedWith(compareBy({ it.archived }, { it.sort })).forEach { p -> item(key = p.id) { Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { edit = p }.heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text(p.name + if (p.archived) " (arxivat)" else ""); Hint(if (pets) p.species.ifBlank { "Mascota" } else listOfNotNull(p.kind.label, "paga".takeIf { p.payer }, "rep despeses".takeIf { p.beneficiary }).joinToString(" · ")) }
            if (pets) Hint(Money.format(remember(s, p.id) { s.entries.filter { p.id in it.pets }.sumOf { it.cents / it.pets.size } })) ; Icon(Icons.Default.Edit, "Editar") } } }
        if (pets) item { Hint("L'import és el total històric. Si una despesa és de diverses mascotes, es reparteix a parts iguals.") }
        item { FilledTonalButton({ edit = Person(Ids.new(), kind = if (pets) PersonKind.PET else PersonKind.ADULT, sort = (s.persons.maxOfOrNull { it.sort } ?: 0) + 1) }) { Text(if (pets) "Afegir una mascota" else "Afegir una persona") } }
    }
    edit?.let { e -> var p by remember(e) { mutableStateOf(e) }
        AlertDialog({ edit = null }, title = { Text(if (e.name.isBlank()) "Nou" else e.name) }, text = { Column {
            Field(p.name, { p = p.copy(name = it) }, "Nom")
            if (pets) Field(p.species, { p = p.copy(species = it) }, "Espècie o raça") else { Picker("Tipus", p.kind, PersonKind.entries.filter { it != PersonKind.PET }, { it.label }) { p = p.copy(kind = it ?: p.kind) }; SwitchRow("Pot pagar", p.payer) { p = p.copy(payer = it) } }
            SwitchRow("Pot rebre despeses", p.beneficiary) { p = p.copy(beneficiary = it) }; SwitchRow("Arxivat", p.archived, "Conserva l'historial.") { p = p.copy(archived = it) }
        } }, confirmButton = { TextButton({ ui.vm.save(p.copy(name = p.name.trim())); edit = null }, enabled = p.name.isNotBlank()) { Text("Desar") } }, dismissButton = { TextButton({ edit = null }) { Text("Cancel·lar") } }) }
}

@Composable private fun Budgets(ui: Ui) {
    val s = ui.s; val sig = LocalSignal.current; var edit by remember { mutableStateOf<Budget?>(null) }
    val st = computed(s, ui.today) { s.budgets.sortedBy { if (it.id == Stats.FAMILY_BUDGET) "" else it.name }.map { Stats.budgetState(s, it, ui.today) } } ?: return
    ScreenColumn {
        st.forEach { b -> item(key = b.budget.id) { SectionCard(b.budget.name, action = { IconButton({ edit = b.budget }) { Icon(Icons.Default.Edit, "Editar") } }) {
            if (b.budget.cents <= 0) Hint("Sense import. Toqueu el llapis per definir-lo.") else {
                val col = when { b.percent >= 100 -> sig.bad; b.percent >= 85 -> sig.warn; else -> sig.good }
                LinearProgressIndicator(progress = { (b.percent / 100f).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().height(8.dp), color = col, trackColor = MaterialTheme.colorScheme.surfaceVariant)
                StatRow({ Stat("Assignat", Money.format(b.budget.cents), it) }, { Stat("Gastat (${b.percent}%)", Money.format(b.spent), it, col) }, { Stat("Disponible", Money.format(b.available), it) })
                StatRow({ Stat(if (b.reliable) "Previsió" else "Previsió (poc fiable)", Money.format(b.forecast), it) }, { Stat("Desviació prevista", Money.signed(b.deviation), it) }, { Stat("Període", b.budget.period.label, it) })
            } } } }
        val missing = listOf("cat_regals" to "Regals", "cat_mascotes" to "Mascotes", "cat_cotxe" to "Manteniment del cotxe").filter { (c, _) -> s.budgets.none { it.categoryId == c && it.period == BudgetPeriod.YEAR } }
        if (missing.isNotEmpty()) item { Hint("Pressupostos anuals suggerits"); Chips { missing.forEach { (c, n) -> AssistChip({ edit = Budget(Ids.of("budget", "year|$c"), "$n (anual)", BudgetPeriod.YEAR, 0, c) }, { Text(n) }) } } }
        item { FilledTonalButton({ edit = Budget(Ids.new(), "") }) { Text("Pressupost nou") } }
    }
    edit?.let { e -> var b by remember(e) { mutableStateOf(e) }; var c by remember(e) { mutableStateOf(if (e.cents > 0) Money.input(e.cents) else "") }; val family = e.id == Stats.FAMILY_BUDGET
        ModalBottomSheet({ edit = null }, sheetState = rememberModalBottomSheetState(true)) { ScreenColumn(Modifier.navigationBarsPadding()) {
            item { Field(b.name, { b = b.copy(name = it) }, "Nom") }; item { Field(c, { c = it }, "Import", number = true, suffix = "€") }
            if (!family) { item { ChoiceChips(BudgetPeriod.entries, b.period, { it.label }) { b = b.copy(period = it) } }; item { Picker("Categoria", s.category(b.categoryId)?.let { x -> s.category(x.parentId) ?: x }, s.mainCategories, { it.name }, none = "Totes les despeses") { b = b.copy(categoryId = it?.id) } }
                val top = s.category(b.categoryId)?.let { it.parentId ?: it.id }; if (s.subcategories(top).isNotEmpty()) item { Picker("Subcategoria", s.category(b.categoryId)?.takeIf { it.parentId != null }, s.subcategories(top), { it.name }, none = "Totes") { b = b.copy(categoryId = it?.id ?: top) } } }
            item { SwitchRow("Avisar al 70%", b.warn70) { b = b.copy(warn70 = it) }; SwitchRow("Avisar al 85%", b.warn85) { b = b.copy(warn85 = it) }; SwitchRow("Avisar al 100%", b.warn100) { b = b.copy(warn100 = it) } }
            item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { if (!family && s.budgets.any { it.id == e.id }) OutlinedButton({ ui.vm.save(e.copy(deleted = true), message = "Pressupost eliminat"); edit = null }) { Text("Eliminar") }; Button({ ui.vm.save(b.copy(name = b.name.trim(), cents = Money.parse(c)!!)); edit = null }, Modifier.weight(1f), enabled = b.name.isNotBlank() && (Money.parse(c) ?: 0) > 0) { Text("Desar") } } }
        } } }
}

@Composable private fun Categories(ui: Ui) {
    val s = ui.s; var parent by remember { mutableStateOf<String?>(null) }; var edit by remember { mutableStateOf<Category?>(null) }; var merge by remember { mutableStateOf<Category?>(null) }
    val p = s.category(parent); val list = if (p == null) s.mainCategories else s.subcategories(p.id)
    val archived = s.categories.filter { it.archived && it.mergedInto == null && it.parentId == p?.id }
    fun move(i: Int, d: Int) { val l = list.toMutableList(); val x = l.removeAt(i); l.add(i + d, x); ui.vm.save(l.mapIndexed { k, c -> c.copy(sort = k) }) }
    ScreenColumn {
        if (p != null) item { TextButton({ parent = null }) { Text("← Totes les categories") }; Text(p.name, style = MaterialTheme.typography.titleLarge) }
        list.forEachIndexed { i, c -> item(key = c.id) { Row(verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).clickable(role = Role.Button) { if (p == null) parent = c.id else edit = c }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) { Box(Modifier.size(28.dp).background(Color(c.color), CircleShape), contentAlignment = Alignment.Center) { Icon(iconOf(c), null, Modifier.size(16.dp), tint = Color.White) }; Column { Text(c.name); if (p == null) Hint("${s.subcategories(c.id).size} subcategories") } }
            IconButton({ move(i, -1) }, enabled = i > 0) { Icon(Icons.Default.KeyboardArrowUp, "Pujar ${c.name}") }; IconButton({ move(i, 1) }, enabled = i < list.size - 1) { Icon(Icons.Default.KeyboardArrowDown, "Baixar ${c.name}") }; IconButton({ edit = c }) { Icon(Icons.Default.Edit, "Editar ${c.name}") } } } }
        item { FilledTonalButton({ edit = Category(Ids.new(), parentId = p?.id, icon = p?.icon ?: "category", color = p?.color ?: 0xFF607D8B, sort = list.size) }) { Text(if (p == null) "Categoria nova" else "Subcategoria nova") } }
        if (archived.isNotEmpty()) item { SectionCard("Arxivades") { archived.forEach { c -> Row(verticalAlignment = Alignment.CenterVertically) { Text(c.name, Modifier.weight(1f)); TextButton({ ui.vm.save(c.copy(archived = false)) }) { Text("Recuperar") } } } } }
    }
    edit?.let { e -> var c by remember(e) { mutableStateOf(e) }; val exists = s.categories.any { it.id == e.id }
        AlertDialog({ edit = null }, title = { Text(if (exists) "Editar" else "Nova") }, text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Field(c.name, { c = c.copy(name = it) }, "Nom")
            if (c.parentId == null) { FlowRow { categoryIcons.forEach { (k, v) -> IconButton({ c = c.copy(icon = k) }) { Icon(v, k, tint = if (c.icon == k) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline) } } }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { listOf(0xFF2E7D32, 0xFF0288D1, 0xFFAB47BC, 0xFFEF6C00, 0xFFE53935, 0xFFFBC02D, 0xFF8D6E63, 0xFF546E7A, 0xFFEC407A, 0xFF26A69A).forEach { k -> Box(Modifier.size(40.dp).clickable(onClickLabel = "Triar aquest color") { c = c.copy(color = k) }.padding(if (c.color == k) 0.dp else 6.dp).background(Color(k), CircleShape)) } } }
            SwitchRow("Essencial", c.essential, "El detector no en proposarà mai l'eliminació.") { c = c.copy(essential = it) }
            if (exists) Row { TextButton({ ui.vm.save(e.copy(archived = true), message = "Arxivada. L'historial es conserva."); edit = null }, enabled = e.id != Ledger.OTHER) { Text("Arxivar") }; TextButton({ merge = e; edit = null }, enabled = e.id != Ledger.OTHER) { Text("Fusionar amb…") } }
        } }, confirmButton = { TextButton({ ui.vm.save(c.copy(name = c.name.trim())); edit = null }, enabled = c.name.isNotBlank()) { Text("Desar") } }, dismissButton = { TextButton({ edit = null }) { Text("Cancel·lar") } }) }
    merge?.let { m -> var into by remember(m) { mutableStateOf<Category?>(null) }; val opts = (if (m.parentId == null) s.mainCategories else s.subcategories(m.parentId)).filter { it.id != m.id }
        AlertDialog({ merge = null }, title = { Text("Fusionar «${m.name}»") }, text = { Column { Picker("Amb quina?", into, opts, { it.name }) { into = it }; Hint("Totes les despeses de «${m.name}», també les antigues, comptaran a la categoria triada.") } }, confirmButton = { TextButton({ ui.vm.save(ExpenseOps.mergeCategory(s, m, into!!), "Categories fusionades"); parent = null; merge = null }, enabled = into != null) { Text("Fusionar") } }, dismissButton = { TextButton({ merge = null }) { Text("Cancel·lar") } }) }
}

@Composable private fun Stores(ui: Ui) {
    val s = ui.s; var edit by remember { mutableStateOf<Store?>(null) }
    ScreenColumn {
        s.stores.sortedWith(compareBy({ it.archived }, { !it.supermarket }, { TextMatch.fold(it.name) })).forEach { x -> item(key = x.id) { Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { edit = x }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text(x.name + if (x.archived) " (arxivat)" else ""); Hint(listOfNotNull("supermercat".takeIf { x.supermarket }, "basar".takeIf { x.bazaar }, x.categoryId?.let { s.categoryName(it) }).joinToString(" · ")) }; Icon(Icons.Default.Edit, "Editar") } } }
        item { FilledTonalButton({ edit = Store(Ids.new()) }) { Text("Establiment nou") } }
    }
    edit?.let { e -> var x by remember(e) { mutableStateOf(e) }
        AlertDialog({ edit = null }, title = { Text(e.name.ifBlank { "Establiment nou" }) }, text = { Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Field(x.name, { x = x.copy(name = it) }, "Nom"); Field(x.aliases, { x = x.copy(aliases = it) }, "Textos al tiquet, separats per |")
            Picker("Categoria habitual", s.category(x.categoryId), s.mainCategories, { it.name }, none = "Segons cada producte") { x = x.copy(categoryId = it?.id) }
            SwitchRow("És un supermercat", x.supermarket) { x = x.copy(supermarket = it) }; SwitchRow("És un basar", x.bazaar) { x = x.copy(bazaar = it) }; SwitchRow("Arxivat", x.archived) { x = x.copy(archived = it) }
        } }, confirmButton = { TextButton({ ui.vm.save(x.copy(name = x.name.trim(), aliases = x.aliases.ifBlank { TextMatch.norm(x.name) })); edit = null }, enabled = x.name.isNotBlank()) { Text("Desar") } }, dismissButton = { TextButton({ edit = null }) { Text("Cancel·lar") } }) }
}

/** Fila numèrica que valida abans de desar. */
@Composable private fun NumberRow(title: String, value: String, hint: String? = null, money: Boolean = false, range: IntRange = 0..100000, onSave: (Long) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { open = true }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text(title); if (hint != null) Hint(hint) }; Text(value, fontWeight = FontWeight.SemiBold) }
    if (open) AskText(title, value.replace(Regex("[^0-9,]"), ""), if (money) "Euros" else "Valor (${range.first}–${range.last})", true, { t -> if (money) (Money.parse(t) ?: -1) >= 0 else t.trim().toIntOrNull() in range }, { open = false }) { t -> onSave(if (money) Money.parse(t)!! else t.trim().toLong()) }
}
private fun Ui.setting(k: String, v: Long) = vm.save(Setting(k, v.toString()))

@Composable private fun PeriodSettings(ui: Ui) { val c = ui.s.config; ScreenColumn {
    item { SectionCard("Període pressupostari") { NumberRow("El mes comença el dia", "${c.periodStartDay}", "Si el mes no té aquest dia, comença l'últim.", range = 1..31) { ui.setting("periodStartDay", it) }; NumberRow("Dia de cobrament de la nòmina", c.payday?.toString() ?: "No indicat", "Opcional: 0 per treure'l.", range = 0..31) { ui.setting("payday", it) } } }
    item { SectionCard("Calendari de calor") { NumberRow("Verd fins a", Money.format(c.heat1), money = true) { ui.setting("heat1", it) }; NumberRow("Groc fins a", Money.format(c.heat2), money = true) { ui.setting("heat2", it) }; NumberRow("Taronja fins a", Money.format(c.heat3), money = true) { ui.setting("heat3", it) } } }
    item { SectionCard("Preus i compres") { NumberRow("Antiguitat màxima dels preus (dies)", "${c.priceMaxAgeDays}", "Per comparar la cistella entre supermercats.", range = 1..3650) { ui.setting("priceMaxAgeDays", it) }; Text("Espera per defecte abans d'una compra no urgent"); ChoiceChips(listOf(0, 24, 48, 72), c.wishWaitHours, { if (it == 0) "Cap" else "$it h" }) { ui.setting("wishWaitHours", it.toLong()) } } }
} }

@Composable private fun AntSettings(ui: Ui) { val c = ui.s.config; ScreenColumn { item { SectionCard("Regles del detector") {
    NumberRow("Import màxim d'una despesa petita", Money.format(c.antMaxCents), money = true) { ui.setting("antMaxCents", it) }; NumberRow("Repeticions mínimes", "${c.antMinRepeats}", range = 1..100) { ui.setting("antMinRepeats", it) }; NumberRow("Import acumulat mínim per avisar", Money.format(c.antMinTotalCents), money = true) { ui.setting("antMinTotalCents", it) }
    NumberRow("Dies d'anàlisi", "${c.antDays}", range = 7..365) { ui.setting("antDays", it) }; NumberRow("Mesos d'historial per comparar", "${c.antHistoryMonths}", range = 1..12) { ui.setting("antHistoryMonths", it) }
    Hint("Medicaments, vacunes, antiparasitaris, veterinari i productes essencials no es proposen mai.") } } } }

@Composable private fun Notifications(ui: Ui) {
    fun set(on: Boolean) { ui.vm.setPrefs { it.copy(notifications = on) }; BudgetWorker.schedule(ui.app, on) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) set(true) else ui.vm.say("Android no ha donat permís. El podeu activar als ajustos del mòbil.") }
    ScreenColumn { item { SectionCard { SwitchRow("Avisos de pressupost", ui.prefs.notifications, "Una notificació quan s'arriba a un llindar actiu. Els mateixos avisos són sempre a Inici.") { v -> if (v && Build.VERSION.SDK_INT >= 33 && !BudgetWorker.allowed(ui.app)) ask.launch(Manifest.permission.POST_NOTIFICATIONS) else set(v) } } } }
}

@Composable private fun BackupSettings(ui: Ui) {
    val vm = ui.vm; val app = ui.app; val stamp = ui.today.toString(); var loaded by remember { mutableStateOf<cat.tiquetsdecasa.data.Files.Loaded?>(null) }; var all by remember { mutableStateOf(false) }; var autos by remember { mutableStateOf(app.files.autoBackups()) }; var month by remember { mutableStateOf(ui.period) }
    val saveTo = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { u -> if (u != null) vm.work { (app.contentResolver.openOutputStream(u) ?: error("No es pot escriure el fitxer")).use { app.files.writeBackup(app.repo, it) }; vm.say("Còpia desada") } }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u -> if (u != null) vm.work { loaded = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { app.files.readBackup(app.files.open(u)) } } }
    ScreenColumn {
        if (vm.busy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        item { SectionCard("Còpia de seguretat") { Hint("Inclou totes les dades i les fotografies d'aquest mòbil. No està xifrada: deseu-la en un lloc segur."); Button({ saveTo.launch("tiquets-de-casa-$stamp.zip") }, Modifier.fillMaxWidth()) { Text("Crear una còpia") }; OutlinedButton({ open.launch(arrayOf("application/zip", "application/json", "application/octet-stream")) }, Modifier.fillMaxWidth()) { Text("Restaurar una còpia") } } }
        if (autos.isNotEmpty()) item { SectionCard("Còpies automàtiques") { Hint("Es creen abans de restaurar o d'unir-se a una casa."); autos.forEach { f -> Row(verticalAlignment = Alignment.CenterVertically) { Text(java.time.Instant.ofEpochMilli(f.lastModified()).atZone(java.time.ZoneId.systemDefault()).let { Dates.format(it.toLocalDate()) + " " + Dates.time(it.hour * 60 + it.minute) }, Modifier.weight(1f)); TextButton({ vm.work { loaded = app.files.readBackup(f.inputStream()) } }) { Text("Restaurar") } } } } }
        item { SectionCard("Exportar despeses") { SwitchRow("Tot l'historial", all, if (all) null else "Només ${ui.period.label(ui.s.config.periodStartDay)}") { all = it }
            val e = if (all) ui.s.entries else ui.s.entries.between(ui.period)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { FilledTonalButton({ vm.work { vm.start(app.files.shareFile("despeses-$stamp.xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet") { it.write(Export.xlsx(ui.s, e)) }) } }, enabled = e.isNotEmpty()) { Text("Excel") }; FilledTonalButton({ vm.work { vm.start(app.files.shareFile("despeses-$stamp.csv", "text/csv") { it.write(Export.csv(ui.s, e).toByteArray()) }) } }, enabled = e.isNotEmpty()) { Text("CSV") } }
            if (e.isEmpty()) Hint("No hi ha despeses en aquest període.") } }
        item { SectionCard("Informe mensual en PDF") { PeriodSelector(ui, month) { month = it }; FilledTonalButton({ vm.work { vm.start(app.files.shareFile("informe-${month.start}.pdf", "application/pdf") { app.files.pdf(Export.monthly(ui.s, month, ui.today), it) }) } }) { Text("Crear l'informe") } } }
    }
    loaded?.let { l -> when (val c = l.check) {
        is Backup.Check.Invalid -> AlertDialog({ loaded = null }, title = { Text("No es pot restaurar") }, text = { Text(c.reason + " No s'ha canviat res.") }, confirmButton = { TextButton({ loaded = null }) { Text("D'acord") } })
        is Backup.Check.Ok -> if (c.house.isNotBlank() && ui.prefs.houseId.isNotBlank() && c.house != ui.prefs.houseId) AlertDialog({ loaded = null }, title = { Text("No es pot restaurar") }, text = { Text(cat.tiquetsdecasa.data.Files.OTHER_HOUSE + " No s'ha canviat res.") }, confirmButton = { TextButton({ loaded = null }) { Text("D'acord") } })
        else Confirm("Restaurar aquesta còpia?", "Del ${Dates.format(java.time.Instant.ofEpochMilli(c.createdAt).atZone(java.time.ZoneId.systemDefault()).toLocalDate())} (versió ${c.app}): ${c.summary["expense"] ?: 0} despeses, ${c.summary["product"] ?: 0} productes i ${c.summary["template"] ?: 0} plantilles.\n\nSubstituirà les dades actuals" + (if (ui.prefs.syncOn) ", també al mòbil sincronitzat" else "") + ". Abans se'n farà una còpia automàtica.", "Restaurar", { loaded = null }) { vm.work { app.files.restore(app.repo, l); autos = app.files.autoBackups(); vm.say("Còpia restaurada") } }
    } }
}

@Composable private fun Privacy(ui: Ui) = ScreenColumn { item { SectionCard { listOf("Totes les dades es desen en aquest mòbil i l'aplicació funciona sense connexió.", "La lectura de tiquets es fa dins del dispositiu. Cap imatge s'envia enlloc per reconèixer-la.", "Les fotografies no se sincronitzen mai: queden al mòbil que les ha fet i a les còpies que creeu.",
    "Si activeu la casa compartida, les despeses, llistes i preus es desen al vostre propi projecte de Firebase, accessible només als membres que confirmeu.", "La veu fa servir el reconeixement del vostre dispositiu, que pot dependre del seu fabricant.", "No hi ha publicitat ni analítica d'ús.").forEach { Text(it) } } } }

@Composable private fun About(ui: Ui) { var ask by remember { mutableStateOf(false) }; ScreenColumn {
    item { SectionCard("Tiquets de casa") { Text("Versió ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"); Hint("${ui.s.expenses.size} despeses · ${ui.s.products.size} productes · format de còpia ${Backup.VERSION}") } }
    item { SectionCard("Mode de demostració") { Hint("Obre l'aplicació amb dades fictícies en una base de dades a part. Les vostres dades no es toquen."); FilledTonalButton({ ask = true }) { Text(if (ui.prefs.demo) "Tornar a les meves dades" else "Obrir la demostració") } } }
}; if (ask) Confirm(if (ui.prefs.demo) "Tornar a les dades reals?" else "Obrir la demostració?", "L'aplicació es reiniciarà.", "Continuar", { ask = false }) { ui.vm.run { ui.app.setDemo(!ui.prefs.demo) } } }
