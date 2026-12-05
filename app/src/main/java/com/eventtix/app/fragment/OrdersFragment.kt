package com.eventtix.app.fragment

import android.content.res.ColorStateList
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import coil.load
import com.eventtix.app.R
import com.eventtix.app.adapter.OrderAdapter
import com.eventtix.app.databinding.DialogQrCodeBinding
import com.eventtix.app.databinding.FragmentOrdersBinding
import com.eventtix.app.model.Order
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration

class OrdersFragment : Fragment() {

    private var _binding: FragmentOrdersBinding? = null
    private val binding get() = _binding!!

    private lateinit var auth: FirebaseAuth
    private lateinit var db: FirebaseFirestore
    private lateinit var orderAdapter: OrderAdapter
    private var ordersListener: ListenerRegistration? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentOrdersBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        auth = FirebaseAuth.getInstance()
        db = FirebaseFirestore.getInstance()

        setupRecyclerView()
        observeUserOrders()
    }

    private fun setupRecyclerView() {
        orderAdapter = OrderAdapter { order ->
            showQrCodeDialog(order)
        }

        binding.rvOrders.apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = orderAdapter
        }
    }

    private fun observeUserOrders() {
        val currentUser = auth.currentUser
        if (currentUser == null) {
            setLoading(false)
            binding.layoutEmptyOrders.visibility = View.VISIBLE
            binding.rvOrders.visibility = View.GONE
            return
        }

        setLoading(true)
        ordersListener?.remove()
        ordersListener = db.collection("orders")
            .whereEqualTo("userId", currentUser.uid)
            .addSnapshotListener { snapshots, error ->
                if (!isAdded || _binding == null) return@addSnapshotListener
                setLoading(false)

                if (error != null) {
                    Toast.makeText(
                        requireContext(),
                        "Siparişler yüklenemedi: ${error.localizedMessage}",
                        Toast.LENGTH_LONG
                    ).show()
                    return@addSnapshotListener
                }

                val orders = snapshots?.documents
                    ?.mapNotNull { doc ->
                        doc.toObject(Order::class.java)?.apply {
                            if (orderId.isBlank()) {
                                orderId = doc.id
                            }
                        }
                    }
                    ?.sortedByDescending { it.orderDate }
                    ?: emptyList()

                orderAdapter.submitList(orders)

                if (orders.isEmpty()) {
                    binding.layoutEmptyOrders.visibility = View.VISIBLE
                    binding.rvOrders.visibility = View.GONE
                } else {
                    binding.layoutEmptyOrders.visibility = View.GONE
                    binding.rvOrders.visibility = View.VISIBLE
                }
            }
    }

    private fun showQrCodeDialog(order: Order) {
        if (!isAdded) return

        val dialogBinding = DialogQrCodeBinding.inflate(layoutInflater)

        dialogBinding.tvQrStatus.text = order.status
        val badgeColorRes = if (order.status.equals("Onaylandı", ignoreCase = true)) {
            R.color.status_approved
        } else {
            R.color.status_pending
        }
        val badgeColor = ContextCompat.getColor(requireContext(), badgeColorRes)
        ViewCompat.setBackgroundTintList(
            dialogBinding.tvQrStatus,
            ColorStateList.valueOf(badgeColor)
        )

        dialogBinding.tvQrOrderId.text = "Sipariş Kodu: ${order.orderId}"
        dialogBinding.tvQrItemsSummary.text = order.items.joinToString(separator = "\n") { item ->
            "${item.quantity}x ${item.title}"
        }

        val qrUrl = "https://api.qrserver.com/v1/create-qr-code/?size=250x250&data=${Uri.encode(order.orderId)}"

        dialogBinding.pbQrLoading.visibility = View.VISIBLE
        dialogBinding.ivQrCode.load(qrUrl) {
            crossfade(true)
            listener(
                onSuccess = { _, _ ->
                    dialogBinding.pbQrLoading.visibility = View.GONE
                },
                onError = { _, _ ->
                    dialogBinding.pbQrLoading.visibility = View.GONE
                    if (isAdded) {
                        Toast.makeText(
                            requireContext(),
                            "QR kod yüklenemedi. İnternet bağlantınızı kontrol edin.",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            )
        }

        MaterialAlertDialogBuilder(requireContext())
            .setTitle(getString(R.string.qr_dialog_title))
            .setView(dialogBinding.root)
            .setPositiveButton("Kapat", null)
            .show()
    }

    private fun setLoading(isLoading: Boolean) {
        if (_binding == null) return
        binding.progressBarOrders.visibility = if (isLoading) View.VISIBLE else View.GONE
        if (isLoading) {
            binding.layoutEmptyOrders.visibility = View.GONE
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        ordersListener?.remove()
        ordersListener = null
        _binding = null
    }
}
