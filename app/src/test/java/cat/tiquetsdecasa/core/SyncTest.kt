package cat.tiquetsdecasa.core

import org.junit.Test
import kotlin.test.*

class SyncTest {
    private val remote = MemRemote()
    private val a = MemStore("dona"); private val b = MemStore("home")
    private val cur = HashMap<String, String?>()
    private fun sync(m: MemStore, r: RemoteStore = remote) = blocking { SyncEngine(m, r, m.clock).sync(cur[m.device]).also { cur[m.device] = it.cursor } }
    private fun both() { sync(a); sync(b); sync(a) }
    private fun same() = assertEquals(a.entities().sortedBy { it.id }, b.entities().sortedBy { it.id })

    @Test fun dosUsuaris() { // (24)
        a.save(manual(a.snapshot(), 1000, "cat_oci", "01/03/2026")); b.save(manual(b.snapshot(), 2500, "cat_llar", "02/03/2026")); both(); same()
        assertEquals(3500, a.snapshot().entries.total()); assertEquals(18, a.snapshot().mainCategories.size); assertEquals(2, a.snapshot().templates.size, "les dades inicials no es dupliquen en unir-se")
    }

    @Test fun edicionsSimultanies() { // (25)
        a.save(ShoppingItem("i", Seeds.ACTIVE_LIST, name = "Llet"), ShoppingItem("j", Seeds.ACTIVE_LIST, name = "Pa")); both()
        val i = a.snapshot().items.first { it.id == "i" }; val j = b.snapshot().items.first { it.id == "j" }
        a.save(i.copy(qty = 3.0)); b.save(j.copy(qty = 5.0)); b.save(i.copy(bought = true, boughtBy = "per_home")); both(); same()
        val r = a.snapshot().items.associateBy { it.id }; assertEquals(3.0, r["i"]!!.qty); assertTrue(r["i"]!!.bought); assertEquals(5.0, r["j"]!!.qty)
        // Mateix camp: guanya l'última edició a tots dos mòbils.
        a.time = 2_000_000; b.time = 3_000_000; a.save(r["i"]!!.copy(notes = "a")); b.save(r["i"]!!.copy(notes = "b")); both(); same(); assertEquals("b", a.snapshot().items.first { it.id == "i" }.notes)
    }

    @Test fun mateixTiquetDesDeDosMobils() { // (26)
        for (m in listOf(a, b)) m.save(ReceiptBuilder.build(m.snapshot(), ReceiptBuilder.draft(m.snapshot(), ReceiptParser.parse(rows("BONPREU\n10/03/2026 18:00\nLLET 1,00\nPA 2,00\nTOTAL 3,00"), m.snapshot().stores, date("10/03/2026")), date("10/03/2026"), null), emptySet(), null))
        both(); same(); val s = a.snapshot(); assertEquals(2, s.expenses.size); assertEquals(1, Ledger.pendingDuplicates(s).size)
        a.save(ExpenseOps.delete(s, Ledger.pendingDuplicates(s)[0].second)); both(); same(); assertEquals(300, b.snapshot().entries.total()); assertTrue(Ledger.pendingDuplicates(b.snapshot()).isEmpty())
    }

    @Test fun offlineCuaIIdempotencia() { // (22), part de lògica
        remote.online = false; a.save(manual(a.snapshot(), 700, "cat_oci", "01/03/2026")); assertFails { sync(a) }; assertEquals(700, a.snapshot().entries.total()); assertTrue(a.dirty.isNotEmpty())
        remote.online = true; remote.failAfterWrite = true; assertFails { sync(a) }; sync(a); sync(a); assertTrue(a.dirty.isEmpty()); sync(b); same(); assertEquals(700, b.snapshot().entries.total())
    }

    @Test fun eliminacions() {
        a.save(ShoppingItem("i", Seeds.ACTIVE_LIST, name = "Llet")); both(); val i = a.snapshot().items.single()
        a.save(i.copy(deleted = true)); both(); same(); assertTrue(b.snapshot().items.isEmpty())
        // Editar-lo després d'haver-lo eliminat l'altre no perd la feina.
        a.save(i.copy(id = "k", deleted = false)); both(); val k = b.snapshot().items.single(); a.time = 5_000_000; a.save(k.copy(deleted = true)); b.time = 6_000_000; b.save(k.copy(qty = 9.0)); both(); same(); assertEquals(9.0, a.snapshot().items.single().qty)
        a.time = 7_000_000; a.save(a.snapshot().items.single().copy(deleted = true)); both(); same(); assertTrue(b.snapshot().items.isEmpty())
    }

    @Test fun duesCompresActivesIFinalitzarAlhora() {
        a.save(ShoppingItem("i", Seeds.ACTIVE_LIST, name = "Llet")); both()
        for (m in listOf(a, b)) m.save(Shopping.finish(m.snapshot(), m.snapshot().activeList!!, true, 5)); both(); same()
        assertEquals(1, a.snapshot().lists.count { it.status == ListStatus.ACTIVE }); assertEquals(1, a.snapshot().itemsOf(a.snapshot().activeList!!.id).size)
        b.save(ShoppingList("altra", "Altra", createdAt = 99), ShoppingItem("z", "altra", name = "Pa")); both(); assertEquals(2, a.snapshot().itemsOf(a.snapshot().activeList!!.id).size, "cap producte queda amagat")
    }

    @Test fun fusioCommutativaIAssociativa() {
        val rnd = java.util.Random(3); fun r() = SyncRecord("setting", "x", listOf("id", "value", "deleted").associateWith { kotlinx.serialization.json.JsonPrimitive("${rnd.nextInt(3)}") }, listOf("id", "value", "deleted").associateWith { "${rnd.nextInt(3)}" })
        repeat(500) { val x = r(); val y = r(); val z = r(); val m = Merge.merge(Merge.merge(x, y), z); val n = Merge.merge(x, Merge.merge(z, y)); assertEquals(m.fields, n.fields); assertEquals(m.clocks, n.clocks); assertEquals(m.fields, Merge.merge(m, y).fields) }
    }

    @Test fun lesFotografiesNoSurten() { a.save(Expense("e", photo = "tiquet.jpg", totalCents = 0)); sync(a); assertTrue(remote.docs["expense:e"]!!.second.fields.keys.none { it in Types.localFields }) }

    @Test fun rellotgeNoRetrocedeix() { var t = 100L; val c = HybridClock("d") { t }; val x = c.next(); t = 50; val y = c.next(); assertTrue(y > x); c.observe(HybridClock.stamp(200, 4, "z")); assertTrue(c.next() > HybridClock.stamp(200, 4, "z")) }

    @Test fun copiaDeSeguretat() { // (27)
        a.save(manual(a.snapshot(), 1234, "cat_oci", "01/03/2026")); a.save(ShoppingItem("i", Seeds.ACTIVE_LIST, name = "Llet"))
        val text = Backup.create(a.entities(), "2.0", 9); val c = Backup.validate(text); assertIs<Backup.Check.Ok>(c); assertEquals(a.entities().sortedBy { it.id }, c.entities.sortedBy { it.id }); assertEquals(1, c.summary["expense"])
        assertIs<Backup.Check.Invalid>(Backup.validate("hola")); assertIs<Backup.Check.Invalid>(Backup.validate(text.replace("1234", "9999"))); assertIs<Backup.Check.Invalid>(Backup.validate(text.replace("\"version\":1", "\"version\":99")))
        assertEquals("", c.house); assertEquals("casaA", (Backup.validate(Backup.create(a.entities(), "2.1", 9, "casaA")) as Backup.Check.Ok).house)
        // Restaurar es comporta com una edició nova: es propaga a l'altre mòbil.
        val e = a.snapshot().expenses.single(); both(); a.save(ExpenseOps.delete(a.snapshot(), e)); both(); a.save(c.entities); both(); same(); assertEquals(1234, b.snapshot().entries.total())
    }

    @Test fun esquemaTolerantAVersionsFutures() { // (30), part de format
        val o = kotlinx.serialization.json.JsonObject(mapOf("id" to kotlinx.serialization.json.JsonPrimitive("x"), "campFutur" to kotlinx.serialization.json.JsonPrimitive(1))); assertEquals(Expense("x"), Types.byName("expense")!!.decode(o))
    }
}
