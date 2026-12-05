package com.eventtix.app

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.content.res.Configuration as AndroidConfiguration
import android.location.Location
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import coil.load
import com.eventtix.app.databinding.ActivityEventsMapBinding
import com.eventtix.app.model.Event
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.TilesOverlay
import java.io.File
import java.util.Locale

class EventsMapActivity : AppCompatActivity() {

    private lateinit var binding: ActivityEventsMapBinding
    private lateinit var db: FirebaseFirestore
    private lateinit var fusedLocationClient: FusedLocationProviderClient

    private var eventsListener: ListenerRegistration? = null
    private var locationCancellationToken: CancellationTokenSource? = null

    private val eventMarkers = mutableListOf<Marker>()
    private var activeEvents: List<Event> = emptyList()
    private var selectedEvent: Event? = null
    private var userMarker: Marker? = null
    private var userLocation: Location? = null
    private var hasFramedInitialCamera: Boolean = false

    private val turkishLocale: Locale = Locale.forLanguageTag("tr-TR")

    private val locationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val granted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            fetchUserLocation(centerOnUser = true)
        } else {
            Toast.makeText(
                this,
                "Konumunuzu haritada göstermek için konum izni gerekli.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // OSMDroid kullanıcı ajanı ve önbellek dizinini harita şişirilmeden önce ayarla
        val osmConfig = Configuration.getInstance()
        osmConfig.load(this, getSharedPreferences("osmdroid_prefs", MODE_PRIVATE))
        osmConfig.userAgentValue = packageName
        val basePath = File(cacheDir, "osmdroid").apply { mkdirs() }
        osmConfig.osmdroidBasePath = basePath
        osmConfig.osmdroidTileCache = File(basePath, "tiles").apply { mkdirs() }

        enableEdgeToEdge()
        binding = ActivityEventsMapBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.eventsMapRoot) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            WindowInsetsCompat.CONSUMED
        }

        db = FirebaseFirestore.getInstance()
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)

        setupToolbar()
        setupMap()
        setupBottomCardAndButtons()

        observeActiveEvents()
        if (hasLocationPermission()) {
            fetchUserLocation(centerOnUser = false)
        }
    }

    private fun setupToolbar() {
        binding.toolbarMap.setNavigationOnClickListener {
            onBackPressedDispatcher.onBackPressed()
        }
    }

    private fun setupMap() {
        binding.mapViewAll.apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            minZoomLevel = 4.0
            maxZoomLevel = 19.0

            val isNightMode = (resources.configuration.uiMode and
                AndroidConfiguration.UI_MODE_NIGHT_MASK) == AndroidConfiguration.UI_MODE_NIGHT_YES
            if (isNightMode) {
                overlayManager.tilesOverlay.setColorFilter(TilesOverlay.INVERT_COLORS)
            }

            // Varsayılan başlangıç merkezi: İzmit / Kocaeli
            controller.setZoom(11.5)
            controller.setCenter(GeoPoint(40.7654, 29.9408))

            // Haritanın boş bir yerine dokunulduğunda seçili alt kartı kapat
            val tapReceiver = object : MapEventsReceiver {
                override fun singleTapConfirmedHelper(p: GeoPoint?): Boolean {
                    hideSelectedEventCard()
                    return false
                }

                override fun longPressHelper(p: GeoPoint?): Boolean = false
            }
            overlays.add(0, MapEventsOverlay(tapReceiver))
        }
    }

    private fun setupBottomCardAndButtons() {
        binding.btnCloseCard.setOnClickListener {
            hideSelectedEventCard()
        }

        binding.btnGoToDetail.setOnClickListener {
            val event = selectedEvent ?: return@setOnClickListener
            startActivity(EventDetailActivity.createIntent(this, event))
        }

        binding.fabFitAll.setOnClickListener {
            fitAllMarkersInView(animate = true)
        }

        binding.fabMyLocation.setOnClickListener {
            if (hasLocationPermission()) {
                val loc = userLocation
                if (loc != null) {
                    binding.mapViewAll.controller.animateTo(
                        GeoPoint(loc.latitude, loc.longitude),
                        14.0,
                        450L
                    )
                }
                fetchUserLocation(centerOnUser = true)
            } else {
                locationPermissionLauncher.launch(
                    arrayOf(
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION
                    )
                )
            }
        }
    }

    private fun observeActiveEvents() {
        binding.progressBarMap.visibility = View.VISIBLE
        eventsListener?.remove()
        eventsListener = db.collection("events")
            .whereEqualTo("available", true)
            .addSnapshotListener { snapshots, error ->
                if (isFinishing || isDestroyed) return@addSnapshotListener
                binding.progressBarMap.visibility = View.GONE

                if (error != null) {
                    binding.tvMapStatusBadge.text = "Etkinlikler yüklenemedi"
                    Toast.makeText(
                        this,
                        "Harita verileri alınamadı: ${error.localizedMessage}",
                        Toast.LENGTH_LONG
                    ).show()
                    return@addSnapshotListener
                }

                activeEvents = snapshots?.documents
                    ?.mapNotNull { doc ->
                        doc.toObject(Event::class.java)?.apply {
                            if (eventId.isBlank()) eventId = doc.id
                        }
                    }
                    ?: emptyList()

                renderEventMarkers()

                binding.tvMapStatusBadge.text = if (activeEvents.isEmpty()) {
                    "Aktif etkinlik bulunamadı"
                } else {
                    "${activeEvents.size} aktif etkinlik • Pine dokunun"
                }

                if (!hasFramedInitialCamera && activeEvents.isNotEmpty()) {
                    hasFramedInitialCamera = true
                    binding.mapViewAll.post {
                        fitAllMarkersInView(animate = false)
                    }
                }

                // Seçili kart açıksa güncel veriyle tazele
                selectedEvent?.let { current ->
                    val refreshed = activeEvents.firstOrNull { it.eventId == current.eventId }
                    if (refreshed != null) {
                        showSelectedEventCard(refreshed)
                    } else {
                        hideSelectedEventCard()
                    }
                }
            }
    }

    private fun renderEventMarkers() {
        eventMarkers.forEach { marker ->
            binding.mapViewAll.overlays.remove(marker)
        }
        eventMarkers.clear()

        val pinIcon = ContextCompat.getDrawable(this, R.drawable.ic_map_pin_event)

        for (event in activeEvents) {
            val marker = Marker(binding.mapViewAll).apply {
                position = GeoPoint(event.latitude, event.longitude)
                title = event.title
                snippet = event.venueName
                icon = pinIcon
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                setOnMarkerClickListener { clickedMarker, _ ->
                    showSelectedEventCard(event)
                    binding.mapViewAll.controller.animateTo(clickedMarker.position, 14.5, 400L)
                    true
                }
            }
            eventMarkers.add(marker)
            binding.mapViewAll.overlays.add(marker)
        }

        // Kullanıcı mavi pinini üstte tut
        userMarker?.let { existingUser ->
            binding.mapViewAll.overlays.remove(existingUser)
            binding.mapViewAll.overlays.add(existingUser)
        }

        binding.mapViewAll.invalidate()
    }

    private fun showSelectedEventCard(event: Event) {
        selectedEvent = event
        binding.tvSelectedCategory.text = event.category
        binding.tvSelectedTitle.text = event.title

        val distanceSuffix = userLocation?.let { loc ->
            val results = FloatArray(1)
            Location.distanceBetween(loc.latitude, loc.longitude, event.latitude, event.longitude, results)
            val km = results[0] / 1000.0
            if (km < 1.0) {
                String.format(turkishLocale, " • %.0f m", results[0])
            } else {
                String.format(turkishLocale, " • %.1f km", km)
            }
        }.orEmpty()
        binding.tvSelectedVenue.text = "${event.venueName}$distanceSuffix"

        val studentPrice = event.resolvedStudentPrice()
        val standardPrice = event.resolvedStandardPrice()
        binding.tvSelectedPrice.text = when {
            standardPrice <= 0.0 && studentPrice <= 0.0 -> "Ücretsiz"
            studentPrice < standardPrice -> String.format(
                turkishLocale,
                "%.0f ₺'den başlayan • Standart: %.0f ₺",
                studentPrice,
                standardPrice
            )
            else -> String.format(turkishLocale, "%.2f ₺", standardPrice)
        }

        binding.ivSelectedPoster.load(event.imageUrl.ifBlank { null }) {
            crossfade(true)
            placeholder(R.drawable.ic_event_placeholder)
            error(R.drawable.ic_event_placeholder)
            fallback(R.drawable.ic_event_placeholder)
        }

        binding.cardSelectedEvent.visibility = View.VISIBLE
    }

    private fun hideSelectedEventCard() {
        selectedEvent = null
        binding.cardSelectedEvent.visibility = View.GONE
    }

    private fun fitAllMarkersInView(animate: Boolean) {
        if (activeEvents.isEmpty()) return

        if (activeEvents.size == 1) {
            val single = activeEvents.first()
            val point = GeoPoint(single.latitude, single.longitude)
            if (animate) {
                binding.mapViewAll.controller.animateTo(point, 14.5, 450L)
            } else {
                binding.mapViewAll.controller.setZoom(14.5)
                binding.mapViewAll.controller.setCenter(point)
            }
            return
        }

        val points = activeEvents.map { GeoPoint(it.latitude, it.longitude) }
        val minLat = points.minOf { it.latitude }
        val maxLat = points.maxOf { it.latitude }
        val minLon = points.minOf { it.longitude }
        val maxLon = points.maxOf { it.longitude }

        val latPad = ((maxLat - minLat) * 0.15).coerceAtLeast(0.02)
        val lonPad = ((maxLon - minLon) * 0.15).coerceAtLeast(0.02)

        val boundingBox = BoundingBox(
            (maxLat + latPad).coerceAtMost(85.0),
            (maxLon + lonPad).coerceAtMost(180.0),
            (minLat - latPad).coerceAtLeast(-85.0),
            (minLon - lonPad).coerceAtLeast(-180.0)
        )
        binding.mapViewAll.zoomToBoundingBox(boundingBox, animate, 80)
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

    @SuppressLint("MissingPermission")
    private fun fetchUserLocation(centerOnUser: Boolean) {
        locationCancellationToken?.cancel()
        val tokenSource = CancellationTokenSource()
        locationCancellationToken = tokenSource

        fusedLocationClient.getCurrentLocation(
            Priority.PRIORITY_HIGH_ACCURACY,
            tokenSource.token
        ).addOnSuccessListener { location ->
            if (isFinishing || isDestroyed) return@addOnSuccessListener
            if (location != null) {
                applyUserLocationMarker(location, centerOnUser)
            } else {
                fusedLocationClient.lastLocation.addOnSuccessListener { lastLoc ->
                    if (isFinishing || isDestroyed) return@addOnSuccessListener
                    if (lastLoc != null) {
                        applyUserLocationMarker(lastLoc, centerOnUser)
                    } else if (centerOnUser) {
                        Toast.makeText(
                            this,
                            "Konum alınamadı. Emülatör konum ayarını kontrol edin.",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
        }
    }

    private fun applyUserLocationMarker(location: Location, centerOnUser: Boolean) {
        userLocation = location
        val userPoint = GeoPoint(location.latitude, location.longitude)

        userMarker?.let { binding.mapViewAll.overlays.remove(it) }

        val marker = Marker(binding.mapViewAll).apply {
            position = userPoint
            title = "Konumunuz"
            snippet = "Mevcut GPS konumunuz"
            icon = ContextCompat.getDrawable(this@EventsMapActivity, R.drawable.ic_map_pin_user)
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
        }
        userMarker = marker
        binding.mapViewAll.overlays.add(marker)
        binding.mapViewAll.invalidate()

        if (centerOnUser) {
            binding.mapViewAll.controller.animateTo(userPoint, 14.0, 450L)
        }

        // Alt kart açıksa mesafeyi güncelle
        selectedEvent?.let { showSelectedEventCard(it) }
    }

    override fun onResume() {
        super.onResume()
        binding.mapViewAll.onResume()
    }

    override fun onPause() {
        super.onPause()
        binding.mapViewAll.onPause()
    }

    override fun onDestroy() {
        super.onDestroy()
        eventsListener?.remove()
        locationCancellationToken?.cancel()
    }
}
