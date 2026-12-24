package com.phonecare.utility

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private data class AnalyzerCategory(
    val name: String,
    val count: Int,
    val bytes: Long
)

private fun formatAnalyzerBytes(bytes: Long): String {
    val gb = bytes / (1024.0 * 1024.0 * 1024.0)
    val mb = bytes / (1024.0 * 1024.0)
    return if (gb >= 1.0) {
        String.format(Locale.getDefault(), "%.2f GB", gb)
    } else {
        String.format(Locale.getDefault(), "%.1f MB", mb)
    }
}

@Composable
fun StorageAnalyzerScreen(
    storage: StorageSnapshot,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var categories by remember { mutableStateOf<List<AnalyzerCategory>>(emptyList()) }
    var scanning by remember { mutableStateOf(false) }
    var scanned by remember { mutableStateOf(false) }
    var message by remember {
        mutableStateOf("Scan to see how much space your shared media files use.")
    }

    val permissions = remember {
        when {
            Build.VERSION.SDK_INT >= 33 -> arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_AUDIO
            )
            else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }

    fun scanMedia() {
        scope.launch {
            scanning = true
            message = "Scanning accessible media files..."
            try {
                categories = withContext(Dispatchers.IO) {
                    val resolver = context.contentResolver

                    fun scan(
                        name: String,
                        uri: android.net.Uri
                    ): AnalyzerCategory {
                        var count = 0
                        var bytes = 0L

                        val projection = arrayOf(
                            MediaStore.MediaColumns.SIZE
                        )

                        resolver.query(
                            uri,
                            projection,
                            null,
                            null,
                            null
                        )?.use { cursor ->
                            val sizeColumn = cursor.getColumnIndex(
                                MediaStore.MediaColumns.SIZE
                            )
                            while (cursor.moveToNext()) {
                                count++
                                if (sizeColumn >= 0 && !cursor.isNull(sizeColumn)) {
                                    bytes += cursor.getLong(sizeColumn).coerceAtLeast(0L)
                                }
                            }
                        }

                        return AnalyzerCategory(name, count, bytes)
                    }

                    listOf(
                        scan("Photos", MediaStore.Images.Media.EXTERNAL_CONTENT_URI),
                        scan("Videos", MediaStore.Video.Media.EXTERNAL_CONTENT_URI),
                        scan("Audio", MediaStore.Audio.Media.EXTERNAL_CONTENT_URI)
                    )
                }
                scanned = true
                message = "Scan completed. Only accessible shared media is included."
            } catch (e: Exception) {
                message = "Scan failed: ${e.localizedMessage ?: "Storage access unavailable."}"
            } finally {
                scanning = false
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val granted = permissions.all { permission ->
            results[permission] == true ||
                ContextCompat.checkSelfPermission(
                    context,
                    permission
                ) == PackageManager.PERMISSION_GRANTED
        }

        if (granted) {
            scanMedia()
        } else {
            message = "Storage permission was not granted. You can try again when ready."
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            TextButton(onClick = onBack) {
                Text("← Back to Storage")
            }
            Text(
                "Storage Analyzer",
                style = MaterialTheme.typography.headlineSmall
            )
            Text(
                "Understand how your phone storage is being used.",
                style = MaterialTheme.typography.bodyMedium
            )
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Device Storage", style = MaterialTheme.typography.titleLarge)
                    Text("Total: ${formatAnalyzerBytes(storage.total)}")
                    Text("Used: ${formatAnalyzerBytes(storage.used)}")
                    Text("Available: ${formatAnalyzerBytes(storage.free)}")
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Photos, Videos & Audio", style = MaterialTheme.typography.titleMedium)
                    Text(message)
                    Button(
                        onClick = {
                            val alreadyGranted = permissions.all { permission ->
                                ContextCompat.checkSelfPermission(
                                    context,
                                    permission
                                ) == PackageManager.PERMISSION_GRANTED
                            }

                            if (alreadyGranted) {
                                scanMedia()
                            } else {
                                permissionLauncher.launch(permissions)
                            }
                        },
                        enabled = !scanning,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (scanning) "Scanning..." else "Scan Accessible Files")
                    }
                }
            }
        }

        if (scanned) {
            items(categories) { category ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(category.name, style = MaterialTheme.typography.titleMedium)
                        Text("${category.count} files")
                        Text("Total size: ${formatAnalyzerBytes(category.bytes)}")
                    }
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("App Storage & Unused Apps", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Installed app sizes and unused-app detection are planned for the next stage. " +
                            "Android requires additional access for reliable usage information."
                    )
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Text(
                    "This analyzer is read-only. It does not delete files or clear app data. " +
                        "Documents and downloads will be added in a later update.",
                    modifier = Modifier.padding(16.dp),
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}
