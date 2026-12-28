package com.phonecare.utility

import android.app.AppOpsManager
import android.app.usage.StorageStatsManager
import android.app.usage.UsageStatsManager
import android.app.usage.UsageEvents
import android.content.Context
import android.content.Intent
import android.os.Process
import android.os.storage.StorageManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date
import java.util.Locale

private data class AnalyzedApp(
    val label: String,
    val packageName: String,
    val storageBytes: Long?,
    val lastUsed: Long
)

private fun hasUsageAccess(context: Context): Boolean {
    val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
    return appOps.checkOpNoThrow(
        AppOpsManager.OPSTR_GET_USAGE_STATS,
        Process.myUid(),
        context.packageName
    ) == AppOpsManager.MODE_ALLOWED
}

private fun formatAppBytes(bytes: Long): String {
    val gb = bytes / (1024.0 * 1024.0 * 1024.0)
    val mb = bytes / (1024.0 * 1024.0)
    return if (gb >= 1.0) {
        String.format(Locale.getDefault(), "%.2f GB", gb)
    } else {
        String.format(Locale.getDefault(), "%.1f MB", mb)
    }
}

@Composable
fun AppAnalyzerSection() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var apps by remember { mutableStateOf<List<AnalyzedApp>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var scanned by remember { mutableStateOf(false) }
    var usageAccess by remember { mutableStateOf(hasUsageAccess(context)) }
    var days by remember { mutableStateOf(30) }
    var message by remember {
        mutableStateOf("Scan to view installed apps and their storage use.")
    }

    fun scanApps() {
        scope.launch {
            loading = true
            message = "Checking installed apps..."

            try {
                val result = withContext(Dispatchers.IO) {
                    val pm = context.packageManager
                    val intent = Intent(Intent.ACTION_MAIN)
                        .addCategory(Intent.CATEGORY_LAUNCHER)
                    val launchables = pm.queryIntentActivities(intent, 0)
                    val now = System.currentTimeMillis()

                    val usageManager =
                        context.getSystemService(Context.USAGE_STATS_SERVICE)
                            as UsageStatsManager

                    val usageByPackage: Map<String, Long> =
                        if (hasUsageAccess(context)) {
                            val usageEvents = usageManager.queryEvents(
                                now - 365L * 24L * 60L * 60L * 1000L,
                                now
                            )

                            val event = UsageEvents.Event()
                            val latestUsage = mutableMapOf<String, Long>()

                            while (usageEvents.hasNextEvent()) {
                                usageEvents.getNextEvent(event)

                                if (
                                    event.eventType ==
                                    UsageEvents.Event.MOVE_TO_FOREGROUND
                                ) {
                                    val packageName = event.packageName

                                    if (!packageName.isNullOrBlank()) {
                                        latestUsage[packageName] = event.timeStamp
                                    }
                                }
                            }

                            latestUsage
                        } else {
                            emptyMap()
                        }
                    val storageManager =
                        context.getSystemService(Context.STORAGE_STATS_SERVICE)
                            as StorageStatsManager

                    launchables.mapNotNull { info ->
                        val packageName = info.activityInfo?.packageName
                            ?: return@mapNotNull null
                        val label = info.loadLabel(pm)?.toString() ?: packageName

                        val size = try {
                            val stats = storageManager.queryStatsForPackage(
                                StorageManager.UUID_DEFAULT,
                                packageName,
                                Process.myUserHandle()
                            )
                            stats.appBytes + stats.dataBytes + stats.cacheBytes
                        } catch (_: Exception) {
                            null
                        }

                        AnalyzedApp(
                            label = label,
                            packageName = packageName,
                            storageBytes = size,
                            lastUsed = usageByPackage[packageName] ?: 0L
                        )
                    }.distinctBy { it.packageName }
                        .sortedByDescending { it.storageBytes ?: -1L }
                }

                apps = result
                usageAccess = hasUsageAccess(context)
                scanned = true
                message = "Found ${result.size} launchable apps."
            } catch (e: Exception) {
                message = "App scan failed: ${e.localizedMessage ?: "Access unavailable."}"
            } finally {
                loading = false
            }
        }
    }

    val usageSettingsLauncher =
        rememberLauncherForActivityResult(
            ActivityResultContracts.StartActivityForResult()
        ) {
            usageAccess = hasUsageAccess(context)
        }

    val currentTime = System.currentTimeMillis()
    val oldestValidUsage = currentTime - 365L * 24L * 60L * 60L * 1000L
    val cutoff = currentTime - days.toLong() * 24L * 60L * 60L * 1000L

    val appsWithUsageRecord = apps.count {
        it.lastUsed >= oldestValidUsage
    }

    val appsWithoutUsageRecord = apps.size - appsWithUsageRecord

    val unusedApps = apps.filter {
        it.lastUsed >= oldestValidUsage && it.lastUsed < cutoff
    }.sortedBy { it.lastUsed }

    fun openAppInfo(packageName: String) {
        val detailsIntent =
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = android.net.Uri.parse("package:$packageName")
            }
        context.startActivity(detailsIntent)
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            "App Storage & Unused Apps",
            style = MaterialTheme.typography.titleLarge
        )
        Text(message, style = MaterialTheme.typography.bodyMedium)

        Button(
            onClick = { scanApps() },
            enabled = !loading,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (loading) "Scanning apps..." else "Scan Installed Apps")
        }

        if (!usageAccess) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        "Usage Access needed",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        "Allow PhoneCare in Android Settings to identify apps " +
                            "that have not been used recently."
                    )
                    OutlinedButton(
                        onClick = {
                            usageSettingsLauncher.launch(
                                Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Open Usage Access Settings")
                    }
                    TextButton(
                        onClick = {
                            usageAccess = hasUsageAccess(context)
                        }
                    ) {
                        Text("Recheck Usage Access")
                    }
                }
            }
        } else {
            Text(
                "Unused app candidates",
                style = MaterialTheme.typography.titleMedium
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(30, 60, 90).forEach { option ->
                    FilterChip(
                        selected = days == option,
                        onClick = { days = option },
                        label = { Text("$option days") }
                    )
                }
            }

            Text(
                "${if (scanned) unusedApps.size else 0} candidate apps"
            )

            if (scanned && usageAccess) {
                Text("Apps with usage records (365 days): $appsWithUsageRecord")
                Text("Apps without a recent recorded timestamp: $appsWithoutUsageRecord")
            }

            if (scanned && unusedApps.isEmpty()) {
                Text(
                    "No apps with recorded usage older than $days days were found.",
                    style = MaterialTheme.typography.bodySmall
                )
            }

            unusedApps.forEach { app ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            app.label,
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            "Last used: ${
                                DateFormat.getDateInstance()
                                    .format(Date(app.lastUsed))
                            }"
                        )
                        OutlinedButton(
                            onClick = { openAppInfo(app.packageName) }
                        ) {
                            Text("Open App Info")
                        }
                    }
                }
            }
        }

        if (scanned) {
            Text(
                "Installed Apps — largest first",
                style = MaterialTheme.typography.titleMedium
            )

            apps.forEach { app ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            app.label,
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            app.storageBytes?.let {
                                "App storage: ${formatAppBytes(it)}"
                            } ?: "App storage: unavailable"
                        )

                        if (usageAccess) {
                            Text(
                                if (app.lastUsed < oldestValidUsage) {
                                    "Usage: no record available"
                                } else {
                                    "Last used: ${
                                        DateFormat.getDateInstance()
                                            .format(Date(app.lastUsed))
                                    }"
                                }
                            )
                        }

                        OutlinedButton(
                            onClick = { openAppInfo(app.packageName) }
                        ) {
                            Text("Open App Info")
                        }
                    }
                }
            }
        }

        Text(
            "PhoneCare does not uninstall apps or clear app data. " +
                "Storage figures depend on Android access and may be unavailable.",
            style = MaterialTheme.typography.bodySmall
        )
    }
}
