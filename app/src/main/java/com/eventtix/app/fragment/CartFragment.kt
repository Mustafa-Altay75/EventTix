package com.eventtix.app.fragment

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import com.eventtix.app.MainActivity
import com.eventtix.app.adapter.CartAdapter
import com.eventtix.app.data.CartManager
import com.eventtix.app.databinding.FragmentCartBinding
import com.eventtix.app.model.Order
import com.eventtix.app.model.OrderItem
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import java.util.Locale

class CartFragment : Fragment() {

    private var _binding: FragmentCartBinding? = null
    private val binding get() = _binding!!

    private lateinit var auth: FirebaseAuth
    private lateinit var db: FirebaseFirestore
    private lateinit var cartAdapter: CartAdapter

    private val turkishLocale: Locale = Locale.forLanguageTag("tr-TR")

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentCartBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        auth = FirebaseAuth.getInstance()
        db = FirebaseFirestore.getInstance()

        setupRecyclerView()
        setupCheckoutButton()
        refreshCartUi()
    }

    override fun onResume() {
        super.onResume()
        refreshCartUi()
    }

    private fun setupRecyclerView() {
        cartAdapter = CartAdapter(
            onIncrease = { item ->
                val increased = CartManager.increaseQuantity(item.eventId)
                if (!increased) {
                    Toast.makeText(
                        requireContext(),
                        "Maksimum stok sınırına ulaştınız (${item.maxStock} adet).",
                        Toast.LENGTH_SHORT
                    ).show()
                }
                refreshCartUi()
            },
            onDecrease = { item ->
                CartManager.decreaseQuantity(item.eventId)
                refreshCartUi()
            },
            onRemove = { item ->
                CartManager.removeItem(item.eventId)
                Toast.makeText(
                    requireContext(),
                    "${item.title} sepetten çıkarıldı.",
                    Toast.LENGTH_SHORT
                ).show()
                refreshCartUi()
            }
        )

        binding.rvCartItems.apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = cartAdapter
        }
    }

    private fun setupCheckoutButton() {
        binding.btnConfirmOrder.setOnClickListener {
            confirmOrder()
        }
    }

    private fun refreshCartUi() {
        if (_binding == null) return

        val items = CartManager.getItems()
        val totalCount = CartManager.getTotalItemCount()
        val totalAmount = CartManager.getTotalAmount()

        cartAdapter.submitList(items)

        if (items.isEmpty()) {
            binding.tvCartSubtitle.text = "Sepetinizde henüz bilet yok"
            binding.layoutEmptyCart.visibility = View.VISIBLE
            binding.rvCartItems.visibility = View.GONE
            binding.cardCheckout.visibility = View.GONE
        } else {
            binding.tvCartSubtitle.text = "Sepetinizde $totalCount bilet bulunuyor"
            binding.layoutEmptyCart.visibility = View.GONE
            binding.rvCartItems.visibility = View.VISIBLE
            binding.cardCheckout.visibility = View.VISIBLE
            binding.tvTotalAmount.text = if (totalAmount <= 0.0) {
                "Ücretsiz"
            } else {
                String.format(turkishLocale, "%.2f ₺", totalAmount)
            }
        }

        (activity as? MainActivity)?.updateCartBadge()
    }

    private fun confirmOrder() {
        val currentUser = auth.currentUser
        if (currentUser == null) {
            Toast.makeText(
                requireContext(),
                "Sipariş vermek için oturum açmanız gerekiyor.",
                Toast.LENGTH_LONG
            ).show()
            return
        }

        val cartItems = CartManager.getItems()
        if (cartItems.isEmpty()) {
            Toast.makeText(requireContext(), "Sepetiniz boş.", Toast.LENGTH_SHORT).show()
            return
        }

        val totalAmount = CartManager.getTotalAmount()
        val orderItems = cartItems.map { item ->
            OrderItem(
                eventId = item.eventId,
                title = item.title,
                unitPrice = item.price,
                quantity = item.quantity
            )
        }

        setLoading(true)

        db.runTransaction { transaction ->
            val eventUpdates = mutableListOf<Pair<DocumentReference, Int>>()

            for (item in cartItems) {
                val eventRef = db.collection("events").document(item.eventId)
                val snapshot = transaction.get(eventRef)
                val available = snapshot.getBoolean("available") ?: false
                val currentStock = snapshot.getLong("stock")?.toInt() ?: 0

                if (!snapshot.exists() || !available) {
                    throw FirebaseFirestoreException(
                        "Etkinlik artık satışta değil: ${item.title}",
                        FirebaseFirestoreException.Code.ABORTED
                    )
                }

                if (currentStock < item.quantity) {
                    throw FirebaseFirestoreException(
                        "Yetersiz stok: ${item.title} (Kalan kontenjan: $currentStock)",
                        FirebaseFirestoreException.Code.ABORTED
                    )
                }

                eventUpdates.add(eventRef to (currentStock - item.quantity))
            }

            for ((eventRef, newStock) in eventUpdates) {
                transaction.update(eventRef, "stock", newStock)
            }

            val orderDocRef = db.collection("orders").document()
            val order = Order(
                orderId = orderDocRef.id,
                userId = currentUser.uid,
                userEmail = currentUser.email.orEmpty(),
                items = orderItems,
                totalAmount = totalAmount,
                status = "Beklemede",
                orderDate = System.currentTimeMillis()
            )
            transaction.set(orderDocRef, order)
            orderDocRef.id
        }.addOnSuccessListener { createdOrderId ->
            if (!isAdded || _binding == null) return@addOnSuccessListener
            setLoading(false)
            CartManager.clearCart()
            refreshCartUi()

            Toast.makeText(
                requireContext(),
                "Siparişiniz başarıyla oluşturuldu!",
                Toast.LENGTH_SHORT
            ).show()

            MaterialAlertDialogBuilder(requireContext())
                .setTitle("Sipariş Alındı")
                .setMessage(
                    "Siparişiniz başarıyla kaydedildi ve onay bekliyor.\n\n" +
                        "Sipariş Kodu: $createdOrderId\n" +
                        "Durum: Beklemede"
                )
                .setPositiveButton("Tamam", null)
                .show()
        }.addOnFailureListener { e ->
            if (!isAdded || _binding == null) return@addOnFailureListener
            setLoading(false)
            Toast.makeText(
                requireContext(),
                "Sipariş oluşturulamadı: ${e.localizedMessage}",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun setLoading(isLoading: Boolean) {
        if (_binding == null) return
        binding.progressBarCheckout.visibility = if (isLoading) View.VISIBLE else View.GONE
        binding.btnConfirmOrder.isEnabled = !isLoading
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
