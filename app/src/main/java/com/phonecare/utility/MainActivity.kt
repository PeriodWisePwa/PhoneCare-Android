package com.phonecare.utility

import android.os.Build
import android.content.Context
import android.content.Intent
import android.os.BatteryManager
import android.os.Bundle
import android.os.StatFs
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

private val Blue = Color(0xFF1769E0)
private val Navy = Color(0xFF102747)
private val PaleBlue = Color(0xFFEAF2FF)
private val Page = Color(0xFFF4F7FC)
private val Muted = Color(0xFF718096)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        PhoneCareNotifications.createChannels(this)
        setContent { PhoneCareApp() }
    }
}

private data class BatterySnapshot(
    val percent: Int,
    val temperatureC: Float?,
    val charging: Boolean,
    val technology: String
)

private fun batterySnapshot(context: Context): BatterySnapshot {
    val intent = context.registerReceiver(null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
    val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
    val percent = if (level >= 0 && scale > 0) (level * 100 / scale).coerceIn(0, 100) else 0
    val tempRaw = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1) ?: -1
    val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
    val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
    val tech = intent?.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY).orEmpty().ifBlank { "Not reported" }
    return BatterySnapshot(percent, if (tempRaw >= 0) tempRaw / 10f else null, charging, tech)
}

data class StorageSnapshot(val total: Long, val free: Long, val used: Long)
private fun storageSnapshot(): StorageSnapshot {
    val stat = StatFs(android.os.Environment.getDataDirectory().path)
    val total = stat.totalBytes
    val free = stat.availableBytes
    return StorageSnapshot(total, free, (total - free).coerceAtLeast(0))
}

private fun formatBytes(bytes: Long): String {
    val gb = bytes / (1024.0 * 1024.0 * 1024.0)
    return String.format(Locale.getDefault(), "%.1f GB", gb)
}

@Composable
private fun PhoneCareApp() {
    var selected by remember { mutableIntStateOf(0) }
    val context = LocalContext.current
    val battery = remember { batterySnapshot(context) }
    val storage = remember { storageSnapshot() }
    MaterialTheme {
        Scaffold(
            containerColor = Page,
            bottomBar = {
                NavigationBar(containerColor = Color.White) {
                    val labels = listOf("Home", "Battery", "Storage", "Device")
                    val icons = listOf("⌂", "ϟ", "▣", "▤")
                    labels.forEachIndexed { index, label ->
                        NavigationBarItem(
                            selected = selected == index,
                            onClick = { selected = index },
                            icon = { Text(icons[index], fontSize = 20.sp, fontWeight = FontWeight.Bold) },
                            label = { Text(label, fontSize = 11.sp) },
                            colors = NavigationBarItemDefaults.colors(selectedIconColor = Blue, selectedTextColor = Blue, indicatorColor = PaleBlue, unselectedIconColor = Muted, unselectedTextColor = Muted)
                        )
                    }
                }
            }
        ) { padding ->
            when (selected) {
                0 -> HomeScreen(battery, storage, Modifier.padding(padding))
                1 -> BatteryScreen(battery, Modifier.padding(padding))
                2 -> StorageScreen(storage, { selected = 4 }, { selected = 5 }, { selected = 6 }, { selected = 7 }, { selected = 8 }, Modifier.padding(padding))
                4 -> Box(Modifier.padding(padding)) { LargeFilesScreen(onBack = { selected = 2 }) }
                5 -> Box(Modifier.padding(padding)) { SDCardScreen(onBack = { selected = 2 }) }
                6 -> Box(Modifier.padding(padding)) { FileManagerScreen(onBack = { selected = 2 }) }
                7 -> Box(Modifier.padding(padding)) { DuplicateFinderScreen(onBack = { selected = 2 }) }
                8 -> Box(Modifier.padding(padding)) { StorageAnalyzerScreen(storage, onBack = { selected = 2 }) }
                else -> DeviceScreen(Modifier.padding(padding))
            }
        }
    }
}

@Composable
private fun PageColumn(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 18.dp), content = { content() })
}

@Composable
private fun Header(title: String, subtitle: String) {
    Text(title, color = Navy, fontSize = 25.sp, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(4.dp))
    Text(subtitle, color = Muted, fontSize = 13.sp)
    Spacer(Modifier.height(20.dp))
}

@Composable
private fun HomeScreen(battery: BatterySnapshot, storage: StorageSnapshot, modifier: Modifier = Modifier) {
    PageColumn(modifier) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text("PHONECARE", color = Blue, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 2.sp)
                Text("Your phone,\nunder control.", color = Navy, fontSize = 27.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold)
            }
            Box(Modifier.size(48.dp).background(PaleBlue, CircleShape), contentAlignment = Alignment.Center) {
                Text("PC", color = Blue, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
            }
        }
        Spacer(Modifier.height(22.dp))
        Card(colors = CardDefaults.cardColors(containerColor = Blue), shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp)) {
                Text("BATTERY STATUS", color = Color.White.copy(alpha = .8f), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("${battery.percent}%", color = Color.White, fontSize = 42.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.size(10.dp))
                    Text(if (battery.charging) "Charging" else "Not charging", color = Color.White.copy(alpha = .9f), fontSize = 13.sp, modifier = Modifier.padding(bottom = 9.dp))
                }
                Text("${battery.temperatureC?.let { String.format(Locale.getDefault(), "%.1f°C", it) } ?: "Temperature unavailable"}  ·  ${battery.technology}", color = Color.White.copy(alpha = .85f), fontSize = 12.sp)
            }
        }
        Spacer(Modifier.height(16.dp))
        Text("PHONE OVERVIEW", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SummaryCard("Available storage", formatBytes(storage.free), "▣", Modifier.weight(1f))
            SummaryCard("Storage used", formatBytes(storage.used), "◫", Modifier.weight(1f))
        }
        Spacer(Modifier.height(18.dp))
        Text("YOUR TOOLS", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
        Spacer(Modifier.height(10.dp))
        ToolRow("Battery monitor", "Check battery and charging information", "ϟ")
        ToolRow("Storage monitor", "See used and available device storage", "▣")
        ToolRow("Device information", "View basic information about this phone", "▤")
        Spacer(Modifier.height(10.dp))
        Text("PhoneCare shows information reported by your device. Some readings vary by manufacturer.", color = Muted, fontSize = 11.sp, lineHeight = 16.sp)
    }
}

@Composable
private fun SummaryCard(title: String, value: String, icon: String, modifier: Modifier = Modifier) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.padding(15.dp)) {
            Text(icon, color = Blue, fontSize = 22.sp)
            Spacer(Modifier.height(10.dp))
            Text(value, color = Navy, fontSize = 21.sp, fontWeight = FontWeight.Bold)
            Text(title, color = Muted, fontSize = 11.sp)
        }
    }
}

@Composable
private fun ToolRow(title: String, description: String, icon: String) {
    Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 9.dp)) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(42.dp).background(PaleBlue, RoundedCornerShape(13.dp)), contentAlignment = Alignment.Center) { Text(icon, color = Blue, fontSize = 22.sp, fontWeight = FontWeight.Bold) }
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(title, color = Navy, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Text(description, color = Muted, fontSize = 11.sp)
            }
            Text("›", color = Blue, fontSize = 25.sp)
        }
    }
}

@Composable
private fun BatteryScreen(battery: BatterySnapshot, modifier: Modifier = Modifier) {
    PageColumn(modifier) {
        Header("Battery monitor", "Battery information reported by your device")
        Card(colors = CardDefaults.cardColors(containerColor = Blue), shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(22.dp)) {
                Text("CURRENT BATTERY LEVEL", color = Color.White.copy(alpha = .8f), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Text("${battery.percent}%", color = Color.White, fontSize = 48.sp, fontWeight = FontWeight.Bold)
                Text(if (battery.charging) "Connected to power / charging" else "Not currently charging", color = Color.White, fontSize = 13.sp)
            }
        }
        Spacer(Modifier.height(14.dp))

        Spacer(Modifier.height(10.dp))
        DetailCard("Battery temperature", battery.temperatureC?.let { String.format(Locale.getDefault(), "%.1f °C", it) } ?: "Not reported by this device")
        DetailCard("Battery technology", battery.technology)
        DetailCard("Battery health", "Not measured in this starter version")
        Text("Temperature and battery properties depend on device hardware. PhoneCare does not estimate battery health from incomplete readings.", color = Muted, fontSize = 12.sp, lineHeight = 18.sp)
    }
}

@Composable
private fun StorageScreen(storage: StorageSnapshot, onOpenLargeFiles: () -> Unit, onOpenSDCard: () -> Unit, onOpenFileManager: () -> Unit, onOpenDuplicateFinder: () -> Unit, onOpenStorageAnalyzer: () -> Unit, modifier: Modifier = Modifier) {
    PageColumn(modifier) {
        Header("Storage monitor", "Overview of your device's shared data partition")
        Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp)) {
                Text("AVAILABLE SPACE", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Text(formatBytes(storage.free), color = Navy, fontSize = 36.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(12.dp))
                val usedFraction = if (storage.total > 0) storage.used.toFloat() / storage.total.toFloat() else 0f
                Box(Modifier.fillMaxWidth().height(10.dp).background(PaleBlue, CircleShape)) {
                    Box(Modifier.fillMaxWidth(usedFraction.coerceIn(0f, 1f)).height(10.dp).background(Blue, CircleShape))
                }
                Spacer(Modifier.height(12.dp))
                DetailLine("Used", formatBytes(storage.used))
                DetailLine("Available", formatBytes(storage.free))
                DetailLine("Total", formatBytes(storage.total))
            }
        }
        Spacer(Modifier.height(14.dp))
        Button(onClick = onOpenStorageAnalyzer, modifier = Modifier.fillMaxWidth()) { Text("Storage Analyzer  →") }
        Spacer(Modifier.height(10.dp))

        Spacer(Modifier.height(10.dp))
        Button(onClick = onOpenSDCard, modifier = Modifier.fillMaxWidth()) { Text("Removable Storage Management  →") }
        Spacer(Modifier.height(10.dp))
        Button(onClick = onOpenFileManager, modifier = Modifier.fillMaxWidth()) { Text("File Manager & Transfer  →") }
        Spacer(Modifier.height(10.dp))
        Button(onClick = onOpenLargeFiles, modifier = Modifier.fillMaxWidth()) { Text("Find Large Files  →") }
        Spacer(Modifier.height(10.dp))
        Button(onClick = onOpenDuplicateFinder, modifier = Modifier.fillMaxWidth()) { Text("Find Duplicate Files  →") }
        Text("This is a device storage overview, not a complete scan of every app's private data.", color = Muted, fontSize = 12.sp, lineHeight = 18.sp)
    }
}

@Composable
private fun DeviceScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    PageColumn(modifier) {
        Header("Device information", "Basic details about this Android phone")
        DetailCard("Manufacturer", android.os.Build.MANUFACTURER.replaceFirstChar { it.uppercase() })
        DetailCard("Device model", android.os.Build.MODEL)
        DetailCard("Android version", android.os.Build.VERSION.RELEASE)
        DetailCard("Android API level", android.os.Build.VERSION.SDK_INT.toString())
        DetailCard("Device uptime", formatUptime(SystemClock.elapsedRealtime()))
        Text("Information is read locally from Android. PhoneCare does not send it to a server.", color = Muted, fontSize = 12.sp, lineHeight = 18.sp)
        NotificationSettingsSection()
    }
}

@Composable
private fun DetailCard(title: String, value: String) {
    Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
        Column(Modifier.padding(16.dp)) {
            Text(title, color = Muted, fontSize = 12.sp)
            Spacer(Modifier.height(4.dp))
            Text(value, color = Navy, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun DetailLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = Muted, fontSize = 13.sp)
        Text(value, color = Navy, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

private fun formatUptime(ms: Long): String {
    val totalMinutes = ms / 60000
    val days = totalMinutes / (60 * 24)
    val hours = (totalMinutes / 60) % 24
    val minutes = totalMinutes % 60
    return if (days > 0) "$days days, $hours hours" else "$hours hours, $minutes minutes"
}
