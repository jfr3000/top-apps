package io.github.jfr3000.topapps

import android.app.AppOpsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.os.Process
import android.provider.Settings

data class LaunchableApp(val packageName: String, val component: ComponentName) {
    fun label(pm: PackageManager): String =
        runCatching { pm.getActivityInfo(component, 0).loadLabel(pm).toString() }.getOrDefault(packageName)

    /** Explicit-component launcher intent; this is what the widget's PendingIntent fires. */
    fun launchIntent(): Intent = Intent(Intent.ACTION_MAIN)
        .addCategory(Intent.CATEGORY_LAUNCHER)
        .setComponent(component)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
}

object AppCatalog {
    private val alwaysExcluded = setOf(
        "com.android.settings",
        "com.android.systemui",
        "com.google.android.settings.intelligence",
    )

    /** One entry per package that has a launcher activity. */
    fun launchable(ctx: Context): List<LaunchableApp> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return ctx.packageManager
            .queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
            .map { LaunchableApp(it.activityInfo.packageName, ComponentName(it.activityInfo.packageName, it.activityInfo.name)) }
            .distinctBy { it.packageName }
    }

    /** Built-in excludes: this app, Settings, System UI and every installed launcher (Nova, Pixel Launcher, ...). */
    fun defaultExcluded(ctx: Context): Set<String> {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val launchers = ctx.packageManager
            .queryIntentActivities(home, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_ALL.toLong()))
            .map { it.activityInfo.packageName }
        return alwaysExcluded + launchers + ctx.packageName
    }

    /** Renders the launcher icon (adaptive icons get the system mask) to a square bitmap of [px]. */
    fun icon(ctx: Context, app: LaunchableApp, px: Int): Bitmap {
        val pm = ctx.packageManager
        val drawable = runCatching { pm.getActivityInfo(app.component, 0).loadIcon(pm) }
            .getOrElse { pm.defaultActivityIcon }
        val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        drawable.setBounds(0, 0, px, px)
        drawable.draw(Canvas(bmp))
        return bmp
    }
}

object UsageAccess {
    fun isGranted(ctx: Context): Boolean {
        val ops = ctx.getSystemService(AppOpsManager::class.java)
        val mode = ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun settingsIntent(ctx: Context): Intent =
        Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:${ctx.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}
