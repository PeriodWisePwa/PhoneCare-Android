package com.phonecare.utility

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun FileManagerScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var sourceUri by remember { mutableStateOf<Uri?>(null) }
    var destinationUri by remember { mutableStateOf<Uri?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    var message by remember { mutableStateOf("Choose the folders you want to use.") }
    var busy by remember { mutableStateOf(false) }
    var choosingSource by remember { mutableStateOf(true) }
    val folderStack = remember { mutableStateListOf<DocumentFile>() }

    val sourceFolder = remember(sourceUri, refresh) {
        sourceUri?.let { DocumentFile.fromTreeUri(context, it) }
    }

    val destinationFolder = remember(destinationUri, refresh) {
        destinationUri?.let { DocumentFile.fromTreeUri(context, it) }
    }

    val sourceLocation = remember(sourceUri, refresh) {
        sourceUri?.let { uri ->
            runCatching { identifyStorageLocation(context, uri) }.getOrNull()
        }
    }

    val destinationLocation = remember(destinationUri, refresh) {
        destinationUri?.let { uri ->
            runCatching { identifyStorageLocation(context, uri) }.getOrNull()
        }
    }

    val sameStorage = if (sourceLocation != null && destinationLocation != null) {
        isSameStorage(sourceLocation, destinationLocation)
    } else null

    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
                if (choosingSource) {
                    folderStack.clear()
                    sourceUri = uri
                    message = "Source folder selected."
                } else {
                    destinationUri = uri
                    message = "Destination folder selected."
                }
                refresh++
            } catch (e: Exception) {
                message = "Could not access this folder: ${e.message}"
            }
        }
    }

    val currentFolder = folderStack.lastOrNull() ?: sourceFolder
    var entries by remember { mutableStateOf<List<DocumentFile>>(emptyList()) }
    var loadingEntries by remember { mutableStateOf(false) }
    var listingError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(currentFolder, refresh) {
        loadingEntries = true
        listingError = null
        entries = emptyList()
        try {
            entries = withContext(Dispatchers.IO) {
                currentFolder?.listFiles()?.sortedWith(
                    compareBy<DocumentFile> { !it.isDirectory }
                        .thenBy { it.name?.lowercase() ?: "" }
                ) ?: emptyList()
            }
        } catch (e: Exception) {
            entries = emptyList()
            listingError = "Could not load this folder: ${e.message ?: "Access unavailable"}"
        } finally {
            loadingEntries = false
        }
    }
    val folders = entries.filter { it.isDirectory }
    val files = entries.filter { it.isFile }

    Column(
        Modifier.fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp)
    ) {
        Text("File Manager & Transfer", style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text("Choose folders, browse files and transfer them safely.")
        Spacer(Modifier.height(16.dp))

        Button(
            onClick = { choosingSource = true; folderPicker.launch(null) },
            modifier = Modifier.fillMaxWidth(),
            enabled = !busy
        ) {
            Text("Select Source Folder")
        }

        Text(
            sourceLocation?.displayName ?: if (sourceUri != null) "Storage location could not be identified" else "No source folder selected",
            style = MaterialTheme.typography.bodyMedium
        )

        Spacer(Modifier.height(12.dp))

        Button(
            onClick = { choosingSource = false; folderPicker.launch(null) },
            modifier = Modifier.fillMaxWidth(),
            enabled = !busy
        ) {
            Text("Select Destination Folder")
        }

        Text(
            destinationLocation?.displayName ?: if (destinationUri != null) "Storage location could not be identified" else "No destination folder selected",
            style = MaterialTheme.typography.bodyMedium
        )

        if (sourceLocation != null && destinationLocation != null) {
            val externalKinds = setOf(StorageKind.SD_CARD, StorageKind.USB, StorageKind.EXTERNAL)
            val transferGuidance = when {
                sameStorage == true -> "Both folders are on the same storage device. Moving files will not free space on that device."
                sameStorage == false && sourceLocation.kind == StorageKind.INTERNAL && destinationLocation.kind in externalKinds -> "Moving files to this external storage can free space on Phone Storage."
                sameStorage == false && sourceLocation.kind in externalKinds && destinationLocation.kind == StorageKind.INTERNAL -> "Moving files to Phone Storage will use internal storage space."
                sameStorage == null -> "Storage type could not be confirmed. Check the selected locations before moving files."
                else -> "The selected folders are on different storage devices."
            }
            Text(transferGuidance, style = MaterialTheme.typography.bodySmall)
        }

        Spacer(Modifier.height(12.dp))

        OutlinedButton(
            onClick = {
                val oldSource = sourceUri
                folderStack.clear()
                sourceUri = destinationUri
                destinationUri = oldSource
                refresh++
                message = "Source and destination folders swapped."
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = !busy && sourceUri != null && destinationUri != null
        ) {
            Text("Swap Source and Destination")
        }

        Spacer(Modifier.height(16.dp))
        HorizontalDivider()
        Spacer(Modifier.height(12.dp))

        if (currentFolder != null) {
            if (folderStack.isNotEmpty()) {
                OutlinedButton(
                    onClick = {
                        folderStack.removeAt(folderStack.lastIndex)
                        refresh++
                        message = "Returned to parent folder."
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !busy
                ) {
                    Text("Back to Parent Folder")
                }
            }

            if (loadingEntries) {
                CircularProgressIndicator()
                Text("Loading folder contents. Please wait...")
            }
            listingError?.let { error ->
                Text(error, color = MaterialTheme.colorScheme.error)
            }

            Text("Folders (${folders.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

            if (!loadingEntries && listingError == null && folders.isEmpty()) {
                Text("No subfolders in this folder.")
            } else {
                folders.forEach { folder ->
                    Card(modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                        Column(Modifier.padding(12.dp)) {
                            Text("📁 ${folder.name ?: "Unnamed folder"}", fontWeight = FontWeight.SemiBold)
                            Button(
                                onClick = {
                                    folderStack.add(folder)
                                    refresh++
                                    message = "Opened folder."
                                },
                                modifier = Modifier.fillMaxWidth(),
                                enabled = !busy
                            ) {
                                Text("Open Folder")
                            }
                        }
                    }
                }
            }
        }

        Text("Files in current folder (${files.size})",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold)

        if (sourceFolder == null) {
            Text("Choose a source folder to see its files.")
        } else if (!loadingEntries && listingError == null && files.isEmpty()) {
            Text("No files found in this folder.")
        } else {
            files.forEach { file ->
                Card(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp)
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Text(file.name ?: "Unnamed file", fontWeight = FontWeight.SemiBold)
                        Text(formatTransferSize(file.length()))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    if (destinationFolder == null) {
                                        message = "Choose a destination folder first."
                                    } else {
                                        busy = true
                                        scope.launch {
                                            message = withContext(Dispatchers.IO) {
                                                transferFile(context, file, destinationFolder, false)
                                            }
                                            busy = false
                                            refresh++
                                        }
                                    }
                                },
                                enabled = !busy && destinationFolder != null,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Copy")
                            }

                            OutlinedButton(
                                onClick = {
                                    if (destinationFolder == null) {
                                        message = "Choose a destination folder first."
                                    } else {
                                        busy = true
                                        scope.launch {
                                            message = withContext(Dispatchers.IO) {
                                                transferFile(context, file, destinationFolder, true)
                                            }
                                            busy = false
                                            refresh++
                                        }
                                    }
                                },
                                enabled = !busy && destinationFolder != null,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Move")
                            }
                        }
                    }
                }
            }
        }

        if (busy) {
            Spacer(Modifier.height(8.dp))
            CircularProgressIndicator()
            Text("Transferring file. Please wait...")
        }

        Spacer(Modifier.height(12.dp))
        Text(message, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(16.dp))

        OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) {
            Text("Back to Storage")
        }
    }
}

private fun transferFile(
    context: Context,
    source: DocumentFile,
    destination: DocumentFile,
    move: Boolean
): String {
    return try {
        if (!source.isFile || !destination.isDirectory) {
            return "The selected source or destination is not valid."
        }

        val originalName = source.name ?: "transferred_file"
        var newName = originalName
        var counter = 1

        while (destination.findFile(newName)?.exists() == true) {
            val dot = originalName.lastIndexOf('.')
            newName = if (dot > 0) {
                "${originalName.substring(0, dot)} ($counter)${originalName.substring(dot)}"
            } else {
                "$originalName ($counter)"
            }
            counter++
        }

        val mime = context.contentResolver.getType(source.uri)
            ?: "application/octet-stream"

        val target = destination.createFile(mime, newName)
            ?: return "Could not create the destination file."

        var copiedBytes = 0L

        try {
            val input = context.contentResolver.openInputStream(source.uri)
                ?: throw Exception("Could not read the source file.")
            val output = context.contentResolver.openOutputStream(target.uri)
                ?: throw Exception("Could not write to the destination.")

            input.use { inputStream ->
                output.use { outputStream ->
                    val buffer = ByteArray(8192)
                    while (true) {
                        val count = inputStream.read(buffer)
                        if (count == -1) break
                        outputStream.write(buffer, 0, count)
                        copiedBytes += count
                    }
                    outputStream.flush()
                }
            }
        } catch (e: Exception) {
            target.delete()
            throw e
        }

        if (target.length() != copiedBytes) {
            target.delete()
            return "Verification failed. Original file was kept."
        }

        if (move) {
            if (source.delete()) {
                "File moved and verified successfully."
            } else {
                "Copy verified, but original could not be deleted. Both files remain."
            }
        } else {
            "File copied and verified successfully."
        }
    } catch (e: Exception) {
        "Transfer failed: ${e.message ?: "Unknown error"}"
    }
}

private fun formatTransferSize(bytes: Long): String {
    return when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> String.format("%.1f KB", bytes / 1024.0)
        bytes < 1024L * 1024L * 1024L ->
            String.format("%.1f MB", bytes / (1024.0 * 1024.0))
        else -> String.format("%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
    }
}
