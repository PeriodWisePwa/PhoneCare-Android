package com.phonecare.utility

import android.Manifest
import android.content.ContentUris
import android.content.Intent
import android.content.ActivityNotFoundException
import android.content.pm.PackageManager
import android.os.Build
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.net.Uri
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
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import java.util.Locale

private data class DuplicateCandidate(
    val name: String,
    val size: Long,
    val uri: Uri,
    val type: String
)

private data class DuplicateGroup(
    val hash: String,
    val files: List<DuplicateCandidate>
)

private fun calculateFileHash(
    resolver: android.content.ContentResolver,
    uri: Uri
): String? {
    return try {
        val digest = MessageDigest.getInstance("SHA-256")

        resolver.openInputStream(uri)?.use { input ->
            val buffer = ByteArray(64 * 1024)

            while (true) {
                val bytesRead = input.read(buffer)
                if (bytesRead == -1) break
                digest.update(buffer, 0, bytesRead)
            }
        } ?: return null

        digest.digest().joinToString("") { "%02x".format(it) }
    } catch (_: Exception) {
        null
    }
}

private fun formatDuplicateSize(bytes: Long): String {
    val mb = bytes / (1024.0 * 1024.0)
    return String.format(Locale.getDefault(), "%.1f MB", mb)
}

private suspend fun findDuplicateGroups(
    context: android.content.Context,
    onProgress: suspend (String) -> Unit
): List<DuplicateGroup> = withContext(Dispatchers.IO) {
    val resolver = context.contentResolver
    val candidates = mutableListOf<DuplicateCandidate>()

    val collections = listOf(
        Triple(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            "image",
            arrayOf(
                MediaStore.Images.Media._ID,
                OpenableColumns.DISPLAY_NAME,
                MediaStore.Images.Media.SIZE
            )
        ),
        Triple(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            "video",
            arrayOf(
                MediaStore.Video.Media._ID,
                OpenableColumns.DISPLAY_NAME,
                MediaStore.Video.Media.SIZE
            )
        ),
        Triple(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            "audio",
            arrayOf(
                MediaStore.Audio.Media._ID,
                OpenableColumns.DISPLAY_NAME,
                MediaStore.Audio.Media.SIZE
            )
        )
    )

    for ((collection, type, projection) in collections) {
        kotlinx.coroutines.currentCoroutineContext().ensureActive()

        resolver.query(
            collection,
            projection,
            "${MediaStore.MediaColumns.SIZE} > 0",
            null,
            null
        )?.use { cursor ->
            val idColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
            val nameColumn = cursor.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME)
            val sizeColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)

            while (cursor.moveToNext()) {
                kotlinx.coroutines.currentCoroutineContext().ensureActive()

                val id = cursor.getLong(idColumn)
                val name = cursor.getString(nameColumn) ?: "Unnamed file"
                val size = cursor.getLong(sizeColumn)

                candidates.add(
                    DuplicateCandidate(
                        name = name,
                        size = size,
                        uri = ContentUris.withAppendedId(collection, id),
                        type = type
                    )
                )
            }
        }
    }

    val possibleDuplicates = candidates
        .groupBy { it.size }
        .filterValues { it.size > 1 }
        .values
        .flatten()

    val hashGroups = mutableMapOf<String, MutableList<DuplicateCandidate>>()
    val total = possibleDuplicates.size

    possibleDuplicates.forEachIndexed { index, file ->
        kotlinx.coroutines.currentCoroutineContext().ensureActive()
        withContext(Dispatchers.Main) { onProgress("Comparing files ${index + 1} of $total") }

        val hash = calculateFileHash(resolver, file.uri)

        if (hash != null) {
            val key = "${file.size}:$hash"
            hashGroups.getOrPut(key) { mutableListOf() }.add(file)
        }
    }

    hashGroups.map { (key, files) ->
        DuplicateGroup(
            hash = key,
            files = files
        )
    }.filter { it.files.size > 1 }
}

@Composable
fun DuplicateFinderScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var groups by remember { mutableStateOf<List<DuplicateGroup>>(emptyList()) }
    var scanning by remember { mutableStateOf(false) }
    var message by remember {
        mutableStateOf("Scan shared photos, videos and audio to find identical files.")
    }
    var progress by remember { mutableStateOf("") }
    var scanJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }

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

    fun startScan() {
        scanJob?.cancel()
        scanning = true
        groups = emptyList()
        message = "Preparing duplicate scan..."
        progress = ""

        scanJob = scope.launch {
            try {
                val results = findDuplicateGroups(context) {
                    withContext(Dispatchers.Main) { progress = it }
                }
                groups = results
                message = if (results.isEmpty()) {
                    "No identical files were found in accessible shared media."
                } else {
                    "Found ${results.size} groups of identical files."
                }
            } catch (_: kotlinx.coroutines.CancellationException) {
                message = "Scan cancelled."
            } catch (e: Exception) {
                message = "Scan failed: ${e.message ?: "Unknown error"}"
            } finally {
                scanning = false
                progress = ""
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
            startScan()
        } else {
            message = "Storage permission was not granted."
        }
    }

    val recoverableBytes = groups.sumOf { group ->
        group.files.first().size * (group.files.size - 1)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(18.dp)
    ) {
        TextButton(onClick = onBack) {
            Text("← Back to Storage")
        }

        Text(
            "Duplicate Finder",
            style = MaterialTheme.typography.headlineSmall
        )

        Spacer(Modifier.height(8.dp))

        Text(
            "Find identical photos, videos and audio files by comparing their contents.",
            style = MaterialTheme.typography.bodyMedium
        )

        Spacer(Modifier.height(16.dp))

        Button(
            onClick = {
                val granted = permissions.all {
                    ContextCompat.checkSelfPermission(
                        context,
                        it
                    ) == PackageManager.PERMISSION_GRANTED
                }

                if (granted) {
                    startScan()
                } else {
                    permissionLauncher.launch(permissions)
                }
            },
            enabled = !scanning
        ) {
            Text("Scan for duplicates")
        }

        if (scanning) {
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())

            Spacer(Modifier.height(8.dp))

            Text(progress, style = MaterialTheme.typography.bodySmall)

            TextButton(
                onClick = { scanJob?.cancel() }
            ) {
                Text("Cancel scan")
            }
        }

        Spacer(Modifier.height(12.dp))

        Text(message, style = MaterialTheme.typography.bodyMedium)

        if (groups.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))

            Text(
                "Potential space savings: ${formatDuplicateSize(recoverableBytes)}",
                style = MaterialTheme.typography.titleMedium
            )

            Text(
                "This estimate assumes one copy of each group is kept.",
                style = MaterialTheme.typography.bodySmall
            )
        }

        Spacer(Modifier.height(12.dp))

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(groups, key = { it.hash }) { group ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp)) {
                        Text(
                            "${group.files.size} identical files",
                            style = MaterialTheme.typography.titleMedium
                        )

                        Spacer(Modifier.height(6.dp))

                        Text(
                            formatDuplicateSize(group.files.first().size),
                            style = MaterialTheme.typography.bodySmall
                        )

                        group.files.forEach { file ->
                            Spacer(Modifier.height(6.dp))
                            Text("• ${file.name}")
                            Text(
                                file.type.replaceFirstChar { it.uppercase() },
                                style = MaterialTheme.typography.bodySmall
                            )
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
                                          message = "Could not open this file."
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
  }
