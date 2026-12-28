package cat.tiquetsdecasa.core

import java.time.LocalDate

/** Magatzem en memòria amb la mateixa semàntica que Room: per provar sincronització sense Android. */
class MemStore(val device: String, var time: Long = 1_000_000L, seed: Boolean = true) : RecordStore {
    val clock = HybridClock(device) { time }
    val records = LinkedHashMap<String, SyncRecord>()
    val dirty = LinkedHashSet<String>()
    init { if (seed) Seeds.all().forEach { e -> val t = Types.of(e); val r = Merge.stamp(null, t.name, t.encode(e), HybridClock.ZERO); records[r.key] = r; dirty += r.key } }
    fun save(vararg e: Synced) = save(e.toList())
    fun save(l: List<Synced>) { time++; l.forEach { e -> val t = Types.of(e); val k = "${t.name}:${e.id}"; records[k] = Merge.stamp(records[k], t.name, t.encode(e), clock.next()); dirty += k } }
    override suspend fun get(key: String) = records[key]
    override suspend fun pending(limit: Int) = dirty.take(limit).map { records[it]!! }
    override suspend fun apply(records: List<SyncRecord>) { records.forEach { this.records[it.key] = it } }
    override suspend fun markSent(sent: List<SyncRecord>) { sent.forEach { if (records[it.key]?.clocks == it.clocks) dirty -= it.key } }
    fun entities(): List<Synced> = records.values.map { Types.byName(it.type)!!.decode(it.resolved()) }
    fun snapshot() = snapshotOf(entities())
}

fun snapshotOf(all: List<Synced>): Snapshot {
    val l = all.filter { !it.deleted }
    return Snapshot(l.filterIsInstance<Person>(), l.filterIsInstance<Store>(), l.filterIsInstance<Category>(), l.filterIsInstance<Product>(), l.filterIsInstance<ProductAlias>(), l.filterIsInstance<ProductFormat>(), l.filterIsInstance<Expense>(),
        l.filterIsInstance<ExpenseLine>(), l.filterIsInstance<ManualPrice>(), l.filterIsInstance<ShoppingList>(), l.filterIsInstance<ShoppingItem>(), l.filterIsInstance<Template>(), l.filterIsInstance<TemplateItem>(), l.filterIsInstance<Wish>(),
        l.filterIsInstance<Budget>(), l.filterIsInstance<AntDecision>(), l.filterIsInstance<ClassRule>(), l.filterIsInstance<BasketItem>(), l.filterIsInstance<Setting>())
}

/** Servidor en memòria: fusiona com la transacció de Firestore. */
class MemRemote : RemoteStore {
    val docs = LinkedHashMap<String, Pair<Long, SyncRecord>>(); var seq = 0L; var online = true; var failAfterWrite = false
    override suspend fun push(records: List<SyncRecord>) {
        check(online) { "sense connexió" }
        records.forEach { docs[it.key] = ++seq to Merge.merge(docs[it.key]?.second, it) }
        if (failAfterWrite) { failAfterWrite = false; error("connexió perduda després d'escriure") }
    }
    override suspend fun pull(cursor: String?): Pair<List<SyncRecord>, String?> { check(online) { "sense connexió" }; val c = cursor?.toLong() ?: 0; return docs.values.filter { it.first > c }.map { it.second } to seq.toString() }
}

fun day(s: String): Long = Dates.parse(s)!!.toEpochDay()
fun date(s: String): LocalDate = Dates.parse(s)!!
fun manual(s: Snapshot, cents: Long, cat: String, d: String, sub: String? = null, name: String = "", store: String? = null, nec: Necessity = Necessity.NONE) =
    ExpenseOps.save(s, ExpenseOps.Manual(cents, cat, sub, name, store, day(d), necessity = nec))
fun rows(t: String) = t.trimIndent().lines().map { TextRow(it) }
fun <T> blocking(b: suspend () -> T): T = kotlinx.coroutines.runBlocking { b() }
