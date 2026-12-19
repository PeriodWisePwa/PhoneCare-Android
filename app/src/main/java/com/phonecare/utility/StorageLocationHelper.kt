package com.phonecare.utility

import android.content.Context
import android.net.Uri
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile

enum class StorageKind {
    INTERNAL,
    SD_CARD,
    USB,
    EXTERNAL,
    UNKNOWN
}

data class StorageLocation(
    val kind: StorageKind,
    val volumeId: String?,
    val folderName: String,
    val displayName: String,
    val isConfident: Boolean
)

fun identifyStorageLocation(
    context: Context,
    treeUri: Uri
): StorageLocation {
    val authority = treeUri.authority
    val documentId = try {
        DocumentsContract.getTreeDocumentId(treeUri)
    } catch (_: Exception) {
        null
    }

    val folder = DocumentFile.fromTreeUri(context, treeUri)
    val folderName = folder?.name?.takeIf {
        !it.isNullOrBlank() && it != "0"
    } ?: "Selected Folder"

    if (authority != "com.android.externalstorage.documents" ||
        documentId.isNullOrBlank()
    ) {
        return StorageLocation(
            StorageKind.UNKNOWN,
            null,
            folderName,
            folderName,
            false
        )
    }

    val volumeId = documentId.substringBefore(':')
    val storageManager =
        context.getSystemService(Context.STORAGE_SERVICE) as StorageManager

    val volumes = try {
        storageManager.storageVolumes
    } catch (_: Exception) {
        emptyList()
    }

    val matchingVolume = volumes.firstOrNull { volume ->
        if (volume.isPrimary) {
            volumeId.equals("primary", ignoreCase = true)
        } else {
            val uuid = volume.uuid
            !uuid.isNullOrBlank() &&
                volumeId.equals(uuid, ignoreCase = true)
        }
    }

    if (volumeId.equals("primary", ignoreCase = true)) {
        return StorageLocation(
            StorageKind.INTERNAL,
            volumeId,
            folderName,
            if (folderName == "Selected Folder") {
                "Phone Storage (Internal Storage)"
            } else {
                "Phone Storage (Internal Storage) – $folderName"
            },
            true
        )
    }

    if (matchingVolume == null || !matchingVolume.isRemovable) {
        return StorageLocation(
            StorageKind.UNKNOWN,
            volumeId,
            folderName,
            "External Storage – $folderName",
            false
        )
    }

    val description = try {
        matchingVolume.getDescription(context)
    } catch (_: Exception) {
        ""
    }.orEmpty().lowercase()

    val kind = when {
        description.contains("usb") -> StorageKind.USB
        description.contains("sd") ||
            description.contains("memory card") -> StorageKind.SD_CARD
        else -> StorageKind.EXTERNAL
    }

    val storageName = when (kind) {
        StorageKind.USB -> "USB Storage"
        StorageKind.SD_CARD -> "SD Card"
        else -> "External Storage"
    }

    return StorageLocation(
        kind,
        volumeId,
        folderName,
        "$storageName – $folderName",
        true
    )
}

fun isSameStorage(
    source: StorageLocation,
    destination: StorageLocation
): Boolean? {
    if (!source.isConfident || !destination.isConfident) {
        return null
    }

    return source.volumeId != null &&
        source.volumeId == destination.volumeId
}
