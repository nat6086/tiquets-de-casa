package cat.tiquetsdecasa.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cat.tiquetsdecasa.core.*
import java.time.LocalDate

object StatsTab { var initial by mutableIntStateOf(0) }

@Composable fun StatsScreen(ui: Ui) {
    val s = ui.s; val sd = s.config.periodStartDay; val drill = rememberDrill(ui)
    var preset by rememberSaveable { mutableStateOf(RangePreset.MONTH) }; var custom by remember { mutableStateOf(ui.period) }; var f by remember { mutableStateOf(ExpenseFilter()) }; var filters by remember { mutableStateOf(false) }; var dates by remember { mutableStateOf(false) }
    val range = preset.period(ui.today, sd, custom)
    val entries = computed(s, f) { if (f.activeCount == 0) s.entries else s.entries.filter { f.matches(s, it) } } ?: return
    Column {
        ScrollableTabRow(StatsTab.initial, edgePadding = 8.dp, containerColor = MaterialTheme.colorScheme.background) { listOf("Resum", "Supermercats", "Hàbits", "Despeses formiga").forEachIndexed { i, t -> Tab(StatsTab.initial == i, { StatsTab.initial = i }, text = { Text(t) }) } }
        Chips(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
            FilterChip(f.activeCount > 0, { filters = true }, { Text(if (f.activeCount > 0) "Filtres (${f.activeCount})" else "Filtres") }, leadingIcon = { Icon(Icons.Default.FilterList, null, Modifier.size(18.dp)) })
            RangePreset.entries.forEach { p -> FilterChip(preset == p, { preset = p; if (p == RangePreset.CUSTOM) dates = true }, { Text(if (p == RangePreset.CUSTOM && preset == p) "${Dates.format(custom.start)} – ${Dates.format(custom.last)}" else p.label) }) }
        }
        when (StatsTab.initial) { 0 -> Summary(ui, entries, range, f, drill); 1 -> Markets(ui, drill); 2 -> Habits(ui, entries, range, drill); else -> AntsTab(ui, range) }
    }
    if (filters) FilterSheet(ui, f, { filters = false }) { f = it.copy(from = null, to = null) }
    if (dates) AlertDialog({ dates = false }, title = { Text("Període personalitzat") }, text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { DateField("Des de", custom.start) { if (it != null) custom = Period(it, maxOf(custom.endExclusive, it.plusDays(1))) }; DateField("Fins a", custom.last) { if (it != null) custom = Period(minOf(custom.start, it), it.plusDays(1)) } } }, confirmButton = { TextButton({ dates = false }) { Text("D'acord") } })
}

private fun previousOf(p: Period, sd: Int): Period = if (Period.containing(p.start, sd) == p) p.previous(sd) else if (p.start.dayOfYear == 1 && p.endExclusive.dayOfYear == 1) Period(p.start.minusYears(1), p.start) else Period(p.start.minusDays(p.days.toLong()), p.start)

@Composable private fun Summary(ui: Ui, entries: List<Entry>, range: Period, f: ExpenseFilter, drill: Drill) {
    val s = ui.s; val sd = s.config.periodStartDay; var months by rememberSaveable { mutableIntStateOf(3) }; var split by rememberSaveable { mutableStateOf(true) }; var open by remember { mutableStateOf<String?>(null) }
    // Les gràfiques mensuals usen el mes en què acaba el període triat.
    val month = Period.containing(minOf(range.last, ui.today), sd); val prevRange = previousOf(range, sd)
    val budget = if (f.categoryId != null) s.budgets.firstOrNull { it.period == BudgetPeriod.MONTH && it.categoryId == f.categoryId }?.cents ?: 0 else if (f.activeCount > 0) 0 else Stats.familyBudget(s)
    val d = computed(entries, range, months, split, budget) { Triple(Stats.pace(entries, month, month.previous(sd), budget, ui.today, split), Stats.deviations(entries, ui.today, sd, months, month), Stats.donut(entries.between(range), entries.between(prevRange))) } ?: return
    val (p, dev, donut) = d; val sig = LocalSignal.current
    ScreenColumn {
        item { SectionCard("Ritme de despesa · ${month.label(sd)}") {
            PaceChart(ui, p, true, drill)
            StatRow({ Stat("Desviació avui", if (budget > 0) Money.signed(p.deviation) else "—", it, if (budget > 0 && p.deviation > 0) sig.bad else if (budget > 0) sig.good else Color.Unspecified) }, { Stat("Previsió", Money.format(p.forecast), it) })
            if (!p.reliable) Hint("La previsió encara és poc fiable: han passat pocs dies o hi ha poques dades.", color = sig.warn)
            if (budget == 0L) Hint("Definiu un pressupost per veure el ritme ideal.")
            if (p.extraordinary != 0L) SwitchRow("No extrapolar les extraordinàries (${Money.format(p.extraordinary)})", split) { split = it }
        } }
        item { SectionCard("Categories contra la mitjana") {
            ChoiceChips(listOf(3, 6), months, { "Últims $it mesos" }) { months = it }
            val k = month.elapsed(ui.today)
            if (dev.isEmpty()) Empty("Encara no hi ha dades en aquest mes.") else if (dev.first().months == 0) Hint("No hi ha mesos anteriors amb dades per comparar.") else {
                Hint(if (k < month.days) "Es comparen els primers $k dies de cada mes (${dev.first().months} mesos amb dades)." else "Mesos sencers (${dev.first().months} amb dades).")
                DivergingBars(dev.map { x -> Triple(s.categoryName(x.categoryId), x.diff, Money.signed(x.diff) + (x.percent?.let { " (${if (it > 0) "+" else ""}${Prices.pct(it)})" } ?: " (sense referència)")) }) { i -> drill.show(s.categoryName(dev[i].categoryId), entries.filter { it.date in month && it.categoryId == dev[i].categoryId }) }
            }
        } }
        item { SectionCard("On gastem més · ${Dates.format(range.start)} – ${Dates.format(range.last)}") {
            if (donut.slices.isEmpty()) Empty("No hi ha despeses en aquest període.") else {
                val g = remember(donut) { Stats.grouped(donut) }
                fun col(id: String) = Color(s.category(id)?.color ?: 0xFFBDBDBD)
                if (g.isNotEmpty()) DonutChart(g.map { Triple(if (it.categoryId == "") "Resta" else s.categoryName(it.categoryId), it.cents, col(it.categoryId)) }, Money.format(donut.total), "total", g.indexOfFirst { it.categoryId == open }.takeIf { it >= 0 }) { i ->
                    val c = g[i].categoryId; open = c; val small = g.map { it.categoryId }.toSet(); drill.show(if (c == "") "Resta de categories" else s.categoryName(c), entries.between(range).filter { if (c == "") it.categoryId !in small else it.categoryId == c }) }
                donut.slices.forEach { x ->
                    Column(Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Veure les subcategories") { open = if (open == x.categoryId) null else x.categoryId }.padding(vertical = 6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) { Dot(col(x.categoryId)); Text(s.categoryName(x.categoryId), Modifier.weight(1f)); Hint(Prices.pct(x.percent)); Text(Money.format(x.cents), fontWeight = FontWeight.SemiBold) }
                        x.previous?.let { Hint("Període anterior: ${Money.format(it)} (${Money.signed(x.cents - it)})", Modifier.padding(start = 20.dp)) }
                    }
                    if (open == x.categoryId) Column(Modifier.padding(start = 20.dp)) { x.subs.forEach { (sb, v) -> Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { drill.show(sb?.let { s.categoryName(it) } ?: "Sense subcategoria", entries.between(range).filter { it.categoryId == x.categoryId && it.subcategoryId == sb }) }.padding(vertical = 8.dp)) { Text(sb?.let { s.categoryName(it) } ?: "Sense subcategoria", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium); Text(Money.format(v), style = MaterialTheme.typography.bodyMedium) } } }
                }
            }
        } }
    }
}

@Composable private fun Markets(ui: Ui, drill: Drill) {
    val s = ui.s; val cfg = s.config; val sig = LocalSignal.current; var editBasket by remember { mutableStateOf(false) }; var product by remember { mutableStateOf<Product?>(null) }; var detail by remember { mutableStateOf<String?>(null) }
    val cmp = computed(s, ui.today) { Prices.compareBasket(s.basket, s.prices, s.stores.filter { it.supermarket && !it.archived }.map { it.id }, ui.today, cfg.priceMaxAgeDays) } ?: return
    val withPrices = remember(s) { val ids = s.prices.map { it.productId }.toSet(); s.products.filter { it.id in ids }.sortedBy { TextMatch.fold(it.name) } }
    val p = product?.takeIf { it.id in s.productById } ?: withPrices.maxByOrNull { x -> s.prices.count { it.productId == x.id } }
    ScreenColumn {
        item { SectionCard("La mateixa cistella a cada súper", action = { TextButton({ editBasket = true }) { Text("Editar") } }) {
            Hint("${s.basket.size} productes, amb preus de com a màxim ${cfg.priceMaxAgeDays} dies.")
            if (cmp.stores.isEmpty()) Empty("Encara no hi ha preus vigents dels productes de la cistella. Arribaran amb els tiquets.") else {
                if (cmp.stores.size < 2) Hint("Cal tenir preus de dos supermercats per poder comparar.", color = sig.warn)
                else if (cmp.common.isEmpty()) Hint("Comparativa incompleta: cap producte té preu a tots els supermercats.", color = sig.warn)
                else if (!cmp.complete) Hint("Comparativa incompleta: l'ordre i les diferències només tenen en compte els ${cmp.common.size} productes amb preu a tots els establiments.", color = sig.warn)
                val max = cmp.stores.maxOf { it.commonCents }.coerceAtLeast(1)
                cmp.stores.forEach { b ->
                    Column(Modifier.fillMaxWidth().clickable(role = Role.Button) { detail = if (detail == b.storeId) null else b.storeId }.padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row { Text(s.storeName(b.storeId), Modifier.weight(1f), fontWeight = FontWeight.SemiBold); Text(if (cmp.common.isEmpty()) "—" else Money.format(b.commonCents), fontWeight = FontWeight.SemiBold) }
                        if (cmp.common.isNotEmpty()) Box(Modifier.fillMaxWidth(b.commonCents / max.toFloat()).height(10.dp).background(if (b == cmp.cheapest) sig.good else MaterialTheme.colorScheme.outline, RoundedCornerShape(4.dp)))
                        Hint(listOfNotNull(if (cmp.cheapest != null) (if (b == cmp.cheapest) "el més econòmic en aquests productes" else "${Money.signed(cmp.diff(b))} (${cmp.diffPercent(b)?.let { "+" + Prices.pct(it) } ?: "—"})") else null, "cobertura ${b.coverage}%", b.oldest?.let { o -> "preus del ${Dates.format(o)}" + if (b.newest != o) " al ${Dates.format(b.newest!!)}" else "" }).joinToString(" · "))
                    }
                    if (detail == b.storeId) Column(Modifier.padding(start = 12.dp)) {
                        b.cells.forEach { c -> Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { ui.go("product/${c.item.productId}") }.padding(vertical = 5.dp)) { Column(Modifier.weight(1f)) { Text("${s.productById[c.item.productId]?.name ?: "?"} · ${Units.format(c.item.qty, c.item.unit)}", style = MaterialTheme.typography.bodyMedium); Hint("${c.obs.perUnit.format()}, ${Dates.ago(LocalDate.ofEpochDay(c.obs.date), ui.today)}") }; Text(Money.format(c.cents), style = MaterialTheme.typography.bodyMedium) } }
                        if (b.missing.isNotEmpty()) Hint("Sense preu vigent: " + b.missing.joinToString { s.productById[it.productId]?.name ?: "?" })
                    }
                }
            }
        } }
        item { SectionCard("Evolució del preu") {
            if (p == null) Empty("Encara no hi ha preus de cap producte.") else {
                Picker("Producte", p, withPrices, { it.name }) { product = it }
                val obs = s.prices.filter { it.productId == p.id }; PriceChart(ui, obs)
                Prices.summary(obs)?.let { Hint("Millor preu: ${it.best.perUnit.format()} a ${s.storeName(it.best.storeId)}, ${Dates.format(it.best.date)}.") }
                Prices.changes(s, obs).take(4).forEach { c -> AlertRow("${c.text} ${s.storeName(c.storeId)}, ${Dates.format(c.date)}.", if (c.kind == Prices.ChangeKind.DOWN) 1 else 2) { drill.show(p.name, s.entries.filter { it.line.productId == p.id }) } }
            }
        } }
    }
    if (editBasket) BasketSheet(ui) { editBasket = false }
}

@Composable private fun BasketSheet(ui: Ui, onDismiss: () -> Unit) {
    val s = ui.s; var qtyOf by remember { mutableStateOf<BasketItem?>(null) }
    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(true)) { ScreenColumn(Modifier.navigationBarsPadding()) {
        item { Text("Cistella de referència", style = MaterialTheme.typography.titleLarge); Hint("Es recomanen de 15 a 20 productes habituals. Ara: ${s.basket.size}.") }
        s.basket.sortedBy { TextMatch.fold(s.productById[it.productId]?.name ?: "") }.forEach { b -> item(key = b.id) { Row(verticalAlignment = Alignment.CenterVertically) { Text(s.productById[b.productId]?.name ?: "?", Modifier.weight(1f)); TextButton({ qtyOf = b }) { Text(Units.format(b.qty, b.unit)) }; IconButton({ ui.vm.save(b.copy(deleted = true), message = "Tret de la cistella") }) { Icon(Icons.Default.Close, "Treure de la cistella") } } } }
        item { Picker("Afegir un producte", null, s.products.filter { p -> s.basket.none { it.productId == p.id } }.sortedBy { TextMatch.fold(it.name) }, { it.name }) { p -> if (p != null) ui.vm.save(BasketItem("bas_" + p.id, p.id, 1.0, when (s.prices.lastOrNull { it.productId == p.id }?.perUnit?.dim) { Dim.MASS -> MeasureUnit.KG; Dim.VOLUME -> MeasureUnit.L; else -> MeasureUnit.U })) } }
    } }
    qtyOf?.let { b -> var q by remember(b) { mutableStateOf(Units.qty(b.qty)) }; var u by remember(b) { mutableStateOf(b.unit) }
        AlertDialog({ qtyOf = null }, title = { Text("Quantitat") }, text = { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Field(q, { q = it }, "Quantitat", Modifier.weight(1f), true); Picker("Unitat", u, listOf(MeasureUnit.G, MeasureUnit.KG, MeasureUnit.ML, MeasureUnit.L, MeasureUnit.U, MeasureUnit.DOZEN), { it.label }, Modifier.weight(1f)) { u = it ?: u } } }, confirmButton = { TextButton({ ui.vm.save(b.copy(qty = Units.parseQty(q)!!, unit = u)); qtyOf = null }, enabled = (Units.parseQty(q) ?: 0.0) > 0) { Text("Desar") } }) }
}

private data class HabitData(val plan: List<Stats.MonthStack<Planning>>, val nec: List<Stats.MonthStack<Necessity>>, val heat: Stats.Heat)

@Composable private fun Habits(ui: Ui, entries: List<Entry>, range: Period, drill: Drill) {
    val s = ui.s; val sd = s.config.periodStartDay; val sig = LocalSignal.current; val c = MaterialTheme.colorScheme
    var month by remember(range) { mutableStateOf(Period.containing(minOf(range.last, ui.today), sd)) }; var sel by remember { mutableIntStateOf(5) }; var sel2 by remember { mutableIntStateOf(5) }
    val anchor = minOf(range.last, ui.today)
    val d = computed(entries, range, month) { val ps = Stats.lastPeriods(anchor, sd, 6); HabitData(Stats.planning(s, entries, ps), Stats.necessity(entries, ps), Stats.heat(entries, month, ui.today, s.config.payday)) } ?: return
    val labels = d.plan.map { Dates.monthShort(it.period.start) }
    ScreenColumn {
        item { SectionCard("Compra planificada o d'urgència") {
            val cols = listOf(sig.good, sig.warn, c.outline); val order = listOf(Planning.PLANNED, Planning.URGENT, Planning.NONE)
            StackedBars(labels, d.plan.map { m -> order.map { m.values[it] ?: 0 } }, cols, "Compra planificada i d'urgència dels últims sis mesos", sel) { sel = it }
            Legend(order.mapIndexed { i, o -> o.label to cols[i] })
            val m = d.plan[sel]; val visits = m.counts.values.sum(); val urgent = m.counts[Planning.URGENT] ?: 0; val list = entries.filter { it.date in m.period && Stats.isShopping(s, it.expense) }
            Text(m.period.label(sd), fontWeight = FontWeight.SemiBold)
            StatRow({ Stat("Visites", "$visits", it) }, { Stat("Import total", Money.format(m.total), it) }); StatRow({ Stat("Mitjana per visita", if (visits > 0) Money.format(m.total / visits) else "—", it) }, { Stat("D'urgència", if (visits > 0) "${urgent * 100 / visits}%" else "—", it) })
            val off = list.filter { it.line.offList }
            Hint("Productes fora de la llista: ${off.size} (${Money.format(off.total())}), dels quals ${off.count { it.expense.planning == Planning.PLANNED }} dins de compres planificades.")
            Chips { AssistChip({ drill.show(m.period.label(sd), list) }, { Text("Veure les compres") }); if (off.isNotEmpty()) AssistChip({ drill.show("Fora de la llista", off) }, { Text("Fora de la llista") }) }
        } }
        item { SectionCard("Calendari de calor") {
            PeriodSelector(ui, month) { month = it }
            HeatCalendar(month, d.heat.days, s.config) { day -> drill.show(Dates.format(day), entries.filter { it.date == day.toEpochDay() }) }
            StatRow({ Stat("Dies sense gastar", "${d.heat.zeroDays}", it) }, { Stat("Dia amb més despesa", d.heat.topWeekday?.let { w -> Dates.weekdays[w - 1] } ?: "—", it) })
            StatRow({ Stat("Mitjana entre setmana", Money.format(d.heat.weekdayAvg), it) }, { Stat("Mitjana cap de setmana", Money.format(d.heat.weekendAvg), it) })
            val a = d.heat.afterPayday; val r = d.heat.restOfMonth
            if (a != null && r != null) Hint("Els 7 dies des del cobrament (dia ${s.config.payday}) gasteu ${Money.format(a)} al dia de mitjana; la resta, ${Money.format(r)}.") else Hint("Indiqueu el dia de cobrament a Configuració per veure'n el patró.")
        } }
        item { SectionCard("Necessari, prescindible o impulsiu") {
            val cols = listOf(sig.good, sig.warn, sig.bad, c.outline); val order = listOf(Necessity.NECESSARY, Necessity.DISPENSABLE, Necessity.IMPULSE, Necessity.NONE)
            StackedBars(labels, d.nec.map { m -> order.map { m.values[it] ?: 0 } }, cols, "Despesa segons la necessitat dels últims sis mesos", sel2) { sel2 = it }
            Legend(order.mapIndexed { i, o -> o.label to cols[i] })
            val m = d.nec[sel2]; Text(m.period.label(sd), fontWeight = FontWeight.SemiBold); val pos = m.values.values.sumOf { it.coerceAtLeast(0) }
            order.forEachIndexed { i, o -> val v = m.values[o] ?: 0; Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { drill.show("${o.label} · ${m.period.label(sd)}", entries.filter { it.date in m.period && it.line.necessity == o }) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) { Dot(cols[i]); Text(o.label, Modifier.weight(1f)); Hint(if (pos > 0 && v > 0) Prices.pct(v * 100.0 / pos) else ""); Text(Money.format(v)) } }
        } }
    }
}

@Composable private fun AntsTab(ui: Ui, range: Period) {
    val s = ui.s; val sig = LocalSignal.current; val drill = rememberDrill(ui); var cut by rememberSaveable { mutableIntStateOf(50) }; var sel by remember { mutableIntStateOf(5) }
    val anchor = minOf(range.last, ui.today)
    val d = computed(s, anchor) { Ants.analyze(s, anchor) to Ants.history(s, anchor) } ?: return
    val (r, hist) = d; val real = r.findings.filter { !it.informative }; val info = r.findings.filter { it.informative }
    ScreenColumn {
        item { SectionCard("Possibles despeses formiga") {
            Hint("Del ${Dates.format(r.from)} al ${Dates.format(r.to)}")
            Text(Money.format(r.detected), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            StatRow({ Stat("Nombre de compres", "${r.detectedCount}", it) }, { Stat("Import mitjà", if (r.detectedCount > 0) Money.format(r.detected / r.detectedCount) else "—", it) })
            StatRow({ Stat("Projecció anual", Money.format(r.yearly), it) }, { Stat("Confirmat per vosaltres", Money.format(r.confirmedCents), it) { drill.show("Confirmat com a prescindible", r.confirmed) } })
            StackedBars(hist.map { Dates.format(it.first).take(5) }, hist.map { listOf(it.second) }, listOf(MaterialTheme.colorScheme.primary), "Despeses formiga dels últims períodes de ${r.days} dies", sel) { sel = it }
            Hint("${hist[sel].second.let { Money.format(it) }} en els ${r.days} dies fins al ${Dates.format(hist[sel].first)}.")
        } }
        if (real.isNotEmpty()) item { SectionCard("I si ho reduïm?") {
            ChoiceChips(listOf(10, 25, 50, 75, 100), cut, { "$it%" }) { cut = it }
            Text(Money.format(r.potential(cut)) + " l'any", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = sig.good)
            Hint("Estalvi potencial si reduïu un $cut% tot el que s'ha detectat. És una estimació, no diners ja estalviats.")
        } }
        if (real.isEmpty()) item { Empty("No s'ha detectat cap patró de despeses formiga en aquests ${r.days} dies.", Icons.Default.Savings) }
        real.forEach { f -> item(key = f.key) { FindingCard(ui, f, drill) } }
        val all = real.flatMap { it.entries }
        if (all.isNotEmpty()) item { SectionCard("Més repetits") {
            all.groupBy { it.name }.map { it.key to it.value }.sortedByDescending { it.second.size }.take(5).forEach { (n, l) -> Row(Modifier.clickable(role = Role.Button) { drill.show(n, l) }.padding(vertical = 6.dp)) { Text("$n · ${l.size} vegades", Modifier.weight(1f)); Text(Money.format(l.total())) } }
            HorizontalDivider(); all.groupBy { it.expense.storeId }.toList().sortedByDescending { it.second.size }.take(5).forEach { (st, l) -> Row(Modifier.clickable(role = Role.Button) { drill.show(s.storeName(st), l) }.padding(vertical = 6.dp)) { Text("${s.storeName(st)} · ${l.distinctBy { it.expense.id }.size} compres", Modifier.weight(1f)); Text(Money.format(l.total())) } }
        } }
        if (info.isNotEmpty()) item { Text("Altres patrons", style = MaterialTheme.typography.titleMedium); Hint("Només informen: no sumen a l'estalvi per no comptar dues vegades la mateixa despesa.") }
        info.forEach { f -> item(key = f.key) { FindingCard(ui, f, drill) } }
        val muted = s.decisions.filter { it.decision == AntDecisionKind.NECESSARY || it.decision == AntDecisionKind.NEVER }
        if (muted.isNotEmpty()) item { SectionCard("Decisions desades") { muted.forEach { m -> Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text(m.label); Hint(m.decision.label) }; TextButton({ ui.vm.save(m.copy(deleted = true), message = "Es tornarà a tenir en compte") }) { Text("Treure") } } } } }
    }
}

@Composable private fun FindingCard(ui: Ui, f: Ants.Finding, drill: Drill) {
    val s = ui.s
    SectionCard(f.label) {
        Hint(f.reason); StatRow({ Stat("${f.count} compres", Money.format(f.cents), it) }, { Stat("Projecció anual", Money.format(f.yearly), it) })
        f.stores(s).let { if (it.isNotEmpty()) Hint("A " + it.joinToString()) }
        if (!f.informative) { Hint("Estalvi potencial: fins a ${Money.format(f.yearly)} l'any si ho elimineu, ${Money.format(f.yearly / 2)} si ho reduïu a la meitat.")
            Chips { AntDecisionKind.entries.forEach { k -> FilterChip(f.decision == k, { ui.vm.save(AntDecision(f.key, f.label, k), message = "Decisió desada: ${k.label.lowercase()}") }, { Text(k.label) }) } } }
        else TextButton({ ui.vm.save(AntDecision(f.key, f.label, AntDecisionKind.NEVER), message = "No es tornarà a suggerir") }) { Text("No tornar a suggerir-ho") }
        TextButton({ drill.show(f.label, f.entries) }) { Text("Veure les compres originals") }
    }
}
