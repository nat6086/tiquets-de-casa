package cat.tiquetsdecasa.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cat.tiquetsdecasa.core.*

private data class HomeData(val pace: Stats.Pace, val alerts: List<Alerts.Alert>, val over: List<Stats.Deviation>, val pendingCost: Shopping.Costs, val pendingCount: Int, val ants: Long, val duplicates: Int)

@Composable fun PeriodSelector(ui: Ui, p: Period, onChange: (Period) -> Unit) {
    val sd = ui.s.config.periodStartDay
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton({ onChange(p.previous(sd)) }) { Icon(Icons.Default.ChevronLeft, "Mes anterior") }
        Text(p.label(sd), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        IconButton({ onChange(p.next(sd)) }, enabled = p.endExclusive <= ui.today) { Icon(Icons.Default.ChevronRight, "Mes següent") }
    }
}

@Composable fun HomeScreen(ui: Ui) {
    val s = ui.s; val sig = LocalSignal.current; val drill = rememberDrill(ui)
    var period by remember(ui.period) { mutableStateOf(ui.period) }
    val current = ui.today in period
    var editBudget by remember { mutableStateOf(false) }
    val d = computed(s, period, ui.today) {
        val sd = s.config.periodStartDay; val items = s.itemsOf(s.activeList?.id)
        HomeData(Stats.pace(s.entries, period, period.previous(sd), Stats.familyBudget(s), ui.today), if (current) Alerts.build(s, ui.today) else emptyList(),
            Stats.deviations(s.entries, ui.today, sd, 3, period).filter { it.months > 0 && it.diff > 500 }.take(4), Shopping.costs(s, items), items.count { !it.bought }, Ants.analyze(s, minOf(ui.today, period.last)).detected, Ledger.pendingDuplicates(s).size)
    } ?: return
    val p = d.pace
    if (editBudget) AskText("Pressupost mensual familiar", if (p.budget > 0) Money.input(p.budget) else "", "Import en euros", true, { (Money.parse(it) ?: 0) > 0 }, { editBudget = false }) { t ->
        val b = s.budgets.firstOrNull { it.id == Stats.FAMILY_BUDGET } ?: Budget(Stats.FAMILY_BUDGET, "Pressupost mensual familiar"); ui.vm.save(b.copy(cents = Money.parse(t)!!)) }

    ScreenColumn {
        item { PeriodSelector(ui, period) { period = it } }
        item {
            SectionCard {
                if (p.budget <= 0) {
                    Hint("Total gastat"); Text(Money.format(p.spent), style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
                    FilledTonalButton({ editBudget = true }) { Text("Definir el pressupost mensual") }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) { Hint(if (p.available >= 0) "Disponible" else "Per sobre del pressupost", Modifier.weight(1f)); IconButton({ editBudget = true }) { Icon(Icons.Default.Edit, "Editar el pressupost", Modifier.size(18.dp)) } }
                    Text(Money.format(kotlin.math.abs(p.available)), style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold, color = if (p.available < 0) sig.bad else MaterialTheme.colorScheme.primary)
                    val pc = p.percent ?: 0
                    LinearProgressIndicator(progress = { (pc / 100f).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().height(8.dp), color = when { pc >= 100 -> sig.bad; p.deviation > 0 -> sig.warn; else -> sig.good }, trackColor = MaterialTheme.colorScheme.surfaceVariant)
                    Hint("${Money.format(p.spent)} de ${Money.format(p.budget)} · $pc%")
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                StatRow({ Stat("Despesa diària mitjana", Money.format(p.dailyAverage), it) }, { Stat(if (current) "Disponible al dia" else "Dies del període", if (current) (if (p.budget > 0) Money.format(p.dailyAvailable) else "—") else "${period.days}", it) })
                if (current) StatRow({ Stat("Dies que queden", "${p.daysLeft}", it) }, { Stat(if (p.reliable) "Previsió a final de mes" else "Previsió (encara poc fiable)", Money.format(p.forecast), it, if (p.budget > 0 && p.forecast > p.budget && p.reliable) sig.bad else androidx.compose.ui.graphics.Color.Unspecified) })
                StatRow({ Stat("Compra pendent (estimada)", if (d.pendingCount == 0) "Res pendent" else Money.format(d.pendingCost.pending), it) { ui.go("shopping") } }, { Stat("Despeses formiga", Money.format(d.ants), it) { StatsTab.initial = 3; ui.go("stats") } })
                if (d.pendingCost.unknown > 0 && d.pendingCount > 0) Hint("${d.pendingCost.unknown} productes de la llista encara no tenen preu i no hi sumen.")
            }
        }
        if (d.duplicates > 0) item { AlertRow("${d.duplicates} tiquets poden estar duplicats. Reviseu-los.", 3) { ui.go("expenses") } }
        item { SectionCard("Ritme de despesa del mes") { PaceChart(ui, p, false, drill) } }
        if (d.alerts.isNotEmpty()) item { SectionCard("Avisos") { d.alerts.forEach { a -> AlertRow(a.text, a.severity) { when (a.route) { "ants" -> { StatsTab.initial = 3; ui.go("stats") }; "prices" -> { StatsTab.initial = 1; ui.go("stats") }; "budgets" -> ui.go("settings/budgets"); else -> { StatsTab.initial = 0; ui.go("stats") } } } } } }
        if (d.over.isNotEmpty()) item {
            SectionCard("Per sobre de la mitjana") {
                d.over.forEach { x -> Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { drill.show(s.categoryName(x.categoryId), s.entries.filter { it.date in period && it.categoryId == x.categoryId }) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(iconOf(s.category(x.categoryId)), null, Modifier.size(20.dp)); Spacer(Modifier.width(12.dp)); Text(s.categoryName(x.categoryId), Modifier.weight(1f)); Text(Money.signed(x.diff), color = sig.bad, fontWeight = FontWeight.SemiBold) } }
            }
        }
        item {
            SectionCard("Últimes despeses", action = { TextButton({ ui.go("expenses") }) { Text("Totes") } }) {
                val last = remember(s) { s.expenses.sortedWith(compareByDescending<Expense> { it.date }.thenByDescending { it.minute ?: -1 }).take(5) }
                if (last.isEmpty()) Empty("Encara no hi ha cap despesa. Fotografieu un tiquet o introduïu-ne una amb el botó +.", Icons.AutoMirrored.Filled.ReceiptLong) else last.forEach { ExpenseRow(ui, it) }
            }
        }
        item { SectionCard { Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { ui.go("shopping") }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Default.ShoppingCart, null, tint = MaterialTheme.colorScheme.primary); Spacer(Modifier.width(12.dp)); Column(Modifier.weight(1f)) { Text("Compra activa", fontWeight = FontWeight.SemiBold); Hint(if (d.pendingCount == 0) "La llista és buida" else "${d.pendingCount} productes pendents") }; Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) } } }
    }
}

@Composable fun AlertRow(text: String, severity: Int, onClick: () -> Unit) {
    val sig = LocalSignal.current; val c = when (severity) { 3 -> sig.bad; 2 -> sig.warn; else -> MaterialTheme.colorScheme.primary }
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 48.dp).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(if (severity >= 2) Icons.Default.Warning else Icons.Default.Lightbulb, if (severity == 3) "Important" else "Avís", tint = c); Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
    }
}
