package com.eventtix.app.fragment

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import com.eventtix.app.R
import com.eventtix.app.adapter.AdminOrderAdapter
import com.eventtix.app.databinding.FragmentAdminOrdersBinding
import com.eventtix.app.model.Order
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import java.util.Locale

class AdminOrdersFragment : Fragment() {

    private var _binding: FragmentAdminOrdersBinding? = null
    private val binding get() = _binding!!

    private lateinit var db: FirebaseFirestore
    private lateinit var adapter: AdminOrderAdapter
    private var ordersListener: ListenerRegistration? = null

    private var allOrders: List<Order> = emptyList()
    private var selectedStatusFilter: String = FILTER_ALL

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentAdminOrdersBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        db = FirebaseFirestore.getInstance()

        setupRecyclerView()
        setupFilterChips()
        setupTicketVerification()
        observeAllOrders()
    }

    private fun setupRecyclerView() {
        adapter = AdminOrderAdapter { order ->
            approveOrder(order)
        }

        binding.rvAdminOrders.apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = this@AdminOrdersFragment.adapter
        }
    }

    private fun setupFilterChips() {
        binding.chipGroupOrderStatus.setOnCheckedStateChangeListener { _, checkedIds ->
            selectedStatusFilter = when (checkedIds.firstOrNull()) {
                R.id.chipOrdersPending -> "Beklemede"
                R.id.chipOrdersApproved -> "Onaylandı"
                else -> FILTER_ALL
            }
            applyFilter()
        }
    }

    private fun setupTicketVerification() {
        binding.btnVerifyTicket.setOnClickListener {
            val query = binding.etVerifyTicketCode.text?.toString()?.trim()?.uppercase(Locale.ROOT).orEmpty()
            if (query.isEmpty()) {
                Toast.makeText(requireContext(), "Lütfen EVT-XXXX bilet kodunu girin.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val matched = allOrders.firstOrNull { order ->
                order.resolvedTicketCode().equals(query, ignoreCase = true) ||
                    order.orderId.equals(query, ignoreCase = true) ||
                    order.orderId.take(8).equals(query, ignoreCase = true)
            }

            if (matched == null) {
                MaterialAlertDialogBuilder(requireContext())
                    .setTitle("Geçersiz Bilet Kodu")
                    .setMessage("\"$query\" koduna ait bilet bulunamadı.")
                    .setPositiveButton("Tamam", null)
                    .show()
                return@setOnClickListener
            }

            val summary = matched.items.joinToString("\n") { item ->
                val seatStr = if (item.seats.isNotEmpty()) " • Koltuk: ${item.seats.joinToString(", ")}" else ""
                "• ${item.quantity}x ${item.title} [${item.tier}]$seatStr"
            }

            if (matched.checkedIn) {
                MaterialAlertDialogBuilder(requireContext())
                    .setTitle("Bilet Daha Önce Kullanılmış!")
                    .setMessage(
                        "Kod: ${matched.resolvedTicketCode()}\n" +
                            "Sahibi: ${matched.userEmail}\n\n" +
                            "$summary\n\n" +
                            "Durum: Giriş (Check-In) zaten yapılmış."
                    )
                    .setPositiveButton("Tamam", null)
                    .show()
            } else {
                MaterialAlertDialogBuilder(requireContext())
                    .setTitle("Geçerli Bilet Bulundu")
                    .setMessage(
                        "Kod: ${matched.resolvedTicketCode()}\n" +
                            "Sahibi: ${matched.userEmail}\n" +
                            "Mevcut Durum: ${matched.status}\n\n" +
                            summary
                    )
                    .setNegativeButton("Kapat", null)
                    .setPositiveButton("Girişi Onayla (Check-In)") { _, _ ->
                        checkInOrder(matched)
                    }
                    .show()
            }
        }
    }

    private fun checkInOrder(order: Order) {
        db.collection("orders").document(order.orderId)
            .update(
                mapOf(
                    "status" to "Onaylandı",
                    "checkedIn" to true
                )
            )
            .addOnSuccessListener {
                if (isAdded && _binding != null) {
                    binding.etVerifyTicketCode.setText("")
                    Toast.makeText(
                        requireContext(),
                        "${order.resolvedTicketCode()} bileti doğrulandı ve giriş onaylandı!",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
            .addOnFailureListener { e ->
                if (isAdded) {
                    Toast.makeText(
                        requireContext(),
                        "Doğrulama başarısız: ${e.localizedMessage}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
    }

    private fun observeAllOrders() {
        binding.progressBar.visibility = View.VISIBLE
        ordersListener?.remove()
        ordersListener = db.collection("orders")
            .addSnapshotListener { snapshots, error ->
                if (!isAdded || _binding == null) return@addSnapshotListener
                binding.progressBar.visibility = View.GONE

                if (error != null) {
                    Toast.makeText(
                        requireContext(),
                        "Siparişler yüklenemedi: ${error.localizedMessage}",
                        Toast.LENGTH_LONG
                    ).show()
                    return@addSnapshotListener
                }

                allOrders = snapshots?.documents
                    ?.mapNotNull { doc ->
                        doc.toObject(Order::class.java)?.apply {
                            if (orderId.isBlank()) orderId = doc.id
                        }
                    }
                    ?.sortedByDescending { it.orderDate }
                    ?: emptyList()

                applyFilter()
            }
    }

    private fun applyFilter() {
        if (_binding == null) return

        val filtered = if (selectedStatusFilter == FILTER_ALL) {
            allOrders
        } else {
            allOrders.filter { it.status.equals(selectedStatusFilter, ignoreCase = true) }
        }

        adapter.submitList(filtered)
        binding.tvEmptyState.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun approveOrder(order: Order) {
        db.collection("orders").document(order.orderId)
            .update("status", "Onaylandı")
            .addOnSuccessListener {
                if (isAdded) {
                    Toast.makeText(
                        requireContext(),
                        "Sipariş onaylandı.",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
            .addOnFailureListener { e ->
                if (isAdded) {
                    Toast.makeText(
                        requireContext(),
                        "Sipariş onaylanamadı: ${e.localizedMessage}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        ordersListener?.remove()
        ordersListener = null
        _binding = null
    }

    companion object {
        private const val FILTER_ALL = "Tümü"
    }
}
