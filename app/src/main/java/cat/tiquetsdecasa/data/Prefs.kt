package cat.tiquetsdecasa.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import cat.tiquetsdecasa.BuildConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.store by preferencesDataStore("preferencies")

enum class ThemeMode(val label: String) { SYSTEM("Com el dispositiu"), LIGHT("Clar"), DARK("Fosc") }

/** Preferències només d'aquest mòbil; la configuració compartida és a la taula "setting". */
data class LocalPrefs(
    val deviceId: String = "", /** Persona que fa servir aquest mòbil. */ val me: String = "per_dona", val theme: ThemeMode = ThemeMode.SYSTEM, val notifications: Boolean = false, val keepPhotos: Boolean = true, val demo: Boolean = false,
    val houseId: String = "", val houseName: String = "", val syncOn: Boolean = false, val syncCursor: String = "", val lastSync: Long = 0, val syncError: String = "", val pendingHouse: String = "",
    val fbProject: String = "", val fbApp: String = "", val fbKey: String = "", val cursorVersion: Int = 0, val notified: String = "",
    /** Casa a la qual pertanyen les dades d'aquest mòbil, encara que ja no hi estigui vinculat. Buit = només d'aquest mòbil. */
    val dataHouse: String = "",
    /** Mentre s'espera confirmació: si l'usuari ha acceptat aportar les dades actuals a la casa nova. */
    val pendingShare: Boolean = false, val owner: Boolean = false,
    /** Baixes que el servidor encara no ha confirmat, una per línia: "casa|membre|qui la fa". */
    val pendingRemovals: String = "",
) { val firebaseReady get() = fbProject.isNotBlank() && fbApp.isNotBlank() && fbKey.isNotBlank() }

class Prefs(private val ctx: Context, private val store: DataStore<Preferences> = ctx.store) {
    private object K {
        val device = stringPreferencesKey("device"); val me = stringPreferencesKey("me"); val theme = stringPreferencesKey("theme"); val notif = booleanPreferencesKey("notif"); val photos = booleanPreferencesKey("photos"); val demo = booleanPreferencesKey("demo")
        val house = stringPreferencesKey("house"); val houseName = stringPreferencesKey("houseName"); val sync = booleanPreferencesKey("sync"); val cursor = stringPreferencesKey("cursor"); val last = longPreferencesKey("lastSync"); val err = stringPreferencesKey("syncError")
        val pending = stringPreferencesKey("pendingHouse"); val fp = stringPreferencesKey("fbProject"); val fa = stringPreferencesKey("fbApp"); val fk = stringPreferencesKey("fbKey"); val cv = intPreferencesKey("cursorVersion"); val notified = stringPreferencesKey("notified")
        val dataHouse = stringPreferencesKey("dataHouse"); val pshare = booleanPreferencesKey("pendingShare"); val owner = booleanPreferencesKey("owner"); val removals = stringPreferencesKey("pendingRemovals")
    }
    val flow: Flow<LocalPrefs> = store.data.map { read(it) }
    suspend fun now() = flow.first()

    private fun read(p: Preferences): LocalPrefs {
        val d = LocalPrefs()
        // Sense configuració importada, es fa servir la que porta l'APK (pot ser buida).
        val fb = listOf(p[K.fp] ?: "", p[K.fa] ?: "", p[K.fk] ?: "").let { l -> if (l.all { it.isNotBlank() }) l else listOf(BuildConfig.FB_PROJECT, BuildConfig.FB_APP, BuildConfig.FB_KEY) }
        return LocalPrefs(p[K.device] ?: "", p[K.me] ?: d.me, p[K.theme]?.let { n -> ThemeMode.entries.firstOrNull { it.name == n } } ?: d.theme, p[K.notif] ?: false, p[K.photos] ?: true, p[K.demo] ?: false, p[K.house] ?: "", p[K.houseName] ?: "",
            p[K.sync] ?: false, p[K.cursor] ?: "", p[K.last] ?: 0, p[K.err] ?: "", p[K.pending] ?: "", fb[0], fb[1], fb[2], p[K.cv] ?: 0, p[K.notified] ?: "",
            // Qui ja estava vinculat amb una versió anterior: les dades són de la casa actual.
            p[K.dataHouse] ?: p[K.house] ?: "", p[K.pshare] ?: false, p[K.owner] ?: false, p[K.removals] ?: "")
    }

    suspend fun update(f: (LocalPrefs) -> LocalPrefs) {
        store.edit { p ->
            val n = f(read(p))
            p[K.device] = n.deviceId; p[K.me] = n.me; p[K.theme] = n.theme.name; p[K.notif] = n.notifications; p[K.photos] = n.keepPhotos; p[K.demo] = n.demo; p[K.house] = n.houseId; p[K.houseName] = n.houseName; p[K.sync] = n.syncOn
            p[K.cursor] = n.syncCursor; p[K.last] = n.lastSync; p[K.err] = n.syncError; p[K.pending] = n.pendingHouse; if (n.fbProject != BuildConfig.FB_PROJECT || n.fbApp != BuildConfig.FB_APP || n.fbKey != BuildConfig.FB_KEY) { p[K.fp] = n.fbProject; p[K.fa] = n.fbApp; p[K.fk] = n.fbKey } else { p.remove(K.fp); p.remove(K.fa); p.remove(K.fk) }; p[K.cv] = n.cursorVersion; p[K.notified] = n.notified
            p[K.dataHouse] = n.dataHouse; p[K.pshare] = n.pendingShare; p[K.owner] = n.owner; p[K.removals] = n.pendingRemovals
        }
    }
}
