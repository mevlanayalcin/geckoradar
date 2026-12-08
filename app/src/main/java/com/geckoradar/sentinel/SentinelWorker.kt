package com.geckoradar.sentinel

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.geckoradar.MainActivity
import com.geckoradar.R
import com.geckoradar.data.AlertEvaluation
import com.geckoradar.data.RadarRepository
import java.util.concurrent.TimeUnit

object SentinelNotifications {
    const val CHANNEL_ID = "geckoradar_sentinel_alerts"
    private const val WORK_NAME = "geckoradar_background_sentinel"

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "GeckoRadar Market & Rug Alerts",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "Real-time Solana price breakout and liquidity-drop push alerts powered by CoinGecko API."
                enableVibration(true)
            }
            manager.createNotificationChannel(channel)
        }
    }

    fun scheduleBackgroundSentinel(context: Context, intervalMinutes: Long = 15L) {
        ensureChannel(context)
        val safeMinutes = intervalMinutes.coerceAtLeast(15L)
        val request = PeriodicWorkRequestBuilder<SentinelWorker>(safeMinutes, TimeUnit.MINUTES)
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request,
        )
    }

    fun postAlertNotification(context: Context, eval: AlertEvaluation, notificationId: Int) {
        ensureChannel(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val deepLinkIntent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("geckoradar://token/${eval.mint}"),
            context,
            MainActivity::class.java,
        ).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }

        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            deepLinkIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(eval.title)
            .setContentText(eval.body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(eval.body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .addAction(0, "Open X-Ray & Sign", pendingIntent)
            .build()

        NotificationManagerCompat.from(context).notify(notificationId, notification)
    }
}

class SentinelWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val repo = RadarRepository(applicationContext)
        val rules = repo.getAlertRules()
        if (rules.isEmpty()) return Result.success()

        return try {
            val evaluations = repo.checkAlerts(rules)
            evaluations
                .filter { it.triggered }
                .forEachIndexed { idx, eval ->
                    SentinelNotifications.postAlertNotification(
                        applicationContext,
                        eval,
                        notificationId = 4100 + idx,
                    )
                }
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }
}
