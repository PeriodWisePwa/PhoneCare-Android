package com.phonecare.utility

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

object PhoneCareNotifications {

    const val CHANNEL_ID = "phonecare_reminders"
    private const val STORAGE_WORK_NAME = "phonecare_storage_reminder"

    fun createChannels(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "PhoneCare reminders",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Helpful reminders from PhoneCare"
            }

            val manager = context.getSystemService(
                Context.NOTIFICATION_SERVICE
            ) as NotificationManager

            manager.createNotificationChannel(channel)
        }
    }

    fun scheduleStorageReminder(context: Context) {
        val request =
            PeriodicWorkRequestBuilder<StorageReminderWorker>(
                7, TimeUnit.DAYS
            ).build()

        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            STORAGE_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
    }

    fun cancelStorageReminder(context: Context) {
        WorkManager.getInstance(context)
            .cancelUniqueWork(STORAGE_WORK_NAME)
    }
}

class StorageReminderWorker(
    context: Context,
    workerParams: WorkerParameters
) : Worker(context, workerParams) {

    override fun doWork(): Result {
        if (
            Build.VERSION.SDK_INT >= 33 &&
            applicationContext.checkSelfPermission(
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return Result.success()
        }

        PhoneCareNotifications.createChannels(applicationContext)

        val openAppIntent = Intent(
            applicationContext,
            MainActivity::class.java
        ).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
        }

        val pendingIntent = PendingIntent.getActivity(
            applicationContext,
            1001,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or
                PendingIntent.FLAG_IMMUTABLE
        )

        val notification = Notification.Builder(
            applicationContext,
            PhoneCareNotifications.CHANNEL_ID
        )
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Check your phone storage")
            .setContentText(
                "Open PhoneCare to see how much storage space is available."
            )
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        val manager = applicationContext.getSystemService(
            Context.NOTIFICATION_SERVICE
        ) as NotificationManager

        manager.notify(1001, notification)

        return Result.success()
    }
}
