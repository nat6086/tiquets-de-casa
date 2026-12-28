package cat.tiquetsdecasa.core

import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.roundToLong

/** Funcions pures de les gràfiques 1, 2, 3, 7, 8 i 9. */
object Stats {
    // ---------- Gràfica 1: ritme de despesa ----------
    data class Pace(
        val period: Period, val elapsed: Int, val budget: Long, val spent: Long,
        /** Acumulats per dia; índex 0 = primer dia. L'actual només arriba fins avui. */
        val actual: List<Long>, val ideal: List<Long>, val previous: List<Long>, val forecastLine: List<Long>,
        val idealToDate: Long, val deviation: Long, val forecast: Long, val extraordinary: Long, val reliable: Boolean, val daysLeft: Int, val dailyAverage: Long,
    ) {
        val available get() = budget - spent
        val percent: Int? get() = if (budget > 0) (spent * 100.0 / budget).roundToLong().toInt() else null
        /** Import diari disponible, comptant avui. */
        val dailyAvailable: Long get() = if (daysLeft <= 0) 0 else (available.coerceAtLeast(0)) / daysLeft
    }

    /** [splitExtraordinary]: les despeses puntuals extraordinàries se sumen a la previsió però no s'extrapolen. */
    fun pace(entries: List<Entry>, period: Period, previous: Period, budget: Long, today: LocalDate, splitExtraordinary: Boolean = true): Pace {
        val n = period.days
        val elapsed = period.elapsed(today)
        fun daily(p: Period, src: List<Entry>): LongArray = LongArray(p.days).also { a -> src.forEach { if (it.date in p) a[(it.date - p.start.toEpochDay()).toInt()] += it.cents } }
        fun cum(a: LongArray): List<Long> { var t = 0L; return a.map { t += it; t } }
        val day = daily(period, entries)
        val cumulative = cum(day)
        val actual = cumulative.take(elapsed)
        val spent = actual.lastOrNull() ?: 0
        val extra = entries.filter { it.date in period && it.expense.extraordinary && it.date <= today.toEpochDay() }.total()
        val base = if (splitExtraordinary) spent - extra else spent
        val fixed = spent - base
        val forecast = when { elapsed == 0 -> 0L; elapsed >= n -> spent; else -> (base.toDouble() / elapsed * n).roundToLong() + fixed }
        val ideal = (1..n).map { (budget.toDouble() * it / n).roundToLong() }
        val fl = if (elapsed == 0) emptyList() else (elapsed..n).map { d -> spent + ((forecast - spent).toDouble() * (d - elapsed) / (n - elapsed).coerceAtLeast(1)).roundToLong() }
        val idealNow = if (elapsed == 0) 0 else ideal[elapsed - 1]
        val activeDays = day.take(elapsed).count { it != 0L }
        return Pace(period, elapsed, budget, spent, actual, ideal, cum(daily(previous, entries)), fl, idealNow, spent - idealNow, forecast, extra,
            reliable = elapsed >= n || (elapsed >= 7 && activeDays >= 3), daysLeft = if (elapsed == 0) n else n - elapsed + (if (today in period) 1 else 0),
            dailyAverage = if (elapsed == 0) 0 else spent / elapsed)
    }

    // ---------- Gràfica 2: categories contra la mitjana ----------
    data class Deviation(val categoryId: String, val current: Long, val average: Long, val months: Int) {
        val diff get() = current - average
        /** null si no hi ha historial o si la mitjana és tan petita que el percentatge enganyaria (< 5 €). */
        val percent: Double? get() = if (months == 0 || average < 500) null else diff * 100.0 / average
    }

    /** Compara els primers k dies del període amb els primers k dies dels n períodes anteriors amb dades. */
    fun deviations(entries: List<Entry>, today: LocalDate, startDay: Int, months: Int, period: Period = Period.containing(today, startDay)): List<Deviation> {
        val k = period.elapsed(today).coerceAtLeast(1)
        val first = entries.minOfOrNull { it.date } ?: return emptyList()
        val prev = generateSequence(period.previous(startDay)) { it.previous(startDay) }.take(months).filter { it.endExclusive.toEpochDay() > first }.toList()
        // Si el període complet ja ha acabat es comparen mesos sencers encara que tinguin durades diferents.
        fun cut(p: Period) = if (k >= period.days) p else Period(p.start, p.start.plusDays(k.toLong().coerceAtMost(p.days.toLong())))
        val cur = entries.between(cut(period)).groupBy { it.categoryId }.mapValues { it.value.total() }
        val old = prev.map { p -> entries.between(cut(p)).groupBy { it.categoryId }.mapValues { it.value.total() } }
        return (cur.keys + old.flatMap { it.keys }).toSet().map { c ->
            Deviation(c, cur[c] ?: 0, if (old.isEmpty()) 0 else (old.sumOf { it[c] ?: 0 }.toDouble() / old.size).roundToLong(), old.size)
        }.filter { it.current != 0L || it.average != 0L }.sortedByDescending { it.diff }
    }

    fun average(entries: List<Entry>, today: LocalDate, startDay: Int, months: Int): Long? {
        val first = entries.minOfOrNull { it.date } ?: return null
        val prev = generateSequence(Period.containing(today, startDay).previous(startDay)) { it.previous(startDay) }.take(months).filter { it.endExclusive.toEpochDay() > first }.toList()
        return if (prev.isEmpty()) null else (prev.sumOf { entries.between(it).total() }.toDouble() / prev.size).roundToLong()
    }

    // ---------- Gràfica 3: donut ----------
    data class Slice(val categoryId: String, val cents: Long, val percent: Double, val previous: Long?, val subs: List<Pair<String?, Long>>)
    data class Donut(val total: Long, val slices: List<Slice>)

    /** El percentatge és sobre la despesa positiva; les categories amb saldo negatiu (devolucions) es llisten amb 0 %. */
    fun donut(current: List<Entry>, previous: List<Entry>): Donut {
        val by = current.groupBy { it.categoryId }
        val prev = previous.groupBy { it.categoryId }.mapValues { it.value.total() }
        val positive = by.values.sumOf { it.total().coerceAtLeast(0) }
        return Donut(current.total(), by.map { (c, l) ->
            val t = l.total()
            Slice(c, t, if (positive == 0L || t <= 0) 0.0 else t * 100.0 / positive, if (previous.isEmpty()) null else prev[c] ?: 0,
                l.groupBy { it.subcategoryId }.map { it.key to it.value.total() }.sortedByDescending { it.second })
        }.sortedByDescending { it.cents })
    }

    /** Agrupa visualment les categories per sota del [minPercent]; el sector agrupat té categoryId buit. */
    fun grouped(d: Donut, minPercent: Double = 3.0): List<Slice> {
        val (big, small) = d.slices.filter { it.cents > 0 }.partition { it.percent >= minPercent }
        return if (small.size < 2) big + small else big + Slice("", small.sumOf { it.cents }, small.sumOf { it.percent }, null, emptyList())
    }

    // ---------- Gràfiques 7 i 9: barres apilades mensuals ----------
    data class MonthStack<K>(val period: Period, val values: Map<K, Long>, val counts: Map<K, Int>) { val total get() = values.values.sum() }

    fun lastPeriods(today: LocalDate, startDay: Int, n: Int) = generateSequence(Period.containing(today, startDay)) { it.previous(startDay) }.take(n).toList().reversed()

    fun necessity(entries: List<Entry>, periods: List<Period>) = periods.map { p ->
        val g = entries.between(p).groupBy { it.line.necessity }
        MonthStack(p, g.mapValues { it.value.total() }, g.mapValues { it.value.size })
    }

    fun isShopping(s: Snapshot, e: Expense) = s.storeById[e.storeId]?.supermarket == true

    fun planning(s: Snapshot, entries: List<Entry>, periods: List<Period>) = periods.map { p ->
        val g = entries.between(p).filter { isShopping(s, it.expense) }.groupBy { it.expense.planning }
        MonthStack(p, g.mapValues { it.value.total() }, g.mapValues { x -> x.value.distinctBy { it.expense.id }.size })
    }

    data class PlanSuggestion(val planning: Planning, val reason: String)

    /** Proposta de classificació d'una visita; l'usuari sempre la pot corregir. */
    fun suggestPlanning(s: Snapshot, e: Expense, lines: List<ExpenseLine>): PlanSuggestion {
        val products = lines.filter { it.kind == LineKind.PRODUCT }
        val onList = products.count { !it.offList }
        val hadList = e.listId != null
        if (hadList && products.isNotEmpty() && onList * 2 >= products.size) return PlanSuggestion(Planning.PLANNED, "$onList de ${products.size} productes eren a la llista")
        val confirmed = s.expenses.filter { it.planningConfirmed && it.storeId == e.storeId && it.id != e.id }
        val weekVisits = s.expenses.count { it.id != e.id && isShopping(s, it) && it.date in (e.date - 6)..e.date }
        val similar = confirmed.filter { abs(it.totalCents - e.totalCents) <= maxOf(500, e.totalCents / 4) }.groupingBy { it.planning }.eachCount().maxByOrNull { it.value }
        if (similar != null && similar.value >= 3) return PlanSuggestion(similar.key, "Com altres compres semblants que heu confirmat")
        return when {
            products.size >= 12 -> PlanSuggestion(Planning.PLANNED, "Compra gran (${products.size} productes)")
            products.size <= 4 && weekVisits >= 1 -> PlanSuggestion(Planning.URGENT, "Pocs productes i $weekVisits visites més en 7 dies")
            hadList && products.isNotEmpty() -> PlanSuggestion(Planning.URGENT, "Només $onList de ${products.size} productes eren a la llista")
            else -> PlanSuggestion(Planning.NONE, "No hi ha prou informació")
        }
    }

    // ---------- Gràfica 8: calendari de calor ----------
    data class Heat(
        val days: Map<LocalDate, Long>, val zeroDays: Int, val topWeekday: Int?, val weekdayAvg: Long, val weekendAvg: Long,
        /** Mitjana diària dels 7 dies posteriors al cobrament i de la resta; null si no està configurat. */
        val afterPayday: Long?, val restOfMonth: Long?,
    )

    fun level(cents: Long, c: SharedConfig): Int = when { cents <= 0 -> 0; cents <= c.heat1 -> 1; cents <= c.heat2 -> 2; cents <= c.heat3 -> 3; else -> 4 }

    fun heat(entries: List<Entry>, period: Period, today: LocalDate, payday: Int?): Heat {
        val totals = entries.between(period).groupBy { it.date }.mapValues { it.value.total() }
        val past = (0 until period.elapsed(today)).map { period.start.plusDays(it.toLong()) }
        val m = past.associateWith { totals[it.toEpochDay()] ?: 0L }
        fun avg(l: Collection<Long>) = if (l.isEmpty()) 0L else l.sum() / l.size
        val near = payday?.let { p -> m.filterKeys { d ->
            val pay = Period.containing(d, p).start
            d.toEpochDay() - pay.toEpochDay() in 0..6
        } }
        return Heat(m, m.count { it.value == 0L }, m.entries.groupBy { it.key.dayOfWeek.value }.mapValues { g -> avg(g.value.map { it.value }) }.filterValues { it > 0 }.maxByOrNull { it.value }?.key,
            avg(m.filterKeys { it.dayOfWeek.value <= 5 }.values), avg(m.filterKeys { it.dayOfWeek.value > 5 }.values),
            near?.let { avg(it.values) }, near?.let { x -> avg(m.filterKeys { it !in x }.values) })
    }

    // ---------- Pressupostos ----------
    data class BudgetState(val budget: Budget, val period: Period, val spent: Long, val forecast: Long, val reliable: Boolean) {
        val available get() = budget.cents - spent
        val percent get() = if (budget.cents > 0) (spent * 100.0 / budget.cents).roundToLong().toInt() else 0
        val deviation get() = forecast - budget.cents
        /** Llindar actiu més alt superat (70, 85 o 100). */
        val warning: Int? get() = when { budget.cents <= 0 -> null; percent >= 100 && budget.warn100 -> 100; percent >= 85 && budget.warn85 -> 85; percent >= 70 && budget.warn70 -> 70; else -> null }
    }

    fun budgetState(s: Snapshot, b: Budget, today: LocalDate): BudgetState {
        val sd = s.config.periodStartDay
        val p = if (b.period == BudgetPeriod.MONTH) Period.containing(today, sd) else RangePreset.YEAR.period(today, sd)
        val target = s.category(b.categoryId)
        val src = when { b.categoryId == null -> s.entries; target?.parentId != null -> s.entries.filter { it.subcategoryId == target.id }; else -> s.entries.filter { it.categoryId == target?.id } }
        val pc = pace(src, p, p.previous(sd), b.cents, today)
        return BudgetState(b, p, pc.spent, pc.forecast, pc.reliable)
    }

    const val FAMILY_BUDGET = "budget_family"
    fun familyBudget(s: Snapshot): Long = s.budgets.firstOrNull { it.id == FAMILY_BUDGET }?.cents ?: 0
}
