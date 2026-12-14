package io.github.jfr3000.topapps

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.settingsStore by preferencesDataStore(name = "settings")

data class AppSettings(
    val windowDays: Int = 7,
    val showLabels: Boolean = true,
    val iconSizeDp: Int = 48,
    val stability: Stability = Stability.DEFAULT,
    /** Package names, in the order they appear in the widget. */
    val pinned: List<String> = emptyList(),
    /** User-managed excludes, on top of the built-in ones (see [AppCatalog.defaultExcluded]). */
    val excluded: Set<String> = emptySet(),
)

/** Result of the last ranking run. [ranked] feeds the stability logic, [display] is what the widget shows. */
data class RankingState(
    val ranked: List<String> = emptyList(),
    val display: List<String> = emptyList(),
    val refreshedAt: Long = 0L,
)

class SettingsRepo(context: Context) {
    private val store = context.applicationContext.settingsStore

    val settings: Flow<AppSettings> = store.data.map { it.toSettings() }.distinctUntilChanged()
    val ranking: Flow<RankingState> = store.data.map {
        RankingState(it[RANKED].names(), it[DISPLAY].names(), it[REFRESHED] ?: 0L)
    }.distinctUntilChanged()

    suspend fun current(): AppSettings = settings.first()
    suspend fun currentRanking(): RankingState = ranking.first()

    suspend fun update(block: (AppSettings) -> AppSettings) {
        store.edit { p ->
            val n = block(p.toSettings())
            p[WINDOW] = n.windowDays
            p[LABELS] = n.showLabels
            p[ICON] = n.iconSizeDp
            p[STABILITY] = n.stability.name
            p[PINNED] = n.pinned.joinToString("\n")
            p[EXCLUDED] = n.excluded
        }
    }

    suspend fun saveRanking(state: RankingState) {
        store.edit {
            it[RANKED] = state.ranked.joinToString("\n")
            it[DISPLAY] = state.display.joinToString("\n")
            it[REFRESHED] = state.refreshedAt
        }
    }

    private fun Preferences.toSettings() = AppSettings(
        windowDays = this[WINDOW] ?: 7,
        showLabels = this[LABELS] ?: true,
        iconSizeDp = this[ICON] ?: 48,
        stability = Stability.parse(this[STABILITY]),
        pinned = this[PINNED].names(),
        excluded = this[EXCLUDED] ?: emptySet(),
    )

    private fun String?.names() = this?.split('\n')?.filter { it.isNotEmpty() } ?: emptyList()

    private companion object {
        val WINDOW = intPreferencesKey("window_days")
        val LABELS = booleanPreferencesKey("show_labels")
        val ICON = intPreferencesKey("icon_size_dp")
        val STABILITY = stringPreferencesKey("stability")
        val PINNED = stringPreferencesKey("pinned")
        val EXCLUDED = stringSetPreferencesKey("excluded")
        val RANKED = stringPreferencesKey("ranked")
        val DISPLAY = stringPreferencesKey("display")
        val REFRESHED = longPreferencesKey("refreshed_at")
    }
}
