package cat.tiquetsdecasa.core

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Registre de tipus sincronitzables: fa genèriques la sincronització i les còpies de seguretat. */
class EntityType<T : Synced>(val name: String, val serializer: KSerializer<T>, private val cls: Class<T>) {
    fun encode(e: Synced): JsonObject = Types.json.encodeToJsonElement(serializer, cls.cast(e)!!).jsonObject
    fun decode(o: JsonObject): T = Types.json.decodeFromJsonElement(serializer, o)
    fun matches(e: Synced) = cls.isInstance(e)
}

object Types {
    val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; coerceInputValues = true }
    private inline fun <reified T : Synced> t(name: String, s: KSerializer<T>) = EntityType(name, s, T::class.java)
    val all: List<EntityType<*>> = listOf(
        t("person", Person.serializer()), t("store", Store.serializer()), t("category", Category.serializer()), t("product", Product.serializer()), t("product_alias", ProductAlias.serializer()),
        t("product_format", ProductFormat.serializer()), t("expense", Expense.serializer()), t("expense_line", ExpenseLine.serializer()), t("manual_price", ManualPrice.serializer()),
        t("shopping_list", ShoppingList.serializer()), t("shopping_item", ShoppingItem.serializer()), t("template", Template.serializer()), t("template_item", TemplateItem.serializer()),
        t("wish", Wish.serializer()), t("budget", Budget.serializer()), t("ant_decision", AntDecision.serializer()), t("class_rule", ClassRule.serializer()), t("basket_item", BasketItem.serializer()), t("setting", Setting.serializer()),
    )
    private val byName = all.associateBy { it.name }
    fun byName(n: String) = byName[n]
    fun of(e: Synced): EntityType<*> = all.first { it.matches(e) }
    /** Camps que no surten mai del dispositiu. */
    val localFields = setOf("photo")
}

/** Rellotge híbrid (hora + comptador + dispositiu): ordenable com a text i sempre creixent encara que l'hora del mòbil retrocedeixi. */
class HybridClock(private val device: String, private val now: () -> Long = System::currentTimeMillis) {
    private var last = 0L; private var n = 0
    @Synchronized fun next(): String { val t = now(); if (t > last) { last = t; n = 0 } else n++; return stamp(last, n, device) }
    @Synchronized fun observe(clock: String) {
        val t = clock.substringBefore('-').toLongOrNull() ?: return; val k = clock.split('-').getOrNull(1)?.toIntOrNull() ?: 0
        // Es compara l'hora i, si és la mateixa, el comptador: el rellotge propi ha de quedar sempre per sobre del rebut.
        if ((t > last || t == last && k > n) && t < now() + 86_400_000) { last = t; n = k }
    }
    companion object {
        const val ZERO = "0000000000000-00000-seed"
        fun stamp(t: Long, n: Int, device: String) = "%013d-%05d-%s".format(java.util.Locale.ROOT, t, n, device)
    }
}

/** Registre amb un rellotge per camp: dues edicions simultànies de camps diferents es conserven totes dues. */
@Serializable
data class SyncRecord(val type: String, val id: String, val fields: Map<String, JsonElement>, val clocks: Map<String, String>) {
    val key get() = "$type:$id"
    /** Estat a materialitzar. Una edició posterior a l'eliminació recupera el registre. */
    fun resolved(): JsonObject {
        val del = (fields["deleted"] as? JsonPrimitive)?.booleanOrNull == true
        val delClock = clocks["deleted"] ?: HybridClock.ZERO
        val revived = del && clocks.any { it.key != "deleted" && it.value > delClock }
        return JsonObject(if (revived) fields + ("deleted" to JsonPrimitive(false)) else fields)
    }
}

object Merge {
    /** Marca només els camps que han canviat. */
    fun stamp(prev: SyncRecord?, type: String, value: JsonObject, clock: String): SyncRecord {
        val fields = value.filterKeys { it !in Types.localFields }
        // "deleted" visible i "deleted" emmagatzemat poden diferir si el registre s'havia recuperat.
        val before = prev?.resolved()
        val changed = fields.filter { (k, v) -> before?.get(k) != v }.keys
        return SyncRecord(type, value["id"]!!.jsonPrimitive.content, (prev?.fields ?: emptyMap()) + fields.filterKeys { it in changed || prev == null }, (prev?.clocks ?: emptyMap()) + changed.associateWith { clock })
    }

    /** Commutativa, associativa i idempotent: l'ordre d'arribada no altera el resultat. */
    fun merge(a: SyncRecord?, b: SyncRecord): SyncRecord {
        if (a == null) return b
        val f = HashMap(a.fields); val c = HashMap(a.clocks)
        for ((k, v) in b.fields) {
            val ca = c[k] ?: ""; val cb = b.clocks[k] ?: ""
            if (k !in f || cb > ca || (cb == ca && v.toString() > f[k].toString())) { f[k] = v; if (cb.isNotEmpty()) c[k] = cb }
        }
        return SyncRecord(a.type, a.id, f.toSortedMap(), c.toSortedMap())
    }
}

/** Costat local de la sincronització (Room a l'aplicació, memòria a les proves). */
interface RecordStore {
    suspend fun get(key: String): SyncRecord?
    /** Canvis pendents d'enviar; la cua és persistent. */
    suspend fun pending(limit: Int): List<SyncRecord>
    /** Desa el resultat fusionat i actualitza l'entitat visible. */
    suspend fun apply(records: List<SyncRecord>)
    /** Treu de la cua només si no ha tornat a canviar mentre s'enviava. */
    suspend fun markSent(sent: List<SyncRecord>)
}
/** Costat remot. [push] ha de fusionar dins d'una transacció, mai sobreescriure. */
interface RemoteStore {
    suspend fun push(records: List<SyncRecord>)
    /** Canvis posteriors al cursor, amb el cursor nou. */
    suspend fun pull(cursor: String?): Pair<List<SyncRecord>, String?>
}

class SyncEngine(private val local: RecordStore, private val remote: RemoteStore, private val clock: HybridClock) {
    data class Result(val sent: Int, val received: Int, val cursor: String?)

    suspend fun sync(cursor: String?): Result {
        var sent = 0
        while (true) {
            val batch = local.pending(100)
            if (batch.isEmpty()) break
            remote.push(batch); local.markSent(batch); sent += batch.size
        }
        val (records, next) = remote.pull(cursor)
        receive(records)
        return Result(sent, records.size, next ?: cursor)
    }

    suspend fun receive(records: List<SyncRecord>) {
        val valid = records.filter { Types.byName(it.type) != null && it.fields["id"] == JsonPrimitive(it.id) }
        valid.forEach { r -> r.clocks.values.maxOrNull()?.let { clock.observe(it) } }
        val merged = valid.groupBy { it.key }.map { (k, l) -> l.fold(local.get(k)) { a, b -> Merge.merge(a, b) }!! }
        if (merged.isNotEmpty()) local.apply(merged)
    }
}
