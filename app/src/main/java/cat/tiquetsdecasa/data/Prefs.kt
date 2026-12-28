package cat.tiquetsdecasa.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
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
) { val firebaseReady get() = fbProject.isNotBlank() && fbApp.isNotBlank() && fbKey.isNotBlank() }

class Prefs(private val ctx: Context) {
    private object K {
        val device = stringPreferencesKey("device"); val me = stringPreferencesKey("me"); val theme = stringPreferencesKey("theme"); val notif = booleanPreferencesKey("notif"); val photos = booleanPreferencesKey("photos"); val demo = booleanPreferencesKey("demo")
        val house = stringPreferencesKey("house"); val houseName = stringPreferencesKey("houseName"); val sync = booleanPreferencesKey("sync"); val cursor = stringPreferencesKey("cursor"); val last = longPreferencesKey("lastSync"); val err = stringPreferencesKey("syncError")
        val pending = stringPreferencesKey("pendingHouse"); val fp = stringPreferencesKey("fbProject"); val fa = stringPreferencesKey("fbApp"); val fk = stringPreferencesKey("fbKey"); val cv = intPreferencesKey("cursorVersion"); val notified = stringPreferencesKey("notified")
    }
    val flow: Flow<LocalPrefs> = ctx.store.data.map { read(it) }
    suspend fun now() = flow.first()

    private fun read(p: Preferences): LocalPrefs {
        val d = LocalPrefs()
        return LocalPrefs(p[K.device] ?: "", p[K.me] ?: d.me, p[K.theme]?.let { n -> ThemeMode.entries.firstOrNull { it.name == n } } ?: d.theme, p[K.notif] ?: false, p[K.photos] ?: true, p[K.demo] ?: false, p[K.house] ?: "", p[K.houseName] ?: "",
            p[K.sync] ?: false, p[K.cursor] ?: "", p[K.last] ?: 0, p[K.err] ?: "", p[K.pending] ?: "", p[K.fp] ?: "", p[K.fa] ?: "", p[K.fk] ?: "", p[K.cv] ?: 0, p[K.notified] ?: "")
    }

    suspend fun update(f: (LocalPrefs) -> LocalPrefs) {
        ctx.store.edit { p ->
            val n = f(read(p))
            p[K.device] = n.deviceId; p[K.me] = n.me; p[K.theme] = n.theme.name; p[K.notif] = n.notifications; p[K.photos] = n.keepPhotos; p[K.demo] = n.demo; p[K.house] = n.houseId; p[K.houseName] = n.houseName; p[K.sync] = n.syncOn
            p[K.cursor] = n.syncCursor; p[K.last] = n.lastSync; p[K.err] = n.syncError; p[K.pending] = n.pendingHouse; p[K.fp] = n.fbProject; p[K.fa] = n.fbApp; p[K.fk] = n.fbKey; p[K.cv] = n.cursorVersion; p[K.notified] = n.notified
        }
    }
}
