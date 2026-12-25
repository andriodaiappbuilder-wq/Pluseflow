package com.example.device

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Process
import android.provider.Settings
import com.example.data.AppLinkRule
import com.example.data.AppUsageEntry
import com.example.data.LiveUsageReport
import java.util.Calendar
import kotlin.math.roundToInt

object UsageStatsHelper {

    fun hasUsageAccess(context: Context): Boolean {
        return try {
            val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                appOps.unsafeCheckOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    context.packageName
                )
            } else {
                @Suppress("DEPRECATION")
                appOps.checkOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    context.packageName
                )
            }
            mode == AppOpsManager.MODE_ALLOWED
        } catch (_: Exception) {
            false
        }
    }

    fun openUsageAccessSettings(context: Context) {
        val intent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(intent)
        } catch (_: Exception) {
            val fallback = Intent(Settings.ACTION_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(fallback)
        }
    }

    fun readUsageReport(
        context: Context,
        connectedApps: List<AppLinkRule>,
        sessionStartMs: Long,
    ): LiveUsageReport {
        val hasPerm = hasUsageAccess(context)
        if (!hasPerm) {
            val sessionMins = ((System.currentTimeMillis() - sessionStartMs) / 60_000L).toInt().coerceAtLeast(1)
            return LiveUsageReport(
                hasUsagePermission = false,
                totalMinutesToday = sessionMins,
                topApps = listOf(AppUsageEntry(context.packageName, "PulseFlow", sessionMins)),
                summaryText = "PulseFlow session ${sessionMins}m (Grant Usage Access for other apps)",
            )
        }

        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            ?: return LiveUsageReport(true, 0, emptyList(), "No usage data available yet")

        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val now = System.currentTimeMillis()
        val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, cal.timeInMillis, now).orEmpty()
        val pm = context.packageManager
        val knownMap = connectedApps.associateBy { it.packageName }

        val aggregated = mutableMapOf<String, Long>()
        stats.forEach { stat ->
            val fg = stat.totalTimeInForeground
            if (fg > 30_000L && stat.packageName != "android" && stat.packageName != "com.android.systemui") {
                aggregated[stat.packageName] = (aggregated[stat.packageName] ?: 0L) + fg
            }
        }

        val entries = aggregated.entries
            .sortedByDescending { it.value }
            .take(8)
            .map { (pkg, ms) ->
                val label = knownMap[pkg]?.appName ?: try {
                    val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        pm.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0))
                    } else {
                        @Suppress("DEPRECATION")
                        pm.getApplicationInfo(pkg, 0)
                    }
                    pm.getApplicationLabel(info).toString()
                } catch (_: Exception) {
                    pkg.substringAfterLast('.').replaceFirstChar { it.uppercase() }
                }
                AppUsageEntry(pkg, label, (ms / 60_000.0).roundToInt().coerceAtLeast(1))
            }

        val totalMins = entries.sumOf { it.minutesToday }.coerceAtMost(1440)
        val summary = if (entries.isEmpty()) {
            "No notable foreground usage recorded today yet"
        } else {
            entries.take(4).joinToString(", ") { "${it.appName} ${it.minutesToday}m" }
        }
        return LiveUsageReport(
            hasUsagePermission = true,
            totalMinutesToday = totalMins,
            topApps = entries,
            summaryText = summary,
        )
    }

    fun isPackageInstalled(context: Context, packageName: String): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(packageName, 0)
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    fun openExternalApp(context: Context, packageName: String): Boolean {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(launchIntent)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun openSmsComposer(context: Context, draftMessage: String): Boolean {
        val intent = Intent(Intent.ACTION_SENDTO).apply {
            data = Uri.parse("smsto:")
            putExtra("sms_body", draftMessage)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun shareText(context: Context, text: String) {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        val chooser = Intent.createChooser(sendIntent, "Send via PulseFlow").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(chooser)
        } catch (_: Exception) {
        }
    }

    fun timeOfDayLabel(): String {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return when (hour) {
            in 5..11 -> "morning"
            in 12..16 -> "afternoon"
            in 17..21 -> "evening"
            else -> "late night"
        }
    }
}
