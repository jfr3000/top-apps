package io.github.jfr3000.topapps

import android.text.format.DateUtils
import androidx.annotation.StringRes
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class PickerKind(@StringRes val title: Int) {
    Pinned(R.string.pinned_apps),
    Excluded(R.string.excluded_apps),
}

private class AppRow(val app: LaunchableApp, val label: String)

private val Stability.label: Int
    @StringRes get() = when (this) {
        Stability.LOW -> R.string.stability_low
        Stability.MEDIUM -> R.string.stability_medium
        Stability.HIGH -> R.string.stability_high
    }

@Composable
fun SettingsScreen(usageGranted: Boolean) {
    var picker by remember { mutableStateOf<PickerKind?>(null) }
    val ctx = LocalContext.current
    val repo = remember { SettingsRepo(ctx) }
    val scope = rememberCoroutineScope()
    val settings by repo.settings.collectAsState(initial = AppSettings())

    // Settings changes re-rank and redraw the widget immediately.
    fun change(block: (AppSettings) -> AppSettings) {
        scope.launch {
            repo.update(block)
            Refresher.refresh(ctx)
        }
    }

    val kind = picker
    if (kind != null) {
        BackHandler { picker = null }
        AppPicker(
            kind = kind,
            selected = if (kind == PickerKind.Pinned) settings.pinned else settings.excluded.toList(),
            onToggle = { pkg ->
                change { s ->
                    when (kind) {
                        PickerKind.Pinned ->
                            s.copy(pinned = if (pkg in s.pinned) s.pinned - pkg else s.pinned + pkg)
                        PickerKind.Excluded ->
                            s.copy(excluded = if (pkg in s.excluded) s.excluded - pkg else s.excluded + pkg)
                    }
                }
            },
            onClose = { picker = null },
        )
    } else {
        MainSettings(usageGranted, settings, repo, ::change, onOpenPicker = { picker = it })
    }
}

@Composable
private fun MainSettings(
    usageGranted: Boolean,
    settings: AppSettings,
    repo: SettingsRepo,
    change: ((AppSettings) -> AppSettings) -> Unit,
    onOpenPicker: (PickerKind) -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val ranking by repo.ranking.collectAsState(initial = RankingState())
    var refreshing by remember { mutableStateOf(false) }
    var iconSize by remember(settings.iconSizeDp) { mutableFloatStateOf(settings.iconSizeDp.toFloat()) }

    Scaffold { padding ->
        Column(
            Modifier
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium)

            Card(
                colors = CardDefaults.cardColors(
                    containerColor = if (usageGranted) MaterialTheme.colorScheme.secondaryContainer
                    else MaterialTheme.colorScheme.errorContainer,
                ),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(if (usageGranted) R.string.usage_access_granted else R.string.usage_access_missing),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    if (!usageGranted) {
                        Text(stringResource(R.string.usage_access_why))
                    }
                    Button(onClick = { ctx.startActivity(UsageAccess.settingsIntent(ctx)) }) {
                        Text(stringResource(if (usageGranted) R.string.usage_access_open else R.string.usage_access_grant))
                    }
                }
            }

            Section(stringResource(R.string.section_window)) {
                val options = listOf(1, 7, 14)
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    options.forEachIndexed { i, days ->
                        SegmentedButton(
                            selected = settings.windowDays == days,
                            onClick = { change { it.copy(windowDays = days) } },
                            shape = SegmentedButtonDefaults.itemShape(i, options.size),
                        ) { Text(pluralStringResource(R.plurals.window_days, days, days)) }
                    }
                }
                Text(stringResource(R.string.window_note), style = MaterialTheme.typography.bodySmall)
            }

            Section(stringResource(R.string.section_stability)) {
                val levels = Stability.entries
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    levels.forEachIndexed { i, level ->
                        SegmentedButton(
                            selected = settings.stability == level,
                            onClick = { change { it.copy(stability = level) } },
                            shape = SegmentedButtonDefaults.itemShape(i, levels.size),
                        ) { Text(stringResource(level.label)) }
                    }
                }
                Text(stringResource(R.string.stability_note), style = MaterialTheme.typography.bodySmall)
            }

            Section(stringResource(R.string.section_appearance)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(stringResource(R.string.show_labels))
                    Switch(settings.showLabels, { v -> change { it.copy(showLabels = v) } })
                }
                Text(stringResource(R.string.icon_size, iconSize.toInt()))
                Slider(
                    value = iconSize,
                    onValueChange = { iconSize = it },
                    onValueChangeFinished = { change { it.copy(iconSizeDp = iconSize.toInt()) } },
                    valueRange = 32f..64f,
                    steps = 7,
                )
            }

            Section(stringResource(R.string.section_apps)) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.pinned_apps)) },
                    supportingContent = {
                        Text(pluralStringResource(R.plurals.pinned_summary, settings.pinned.size, settings.pinned.size))
                    },
                    modifier = Modifier.clickable { onOpenPicker(PickerKind.Pinned) },
                )
                ListItem(
                    headlineContent = { Text(stringResource(R.string.excluded_apps)) },
                    supportingContent = {
                        Text(pluralStringResource(R.plurals.excluded_summary, settings.excluded.size, settings.excluded.size))
                    },
                    modifier = Modifier.clickable { onOpenPicker(PickerKind.Excluded) },
                )
            }

            Section(stringResource(R.string.section_widget)) {
                OutlinedButton(
                    enabled = !refreshing,
                    onClick = {
                        scope.launch {
                            refreshing = true
                            Refresher.refresh(ctx)
                            refreshing = false
                        }
                    },
                ) { Text(stringResource(if (refreshing) R.string.refreshing else R.string.refresh_now)) }
                Text(
                    if (ranking.refreshedAt == 0L) stringResource(R.string.not_refreshed)
                    else stringResource(R.string.last_refreshed, DateUtils.getRelativeTimeSpanString(ranking.refreshedAt)),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        content()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppPicker(
    kind: PickerKind,
    selected: List<String>,
    onToggle: (String) -> Unit,
    onClose: () -> Unit,
) {
    val ctx = LocalContext.current
    val apps by produceState(emptyList<AppRow>()) {
        value = withContext(Dispatchers.IO) {
            val pm = ctx.packageManager
            // Built-in excludes are always excluded, so listing them in the exclude picker would be misleading.
            val hidden = if (kind == PickerKind.Excluded) AppCatalog.defaultExcluded(ctx) else emptySet()
            AppCatalog.launchable(ctx)
                .filter { it.packageName !in hidden }
                .map { AppRow(it, it.label(pm)) }
                .sortedBy { it.label.lowercase() }
        }
    }
    var query by remember { mutableStateOf("") }
    val filtered = remember(apps, query) {
        apps.filter { it.label.contains(query, true) || it.app.packageName.contains(query, true) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(kind.title)) },
                navigationIcon = { TextButton(onClick = onClose) { Text(stringResource(R.string.done)) } },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding)) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text(stringResource(R.string.search)) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )
            LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                items(filtered, key = { it.app.packageName }) { row ->
                    val pkg = row.app.packageName
                    val order = selected.indexOf(pkg)
                    ListItem(
                        headlineContent = { Text(row.label) },
                        supportingContent = {
                            Text(
                                if (kind == PickerKind.Pinned && order >= 0) stringResource(R.string.pinned_position, order + 1, pkg)
                                else pkg,
                            )
                        },
                        leadingContent = { AppIcon(row.app) },
                        trailingContent = { Checkbox(checked = pkg in selected, onCheckedChange = null) },
                        modifier = Modifier.clickable { onToggle(pkg) },
                    )
                    HorizontalDivider()
                }
            }
        }
    }
}

@Composable
private fun AppIcon(app: LaunchableApp) {
    val ctx = LocalContext.current
    val bitmap by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, app.packageName) {
        value = withContext(Dispatchers.IO) { AppCatalog.icon(ctx, app, 96).asImageBitmap() }
    }
    bitmap?.let { Image(it, contentDescription = null, modifier = Modifier.size(40.dp)) }
        ?: androidx.compose.foundation.layout.Spacer(Modifier.size(40.dp))
}
