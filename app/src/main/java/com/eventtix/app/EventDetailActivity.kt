package com.eventtix.app

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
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
import com.eventtix.app.data.CartManager
import com.eventtix.app.databinding.ActivityEventDetailBinding
import com.eventtix.app.model.Event
import com.eventtix.app.network.RetrofitClient
import com.eventtix.app.network.WeatherResponse
import com.eventtix.app.network.weatherCodeToTurkish
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.google.firebase.firestore.FirebaseFirestore
import retrofit2.Call
import retrofit2.Callback
import retrofit2.Response
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class EventDetailActivity : AppCompatActivity() {

    private lateinit var binding: ActivityEventDetailBinding
    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private lateinit var db: FirebaseFirestore

    private var currentEvent: Event = Event()
    private var selectedQuantity: Int = 1
    private var weatherCall: Call<WeatherResponse>? = null
    private var locationCancellationToken: CancellationTokenSource? = null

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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityEventDetailBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.detailRoot) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            WindowInsetsCompat.CONSUMED
        }

        db = FirebaseFirestore.getInstance()
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)

        currentEvent = readEventFromIntent()
        if (currentEvent.eventId.isBlank()) {
            Toast.makeText(this, "Etkinlik bilgisi bulunamadı.", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        setupToolbar()
        bindEventDetails(currentEvent)
        setupQuantityAndCartControls()
        setupLocationRefresh()

        refreshEventFromFirestore(currentEvent.eventId)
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
            available = intent.getBooleanExtra(EXTRA_AVAILABLE, true)
        )
    }

    private fun setupToolbar() {
        binding.toolbar.setNavigationOnClickListener {
            onBackPressedDispatcher.onBackPressed()
        }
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

        binding.tvPrice.text = if (event.price <= 0.0) {
            "Ücretsiz"
        } else {
            String.format(turkishLocale, "%.2f ₺", event.price)
        }

        when {
            event.stock <= 0 -> {
                binding.tvStock.text = "Tükendi"
                binding.tvStock.setTextColor(ContextCompat.getColor(this, R.color.stock_empty))
            }
            event.stock <= 10 -> {
                binding.tvStock.text = "Son ${event.stock} bilet"
                binding.tvStock.setTextColor(ContextCompat.getColor(this, R.color.stock_low))
            }
            else -> {
                binding.tvStock.text = "Kalan Kontenjan: ${event.stock}"
                binding.tvStock.setTextColor(ContextCompat.getColor(this, R.color.stock_available))
            }
        }

        binding.ivEventPoster.load(event.imageUrl) {
            crossfade(true)
            placeholder(R.drawable.ic_event_placeholder)
            error(R.drawable.ic_event_placeholder)
        }

        if (event.stock > 0 && selectedQuantity > event.stock) {
            selectedQuantity = event.stock
        }
        updateQuantityUi()
    }

    private fun refreshEventFromFirestore(eventId: String) {
        db.collection("events").document(eventId).get()
            .addOnSuccessListener { doc ->
                if (isFinishing || isDestroyed) return@addOnSuccessListener
                val updated = doc.toObject(Event::class.java)?.apply {
                    if (this.eventId.isBlank()) this.eventId = doc.id
                } ?: return@addOnSuccessListener

                val coordinatesChanged =
                    updated.latitude != currentEvent.latitude || updated.longitude != currentEvent.longitude

                currentEvent = updated
                bindEventDetails(currentEvent)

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
            if (selectedQuantity > 1) {
                selectedQuantity--
                updateQuantityUi()
            }
        }

        binding.btnIncrease.setOnClickListener {
            if (selectedQuantity < currentEvent.stock) {
                selectedQuantity++
                updateQuantityUi()
            } else {
                Toast.makeText(
                    this,
                    "Mevcut kontenjan sınırına ulaştınız (${currentEvent.stock} adet).",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }

        binding.btnAddToCart.setOnClickListener {
            when (val result = CartManager.addToCart(currentEvent, selectedQuantity)) {
                is CartManager.AddResult.Success -> {
                    Toast.makeText(
                        this,
                        "${currentEvent.title} sepete eklendi (Sepette toplam ${result.totalQuantityInCart} adet).",
                        Toast.LENGTH_SHORT
                    ).show()
                    selectedQuantity = 1
                    updateQuantityUi()
                }
                is CartManager.AddResult.OutOfStock -> {
                    Toast.makeText(this, "Bu etkinlik için bilet kalmamıştır.", Toast.LENGTH_SHORT).show()
                }
                is CartManager.AddResult.ExceedsStock -> {
                    val message = if (result.remainingAddable <= 0) {
                        "Mevcut stokun tamamı (${result.maxStock} adet) zaten sepetinizde."
                    } else {
                        "Sepetinizdeki mevcut biletlerle birlikte en fazla ${result.remainingAddable} adet daha ekleyebilirsiniz."
                    }
                    Toast.makeText(this, message, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun updateQuantityUi() {
        val hasStock = currentEvent.stock > 0 && currentEvent.available
        binding.tvQuantity.text = if (hasStock) selectedQuantity.toString() else "0"
        binding.btnDecrease.isEnabled = hasStock && selectedQuantity > 1
        binding.btnIncrease.isEnabled = hasStock && selectedQuantity < currentEvent.stock
        binding.btnAddToCart.isEnabled = hasStock

        binding.btnAddToCart.text = if (!hasStock) {
            "Tükendi"
        } else if (currentEvent.price <= 0.0) {
            "Sepete Ekle • Ücretsiz"
        } else {
            val total = currentEvent.price * selectedQuantity
            String.format(turkishLocale, "Sepete Ekle • %.2f ₺", total)
        }
    }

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

        fusedLocationClient.lastLocation
            .addOnSuccessListener { lastLoc ->
                if (isFinishing || isDestroyed) return@addOnSuccessListener
                if (lastLoc != null) {
                    displayDistance(lastLoc)
                } else {
                    requestFreshCurrentLocation()
                }
            }
            .addOnFailureListener {
                if (isFinishing || isDestroyed) return@addOnFailureListener
                requestFreshCurrentLocation()
            }
    }

    @SuppressLint("MissingPermission")
    private fun requestFreshCurrentLocation() {
        locationCancellationToken?.cancel()
        val tokenSource = CancellationTokenSource()
        locationCancellationToken = tokenSource

        fusedLocationClient.getCurrentLocation(
            Priority.PRIORITY_BALANCED_POWER_ACCURACY,
            tokenSource.token
        ).addOnSuccessListener { location ->
            if (isFinishing || isDestroyed) return@addOnSuccessListener
            if (location != null) {
                displayDistance(location)
            } else {
                binding.tvDistance.text = "Konum alınamadı (GPS açık olduğundan emin olun)"
                binding.btnRefreshLocation.visibility = View.VISIBLE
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

    override fun onDestroy() {
        super.onDestroy()
        weatherCall?.cancel()
        locationCancellationToken?.cancel()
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
            }
        }
    }
}
