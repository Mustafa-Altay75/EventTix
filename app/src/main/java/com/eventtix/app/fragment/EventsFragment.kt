package com.eventtix.app.fragment

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import com.eventtix.app.EventDetailActivity
import com.eventtix.app.R
import com.eventtix.app.adapter.EventAdapter
import com.eventtix.app.data.EventSeeder
import com.eventtix.app.databinding.FragmentEventsBinding
import com.eventtix.app.model.Event
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import java.util.Locale

class EventsFragment : Fragment() {

    private var _binding: FragmentEventsBinding? = null
    private val binding get() = _binding!!

    private lateinit var db: FirebaseFirestore
    private lateinit var eventAdapter: EventAdapter
    private var eventsListener: ListenerRegistration? = null

    private var allEvents: List<Event> = emptyList()
    private var selectedCategory: String = CATEGORY_ALL
    private var searchQuery: String = ""

    private val turkishLocale: Locale = Locale.forLanguageTag("tr-TR")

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

        db = FirebaseFirestore.getInstance()

        setupRecyclerView()
        setupSearch()
        setupCategoryChips()
        loadEventsWithSeeding()
    }

    private fun setupRecyclerView() {
        eventAdapter = EventAdapter { event ->
            startActivity(EventDetailActivity.createIntent(requireContext(), event))
        }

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
                    ?.sortedBy { it.eventDate }
                    ?: emptyList()

                applyFilters()
            }
    }

    private fun applyFilters() {
        if (_binding == null) return

        val normalizedQuery = searchQuery.lowercase(turkishLocale)
        val filteredList = allEvents.filter { event ->
            val matchesCategory = selectedCategory == CATEGORY_ALL ||
                event.category.equals(selectedCategory, ignoreCase = true)
            val matchesSearch = normalizedQuery.isEmpty() ||
                event.title.lowercase(turkishLocale).contains(normalizedQuery)
            matchesCategory && matchesSearch
        }

        eventAdapter.submitList(filteredList)

        val isLoading = binding.progressBar.visibility == View.VISIBLE
        binding.tvEmptyState.visibility =
            if (!isLoading && filteredList.isEmpty()) View.VISIBLE else View.GONE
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
        _binding = null
    }

    companion object {
        private const val CATEGORY_ALL = "Tümü"
    }
}
