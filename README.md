# EventTix — Akıllı Etkinlik & Dijital Bilet Platformu

**Kocaeli Üniversitesi — Teknoloji Fakültesi — Bilişim Sistemleri Mühendisliği Bölümü**  
**TBL223 Mobil Uygulama Geliştirme Dersi Dönem Projesi**

EventTix; kullanıcıların yaklaşan konser, seminer, turnuva ve atölye etkinliklerini keşfedebildiği, konum bazlı mesafe ve canlı hava durumu verilerini görüntüleyebildiği, interaktif koltuk seçimiyle bilet satın alabildiği, QR kodlu dijital biniş kartı (boarding pass) ve PDF bilet oluşturabildiği; yöneticilerin ise etkinlik, kullanıcı, sipariş, giriş (check-in), analitik ve veritabanı yedekleme süreçlerini tek merkezden yönetebildiği **Kotlin + Firebase** tabanlı bir Android uygulamasıdır.

---

## Temel Özellikler

### Kullanıcı (User) Yetkileri ve Özellikleri
- **Kimlik Doğrulama & Profil Yönetimi:** Kayıt (ad-soyad, e-posta, şifre), giriş, ad-soyad güncelleme, şifre doğrulamalı e-posta değiştirme (`verifyBeforeUpdateEmail`), şifre değiştirme / e-posta ile şifre sıfırlama, hesabı pasifleştirme (`active = false`) ve koyu/aydınlık tema geçişi.
- **Etkinlik Keşfi & Akıllı Filtreleme:** Başlık araması, kategori filtreleri (*Seminer, Turnuva, Atölye, Konser*), favorilere ekleme, tarihe/fiyata/GPS mesafesine göre sıralama ve tam ekran **OpenStreetMap** harita görünümü.
- **Etkinlik Detayı:** Canlı hava durumu (**Open-Meteo API**), GPS ile anlık mesafe hesabı, interaktif konum haritası, 3 bilet katmanı (*Öğrenci, Standart, VIP*), canlı geri sayım sayacı, yerel bildirim hatırlatıcısı, doğrulanmış bilet sahiplerinin yorum & puanlama sistemi.
- **İnteraktif Koltuk Seçimi & Stok Bekleme Listesi (Waitlist):** `A1–A5` (VIP), `B1–C5` (Standart), `D1–D5` (Öğrenci) koltuk haritası; satılan koltukların kilitlenmesi; tükenen etkinliklerde bekleme listesine girme ve stok açıldığında otomatik bildirim alma.
- **Sepet, Kupon & EventTix Cüzdan:** Promosyon kuponları (`EVENTTIX20`, `KOCAELI50`, `OGRENCI10`), kayıt anında `1.500 ₺` demo cüzdan bakiyesi, cüzdana bakiye yükleme, **Cloud Firestore Transaction** ile atomik stok/koltuk/bakiye kilitleme.
- **Dijital Bilet (Boarding Pass):** Dinamik **QR kod** (`api.qrserver.com`), kısa bilet kodu (`EVT-XXXX`), Android yerleşik `PdfDocument` ile `Downloads` klasörüne **PDF bilet indirme**, kayıtlı e-posta ile **arkadaşına bilet devretme** ve etkinlik öncesi atomik **bilet iptal & cüzdan iadesi**.

### Yönetici (Admin) Yetkileri ve Özellikleri
- **Analitik Paneli:** **MPAndroidChart** ile kategori bazlı satış dağılımı (PieChart) ve gelir/sipariş analiz grafikleri (BarChart).
- **Etkinlik (Ürün) Yönetimi:** Yeni etkinlik ekleme, 3 katmanlı fiyat ve stok güncelleme, etkinlik silme, canlı önizlemeli **fotoğraf ekleme / güncelleme / silme**, satışa alma / satıştan kaldırma ve stok artışında bekleme listesindeki kullanıcılara otomatik bildirim gönderme.
- **Sipariş & Check-In Yönetimi:** Tüm siparişleri filtreleyerek görüntüleme, sipariş onaylama ve `EVT-XXXX` bilet koduyla etkinlik girişi (**Check-In**) doğrulama.
- **Kullanıcı Yönetimi:** Tüm kullanıcıları listeleme, bilgilerini (ad-soyad, e-posta, rol, bakiye, aktiflik) güncelleme, hesap dondurma/aktifleştirme ve hesap silme.
- **Admin Profili & Tek Tıkla Veritabanı Yedeği:** Yönetici profil görüntüleme/güncelleme/şifre sıfırlama ve tüm Cloud Firestore koleksiyonlarını (`users`, `events`, `orders`, `reviews`, `waitlist_notifications`) tek tıkla JSON formatında `Downloads` klasörüne dışa aktarma.

---

## Kullanılan Web API'ler ve Sensörler

| Entegrasyon | Tür | Kullanıldığı Ekranlar | Amaç |
|---|---|---|---|
| **Open-Meteo Weather API** (`api.open-meteo.com`) | REST Web API (Retrofit + Gson) | `EventDetailActivity` | Etkinlik koordinatına göre anlık sıcaklık, rüzgar ve hava durumu gösterimi |
| **OpenStreetMap Tile API** (`OSMDroid`) | Harita Web API | `EventDetailActivity`, `EventsMapActivity` | Etkinlik konum pinleri, kullanıcı konumu ve tam ekran etkileşimli harita |
| **QR Server API** (`api.qrserver.com`) | Web API (Coil) | `DigitalTicketActivity` | Her sipariş için benzersiz QR bilet görseli üretimi |
| **FusedLocationProviderClient (GPS)** | Donanım Sensörü | `EventsFragment`, `EventDetailActivity`, `EventsMapActivity` | Kullanıcının etkinlik mekanına uzaklığını hesaplama ve mesafeye göre sıralama |

---

## Uygulama Ekranları (14 Ekran)

1. `SplashActivity` — Animasyonlu açılış ekranı ve rol/aktiflik tabanlı otomatik yönlendirme
2. `LoginActivity` — E-posta/şifre girişi ve şifre sıfırlama
3. `RegisterActivity` — Yeni kullanıcı kaydı ve demo cüzdan tanımlama
4. `EventsFragment` — Arama, kategori filtresi, favoriler ve sıralama
5. `EventsMapActivity` — Tüm etkinliklerin canlı OpenStreetMap harita görünümü
6. `EventDetailActivity` — Hava durumu, GPS mesafesi, harita, bilet katmanı, koltuk seçimi, geri sayım, bekleme listesi ve yorumlar
7. `CartFragment` — Sepet yönetimi, promosyon kuponu ve ödeme yöntemi seçimi
8. `OrdersFragment` — Satın alınan biletler ve sipariş durumları
9. `DigitalTicketActivity` — QR kodlu dijital biniş kartı, PDF indirme, devir ve iptal/iade
10. `ProfileFragment` — Kullanıcı/Admin profil görüntüleme, ad-soyad/e-posta/şifre güncelleme, cüzdan, tema, hesap pasifleştirme ve admin JSON yedekleme
11. `AdminAnalyticsFragment` — MPAndroidChart gelir ve kategori grafikleri
12. `AdminEventsFragment` — Etkinlik ve afiş fotoğrafı CRUD + satış durumu kontrolü
13. `AdminOrdersFragment` — Sipariş onaylama ve `EVT-XXXX` Check-In doğrulama
14. `AdminUsersFragment` — Kullanıcı listeleme, düzenleme, aktif/pasif yapma ve silme

---

## Veritabanı Mimarisi (Cloud Firestore ERD)

```mermaid
erDiagram
    USERS ||--o{ ORDERS : "olusturur (userId)"
    USERS ||--o{ REVIEWS : "yazar (userId)"
    USERS ||--o{ WAITLIST_NOTIFICATIONS : "alir (userId)"
    EVENTS ||--o{ REVIEWS : "alir (eventId)"
    EVENTS ||--o{ ORDER_ITEMS : "icerir (eventId)"
    ORDERS ||--|{ ORDER_ITEMS : "barindirir (items[])"

    USERS {
        string uid PK
        string fullName
        string email
        string role
        boolean active
        long createdAt
        list favoriteEventIds
        double walletBalance
    }

    EVENTS {
        string eventId PK
        string title
        string description
        string category
        double price
        double studentPrice
        double vipPrice
        int stock
        int studentStock
        int standardStock
        int vipStock
        string imageUrl
        long eventDate
        string venueName
        double latitude
        double longitude
        boolean available
        list reservedSeats
        list waitlistUserIds
    }

    ORDERS {
        string orderId PK
        string userId FK
        string userEmail
        double totalAmount
        string status
        long orderDate
        string ticketCode
        string couponCode
        double discountAmount
        boolean checkedIn
        string transferredFromEmail
        string paymentMethod
        boolean refunded
    }

    ORDER_ITEMS {
        string eventId FK
        string title
        string category
        string tier
        double unitPrice
        int quantity
        list seats
        long eventDate
        string venueName
    }

    REVIEWS {
        string reviewId PK
        string eventId FK
        string userId FK
        string userName
        float rating
        string comment
        long createdAt
    }

    WAITLIST_NOTIFICATIONS {
        string notificationId PK
        string userId FK
        string eventId FK
        string eventTitle
        boolean delivered
        long createdAt
    }
```

---

## Kullanılan Teknolojiler ve Kütüphaneler

- **Dil & IDE:** Kotlin, Android Studio (AGP `9.4.1`, `minSdk = 24`, `targetSdk = 37`, Java 11)
- **Arayüz:** XML Layouts, ViewBinding, Material Components 3 (`com.google.android.material`), Light & Dark tema desteği
- **Backend & Veritabanı:** Firebase BOM `35.2.0` (`firebase-auth`, `firebase-firestore`)
- **Ağ & JSON:** Retrofit `3.0.0`, Gson Converter `3.0.0`
- **Görsel Yükleme:** Coil `2.7.0`
- **Konum (GPS):** Google Play Services Location `21.4.0`
- **Harita:** OSMDroid `6.1.20`
- **Grafikler:** MPAndroidChart `v3.1.0`

---

## Kurulum ve Çalıştırma

1. Depoyu klonlayın ve **Android Studio** ile açın.
2. Firebase Console üzerinden bir Android uygulaması (`com.eventtix.app`) oluşturup **Authentication (Email/Password)** ve **Cloud Firestore** servislerini etkinleştirin.
3. İndirdiğiniz `google-services.json` dosyasını `app/google-services.json` konumuna kopyalayın. *(Güvenlik gereği `google-services.json`, `local.properties` ve imzalama anahtarları `.gitignore` içindedir.)*
4. Uygulamayı ilk kez çalıştırdığınızda `EventSeeder` otomatik olarak 10 adet örnek etkinliği Firestore veritabanına yükler.
5. Yönetici panelini test etmek için kayıt olduğunuz kullanıcının Firestore `users/{uid}` belgesindeki `role` alanını `"admin"` olarak güncelleyebilirsiniz.

### Demo Promosyon Kuponları
- `EVENTTIX20` → %20 indirim
- `KOCAELI50` → 50 ₺ indirim
- `OGRENCI10` → %10 indirim

### Veritabanı Yedeği (JSON Export)
Admin hesabıyla giriş yapıp alt menüden **Profil → Firestore Yedeğini Dışa Aktar (JSON)** butonuna basarak tüm Cloud Firestore koleksiyonlarının güncel JSON yedeğini doğrudan cihazın `Downloads` klasörüne kaydedebilirsiniz.

---

## Güvenlik Yapılandırması
- `AndroidManifest.xml` içerisinde `android:allowBackup="false"` ve `android:usesCleartextTraffic="false"` ayarları aktiftir.
- Başlatıcı (`SplashActivity`) dışındaki tüm Activity ve BroadcastReceiver bileşenleri `android:exported="false"` olarak kilitlenmiştir.
- Kritik bilet satın alma, koltuk kilitleme, cüzdan bakiyesi düşme ve iade işlemleri **Cloud Firestore Transaction** ile atomik olarak yürütülür.
