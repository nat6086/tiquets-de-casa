package cat.tiquetsdecasa

import android.content.Context
import android.os.ParcelFileDescriptor
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cat.tiquetsdecasa.core.*
import cat.tiquetsdecasa.data.*
import cat.tiquetsdecasa.sync.FirebaseSync
import cat.tiquetsdecasa.sync.Invite
import cat.tiquetsdecasa.ui.qrBitmap
import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID
import kotlin.test.*

/**
 * Dos "mòbils" complets (Room, preferències, sessió i client de Firebase propis) contra l'emulador oficial de Firebase amb les regles reals.
 * S'executa a GitHub Actions dins d'un emulador d'Android; "sense connexió" és el mode avió de debò.
 */
@RunWith(AndroidJUnit4::class)
class SyncDeviceTest {
    private val ctx: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private inner class Phone(name: String) {
        val id = name + UUID.randomUUID().toString().take(6)
        val dir = File(ctx.cacheDir, id).apply { mkdirs() }
        val prefs = Prefs(ctx, PreferenceDataStoreFactory.create(scope = scope) { File(dir, "p.preferences_pb") })
        val db = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java).build()
        val clock = HybridClock(id); val repo = Repo(db, clock, scope); val files = Files(ctx, prefs, dir)
        val sync = FirebaseSync(ctx, prefs, repo, files, clock, id, "10.0.2.2")
        suspend fun start(): Phone { prefs.update { it.copy(deviceId = id, fbProject = "demo-tdc", fbApp = "1:1234567890:android:abcdef", fbKey = "clau-de-prova") }; repo.seed(); sync.signIn("$id@example.com", "secret-de-prova", true); return this }
        suspend fun expenses() = repo.everything().filterIsInstance<Expense>().filter { !it.deleted }
        suspend fun item(i: String) = repo.everything().filterIsInstance<ShoppingItem>().single { it.id == i }
        suspend fun spend(cents: Long, note: String) = repo.save(ExpenseOps.save(Seeds.snapshot(), ExpenseOps.Manual(cents, "cat_oci", name = note, date = 20000)))
        suspend fun ok() { sync.syncNow().getOrThrow() }
    }

    private fun shell(c: String) = ParcelFileDescriptor.AutoCloseInputStream(InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(c)).use { it.readBytes() }
    private suspend fun airplane(on: Boolean) { shell("cmd connectivity airplane-mode " + if (on) "enable" else "disable"); delay(if (on) 3000 else 1000) }
    /** Espera que la xarxa torni de debò després del mode avió. */
    private suspend fun eventually(what: String, f: suspend () -> Boolean) { repeat(30) { if (runCatching { f() }.getOrDefault(false)) return; delay(2000) }; fail("No s'ha complert: $what") }
    @After fun back() = runBlocking { airplane(false) }

    private suspend fun link(a: Phone, b: Phone, share: Boolean = true): Invite {
        val i = a.sync.createInvite(); val text = i.encode()
        // El QR es genera i es llegeix de debò.
        val bmp = qrBitmap(text); val px = IntArray(bmp.width * bmp.height).also { bmp.getPixels(it, 0, bmp.width, 0, 0, bmp.width, bmp.height) }
        val read = Invite.parse(QRCodeReader().decode(BinaryBitmap(HybridBinarizer(RGBLuminanceSource(bmp.width, bmp.height, px)))).text)!!; assertEquals(i, read)
        b.sync.prepare(read); b.sync.join(read, "Home", share)
        assertFalse(b.sync.checkJoined(), "sense confirmació no hi entra")
        a.sync.approve(a.sync.requests().single()); assertTrue(b.sync.checkJoined())
        return i
    }

    @Test fun dosMobilsInvitacioPermisosIDuplicats() = runBlocking {
        val a = Phone("a").start(); val b = Phone("b").start(); a.spend(1000, "Cinema"); b.spend(500, "Teatre")
        a.sync.createHouse("Casa", "Dona", true); a.ok(); val used = link(a, b); b.ok(); a.ok()
        assertEquals(1500, a.expenses().sumOf { it.totalCents }); assertEquals(1500, b.expenses().sumOf { it.totalCents })
        assertEquals(a.repo.everything().sortedBy { it.id }, b.repo.everything().sortedBy { it.id }, "els dos mòbils queden iguals")
        // Edicions simultànies del mateix producte: es conserven totes dues.
        a.repo.save(ShoppingItem("i", Seeds.ACTIVE_LIST, name = "Llet")); a.ok(); b.ok(); a.repo.save(a.item("i").copy(qty = 4.0)); b.repo.save(b.item("i").copy(bought = true)); a.ok(); b.ok(); a.ok()
        for (p in listOf(a, b)) p.item("i").let { assertEquals(4.0, it.qty); assertTrue(it.bought) }
        // Plantilles importades: arriben a l'altre mòbil, s'hi editen, s'hi dupliquen i s'hi eliminen.
        suspend fun Phone.tpl() = repo.everything().filter { !it.deleted }.let { l -> Snapshot(templates = l.filterIsInstance<Template>(), templateItems = l.filterIsInstance<TemplateItem>(), lists = l.filterIsInstance<ShoppingList>()) }
        a.repo.save(TemplateImport.toEntities(a.tpl(), TemplateImport.parseText("Dilluns\nPit de pollastre 600 g\nDimarts\nPit de pollastre 0,5 kg").groups)); a.ok(); b.ok()
        val t = b.tpl(); val ids = t.templates.filter { it.name in setOf("Dilluns", "Dimarts") }.sortedBy { it.sort }.map { it.id }; assertEquals(2, ids.size); Shopping.combineTemplates(t, ids).single().item.let { assertEquals(1.1, it.qty); assertEquals(MeasureUnit.KG, it.unit) }
        b.repo.save(t.templateItems.first { it.templateId == ids[0] }.copy(qty = 650.0)); b.repo.save(Shopping.duplicate(t, t.templates.first { it.id == ids[0] })); b.repo.save(t.templates.first { it.id == ids[1] }.copy(deleted = true)); b.ok(); a.ok()
        a.tpl().let { x -> assertEquals(650.0, x.templateItems.first { it.templateId == ids[0] }.qty); assertTrue(x.templates.any { it.name == "Dilluns (còpia)" }); assertTrue(x.templates.none { it.name == "Dimarts" }) }
        // El mateix tiquet escanejat dues vegades.
        for (p in listOf(a, b)) { val e = Expense(p.id, ExpenseKind.RECEIPT, "store_lidl", 20001, 600, 300); p.repo.save(e, ExpenseLine(p.id + "l", e.id, cents = 300)) }; a.ok(); b.ok(); a.ok()
        val s = Snapshot(expenses = a.expenses()); assertEquals(1, Ledger.pendingDuplicates(s).size)
        // La invitació és d'un sol ús i una revocada no serveix.
        val c = Phone("c").start(); assertFails { c.sync.join(used, "Altre", false) }; val r = a.sync.createInvite(); a.sync.revokeInvite(r.code); assertFails { c.sync.join(r, "Altre", false) }
        // Un membre no pot expulsar la creadora; ella sí que el pot revocar i ell conserva les seves dades.
        val owner = a.sync.members().single { it.owner }; assertTrue(b.sync.revoke(owner)); assertEquals(2, a.sync.members().size)
        assertTrue(a.sync.revoke(a.sync.members().single { !it.owner })); val n = b.expenses().size; b.spend(1, "Després"); assertTrue(b.sync.syncNow().isFailure)
        assertFalse(b.prefs.now().syncOn); assertTrue("Ja no teniu accés" in b.prefs.now().syncError); assertEquals(n + 1, b.expenses().size); a.ok(); assertEquals(n, a.expenses().size)
    }

    @Test fun senseConnexio() = runBlocking {
        val a = Phone("a").start(); val b = Phone("b").start(); a.sync.createHouse("Casa", "Dona", true); a.ok(); link(a, b); b.ok()
        airplane(true)
        b.spend(700, "Fora de línia"); assertTrue(b.sync.syncNow().isFailure); assertTrue(b.prefs.now().syncOn, "estar sense connexió no desvincula"); assertTrue("Sense connexió" in b.prefs.now().syncError, b.prefs.now().syncError); assertEquals(1, b.expenses().size)
        airplane(false); eventually("la cua s'envia en tornar la xarxa") { b.sync.syncNow().isSuccess }; a.ok(); assertEquals(700, a.expenses().sumOf { it.totalCents }); assertEquals("", b.prefs.now().syncError)
        // Desvincular-se en mode avió: immediat al mòbil i pendent al servidor.
        airplane(true); assertFalse(b.sync.disconnect()); b.prefs.now().let { assertEquals("", it.houseId); assertFalse(it.syncOn); assertTrue(it.pendingRemovals.isNotBlank()) }; assertEquals(1, b.expenses().size); assertFails { b.sync.signOut() }
        airplane(false); eventually("la baixa arriba al servidor") { b.sync.flushRemovals() }; assertEquals(1, a.sync.members().size); assertEquals("", b.prefs.now().pendingRemovals)
        // Revocar un membre en mode avió: queda en cua i s'aplica en tornar.
        link(a, b); b.ok(); delay(20_000); b.ok() // cap intent antic no l'expulsa després d'haver tornat a entrar
        val m = a.sync.members().single { !it.owner }
        airplane(true); assertFalse(a.sync.revoke(m)); airplane(false); eventually("la revocació arriba al servidor") { a.sync.flushRemovals() }; assertEquals(1, a.sync.members().size); assertTrue(b.sync.syncNow().isFailure); assertFalse(b.prefs.now().syncOn)
    }

    @Test fun lesDadesDUnaCasaNoPassenAUnaAltra() = runBlocking {
        val a = Phone("a").start(); val b = Phone("b").start(); val c = Phone("c").start(); a.spend(1111, "Secret casa A"); a.sync.createHouse("A", "Dona", true); a.ok(); link(a, b); b.ok(); assertEquals(1, b.expenses().size)
        assertTrue(b.sync.disconnect()); assertEquals(1, b.expenses().size, "desvincular-se conserva les dades")
        c.spend(2222, "Casa C"); c.sync.createHouse("C", "Altra", true); c.ok(); link(c, b, share = false); b.ok(); c.ok()
        assertEquals(listOf(2222L), c.expenses().map { it.totalCents }); assertEquals(listOf(2222L), b.expenses().map { it.totalCents }); assertTrue(c.repo.everything().none { it is ExpenseLine && "Secret" in it.name })
        // Les dades antigues són a la còpia, i no es poden restaurar dins de la casa nova.
        val old = b.files.autoBackups().map { b.files.readBackup(it.inputStream()) }.first { l -> (l.check as Backup.Check.Ok).entities.any { it is Expense && it.totalCents == 1111L } }
        assertFails { b.files.restore(b.repo, old) }; b.ok(); c.ok(); assertEquals(1, c.expenses().size)
        // Tampoc no hi té accés directe a la casa anterior.
        assertTrue(b.sync.disconnect()); b.files.restore(b.repo, old); assertEquals(1111, b.expenses().single().totalCents); assertFalse(b.sync.reconnect(), "ja no és membre d'A")
    }

    @Test fun laCreadoraPotTornar() = runBlocking {
        val a = Phone("a").start(); a.spend(100, "x"); a.sync.createHouse("A", "Dona", true); a.ok(); assertTrue(a.sync.disconnect()); assertEquals("", a.prefs.now().houseId)
        a.spend(200, "y"); assertTrue(a.sync.reconnect()); assertTrue(a.prefs.now().owner); a.ok(); assertEquals(1, a.sync.members().size); assertEquals(300, a.expenses().sumOf { it.totalCents })
    }
}
