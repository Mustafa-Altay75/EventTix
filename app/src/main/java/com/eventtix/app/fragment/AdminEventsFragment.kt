package com.eventtix.app.fragment

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import coil.load
import com.eventtix.app.R
import com.eventtix.app.adapter.AdminEventAdapter
import com.eventtix.app.databinding.DialogAdminEventBinding
import com.eventtix.app.databinding.FragmentAdminEventsBinding
import com.eventtix.app.model.Event
import com.eventtix.app.util.WaitlistHelper
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

class AdminEventsFragment : Fragment() {

    private var _binding: FragmentAdminEventsBinding? = null
    private val binding get() = _binding!!

    private lateinit var db: FirebaseFirestore
    private lateinit var adapter: AdminEventAdapter
    private var eventsListener: ListenerRegistration? = null

    private val turkishLocale: Locale = Locale.forLanguageTag("tr-TR")
    private val dateFormatter = SimpleDateFormat("d MMMM yyyy • HH:mm", turkishLocale)
    private val categories = listOf("Seminer", "Turnuva", "Atölye", "Konser")

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentAdminEventsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        db = FirebaseFirestore.getInstance()

        setupRecyclerView()
        binding.fabAddEvent.setOnClickListener {
            showEventFormDialog(existingEvent = null)
        }

        observeAllEvents()
    }

    private fun setupRecyclerView() {
        adapter = AdminEventAdapter(
            onEdit = { event -> showEventFormDialog(existingEvent = event) },
            onToggleAvailable = { event -> toggleEventAvailability(event) },
            onDelete = { event -> confirmDeleteEvent(event) }
        )

        binding.rvAdminEvents.apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = this@AdminEventsFragment.adapter
        }
    }

    private fun observeAllEvents() {
        binding.progressBar.visibility = View.VISIBLE
        eventsListener?.remove()
        eventsListener = db.collection("events")
            .addSnapshotListener { snapshots, error ->
                if (!isAdded || _binding == null) return@addSnapshotListener
                binding.progressBar.visibility = View.GONE

                if (error != null) {
                    Toast.makeText(
                        requireContext(),
                        "Etkinlikler yüklenemedi: ${error.localizedMessage}",
                        Toast.LENGTH_LONG
                    ).show()
                    return@addSnapshotListener
                }

                val events = snapshots?.documents
                    ?.mapNotNull { doc ->
                        doc.toObject(Event::class.java)?.apply {
                            if (eventId.isBlank()) eventId = doc.id
                        }
                    }
                    ?.sortedBy { it.eventDate }
                    ?: emptyList()

                adapter.submitList(events)
                binding.tvEmptyState.visibility = if (events.isEmpty()) View.VISIBLE else View.GONE
            }
    }

    private fun showEventFormDialog(existingEvent: Event?) {
        if (!isAdded) return

        val dialogBinding = DialogAdminEventBinding.inflate(layoutInflater)
        val isEdit = existingEvent != null

        val categoryAdapter = ArrayAdapter(
            requireContext(),
            android.R.layout.simple_dropdown_item_1line,
            categories
        )
        dialogBinding.actvCategory.setAdapter(categoryAdapter)

        var selectedDateMillis = existingEvent?.eventDate?.takeIf { it > 0L }
            ?: (System.currentTimeMillis() + TimeUnit.DAYS.toMillis(7))

        fun formatInputPrice(value: Double): String {
            return if (value % 1.0 == 0.0) {
                value.toLong().toString()
            } else {
                String.format(Locale.US, "%.2f", value)
            }
        }

        if (existingEvent != null) {
            dialogBinding.etTitle.setText(existingEvent.title)
            dialogBinding.actvCategory.setText(existingEvent.category, false)
            dialogBinding.etStudentPrice.setText(formatInputPrice(existingEvent.resolvedStudentPrice()))
            dialogBinding.etStandardPrice.setText(formatInputPrice(existingEvent.resolvedStandardPrice()))
            dialogBinding.etVipPrice.setText(formatInputPrice(existingEvent.resolvedVipPrice()))
            dialogBinding.etStudentStock.setText(existingEvent.stockForTier(Event.TIER_STUDENT).toString())
            dialogBinding.etStandardStock.setText(existingEvent.stockForTier(Event.TIER_STANDARD).toString())
            dialogBinding.etVipStock.setText(existingEvent.stockForTier(Event.TIER_VIP).toString())
            dialogBinding.etVenueName.setText(existingEvent.venueName)
            dialogBinding.etLatitude.setText(existingEvent.latitude.toString())
            dialogBinding.etLongitude.setText(existingEvent.longitude.toString())
            dialogBinding.etImageUrl.setText(existingEvent.imageUrl)
            dialogBinding.etDescription.setText(existingEvent.description)
            dialogBinding.switchAvailable.isChecked = existingEvent.available
        } else {
            dialogBinding.actvCategory.setText(categories.first(), false)
            dialogBinding.etStudentStock.setText("30")
            dialogBinding.etStandardStock.setText("50")
            dialogBinding.etVipStock.setText("20")
            dialogBinding.etLatitude.setText("40.7654")
            dialogBinding.etLongitude.setText("29.9408")
            dialogBinding.etImageUrl.setText(defaultImageForCategory(categories.first()))
            dialogBinding.switchAvailable.isChecked = true
        }

        fun updatePosterPreview(url: String) {
            val trimmed = url.trim()
            dialogBinding.ivPosterPreview.load(trimmed.ifBlank { null }) {
                crossfade(true)
                placeholder(R.drawable.ic_event_placeholder)
                error(R.drawable.ic_event_placeholder)
                fallback(R.drawable.ic_event_placeholder)
            }
            dialogBinding.tvPhotoStatus.text = if (trimmed.isBlank()) {
                "Fotoğraf kaldırıldı — etkinlik yer tutucu görselle kaydedilecek."
            } else {
                "Afiş fotoğrafı aktif. URL değiştirerek güncelleyebilir veya silebilirsiniz."
            }
        }

        updatePosterPreview(dialogBinding.etImageUrl.text?.toString().orEmpty())

        dialogBinding.etImageUrl.doAfterTextChanged { editable ->
            updatePosterPreview(editable?.toString().orEmpty())
        }

        dialogBinding.btnDefaultImage.setOnClickListener {
            val selectedCategory = dialogBinding.actvCategory.text?.toString()?.trim().orEmpty()
                .ifBlank { categories.first() }
            dialogBinding.etImageUrl.setText(defaultImageForCategory(selectedCategory))
        }

        dialogBinding.btnRemoveImage.setOnClickListener {
            dialogBinding.etImageUrl.setText("")
            Toast.makeText(
                requireContext(),
                "Etkinlik fotoğrafı kaldırıldı. Değişikliği uygulamak için Kaydet'e basın.",
                Toast.LENGTH_SHORT
            ).show()
        }

        fun updateDateButtonText() {
            dialogBinding.btnPickDate.text = dateFormatter.format(Date(selectedDateMillis))
        }
        updateDateButtonText()

        dialogBinding.btnPickDate.setOnClickListener {
            val cal = Calendar.getInstance().apply { timeInMillis = selectedDateMillis }
            DatePickerDialog(
                requireContext(),
                { _, year, month, dayOfMonth ->
                    cal.set(Calendar.YEAR, year)
                    cal.set(Calendar.MONTH, month)
                    cal.set(Calendar.DAY_OF_MONTH, dayOfMonth)

                    TimePickerDialog(
                        requireContext(),
                        { _, hourOfDay, minute ->
                            cal.set(Calendar.HOUR_OF_DAY, hourOfDay)
                            cal.set(Calendar.MINUTE, minute)
                            cal.set(Calendar.SECOND, 0)
                            selectedDateMillis = cal.timeInMillis
                            updateDateButtonText()
                        },
                        cal.get(Calendar.HOUR_OF_DAY),
                        cal.get(Calendar.MINUTE),
                        true
                    ).show()
                },
                cal.get(Calendar.YEAR),
                cal.get(Calendar.MONTH),
                cal.get(Calendar.DAY_OF_MONTH)
            ).show()
        }

        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(if (isEdit) "Etkinliği Düzenle" else "Yeni Etkinlik Ekle")
            .setView(dialogBinding.root)
            .setNegativeButton("İptal", null)
            .setPositiveButton("Kaydet", null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val title = dialogBinding.etTitle.text?.toString()?.trim().orEmpty()
                val category = dialogBinding.actvCategory.text?.toString()?.trim().orEmpty()
                val studentPriceStr = dialogBinding.etStudentPrice.text?.toString()?.trim().orEmpty()
                val standardPriceStr = dialogBinding.etStandardPrice.text?.toString()?.trim().orEmpty()
                val vipPriceStr = dialogBinding.etVipPrice.text?.toString()?.trim().orEmpty()
                val studentStockStr = dialogBinding.etStudentStock.text?.toString()?.trim().orEmpty()
                val standardStockStr = dialogBinding.etStandardStock.text?.toString()?.trim().orEmpty()
                val vipStockStr = dialogBinding.etVipStock.text?.toString()?.trim().orEmpty()
                val venueName = dialogBinding.etVenueName.text?.toString()?.trim().orEmpty()
                val latStr = dialogBinding.etLatitude.text?.toString()?.trim().orEmpty()
                val lngStr = dialogBinding.etLongitude.text?.toString()?.trim().orEmpty()
                val rawImageUrl = dialogBinding.etImageUrl.text?.toString()?.trim().orEmpty()
                val description = dialogBinding.etDescription.text?.toString()?.trim().orEmpty()
                val available = dialogBinding.switchAvailable.isChecked

                if (title.isEmpty()) {
                    dialogBinding.etTitle.error = "Başlık boş bırakılamaz"
                    return@setOnClickListener
                }
                if (category !in categories) {
                    dialogBinding.actvCategory.error = "Geçerli bir kategori seçin"
                    return@setOnClickListener
                }

                val standardPrice = standardPriceStr.replace(',', '.').toDoubleOrNull()
                if (standardPrice == null || standardPrice < 0.0) {
                    dialogBinding.etStandardPrice.error = "Geçerli fiyat girin"
                    return@setOnClickListener
                }

                val studentPrice = if (studentPriceStr.isEmpty()) {
                    if (standardPrice <= 0.0) 0.0 else kotlin.math.round(standardPrice * 0.65)
                } else {
                    studentPriceStr.replace(',', '.').toDoubleOrNull()
                }
                if (studentPrice == null || studentPrice < 0.0) {
                    dialogBinding.etStudentPrice.error = "Geçerli fiyat girin"
                    return@setOnClickListener
                }

                val vipPrice = if (vipPriceStr.isEmpty()) {
                    if (standardPrice <= 0.0) 0.0 else kotlin.math.round(standardPrice * 1.60)
                } else {
                    vipPriceStr.replace(',', '.').toDoubleOrNull()
                }
                if (vipPrice == null || vipPrice < 0.0) {
                    dialogBinding.etVipPrice.error = "Geçerli fiyat girin"
                    return@setOnClickListener
                }

                val stuStock = studentStockStr.toIntOrNull()
                if (stuStock == null || stuStock < 0) {
                    dialogBinding.etStudentStock.error = "Geçerli stok girin"
                    return@setOnClickListener
                }
                val stdStock = standardStockStr.toIntOrNull()
                if (stdStock == null || stdStock < 0) {
                    dialogBinding.etStandardStock.error = "Geçerli stok girin"
                    return@setOnClickListener
                }
                val vipStock = vipStockStr.toIntOrNull()
                if (vipStock == null || vipStock < 0) {
                    dialogBinding.etVipStock.error = "Geçerli stok girin"
                    return@setOnClickListener
                }

                if (venueName.isEmpty()) {
                    dialogBinding.etVenueName.error = "Mekan adı boş bırakılamaz"
                    return@setOnClickListener
                }

                val latitude = latStr.replace(',', '.').toDoubleOrNull() ?: 40.7654
                val longitude = lngStr.replace(',', '.').toDoubleOrNull() ?: 29.9408
                val finalImageUrl = rawImageUrl

                val docRef = if (existingEvent != null) {
                    db.collection("events").document(existingEvent.eventId)
                } else {
                    db.collection("events").document()
                }

                val totalStock = stuStock + stdStock + vipStock

                val eventToSave = Event(
                    eventId = docRef.id,
                    title = title,
                    description = description.ifBlank { "$title etkinliğine davetlisiniz." },
                    category = category,
                    price = standardPrice,
                    stock = totalStock,
                    imageUrl = finalImageUrl,
                    eventDate = selectedDateMillis,
                    venueName = venueName,
                    latitude = latitude,
                    longitude = longitude,
                    available = available,
                    studentPrice = studentPrice,
                    vipPrice = vipPrice,
                    studentStock = stuStock,
                    standardStock = stdStock,
                    vipStock = vipStock,
                    reservedSeats = existingEvent?.reservedSeats ?: emptyList(),
                    waitlistUserIds = existingEvent?.waitlistUserIds ?: emptyList()
                )

                val previousTotalStock = existingEvent?.totalEffectiveStock() ?: 0
                val stockOpenedForWaitlist = existingEvent != null &&
                    existingEvent.waitlistUserIds.isNotEmpty() &&
                    totalStock > previousTotalStock &&
                    available

                docRef.set(eventToSave)
                    .addOnSuccessListener {
                        if (stockOpenedForWaitlist && existingEvent != null) {
                            val addedSlots = (totalStock - previousTotalStock).coerceAtLeast(1)
                            WaitlistHelper.notifyNextWaitlistUsers(
                                db = db,
                                eventId = docRef.id,
                                eventTitle = title,
                                availableSlots = addedSlots,
                                waitlistUserIds = existingEvent.waitlistUserIds
                            )
                        }
                        if (isAdded) {
                            val msg = when {
                                stockOpenedForWaitlist -> "Etkinlik güncellendi ve bekleme listesindeki kullanıcılara bildirim gönderildi!"
                                isEdit -> "Etkinlik güncellendi."
                                else -> "Yeni etkinlik eklendi."
                            }
                            Toast.makeText(requireContext(), msg, Toast.LENGTH_LONG).show()
                        }
                        dialog.dismiss()
                    }
                    .addOnFailureListener { e ->
                        if (isAdded) {
                            Toast.makeText(
                                requireContext(),
                                "Kaydedilemedi: ${e.localizedMessage}",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
            }
        }

        dialog.show()
    }

    private fun toggleEventAvailability(event: Event) {
        val newStatus = !event.available
        db.collection("events").document(event.eventId)
            .update("available", newStatus)
            .addOnSuccessListener {
                if (isAdded) {
                    val msg = if (newStatus) {
                        "${event.title} tekrar satışa alındı."
                    } else {
                        "${event.title} satıştan kaldırıldı."
                    }
                    Toast.makeText(requireContext(), msg, Toast.LENGTH_SHORT).show()
                }
            }
            .addOnFailureListener { e ->
                if (isAdded) {
                    Toast.makeText(
                        requireContext(),
                        "Güncellenemedi: ${e.localizedMessage}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
    }

    private fun confirmDeleteEvent(event: Event) {
        if (!isAdded) return
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Etkinliği Sil")
            .setMessage("\"${event.title}\" etkinliğini kalıcı olarak silmek istediğinize emin misiniz?")
            .setNegativeButton("Vazgeç", null)
            .setPositiveButton("Sil") { _, _ ->
                db.collection("events").document(event.eventId)
                    .delete()
                    .addOnSuccessListener {
                        if (isAdded) {
                            Toast.makeText(
                                requireContext(),
                                "Etkinlik silindi.",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                    .addOnFailureListener { e ->
                        if (isAdded) {
                            Toast.makeText(
                                requireContext(),
                                "Silinemedi: ${e.localizedMessage}",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
            }
            .show()
    }

    private fun defaultImageForCategory(category: String): String = when (category) {
        "Konser" -> "https://images.unsplash.com/photo-1470229722913-7c0e2dbbafd3?auto=format&fit=crop&w=900&q=80"
        "Seminer" -> "https://images.unsplash.com/photo-1540575467063-178a50c2df87?auto=format&fit=crop&w=900&q=80"
        "Turnuva" -> "https://images.unsplash.com/photo-1542751371-adc38448a05e?auto=format&fit=crop&w=900&q=80"
        else -> "https://images.unsplash.com/photo-1581291518633-83b4ebd1d83e?auto=format&fit=crop&w=900&q=80"
    }

    override fun onDestroyView() {
        super.onDestroyView()
        eventsListener?.remove()
        eventsListener = null
        _binding = null
    }
}
