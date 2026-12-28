package cat.tiquetsdecasa.data

import androidx.room.withTransaction
import cat.tiquetsdecasa.core.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

/** Font única de dades. Room és sempre la font principal; la sincronització només hi aplica canvis. */
@OptIn(FlowPreview::class)
class Repo(private val db: AppDatabase, private val clock: HybridClock, scope: CoroutineScope) : RecordStore {
    /** S'invoca després de cada canvi local (programa la sincronització si està activada). */
    var onLocalChange: () -> Unit = {}

    @Suppress("UNCHECKED_CAST")
    val snapshot: StateFlow<Snapshot?> = combine(
        listOf<Flow<List<Any>>>(
            db.person().live(), db.store().live(), db.category().live(), db.product().live(), db.productAlias().live(), db.productFormat().live(), db.expense().live(), db.expenseLine().live(), db.manualPrice().live(),
            db.shoppingList().live(), db.shoppingItem().live(), db.template().live(), db.templateItem().live(), db.wish().live(), db.budget().live(), db.antDecision().live(), db.classRule().live(), db.basketItem().live(), db.setting().live(),
        ),
    ) { a ->
        Snapshot(
            a[0] as List<Person>, a[1] as List<Store>, a[2] as List<Category>, a[3] as List<Product>, a[4] as List<ProductAlias>, a[5] as List<ProductFormat>, a[6] as List<Expense>, a[7] as List<ExpenseLine>, a[8] as List<ManualPrice>,
            a[9] as List<ShoppingList>, a[10] as List<ShoppingItem>, a[11] as List<Template>, a[12] as List<TemplateItem>, a[13] as List<Wish>, a[14] as List<Budget>, a[15] as List<AntDecision>, a[16] as List<ClassRule>,
            a[17] as List<BasketItem>, a[18] as List<Setting>,
        ).also { it.entries; it.prices } // Es calculen en segon pla, no al fil de la interfície.
    }.debounce(40).flowOn(Dispatchers.Default).stateIn(scope, SharingStarted.Eagerly, null)

    val pendingCount: Flow<Int> = db.syncMeta().pendingCount()

    /** Carrega només les dades inicials que no hi han estat mai; no toca res que l'usuari hagi editat o eliminat. */
    suspend fun seed() = db.withTransaction {
        val known = db.syncMeta().keys().toSet()
        val new = Seeds.all().filter { key(it) !in known }
        if (new.isNotEmpty()) write(new.map { Merge.stamp(null, Types.of(it).name, Types.of(it).encode(it), HybridClock.ZERO) to true })
    }

    private fun key(e: Synced) = Types.of(e).name + ":" + e.id

    /** Estat anterior de les entitats modificades: permet desfer qualsevol operació. */
    class Undo internal constructor(internal val previous: List<Synced>)

    /** Desa de manera atòmica i anota només els camps que han canviat. */
    suspend fun save(entities: List<Synced>): Undo {
        if (entities.isEmpty()) return Undo(emptyList())
        val previous = db.withTransaction {
            val old = mutableListOf<Synced>()
            val out = entities.map { e ->
                val t = Types.of(e); val json = t.encode(e)
                val before = table(t.name).get(e.id)
                old += before ?: t.decode(JsonObject(json + ("deleted" to JsonPrimitive(true)))) as Synced
                Merge.stamp(get(t.name + ":" + e.id), t.name, json, clock.next()) to true
            }
            // El camp "photo" és local i el registre de sincronització no el porta.
            write(out, entities.associateBy { key(it) })
            old
        }
        onLocalChange()
        return Undo(previous)
    }
    suspend fun save(vararg e: Synced) = save(e.toList())
    suspend fun undo(u: Undo) { save(u.previous) }

    @Suppress("UNCHECKED_CAST")
    private fun table(type: String) = db.tables.getValue(type) as TableDao<Synced>

    private suspend fun write(records: List<Pair<SyncRecord, Boolean>>, local: Map<String, Synced> = emptyMap()) {
        records.groupBy { it.first.type }.forEach { (type, l) ->
            val t = Types.byName(type) ?: return@forEach
            val dao = table(type)
            dao.upsert(l.map { (r, _) ->
                val photo: JsonElement? = (local[r.key] ?: dao.get(r.id))?.let { t.encode(it)["photo"] }
                val o = r.resolved()
                t.decode(if (photo != null) JsonObject(o + ("photo" to photo)) else o) as Synced
            })
        }
        db.syncMeta().upsert(records.map { (r, dirty) -> SyncMeta(r.key, r.type, r.id, encodeClocks(r.clocks), (r.fields["deleted"] as? JsonPrimitive)?.booleanOrNull == true, dirty) })
    }
    private fun encodeClocks(c: Map<String, String>) = Types.json.encodeToString(c.toSortedMap() as Map<String, String>)

    private suspend fun record(m: SyncMeta): SyncRecord? {
        val t = Types.byName(m.type) ?: return null
        val e = table(m.type).get(m.entityId) ?: return null
        val fields = t.encode(e).filterKeys { it !in Types.localFields } + ("deleted" to JsonPrimitive(m.rawDeleted))
        return SyncRecord(m.type, m.entityId, fields, Types.json.decodeFromString<Map<String, String>>(m.clocks).filterKeys { it in fields })
    }

    // ----- RecordStore -----
    override suspend fun get(key: String): SyncRecord? = db.syncMeta().get(key)?.let { record(it) }
    override suspend fun pending(limit: Int): List<SyncRecord> = db.withTransaction { db.syncMeta().pending(limit).mapNotNull { record(it) } }
    override suspend fun apply(records: List<SyncRecord>) = db.withTransaction {
        // Es torna a fusionar dins de la transacció: pot haver-hi hagut un canvi local mentre es descarregava.
        write(records.map { r ->
            val meta = db.syncMeta().get(r.key)
            val known = Types.byName(r.type)!!.let { t -> t.encode(t.decode(JsonObject(r.fields)) as Synced).keys }
            val merged = Merge.merge(meta?.let { record(it) }, r.copy(clocks = r.clocks.filterKeys { it in known }))
            merged to (meta?.dirty == true)
        })
    }
    override suspend fun markSent(sent: List<SyncRecord>) = db.withTransaction { sent.forEach { db.syncMeta().markSent(it.key, encodeClocks(it.clocks)) } }

    /** En unir-se a una casa o crear-la cal tornar a enviar-ho tot; la fusió evita duplicats. */
    suspend fun resendAll() = db.syncMeta().markAllDirty()

    suspend fun everything(): List<Synced> = db.withTransaction { Types.all.flatMap { table(it.name).everything() } }

    /** Esborra totes les dades locals i torna a les inicials. Només per canviar de casa, i sempre després d'una còpia. */
    suspend fun reset() { withContext(Dispatchers.IO) { db.clearAllTables() }; seed() }

    /** Restaura una còpia: el que hi ha torna al seu estat i la resta s'elimina de manera reversible. */
    suspend fun restore(entities: List<Synced>) {
        val keep = entities.map { key(it) }.toSet()
        val t = everything().filter { !it.deleted && key(it) !in keep }.map { e -> Types.of(e).let { it.decode(JsonObject(it.encode(e) + ("deleted" to JsonPrimitive(true)))) as Synced } }
        save(entities + t)
    }
}
