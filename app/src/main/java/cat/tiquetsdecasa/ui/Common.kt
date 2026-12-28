package cat.tiquetsdecasa.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cat.tiquetsdecasa.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

/** Calcula fora del fil de la interfície i conserva el valor anterior mentre es refà. */
@Composable fun <T> computed(vararg keys: Any?, block: () -> T): T? {
    var v by remember { mutableStateOf<T?>(null) }
    LaunchedEffect(*keys) { v = withContext(Dispatchers.Default) { block() } }
    return v
}

val categoryIcons: Map<String, ImageVector> = mapOf(
    "restaurant_menu" to Icons.Default.RestaurantMenu, "cleaning_services" to Icons.Default.CleaningServices, "spa" to Icons.Default.Spa, "checkroom" to Icons.Default.Checkroom, "directions_car" to Icons.Default.DirectionsCar,
    "local_cafe" to Icons.Default.LocalCafe, "chair" to Icons.Default.Chair, "build" to Icons.Default.Build, "school" to Icons.Default.School, "work" to Icons.Default.Work, "pets" to Icons.Default.Pets, "medical_services" to Icons.Default.MedicalServices,
    "card_giftcard" to Icons.Default.CardGiftcard, "local_activity" to Icons.Default.LocalActivity, "devices" to Icons.Default.Devices, "subscriptions" to Icons.Default.Subscriptions, "flight" to Icons.Default.Flight, "category" to Icons.Default.Category,
    "savings" to Icons.Default.Savings, "home" to Icons.Default.Home, "child_care" to Icons.Default.ChildCare, "sports" to Icons.Default.SportsSoccer,
)
fun iconOf(c: Category?): ImageVector = categoryIcons[c?.icon] ?: Icons.Default.Category

@Composable fun SectionCard(title: String? = null, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    Card(modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow), elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (title != null) Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                action?.invoke()
            }
            content()
        }
    }
}

/** Contingut desplaçable centrat, amb amplada màxima per a tauletes. */
@Composable fun ScreenColumn(modifier: Modifier = Modifier, content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(Modifier.widthIn(max = 720.dp).fillMaxSize(), contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

@Composable fun Stat(label: String, value: String, modifier: Modifier = Modifier, color: Color = Color.Unspecified, onClick: (() -> Unit)? = null) {
    Column(modifier.then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier).padding(vertical = 4.dp)) {
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = color)
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
@Composable fun StatRow(vararg stats: @Composable (Modifier) -> Unit) { Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) { stats.forEach { it(Modifier.weight(1f)) } } }

@Composable fun Hint(text: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) { Text(text, modifier, style = MaterialTheme.typography.bodySmall, color = color) }

@Composable fun Empty(text: String, icon: ImageVector = Icons.Default.Info, action: String? = null, onAction: () -> Unit = {}) {
    Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(icon, null, Modifier.size(36.dp), tint = MaterialTheme.colorScheme.outline)
        Text(text, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (action != null) FilledTonalButton(onAction) { Text(action) }
    }
}

@Composable fun Dot(color: Color) { Box(Modifier.size(10.dp).background(color, CircleShape)) }

@Composable fun Chips(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) { Row(modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, content = content) }
@Composable fun <T> ChoiceChips(options: List<T>, selected: T?, label: (T) -> String, modifier: Modifier = Modifier, onSelect: (T) -> Unit) { Chips(modifier) { options.forEach { o -> FilterChip(o == selected, { onSelect(o) }, { Text(label(o)) }) } } }

/** Selector amb cerca. [none]: text de l'opció buida, si es permet. */
@Composable fun <T> Picker(label: String, value: T?, options: List<T>, text: (T) -> String, modifier: Modifier = Modifier, none: String? = null, onAdd: ((String) -> Unit)? = null, onPick: (T?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedTextField(value?.let(text) ?: none ?: "", {}, Modifier.fillMaxWidth(), readOnly = true, singleLine = true, label = { Text(label) }, trailingIcon = { Icon(Icons.Default.ArrowDropDown, null) })
        Box(Modifier.matchParentSize().clickable(onClickLabel = "Triar $label", role = Role.DropdownList) { open = true })
    }
    if (open) {
        var q by remember { mutableStateOf("") }
        ModalBottomSheet({ open = false }) {
            Column(Modifier.padding(horizontal = 16.dp).navigationBarsPadding()) {
                Text(label, style = MaterialTheme.typography.titleLarge)
                if (options.size > 8 || onAdd != null) OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth().padding(vertical = 8.dp), singleLine = true, placeholder = { Text("Cercar") }, leadingIcon = { Icon(Icons.Default.Search, null) })
                val shown = options.filter { TextMatch.norm(q) in TextMatch.norm(text(it)) }
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    if (none != null && q.isBlank()) item { PickRow(none, value == null) { onPick(null); open = false } }
                    items(shown) { o -> PickRow(text(o), o == value) { onPick(o); open = false } }
                    if (onAdd != null && q.isNotBlank() && shown.none { TextMatch.norm(text(it)) == TextMatch.norm(q) }) item { PickRow("Crear «${q.trim()}»", false) { onAdd(q.trim()); open = false } }
                }
            }
        }
    }
}
@Composable private fun PickRow(t: String, sel: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 48.dp).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(t, Modifier.weight(1f), fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal); if (sel) Icon(Icons.Default.Check, "Seleccionat", tint = MaterialTheme.colorScheme.primary)
    }
}

@Composable fun Field(value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier, number: Boolean = false, error: Boolean = false, single: Boolean = true, suffix: String? = null) {
    OutlinedTextField(value, onChange, modifier.fillMaxWidth(), label = { Text(label) }, singleLine = single, isError = error, keyboardOptions = if (number) KeyboardOptions(keyboardType = KeyboardType.Decimal) else KeyboardOptions.Default, suffix = suffix?.let { { Text(it) } })
}

@Composable fun DateField(label: String, value: LocalDate?, modifier: Modifier = Modifier, clearable: Boolean = false, onChange: (LocalDate?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedTextField(value?.let { Dates.format(it) } ?: "", {}, Modifier.fillMaxWidth(), readOnly = true, singleLine = true, label = { Text(label) }, trailingIcon = { Icon(Icons.Default.CalendarMonth, null) })
        Box(Modifier.matchParentSize().clickable(onClickLabel = "Triar data", role = Role.Button) { open = true })
    }
    if (open) {
        val st = rememberDatePickerState(initialSelectedDateMillis = (value ?: LocalDate.now()).toEpochDay() * 86_400_000L)
        DatePickerDialog({ open = false }, confirmButton = { TextButton({ onChange(st.selectedDateMillis?.let { LocalDate.ofEpochDay(Math.floorDiv(it, 86_400_000L)) }); open = false }) { Text("D'acord") } },
            dismissButton = { TextButton({ if (clearable) onChange(null); open = false }) { Text(if (clearable) "Treure" else "Cancel·lar") } }) { DatePicker(st) }
    }
}

@Composable fun SwitchRow(title: String, checked: Boolean, subtitle: String? = null, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(enabled = enabled, role = Role.Switch) { onChange(!checked) }.heightIn(min = 48.dp).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) { Text(title); if (subtitle != null) Hint(subtitle) }
        Switch(checked, null, enabled = enabled)
    }
}

@Composable fun Confirm(title: String, text: String, ok: String = "D'acord", onDismiss: () -> Unit, onOk: () -> Unit) {
    AlertDialog(onDismissRequest = onDismiss, confirmButton = { TextButton({ onDismiss(); onOk() }) { Text(ok) } }, dismissButton = { TextButton(onDismiss) { Text("Cancel·lar") } }, title = { Text(title) }, text = { Text(text) })
}

/** Diàleg d'un sol text (nom nou, canvi de nom, import…). */
@Composable fun AskText(title: String, initial: String = "", label: String = "Nom", number: Boolean = false, valid: (String) -> Boolean = { it.isNotBlank() }, onDismiss: () -> Unit, onOk: (String) -> Unit) {
    var t by remember { mutableStateOf(initial) }
    AlertDialog(onDismissRequest = onDismiss, confirmButton = { TextButton({ onDismiss(); onOk(t.trim()) }, enabled = valid(t)) { Text("Desar") } }, dismissButton = { TextButton(onDismiss) { Text("Cancel·lar") } }, title = { Text(title) }, text = { Field(t, { t = it }, label, number = number) })
}

@Composable fun TopBar(title: String, onBack: (() -> Unit)?, actions: @Composable RowScope.() -> Unit = {}) {
    TopAppBar(title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) }, navigationIcon = { if (onBack != null) IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Enrere") } }, actions = actions,
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background))
}

@Composable fun Stepper(label: String, onMinus: () -> Unit, onPlus: () -> Unit, onText: (() -> Unit)? = null) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onMinus) { Icon(Icons.Default.Remove, "Menys quantitat") }
        Text(label, Modifier.widthIn(min = 48.dp).then(if (onText != null) Modifier.clickable(onClickLabel = "Editar quantitat", onClick = onText) else Modifier), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
        IconButton(onPlus) { Icon(Icons.Default.Add, "Més quantitat") }
    }
}

@Composable fun ExpenseRow(ui: Ui, e: Expense, amount: Long = e.totalCents, detail: String? = null) {
    val s = ui.s; val lines = s.linesByExpense[e.id].orEmpty()
    val cat = remember(s, e.id) { s.category(lines.filter { it.kind == LineKind.PRODUCT }.maxByOrNull { it.cents }?.categoryId) }
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { ui.go("expense/${e.id}") }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(40.dp).background(Color(cat?.color ?: 0xFF9E9E9E).copy(alpha = .18f), CircleShape), contentAlignment = Alignment.Center) { Icon(iconOf(cat), null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurface) }
        Column(Modifier.weight(1f)) {
            Text(detail ?: Export.title(s, e), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Hint(listOfNotNull(Dates.format(e.date), if (detail != null) e.storeId?.let { s.storeName(it) } else cat?.name, s.personName(e.payerId).ifBlank { null }, e.kind.label.takeIf { e.kind != ExpenseKind.MANUAL && detail == null }).joinToString(" · "))
        }
        Text(Money.format(amount), fontWeight = FontWeight.SemiBold, color = if (amount < 0) LocalSignal.current.good else Color.Unspecified)
    }
}

/** Despeses que originen un resultat: totes les gràfiques l'obren en tocar un element. */
@Composable fun EntriesSheet(ui: Ui, title: String, entries: List<Entry>, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismiss) {
        LazyColumn(Modifier.padding(horizontal = 16.dp).navigationBarsPadding()) {
            item { Text(title, style = MaterialTheme.typography.titleLarge); Hint("${entries.distinctBy { it.expense.id }.size} despeses · ${Money.format(entries.total())}", Modifier.padding(bottom = 8.dp)) }
            if (entries.isEmpty()) item { Empty("No hi ha despeses en aquesta selecció.") }
            items(entries, key = { it.line.id }) { e -> ExpenseRow(ui, e.expense, e.cents, e.name) }
        }
    }
}
/** Estat compacte per obrir [EntriesSheet]. */
class Drill { var title by mutableStateOf<String?>(null); var entries by mutableStateOf(emptyList<Entry>()); fun show(t: String, e: List<Entry>) { entries = e.sortedByDescending { it.date }; title = t } }
@Composable fun rememberDrill(ui: Ui): Drill { val d = remember { Drill() }; d.title?.let { EntriesSheet(ui, it, d.entries) { d.title = null } }; return d }
