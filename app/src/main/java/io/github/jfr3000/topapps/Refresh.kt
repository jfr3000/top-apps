package io.github.jfr3000.topapps

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.updateAll
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

object Refresher {
    private val lock = Mutex()

    /** Recomputes the ranking (if usage access is granted) and redraws all widgets. */
    suspend fun refresh(context: Context) = lock.withLock {
        val ctx = context.applicationContext
        val repo = SettingsRepo(ctx)
        if (UsageAccess.isGranted(ctx)) {
            val settings = repo.current()
            val previous = repo.currentRanking().ranked
            val state = withContext(Dispatchers.Default) {
                val scores = UsageRanker.collect(ctx, settings.windowDays)
                val launchable = AppCatalog.launchable(ctx).map { it.packageName }.toSet()
                val pinned = settings.pinned.filter { it in launchable }
                val eligible = launchable - AppCatalog.defaultExcluded(ctx) - settings.excluded - pinned.toSet()
                val ranked = UsageRanker.rank(scores, eligible, previous, settings.stability)
                RankingState(ranked, pinned + ranked, System.currentTimeMillis())
            }
            repo.saveRanking(state)
        }
        TopAppsWidget().updateAll(ctx)
    }

    /** Used for cheap triggers (screen unlock): skip if there's no widget or we refreshed recently. */
    suspend fun refreshIfStale(context: Context, minAgeMs: Long) {
        val ctx = context.applicationContext
        if (GlanceAppWidgetManager(ctx).getGlanceIds(TopAppsWidget::class.java).isEmpty()) return
        val age = System.currentTimeMillis() - SettingsRepo(ctx).currentRanking().refreshedAt
        if (age >= minAgeMs) refresh(ctx)
    }
}

class RefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        Refresher.refresh(applicationContext)
        return Result.success()
    }
}

object Scheduling {
    /** Periodic refresh interval (WorkManager's minimum is 15 min). */
    const val REFRESH_INTERVAL_MIN = 30L
    private const val WORK_NAME = "top_apps_refresh"

    fun schedule(ctx: Context) {
        val request = PeriodicWorkRequestBuilder<RefreshWorker>(REFRESH_INTERVAL_MIN, TimeUnit.MINUTES).build()
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    fun cancel(ctx: Context) {
        WorkManager.getInstance(ctx).cancelUniqueWork(WORK_NAME)
    }
}

class TopAppsApp : Application() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        // ACTION_USER_PRESENT can't be declared in the manifest, so this is best-effort: it fires whenever
        // the process is alive at unlock time. The periodic WorkManager job covers the rest.
        registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val pending = goAsync()
                scope.launch {
                    try {
                        Refresher.refreshIfStale(context, MIN_UNLOCK_REFRESH_AGE_MS)
                    } finally {
                        pending.finish()
                    }
                }
            }
        }, IntentFilter(Intent.ACTION_USER_PRESENT), Context.RECEIVER_EXPORTED)
    }

    private companion object {
        const val MIN_UNLOCK_REFRESH_AGE_MS = 10 * 60_000L
    }
}
