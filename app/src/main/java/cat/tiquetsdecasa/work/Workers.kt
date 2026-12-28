package cat.tiquetsdecasa.work

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import cat.tiquetsdecasa.MainActivity
import cat.tiquetsdecasa.R
import cat.tiquetsdecasa.TiquetsApp
import cat.tiquetsdecasa.core.Stats
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.util.concurrent.TimeUnit

/** Envia la cua quan hi ha connexió; WorkManager el reprèn encara que es reiniciï el mòbil. */
class SyncWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result {
        val app = applicationContext as TiquetsApp
        // Primer les baixes pendents: s'han d'enviar encara que aquest mòbil ja no estigui vinculat.
        val removed = app.sync.flushRemovals()
        if (!app.prefs.now().syncOn) return if (removed) Result.success() else Result.retry()
        return if (app.sync.syncNow().isSuccess && removed) Result.success() else if (runAttemptCount < 8) Result.retry() else Result.failure()
    }
    companion object {
        private val net = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        fun soon(ctx: Context) = WorkManager.getInstance(ctx).enqueueUniqueWork("sync", ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<SyncWorker>().setConstraints(net).setInitialDelay(3, TimeUnit.SECONDS).setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS).build())
        fun periodic(ctx: Context) = WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("sync-periodic", ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<SyncWorker>(6, TimeUnit.HOURS).setConstraints(net).build())
    }
}

/** Avís diari de pressupostos. Només si l'usuari l'ha activat, i una sola vegada per llindar i període. */
class BudgetWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result {
        val app = applicationContext as TiquetsApp
        val prefs = app.prefs.now()
        if (!prefs.notifications || !allowed(app)) return Result.success()
        val s = app.repo.snapshot.filterNotNull().first()
        val done = prefs.notified.split('\n').filter { it.isNotBlank() }.toMutableList()
        s.budgets.map { Stats.budgetState(s, it, LocalDate.now()) }.forEach { b ->
            val w = b.warning ?: return@forEach
            val key = "${b.budget.id}|${b.period.start}|$w"
            if (key !in done) { notify(app, b.budget.id.hashCode(), b.budget.name, "Heu consumit el ${b.percent}% del pressupost."); done += key }
        }
        app.prefs.update { it.copy(notified = done.takeLast(60).joinToString("\n")) }
        return Result.success()
    }
    private fun notify(ctx: Context, id: Int, title: String, text: String) {
        val m = ctx.getSystemService(NotificationManager::class.java)
        m.createNotificationChannel(NotificationChannel(CHANNEL, "Avisos de pressupost", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        m.notify(id, NotificationCompat.Builder(ctx, CHANNEL).setSmallIcon(R.drawable.ic_notification).setContentTitle(title).setContentText(text).setContentIntent(open).setAutoCancel(true).build())
    }
    companion object {
        private const val CHANNEL = "budget"
        fun allowed(ctx: Context) = Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        fun schedule(ctx: Context, on: Boolean) = WorkManager.getInstance(ctx).run { if (on) enqueueUniquePeriodicWork("budget", ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<BudgetWorker>(12, TimeUnit.HOURS).build()) else cancelUniqueWork("budget") }
    }
}
