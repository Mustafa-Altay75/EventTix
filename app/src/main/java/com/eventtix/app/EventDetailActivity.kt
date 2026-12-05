package com.eventtix.app

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.content.res.Configuration as AndroidConfiguration
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.location.Location
import android.os.Build
import android.os.Bundle
import android.os.CountDownTimer
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.ImageViewCompat
import androidx.recyclerview.widget.LinearLayoutManager
import coil.load
import com.eventtix.app.adapter.ReviewAdapter
import com.eventtix.app.data.CartManager
import com.eventtix.app.databinding.ActivityEventDetailBinding
import com.eventtix.app.databinding.DialogSeatSelectionBinding
import com.eventtix.app.databinding.DialogWriteReviewBinding
import com.eventtix.app.model.Event
import com.eventtix.app.model.Order
import com.eventtix.app.model.Review
import com.eventtix.app.network.RetrofitClient
import com.eventtix.app.network.WeatherResponse
import com.eventtix.app.network.weatherCodeToTurkish
import com.eventtix.app.receiver.EventReminderReceiver
import com.eventtix.app.util.CountdownUtils
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.TilesOverlay
import retrofit2.Call
import retrofit2.Callback
import retrofit2.Response
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class EventDetailActivity : AppCompatActivity() {

    private lateinit var binding: ActivityEventDetailBinding
    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private lateinit var auth: FirebaseAuth
    private lateinit var db: FirebaseFirestore
    private lateinit var reviewAdapter: ReviewAdapter

    private var currentEvent: Event = Event()
    private var selectedTier: String = Event.TIER_STANDARD
    private var selectedQuantity: Int = 1
    private val selectedSeats = mutableListOf<String>()
    private var isUpdatingTierProgrammatically: Boolean = false
    private var isFavorite: Boolean = false
    private var hasVerifiedTicket: Boolean = false
    private var existingUserReview: Review? = null

    private var weatherCall: Call<WeatherResponse>? = null
    private var locationCancellationToken: CancellationTokenSource? = null
    private var eventListener: ListenerRegistration? = null
    private var reviewsListener: ListenerRegistration? = null
    private var favoriteListener: ListenerRegistration? = null
    private var eventMarker: Marker? = null
    private var countDownTimer: CountDownTimer? = null

    private val turkishLocale: Locale = Locale.forLanguageTag("tr-TR")
    private val dateFormatter = SimpleDateFormat("d MMMM yyyy • HH:mm", turkishLocale)

    private val locationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val fineGranted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true
        val coarseGranted = permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true

        if (fineGranted || coarseGranted) {
            fetchUserLocationAndCalculateDistance()
        } else {
            binding.tvDistance.text = "Mesafe hesabı için konum izni gerekli"
            binding.btnRefreshLocation.visibility = View.VISIBLE
        }
    }

    private var pendingWaitlistJoinAfterPermission: Boolean = false

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (pendingWaitlistJoinAfterPermission) {
            pendingWaitlistJoinAfterPermission = false
            joinOrLeaveWaitlist()
        } else if (granted) {
            scheduleEventReminder()
        } else {
            Toast.makeText(
                this,
                "Hatırlatıcı için bildirim izni gerekli.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // OSMDroid yapılandırması (haritanın boş çıkmaması için setContentView öncesinde)
        val osmConfig = Configuration.getInstance()
        osmConfig.load(this, getSharedPreferences("osmdroid_prefs", MODE_PRIVATE))
        osmConfig.userAgentValue = packageName
        val basePath = File(cacheDir, "osmdroid").apply { mkdirs() }
        osmConfig.osmdroidBasePath = basePath
        osmConfig.osmdroidTileCache = File(basePath, "tiles").apply { mkdirs() }

        enableEdgeToEdge()
        binding = ActivityEventDetailBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.detailRoot) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            WindowInsetsCompat.CONSUMED
        }

        auth = FirebaseAuth.getInstance()
        db = FirebaseFirestore.getInstance()
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)

        currentEvent = readEventFromIntent()
        if (currentEvent.eventId.isBlank()) {
            Toast.makeText(this, "Etkinlik bilgisi bulunamadı.", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        setupToolbar()
        setupTierSelection()
        setupSeatSelection()
        setupQuantityAndCartControls()
        setupLocationRefresh()
        setupEventMap()
        setupReminderAndFavorite()
        setupReviewsSection()

        bindEventDetails(currentEvent)
        updateEventMapMarker(currentEvent, animate = false)
        observeEventFromFirestore(currentEvent.eventId)
        observeFavoriteStatus(currentEvent.eventId)
        observeReviews(currentEvent.eventId)
        checkVerifiedTicketOwnership(currentEvent.eventId)

        checkLocationPermissionAndFetchDistance()
        fetchWeather(currentEvent.latitude, currentEvent.longitude)
    }

    private fun readEventFromIntent(): Event {
        return Event(
            eventId = intent.getStringExtra(EXTRA_EVENT_ID).orEmpty(),
            title = intent.getStringExtra(EXTRA_TITLE).orEmpty(),
            description = intent.getStringExtra(EXTRA_DESCRIPTION).orEmpty(),
            category = intent.getStringExtra(EXTRA_CATEGORY).orEmpty(),
            price = intent.getDoubleExtra(EXTRA_PRICE, 0.0),
            stock = intent.getIntExtra(EXTRA_STOCK, 0),
            imageUrl = intent.getStringExtra(EXTRA_IMAGE_URL).orEmpty(),
            eventDate = intent.getLongExtra(EXTRA_EVENT_DATE, 0L),
            venueName = intent.getStringExtra(EXTRA_VENUE_NAME).orEmpty(),
            latitude = intent.getDoubleExtra(EXTRA_LATITUDE, 40.7654),
            longitude = intent.getDoubleExtra(EXTRA_LONGITUDE, 29.9408),
            available = intent.getBooleanExtra(EXTRA_AVAILABLE, true),
            studentPrice = intent.getDoubleExtra(EXTRA_STUDENT_PRICE, -1.0),
            vipPrice = intent.getDoubleExtra(EXTRA_VIP_PRICE, -1.0),
            studentStock = intent.getIntExtra(EXTRA_STUDENT_STOCK, -1),
            standardStock = intent.getIntExtra(EXTRA_STANDARD_STOCK, -1),
            vipStock = intent.getIntExtra(EXTRA_VIP_STOCK, -1)
        )
    }

    private fun setupToolbar() {
        binding.toolbar.setNavigationOnClickListener {
            onBackPressedDispatcher.onBackPressed()
        }
    }

    private fun setupTierSelection() {
        binding.chipGroupTier.setOnCheckedStateChangeListener { _, checkedIds ->
            val newTier = when (checkedIds.firstOrNull()) {
                R.id.chipTierStudent -> Event.TIER_STUDENT
                R.id.chipTierVip -> Event.TIER_VIP
                else -> Event.TIER_STANDARD
            }
            selectedTier = newTier
            if (!isUpdatingTierProgrammatically) {
                if (selectedSeats.isNotEmpty()) {
                    selectedSeats.clear()
                    updateSelectedSeatsUi()
                }
                selectedQuantity = 1
            }
            bindTierPricingAndStock()
        }
    }

    private fun setupSeatSelection() {
        binding.btnSelectSeats.setOnClickListener {
            showSeatSelectionDialog()
        }
        updateSelectedSeatsUi()
    }

    private fun updateSelectedSeatsUi() {
        if (selectedSeats.isEmpty()) {
            val soldCount = currentEvent.reservedSeats.size
            binding.tvSelectedSeatsInfo.text = if (soldCount > 0) {
                "İsteğe bağlı koltuk seçin (Dolu: $soldCount / 20)"
            } else {
                "İsteğe bağlı koltuk seçin (A1–D5)"
            }
            binding.btnSelectSeats.text = "Koltuk Seç"
        } else {
            binding.tvSelectedSeatsInfo.text =
                "Seçili Koltuklar ($selectedTier): ${selectedSeats.joinToString(", ")}"
            binding.btnSelectSeats.text = "Değiştir (${selectedSeats.size})"
        }
    }

    private fun showSeatSelectionDialog() {
        val dialogBinding = DialogSeatSelectionBinding.inflate(layoutInflater)
        val soldSeats = (currentEvent.reservedSeats + CartManager.getSelectedSeatsInCart(currentEvent.eventId)).toSet()
        val tempSelected = selectedSeats.filter { it !in soldSeats }.toMutableList()
        var tempTier = if (tempSelected.isNotEmpty()) {
            Event.tierForSeat(tempSelected.first())
        } else {
            selectedTier
        }

        val seatViews = mutableMapOf<String, TextView>()
        val onSurfaceColor = MaterialColors.getColor(
            this,
            com.google.android.material.R.attr.colorOnSurface,
            Color.DKGRAY
        )
        val surfaceColor = MaterialColors.getColor(
            this,
            com.google.android.material.R.attr.colorSurface,
            Color.WHITE
        )
        val goldColor = Color.parseColor("#F5B400")
        val darkTextOnGold = Color.parseColor("#1F1A0D")
        val soldBgColor = Color.parseColor("#BDBDBD")
        val soldTextColor = Color.parseColor("#6E6E6E")
        val density = resources.displayMetrics.density

        fun styleSeatView(seatCode: String, tv: TextView) {
            val isSold = seatCode in soldSeats
            val isSelected = seatCode in tempSelected
            val isVipSeat = Event.tierForSeat(seatCode) == Event.TIER_VIP

            val bg = GradientDrawable().apply {
                cornerRadius = 10f * density
                when {
                    isSold -> {
                        setColor(soldBgColor)
                        setStroke((1 * density).toInt(), Color.parseColor("#9E9E9E"))
                    }
                    isSelected -> {
                        setColor(goldColor)
                        setStroke((2 * density).toInt(), Color.parseColor("#B58100"))
                    }
                    else -> {
                        setColor(surfaceColor)
                        val strokeColor = if (isVipSeat) goldColor else Color.parseColor("#8C8575")
                        setStroke((1.5f * density).toInt(), strokeColor)
                    }
                }
            }
            tv.background = bg
            tv.isEnabled = !isSold
            tv.setTextColor(
                when {
                    isSold -> soldTextColor
                    isSelected -> darkTextOnGold
                    else -> onSurfaceColor
                }
            )
        }

        fun updateSummary() {
            if (tempSelected.isEmpty()) {
                dialogBinding.tvSeatSelectionSummary.text = "Henüz koltuk seçilmedi • Boş bir koltuğa dokunun"
            } else {
                val unitPrice = currentEvent.priceForTier(tempTier)
                val total = unitPrice * tempSelected.size
                val priceLabel = if (total <= 0.0) {
                    "Ücretsiz"
                } else {
                    String.format(turkishLocale, "%.0f ₺", total)
                }
                dialogBinding.tvSeatSelectionSummary.text =
                    "Seçili ($tempTier): ${tempSelected.sorted().joinToString(", ")} • $priceLabel"
            }
            seatViews.forEach { (code, view) -> styleSeatView(code, view) }
        }

        val rowSpecs = listOf(
            Triple("A Sırası • VIP (${formatShortPrice(currentEvent.resolvedVipPrice())})", Event.VIP_SEATS, Event.TIER_VIP),
            Triple("B Sırası • Standart (${formatShortPrice(currentEvent.resolvedStandardPrice())})", Event.STANDARD_ROW_B, Event.TIER_STANDARD),
            Triple("C Sırası • Standart (${formatShortPrice(currentEvent.resolvedStandardPrice())})", Event.STANDARD_ROW_C, Event.TIER_STANDARD),
            Triple("D Sırası • Öğrenci (${formatShortPrice(currentEvent.resolvedStudentPrice())})", Event.STUDENT_SEATS, Event.TIER_STUDENT)
        )

        for ((label, seats, tier) in rowSpecs) {
            val rowTitle = TextView(this).apply {
                text = label
                textSize = 11f
                setTextColor(ContextCompat.getColor(this@EventDetailActivity, R.color.text_secondary))
                setPadding(0, (8 * density).toInt(), 0, (4 * density).toInt())
            }
            dialogBinding.layoutSeatRows.addView(rowTitle)

            val rowLayout = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
            }

            for (seatCode in seats) {
                val seatTv = TextView(this).apply {
                    text = seatCode
                    textSize = 13f
                    gravity = Gravity.CENTER
                    setTypeface(typeface, android.graphics.Typeface.BOLD)
                    layoutParams = LinearLayout.LayoutParams(
                        0,
                        (44 * density).toInt(),
                        1f
                    ).apply {
                        setMargins((4 * density).toInt(), 0, (4 * density).toInt(), 0)
                    }
                    setOnClickListener {
                        if (seatCode in tempSelected) {
                            tempSelected.remove(seatCode)
                        } else {
                            if (tempSelected.isNotEmpty() && tempTier != tier) {
                                tempSelected.clear()
                                Toast.makeText(
                                    this@EventDetailActivity,
                                    "$tier katmanına geçildi.",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                            tempTier = tier
                            val maxTierStock = currentEvent.stockForTier(tier)
                            if (tempSelected.size >= maxTierStock) {
                                Toast.makeText(
                                    this@EventDetailActivity,
                                    "$tier katmanında kalan kontenjan: $maxTierStock",
                                    Toast.LENGTH_SHORT
                                ).show()
                                return@setOnClickListener
                            }
                            tempSelected.add(seatCode)
                        }
                        updateSummary()
                    }
                }
                seatViews[seatCode] = seatTv
                rowLayout.addView(seatTv)
            }
            dialogBinding.layoutSeatRows.addView(rowLayout)
        }

        updateSummary()

        MaterialAlertDialogBuilder(this)
            .setTitle("Koltuk Seçimi")
            .setView(dialogBinding.root)
            .setNeutralButton("Temizle") { _, _ ->
                selectedSeats.clear()
                selectedQuantity = 1
                updateSelectedSeatsUi()
                bindTierPricingAndStock()
            }
            .setNegativeButton("Vazgeç", null)
            .setPositiveButton("Seçimi Onayla") { _, _ ->
                selectedSeats.clear()
                selectedSeats.addAll(tempSelected.sorted())
                if (selectedSeats.isNotEmpty()) {
                    isUpdatingTierProgrammatically = true
                    selectedTier = tempTier
                    when (tempTier) {
                        Event.TIER_VIP -> binding.chipTierVip.isChecked = true
                        Event.TIER_STUDENT -> binding.chipTierStudent.isChecked = true
                        else -> binding.chipTierStandard.isChecked = true
                    }
                    selectedQuantity = selectedSeats.size
                    isUpdatingTierProgrammatically = false
                }
                updateSelectedSeatsUi()
                bindTierPricingAndStock()
            }
            .show()
    }

    private fun bindEventDetails(event: Event) {
        binding.tvTitle.text = event.title
        binding.tvCategory.text = event.category
        binding.tvDescription.text = event.description
        binding.tvVenue.text = event.venueName
        binding.tvDate.text = if (event.eventDate > 0L) {
            dateFormatter.format(Date(event.eventDate))
        } else {
            "Tarih belirtilmedi"
        }

        binding.ivEventPoster.load(event.imageUrl.ifBlank { null }) {
            crossfade(true)
            placeholder(R.drawable.ic_event_placeholder)
            error(R.drawable.ic_event_placeholder)
            fallback(R.drawable.ic_event_placeholder)
        }

        val stuPrice = formatShortPrice(event.resolvedStudentPrice())
        val stdPrice = formatShortPrice(event.resolvedStandardPrice())
        val vipPrice = formatShortPrice(event.resolvedVipPrice())
        val stuStock = event.stockForTier(Event.TIER_STUDENT)
        val stdStock = event.stockForTier(Event.TIER_STANDARD)
        val vipStock = event.stockForTier(Event.TIER_VIP)

        binding.chipTierStudent.text = "Öğrenci ($stuPrice)"
        binding.chipTierStandard.text = "Standart ($stdPrice)"
        binding.chipTierVip.text = "VIP ($vipPrice)"

        binding.tvTierSummary.text =
            "Kontenjanlar • Öğrenci: $stuStock • Standart: $stdStock • VIP: $vipStock"

        // Satılmış koltuklar güncellendiyse seçili listeden çakışanları temizle
        if (selectedSeats.any { it in event.reservedSeats }) {
            selectedSeats.removeAll(event.reservedSeats.toSet())
        }
        updateSelectedSeatsUi()
        startEventCountdown(event.eventDate)
        bindTierPricingAndStock()
    }

    private fun startEventCountdown(eventDateMillis: Long) {
        countDownTimer?.cancel()
        val remaining = eventDateMillis - System.currentTimeMillis()
        if (remaining <= 0L) {
            binding.tvDetailCountdown.text = CountdownUtils.formatRemainingTime(0L)
            return
        }
        binding.tvDetailCountdown.text = CountdownUtils.formatRemainingTime(remaining)
        countDownTimer = object : CountDownTimer(remaining, 1000L) {
            override fun onTick(millisUntilFinished: Long) {
                binding.tvDetailCountdown.text = CountdownUtils.formatRemainingTime(millisUntilFinished)
            }

            override fun onFinish() {
                binding.tvDetailCountdown.text = CountdownUtils.formatRemainingTime(0L)
            }
        }.start()
    }

    private fun bindTierPricingAndStock() {
        val tierPrice = currentEvent.priceForTier(selectedTier)
        val tierStock = currentEvent.stockForTier(selectedTier)

        binding.tvPrice.text = if (tierPrice <= 0.0) {
            "Ücretsiz ($selectedTier)"
        } else {
            String.format(turkishLocale, "%.2f ₺ • %s", tierPrice, selectedTier)
        }

        when {
            tierStock <= 0 -> {
                binding.tvStock.text = "$selectedTier Tükendi"
                binding.tvStock.setTextColor(ContextCompat.getColor(this, R.color.stock_empty))
            }
            tierStock <= 10 -> {
                binding.tvStock.text = "$selectedTier Son $tierStock bilet"
                binding.tvStock.setTextColor(ContextCompat.getColor(this, R.color.stock_low))
            }
            else -> {
                binding.tvStock.text = "$selectedTier Kontenjan: $tierStock"
                binding.tvStock.setTextColor(ContextCompat.getColor(this, R.color.stock_available))
            }
        }

        if (tierStock > 0 && selectedQuantity > tierStock) {
            selectedQuantity = tierStock
        }
        updateQuantityUi()
    }

    private fun formatShortPrice(price: Double): String {
        return if (price <= 0.0) "Ücretsiz" else String.format(turkishLocale, "%.0f₺", price)
    }

    private fun observeEventFromFirestore(eventId: String) {
        eventListener?.remove()
        eventListener = db.collection("events").document(eventId)
            .addSnapshotListener { doc, _ ->
                if (isFinishing || isDestroyed || doc == null || !doc.exists()) return@addSnapshotListener
                val updated = doc.toObject(Event::class.java)?.apply {
                    if (this.eventId.isBlank()) this.eventId = doc.id
                } ?: return@addSnapshotListener

                val coordinatesChanged =
                    updated.latitude != currentEvent.latitude || updated.longitude != currentEvent.longitude
                val venueChanged =
                    updated.venueName != currentEvent.venueName || updated.title != currentEvent.title

                currentEvent = updated
                bindEventDetails(currentEvent)

                if (coordinatesChanged || venueChanged) {
                    updateEventMapMarker(currentEvent, animate = false)
                }

                if (coordinatesChanged) {
                    fetchWeather(currentEvent.latitude, currentEvent.longitude)
                    if (hasLocationPermission()) {
                        fetchUserLocationAndCalculateDistance()
                    }
                }
            }
    }

    private fun setupQuantityAndCartControls() {
        binding.btnDecrease.setOnClickListener {
            if (selectedSeats.isNotEmpty()) {
                if (selectedSeats.size > 1) {
                    selectedSeats.removeAt(selectedSeats.lastIndex)
                    selectedQuantity = selectedSeats.size
                    updateSelectedSeatsUi()
                    updateQuantityUi()
                }
            } else if (selectedQuantity > 1) {
                selectedQuantity--
                updateQuantityUi()
            }
        }

        binding.btnIncrease.setOnClickListener {
            if (selectedSeats.isNotEmpty()) {
                showSeatSelectionDialog()
                return@setOnClickListener
            }
            val tierStock = currentEvent.stockForTier(selectedTier)
            if (selectedQuantity < tierStock) {
                selectedQuantity++
                updateQuantityUi()
            } else {
                Toast.makeText(
                    this,
                    "$selectedTier katmanı kontenjan sınırına ulaştınız ($tierStock adet).",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }

        binding.btnAddToCart.setOnClickListener {
            val tierStock = currentEvent.stockForTier(selectedTier)
            if (tierStock <= 0 && currentEvent.available) {
                requestNotificationAndToggleWaitlist()
                return@setOnClickListener
            }

            val seatsToAdd = selectedSeats.toList()
            when (val result = CartManager.addToCart(currentEvent, selectedQuantity, selectedTier, seatsToAdd)) {
                is CartManager.AddResult.Success -> {
                    val seatNote = if (seatsToAdd.isNotEmpty()) {
                        " • Koltuk: ${seatsToAdd.joinToString(", ")}"
                    } else {
                        ""
                    }
                    Toast.makeText(
                        this,
                        "${currentEvent.title} ($selectedTier$seatNote) sepete eklendi.",
                        Toast.LENGTH_SHORT
                    ).show()
                    selectedSeats.clear()
                    selectedQuantity = 1
                    updateSelectedSeatsUi()
                    updateQuantityUi()
                }
                is CartManager.AddResult.OutOfStock -> {
                    Toast.makeText(
                        this,
                        "$selectedTier katmanı için bilet kalmamıştır.",
                        Toast.LENGTH_SHORT
                    ).show()
                }
                is CartManager.AddResult.ExceedsStock -> {
                    val message = if (result.remainingAddable <= 0) {
                        "$selectedTier katmanının kalan stokunun tamamı (${result.maxStock} adet) zaten sepetinizde."
                    } else {
                        "Sepetinizdeki $selectedTier biletleriyle birlikte en fazla ${result.remainingAddable} adet daha ekleyebilirsiniz."
                    }
                    Toast.makeText(this, message, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun updateQuantityUi() {
        val tierStock = currentEvent.stockForTier(selectedTier)
        val tierPrice = currentEvent.priceForTier(selectedTier)
        val hasStock = tierStock > 0 && currentEvent.available
        val currentUid = auth.currentUser?.uid
        val waitlistIndex = if (currentUid != null) {
            currentEvent.waitlistUserIds.indexOf(currentUid)
        } else {
            -1
        }

        binding.tvQuantity.text = if (hasStock) selectedQuantity.toString() else "0"
        binding.btnDecrease.isEnabled = hasStock && selectedQuantity > 1
        binding.btnIncrease.isEnabled = hasStock && selectedQuantity < tierStock

        if (!currentEvent.available) {
            binding.btnAddToCart.isEnabled = false
            binding.btnAddToCart.text = "Satış Dışı"
        } else if (!hasStock) {
            binding.btnAddToCart.isEnabled = true
            binding.btnAddToCart.text = if (waitlistIndex >= 0) {
                "Sıradasın (#${waitlistIndex + 1}) • Sıradan Çık"
            } else {
                "Sıraya Gir (Stok Gelince Haber Ver)"
            }
        } else {
            binding.btnAddToCart.isEnabled = true
            binding.btnAddToCart.text = if (tierPrice <= 0.0) {
                "Sepete Ekle ($selectedTier) • Ücretsiz"
            } else {
                val total = tierPrice * selectedQuantity
                String.format(turkishLocale, "Sepete Ekle (%s) • %.2f ₺", selectedTier, total)
            }
        }
    }

    private fun requestNotificationAndToggleWaitlist() {
        val uid = auth.currentUser?.uid
        if (uid == null) {
            Toast.makeText(this, "Sıraya girmek için oturum açın.", Toast.LENGTH_SHORT).show()
            return
        }

        val alreadyInWaitlist = uid in currentEvent.waitlistUserIds
        if (!alreadyInWaitlist && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                pendingWaitlistJoinAfterPermission = true
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                return
            }
        }
        joinOrLeaveWaitlist()
    }

    private fun joinOrLeaveWaitlist() {
        val uid = auth.currentUser?.uid ?: return
        val eventRef = db.collection("events").document(currentEvent.eventId)
        val alreadyInWaitlist = uid in currentEvent.waitlistUserIds

        val updateOp = if (alreadyInWaitlist) {
            FieldValue.arrayRemove(uid)
        } else {
            FieldValue.arrayUnion(uid)
        }

        eventRef.update("waitlistUserIds", updateOp)
            .addOnSuccessListener {
                if (isFinishing || isDestroyed) return@addOnSuccessListener
                if (alreadyInWaitlist) {
                    Toast.makeText(
                        this,
                        "Bekleme listesinden çıkıldı.",
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    val queuePos = currentEvent.waitlistUserIds.size + 1
                    Toast.makeText(
                        this,
                        "Bekleme listesine alındınız (Sıra #$queuePos)! Stok açılınca bildirim alacaksınız.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
            .addOnFailureListener { e ->
                if (!isFinishing && !isDestroyed) {
                    Toast.makeText(
                        this,
                        "Bekleme listesi güncellenemedi: ${e.localizedMessage}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
    }

    // --- Favoriler & Yerel Hatırlatıcı ---

    private fun setupReminderAndFavorite() {
        binding.btnDetailFavorite.setOnClickListener {
            toggleFavorite()
        }

        binding.btnRemindMe.setOnClickListener {
            requestNotificationAndScheduleReminder()
        }
    }

    private fun observeFavoriteStatus(eventId: String) {
        val uid = auth.currentUser?.uid ?: return
        favoriteListener?.remove()
        favoriteListener = db.collection("users").document(uid)
            .addSnapshotListener { snapshot, _ ->
                if (isFinishing || isDestroyed) return@addSnapshotListener
                val raw = snapshot?.get("favoriteEventIds") as? List<*>
                val favs = raw?.filterIsInstance<String>().orEmpty()
                isFavorite = favs.contains(eventId)
                updateFavoriteIcon()
            }
    }

    private fun updateFavoriteIcon() {
        if (isFavorite) {
            binding.btnDetailFavorite.setImageResource(R.drawable.ic_favorite)
            ImageViewCompat.setImageTintList(binding.btnDetailFavorite, null)
        } else {
            binding.btnDetailFavorite.setImageResource(R.drawable.ic_favorite_border)
            ImageViewCompat.setImageTintList(
                binding.btnDetailFavorite,
                ColorStateList.valueOf(ContextCompat.getColor(this, R.color.white))
            )
        }
    }

    private fun toggleFavorite() {
        val uid = auth.currentUser?.uid
        if (uid == null) {
            Toast.makeText(this, "Favori eklemek için giriş yapın.", Toast.LENGTH_SHORT).show()
            return
        }

        val value = if (isFavorite) {
            FieldValue.arrayRemove(currentEvent.eventId)
        } else {
            FieldValue.arrayUnion(currentEvent.eventId)
        }

        db.collection("users").document(uid)
            .update("favoriteEventIds", value)
            .addOnSuccessListener {
                val msg = if (isFavorite) "Favorilerden çıkarıldı." else "Favorilere eklendi."
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
            }
    }

    private fun requestNotificationAndScheduleReminder() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                return
            }
        }
        scheduleEventReminder()
    }

    private fun scheduleEventReminder() {
        EventReminderReceiver.scheduleDemoReminder(
            context = this,
            eventId = currentEvent.eventId,
            eventTitle = currentEvent.title,
            venueName = currentEvent.venueName,
            delayMillis = 10_000L
        )
        Toast.makeText(
            this,
            "Hatırlatıcı kuruldu! 10 saniye sonra bildirim çubuğuna bildirim düşecektir.",
            Toast.LENGTH_LONG
        ).show()
    }

    // --- Doğrulanmış Yorumlar ve Puanlama ---

    private fun setupReviewsSection() {
        reviewAdapter = ReviewAdapter()
        binding.rvReviews.apply {
            layoutManager = LinearLayoutManager(this@EventDetailActivity)
            adapter = reviewAdapter
        }

        binding.btnWriteReview.setOnClickListener {
            showWriteReviewDialog()
        }
    }

    private fun checkVerifiedTicketOwnership(eventId: String) {
        val uid = auth.currentUser?.uid ?: return
        db.collection("orders")
            .whereEqualTo("userId", uid)
            .get()
            .addOnSuccessListener { snapshot ->
                if (isFinishing || isDestroyed) return@addOnSuccessListener
                val ownsTicket = snapshot.documents.any { doc ->
                    val order = doc.toObject(Order::class.java)
                    order?.items?.any { it.eventId == eventId } == true
                }
                hasVerifiedTicket = ownsTicket
                updateReviewEligibilityUi()
            }
    }

    private fun updateReviewEligibilityUi() {
        if (hasVerifiedTicket) {
            binding.btnWriteReview.visibility = View.VISIBLE
            binding.btnWriteReview.text = if (existingUserReview != null) "Yorumumu Düzenle" else "Değerlendir"
            binding.tvReviewEligibilityHint.text =
                "Doğrulanmış bilet sahibisiniz. Etkinliği puanlayabilir ve yorum yazabilirsiniz."
            binding.tvReviewEligibilityHint.setTextColor(
                ContextCompat.getColor(this, R.color.status_approved)
            )
        } else {
            binding.btnWriteReview.visibility = View.GONE
            binding.tvReviewEligibilityHint.text =
                "Yalnızca bu etkinlik için bilet satın alan kullanıcılar puan ve yorum bırakabilir."
            binding.tvReviewEligibilityHint.setTextColor(
                ContextCompat.getColor(this, R.color.text_secondary)
            )
        }
    }

    private fun observeReviews(eventId: String) {
        val currentUid = auth.currentUser?.uid
        reviewsListener?.remove()
        reviewsListener = db.collection("events")
            .document(eventId)
            .collection("reviews")
            .addSnapshotListener { snapshots, _ ->
                if (isFinishing || isDestroyed) return@addSnapshotListener

                val reviews = snapshots?.documents
                    ?.mapNotNull { doc ->
                        doc.toObject(Review::class.java)?.apply {
                            if (reviewId.isBlank()) reviewId = doc.id
                        }
                    }
                    ?.sortedByDescending { it.createdAt }
                    ?: emptyList()

                existingUserReview = reviews.firstOrNull { it.userId == currentUid }
                updateReviewEligibilityUi()

                reviewAdapter.submitList(reviews)
                binding.tvNoReviews.visibility = if (reviews.isEmpty()) View.VISIBLE else View.GONE

                if (reviews.isEmpty()) {
                    binding.tvRatingSummary.text = "Henüz değerlendirme yok"
                } else {
                    val avg = reviews.map { it.rating.toDouble() }.average()
                    binding.tvRatingSummary.text = String.format(
                        turkishLocale,
                        "%.1f / 5 (%d doğrulanmış yorum)",
                        avg,
                        reviews.size
                    )
                }
            }
    }

    private fun showWriteReviewDialog() {
        val currentUser = auth.currentUser ?: return
        val dialogBinding = DialogWriteReviewBinding.inflate(layoutInflater)

        existingUserReview?.let { existing ->
            dialogBinding.ratingBar.rating = existing.rating
            dialogBinding.etReviewComment.setText(existing.comment)
        }

        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle(if (existingUserReview != null) "Yorumunu Güncelle" else "Etkinliği Değerlendir")
            .setView(dialogBinding.root)
            .setNegativeButton("Vazgeç", null)
            .setPositiveButton("Gönder", null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val rating = dialogBinding.ratingBar.rating.coerceIn(1f, 5f)
                val comment = dialogBinding.etReviewComment.text?.toString()?.trim().orEmpty()

                if (comment.length < 3) {
                    dialogBinding.etReviewComment.error = "Lütfen en az 3 karakterlik bir yorum yazın"
                    return@setOnClickListener
                }

                db.collection("users").document(currentUser.uid).get()
                    .addOnSuccessListener { userDoc ->
                        val fullName = userDoc.getString("fullName")
                            ?.takeIf { it.isNotBlank() }
                            ?: currentUser.email.orEmpty().substringBefore("@")

                        val review = Review(
                            reviewId = currentUser.uid,
                            eventId = currentEvent.eventId,
                            userId = currentUser.uid,
                            userName = fullName,
                            rating = rating,
                            comment = comment,
                            createdAt = System.currentTimeMillis()
                        )

                        db.collection("events")
                            .document(currentEvent.eventId)
                            .collection("reviews")
                            .document(currentUser.uid)
                            .set(review)
                            .addOnSuccessListener {
                                Toast.makeText(
                                    this,
                                    "Doğrulanmış değerlendirmeniz kaydedildi!",
                                    Toast.LENGTH_SHORT
                                ).show()
                                dialog.dismiss()
                            }
                            .addOnFailureListener { e ->
                                Toast.makeText(
                                    this,
                                    "Yorum kaydedilemedi: ${e.localizedMessage}",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                    }
            }
        }

        dialog.show()
    }

    // --- GPS Mesafe & Open-Meteo Hava Durumu ---

    private fun setupLocationRefresh() {
        binding.btnRefreshLocation.setOnClickListener {
            checkLocationPermissionAndFetchDistance()
        }
    }

    private fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    private fun checkLocationPermissionAndFetchDistance() {
        if (hasLocationPermission()) {
            fetchUserLocationAndCalculateDistance()
        } else {
            binding.tvDistance.text = "Konum izni bekleniyor…"
            locationPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }

    @SuppressLint("MissingPermission")
    private fun fetchUserLocationAndCalculateDistance() {
        binding.tvDistance.text = getString(R.string.distance_loading)
        binding.btnRefreshLocation.visibility = View.GONE

        locationCancellationToken?.cancel()
        val tokenSource = CancellationTokenSource()
        locationCancellationToken = tokenSource

        fusedLocationClient.getCurrentLocation(
            Priority.PRIORITY_HIGH_ACCURACY,
            tokenSource.token
        ).addOnSuccessListener { location ->
            if (isFinishing || isDestroyed) return@addOnSuccessListener
            if (location != null) {
                displayDistance(location)
            } else {
                fusedLocationClient.lastLocation.addOnSuccessListener { lastLoc ->
                    if (isFinishing || isDestroyed) return@addOnSuccessListener
                    if (lastLoc != null) {
                        displayDistance(lastLoc)
                    } else {
                        binding.tvDistance.text = "Konum alınamadı (GPS açık olduğundan emin olun)"
                        binding.btnRefreshLocation.visibility = View.VISIBLE
                    }
                }
            }
        }.addOnFailureListener {
            if (isFinishing || isDestroyed) return@addOnFailureListener
            binding.tvDistance.text = "Konum servisine erişilemedi"
            binding.btnRefreshLocation.visibility = View.VISIBLE
        }
    }

    private fun displayDistance(userLocation: Location) {
        val results = FloatArray(1)
        Location.distanceBetween(
            userLocation.latitude,
            userLocation.longitude,
            currentEvent.latitude,
            currentEvent.longitude,
            results
        )
        val distanceMeters = results[0]
        val distanceKm = distanceMeters / 1000.0

        binding.tvDistance.text = if (distanceKm < 1.0) {
            String.format(turkishLocale, "%.2f km (%.0f m) uzaklıkta", distanceKm, distanceMeters)
        } else {
            String.format(turkishLocale, "%.1f km uzaklıkta", distanceKm)
        }
        binding.btnRefreshLocation.visibility = View.VISIBLE
    }

    private fun fetchWeather(latitude: Double, longitude: Double) {
        binding.pbWeather.visibility = View.VISIBLE
        binding.tvWeatherMain.text = getString(R.string.weather_loading)
        binding.tvWeatherDetails.visibility = View.GONE

        weatherCall?.cancel()
        weatherCall = RetrofitClient.weatherApi.getCurrentWeather(
            latitude = latitude,
            longitude = longitude,
            currentWeather = true
        )

        weatherCall?.enqueue(object : Callback<WeatherResponse> {
            override fun onResponse(
                call: Call<WeatherResponse>,
                response: Response<WeatherResponse>
            ) {
                if (isFinishing || isDestroyed) return
                binding.pbWeather.visibility = View.GONE

                val weather = response.body()?.currentWeather
                if (response.isSuccessful && weather != null) {
                    val condition = weatherCodeToTurkish(weather.weathercode)
                    binding.tvWeatherMain.text = String.format(
                        turkishLocale,
                        "%.1f °C • %s",
                        weather.temperature,
                        condition
                    )
                    binding.tvWeatherDetails.text = String.format(
                        turkishLocale,
                        "Rüzgar Hızı: %.1f km/s",
                        weather.windspeed
                    )
                    binding.tvWeatherDetails.visibility = View.VISIBLE
                } else {
                    binding.tvWeatherMain.text = "Hava durumu bilgisi alınamadı"
                }
            }

            override fun onFailure(call: Call<WeatherResponse>, t: Throwable) {
                if (call.isCanceled || isFinishing || isDestroyed) return
                binding.pbWeather.visibility = View.GONE
                binding.tvWeatherMain.text = "Hava durumu yüklenemedi (Bağlantı hatası)"
            }
        })
    }

    // --- Uygulama İçi OpenStreetMap (OSMDroid) Harita ---

    @SuppressLint("ClickableViewAccessibility")
    private fun setupEventMap() {
        binding.mapViewEvent.apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            minZoomLevel = 4.0
            maxZoomLevel = 19.0

            val isNightMode = (resources.configuration.uiMode and
                AndroidConfiguration.UI_MODE_NIGHT_MASK) == AndroidConfiguration.UI_MODE_NIGHT_YES
            if (isNightMode) {
                overlayManager.tilesOverlay.setColorFilter(TilesOverlay.INVERT_COLORS)
            }

            // ScrollView içinde haritayı sürüklerken dikey sayfa kaymasını engelle
            setOnTouchListener { v, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                        v.parent?.requestDisallowInterceptTouchEvent(true)
                        binding.scrollView.requestDisallowInterceptTouchEvent(true)
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        v.parent?.requestDisallowInterceptTouchEvent(false)
                        binding.scrollView.requestDisallowInterceptTouchEvent(false)
                    }
                }
                false
            }
        }

        binding.btnRecenterMap.setOnClickListener {
            updateEventMapMarker(currentEvent, animate = true)
            eventMarker?.showInfoWindow()
        }
    }

    private fun updateEventMapMarker(event: Event, animate: Boolean) {
        val point = GeoPoint(event.latitude, event.longitude)
        binding.tvMapVenueSubtitle.text = event.venueName

        eventMarker?.let { binding.mapViewEvent.overlays.remove(it) }

        val marker = Marker(binding.mapViewEvent).apply {
            position = point
            title = event.title
            snippet = event.venueName
            icon = ContextCompat.getDrawable(this@EventDetailActivity, R.drawable.ic_map_pin_event)
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
        }
        eventMarker = marker
        binding.mapViewEvent.overlays.add(marker)

        if (animate) {
            binding.mapViewEvent.controller.animateTo(point, 15.0, 450L)
        } else {
            binding.mapViewEvent.controller.setZoom(15.0)
            binding.mapViewEvent.controller.setCenter(point)
        }
        binding.mapViewEvent.invalidate()
    }

    override fun onResume() {
        super.onResume()
        binding.mapViewEvent.onResume()
    }

    override fun onPause() {
        super.onPause()
        binding.mapViewEvent.onPause()
    }

    override fun onDestroy() {
        super.onDestroy()
        countDownTimer?.cancel()
        weatherCall?.cancel()
        locationCancellationToken?.cancel()
        eventListener?.remove()
        reviewsListener?.remove()
        favoriteListener?.remove()
    }

    companion object {
        private const val EXTRA_EVENT_ID = "extra_event_id"
        private const val EXTRA_TITLE = "extra_title"
        private const val EXTRA_DESCRIPTION = "extra_description"
        private const val EXTRA_CATEGORY = "extra_category"
        private const val EXTRA_PRICE = "extra_price"
        private const val EXTRA_STOCK = "extra_stock"
        private const val EXTRA_IMAGE_URL = "extra_image_url"
        private const val EXTRA_EVENT_DATE = "extra_event_date"
        private const val EXTRA_VENUE_NAME = "extra_venue_name"
        private const val EXTRA_LATITUDE = "extra_latitude"
        private const val EXTRA_LONGITUDE = "extra_longitude"
        private const val EXTRA_AVAILABLE = "extra_available"
        private const val EXTRA_STUDENT_PRICE = "extra_student_price"
        private const val EXTRA_VIP_PRICE = "extra_vip_price"
        private const val EXTRA_STUDENT_STOCK = "extra_student_stock"
        private const val EXTRA_STANDARD_STOCK = "extra_standard_stock"
        private const val EXTRA_VIP_STOCK = "extra_vip_stock"

        fun createIntent(context: Context, event: Event): Intent {
            return Intent(context, EventDetailActivity::class.java).apply {
                putExtra(EXTRA_EVENT_ID, event.eventId)
                putExtra(EXTRA_TITLE, event.title)
                putExtra(EXTRA_DESCRIPTION, event.description)
                putExtra(EXTRA_CATEGORY, event.category)
                putExtra(EXTRA_PRICE, event.price)
                putExtra(EXTRA_STOCK, event.stock)
                putExtra(EXTRA_IMAGE_URL, event.imageUrl)
                putExtra(EXTRA_EVENT_DATE, event.eventDate)
                putExtra(EXTRA_VENUE_NAME, event.venueName)
                putExtra(EXTRA_LATITUDE, event.latitude)
                putExtra(EXTRA_LONGITUDE, event.longitude)
                putExtra(EXTRA_AVAILABLE, event.available)
                putExtra(EXTRA_STUDENT_PRICE, event.studentPrice)
                putExtra(EXTRA_VIP_PRICE, event.vipPrice)
                putExtra(EXTRA_STUDENT_STOCK, event.studentStock)
                putExtra(EXTRA_STANDARD_STOCK, event.standardStock)
                putExtra(EXTRA_VIP_STOCK, event.vipStock)
            }
        }
    }
}
