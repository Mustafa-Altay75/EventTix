package com.eventtix.app

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CountDownTimer
import android.os.Environment
import android.provider.MediaStore
import android.text.InputType
import android.util.Patterns
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import coil.load
import com.eventtix.app.databinding.ActivityDigitalTicketBinding
import com.eventtix.app.model.Event
import com.eventtix.app.model.Order
import com.eventtix.app.model.User
import com.eventtix.app.util.CountdownUtils
import com.eventtix.app.util.WaitlistHelper
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class DigitalTicketActivity : AppCompatActivity() {

    private lateinit var binding: ActivityDigitalTicketBinding
    private lateinit var auth: FirebaseAuth
    private lateinit var db: FirebaseFirestore

    private var orderId: String = ""
    private var currentOrder: Order? = null
    private var resolvedEventDate: Long = 0L
    private var resolvedVenueName: String = ""
    private var loadedQrBitmap: Bitmap? = null

    private var orderListener: ListenerRegistration? = null
    private var countDownTimer: CountDownTimer? = null

    private val turkishLocale: Locale = Locale.forLanguageTag("tr-TR")
    private val dateFormatter = SimpleDateFormat("d MMMM yyyy • HH:mm", turkishLocale)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityDigitalTicketBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.digitalTicketRoot) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            WindowInsetsCompat.CONSUMED
        }

        auth = FirebaseAuth.getInstance()
        db = FirebaseFirestore.getInstance()

        orderId = intent.getStringExtra(EXTRA_ORDER_ID).orEmpty()
        if (orderId.isBlank()) {
            Toast.makeText(this, "Bilet bilgisi bulunamadı.", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        binding.toolbarTicket.setNavigationOnClickListener {
            onBackPressedDispatcher.onBackPressed()
        }

        binding.btnDownloadPdf.setOnClickListener {
            exportTicketAsPdf()
        }

        binding.btnTransferTicket.setOnClickListener {
            showTransferTicketDialog()
        }

        binding.btnCancelTicket.setOnClickListener {
            showCancelAndRefundDialog()
        }

        observeOrder()
    }

    private fun observeOrder() {
        binding.progressBarTicket.visibility = View.VISIBLE
        orderListener?.remove()
        orderListener = db.collection("orders").document(orderId)
            .addSnapshotListener { doc, error ->
                if (isFinishing || isDestroyed) return@addSnapshotListener
                binding.progressBarTicket.visibility = View.GONE

                if (error != null || doc == null || !doc.exists()) {
                    Toast.makeText(this, "Bilet yüklenemedi.", Toast.LENGTH_LONG).show()
                    finish()
                    return@addSnapshotListener
                }

                val order = doc.toObject(Order::class.java)?.apply {
                    if (this.orderId.isBlank()) this.orderId = doc.id
                } ?: return@addSnapshotListener

                currentOrder = order
                bindTicketUi(order)
            }
    }

    private fun bindTicketUi(order: Order) {
        val primaryItem = order.items.firstOrNull()
        val shortCode = order.resolvedTicketCode()

        // Durum rozeti
        val isCancelled = order.status.equals("İptal Edildi", ignoreCase = true)
        val statusText = when {
            isCancelled -> "İptal Edildi"
            order.checkedIn -> "Giriş Yapıldı"
            else -> order.status
        }
        binding.tvTicketStatusBadge.text = statusText
        val badgeColorRes = when {
            isCancelled -> R.color.stock_empty
            order.checkedIn -> R.color.status_approved
            order.status.equals("Onaylandı", ignoreCase = true) -> R.color.status_approved
            else -> R.color.status_pending
        }
        ViewCompat.setBackgroundTintList(
            binding.tvTicketStatusBadge,
            ColorStateList.valueOf(ContextCompat.getColor(this, badgeColorRes))
        )

        binding.tvTicketCategory.text = (primaryItem?.category?.ifBlank { "ETKİNLİK" } ?: "ETKİNLİK")
            .uppercase(turkishLocale)
        binding.tvTicketEventTitle.text = primaryItem?.title ?: "EventTix Dijital Bilet"

        val tiersText = order.items.map { it.tier }.distinct().joinToString(" / ").ifBlank { Event.TIER_STANDARD }
        binding.tvTicketTier.text = tiersText

        val allSeats = order.items.flatMap { it.seats }.distinct()
        binding.tvTicketSeats.text = if (allSeats.isNotEmpty()) {
            allSeats.joinToString(", ")
        } else {
            val totalQty = order.items.sumOf { it.quantity }
            "Serbest ($totalQty)"
        }

        binding.tvTicketPrice.text = if (order.totalAmount <= 0.0) {
            "Ücretsiz"
        } else {
            String.format(turkishLocale, "%.2f ₺", order.totalAmount)
        }

        val ownerText = buildString {
            append(order.userEmail.ifBlank { order.userId })
            if (order.transferredFromEmail.isNotBlank()) {
                append("\nDevreden: ${order.transferredFromEmail}")
            }
            if (order.couponCode.isNotBlank() && order.discountAmount > 0.0) {
                append(
                    String.format(
                        turkishLocale,
                        "\nKupon: %s (-%.2f ₺)",
                        order.couponCode,
                        order.discountAmount
                    )
                )
            }
        }
        binding.tvTicketOwner.text = ownerText

        if (order.items.size > 1) {
            binding.tvTicketExtraItems.visibility = View.VISIBLE
            binding.tvTicketExtraItems.text = order.items.joinToString("\n") { item ->
                val seatStr = if (item.seats.isNotEmpty()) " • Koltuk: ${item.seats.joinToString(",")}" else ""
                "• ${item.quantity}x ${item.title} [${item.tier}]$seatStr"
            }
        } else {
            binding.tvTicketExtraItems.visibility = View.GONE
        }

        binding.tvTicketShortCode.text = shortCode
        binding.tvTicketOrderRef.text = "Sipariş Ref: ${order.orderId.take(10).uppercase(Locale.ROOT)} • Girişte QR okutun"

        // Etkinlik tarih & mekan bilgisini çöz ve canlı geri sayımı başlat
        val itemDate = primaryItem?.eventDate ?: 0L
        val itemVenue = primaryItem?.venueName.orEmpty()
        if (itemDate > 0L) {
            resolvedEventDate = itemDate
            resolvedVenueName = itemVenue
            updateDateVenueAndCountdown()
        } else if (primaryItem != null && primaryItem.eventId.isNotBlank()) {
            db.collection("events").document(primaryItem.eventId).get()
                .addOnSuccessListener { eventDoc ->
                    if (isFinishing || isDestroyed) return@addOnSuccessListener
                    val ev = eventDoc.toObject(Event::class.java)
                    if (ev != null) {
                        resolvedEventDate = ev.eventDate
                        resolvedVenueName = ev.venueName
                        updateDateVenueAndCountdown()
                    }
                }
        } else {
            binding.tvTicketDateVenue.text = dateFormatter.format(Date(order.orderDate))
            binding.tvTicketCountdown.text = "Etkinlik tarihi bekleniyor"
        }

        // QR kodu yükle (içerikte hem kısa bilet kodu hem sipariş ID yer alır)
        val qrPayload = "$shortCode|${order.orderId}"
        val qrUrl = "https://api.qrserver.com/v1/create-qr-code/?size=320x320&data=${Uri.encode(qrPayload)}"
        binding.pbTicketQr.visibility = View.VISIBLE
        binding.ivTicketQrCode.load(qrUrl) {
            crossfade(true)
            allowHardware(false) // PDF çiziminde Bitmap okunabilsin
            listener(
                onSuccess = { _, result ->
                    binding.pbTicketQr.visibility = View.GONE
                    loadedQrBitmap = (result.drawable as? BitmapDrawable)?.bitmap
                },
                onError = { _, _ ->
                    binding.pbTicketQr.visibility = View.GONE
                }
            )
        }

        // Sadece mevcut bilet sahibi, iptal edilmemiş ve giriş yapılmamış biletlerde devir/iptal yapabilir
        val isOwner = auth.currentUser?.uid == order.userId
        val isActiveTicket = isOwner && !order.checkedIn && !isCancelled
        binding.btnTransferTicket.isEnabled = isActiveTicket
        binding.btnCancelTicket.visibility = if (isActiveTicket) View.VISIBLE else View.GONE
    }

    private fun updateDateVenueAndCountdown() {
        val dateText = if (resolvedEventDate > 0L) {
            dateFormatter.format(Date(resolvedEventDate))
        } else {
            "Tarih belirtilmedi"
        }
        binding.tvTicketDateVenue.text = if (resolvedVenueName.isNotBlank()) {
            "$dateText • $resolvedVenueName"
        } else {
            dateText
        }
        startCountdown(resolvedEventDate)
    }

    private fun startCountdown(targetMillis: Long) {
        countDownTimer?.cancel()
        val remaining = targetMillis - System.currentTimeMillis()
        if (remaining <= 0L) {
            binding.tvTicketCountdown.text = CountdownUtils.formatRemainingTime(0L)
            return
        }

        binding.tvTicketCountdown.text = CountdownUtils.formatRemainingTime(remaining)
        countDownTimer = object : CountDownTimer(remaining, 1000L) {
            override fun onTick(millisUntilFinished: Long) {
                binding.tvTicketCountdown.text = CountdownUtils.formatRemainingTime(millisUntilFinished)
            }

            override fun onFinish() {
                binding.tvTicketCountdown.text = CountdownUtils.formatRemainingTime(0L)
            }
        }.start()
    }

    // --- B) Yerleşik PdfDocument ile Downloads Klasörüne PDF Kaydetme ---

    private fun exportTicketAsPdf() {
        val order = currentOrder ?: return
        val primaryItem = order.items.firstOrNull()
        val shortCode = order.resolvedTicketCode()

        val pdfDocument = PdfDocument()
        val pageWidth = 595
        val pageHeight = 842
        val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 1).create()
        val page = pdfDocument.startPage(pageInfo)
        val canvas: Canvas = page.canvas

        // Arka plan
        canvas.drawColor(Color.parseColor("#FFFDF5"))

        val cardRect = RectF(42f, 48f, pageWidth - 42f, pageHeight - 64f)
        val cardBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        val cardBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F5B400")
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        canvas.drawRoundRect(cardRect, 24f, 24f, cardBgPaint)
        canvas.drawRoundRect(cardRect, 24f, 24f, cardBorderPaint)

        // Üst koyu marka başlığı
        val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#1D1912") }
        canvas.drawRoundRect(RectF(42f, 48f, pageWidth - 42f, 132f), 24f, 24f, headerPaint)
        canvas.drawRect(42f, 100f, pageWidth - 42f, 132f, headerPaint)

        val brandTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FFC436")
            textSize = 26f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText("EVENTTIX", 72f, 92f, brandTitlePaint)

        val brandSubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#DDD2B4")
            textSize = 11f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText("DIGITAL BOARDING PASS", 72f, 114f, brandSubPaint)

        val statusBadgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (order.status.equals("Onaylandı", ignoreCase = true) || order.checkedIn) {
                Color.parseColor("#2E7D32")
            } else {
                Color.parseColor("#F57C00")
            }
        }
        canvas.drawRoundRect(RectF(405f, 70f, 528f, 108f), 18f, 18f, statusBadgePaint)
        val statusTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 13f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText(
            if (order.checkedIn) "GİRİŞ YAPILDI" else order.status.uppercase(turkishLocale),
            466.5f,
            94f,
            statusTextPaint
        )

        // Sarı başlık bandı
        val goldBandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#F5B400") }
        canvas.drawRect(42f, 132f, pageWidth - 42f, 224f, goldBandPaint)

        val catPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#241900")
            textSize = 12f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText(
            (primaryItem?.category ?: "ETKİNLİK").uppercase(turkishLocale),
            72f,
            160f,
            catPaint
        )

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#16130C")
            textSize = 22f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val titleText = primaryItem?.title ?: "EventTix Dijital Bilet"
        canvas.drawText(titleText.take(36), 72f, 194f, titlePaint)

        // Detay bilgileri
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#757575")
            textSize = 11f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1F1B12")
            textSize = 15f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        var y = 264f
        canvas.drawText("TARİH & SAAT", 72f, y, labelPaint)
        y += 22f
        val dateStr = if (resolvedEventDate > 0L) dateFormatter.format(Date(resolvedEventDate)) else dateFormatter.format(Date(order.orderDate))
        canvas.drawText(dateStr, 72f, y, valuePaint)

        y += 34f
        canvas.drawText("MEKAN", 72f, y, labelPaint)
        y += 22f
        canvas.drawText(resolvedVenueName.ifBlank { "EventTix Etkinlik Alanı" }.take(48), 72f, y, valuePaint)

        y += 38f
        canvas.drawText("KATMAN", 72f, y, labelPaint)
        canvas.drawText("KOLTUK", 230f, y, labelPaint)
        canvas.drawText("TOPLAM TUTAR", 390f, y, labelPaint)
        y += 22f
        val tierStr = order.items.map { it.tier }.distinct().joinToString("/")
        val seatsStr = order.items.flatMap { it.seats }.distinct().joinToString(", ").ifBlank { "Serbest" }
        val amountStr = if (order.totalAmount <= 0.0) "Ücretsiz" else String.format(turkishLocale, "%.2f TL", order.totalAmount)
        canvas.drawText(tierStr.take(18), 72f, y, valuePaint)
        canvas.drawText(seatsStr.take(18), 230f, y, valuePaint)
        canvas.drawText(amountStr, 390f, y, valuePaint)

        y += 38f
        canvas.drawText("BİLET SAHİBİ", 72f, y, labelPaint)
        y += 22f
        canvas.drawText(order.userEmail.ifBlank { order.userId }, 72f, y, valuePaint)

        // Kesikli çizgi
        y += 38f
        val dashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#BDBDBD")
            style = Paint.Style.STROKE
            strokeWidth = 2f
            pathEffect = DashPathEffect(floatArrayOf(12f, 8f), 0f)
        }
        canvas.drawLine(64f, y, pageWidth - 64f, y, dashPaint)

        // QR Kod & Kısa Kod
        y += 28f
        val qrSize = 180
        val qrLeft = (pageWidth - qrSize) / 2f
        val qrBitmap = loadedQrBitmap
        if (qrBitmap != null) {
            val scaled = Bitmap.createScaledBitmap(qrBitmap, qrSize, qrSize, false)
            canvas.drawBitmap(scaled, qrLeft, y, null)
        } else {
            val qrBoxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#E0E0E0")
                style = Paint.Style.STROKE
                strokeWidth = 2f
            }
            canvas.drawRect(qrLeft, y, qrLeft + qrSize, y + qrSize, qrBoxPaint)
            canvas.drawText("QR: $shortCode", pageWidth / 2f, y + qrSize / 2f, statusTextPaint.apply { color = Color.DKGRAY })
        }

        val codePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#B58100")
            textSize = 26f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText(shortCode, pageWidth / 2f, y + qrSize + 40f, codePaint)

        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#757575")
            textSize = 11f
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(
            "Sipariş Ref: ${order.orderId} • EventTix Dijital Bilet Sistemi",
            pageWidth / 2f,
            y + qrSize + 64f,
            footerPaint
        )

        pdfDocument.finishPage(page)

        val fileName = "EventTix_${shortCode}.pdf"
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                }
                val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                if (uri != null) {
                    contentResolver.openOutputStream(uri)?.use { out ->
                        pdfDocument.writeTo(out)
                    }
                    Toast.makeText(
                        this,
                        "Bilet PDF olarak Downloads klasörüne kaydedildi: $fileName",
                        Toast.LENGTH_LONG
                    ).show()
                } else {
                    Toast.makeText(this, "PDF dosyası oluşturulamadı.", Toast.LENGTH_LONG).show()
                }
            } else {
                val dir = getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: filesDir
                val file = File(dir, fileName)
                FileOutputStream(file).use { out ->
                    pdfDocument.writeTo(out)
                }
                Toast.makeText(
                    this,
                    "Bilet PDF kaydedildi: ${file.name}",
                    Toast.LENGTH_LONG
                ).show()
            }
        } catch (e: Exception) {
            Toast.makeText(this, "PDF kaydetme hatası: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
        } finally {
            pdfDocument.close()
        }
    }

    // --- C) Uygulama İçi Bilet Devretme (Transfer) ---

    private fun showTransferTicketDialog() {
        val order = currentOrder ?: return
        val currentEmail = auth.currentUser?.email.orEmpty()

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val padH = (20 * resources.displayMetrics.density).toInt()
            val padV = (10 * resources.displayMetrics.density).toInt()
            setPadding(padH, padV, padH, padV)
        }

        val etTargetEmail = EditText(this).apply {
            hint = "Arkadaşının kayıtlı e-posta adresi"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
        }
        container.addView(etTargetEmail)

        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle("Arkadaşına Bilet Devret")
            .setMessage(
                "Bilet kodu: ${order.resolvedTicketCode()}\n" +
                    "Onayladığında bilet anında arkadaşının hesabına aktarılır ve senin listenden çıkar."
            )
            .setView(container)
            .setNegativeButton("Vazgeç", null)
            .setPositiveButton("Devret", null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val targetEmail = etTargetEmail.text.toString().trim()
                if (!Patterns.EMAIL_ADDRESS.matcher(targetEmail).matches()) {
                    etTargetEmail.error = "Geçerli bir e-posta adresi girin"
                    return@setOnClickListener
                }
                if (targetEmail.equals(currentEmail, ignoreCase = true)) {
                    etTargetEmail.error = "Kendi hesabınıza devredemezsiniz"
                    return@setOnClickListener
                }

                performTicketTransfer(order, targetEmail, dialog)
            }
        }

        dialog.show()
    }

    private fun performTicketTransfer(order: Order, targetEmail: String, dialog: AlertDialog) {
        val positiveBtn = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
        positiveBtn.isEnabled = false

        db.collection("users")
            .get()
            .addOnSuccessListener { snapshot ->
                if (isFinishing || isDestroyed) return@addOnSuccessListener
                val matchedDoc = snapshot.documents.firstOrNull { doc ->
                    val email = doc.getString("email").orEmpty()
                    email.equals(targetEmail, ignoreCase = true)
                }

                val targetUser = matchedDoc?.toObject(User::class.java)
                val targetUid = matchedDoc?.id.orEmpty().ifBlank { targetUser?.uid.orEmpty() }

                if (targetUser == null || targetUid.isBlank()) {
                    positiveBtn.isEnabled = true
                    Toast.makeText(
                        this,
                        "Bu e-posta ile kayıtlı kullanıcı bulunamadı: $targetEmail",
                        Toast.LENGTH_LONG
                    ).show()
                    return@addOnSuccessListener
                }

                if (!targetUser.active) {
                    positiveBtn.isEnabled = true
                    Toast.makeText(
                        this,
                        "Hedef kullanıcı hesabı aktif değil.",
                        Toast.LENGTH_LONG
                    ).show()
                    return@addOnSuccessListener
                }

                val senderEmail = auth.currentUser?.email.orEmpty().ifBlank { order.userEmail }
                db.collection("orders").document(order.orderId)
                    .update(
                        mapOf(
                            "userId" to targetUid,
                            "userEmail" to targetUser.email,
                            "transferredFromEmail" to senderEmail
                        )
                    )
                    .addOnSuccessListener {
                        dialog.dismiss()
                        Toast.makeText(
                            this,
                            "Bilet başarıyla ${targetUser.fullName.ifBlank { targetUser.email }} hesabına devredildi!",
                            Toast.LENGTH_LONG
                        ).show()
                        finish()
                    }
                    .addOnFailureListener { e ->
                        positiveBtn.isEnabled = true
                        Toast.makeText(
                            this,
                            "Devir başarısız: ${e.localizedMessage}",
                            Toast.LENGTH_LONG
                        ).show()
                    }
            }
            .addOnFailureListener { e ->
                positiveBtn.isEnabled = true
                Toast.makeText(
                    this,
                    "Kullanıcı aranamadı: ${e.localizedMessage}",
                    Toast.LENGTH_LONG
                ).show()
            }
    }

    // --- Bilet İptal & EventTix Cüzdana Otomatik İade (Firestore Transaction) ---

    private fun showCancelAndRefundDialog() {
        val order = currentOrder ?: return
        if (order.status.equals("İptal Edildi", ignoreCase = true)) {
            Toast.makeText(this, "Bu bilet zaten iptal edilmiş.", Toast.LENGTH_SHORT).show()
            return
        }
        if (order.checkedIn) {
            Toast.makeText(this, "Giriş yapılmış bilet iptal edilemez.", Toast.LENGTH_LONG).show()
            return
        }
        if (resolvedEventDate > 0L && System.currentTimeMillis() >= resolvedEventDate) {
            Toast.makeText(
                this,
                "Etkinlik saati geçtiği için bilet iptal edilemez.",
                Toast.LENGTH_LONG
            ).show()
            return
        }

        val refundText = if (order.totalAmount > 0.0) {
            String.format(turkishLocale, "%.2f ₺ EventTix Cüzdanınıza anında iade edilecektir.", order.totalAmount)
        } else {
            "Koltuk ve kontenjan tekrar satışa açılacaktır."
        }

        MaterialAlertDialogBuilder(this)
            .setTitle("Bileti İptal Et ve İade Al")
            .setMessage(
                "${order.resolvedTicketCode()} kodlu biletinizi iptal etmek istediğinize emin misiniz?\n\n" +
                    "Onayladığınızda koltuk/stok atomik olarak geri açılır ve $refundText"
            )
            .setNegativeButton("Vazgeç", null)
            .setPositiveButton("İptal Et & İade Al") { _, _ ->
                performCancelAndRefund(order)
            }
            .show()
    }

    private fun performCancelAndRefund(order: Order) {
        val uid = auth.currentUser?.uid ?: return
        binding.btnCancelTicket.isEnabled = false
        binding.progressBarTicket.visibility = View.VISIBLE

        data class WaitlistCandidate(
            val eventId: String,
            val title: String,
            val releasedCount: Int,
            val waitlistUserIds: List<String>
        )

        db.runTransaction { transaction ->
            val orderRef = db.collection("orders").document(order.orderId)
            val orderSnap = transaction.get(orderRef)
            val latestOrder = orderSnap.toObject(Order::class.java)
                ?: throw FirebaseFirestoreException(
                    "Sipariş bulunamadı.",
                    FirebaseFirestoreException.Code.ABORTED
                )

            if (latestOrder.status.equals("İptal Edildi", ignoreCase = true)) {
                throw FirebaseFirestoreException(
                    "Bu bilet zaten iptal edilmiş.",
                    FirebaseFirestoreException.Code.ABORTED
                )
            }
            if (latestOrder.checkedIn) {
                throw FirebaseFirestoreException(
                    "Giriş yapılmış bilet iptal edilemez.",
                    FirebaseFirestoreException.Code.ABORTED
                )
            }
            if (latestOrder.userId != uid) {
                throw FirebaseFirestoreException(
                    "Yalnızca bilet sahibi iptal işlemi yapabilir.",
                    FirebaseFirestoreException.Code.ABORTED
                )
            }

            val userRef = db.collection("users").document(uid)
            val userSnap = transaction.get(userRef)
            val currentBalance = userSnap.getDouble("walletBalance") ?: User.DEFAULT_DEMO_BALANCE

            val itemsByEvent = latestOrder.items.groupBy { it.eventId }
            val pendingEventUpdates = mutableListOf<Pair<DocumentReference, Map<String, Any>>>()
            val waitlistCandidates = mutableListOf<WaitlistCandidate>()

            // 1) Etkinlikleri oku ve iptal edilen stok/koltukları hesapla
            for ((eventId, items) in itemsByEvent) {
                if (eventId.isBlank()) continue
                val eventRef = db.collection("events").document(eventId)
                val eventSnap = transaction.get(eventRef)
                val event = eventSnap.toObject(Event::class.java) ?: continue

                var stuStock = event.stockForTier(Event.TIER_STUDENT)
                var stdStock = event.stockForTier(Event.TIER_STANDARD)
                var vipStock = event.stockForTier(Event.TIER_VIP)
                val updatedReservedSeats = event.reservedSeats.toMutableSet()
                var releasedTotal = 0

                for (item in items) {
                    releasedTotal += item.quantity
                    updatedReservedSeats.removeAll(item.seats.toSet())
                    when (item.tier) {
                        Event.TIER_STUDENT -> stuStock += item.quantity
                        Event.TIER_VIP -> vipStock += item.quantity
                        else -> stdStock += item.quantity
                    }
                }

                val newTotalStock = stuStock + stdStock + vipStock
                pendingEventUpdates.add(
                    eventRef to mapOf(
                        "studentStock" to stuStock,
                        "standardStock" to stdStock,
                        "vipStock" to vipStock,
                        "stock" to newTotalStock,
                        "reservedSeats" to updatedReservedSeats.sorted()
                    )
                )

                if (releasedTotal > 0 && event.waitlistUserIds.isNotEmpty()) {
                    waitlistCandidates.add(
                        WaitlistCandidate(
                            eventId = eventId,
                            title = event.title,
                            releasedCount = releasedTotal,
                            waitlistUserIds = event.waitlistUserIds
                        )
                    )
                }
            }

            // 2) Tüm okumalar bittikten sonra stokları, koltukları, cüzdan iadesini ve siparişi yaz
            for ((eventRef, updates) in pendingEventUpdates) {
                transaction.update(eventRef, updates)
            }

            if (latestOrder.totalAmount > 0.0) {
                transaction.update(userRef, "walletBalance", currentBalance + latestOrder.totalAmount)
            }

            transaction.update(
                orderRef,
                mapOf(
                    "status" to "İptal Edildi",
                    "refunded" to true
                )
            )

            waitlistCandidates
        }.addOnSuccessListener { waitlistCandidates ->
            if (isFinishing || isDestroyed) return@addOnSuccessListener
            binding.progressBarTicket.visibility = View.GONE

            // İptal sonrası stoğu açılan etkinliklerde bekleme listesindeki kullanıcılara bildirim düşür
            waitlistCandidates.forEach { candidate ->
                WaitlistHelper.notifyNextWaitlistUsers(
                    db = db,
                    eventId = candidate.eventId,
                    eventTitle = candidate.title,
                    availableSlots = candidate.releasedCount,
                    waitlistUserIds = candidate.waitlistUserIds
                )
            }

            val refundMsg = if (order.totalAmount > 0.0) {
                String.format(
                    turkishLocale,
                    "Bilet iptal edildi! %.2f ₺ EventTix Cüzdanınıza iade edildi.",
                    order.totalAmount
                )
            } else {
                "Bilet iptal edildi ve kontenjan serbest bırakıldı."
            }
            Toast.makeText(this, refundMsg, Toast.LENGTH_LONG).show()
        }.addOnFailureListener { e ->
            if (isFinishing || isDestroyed) return@addOnFailureListener
            binding.progressBarTicket.visibility = View.GONE
            binding.btnCancelTicket.isEnabled = true
            Toast.makeText(
                this,
                "İptal işlemi başarısız: ${e.localizedMessage}",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        orderListener?.remove()
        countDownTimer?.cancel()
    }

    companion object {
        private const val EXTRA_ORDER_ID = "extra_order_id"

        fun createIntent(context: Context, orderId: String): Intent {
            return Intent(context, DigitalTicketActivity::class.java).apply {
                putExtra(EXTRA_ORDER_ID, orderId)
            }
        }
    }
}
