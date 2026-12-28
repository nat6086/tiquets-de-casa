package cat.tiquetsdecasa.sync

import android.content.Context
import cat.tiquetsdecasa.core.*
import cat.tiquetsdecasa.data.Files
import cat.tiquetsdecasa.data.LocalPrefs
import cat.tiquetsdecasa.data.Prefs
import cat.tiquetsdecasa.data.Repo
import cat.tiquetsdecasa.scan.await
import com.google.android.gms.tasks.Task
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseOptions
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.MemoryCacheSettings
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.Transaction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.IOException
import java.security.SecureRandom
import java.util.Date
import java.util.concurrent.atomic.AtomicBoolean

class OfflineException : IOException("Sense connexió")

/** Cap crida a la xarxa pot quedar-se esperant per sempre: sense connexió, Firestore no acaba mai algunes tasques. */
private suspend fun <T> Task<T>.net(ms: Long = 25_000): T = try { withTimeout(ms) { await() } } catch (e: TimeoutCancellationException) { throw OfflineException() }

/** Invitació: el QR inclou la configuració pública de Firebase perquè el segon mòbil no l'hagi d'importar. */
data class Invite(val code: String, val project: String = "", val app: String = "", val key: String = "") {
    fun encode(): String = buildJsonObject { put("tdc", JsonPrimitive(1)); put("c", JsonPrimitive(code)); put("p", JsonPrimitive(project)); put("a", JsonPrimitive(app)); put("k", JsonPrimitive(key)) }.toString()
    companion object {
        fun parse(t: String): Invite? {
            val s = t.trim()
            if (s.startsWith("{")) {
                val o = runCatching { Types.json.parseToJsonElement(s).jsonObject }.getOrNull() ?: return null
                fun g(k: String) = runCatching { o[k]?.jsonPrimitive?.contentOrNull }.getOrNull().orEmpty()
                return Invite(g("c"), g("p"), g("a"), g("k")).takeIf { it.code.length == CODE && o["tdc"] != null }
            }
            return s.uppercase().filter { it.isLetterOrDigit() }.takeIf { it.length == CODE }?.let { Invite(it) }
        }
        const val CODE = 12
    }
}

data class Member(val uid: String, val name: String, val owner: Boolean)
data class JoinRequest(val uid: String, val name: String, val invite: String)

/**
 * Sincronització opcional. Si no hi ha configuració, aquesta classe no arriba a inicialitzar Firebase.
 * Cada registre és un document i cada camp porta el seu rellotge: vegeu [Merge].
 */
class FirebaseSync(private val ctx: Context, private val prefs: Prefs, private val repo: Repo, private val files: Files, private val clock: HybridClock,
    /** Nom de la instància i emulador: només els canvien les proves. */ private val appName: String = "tiquets", private val emulatorHost: String? = null) {
    private val lock = Mutex()
    private val removalLock = Mutex()
    private var signature = ""

    @Synchronized private fun app(p: LocalPrefs): FirebaseApp {
        check(!p.demo) { "La demostració no se sincronitza" }
        check(p.firebaseReady) { "Encara no s'ha configurat Firebase" }
        val sig = p.fbProject + p.fbApp + p.fbKey
        val existing = FirebaseApp.getApps(ctx).firstOrNull { it.name == appName }
        if (existing != null && signature == sig) return existing
        existing?.delete()
        val a = FirebaseApp.initializeApp(ctx, FirebaseOptions.Builder().setProjectId(p.fbProject).setApplicationId(p.fbApp).setApiKey(p.fbKey).build(), appName)
        // Room ja és la base de dades local: Firestore només guarda memòria cau en RAM.
        emulatorHost?.let { FirebaseFirestore.getInstance(a).useEmulator(it, 8080); FirebaseAuth.getInstance(a).useEmulator(it, 9099) }
        FirebaseFirestore.getInstance(a).firestoreSettings = FirebaseFirestoreSettings.Builder(FirebaseFirestore.getInstance(a).firestoreSettings).setLocalCacheSettings(MemoryCacheSettings.newBuilder().build()).build()
        signature = sig
        return a
    }
    private suspend fun db() = FirebaseFirestore.getInstance(app(prefs.now()))
    private suspend fun auth() = FirebaseAuth.getInstance(app(prefs.now()))
    suspend fun uid(): String? = if (prefs.now().firebaseReady) auth().currentUser?.uid else null
    suspend fun email(): String? = if (prefs.now().firebaseReady) auth().currentUser?.email else null

    /** Accepta el contingut de google-services.json. Aquests valors identifiquen el projecte; no són credencials secretes. */
    suspend fun configure(json: String) {
        val o = runCatching { Types.json.parseToJsonElement(json).jsonObject }.getOrElse { error("El fitxer no és un google-services.json vàlid") }
        fun JsonElement?.text() = this?.jsonPrimitive?.contentOrNull ?: error("Falten dades al google-services.json")
        val client = o["client"]?.jsonArray?.firstOrNull()?.jsonObject ?: error("Falten dades al google-services.json")
        setConfig(o["project_info"]?.jsonObject?.get("project_id").text(), client["client_info"]?.jsonObject?.get("mobilesdk_app_id").text(), client["api_key"]?.jsonArray?.firstOrNull()?.jsonObject?.get("current_key").text())
    }
    private suspend fun setConfig(p: String, a: String, k: String) {
        check(prefs.now().houseId.isBlank()) { "Desvinculeu la casa abans de canviar la configuració" }
        check(prefs.now().pendingRemovals.isBlank() || flushRemovals()) { "Encara hi ha una baixa pendent d'enviar. Torneu-ho a provar amb connexió." }
        prefs.update { it.copy(fbProject = p, fbApp = a, fbKey = k) }
    }

    suspend fun signIn(email: String, password: String, create: Boolean) {
        val a = auth()
        if (create) a.createUserWithEmailAndPassword(email.trim(), password).net() else a.signInWithEmailAndPassword(email.trim(), password).net()
    }
    suspend fun resetPassword(email: String) { auth().sendPasswordResetEmail(email.trim()).net() }
    suspend fun signOut() {
        check(flushRemovals()) { "Encara hi ha una baixa pendent d'enviar. Tanqueu la sessió quan hi hagi connexió." }
        auth().signOut()
    }

    // ----- Casa i invitacions -----
    private fun house(d: FirebaseFirestore, id: String) = d.collection("houses").document(id)
    private suspend fun account() = auth().currentUser?.uid ?: error("Cal iniciar la sessió")

    /**
     * Totes les escriptures de gestió són transaccions que comencen llegint [probe] al servidor. Si s'esgota el temps, la biblioteca pot
     * continuar l'intent quan torni la xarxa; com que llavors ja està abandonat, s'atura abans d'escriure. A més, l'escriptura només val
     * si el document llegit no ha canviat: una baixa antiga no pot expulsar algú que ja ha tornat a entrar.
     */
    private suspend fun commit(d: FirebaseFirestore, probe: DocumentReference, ms: Long = 25_000, f: (Transaction, DocumentSnapshot) -> Unit) {
        val abandoned = AtomicBoolean(false)
        try { d.runTransaction { t -> val s = t.get(probe); if (abandoned.get()) throw OfflineException(); f(t, s); null }.net(ms) } catch (e: Exception) { abandoned.set(true); throw e }
    }

    /** [share]: aportar a la casa les dades que ja hi ha al mòbil. Si és false, es comença de zero (amb còpia prèvia). */
    suspend fun createHouse(name: String, myName: String, share: Boolean) {
        flushRemovals()
        val d = db(); val uid = account(); val ref = d.collection("houses").document()
        commit(d, ref.collection("members").document(uid)) { b, _ ->
            b.set(ref, mapOf("name" to name, "owner" to uid, "createdAt" to FieldValue.serverTimestamp()))
            b.set(ref.collection("members").document(uid), mapOf("name" to myName, "role" to "owner", "joinedAt" to FieldValue.serverTimestamp()))
        }
        activate(ref.id, name, share, true)
    }

    /**
     * Vincula les dades locals a una casa. Les dades d'una casa anterior no passen mai a una altra sense [share] explícit:
     * abans es fa una còpia i es buida el mòbil. Té el mateix pany que la sincronització perquè no se solapin.
     */
    private suspend fun activate(id: String, name: String, share: Boolean, owner: Boolean) = lock.withLock {
        files.autoBackup(repo)
        val same = prefs.now().dataHouse == id
        if (!share && !same) files.wipe(repo)
        repo.resendAll()
        prefs.update { it.copy(houseId = id, houseName = name, dataHouse = id, syncOn = true, syncCursor = "", pendingHouse = "", pendingShare = false, owner = owner, syncError = "") }
    }

    /** Torna a la casa d'aquestes dades si el servidor encara ens hi té com a membre (p. ex. la creadora). */
    suspend fun reconnect(): Boolean {
        flushRemovals()
        val p = prefs.now(); val uid = account(); if (p.dataHouse.isBlank() || p.houseId.isNotBlank()) return false
        val h = house(db(), p.dataHouse); val m = h.collection("members").document(uid).get(Source.SERVER).net()
        if (!m.exists()) return false
        activate(p.dataHouse, h.get(Source.SERVER).net().getString("name") ?: "Casa", true, m.getString("role") == "owner")
        return true
    }

    suspend fun createInvite(hours: Long = 24): Invite {
        val p = prefs.now(); val rnd = SecureRandom(); val uid = account(); val d = db()
        val code = (1..Invite.CODE).map { ALPHABET[rnd.nextInt(ALPHABET.length)] }.joinToString("")
        commit(d, d.collection("invites").document(code)) { t, _ -> t.set(d.collection("invites").document(code), mapOf("house" to p.houseId, "houseName" to p.houseName, "createdBy" to uid, "createdAt" to FieldValue.serverTimestamp(),
            "expiresAt" to Timestamp(Date(System.currentTimeMillis() + hours * 3_600_000)), "status" to "active", "claimedBy" to null)) }
        return Invite(code, p.fbProject, p.fbApp, p.fbKey)
    }
    suspend fun revokeInvite(code: String) { val d = db(); val i = d.collection("invites").document(code); commit(d, i) { t, _ -> t.update(i, "status", "revoked") } }

    /** Prepara la configuració si la porta el QR. */
    suspend fun prepare(i: Invite) { if (i.project.isNotBlank() && prefs.now().fbProject != i.project) setConfig(i.project, i.app, i.key) }

    /** Reclama la invitació (d'un sol ús) i demana entrar. La persona creadora ho ha de confirmar. */
    suspend fun join(i: Invite, myName: String, share: Boolean) {
        check(flushRemovals()) { "Encara hi ha una baixa pendent d'enviar. Torneu-ho a provar amb connexió." }
        val d = db(); val uid = account(); val inv = d.collection("invites").document(i.code)
        var name = "" to ""
        commit(d, inv) { t, s ->
            check(s.exists()) { "La invitació no existeix" }
            check(s.getString("status") == "active" || (s.getString("status") == "claimed" && s.getString("claimedBy") == uid)) { "La invitació ja s'ha fet servir o s'ha revocat" }
            check((s.getTimestamp("expiresAt")?.toDate()?.time ?: 0) > System.currentTimeMillis()) { "La invitació ha caducat" }
            val h = s.getString("house")!!
            if (s.getString("status") == "active") {
                t.update(inv, mapOf("status" to "claimed", "claimedBy" to uid))
                t.set(house(d, h).collection("requests").document(uid), mapOf("name" to myName, "invite" to i.code, "createdAt" to FieldValue.serverTimestamp()))
            }
            name = h to (s.getString("houseName") ?: "Casa")
        }
        prefs.update { it.copy(pendingHouse = name.first, houseName = name.second, pendingShare = share) }
    }

    /** true quan la persona creadora ja ha confirmat la incorporació. */
    suspend fun checkJoined(): Boolean {
        val p = prefs.now(); if (p.pendingHouse.isBlank()) return false
        val m = house(db(), p.pendingHouse).collection("members").document(account()).get(Source.SERVER).net()
        if (m.exists()) activate(p.pendingHouse, p.houseName, p.pendingShare, false)
        return m.exists()
    }
    suspend fun cancelJoin() { prefs.update { it.copy(pendingHouse = "", houseName = "", pendingShare = false) } }

    suspend fun members(): List<Member> = house(db(), prefs.now().houseId).collection("members").get(Source.SERVER).net().documents.map { Member(it.id, it.getString("name") ?: "?", it.getString("role") == "owner") }
    suspend fun requests(): List<JoinRequest> = house(db(), prefs.now().houseId).collection("requests").get(Source.SERVER).net().documents.map { JoinRequest(it.id, it.getString("name") ?: "?", it.getString("invite") ?: "") }
    suspend fun approve(r: JoinRequest) {
        val d = db(); val h = house(d, prefs.now().houseId)
        commit(d, h.collection("requests").document(r.uid)) { b, q ->
            check(q.exists()) { "La petició ja no existeix" }
            b.set(h.collection("members").document(r.uid), mapOf("name" to r.name, "role" to "member", "joinedAt" to FieldValue.serverTimestamp(), "invite" to r.invite))
            b.update(d.collection("invites").document(r.invite), "status", "used")
            b.delete(h.collection("requests").document(r.uid))
        }
    }
    suspend fun reject(r: JoinRequest) { val d = db(); val h = house(d, prefs.now().houseId); commit(d, h.collection("requests").document(r.uid)) { b, _ -> b.delete(h.collection("requests").document(r.uid)); b.update(d.collection("invites").document(r.invite), "status", "revoked") } }

    // ----- Baixes, també sense connexió -----
    /** Revoca un membre. Retorna false si no hi ha connexió: queda en cua i fins llavors encara hi té accés. */
    suspend fun revoke(m: Member): Boolean { val p = prefs.now(); queueRemoval(p.houseId, m.uid, account()); return flushRemovals(8_000) }

    /**
     * Desvincula aquest mòbil a l'instant, amb connexió o sense. Les dades locals es conserven.
     * Un membre també es dona de baixa al servidor; si ara no pot ser, la baixa queda en una cua que sobreviu als reinicis.
     * La creadora només desvincula el mòbil: continua sent membre i pot tornar amb [reconnect].
     * Retorna false si la baixa ha quedat pendent.
     */
    suspend fun disconnect(): Boolean {
        val uid = runCatching { uid() }.getOrNull()
        lock.withLock {
            val p = prefs.now()
            if (p.houseId.isNotBlank() && !p.owner && uid != null) queueRemoval(p.houseId, uid, uid)
            prefs.update { it.copy(houseId = "", houseName = "", syncOn = false, syncCursor = "", syncError = "", owner = false) }
        }
        return flushRemovals(8_000)
    }

    private suspend fun queueRemoval(house: String, member: String, actor: String) = prefs.update { p -> p.copy(pendingRemovals = (p.pendingRemovals.lines().filter { it.isNotBlank() } + "$house|$member|$actor").distinct().joinToString("\n")) }

    /** Envia les baixes pendents. true si no en queda cap. */
    suspend fun flushRemovals(ms: Long = 25_000): Boolean = removalLock.withLock {
        val p = prefs.now(); val all = p.pendingRemovals.lines().filter { it.isNotBlank() }
        if (all.isEmpty()) return true
        if (p.demo || !p.firebaseReady) return false
        val uid = runCatching { uid() }.getOrNull()
        for (r in all) {
            val (h, member, actor) = r.split('|')
            // Només ho pot fer el compte que ho va demanar.
            if (actor != uid) continue
            val done = runCatching { val d = db(); val ref = house(d, h).collection("members").document(member); commit(d, ref, ms) { t, m -> if (m.exists()) t.delete(ref) } }.fold({ true }) { e ->
                if (e is CancellationException) throw e
                // Denegat vol dir que ja no hi érem (o ens havien revocat): no hi ha res més a fer.
                e is FirebaseFirestoreException && e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED
            }
            if (done) prefs.update { x -> x.copy(pendingRemovals = x.pendingRemovals.lines().filter { it != r }.joinToString("\n")) }
        }
        prefs.now().pendingRemovals.isBlank()
    }

    // ----- Sincronització -----
    private inner class Remote(private val d: FirebaseFirestore, private val house: String, private val uid: String) : RemoteStore {
        private val col = house(d, house).collection("records")
        override suspend fun push(records: List<SyncRecord>) {
            // Lots petits: una transacció llegeix, fusiona camp per camp i escriu. Repetir-la no canvia el resultat.
            records.chunked(40).forEach { part ->
                d.runTransaction { t ->
                    val now = part.map { it to t.get(col.document(it.key)) }
                    now.forEach { (r, s) ->
                        val m = Merge.merge(if (s.exists()) decode(s) else null, r)
                        t.set(col.document(r.key), mapOf("type" to m.type, "id" to m.id, "fields" to m.fields.mapValues { it.value.toString() }, "clocks" to m.clocks, "by" to uid, "at" to FieldValue.serverTimestamp()))
                    }
                }.net()
            }
        }
        override suspend fun pull(cursor: String?): Pair<List<SyncRecord>, String?> {
            var from = parseCursor(cursor); val all = mutableListOf<SyncRecord>(); var next = cursor
            while (true) {
                // ">=": torna a llegir els que comparteixen instant amb el cursor; la fusió és idempotent.
                var q: Query = col.orderBy("at")
                from?.let { q = q.whereGreaterThanOrEqualTo("at", it) }
                val docs = q.limit(PAGE).get(Source.SERVER).net().documents
                all += docs.mapNotNull { decode(it) }
                val last = docs.lastOrNull()?.getTimestamp("at") ?: break
                next = "${last.seconds}:${last.nanoseconds}"
                if (docs.size < PAGE || last == from) break
                from = last
            }
            return all to next
        }
    }
    private fun parseCursor(c: String?) = c?.split(':')?.takeIf { it.size == 2 }?.let { Timestamp(it[0].toLong(), it[1].toInt()) }

    @Suppress("UNCHECKED_CAST")
    private fun decode(s: DocumentSnapshot): SyncRecord? = runCatching {
        val f = s.get("fields") as Map<String, String>; val c = s.get("clocks") as Map<String, String>
        SyncRecord(s.getString("type")!!, s.getString("id")!!, f.mapValues { Types.json.parseToJsonElement(it.value) }, c)
    }.getOrNull()

    /** Envia la cua i descarrega els canvis. Desa el motiu si falla; mai no toca les dades locals en cas d'error. */
    suspend fun syncNow(): Result<Unit> = lock.withLock {
        val p = prefs.now()
        if (!p.syncOn || p.houseId.isBlank() || p.demo) return Result.success(Unit)
        runCatching {
            val r = SyncEngine(repo, Remote(db(), p.houseId, account()), clock).sync(p.syncCursor.ifBlank { null }.takeIf { p.cursorVersion == cat.tiquetsdecasa.BuildConfig.VERSION_CODE })
            prefs.update { it.copy(syncCursor = r.cursor.orEmpty(), lastSync = System.currentTimeMillis(), syncError = "", cursorVersion = cat.tiquetsdecasa.BuildConfig.VERSION_CODE) }
        }.onFailure { e ->
            if (e is CancellationException) throw e
            // "Denegat" també passa si les regles no estan publicades: només és una revocació si el servidor diu que ja no hi som.
            val revoked = e is FirebaseFirestoreException && e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED &&
                runCatching { !house(db(), p.houseId).collection("members").document(account()).get(Source.SERVER).net().exists() }.getOrDefault(false)
            prefs.update { it.copy(syncError = if (revoked) "Ja no teniu accés a aquesta casa. Les dades d'aquest mòbil es conserven." else explain(e), syncOn = it.syncOn && !revoked) }
        }
    }

    /** Avisa quan un altre membre canvia alguna cosa, mentre l'aplicació és oberta. */
    fun remoteChanges(house: String, cursor: String): Flow<Unit> = callbackFlow {
        var reg: ListenerRegistration? = null
        runCatching {
            val since = parseCursor(cursor) ?: Timestamp.now(); val uid = account()
            reg = house(db(), house).collection("records").whereGreaterThan("at", since).orderBy("at", Query.Direction.DESCENDING).limit(1).addSnapshotListener { s, e ->
                if (e == null && s != null && !s.metadata.hasPendingWrites() && s.documents.any { it.getString("by") != uid }) trySend(Unit)
            }
        }
        awaitClose { reg?.remove() }
    }

    companion object {
        private const val PAGE = 300L
        private const val ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        fun isOffline(e: Throwable) = e is OfflineException || e is FirebaseNetworkException || (e is FirebaseFirestoreException && e.code in setOf(FirebaseFirestoreException.Code.UNAVAILABLE, FirebaseFirestoreException.Code.DEADLINE_EXCEEDED))
        fun explain(e: Throwable): String = when {
            e is IllegalStateException && e.message != null -> e.message!!
            isOffline(e) -> "Sense connexió. Les vostres dades estan desades en aquest mòbil; torneu-ho a provar quan en tingueu."
            e is FirebaseFirestoreException && e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED -> "Firebase ha denegat l'accés. Comproveu que heu publicat les regles (docs/FIREBASE.md) o que la invitació és vigent."
            else -> e.localizedMessage ?: "Error desconegut"
        }
    }
}
