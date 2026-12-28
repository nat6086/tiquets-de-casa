package cat.tiquetsdecasa

import android.app.Application
import android.content.Intent
import cat.tiquetsdecasa.core.Demo
import cat.tiquetsdecasa.core.Expense
import cat.tiquetsdecasa.core.HybridClock
import cat.tiquetsdecasa.core.Ids
import cat.tiquetsdecasa.data.AppDatabase
import cat.tiquetsdecasa.data.Files
import cat.tiquetsdecasa.data.Prefs
import cat.tiquetsdecasa.data.Repo
import cat.tiquetsdecasa.sync.FirebaseSync
import cat.tiquetsdecasa.work.BudgetWorker
import cat.tiquetsdecasa.work.SyncWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.time.LocalDate

/** Contenidor de dependències manual: poques peces i cap biblioteca d'injecció. */
class TiquetsApp : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    lateinit var prefs: Prefs private set
    lateinit var files: Files private set
    lateinit var repo: Repo private set
    lateinit var sync: FirebaseSync private set

    /** Canvia entre dades reals i demostració. Cada mode té la seva base de dades i cal reiniciar el procés. */
    suspend fun setDemo(on: Boolean) {
        prefs.update { it.copy(demo = on) }
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        Runtime.getRuntime().exit(0)
    }

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        files = Files(this, prefs)
        // Lectura única i curta: el rellotge de sincronització necessita l'identificador del dispositiu abans de desar res.
        val (device, demo) = runBlocking(Dispatchers.IO) {
            val p = prefs.now()
            p.deviceId.ifBlank { Ids.new().take(8).also { id -> prefs.update { it.copy(deviceId = id) } } } to p.demo
        }
        val clock = HybridClock(device)
        repo = Repo(AppDatabase.open(this, demo), clock, scope)
        sync = FirebaseSync(this, prefs, repo, files, clock)
        repo.onLocalChange = { scope.launch { if (prefs.now().run { syncOn && !demo }) SyncWorker.soon(this@TiquetsApp) } }
        scope.launch {
            repo.seed()
            if (demo && repo.everything().none { it is Expense }) repo.save(Demo.entities(LocalDate.now()))
            val p = prefs.now()
            if (p.pendingRemovals.isNotBlank()) SyncWorker.soon(this@TiquetsApp)
            if (p.syncOn && !p.demo) SyncWorker.periodic(this@TiquetsApp)
            BudgetWorker.schedule(this@TiquetsApp, p.notifications)
        }
    }
}
