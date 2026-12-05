package dev.julia.topapps

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context

/** Tweak these to change how apps are ranked. */
object RankingConfig {
    /** score = foregroundMinutes * WEIGHT_MINUTES + launches * WEIGHT_LAUNCHES */
    const val WEIGHT_MINUTES = 1.0
    const val WEIGHT_LAUNCHES = 2.0

    /** An app only moves above its neighbour if its score exceeds theirs by this ratio plus the absolute margin. */
    const val MOVE_MARGIN_RATIO = 0.25
    const val MOVE_MARGIN_ABS = 3.0

    /** How many ranked (non-pinned) apps are kept around for the widget to pick from. */
    const val MAX_RANKED = 40

    /** Activity switches inside one app within this gap are not counted as a new launch. */
    const val RELAUNCH_GAP_MS = 3_000L
}

data class UsageScore(val pkg: String, val minutes: Double, val launches: Int, val lastUsed: Long) {
    val score: Double get() = minutes * RankingConfig.WEIGHT_MINUTES + launches * RankingConfig.WEIGHT_LAUNCHES
}

object UsageRanker {
    private class Acc {
        val active = HashSet<String>()
        var since = 0L
        var lastEnd = 0L
        var ms = 0L
        var launches = 0
        var lastUsed = 0L

        fun close(ts: Long) {
            if (active.isEmpty()) return
            ms += ts - since
            lastEnd = ts
            lastUsed = ts
            active.clear()
        }
    }

    /** Foreground time and launch count per package from the raw usage event stream. */
    fun collect(ctx: Context, days: Int): Map<String, UsageScore> {
        val usm = ctx.getSystemService(UsageStatsManager::class.java)
        val end = System.currentTimeMillis()
        val events = usm.queryEvents(end - days * 86_400_000L, end)
        val e = UsageEvents.Event()
        val accs = HashMap<String, Acc>()

        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            when (e.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> {
                    val a = accs.getOrPut(e.packageName) { Acc() }
                    if (a.active.isEmpty()) {
                        if (e.timeStamp - a.lastEnd > RankingConfig.RELAUNCH_GAP_MS) a.launches++
                        a.since = e.timeStamp
                    }
                    a.active.add(e.className.orEmpty())
                    a.lastUsed = e.timeStamp
                }
                UsageEvents.Event.ACTIVITY_PAUSED, UsageEvents.Event.ACTIVITY_STOPPED -> {
                    val a = accs[e.packageName] ?: continue
                    if (a.active.remove(e.className.orEmpty()) && a.active.isEmpty()) {
                        a.ms += e.timeStamp - a.since
                        a.lastEnd = e.timeStamp
                        a.lastUsed = e.timeStamp
                    }
                }
                // Anything that implies nothing is in the foreground any more.
                UsageEvents.Event.SCREEN_NON_INTERACTIVE, UsageEvents.Event.DEVICE_SHUTDOWN ->
                    accs.values.forEach { it.close(e.timeStamp) }
            }
        }
        accs.values.forEach { it.close(end) }

        return accs.mapValues { (pkg, a) -> UsageScore(pkg, a.ms / 60_000.0, a.launches, a.lastUsed) }
    }

    /**
     * Ranks [eligible] packages, but keeps the [previous] order unless an app beats its neighbour by a
     * meaningful margin, so icons don't jump around on every refresh.
     */
    fun rank(scores: Map<String, UsageScore>, eligible: Set<String>, previous: List<String>): List<String> {
        val fresh = scores.values
            .filter { it.pkg in eligible && it.score > 0 }
            .sortedWith(compareByDescending<UsageScore> { it.score }.thenByDescending { it.lastUsed })
        val byPkg = fresh.associateBy { it.pkg }

        val order = previous.filter { it in byPkg }.toMutableList()
        val known = order.toHashSet()
        fresh.forEach { if (known.add(it.pkg)) order.add(it.pkg) }

        fun beats(a: String, b: String): Boolean {
            val sa = byPkg.getValue(a).score
            val sb = byPkg.getValue(b).score
            return sa > sb * (1 + RankingConfig.MOVE_MARGIN_RATIO) + RankingConfig.MOVE_MARGIN_ABS
        }

        for (i in 1 until order.size) {
            var j = i
            while (j > 0 && beats(order[j], order[j - 1])) {
                val t = order[j]; order[j] = order[j - 1]; order[j - 1] = t
                j--
            }
        }
        return order.take(RankingConfig.MAX_RANKED)
    }
}
