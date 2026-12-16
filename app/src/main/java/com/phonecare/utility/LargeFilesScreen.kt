package com.phonecare.utility

import android.Manifest
import android.content.ContentUris
import android.content.Intent
import android.content.ActivityNotFoundException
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
import java.util.Locale

private data class LargeMediaFile(
    val name: String,
    val size: Long,
    val uri: android.net.Uri,
    val type: String
)

@Composable
fun LargeFilesScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var files by remember { mutableStateOf<List<LargeMediaFile>>(emptyList()) }
    var scanning by remember { mutableStateOf(false) }
    var message by remember {
        mutableStateOf("Grant access to scan your shared media files.")
    }

    val permissions = remember {
        if (Build.VERSION.SDK_INT >= 33) {
            arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_AUDIO
            )
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }

    fun scanFiles() {
        scanning = true
        files = emptyList()

        val found = mutableListOf<LargeMediaFile>()
        val threshold = 10L * 1024L * 1024L

        val collections = listOf(
            Triple(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                "image",
                arrayOf(
                    MediaStore.Images.Media._ID,
                    MediaStore.Images.Media.DISPLAY_NAME,
                    MediaStore.Images.Media.SIZE
                )
            ),
            Triple(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                "video",
                arrayOf(
                    MediaStore.Video.Media._ID,
                    MediaStore.Video.Media.DISPLAY_NAME,
                    MediaStore.Video.Media.SIZE
                )
            ),
            Triple(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                "audio",
                arrayOf(
                    MediaStore.Audio.Media._ID,
                    MediaStore.Audio.Media.DISPLAY_NAME,
                    MediaStore.Audio.Media.SIZE
                )
            )
        )

        try {
            for ((collection, type, projection) in collections) {
                context.contentResolver.query(
                    collection,
                    projection,
                    "${MediaStore.MediaColumns.SIZE} >= ?",
                    arrayOf(threshold.toString()),
                    "${MediaStore.MediaColumns.SIZE} DESC"
                )?.use { cursor ->
                    val idColumn =
                        cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                    val nameColumn =
                        cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                    val sizeColumn =
                        cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)

                    while (cursor.moveToNext()) {
                        val id = cursor.getLong(idColumn)
                        val name = cursor.getString(nameColumn) ?: "Unnamed file"
                        val size = cursor.getLong(sizeColumn)

                        found.add(
                            LargeMediaFile(
                                name,
                                size,
                                ContentUris.withAppendedId(collection, id),
                                type
                            )
                        )
                    }
                }
            }

            files = found.sortedByDescending { it.size }

            message = if (files.isEmpty()) {
                "No media files of 10 MB or larger were found."
            } else {
                "Found ${files.size} large media files."
            }
        } catch (e: Exception) {
            message = "The scan could not be completed: ${e.message ?: "Unknown error"}"
        }

        scanning = false
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        val granted = permissions.any {
            ContextCompat.checkSelfPermission(
                context,
                it
            ) == PackageManager.PERMISSION_GRANTED
        }

        if (granted) {
            scanFiles()
        } else {
            message = "Storage access was not granted. Please allow access to scan media."
        }
    }

    val totalSize = files.sumOf { it.size }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(18.dp)
    ) {
        TextButton(onClick = onBack) {
            Text("← Back to Storage")
        }

        Text(
            "Large Files Finder",
            style = MaterialTheme.typography.headlineSmall
        )

        Spacer(Modifier.height(8.dp))

        Text(
            "Find photos, videos and audio files that use 10 MB or more.",
            style = MaterialTheme.typography.bodyMedium
        )

        Spacer(Modifier.height(16.dp))

        Button(
            onClick = {
                val alreadyGranted = permissions.any {
                    ContextCompat.checkSelfPermission(
                        context,
                        it
                    ) == PackageManager.PERMISSION_GRANTED
                }

                if (alreadyGranted) {
                    scanFiles()
                } else {
                    permissionLauncher.launch(permissions)
                }
            },
            enabled = !scanning
        ) {
            Text(if (scanning) "Scanning..." else "Scan for large files")
        }

        Spacer(Modifier.height(12.dp))

        Text(message, style = MaterialTheme.typography.bodyMedium)

        if (files.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text(
                "Total space used: ${formatLargeFileSize(totalSize)}",
                style = MaterialTheme.typography.titleMedium
            )
        }

        Spacer(Modifier.height(12.dp))

        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(files) { file ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp)) {
                        Text(
                            file.name,
                            style = MaterialTheme.typography.titleSmall
                        )

                        Spacer(Modifier.height(4.dp))

                        Text(
                            "${file.type.replaceFirstChar { it.uppercase() }} • ${formatLargeFileSize(file.size)}",
                            style = MaterialTheme.typography.bodySmall
                        )

                        Spacer(Modifier.height(8.dp))

                        Button(
                            onClick = {
                                val mimeType = when (file.type) {
                                    "image" -> "image/*"
                                    "video" -> "video/*"
                                    "audio" -> "audio/*"
                                    else -> "*/*"
                                }

                                val intent = Intent(Intent.ACTION_VIEW).apply {
                                    setDataAndType(file.uri, mimeType)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }

                                try {
                                    context.startActivity(intent)
                                } catch (e: ActivityNotFoundException) {
                                    message = "No suitable app was found to open this file."
                                } catch (e: Exception) {
                                    message = "Could not open this file: ${e.message ?: "Unknown error"}"
                                }
                            }
                        ) {
                            Text("Open file")
                        }
                    }
                }
            }
        }
    }
}

private fun formatLargeFileSize(bytes: Long): String {
    val mb = bytes / (1024.0 * 1024.0)
    return String.format(Locale.getDefault(), "%.1f MB", mb)
}
