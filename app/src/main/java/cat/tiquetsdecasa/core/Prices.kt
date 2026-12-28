package cat.tiquetsdecasa.core

import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.roundToLong

/** Observació de preu deduïda d'una línia de tiquet o introduïda a mà. */
data class PriceObs(
    val productId: String, val storeId: String?, val date: Long,
    /** Preu d'un envàs (o de la quantitat pesada), abans i després de descompte. */
    val originalCents: Long, val discountCents: Long, val finalCents: Long,
    val content: Double, val unit: MeasureUnit, val perUnit: UnitPrice, /** true si es ven a pes i no té envàs. */ val byWeight: Boolean, val expenseId: String?,
)

object Prices {
    fun observations(s: Snapshot): List<PriceObs> {
        val fromTickets = s.expenses.filter { it.kind != ExpenseKind.REFUND }.flatMap { e ->
            val lines = s.linesByExpense[e.id].orEmpty()
            val disc = lines.filter { it.kind == LineKind.DISCOUNT && it.discountFor != null }.groupBy { it.discountFor }.mapValues { g -> g.value.sumOf { it.cents } }
            lines.mapNotNull { l -> observe(e, l, disc[l.id] ?: 0) }
        }
        val manual = s.manualPrices.mapNotNull { m ->
            val final = m.cents - m.discountCents
            Units.price(final, m.netQty, m.netUnit)?.let { PriceObs(m.productId, m.storeId, m.date, m.cents, m.discountCents, final, m.netQty, m.netUnit, it, false, null) }
        }
        return (fromTickets + manual).sortedBy { it.date }
    }

    private fun observe(e: Expense, l: ExpenseLine, discount: Long): PriceObs? {
        if (l.kind != LineKind.PRODUCT || l.productId == null || l.cents <= 0 || l.qty <= 0) return null
        val final = l.cents + discount
        if (final < 0) return null
        val weighed = l.unit.dim == Dim.MASS || l.unit.dim == Dim.VOLUME
        if (weighed) return Units.price(final, l.qty, l.unit)?.let { PriceObs(l.productId, e.storeId, e.date, l.cents, -discount, final, l.qty, l.unit, it, true, e.id) }
        // Per envasos: sense contingut net conegut no es pot normalitzar a kg o litre, només per unitat.
        val packs = l.qty * (if (l.unit.dim == Dim.COUNT) l.unit.toBase else 1.0)
        val content = l.netQty ?: 1.0
        val unit = l.netUnit ?: (if (l.unit.dim == Dim.COUNT) MeasureUnit.U else l.unit)
        fun per(c: Long) = (c / packs).roundToLong()
        return Units.price(final, packs * content, unit)?.let { PriceObs(l.productId, e.storeId, e.date, per(l.cents), per(-discount), per(final), content, unit, it, false, e.id) }
    }

    data class Summary(val last: PriceObs, val best: PriceObs, val average: UnitPrice, val count: Int)

    /** Només resumeix observacions de la mateixa magnitud que l'última (mai kg amb unitats). */
    fun summary(obs: List<PriceObs>): Summary? {
        val last = obs.maxByOrNull { it.date } ?: return null
        val c = obs.filter { it.perUnit.dim == last.perUnit.dim }
        return Summary(last, c.minBy { it.perUnit.cents }, UnitPrice(c.sumOf { it.perUnit.cents } / c.size, last.perUnit.dim), c.size)
    }

    enum class ChangeKind { UP, DOWN, SHRINK, FORMAT, FAKE_OFFER }
    data class Change(val kind: ChangeKind, val productId: String, val storeId: String?, val date: Long, val before: PriceObs, val after: PriceObs, val percent: Double, val text: String)

    /** Canvis entre observacions consecutives del mateix producte al mateix establiment. */
    fun changes(s: Snapshot, all: List<PriceObs> = s.prices, minPercent: Double = 3.0): List<Change> =
        all.groupBy { it.productId to it.storeId }.flatMap { (k, l) ->
            if (k.second == null) return@flatMap emptyList()
            val name = s.productById[k.first]?.name ?: "El producte"
            val o = l.sortedBy { it.date }
            val out = mutableListOf<Change>()
            o.zipWithNext { a, b ->
                if (a.perUnit.dim != b.perUnit.dim || a.perUnit.cents <= 0) return@zipWithNext
                val pct = (b.perUnit.cents / a.perUnit.cents - 1) * 100
                val ca = a.content * a.unit.toBase; val cb = b.content * b.unit.toBase
                val packs = !a.byWeight && !b.byWeight && a.unit.dim != Dim.CONTAINER
                fun add(kd: ChangeKind, t: String) { out += Change(kd, k.first, k.second, b.date, a, b, pct, t) }
                val w = if (pct > 0) "augmentat" else "baixat"
                when {
                    packs && cb < ca * 0.995 && b.originalCents >= a.originalCents * 0.99 && pct > 0 -> add(ChangeKind.SHRINK,
                        (if (b.originalCents == a.originalCents) "$name continua costant ${Money.format(b.originalCents)}, però ha" else "$name ara costa ${Money.format(b.originalCents)} i ha") +
                            " passat de ${Units.format(a.content, a.unit)} a ${Units.format(b.content, b.unit)}. El preu per ${b.perUnit.dim.base} ha augmentat un ${pct(pct)}.")
                    packs && abs(cb - ca) > ca * 0.005 -> add(ChangeKind.FORMAT, "$name ha canviat de format: de ${Units.format(a.content, a.unit)} a ${Units.format(b.content, b.unit)}. El preu per ${b.perUnit.dim.base} ha $w un ${pct(abs(pct))}.")
                    pct >= minPercent -> add(ChangeKind.UP, "El preu de $name ha augmentat un ${pct(pct)}.")
                    pct <= -minPercent -> add(ChangeKind.DOWN, "El preu de $name ha baixat un ${pct(-pct)}.")
                }
            }
            o.forEachIndexed { i, b ->
                val normal = o.take(i).filter { it.discountCents == 0L && it.perUnit.dim == b.perUnit.dim }.map { it.perUnit.cents }.sorted()
                if (b.discountCents > 0 && normal.size >= 2) {
                    val med = normal[normal.size / 2]
                    if (b.perUnit.cents >= med * 0.99) out += Change(ChangeKind.FAKE_OFFER, k.first, k.second, b.date, o[i - 1], b, (b.perUnit.cents / med - 1) * 100,
                        "L'oferta de $name (${b.perUnit.format()}) no millora el preu habitual.")
                }
            }
            out
        }.sortedByDescending { it.date }

    fun pct(p: Double): String = "%.1f".format(p).replace('.', ',').removeSuffix(",0") + "%"

    // ---------- Gràfica 5: la mateixa cistella a cada súper ----------
    data class BasketCell(val item: BasketItem, val cents: Long, val obs: PriceObs)
    data class StoreBasket(val storeId: String, val cells: List<BasketCell>, val missing: List<BasketItem>, /** Cost dels productes comuns a tots els establiments comparats. */ val commonCents: Long) {
        val cents get() = cells.sumOf { it.cents }
        val coverage get() = if (cells.size + missing.size == 0) 0 else cells.size * 100 / (cells.size + missing.size)
        val complete get() = missing.isEmpty() && cells.isNotEmpty()
        val oldest get() = cells.minOfOrNull { it.obs.date }
        val newest get() = cells.maxOfOrNull { it.obs.date }
    }
    /** [common]: productes amb preu vigent a tots els establiments; l'ordre i les diferències només es basen en aquests. */
    data class BasketComparison(val stores: List<StoreBasket>, val common: List<BasketItem>) {
        val cheapest get() = if (common.isEmpty() || stores.size < 2) null else stores.first()
        fun diff(b: StoreBasket) = b.commonCents - (cheapest?.commonCents ?: b.commonCents)
        fun diffPercent(b: StoreBasket): Double? = cheapest?.takeIf { it.commonCents > 0 }?.let { diff(b) * 100.0 / it.commonCents }
        val complete get() = stores.isNotEmpty() && stores.all { it.complete }
    }

    fun compareBasket(basket: List<BasketItem>, prices: List<PriceObs>, storeIds: List<String>, today: LocalDate, maxAgeDays: Int): BasketComparison {
        val valid = prices.filter { it.storeId != null && today.toEpochDay() - it.date in 0..maxAgeDays.toLong() }
        val raw = storeIds.map { st ->
            val cells = basket.mapNotNull { b ->
                val o = valid.filter { it.productId == b.productId && it.storeId == st && it.perUnit.dim == b.unit.dim }.maxByOrNull { it.date } ?: return@mapNotNull null
                BasketCell(b, (o.perUnit.cents * b.qty * b.unit.toBase).roundToLong(), o)
            }
            StoreBasket(st, cells, basket - cells.map { it.item }.toSet(), 0)
        }.filter { it.cells.isNotEmpty() }
        val common = basket.filter { b -> raw.isNotEmpty() && raw.all { r -> r.cells.any { it.item.id == b.id } } }
        val ids = common.map { it.id }.toSet()
        return BasketComparison(raw.map { r -> r.copy(commonCents = r.cells.filter { it.item.id in ids }.sumOf { it.cents }) }
            .sortedWith(compareBy({ it.commonCents }, { -it.coverage })), common)
    }

    /** Estimació del cost d'un element de la llista. null = no se sap (mai 0). */
    data class Estimate(val cents: Long, val packs: Int?, val packText: String?, val obs: PriceObs?)

    fun estimate(s: Snapshot, item: ShoppingItem): Estimate? {
        val obs = item.productId?.let { p -> s.prices.filter { it.productId == p } }.orEmpty()
        val o = obs.filter { it.storeId == item.storeId && item.storeId != null }.maxByOrNull { it.date } ?: obs.maxByOrNull { it.date }
        val fmt = item.productId?.let { p -> s.formats.filter { it.productId == p } }.orEmpty()
            .let { f -> f.firstOrNull { it.usual && (it.storeId == item.storeId || it.storeId == null) } ?: f.firstOrNull { it.storeId == item.storeId } ?: f.firstOrNull() }
        val (pq, pu) = when { fmt != null -> fmt.qty to fmt.unit; o != null && !o.byWeight -> o.content to o.unit; else -> null to null }
        val packs = if (pq != null && pu != null) Units.packsNeeded(item.qty, item.unit, pq, pu) else null
        val packText = if (packs != null && pq != null && pu != null && !(pu == MeasureUnit.U && pq == 1.0)) "$packs × ${Units.format(pq, pu)}" else null
        if (item.estimateCents != null) return Estimate(item.estimateCents, packs, packText, o)
        if (o == null) return null
        val cents = when {
            packs != null && pq != null && pu != null && pu.dim == o.perUnit.dim -> (o.perUnit.cents * packs * pq * pu.toBase).roundToLong()
            item.unit.dim == Dim.CONTAINER && !o.byWeight -> (o.finalCents * item.qty).roundToLong()
            item.unit.dim == o.perUnit.dim -> (o.perUnit.cents * item.qty * item.unit.toBase).roundToLong()
            else -> return null
        }
        return Estimate(cents, packs, packText, o)
    }

    /** Text amb el paquet a comprar, encara que no se'n conegui el preu. null si el format no es coneix. */
    fun packHint(s: Snapshot, item: ShoppingItem): String? {
        estimate(s, item)?.let { return it.packText }
        val f = s.formats.filter { it.productId == item.productId }.let { l -> l.firstOrNull { it.usual } ?: l.firstOrNull() } ?: return null
        return Units.packsNeeded(item.qty, item.unit, f.qty, f.unit)?.let { "$it × ${Units.format(f.qty, f.unit)}" }
    }
}
