package cat.tiquetsdecasa.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Operacions de la llista i de les plantilles. Són pures: retornen què s'ha de desar. */
object Shopping {
    enum class OnDuplicate(val label: String) { MAX("Quedar-se la quantitat més gran"), SUM("Sumar les quantitats"), SKIP("No tocar els que ja hi són") }

    /** Mateix producte pendent a la llista. Si n'hi ha més d'un, prefereix el que té una unitat compatible amb [unit]. */
    fun find(items: List<ShoppingItem>, name: String, productId: String?, unit: MeasureUnit? = null): ShoppingItem? {
        val k = TextMatch.key(name); if (k.isEmpty()) return null
        val same = items.filter { !it.bought && TextMatch.key(it.name) == k }
        return same.firstOrNull { unit == null || Units.convert(1.0, unit, it.unit) != null } ?: same.firstOrNull()
    }

    /** [sources]: noms de les plantilles d'on surt. [mixed]: el mateix producte també hi és amb una unitat que no es pot sumar. */
    data class Combined(val item: TemplateItem, val sources: List<String>, val mixed: Boolean = false)

    /** Uneix productes iguals sumant quantitats convertibles (600 g + 1 kg = 1,6 kg). Mai no suma unitats incompatibles. */
    fun combine(items: List<TemplateItem>, templateName: (String) -> String = { "" }): List<Combined> {
        val out = mutableListOf<Combined>()
        items.forEach { t ->
            val k = TextMatch.key(t.name); val src = templateName(t.templateId).takeIf { it.isNotBlank() }
            val i = out.indexOfFirst { o -> k.isNotEmpty() && TextMatch.key(o.item.name) == k && (o.item.qty == 0.0 || t.qty == 0.0 || Units.convert(1.0, t.unit, o.item.unit) != null) }
            if (i < 0) { out += Combined(t, listOfNotNull(src)); return@forEach }
            val o = out[i].item
            val (q, u) = when { t.qty == 0.0 -> o.qty to o.unit; o.qty == 0.0 -> t.qty to t.unit; else -> o.qty + Units.convert(t.qty, t.unit, o.unit)!! to o.unit }
            val big = when { u == MeasureUnit.G && q >= 1000 -> q / 1000 to MeasureUnit.KG; u == MeasureUnit.ML && q >= 1000 -> q / 1000 to MeasureUnit.L; else -> q to u }
            out[i] = out[i].copy(item = o.copy(qty = Math.round(big.first * 1e6) / 1e6, unit = big.second, enabled = o.enabled || t.enabled, notes = listOf(o.notes, t.notes).filter { it.isNotBlank() }.distinct().joinToString(" · ")), sources = (out[i].sources + listOfNotNull(src)).distinct())
        }
        return out.map { o -> o.copy(mixed = out.count { TextMatch.key(it.item.name) == TextMatch.key(o.item.name) } > 1) }
    }

    /** Diverses plantilles → una sola compra. Només compten els productes seleccionats de cadascuna. */
    fun combineTemplates(s: Snapshot, ids: List<String>): List<Combined> {
        val names = s.templates.associate { it.id to it.name }
        return combine(ids.flatMap { id -> s.templateItems.filter { it.templateId == id && it.enabled }.sortedBy { it.sort } }) { names[it].orEmpty() }.sortedBy { Sections.order(it.item.section) }
    }

    /** Llista nova només amb [chosen]; l'actual s'arxiva i es pot consultar a Compres anteriors. */
    fun startNew(s: Snapshot, chosen: List<TemplateItem>, me: String?, now: Long): List<Synced> {
        val old = s.activeList
        val base = if (old == null) listOf<Synced>(ShoppingList(Ids.new(), "Compra de casa", createdAt = now)) else finish(s, old, false, now)
        val list = base.filterIsInstance<ShoppingList>().last { it.status == ListStatus.ACTIVE && !it.deleted }
        return base + applyTemplate(s, list.id, chosen, OnDuplicate.SUM, me, now)
    }

    fun newItem(s: Snapshot, listId: String, p: ShoppingText.Parsed, me: String?, now: Long): ShoppingItem {
        val pid = ReceiptBuilder.productFor(s, p.name, null)
        val sec = s.productById[pid]?.section?.takeIf { it.isNotBlank() } ?: Sections.guess(p.name)
        return ShoppingItem(Ids.new(), listId, pid, p.name, sec, p.qty, p.unit, addedBy = me, createdAt = now)
    }

    data class Conflict(val template: TemplateItem, val existing: ShoppingItem)
    /** Coincidències amb la compra activa, perquè l'usuari decideixi abans d'afegir. */
    fun conflicts(current: List<ShoppingItem>, chosen: List<TemplateItem>) = chosen.mapNotNull { t -> find(current, t.name, null, t.unit)?.let { Conflict(t, it) } }

    fun applyTemplate(s: Snapshot, listId: String, chosen: List<TemplateItem>, onDup: OnDuplicate, me: String?, now: Long): List<ShoppingItem> {
        val working = LinkedHashMap<String, ShoppingItem>(); s.itemsOf(listId).forEach { working[it.id] = it }
        val changed = LinkedHashMap<String, ShoppingItem>()
        chosen.forEachIndexed { i, t ->
            val q = if (t.qty > 0) t.qty else 1.0
            val same = find(working.values.toList(), t.name, null, t.unit)
            if (same != null && onDup == OnDuplicate.SKIP) return@forEachIndexed
            // "4 u" i "500 g" no es poden sumar: es conserven totes dues en lloc de perdre'n una.
            val ex = same?.takeIf { Units.convert(1.0, t.unit, it.unit) != null }
            val item = if (ex == null) newItem(s, listId, ShoppingText.Parsed(t.name, q, t.unit, true), me, now + i).copy(section = if (t.optional) Sections.guess(t.name) else t.section, notes = t.notes)
            else {
                val conv = Units.convert(q, t.unit, ex.unit)
                when { conv == null -> return@forEachIndexed; onDup == OnDuplicate.SUM -> ex.copy(qty = ex.qty + conv); conv > ex.qty -> ex.copy(qty = conv); else -> return@forEachIndexed }
            }
            working[item.id] = item; changed[item.id] = item
        }
        return changed.values.toList()
    }

    fun toTemplate(s: Snapshot, listId: String, name: String): List<Synced> {
        val t = Template(Ids.new(), name, (s.templates.maxOfOrNull { it.sort } ?: 0) + 1)
        return listOf<Synced>(t) + s.itemsOf(listId).sortedBy { Sections.order(it.section) }.mapIndexed { i, it -> TemplateItem(Ids.new(), t.id, it.name, it.section, it.qty, it.unit, it.notes, sort = i) }
    }

    fun duplicate(s: Snapshot, t: Template): List<Synced> {
        val n = Template(Ids.new(), t.name + " (còpia)", (s.templates.maxOfOrNull { it.sort } ?: 0) + 1)
        return listOf<Synced>(n) + s.templateItems.filter { it.templateId == t.id }.map { it.copy(id = Ids.new(), templateId = n.id) }
    }

    @Serializable data class PlannedItem(val name: String, val productId: String? = null, val qty: Double, val unit: MeasureUnit, val cents: Long? = null, val bought: Boolean = false)
    private val json = Json { ignoreUnknownKeys = true }

    /** Arxiva la compra amb la instantània prevista i n'obre una de nova amb el que ha quedat pendent. */
    fun finish(s: Snapshot, list: ShoppingList, keepPending: Boolean, now: Long): List<Synced> {
        val items = s.itemsOf(list.id)
        val snap = items.map { PlannedItem(it.name, it.productId, it.qty, it.unit, Prices.estimate(s, it)?.cents, it.bought) }
        // Identificadors deterministes: si tots dos mòbils finalitzen la mateixa compra sense connexió, no en surten dues.
        val next = ShoppingList(Ids.of("list", list.id), list.name, createdAt = now)
        val others = s.lists.filter { it.status == ListStatus.ACTIVE && it.id != list.id && list.status == ListStatus.ACTIVE }.map { it.copy(deleted = true) }
        return listOf<Synced>(list.copy(status = ListStatus.ARCHIVED, finishedAt = now, snapshot = json.encodeToString(snap)), next) + others +
            (if (keepPending) items.filter { !it.bought }.map { it.copy(id = Ids.of("item", it.id + next.id), listId = next.id) } else emptyList())
    }
    fun planned(list: ShoppingList): List<PlannedItem> = if (list.snapshot.isBlank()) emptyList() else runCatching { json.decodeFromString<List<PlannedItem>>(list.snapshot) }.getOrDefault(emptyList())

    data class Comparison(val plannedCents: Long, val unknownPrices: Int, val realCents: Long, val missing: List<String>, val extra: List<String>)
    /** Compra prevista contra els tiquets que s'hi han vinculat; null si no n'hi ha cap. */
    fun compare(s: Snapshot, list: ShoppingList): Comparison? {
        val ex = s.expenses.filter { it.listId == list.id }.ifEmpty { return null }
        val plan = planned(list)
        val lines = ex.flatMap { s.linesByExpense[it.id].orEmpty() }
        return Comparison(plan.sumOf { it.cents ?: 0 }, plan.count { it.cents == null }, ex.sumOf { it.totalCents }, plan.filter { !it.bought }.map { it.name }, lines.filter { it.offList && it.kind == LineKind.PRODUCT }.map { it.name })
    }

    data class Costs(val total: Long, val pending: Long, val marked: Long, val unknown: Int)
    fun costs(s: Snapshot, items: List<ShoppingItem>): Costs {
        val e = items.map { it to Prices.estimate(s, it)?.cents }
        return Costs(e.sumOf { it.second ?: 0 }, e.filter { !it.first.bought }.sumOf { it.second ?: 0 }, e.filter { it.first.bought }.sumOf { it.second ?: 0 }, e.count { it.second == null })
    }

    /** Fi de l'espera voluntària d'un desig, o null si no n'hi ha o ja ha passat. */
    fun waitUntil(w: Wish, now: Long): Long? = (w.createdAt + w.waitHours * 3_600_000L).takeIf { w.waitHours > 0 && it > now }
}
