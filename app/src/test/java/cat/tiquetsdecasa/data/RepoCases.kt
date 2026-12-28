package cat.tiquetsdecasa.data

import cat.tiquetsdecasa.core.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import org.junit.After
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Comportament del repositori. S'executa amb Room real ([RepoRoomTest]) i també es pot executar amb un DAO en memòria. */
abstract class RepoCases {
    abstract fun open(name: String): AppDatabase
    abstract fun close(db: AppDatabase)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val opened = mutableListOf<AppDatabase>()
    private fun db(n: String) = open(n).also { opened += it }
    private fun repo(d: AppDatabase, device: String = "a") = Repo(d, HybridClock(device), scope)
    private suspend fun Repo.snap() = snapshotOf(everything())
    @After fun tearDown() { scope.cancel(); opened.forEach { runCatching { close(it) } } }

    @Test fun primeraInstallacio() = blocking { // Categories i plantilles, cap despesa
        val r = repo(db("a")); r.seed(); val s = r.snap(); assertEquals(18, s.mainCategories.size); assertEquals(2, s.templates.size); assertTrue(s.expenses.isEmpty())
    }

    @Test fun reobrirConservaLesDades() = blocking { // (23) i (30): les dades inicials no sobreescriuen canvis en actualitzar
        val d = db("persist"); val r = repo(d); r.seed()
        val t = r.snap().templateItems.first(); r.save(t.copy(qty = 77.0)); val gone = r.snap().templates.first { it.id == Seeds.HOUSE }; r.save(gone.copy(deleted = true)); r.save(manual(r.snap(), 1234, "cat_oci", "01/03/2026"))
        close(d); val r2 = repo(db("persist")); r2.seed(); val s = r2.snap()
        assertEquals(1234, s.entries.total()); assertEquals(77.0, s.templateItems.first { it.id == t.id }.qty); assertEquals(1, s.templates.size, "una plantilla eliminada no torna a aparèixer")
    }

    @Test fun desarIDesfer() = blocking {
        val r = repo(db("undo")); r.seed(); val u = r.save(manual(r.snap(), 500, "cat_oci", "01/03/2026")); assertEquals(500, r.snap().entries.total()); r.undo(u); assertEquals(0, r.snap().entries.size)
        r.undo(r.save(manual(r.snap(), 900, "cat_oci", "01/03/2026")).let { r.save(ExpenseOps.delete(r.snap(), r.snap().expenses.single())) }); assertEquals(900, r.snap().entries.total())
    }

    @Test fun fotografiaLocal() = blocking {
        val r = repo(db("photo")); r.save(Expense("e", photo = "a.jpg", totalCents = 0)); assertEquals("a.jpg", r.snap().expenses.single().photo); assertTrue("photo" !in r.get("expense:e")!!.fields)
        r.apply(listOf(r.get("expense:e")!!.let { it.copy(fields = it.fields + ("notes" to kotlinx.serialization.json.JsonPrimitive("x")), clocks = it.clocks + ("notes" to "9999999999999-00000-b")) }))
        assertEquals("a.jpg", r.snap().expenses.single().photo, "rebre canvis no esborra la foto"); assertEquals("x", r.snap().expenses.single().notes)
    }

    @Test fun sincronitzaDosRepositoris() = blocking { // (22) (24) (25) amb el repositori de debò
        val a = repo(db("s1"), "a"); val b = repo(db("s2"), "b"); a.seed(); b.seed(); val srv = MemRemote(); var ca: String? = null; var cb: String? = null
        suspend fun sync() { ca = SyncEngine(a, srv, HybridClock("a")).sync(ca).cursor; cb = SyncEngine(b, srv, HybridClock("b")).sync(cb).cursor; ca = SyncEngine(a, srv, HybridClock("a")).sync(ca).cursor }
        a.save(ShoppingItem("i", Seeds.ACTIVE_LIST, name = "Llet")); assertTrue(a.pendingCount.first() > 0); sync(); assertEquals(0, a.pendingCount.first())
        val i = b.snap().items.single(); a.save(i.copy(qty = 4.0)); b.save(i.copy(bought = true)); sync()
        assertEquals(a.everything().sortedBy { it.id }, b.everything().sortedBy { it.id }); b.snap().items.single().let { assertEquals(4.0, it.qty); assertTrue(it.bought) }; assertEquals(2, b.snap().templates.size)
        a.save(b.snap().items.single().copy(deleted = true)); sync(); assertTrue(b.snap().items.isEmpty())
    }

    @Test fun restaurarCopia() = blocking { // (27)
        val r = repo(db("bk")); r.seed(); r.save(manual(r.snap(), 1000, "cat_oci", "01/03/2026")); val txt = Backup.create(r.everything(), "2.0", 1)
        r.save(ExpenseOps.delete(r.snap(), r.snap().expenses.single())); r.save(manual(r.snap(), 7, "cat_llar", "02/03/2026"))
        val c = Backup.validate(txt); assertIs<Backup.Check.Ok>(c); r.restore(c.entities); assertEquals(listOf(1000L), r.snap().expenses.map { it.totalCents })
    }
}
