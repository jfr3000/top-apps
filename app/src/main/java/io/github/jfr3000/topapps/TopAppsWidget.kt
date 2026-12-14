package io.github.jfr3000.topapps

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AColor
import android.graphics.Paint
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val MAX_CELLS = 30
private const val MAX_COLUMNS = 8
private const val EDGE_PAD_DP = 4
private const val LABEL_BLOCK_DP = 18
/** Minimum horizontal room around an icon; smaller means more columns fit in a narrow widget. */
private const val CELL_SIDE_PAD_DP = 16

private class Cell(val label: String, val icon: Bitmap, val intent: Intent)

private class WidgetData(
    val granted: Boolean,
    val showLabels: Boolean,
    val iconDp: Int,
    val cells: List<Cell>,
)

class TopAppsWidget : GlanceAppWidget() {
    // Exact: the grid is computed from the real widget size, so resizing changes the icon count.
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val data = withContext(Dispatchers.IO) { loadData(context) }
        provideContent { Content(data) }
    }

    private suspend fun loadData(ctx: Context): WidgetData {
        val repo = SettingsRepo(ctx)
        val settings = repo.current()
        val ranking = repo.currentRanking()
        val granted = UsageAccess.isGranted(ctx)
        val byPkg = AppCatalog.launchable(ctx).associateBy { it.packageName }
        val density = ctx.resources.displayMetrics.density
        val iconPx = (settings.iconSizeDp * density).roundToInt()
        val pm = ctx.packageManager
        val cells = ranking.display.mapNotNull { byPkg[it] }.take(MAX_CELLS).map {
            // Bitmaps are rendered at exactly the on-screen size to stay well under RemoteViews limits.
            Cell(it.label(pm), AppCatalog.icon(ctx, it, iconPx), it.launchIntent())
        }
        return WidgetData(granted, settings.showLabels, settings.iconSizeDp, cells)
    }
}

class TopAppsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = TopAppsWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        Scheduling.schedule(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        Scheduling.cancel(context)
    }
}

@Composable
private fun Content(data: WidgetData) {
    val ctx = LocalContext.current
    when {
        !data.granted -> Placeholder(
            ctx.getString(R.string.widget_grant_access),
            actionStartActivity(UsageAccess.settingsIntent(ctx)),
        )
        data.cells.isEmpty() -> Placeholder(
            ctx.getString(R.string.widget_no_data),
            actionStartActivity(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)),
        )
        else -> Grid(data)
    }
}

@Composable
private fun Placeholder(text: String, onClick: Action) {
    Box(GlanceModifier.fillMaxSize().padding(EDGE_PAD_DP.dp), contentAlignment = Alignment.Center) {
        Box(
            GlanceModifier
                .background(ColorProvider(Color(0x99000000)))
                .cornerRadius(16.dp)
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .clickable(onClick),
        ) {
            Text(
                text,
                style = TextStyle(
                    color = ColorProvider(Color.White),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                ),
            )
        }
    }
}

@Composable
private fun Grid(data: WidgetData) {
    val size = LocalSize.current
    val density = LocalContext.current.resources.displayMetrics.density

    val availW = size.width.value - 2 * EDGE_PAD_DP
    val availH = size.height.value - 2 * EDGE_PAD_DP
    val minCellW = data.iconDp + CELL_SIDE_PAD_DP
    val cols = (availW / minCellW).toInt().coerceIn(1, MAX_COLUMNS)
    val cellWDp = (availW / cols).toInt()
    val cellHDp = 4 + data.iconDp + (if (data.showLabels) LABEL_BLOCK_DP else 0) + 4
    val rows = (availH / cellHDp).toInt().coerceAtLeast(1)

    val shown = data.cells.take(cols * rows)
    Column(
        GlanceModifier.fillMaxSize().padding(EDGE_PAD_DP.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        shown.chunked(cols).forEach { rowCells ->
            Row {
                rowCells.forEach { cell ->
                    val bitmap = remember(cell, cellWDp, cellHDp, data.showLabels) {
                        renderCell(
                            cell.icon,
                            if (data.showLabels) cell.label else null,
                            (cellWDp * density).roundToInt(),
                            (cellHDp * density).roundToInt(),
                            density,
                        )
                    }
                    Image(
                        provider = ImageProvider(bitmap),
                        contentDescription = cell.label,
                        modifier = GlanceModifier
                            .size(cellWDp.dp, cellHDp.dp)
                            .clickable(actionStartActivity(cell.intent)),
                    )
                }
            }
        }
    }
}

/**
 * Glance's Text has no shadow, so icon and label are drawn into one bitmap: white text with a soft
 * drop shadow, like a regular launcher icon label.
 */
private fun renderCell(icon: Bitmap, label: String?, wPx: Int, hPx: Int, density: Float): Bitmap {
    val out = Bitmap.createBitmap(wPx, hPx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    val top = 4 * density
    canvas.drawBitmap(icon, (wPx - icon.width) / 2f, top, Paint(Paint.FILTER_BITMAP_FLAG))

    if (label != null) {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AColor.WHITE
            textSize = 11.5f * density
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
            textAlign = Paint.Align.CENTER
            setShadowLayer(2.5f * density, 0f, 1f * density, 0xB3000000.toInt())
        }
        val text = TextUtils.ellipsize(label, paint, wPx - 4 * density, TextUtils.TruncateAt.END)
        val baseline = top + icon.height + 4 * density + ceil(-paint.ascent())
        canvas.drawText(text, 0, text.length, wPx / 2f, baseline, paint)
    }
    return out
}
