package com.phonecare.utility

import android.content.Context
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

private val SdBlue = Color(0xFF1769E0)
private val SdNavy = Color(0xFF102747)
private val SdMuted = Color(0xFF718096)
private val SdPale = Color(0xFFEAF2FF)

private data class SdCardInfo(
    val name: String,
    val total: Long,
    val free: Long
)

private fun findRemovableStorage(context: Context): List<SdCardInfo> {
    val storageManager =
        context.getSystemService(Context.STORAGE_SERVICE) as StorageManager

    return context.getExternalFilesDirs(null)
        .filterNotNull()
        .filter { Environment.isExternalStorageRemovable(it) }
        .filter {
            Environment.getExternalStorageState(it) == Environment.MEDIA_MOUNTED
        }
        .mapNotNull { directory ->
            try {
                val stat = StatFs(directory.path)

                val matchingVolume = storageManager.storageVolumes.firstOrNull { volume ->
                    val uuid = volume.uuid
                    !volume.isPrimary &&
                        !uuid.isNullOrBlank() &&
                        directory.path.contains(uuid, ignoreCase = true)
                }

                val description = try {
                    matchingVolume?.getDescription(context)
                        ?.lowercase(Locale.getDefault()) ?: ""
                } catch (_: Exception) {
                    ""
                }

                val storageName = when {
                    description.contains("usb") -> "USB Storage"
                    description.contains("sd") ||
                        description.contains("memory card") -> "SD Card"
                    else -> "External Storage"
                }

                SdCardInfo(
                    name = storageName,
                    total = stat.totalBytes,
                    free = stat.availableBytes
                )
            } catch (_: Exception) {
                null
            }
        }
}

private fun sdFormatBytes(bytes: Long): String {
    val gb = bytes / (1024.0 * 1024.0 * 1024.0)
    return String.format(Locale.getDefault(), "%.1f GB", gb)
}

@Composable
fun SDCardScreen(onBack: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var refreshKey by remember { mutableIntStateOf(0) }

    val cards = remember(context, refreshKey) {
        findRemovableStorage(context)
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Color(0xFFF4F7FC))
            .padding(20.dp)
    ) {
        Text(
            "Removable Storage Management",
            color = SdNavy,
            fontSize = 25.sp,
            fontWeight = FontWeight.Bold
        )

        Spacer(Modifier.height(6.dp))

        Text(
            "Check your removable storage",
            color = SdMuted,
            fontSize = 13.sp
        )

        Spacer(Modifier.height(22.dp))

        if (cards.isEmpty()) {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = Color.White
                ),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(20.dp)) {
                    Text(
                        "No removable storage detected",
                        color = SdNavy,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold
                    )

                    Spacer(Modifier.height(8.dp))

                    Text(
                        "Insert a supported memory card or USB storage device, then tap Refresh Storage. PhoneCare will check whether Android makes the device available.",
                        color = SdMuted,
                        fontSize = 13.sp,
                        lineHeight = 19.sp
                    )
                }
            }
        } else {
            cards.forEach { card ->
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = Color.White
                    ),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp)
                ) {
                    Column(Modifier.padding(20.dp)) {
                        Text(
                            card.name,
                            color = SdNavy,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )

                        Spacer(Modifier.height(14.dp))

                        Text(
                            "Available space",
                            color = SdMuted,
                            fontSize = 12.sp
                        )

                        Text(
                            sdFormatBytes(card.free),
                            color = SdBlue,
                            fontSize = 30.sp,
                            fontWeight = FontWeight.Bold
                        )

                        Spacer(Modifier.height(10.dp))

                        val used = (card.total - card.free).coerceAtLeast(0)

                        Text(
                            "Used: ${sdFormatBytes(used)}",
                            color = SdMuted,
                            fontSize = 13.sp
                        )

                        Text(
                            "Total: ${sdFormatBytes(card.total)}",
                            color = SdMuted,
                            fontSize = 13.sp
                        )

                        Spacer(Modifier.height(12.dp))

                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(9.dp)
                                .background(SdPale, RoundedCornerShape(8.dp))
                        ) {
                            Box(
                                Modifier
                                    .fillMaxWidth(
                                        if (card.total > 0) {
                                            (used.toFloat() / card.total)
                                                .coerceIn(0f, 1f)
                                        } else 0f
                                    )
                                    .fillMaxHeight()
                                    .background(SdBlue, RoundedCornerShape(8.dp))
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(18.dp))

        OutlinedButton(
            onClick = { refreshKey++ },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Refresh Storage")
        }

        Spacer(Modifier.height(10.dp))

        OutlinedButton(
            onClick = onBack,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Back to Storage")
        }
    }
}
