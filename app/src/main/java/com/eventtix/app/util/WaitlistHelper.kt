package com.eventtix.app.util

import android.content.Context
import android.widget.Toast
import com.eventtix.app.model.Event
import com.eventtix.app.receiver.EventReminderReceiver
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration

object WaitlistHelper {

    private const val COLLECTION_WAITLIST_NOTIFICATIONS = "waitlist_notifications"

    /**
     * Bir etkinliğin stoğu yeniden açıldığında (Admin stok artırdığında veya bir bilet iptal edildiğinde)
     * bekleme listesindeki sıradaki kullanıcı(lar) için Firestore bildirim kaydı oluşturur ve sıradan düşer.
     */
    fun notifyNextWaitlistUsers(
        db: FirebaseFirestore,
        eventId: String,
        eventTitle: String,
        availableSlots: Int,
        waitlistUserIds: List<String>
    ) {
        if (availableSlots <= 0 || waitlistUserIds.isEmpty()) return

        val usersToNotify = waitlistUserIds.take(availableSlots.coerceAtLeast(1))
        val eventRef = db.collection("events").document(eventId)

        for (targetUid in usersToNotify) {
            val payload = hashMapOf(
                "userId" to targetUid,
                "eventId" to eventId,
                "eventTitle" to eventTitle,
                "message" to "$eventTitle için yeni bilet stoğu açıldı! Tükenmeden hemen biletinizi alabilirsiniz.",
                "read" to false,
                "createdAt" to System.currentTimeMillis()
            )
            db.collection(COLLECTION_WAITLIST_NOTIFICATIONS).add(payload)
            eventRef.update("waitlistUserIds", FieldValue.arrayRemove(targetUid))
        }
    }

    /**
     * Giriş yapmış kullanıcı için hem waitlist_notifications kayıtlarını hem de
     * sırada beklediği etkinliklerdeki stok açılışlarını gerçek zamanlı dinler.
     */
    fun observeForUser(
        context: Context,
        db: FirebaseFirestore,
        uid: String
    ): List<ListenerRegistration> {
        val appContext = context.applicationContext
        val registrations = mutableListOf<ListenerRegistration>()

        // 1) Doğrudan bu kullanıcı için oluşturulan stok açıldı bildirimlerini dinle
        val notifReg = db.collection(COLLECTION_WAITLIST_NOTIFICATIONS)
            .whereEqualTo("userId", uid)
            .whereEqualTo("read", false)
            .addSnapshotListener { snapshots, _ ->
                snapshots?.documents?.forEach { doc ->
                    val eventTitle = doc.getString("eventTitle").orEmpty().ifBlank { "EventTix Etkinliği" }
                    val message = doc.getString("message").orEmpty()
                        .ifBlank { "$eventTitle için yeni bilet stoğu açıldı!" }

                    EventReminderReceiver.showWaitlistNotification(
                        context = appContext,
                        notificationKey = doc.id,
                        eventTitle = eventTitle,
                        message = message
                    )
                    Toast.makeText(appContext, "Stok Açıldı: $eventTitle", Toast.LENGTH_LONG).show()
                    doc.reference.update("read", true)
                }
            }
        registrations.add(notifReg)

        // 2) Kullanıcının sırada beklediği bir etkinliğin stoğu doğrudan 0'dan >0'a çıkarsa anında yakala
        val eventWatchReg = db.collection("events")
            .whereArrayContains("waitlistUserIds", uid)
            .addSnapshotListener { snapshots, _ ->
                snapshots?.documents?.forEach { doc ->
                    val event = doc.toObject(Event::class.java)?.apply {
                        if (eventId.isBlank()) eventId = doc.id
                    } ?: return@forEach

                    if (event.available && event.totalEffectiveStock() > 0) {
                        val msg = "${event.title} için yeni kontenjan açıldı! Hemen biletinizi alabilirsiniz."
                        EventReminderReceiver.showWaitlistNotification(
                            context = appContext,
                            notificationKey = "${event.eventId}_${System.currentTimeMillis() / 10_000}",
                            eventTitle = event.title,
                            message = msg
                        )
                        Toast.makeText(appContext, "Stok Açıldı: ${event.title}", Toast.LENGTH_LONG).show()
                        doc.reference.update("waitlistUserIds", FieldValue.arrayRemove(uid))
                    }
                }
            }
        registrations.add(eventWatchReg)

        return registrations
    }
}
