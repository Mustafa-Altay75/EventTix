package com.eventtix.app.data

import com.eventtix.app.model.Event
import com.google.firebase.firestore.FirebaseFirestore
import java.util.concurrent.TimeUnit
import kotlin.math.round

object EventSeeder {

    private const val COLLECTION_EVENTS = "events"

    private val thematicImageUrls: Map<String, String> = mapOf(
        "seed_event_01" to "https://images.unsplash.com/photo-1470229722913-7c0e2dbbafd3?auto=format&fit=crop&w=900&q=80",
        "seed_event_02" to "https://images.unsplash.com/photo-1465847899084-d164df4dedc6?auto=format&fit=crop&w=900&q=80",
        "seed_event_03" to "https://images.unsplash.com/photo-1511192336575-5a79af67a629?auto=format&fit=crop&w=900&q=80",
        "seed_event_04" to "https://images.unsplash.com/photo-1540575467063-178a50c2df87?auto=format&fit=crop&w=900&q=80",
        "seed_event_05" to "https://images.unsplash.com/photo-1550751827-4bd374c3f58b?auto=format&fit=crop&w=900&q=80",
        "seed_event_06" to "https://images.unsplash.com/photo-1515187029135-18ee286d815b?auto=format&fit=crop&w=900&q=80",
        "seed_event_07" to "https://images.unsplash.com/photo-1542751371-adc38448a05e?auto=format&fit=crop&w=900&q=80",
        "seed_event_08" to "https://images.unsplash.com/photo-1529699211952-734e80c4d42b?auto=format&fit=crop&w=900&q=80",
        "seed_event_09" to "https://images.unsplash.com/photo-1581291518633-83b4ebd1d83e?auto=format&fit=crop&w=900&q=80",
        "seed_event_10" to "https://images.unsplash.com/photo-1565193566173-7a0ee3dbe261?auto=format&fit=crop&w=900&q=80"
    )

    fun seedIfEmpty(
        db: FirebaseFirestore,
        onComplete: () -> Unit,
        onError: (Exception) -> Unit
    ) {
        val collectionRef = db.collection(COLLECTION_EVENTS)
        collectionRef.get()
            .addOnSuccessListener { snapshot ->
                if (snapshot.isEmpty) {
                    val sampleEvents = createSampleEvents()
                    val batch = db.batch()
                    sampleEvents.forEach { event ->
                        val docRef = collectionRef.document(event.eventId)
                        batch.set(docRef, event)
                    }
                    batch.commit()
                        .addOnSuccessListener { onComplete() }
                        .addOnFailureListener { e -> onError(e) }
                    return@addOnSuccessListener
                }

                // Mevcut kayıtlarda eski görsel veya eksik katman stok/fiyatları varsa tek seferlik güncelle
                val migrationBatch = db.batch()
                var hasUpdates = false

                for (doc in snapshot.documents) {
                    val updates = mutableMapOf<String, Any>()

                    val targetUrl = thematicImageUrls[doc.id]
                    val currentUrl = doc.getString("imageUrl").orEmpty()
                    if (targetUrl != null && (currentUrl.contains("picsum.photos") || currentUrl.isBlank())) {
                        updates["imageUrl"] = targetUrl
                    }

                    val existingStudentStock = doc.getLong("studentStock")?.toInt()
                    if (existingStudentStock == null || existingStudentStock < 0) {
                        val totalStock = (doc.getLong("stock")?.toInt() ?: 0).coerceAtLeast(0)
                        val price = (doc.getDouble("price") ?: 0.0).coerceAtLeast(0.0)
                        val stuStock = (totalStock * 30) / 100
                        val vipStock = (totalStock * 20) / 100
                        val stdStock = (totalStock - stuStock - vipStock).coerceAtLeast(0)

                        updates["studentStock"] = stuStock
                        updates["standardStock"] = stdStock
                        updates["vipStock"] = vipStock
                        updates["studentPrice"] = if (price <= 0.0) 0.0 else round(price * 0.65)
                        updates["vipPrice"] = if (price <= 0.0) 0.0 else round(price * 1.60)
                    }

                    if (updates.isNotEmpty()) {
                        migrationBatch.update(doc.reference, updates)
                        hasUpdates = true
                    }
                }

                if (hasUpdates) {
                    migrationBatch.commit()
                        .addOnSuccessListener { onComplete() }
                        .addOnFailureListener { onComplete() }
                } else {
                    onComplete()
                }
            }
            .addOnFailureListener { e -> onError(e) }
    }

    private fun buildTieredEvent(
        eventId: String,
        title: String,
        description: String,
        category: String,
        standardPrice: Double,
        totalStock: Int,
        imageUrl: String,
        eventDate: Long,
        venueName: String,
        latitude: Double,
        longitude: Double
    ): Event {
        val stuStock = (totalStock * 30) / 100
        val vipStock = (totalStock * 20) / 100
        val stdStock = (totalStock - stuStock - vipStock).coerceAtLeast(0)
        val stuPrice = if (standardPrice <= 0.0) 0.0 else round(standardPrice * 0.65)
        val vipPrice = if (standardPrice <= 0.0) 0.0 else round(standardPrice * 1.60)

        return Event(
            eventId = eventId,
            title = title,
            description = description,
            category = category,
            price = standardPrice,
            stock = totalStock,
            imageUrl = imageUrl,
            eventDate = eventDate,
            venueName = venueName,
            latitude = latitude,
            longitude = longitude,
            available = true,
            studentPrice = stuPrice,
            vipPrice = vipPrice,
            studentStock = stuStock,
            standardStock = stdStock,
            vipStock = vipStock
        )
    }

    private fun createSampleEvents(): List<Event> {
        val now = System.currentTimeMillis()
        fun daysFromNow(days: Long): Long = now + TimeUnit.DAYS.toMillis(days)

        return listOf(
            buildTieredEvent(
                eventId = "seed_event_01",
                title = "Kocaeli Yaz Rock Festivali",
                description = "Marmara'nın en büyük açık hava rock buluşmasında sevilen yerli gruplar Seka Park sahnesinde buluşuyor.",
                category = "Konser",
                standardPrice = 450.0,
                totalStock = 120,
                imageUrl = thematicImageUrls.getValue("seed_event_01"),
                eventDate = daysFromNow(5),
                venueName = "Seka Park Açıkhava Sahnesi, Kocaeli",
                latitude = 40.7589,
                longitude = 29.9082
            ),
            buildTieredEvent(
                eventId = "seed_event_02",
                title = "Boğazda Senfoni Gecesi",
                description = "İstanbul Filarmoni Orkestrası ile film müzikleri ve klasik eserlerden oluşan unutulmaz bir açık hava konseri.",
                category = "Konser",
                standardPrice = 750.0,
                totalStock = 65,
                imageUrl = thematicImageUrls.getValue("seed_event_02"),
                eventDate = daysFromNow(12),
                venueName = "Harbiye Cemil Topuzlu Açıkhava Tiyatrosu, İstanbul",
                latitude = 41.0462,
                longitude = 28.9901
            ),
            buildTieredEvent(
                eventId = "seed_event_03",
                title = "Akustik Caz & Blues Akşamı",
                description = "Samimi atmosferde canlı caz performansları ve özel doğaçlama seanslarıyla keyifli bir akşam.",
                category = "Konser",
                standardPrice = 320.0,
                totalStock = 40,
                imageUrl = thematicImageUrls.getValue("seed_event_03"),
                eventDate = daysFromNow(18),
                venueName = "Kadıköy Sahne, İstanbul",
                latitude = 40.9897,
                longitude = 29.0258
            ),
            buildTieredEvent(
                eventId = "seed_event_04",
                title = "Yapay Zeka ve Mobil Geliştirme Zirvesi",
                description = "Android, Kotlin ve üretken yapay zeka alanındaki güncel mimarilerin sektör liderleri tarafından ele alındığı teknoloji semineri.",
                category = "Seminer",
                standardPrice = 150.0,
                totalStock = 200,
                imageUrl = thematicImageUrls.getValue("seed_event_04"),
                eventDate = daysFromNow(3),
                venueName = "Kocaeli Kongre Merkezi, İzmit",
                latitude = 40.7615,
                longitude = 29.9197
            ),
            buildTieredEvent(
                eventId = "seed_event_05",
                title = "Siber Güvenlik ve Bulut Sistemleri Semineri",
                description = "Modern bulut altyapılarında güvenlik yaklaşımları, sıfır güven mimarisi ve canlı sızma testi demoları.",
                category = "Seminer",
                standardPrice = 0.0,
                totalStock = 150,
                imageUrl = thematicImageUrls.getValue("seed_event_05"),
                eventDate = daysFromNow(9),
                venueName = "Bilişim Vadisi Konferans Salonu, Gebze",
                latitude = 40.7852,
                longitude = 29.5094
            ),
            buildTieredEvent(
                eventId = "seed_event_06",
                title = "Girişimcilik ve Ürün Yönetimi Forumu",
                description = "Fikirden küresel ürüne uzanan süreçte yatırım alma, büyüme stratejileri ve kullanıcı deneyimi oturumları.",
                category = "Seminer",
                standardPrice = 220.0,
                totalStock = 90,
                imageUrl = thematicImageUrls.getValue("seed_event_06"),
                eventDate = daysFromNow(21),
                venueName = "Zorlu PSM Turkcell Sahnesi, İstanbul",
                latitude = 41.0669,
                longitude = 29.0173
            ),
            buildTieredEvent(
                eventId = "seed_event_07",
                title = "Marmara E-Spor Valorant Şampiyonası",
                description = "Üniversite takımlarının kıyasıya mücadele edeceği büyük final etabı, canlı sunum ve ödül töreni.",
                category = "Turnuva",
                standardPrice = 180.0,
                totalStock = 85,
                imageUrl = thematicImageUrls.getValue("seed_event_07"),
                eventDate = daysFromNow(7),
                venueName = "Volkswagen Arena, Maslak İstanbul",
                latitude = 41.1095,
                longitude = 29.0085
            ),
            buildTieredEvent(
                eventId = "seed_event_08",
                title = "Kocaeli Açık Satranç Turnuvası",
                description = "Her yaş kategorisinden sporcuların katılımına açık, ödüllü hızlı satranç turnuvası.",
                category = "Turnuva",
                standardPrice = 100.0,
                totalStock = 50,
                imageUrl = thematicImageUrls.getValue("seed_event_08"),
                eventDate = daysFromNow(14),
                venueName = "KOÜ Baki Komsuoğlu Kültür ve Kongre Merkezi, Kocaeli",
                latitude = 40.8222,
                longitude = 29.9217
            ),
            buildTieredEvent(
                eventId = "seed_event_09",
                title = "Uygulamalı UI/UX Tasarım Atölyesi",
                description = "Figma ile tasarım sistemi kurma, prototipleme ve kullanıcı testi süreçlerini kapsayan tam günlük uygulamalı atölye.",
                category = "Atölye",
                standardPrice = 280.0,
                totalStock = 30,
                imageUrl = thematicImageUrls.getValue("seed_event_09"),
                eventDate = daysFromNow(10),
                venueName = "Kolektif House Levent, İstanbul",
                latitude = 41.0804,
                longitude = 29.0114
            ),
            buildTieredEvent(
                eventId = "seed_event_10",
                title = "Seramik ve El Sanatları Atölyesi",
                description = "Uzman eğitmenler eşliğinde çömlekçi çarkında kendi seramik kupanızı tasarlayıp şekillendirebileceğiniz yaratıcı atölye.",
                category = "Atölye",
                standardPrice = 390.0,
                totalStock = 18,
                imageUrl = thematicImageUrls.getValue("seed_event_10"),
                eventDate = daysFromNow(16),
                venueName = "İzmit Sanat Sokağı Atölyesi, Kocaeli",
                latitude = 40.7667,
                longitude = 29.9293
            )
        )
    }
}
