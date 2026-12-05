package com.eventtix.app.receiver

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.eventtix.app.MainActivity
import com.eventtix.app.R

class EventReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val title = intent.getStringExtra(EXTRA_EVENT_TITLE).orEmpty().ifBlank { "EventTix Etkinliği" }
        val venue = intent.getStringExtra(EXTRA_EVENT_VENUE).orEmpty()
        val eventId = intent.getStringExtra(EXTRA_EVENT_ID).orEmpty()
        showNotification(context, eventId, title, venue)
    }

    companion object {
        const val CHANNEL_ID = "eventtix_event_reminders"
        private const val CHANNEL_NAME = "Etkinlik Hatırlatıcıları"
        const val EXTRA_EVENT_ID = "extra_reminder_event_id"
        const val EXTRA_EVENT_TITLE = "extra_reminder_event_title"
        const val EXTRA_EVENT_VENUE = "extra_reminder_event_venue"

        private val mainHandler = Handler(Looper.getMainLooper())

        fun scheduleDemoReminder(
            context: Context,
            eventId: String,
            eventTitle: String,
            venueName: String,
            delayMillis: Long = 10_000L
        ) {
            val appContext = context.applicationContext
            ensureNotificationChannel(appContext)
            mainHandler.postDelayed({
                showNotification(
                    context = appContext,
                    eventId = eventId,
                    eventTitle = eventTitle,
                    venueName = venueName
                )
            }, delayMillis)
        }

        fun ensureNotificationChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                val existing = manager.getNotificationChannel(CHANNEL_ID)
                if (existing == null) {
                    val channel = NotificationChannel(
                        CHANNEL_ID,
                        CHANNEL_NAME,
                        NotificationManager.IMPORTANCE_HIGH
                    ).apply {
                        description = "Yaklaşan etkinlikler için yerel hatırlatma bildirimleri"
                        enableVibration(true)
                    }
                    manager.createNotificationChannel(channel)
                }
            }
        }

        fun showNotification(
            context: Context,
            eventId: String,
            eventTitle: String,
            venueName: String
        ) {
            ensureNotificationChannel(context)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val granted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
                if (!granted) return
            }

            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                eventId.hashCode(),
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val contentText = if (venueName.isNotBlank()) {
                "$eventTitle etkinliği yaklaşıyor! Mekan: $venueName"
            } else {
                "$eventTitle etkinliği yaklaşıyor! Biletinizi kontrol etmeyi unutmayın."
            }

            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_events)
                .setContentTitle("Etkinlik Hatırlatıcısı")
                .setContentText(contentText)
                .setStyle(NotificationCompat.BigTextStyle().bigText(contentText))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setDefaults(NotificationCompat.DEFAULT_ALL)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)
                .build()

            NotificationManagerCompat.from(context).notify(
                (eventId.hashCode() and 0x7fffffff),
                notification
            )
        }

        fun showWaitlistNotification(
            context: Context,
            notificationKey: String,
            eventTitle: String,
            message: String
        ) {
            ensureNotificationChannel(context)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val granted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
                if (!granted) return
            }

            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                notificationKey.hashCode(),
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notifications)
                .setContentTitle("Stok Açıldı: $eventTitle")
                .setContentText(message)
                .setStyle(NotificationCompat.BigTextStyle().bigText(message))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setDefaults(NotificationCompat.DEFAULT_ALL)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)
                .build()

            NotificationManagerCompat.from(context).notify(
                ("waitlist_$notificationKey".hashCode() and 0x7fffffff),
                notification
            )
        }
    }
}
