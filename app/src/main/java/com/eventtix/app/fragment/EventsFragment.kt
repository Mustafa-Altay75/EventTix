package com.eventtix.app.fragment

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import com.eventtix.app.EventDetailActivity
import com.eventtix.app.EventsMapActivity
import com.eventtix.app.R
import com.eventtix.app.adapter.EventAdapter
import com.eventtix.app.adapter.EventListItem
import com.eventtix.app.data.EventSeeder
import com.eventtix.app.databinding.FragmentEventsBinding
import com.eventtix.app.model.Event
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import java.util.Locale

class EventsFragment : Fragment() {

    private enum class SortOption(val label: String) {
        DATE_ASC("Tarih (En Yakın)"),
        PRICE_ASC("Fiyat (Artan)"),
        PRICE_DESC("Fiyat (Azalan)"),
        DISTANCE_ASC("Mesafe (En Yakın)")
    }

    private var _binding: FragmentEventsBinding? = null
    private val binding get() = _binding!!

    private lateinit var auth: FirebaseAuth
    private lateinit var db: FirebaseFirestore
    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private lateinit var eventAdapter: EventAdapter

    private var eventsListener: ListenerRegistration? = null
    private var favoritesListener: ListenerRegistration? = null
    private var locationCancellationToken: CancellationTokenSource? = null

    private var allEvents: List<Event> = emptyList()
    private var favoriteIds: Set<String> = emptySet()
    private var userLocation: Location? = null

    private var selectedCategory: String = CATEGORY_ALL
    private var searchQuery: String = ""
    private var favoritesOnly: Boolean = false
    private var selectedSort: SortOption = SortOption.DATE_ASC

    private val turkishLocale: Locale = Locale.forLanguageTag("tr-TR")

    private val locationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val granted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            fetchCurrentLocationForSorting(showToastOnSuccess = true)
        } else {
            Toast.makeText(
                requireContext(),
                "Mesafeye göre sıralamak için konum izni gerekli.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentEventsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        auth = FirebaseAuth.getInstance()
        db = FirebaseFirestore.getInstance()
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(requireContext())

        setupRecyclerView()
        setupSearch()
        setupCategoryChips()
        setupFavoritesAndSort()

        binding.btnOpenMap.setOnClickListener {
            startActivity(Intent(requireContext(), EventsMapActivity::class.java))
        }

        observeUserFavorites()
        loadEventsWithSeeding()

        if (hasLocationPermission()) {
            fetchCurrentLocationForSorting(showToastOnSuccess = false)
        }
    }

    private fun setupRecyclerView() {
        eventAdapter = EventAdapter(
            onEventClick = { event ->
                startActivity(EventDetailActivity.createIntent(requireContext(), event))
            },
            onFavoriteClick = { event ->
                toggleFavorite(event)
            }
        )

        binding.rvEvents.apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = eventAdapter
            setHasFixedSize(false)
        }
    }

    private fun setupSearch() {
        binding.etSearch.doAfterTextChanged { editable ->
            searchQuery = editable?.toString()?.trim().orEmpty()
            applyFilters()
        }
    }

    private fun setupCategoryChips() {
        binding.chipGroupCategory.setOnCheckedStateChangeListener { _, checkedIds ->
            val checkedId = checkedIds.firstOrNull()
            selectedCategory = when (checkedId) {
                R.id.chipSeminar -> "Seminer"
                R.id.chipTournament -> "Turnuva"
                R.id.chipWorkshop -> "Atölye"
                R.id.chipConcert -> "Konser"
                else -> CATEGORY_ALL
            }
            applyFilters()
        }
    }

    private fun setupFavoritesAndSort() {
        binding.chipFavoritesOnly.setOnCheckedChangeListener { _, isChecked ->
            favoritesOnly = isChecked
            applyFilters()
        }

        binding.btnSort.setOnClickListener {
            showSortDialog()
        }

        binding.btnRefreshGpsSort.setOnClickListener {
            if (hasLocationPermission()) {
                fetchCurrentLocationForSorting(showToastOnSuccess = true)
            } else {
                requestLocationPermission()
            }
        }

        updateSortButtonUi()
    }

    private fun showSortDialog() {
        val options = SortOption.entries
        val labels = options.map { it.label }.toTypedArray()
        val checkedIndex = options.indexOf(selectedSort)

        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Sıralama Ölçütü")
            .setSingleChoiceItems(labels, checkedIndex) { dialog, which ->
                selectedSort = options[which]
                updateSortButtonUi()
                dialog.dismiss()

                if (selectedSort == SortOption.DISTANCE_ASC) {
                    if (hasLocationPermission()) {
                        fetchCurrentLocationForSorting(showToastOnSuccess = true)
                    } else {
                        requestLocationPermission()
                    }
                } else {
                    applyFilters()
                }
            }
            .setNegativeButton("Kapat", null)
            .show()
    }

    private fun updateSortButtonUi() {
        if (_binding == null) return
        val shortLabel = when (selectedSort) {
            SortOption.DATE_ASC -> "Tarih"
            SortOption.PRICE_ASC -> "Fiyat ↑"
            SortOption.PRICE_DESC -> "Fiyat ↓"
            SortOption.DISTANCE_ASC -> "Mesafe"
        }
        binding.btnSort.text = "Sırala: $shortLabel"
        binding.btnRefreshGpsSort.visibility =
            if (selectedSort == SortOption.DISTANCE_ASC) View.VISIBLE else View.GONE
    }

    private fun observeUserFavorites() {
        val uid = auth.currentUser?.uid ?: return
        favoritesListener?.remove()
        favoritesListener = db.collection("users").document(uid)
            .addSnapshotListener { snapshot, _ ->
                if (!isAdded || _binding == null) return@addSnapshotListener
                val raw = snapshot?.get("favoriteEventIds") as? List<*>
                favoriteIds = raw?.filterIsInstance<String>()?.toSet() ?: emptySet()
                applyFilters()
            }
    }

    private fun toggleFavorite(event: Event) {
        val uid = auth.currentUser?.uid
        if (uid == null) {
            Toast.makeText(requireContext(), "Favori eklemek için giriş yapın.", Toast.LENGTH_SHORT).show()
            return
        }

        val isCurrentlyFav = favoriteIds.contains(event.eventId)
        val updateValue = if (isCurrentlyFav) {
            FieldValue.arrayRemove(event.eventId)
        } else {
            FieldValue.arrayUnion(event.eventId)
        }

        db.collection("users").document(uid)
            .update("favoriteEventIds", updateValue)
            .addOnSuccessListener {
                if (isAdded) {
                    val msg = if (isCurrentlyFav) {
                        "${event.title} favorilerden çıkarıldı."
                    } else {
                        "${event.title} favorilere eklendi."
                    }
                    Toast.makeText(requireContext(), msg, Toast.LENGTH_SHORT).show()
                }
            }
            .addOnFailureListener { e ->
                if (isAdded) {
                    Toast.makeText(
                        requireContext(),
                        "Favori güncellenemedi: ${e.localizedMessage}",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
    }

    private fun hasLocationPermission(): Boolean {
        val ctx = context ?: return false
        val fine = ContextCompat.checkSelfPermission(
            ctx,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            ctx,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    private fun requestLocationPermission() {
        locationPermissionLauncher.launch(
            arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            )
        )
    }

    @SuppressLint("MissingPermission")
    private fun fetchCurrentLocationForSorting(showToastOnSuccess: Boolean) {
        locationCancellationToken?.cancel()
        val tokenSource = CancellationTokenSource()
        locationCancellationToken = tokenSource

        fusedLocationClient.getCurrentLocation(
            Priority.PRIORITY_HIGH_ACCURACY,
            tokenSource.token
        ).addOnSuccessListener { freshLocation ->
            if (!isAdded || _binding == null) return@addOnSuccessListener
            if (freshLocation != null) {
                userLocation = freshLocation
                if (showToastOnSuccess) {
                    Toast.makeText(
                        requireContext(),
                        "Konum güncellendi, etkinlikler mesafeye göre sıralandı.",
                        Toast.LENGTH_SHORT
                    ).show()
                }
                applyFilters()
            } else {
                fusedLocationClient.lastLocation.addOnSuccessListener { lastLoc ->
                    if (!isAdded || _binding == null) return@addOnSuccessListener
                    if (lastLoc != null) {
                        userLocation = lastLoc
                        applyFilters()
                    } else if (showToastOnSuccess) {
                        Toast.makeText(
                            requireContext(),
                            "Konum alınamadı. Emülatör konum ayarını kontrol edin.",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
        }
    }

    private fun calculateDistanceKm(event: Event): Double? {
        val loc = userLocation ?: return null
        val results = FloatArray(1)
        Location.distanceBetween(loc.latitude, loc.longitude, event.latitude, event.longitude, results)
        return results[0] / 1000.0
    }

    private fun loadEventsWithSeeding() {
        setLoading(true)
        EventSeeder.seedIfEmpty(
            db = db,
            onComplete = {
                if (!isAdded || _binding == null) return@seedIfEmpty
                observeAvailableEvents()
            },
            onError = { e ->
                if (!isAdded || _binding == null) return@seedIfEmpty
                setLoading(false)
                Toast.makeText(
                    requireContext(),
                    "Etkinlikler hazırlanırken hata oluştu: ${e.localizedMessage}",
                    Toast.LENGTH_LONG
                ).show()
            }
        )
    }

    private fun observeAvailableEvents() {
        eventsListener?.remove()
        eventsListener = db.collection("events")
            .whereEqualTo("available", true)
            .addSnapshotListener { snapshots, error ->
                if (!isAdded || _binding == null) return@addSnapshotListener
                setLoading(false)

                if (error != null) {
                    Toast.makeText(
                        requireContext(),
                        "Etkinlikler yüklenemedi: ${error.localizedMessage}",
                        Toast.LENGTH_LONG
                    ).show()
                    return@addSnapshotListener
                }

                allEvents = snapshots?.documents
                    ?.mapNotNull { doc ->
                        doc.toObject(Event::class.java)?.apply {
                            if (eventId.isBlank()) {
                                eventId = doc.id
                            }
                        }
                    }
                    ?: emptyList()

                applyFilters()
            }
    }

    private fun applyFilters() {
        if (_binding == null) return

        val normalizedQuery = searchQuery.lowercase(turkishLocale)
        val filteredItems = allEvents
            .filter { event ->
                val matchesCategory = selectedCategory == CATEGORY_ALL ||
                    event.category.equals(selectedCategory, ignoreCase = true)
                val matchesSearch = normalizedQuery.isEmpty() ||
                    event.title.lowercase(turkishLocale).contains(normalizedQuery)
                val matchesFavorites = !favoritesOnly || favoriteIds.contains(event.eventId)
                matchesCategory && matchesSearch && matchesFavorites
            }
            .map { event ->
                EventListItem(
                    event = event,
                    isFavorite = favoriteIds.contains(event.eventId),
                    distanceKm = calculateDistanceKm(event)
                )
            }

        val sortedItems = when (selectedSort) {
            SortOption.DATE_ASC -> filteredItems.sortedBy { it.event.eventDate }
            SortOption.PRICE_ASC -> filteredItems.sortedBy { it.event.resolvedStudentPrice() }
            SortOption.PRICE_DESC -> filteredItems.sortedByDescending { it.event.resolvedStudentPrice() }
            SortOption.DISTANCE_ASC -> filteredItems.sortedBy { it.distanceKm ?: Double.MAX_VALUE }
        }

        eventAdapter.submitList(sortedItems)

        val isLoading = binding.progressBar.visibility == View.VISIBLE
        binding.tvEmptyState.visibility =
            if (!isLoading && sortedItems.isEmpty()) View.VISIBLE else View.GONE
        binding.tvEmptyState.text = if (favoritesOnly && sortedItems.isEmpty()) {
            "Henüz favori etkinliğiniz bulunmuyor."
        } else {
            getString(R.string.empty_events_message)
        }
    }

    private fun setLoading(isLoading: Boolean) {
        if (_binding == null) return
        binding.progressBar.visibility = if (isLoading) View.VISIBLE else View.GONE
        if (isLoading) {
            binding.tvEmptyState.visibility = View.GONE
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        eventsListener?.remove()
        eventsListener = null
        favoritesListener?.remove()
        favoritesListener = null
        locationCancellationToken?.cancel()
        locationCancellationToken = null
        _binding = null
    }

    companion object {
        private const val CATEGORY_ALL = "Tümü"
    }
}
