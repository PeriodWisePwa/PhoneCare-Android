package com.phonecare.utility

import android.app.Activity
import android.Manifest
import android.app.RecoverableSecurityException
import android.content.ContentUris
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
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

private fun mediaCollections(): List<Pair<Uri, String>> {
    return listOf(
        MediaStore.Images.Media.EXTERNAL_CONTENT_URI to "Image",
        MediaStore.Video.Media.EXTERNAL_CONTENT_URI to "Video",
        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI to "Audio"
    )
}

private suspend fun scanMedia(
    resolver: android.content.ContentResolver,
    onProgress: (Int, Int) -> Unit
): List<DuplicateCandidate> = withContext(Dispatchers.IO) {
    val results = mutableListOf<DuplicateCandidate>()
    val collections = mediaCollections()

    for ((collection, type) in collections) {
        currentCoroutineContext().ensureActive()

        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.SIZE
        )

        resolver.query(
            collection,
            projection,
            null,
            null,
            "${MediaStore.MediaColumns.SIZE} DESC"
        )?.use { cursor ->
            val idColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
            val nameColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
            val sizeColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)

            while (cursor.moveToNext()) {
                currentCoroutineContext().ensureActive()

                val id = cursor.getLong(idColumn)
                val name = cursor.getString(nameColumn) ?: "Unknown file"
                val size = cursor.getLong(sizeColumn)

                if (size > 0L) {
                    results.add(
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
    }

    onProgress(results.size, results.size)
    results
}

private suspend fun calculateFileHash(
    resolver: android.content.ContentResolver,
    uri: Uri
): String? = withContext(Dispatchers.IO) {
    currentCoroutineContext().ensureActive()

    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(64 * 1024)

    try {
        resolver.openInputStream(uri)?.use { input ->
            while (true) {
                currentCoroutineContext().ensureActive()
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        } ?: return@withContext null

        digest.digest().joinToString("") { "%02x".format(it) }
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        null
    }
}

private suspend fun findDuplicateGroups(
    resolver: android.content.ContentResolver,
    files: List<DuplicateCandidate>,
    onProgress: (Int, Int) -> Unit
): List<DuplicateGroup> = withContext(Dispatchers.IO) {
    val groups = mutableListOf<DuplicateGroup>()
    val candidates = files.groupBy { it.size }.values.filter { it.size > 1 }
    val total = candidates.sumOf { it.size }
    var completed = 0

    for (sameSizeFiles in candidates) {
        currentCoroutineContext().ensureActive()
        val hashGroups = sameSizeFiles.groupBy { file ->
            calculateFileHash(resolver, file.uri)
        }

        hashGroups.forEach { (hash, matchingFiles) ->
            if (hash != null && matchingFiles.size > 1) {
                groups.add(DuplicateGroup(hash, matchingFiles))
            }
        }

        completed += sameSizeFiles.size
        onProgress(completed, total)
    }

    groups
}

private fun formatDuplicateSize(bytes: Long): String {
    val units = arrayOf("B", "KB", "MB", "GB")
    var size = bytes.toDouble()
    var unit = 0

    while (size >= 1024 && unit < units.lastIndex) {
        size /= 1024
        unit++
    }

    return String.format(Locale.getDefault(), "%.2f %s", size, units[unit])
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DuplicateFinderScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val resolver = context.contentResolver
    val scope = rememberCoroutineScope()

    var groups by remember { mutableStateOf<List<DuplicateGroup>>(emptyList()) }
    var selectedUris by remember { mutableStateOf<Set<Uri>>(emptySet()) }
    var scanning by remember { mutableStateOf(false) }
    var scanMessage by remember { mutableStateOf("Find identical photos, videos and audio files.") }
    var scanProgress by remember { mutableStateOf(0f) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }

    var scanJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }

    var pendingLegacyDeleteUri by remember { mutableStateOf<Uri?>(null) }

    val deleteApprovalLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        val pendingUri = pendingLegacyDeleteUri
        pendingLegacyDeleteUri = null
        if (result.resultCode == Activity.RESULT_OK) {
            if (pendingUri != null) {
                try {
                    val deleted = resolver.delete(pendingUri, null, null)
                    scanMessage = if (deleted > 0) "Approved copy deleted. Tap Scan to verify." else "Android approved deletion, but the file was not deleted."
                } catch (error: Exception) {
                    scanMessage = "Could not complete deletion: ${error.message ?: "Unknown error"}"
                }
            } else {
                scanMessage = "Android completed the deletion request. Tap Scan to verify."
            }
        } else {
            scanMessage = "Deletion was cancelled. Your files were not deleted."
        }
        deleting = false
        selectedUris = emptySet()
    }

    val permissions = remember {
        when {
            Build.VERSION.SDK_INT >= 33 -> arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_AUDIO
            )
            Build.VERSION.SDK_INT >= 29 -> arrayOf(
                Manifest.permission.READ_EXTERNAL_STORAGE
            )
            else -> arrayOf(
                Manifest.permission.READ_EXTERNAL_STORAGE,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            )
        }
    }

    fun hasPermissions(): Boolean {
        return permissions.all {
            ContextCompat.checkSelfPermission(context, it) ==
                PackageManager.PERMISSION_GRANTED
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        if (results.values.all { it }) {
            scanMessage = "Permission granted. Tap Scan to begin."
        } else {
            scanMessage = "Storage permission is required to scan your media."
        }
    }

    fun startScan() {
        if (!hasPermissions()) {
            permissionLauncher.launch(permissions)
            return
        }

        scanJob?.cancel()
        scanJob = scope.launch {
            scanning = true
            selectedUris = emptySet()
            groups = emptyList()
            scanProgress = 0f
            scanMessage = "Reading your media files..."

            try {
                val files = scanMedia(resolver) { count, _ ->
                    scanMessage = "Found $count media files. Checking for duplicates..."
                }

                scanMessage = "Comparing identical files..."
                val duplicates = findDuplicateGroups(resolver, files) { completed, total ->
                    scanProgress = if (total > 0) {
                        completed.toFloat() / total
                    } else {
                        1f
                    }
                    scanMessage = "Comparing files $completed of $total"
                }

                groups = duplicates
                scanProgress = 1f
                scanMessage = if (duplicates.isEmpty()) {
                    "No duplicate files found."
                } else {
                    "Found ${duplicates.size} groups of identical files."
                }
            } catch (error: CancellationException) {
                scanMessage = "Scan cancelled."
            } catch (error: Exception) {
                scanMessage = "Scan failed: ${error.message ?: "Unknown error"}"
            } finally {
                scanning = false
                scanJob = null
            }
        }
    }

    val selectedBytes = groups.sumOf { group ->
        group.files.drop(1)
            .filter { it.uri in selectedUris }
            .sumOf { it.size }
    }

    val totalDuplicates = groups.sumOf { (it.files.size - 1).coerceAtLeast(0) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            TextButton(onClick = onBack) {
                Text("Back")
            }

            Text(
                text = "Duplicate Finder",
                style = MaterialTheme.typography.titleLarge
            )
        }

        Spacer(Modifier.height(12.dp))

        Text(
            text = "Find identical media files and choose extra copies to remove.",
            style = MaterialTheme.typography.bodyMedium
        )

        Spacer(Modifier.height(12.dp))

        Button(
            onClick = { startScan() },
            enabled = !scanning && !deleting,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (scanning) "Scanning..." else "Scan for Duplicates")
        }

        if (scanning) {
            Spacer(Modifier.height(12.dp))
            LinearProgressIndicator(
                progress = { scanProgress },
                modifier = Modifier.fillMaxWidth()
            )

            TextButton(
                onClick = { scanJob?.cancel() },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Cancel scan")
            }
        }

        Spacer(Modifier.height(12.dp))

        Text(
            text = scanMessage,
            style = MaterialTheme.typography.bodyMedium
        )

        if (groups.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))

            Text(
                text = "$totalDuplicates extra copies found",
                style = MaterialTheme.typography.titleMedium
            )

            Text(
                text = "Selected: ${selectedUris.size} files • ${formatDuplicateSize(selectedBytes)}",
                style = MaterialTheme.typography.bodyMedium
            )

            Spacer(Modifier.height(8.dp))

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(groups, key = { it.hash }) { group ->
                    Card(
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Text(
                                text = "${group.files.size} identical files",
                                style = MaterialTheme.typography.titleSmall
                            )

                            Text(
                                text = "Each file: ${formatDuplicateSize(group.files.first().size)}",
                                style = MaterialTheme.typography.bodySmall
                            )

                            Spacer(Modifier.height(8.dp))

                            group.files.forEachIndexed { index, file ->
                                if (index == 0) {
                                    Text(
                                        text = "KEEP — protected copy",
                                        color = MaterialTheme.colorScheme.primary,
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                    Text(
                                        text = file.name,
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                } else {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                                    ) {
                                        Checkbox(
                                            checked = file.uri in selectedUris,
                                            onCheckedChange = { checked ->
                                                selectedUris = if (checked) {
                                                    selectedUris + file.uri
                                                } else {
                                                    selectedUris - file.uri
                                                }
                                            },
                                            enabled = !deleting
                                        )

                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                text = file.name,
                                                style = MaterialTheme.typography.bodyMedium
                                            )
                                            Text(
                                                text = "${file.type} • ${formatDuplicateSize(file.size)}",
                                                style = MaterialTheme.typography.bodySmall
                                            )
                                        }

                                        TextButton(
                                            onClick = {
                                                try {
                                                    val mime = when (file.type) {
                                                        "Image" -> "image/*"
                                                        "Video" -> "video/*"
                                                        else -> "audio/*"
                                                    }
                                                    val intent = Intent(Intent.ACTION_VIEW).apply {
                                                        setDataAndType(file.uri, mime)
                                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                    }
                                                    context.startActivity(intent)
                                                } catch (_: Exception) {
                                                    scanMessage = "No app available to open this file."
                                                }
                                            },
                                            enabled = !deleting
                                        ) {
                                            Text("Open")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (selectedUris.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))

                Button(
                    onClick = { showDeleteDialog = true },
                    enabled = !deleting,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    Text("Delete Selected Copies")
                }
            }
        } else {
            Spacer(Modifier.height(12.dp))
            Text(
                text = "Your original copy will always be protected. Only additional identical copies can be selected.",
                style = MaterialTheme.typography.bodySmall
            )
        }
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("Delete selected copies?") },
            text = {
                Text(
                    "You selected ${selectedUris.size} extra copies " +
                        "(${formatDuplicateSize(selectedBytes)}). " +
                        "The protected first copy in each group will not be deleted."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteDialog = false
                        val deletableUris = groups.flatMap { group -> group.files.drop(1).map { it.uri } }.toSet()
                        val safeUris = selectedUris.intersect(deletableUris)
                        if (safeUris.isEmpty()) {
                            scanMessage = "No duplicate copies are selected."
                        } else {
                            deleting = true
                            try {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                    val request = MediaStore.createDeleteRequest(resolver, safeUris.toList())
                                    deleteApprovalLauncher.launch(IntentSenderRequest.Builder(request.intentSender).build())
                                    scanMessage = "Waiting for Android deletion approval..."
                                } else {
                                    var deletedCount = 0
                                    var approvalRequested = false
                                    for (uri in safeUris) {
                                        try {
                                            if (resolver.delete(uri, null, null) > 0) deletedCount++
                                        } catch (error: RecoverableSecurityException) {
                                            pendingLegacyDeleteUri = uri
                                            deleteApprovalLauncher.launch(IntentSenderRequest.Builder(error.userAction.actionIntent.intentSender).build())
                                            approvalRequested = true
                                            scanMessage = "Android needs your approval to delete this copy."
                                            break
                                        }
                                    }
                                    if (!approvalRequested) {
                                        scanMessage = "$deletedCount duplicate copies deleted. Tap Scan to verify."
                                        deleting = false
                                        selectedUris = emptySet()
                                    }
                                }
                            } catch (error: Exception) {
                                deleting = false
                                scanMessage = "Could not delete selected copies: ${error.message ?: "Unknown error"}"
                            }
                        }
                    }
                ) {
                    Text("Continue")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

private fun deleteLegacyMedia(
    resolver: android.content.ContentResolver,
    uri: Uri
): Boolean {
    return try {
        resolver.delete(uri, null, null) > 0
    } catch (error: Exception) {
        throw error
    }
}
