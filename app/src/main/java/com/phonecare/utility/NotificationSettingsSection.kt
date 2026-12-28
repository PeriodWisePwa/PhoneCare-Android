package com.phonecare.utility

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun NotificationSettingsSection() {
    val context = LocalContext.current

    val preferences = remember {
        context.getSharedPreferences(
            "phonecare_notifications",
            android.content.Context.MODE_PRIVATE
        )
    }

    var enabled by remember {
        mutableStateOf(
            preferences.getBoolean("storage_reminder_enabled", false)
        )
    }

    val permissionLauncher =
        rememberLauncherForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { granted ->
            enabled = granted

            preferences.edit()
                .putBoolean("storage_reminder_enabled", granted)
                .apply()

            if (granted) {
                PhoneCareNotifications.scheduleStorageReminder(context)
            } else {
                PhoneCareNotifications.cancelStorageReminder(context)
            }
        }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 10.dp),
        colors = CardDefaults.cardColors(
            containerColor = Color.White
        )
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(
                "Notification settings",
                color = Color(0xFF102747),
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Weekly storage reminder",
                        color = Color(0xFF102747),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )

                    Text(
                        "Get a gentle reminder to check your phone storage every 7 days.",
                        color = Color(0xFF718096),
                        fontSize = 12.sp,
                        lineHeight = 18.sp
                    )
                }

                Switch(
                    checked = enabled,
                    onCheckedChange = { turnOn ->
                        if (turnOn) {
                            if (
                                Build.VERSION.SDK_INT >= 33 &&
                                context.checkSelfPermission(
                                    Manifest.permission.POST_NOTIFICATIONS
                                ) != PackageManager.PERMISSION_GRANTED
                            ) {
                                permissionLauncher.launch(
                                    Manifest.permission.POST_NOTIFICATIONS
                                )
                            } else {
                                enabled = true

                                preferences.edit()
                                    .putBoolean("storage_reminder_enabled", true)
                                    .apply()

                                PhoneCareNotifications.scheduleStorageReminder(context)
                            }
                        } else {
                            enabled = false

                            preferences.edit()
                                .putBoolean("storage_reminder_enabled", false)
                                .apply()

                            PhoneCareNotifications.cancelStorageReminder(context)
                        }
                    }
                )
            }

            Text(
                "Reminders are scheduled by Android and may not arrive at an exact time. PhoneCare does not upload your storage information.",
                color = Color(0xFF718096),
                fontSize = 11.sp,
                lineHeight = 16.sp,
                modifier = Modifier.padding(top = 10.dp)
            )
        }
    }
}
