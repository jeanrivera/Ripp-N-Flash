package com.otaripper.android

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

class JobForegroundService : Service() {
    companion object {
        private const val CHANNEL_ID = "otaripper_jobs"
        private const val CHANNEL_DONE_ID = "otaripper_extract_done"
        private const val NOTIF_ID = 4211
        private const val NOTIF_DONE_ID = 4212

        @Volatile
        private var instance: JobForegroundService? = null

        @Volatile
        private var notifTitle: String? = null

        @Volatile
        private var notifText: String? = null

        @Volatile
        private var notifPercent: Int = -1

        @Volatile
        private var lastPostAt: Long = 0L

        fun start(context: Context, title: String) {
            notifTitle = title
            notifText = context.getString(R.string.notification_working)
            notifPercent = -1
            lastPostAt = 0L
            try {
                val nm = context.getSystemService(NotificationManager::class.java)
                nm?.cancel(NOTIF_DONE_ID)
            } catch (_: Throwable) {
            }
            try {
                val i = Intent(context, JobForegroundService::class.java)
                i.putExtra("title", title)
                ContextCompat.startForegroundService(context, i)
            } catch (_: Throwable) {
            }
        }

        fun notifyExtractionSuccess(context: Context, title: String, text: String) {
            try {
                val nm = context.getSystemService(NotificationManager::class.java) ?: return
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nm.getNotificationChannel(CHANNEL_DONE_ID) == null) {
                    nm.createNotificationChannel(
                        NotificationChannel(
                            CHANNEL_DONE_ID,
                            context.getString(R.string.notification_channel_done),
                            NotificationManager.IMPORTANCE_DEFAULT
                        )
                    )
                }
                val intent = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
                var piFlags = PendingIntent.FLAG_UPDATE_CURRENT
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    piFlags = piFlags or PendingIntent.FLAG_IMMUTABLE
                }
                val pi = PendingIntent.getActivity(context, 9001, intent, piFlags)
                val notif = NotificationCompat.Builder(context, CHANNEL_DONE_ID)
                    .setContentTitle(title)
                    .setContentText(text)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                    .setSmallIcon(R.drawable.ic_stat_notify)
                    .setOngoing(false)
                    .setAutoCancel(true)
                    .setOnlyAlertOnce(false)
                    .setCategory(NotificationCompat.CATEGORY_STATUS)
                    .setContentIntent(pi)
                    .setShowWhen(true)
                    .build()
                nm.notify(NOTIF_DONE_ID, notif)
            } catch (_: Throwable) {
            }
        }

        fun update(context: Context, title: String, text: String, percent: Int? = null) {
            notifTitle = title
            notifText = text
            notifPercent = percent?.coerceIn(0, 100) ?: -1
            val svc = instance
            if (svc != null) {
                try {
                    svc.mainHandler.post { svc.postThrottled() }
                } catch (_: Throwable) {
                }
            }
        }

        fun stop(context: Context) {
            try {
                context.stopService(Intent(context, JobForegroundService::class.java))
            } catch (_: Throwable) {
            }
        }
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val postRunnable = Runnable { postNotificationNow() }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val title = intent?.getStringExtra("title")
        if (!title.isNullOrBlank()) notifTitle = title
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, getString(R.string.notification_channel), NotificationManager.IMPORTANCE_LOW)
            )
        }
        instance = this
        val notif = buildNotification()
        try {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } catch (_: Throwable) {
            // Foreground promotion failed. Stop instead of running
            // un-promoted: the system kills a service that never calls
            // startForeground after startForegroundService, and the old
            // untyped fallback throws again on API 34+.
            instance = null
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun buildNotification(): Notification {
        val title = notifTitle ?: getString(R.string.app_name)
        val text = notifText ?: getString(R.string.notification_working)
        val pct = notifPercent
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setSmallIcon(R.drawable.ic_stat_notify)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setShowWhen(false)
        if (pct in 0..100) {
            builder.setProgress(100, pct, false)
        } else {
            builder.setProgress(0, 0, true)
        }
        if (JobCancelReceiver.handler != null) {
            try {
                val cancelIntent = Intent(this, JobCancelReceiver::class.java).apply {
                    action = JobCancelReceiver.ACTION_CANCEL_JOB
                }
                var flags = PendingIntent.FLAG_UPDATE_CURRENT
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    flags = flags or PendingIntent.FLAG_IMMUTABLE
                }
                val cancelPi = PendingIntent.getBroadcast(this, 9002, cancelIntent, flags)
                builder.addAction(android.R.drawable.ic_menu_close_clear_cancel, getString(R.string.cancel), cancelPi)
            } catch (_: Throwable) {
            }
        }
        return builder.build()
    }

    private fun postThrottled() {
        val now = SystemClock.uptimeMillis()
        val elapsed = now - lastPostAt
        mainHandler.removeCallbacks(postRunnable)
        if (elapsed >= 350L) {
            postNotificationNow()
        } else {
            mainHandler.postDelayed(postRunnable, 350L - elapsed)
        }
    }

    private fun postNotificationNow() {
        if (instance !== this) return
        lastPostAt = SystemClock.uptimeMillis()
        val nm = getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, getString(R.string.notification_channel), NotificationManager.IMPORTANCE_LOW)
            )
        }
        nm.notify(NOTIF_ID, buildNotification())
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        mainHandler.removeCallbacks(postRunnable)
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }
}
