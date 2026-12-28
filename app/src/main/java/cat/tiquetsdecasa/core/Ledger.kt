package cat.tiquetsdecasa.core

import java.time.LocalDate

/** Apunt econòmic: una línia de producte amb els descomptes ja aplicats. La suma d'apunts d'una despesa n'és el total. */
data class Entry(
    val expense: Expense, val line: ExpenseLine, val cents: Long, val categoryId: String, val subcategoryId: String?, val beneficiaryId: String?,
) {
    val date: Long get() = expense.date
    val name: String get() = line.name
    val pets: List<String> get() = line.petIds.split(',').filter { it.isNotBlank() }
}

object Ledger {
    const val OTHER = "cat_altres"

    fun flatten(s: Snapshot): List<Entry> = s.expenses.sortedWith(compareByDescending<Expense> { it.date }.thenByDescending { it.minute ?: -1 }.thenBy { it.id })
        .flatMap { e -> entriesOf(s, e, s.linesByExpense[e.id].orEmpty()) }

    /** Aplica els descomptes a la seva línia i reparteix els generals i els ajustos entre tots els productes. */
    fun netAmounts(lines: List<ExpenseLine>): Map<ExpenseLine, Long> {
        val products = lines.filter { it.kind == LineKind.PRODUCT }.sortedBy { it.sort }
        if (products.isEmpty()) return lines.associateWith { it.cents }
        val net = LinkedHashMap<String, Long>().apply { products.forEach { put(it.id, it.cents) } }
        var general = 0L
        lines.filter { it.kind != LineKind.PRODUCT }.forEach { d -> if (d.discountFor in net) net[d.discountFor!!] = net[d.discountFor]!! + d.cents else general += d.cents }
        if (general != 0L) Money.allocate(general, products.map { net[it.id]!! }).forEachIndexed { i, c -> net[products[i].id] = net[products[i].id]!! + c }
        return products.associateWith { net[it.id]!! }
    }

    private fun entriesOf(s: Snapshot, e: Expense, lines: List<ExpenseLine>): List<Entry> = netAmounts(lines).map { (l, c) ->
        val cat = s.category(l.categoryId)
        val sub = s.category(l.subcategoryId)
        // Si una subcategoria s'ha fusionat amb una d'una altra categoria, mana la categoria de la subcategoria.
        Entry(e, l, c, sub?.parentId?.let { s.category(it)?.id } ?: cat?.id ?: OTHER, sub?.id, l.beneficiaryId ?: e.beneficiaryId)
    }

    fun lineSum(lines: List<ExpenseLine>) = lines.sumOf { it.cents }

    /** Afegeix una línia d'ajust si la suma no quadra, de manera que l'invariant sempre es compleix. */
    fun balance(expense: Expense, lines: List<ExpenseLine>): List<ExpenseLine> {
        val real = lines.filter { it.kind != LineKind.ADJUSTMENT }
        val diff = expense.totalCents - lineSum(real)
        return if (diff == 0L) real else real + ExpenseLine(
            id = expense.id + "_adj", expenseId = expense.id, sort = 9999, kind = LineKind.ADJUSTMENT, name = "Ajust de tiquet", cents = diff, lowConfidence = true,
        )
    }

    /** Tiquets que poden ser el mateix: mateixa data i total, i cap contradicció d'establiment ni d'hora. */
    fun duplicatesOf(e: Expense, all: List<Expense>): List<Expense> = all.filter { o ->
        o.id != e.id && !o.deleted && o.date == e.date && o.totalCents == e.totalCents && e.totalCents != 0L &&
            (o.storeId == null || e.storeId == null || o.storeId == e.storeId) && (o.minute == null || e.minute == null || o.minute == e.minute) &&
            (o.kind != ExpenseKind.MANUAL || e.kind != ExpenseKind.MANUAL)
    }

    /** Parelles pendents de revisar (p. ex. el mateix tiquet escanejat des de dos mòbils). */
    fun pendingDuplicates(s: Snapshot): List<Pair<Expense, Expense>> {
        val c = s.expenses.groupBy { it.date to it.totalCents }
        return c.values.filter { it.size > 1 }.flatMap { g -> g.sortedBy { it.id }.let { l -> l.flatMapIndexed { i, a -> duplicatesOf(a, l.drop(i + 1)).map { a to it } } } }
            .filterNot { (a, b) -> a.duplicateOk || b.duplicateOk }
    }
}

/** Filtres de l'historial i de les estadístiques. */
data class ExpenseFilter(
    val from: Long? = null, val to: Long? = null, val text: String = "", val categoryId: String? = null, val subcategoryId: String? = null, val storeId: String? = null,
    val payerId: String? = null, val beneficiaryId: String? = null, val petId: String? = null, val gifteeId: String? = null, val kind: ExpenseKind? = null,
    val planning: Planning? = null, val minCents: Long? = null, val maxCents: Long? = null, val necessity: Necessity? = null,
) {
    fun matches(s: Snapshot, e: Entry): Boolean {
        val x = e.expense
        if (from != null && x.date < from || to != null && x.date > to) return false
        if (categoryId != null && e.categoryId != categoryId || subcategoryId != null && e.subcategoryId != subcategoryId) return false
        if (storeId != null && x.storeId != storeId || payerId != null && x.payerId != payerId || beneficiaryId != null && e.beneficiaryId != beneficiaryId) return false
        if (petId != null && petId !in e.pets || gifteeId != null && e.line.gifteeId != gifteeId) return false
        if (kind != null && x.kind != kind || planning != null && x.planning != planning || necessity != null && e.line.necessity != necessity) return false
        if (minCents != null && x.totalCents < minCents || maxCents != null && x.totalCents > maxCents) return false
        if (text.isNotBlank()) {
            val hay = TextMatch.norm(listOf(e.name, s.productById[e.line.productId]?.name.orEmpty(), s.storeName(x.storeId), x.notes, s.categoryName(e.categoryId),
                e.subcategoryId?.let { s.categoryName(it) }.orEmpty(), Money.format(x.totalCents)).joinToString(" "))
            if (!TextMatch.norm(text).split(" ").all { it in hay }) return false
        }
        return true
    }
    val activeCount get() = listOfNotNull(from ?: to, categoryId, subcategoryId, storeId, payerId, beneficiaryId, petId, gifteeId, kind, planning, minCents ?: maxCents, necessity).size
}

fun List<Entry>.between(p: Period) = filter { it.date in p }
fun List<Entry>.total() = sumOf { it.cents }

enum class RangePreset(val label: String) {
    TODAY("Avui"), WEEK("Aquesta setmana"), MONTH("Aquest mes"), PREV_MONTH("Mes anterior"), M3("Últims 3 mesos"), M6("Últims 6 mesos"), YEAR("Aquest any"), PREV_YEAR("Any anterior"), CUSTOM("Personalitzat");

    fun period(today: LocalDate, startDay: Int, custom: Period? = null): Period {
        val cur = Period.containing(today, startDay)
        val tomorrow = today.plusDays(1)
        return when (this) {
            TODAY -> Period(today, tomorrow)
            WEEK -> today.minusDays((today.dayOfWeek.value - 1).toLong()).let { Period(it, it.plusDays(7)) }
            MONTH -> cur
            PREV_MONTH -> cur.previous(startDay)
            M3 -> Period(cur.previous(startDay).previous(startDay).start, cur.endExclusive)
            M6 -> Period((1..5).fold(cur) { p, _ -> p.previous(startDay) }.start, cur.endExclusive)
            YEAR -> Period(LocalDate.of(today.year, 1, 1), LocalDate.of(today.year + 1, 1, 1))
            PREV_YEAR -> Period(LocalDate.of(today.year - 1, 1, 1), LocalDate.of(today.year, 1, 1))
            CUSTOM -> custom ?: cur
        }
    }
}
