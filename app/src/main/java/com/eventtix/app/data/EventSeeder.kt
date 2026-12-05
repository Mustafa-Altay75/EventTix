package com.eventtix.app.data

import com.eventtix.app.model.Event
import com.google.firebase.firestore.FirebaseFirestore
import java.util.concurrent.TimeUnit

object EventSeeder {

    private const val COLLECTION_EVENTS = "events"

    fun seedIfEmpty(
        db: FirebaseFirestore,
        onComplete: () -> Unit,
        onError: (Exception) -> Unit
    ) {
        db.collection(COLLECTION_EVENTS)
            .limit(1)
            .get()
            .addOnSuccessListener { snapshot ->
                if (!snapshot.isEmpty) {
                    onComplete()
                    return@addOnSuccessListener
                }

                val sampleEvents = createSampleEvents()
                val batch = db.batch()
                val collectionRef = db.collection(COLLECTION_EVENTS)

                sampleEvents.forEach { event ->
                    val docRef = collectionRef.document(event.eventId)
                    batch.set(docRef, event)
                }

                batch.commit()
                    .addOnSuccessListener { onComplete() }
                    .addOnFailureListener { e -> onError(e) }
            }
            .addOnFailureListener { e -> onError(e) }
    }

    private fun createSampleEvents(): List<Event> {
        val now = System.currentTimeMillis()
        fun daysFromNow(days: Long): Long = now + TimeUnit.DAYS.toMillis(days)

        return listOf(
            // Konser (3)
            Event(
                eventId = "seed_event_01",
                title = "Kocaeli Yaz Rock Festivali",
                description = "Marmara'nın en büyük açık hava rock buluşmasında sevilen yerli gruplar Seka Park sahnesinde buluşuyor.",
                category = "Konser",
                price = 450.0,
                stock = 120,
                imageUrl = "https://picsum.photos/seed/eventtix_rock_festival/800/450",
                eventDate = daysFromNow(5),
                venueName = "Seka Park Açıkhava Sahnesi, Kocaeli",
                latitude = 40.7589,
                longitude = 29.9082,
                available = true
            ),
            Event(
                eventId = "seed_event_02",
                title = "Boğazda Senfoni Gecesi",
                description = "İstanbul Filarmoni Orkestrası ile film müzikleri ve klasik eserlerden oluşan unutulmaz bir açık hava konseri.",
                category = "Konser",
                price = 750.0,
                stock = 65,
                imageUrl = "https://picsum.photos/seed/eventtix_symphony_night/800/450",
                eventDate = daysFromNow(12),
                venueName = "Harbiye Cemil Topuzlu Açıkhava Tiyatrosu, İstanbul",
                latitude = 41.0462,
                longitude = 28.9901,
                available = true
            ),
            Event(
                eventId = "seed_event_03",
                title = "Akustik Caz & Blues Akşamı",
                description = "Samimi atmosferde canlı caz performansları ve özel doğaçlama seanslarıyla keyifli bir akşam.",
                category = "Konser",
                price = 320.0,
                stock = 40,
                imageUrl = "https://picsum.photos/seed/eventtix_jazz_evening/800/450",
                eventDate = daysFromNow(18),
                venueName = "Kadıköy Sahne, İstanbul",
                latitude = 40.9897,
                longitude = 29.0258,
                available = true
            ),

            // Seminer (3)
            Event(
                eventId = "seed_event_04",
                title = "Yapay Zeka ve Mobil Geliştirme Zirvesi",
                description = "Android, Kotlin ve üretken yapay zeka alanındaki güncel mimarilerin sektör liderleri tarafından ele alındığı teknoloji semineri.",
                category = "Seminer",
                price = 150.0,
                stock = 200,
                imageUrl = "https://picsum.photos/seed/eventtix_ai_mobile_summit/800/450",
                eventDate = daysFromNow(3),
                venueName = "Kocaeli Kongre Merkezi, İzmit",
                latitude = 40.7615,
                longitude = 29.9197,
                available = true
            ),
            Event(
                eventId = "seed_event_05",
                title = "Siber Güvenlik ve Bulut Sistemleri Semineri",
                description = "Modern bulut altyapılarında güvenlik yaklaşımları, sıfır güven mimarisi ve canlı sızma testi demoları.",
                category = "Seminer",
                price = 0.0,
                stock = 150,
                imageUrl = "https://picsum.photos/seed/eventtix_cyber_security/800/450",
                eventDate = daysFromNow(9),
                venueName = "Bilişim Vadisi Konferans Salonu, Gebze",
                latitude = 40.7852,
                longitude = 29.5094,
                available = true
            ),
            Event(
                eventId = "seed_event_06",
                title = "Girişimcilik ve Ürün Yönetimi Forumu",
                description = "Fikirden küresel ürüne uzanan süreçte yatırım alma, büyüme stratejileri ve kullanıcı deneyimi oturumları.",
                category = "Seminer",
                price = 220.0,
                stock = 90,
                imageUrl = "https://picsum.photos/seed/eventtix_startup_forum/800/450",
                eventDate = daysFromNow(21),
                venueName = "Zorlu PSM Turkcell Sahnesi, İstanbul",
                latitude = 41.0669,
                longitude = 29.0173,
                available = true
            ),

            // Turnuva (2)
            Event(
                eventId = "seed_event_07",
                title = "Marmara E-Spor Valorant Şampiyonası",
                description = "Üniversite takımlarının kıyasıya mücadele edeceği büyük final etabı, canlı sunum ve ödül töreni.",
                category = "Turnuva",
                price = 180.0,
                stock = 85,
                imageUrl = "https://picsum.photos/seed/eventtix_esports_cup/800/450",
                eventDate = daysFromNow(7),
                venueName = "Volkswagen Arena, Maslak İstanbul",
                latitude = 41.1095,
                longitude = 29.0085,
                available = true
            ),
            Event(
                eventId = "seed_event_08",
                title = "Kocaeli Açık Satranç Turnuvası",
                description = "Her yaş kategorisinden sporcuların katılımına açık, ödüllü hızlı satranç turnuvası.",
                category = "Turnuva",
                price = 100.0,
                stock = 50,
                imageUrl = "https://picsum.photos/seed/eventtix_chess_open/800/450",
                eventDate = daysFromNow(14),
                venueName = "KOÜ Baki Komsuoğlu Kültür ve Kongre Merkezi, Kocaeli",
                latitude = 40.8222,
                longitude = 29.9217,
                available = true
            ),

            // Atölye (2)
            Event(
                eventId = "seed_event_09",
                title = "Uygulamalı UI/UX Tasarım Atölyesi",
                description = "Figma ile tasarım sistemi kurma, prototipleme ve kullanıcı testi süreçlerini kapsayan tam günlük uygulamalı atölye.",
                category = "Atölye",
                price = 280.0,
                stock = 30,
                imageUrl = "https://picsum.photos/seed/eventtix_uiux_workshop/800/450",
                eventDate = daysFromNow(10),
                venueName = "Kolektif House Levent, İstanbul",
                latitude = 41.0804,
                longitude = 29.0114,
                available = true
            ),
            Event(
                eventId = "seed_event_10",
                title = "Seramik ve El Sanatları Atölyesi",
                description = "Uzman eğitmenler eşliğinde çömlekçi çarkında kendi seramik kupanızı tasarlayıp şekillendirebileceğiniz yaratıcı atölye.",
                category = "Atölye",
                price = 390.0,
                stock = 18,
                imageUrl = "https://picsum.photos/seed/eventtix_ceramic_studio/800/450",
                eventDate = daysFromNow(16),
                venueName = "İzmit Sanat Sokağı Atölyesi, Kocaeli",
                latitude = 40.7667,
                longitude = 29.9293,
                available = true
            )
        )
    }
}
