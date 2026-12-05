package com.eventtix.app.fragment

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import com.eventtix.app.DigitalTicketActivity
import com.eventtix.app.adapter.OrderAdapter
import com.eventtix.app.databinding.FragmentOrdersBinding
import com.eventtix.app.model.Order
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
            startActivity(DigitalTicketActivity.createIntent(requireContext(), order.orderId))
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
