package com.eventtix.app.fragment

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import com.eventtix.app.DigitalTicketActivity
import com.eventtix.app.MainActivity
import com.eventtix.app.R
import com.eventtix.app.adapter.CartAdapter
import com.eventtix.app.data.CartManager
import com.eventtix.app.databinding.FragmentCartBinding
import com.eventtix.app.model.Event
import com.eventtix.app.model.Order
import com.eventtix.app.model.OrderItem
import com.eventtix.app.model.User
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import java.util.Locale

class CartFragment : Fragment() {

    private var _binding: FragmentCartBinding? = null
    private val binding get() = _binding!!

    private lateinit var auth: FirebaseAuth
    private lateinit var db: FirebaseFirestore
    private lateinit var cartAdapter: CartAdapter

    private var walletListener: ListenerRegistration? = null
    private var currentWalletBalance: Double = User.DEFAULT_DEMO_BALANCE
    private var useWalletPayment: Boolean = true
    private var appliedCouponCode: String = ""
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
        setupCouponAndCheckout()
        observeUserWallet()
        refreshCartUi()
    }

    override fun onResume() {
        super.onResume()
        refreshCartUi()
    }

    private fun observeUserWallet() {
        val uid = auth.currentUser?.uid ?: return
        walletListener?.remove()
        walletListener = db.collection("users").document(uid)
            .addSnapshotListener { snapshot, _ ->
                if (!isAdded || _binding == null) return@addSnapshotListener
                if (snapshot != null && snapshot.exists()) {
                    if (!snapshot.contains("walletBalance")) {
                        snapshot.reference.update("walletBalance", User.DEFAULT_DEMO_BALANCE)
                        currentWalletBalance = User.DEFAULT_DEMO_BALANCE
                    } else {
                        currentWalletBalance = snapshot.getDouble("walletBalance") ?: User.DEFAULT_DEMO_BALANCE
                    }
                    updatePaymentChipsUi()
                }
            }
    }

    private fun updatePaymentChipsUi() {
        if (_binding == null) return
        binding.chipPayWallet.text = String.format(
            turkishLocale,
            "Cüzdanla Öde (%,.0f ₺)",
            currentWalletBalance
        )
        binding.btnConfirmOrder.text = if (useWalletPayment) {
            "Cüzdanla Öde ve Onayla"
        } else {
            getString(R.string.confirm_order)
        }
    }

    private fun setupRecyclerView() {
        cartAdapter = CartAdapter(
            onIncrease = { item ->
                val increased = CartManager.increaseQuantity(item.eventId, item.tier)
                if (!increased) {
                    Toast.makeText(
                        requireContext(),
                        "${item.tier} katmanı maksimum stok sınırına ulaştınız (${item.maxStock} adet).",
                        Toast.LENGTH_SHORT
                    ).show()
                }
                refreshCartUi()
            },
            onDecrease = { item ->
                CartManager.decreaseQuantity(item.eventId, item.tier)
                refreshCartUi()
            },
            onRemove = { item ->
                CartManager.removeItem(item.eventId, item.tier)
                Toast.makeText(
                    requireContext(),
                    "${item.title} (${item.tier}) sepetten çıkarıldı.",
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

    private fun setupCouponAndCheckout() {
        binding.chipGroupPayment.setOnCheckedStateChangeListener { _, checkedIds ->
            useWalletPayment = checkedIds.firstOrNull() != R.id.chipPayStandard
            updatePaymentChipsUi()
        }

        binding.btnApplyCoupon.setOnClickListener {
            val rawCode = binding.etCouponCode.text?.toString()?.trim()?.uppercase(Locale.ROOT).orEmpty()
            if (rawCode.isEmpty()) {
                appliedCouponCode = ""
                refreshCartUi()
                Toast.makeText(requireContext(), "Kupon kaldırıldı.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            if (rawCode in VALID_COUPONS) {
                appliedCouponCode = rawCode
                refreshCartUi()
                Toast.makeText(requireContext(), "$rawCode kuponu uygulandı!", Toast.LENGTH_SHORT).show()
            } else {
                appliedCouponCode = ""
                refreshCartUi()
                Toast.makeText(
                    requireContext(),
                    "Geçersiz kupon. Deneyin: EVENTTIX20, KOCAELI50, OGRENCI10",
                    Toast.LENGTH_LONG
                ).show()
            }
        }

        binding.btnConfirmOrder.setOnClickListener {
            confirmOrder()
        }
    }

    private fun calculateDiscount(subtotal: Double): Double {
        if (subtotal <= 0.0 || appliedCouponCode.isBlank()) return 0.0
        val raw = when (appliedCouponCode) {
            "EVENTTIX20" -> subtotal * 0.20
            "KOCAELI50" -> 50.0
            "OGRENCI10" -> subtotal * 0.10
            else -> 0.0
        }
        return raw.coerceIn(0.0, subtotal)
    }

    private fun refreshCartUi() {
        if (_binding == null) return

        val items = CartManager.getItems()
        val totalCount = CartManager.getTotalItemCount()
        val subtotal = CartManager.getTotalAmount()
        val discount = calculateDiscount(subtotal)
        val finalTotal = (subtotal - discount).coerceAtLeast(0.0)

        cartAdapter.submitList(items)

        if (items.isEmpty()) {
            appliedCouponCode = ""
            binding.etCouponCode.setText("")
            binding.tvCartSubtitle.text = "Sepetinizde henüz bilet yok"
            binding.layoutEmptyCart.visibility = View.VISIBLE
            binding.rvCartItems.visibility = View.GONE
            binding.cardCheckout.visibility = View.GONE
        } else {
            binding.tvCartSubtitle.text = "Sepetinizde $totalCount bilet bulunuyor"
            binding.layoutEmptyCart.visibility = View.GONE
            binding.rvCartItems.visibility = View.VISIBLE
            binding.cardCheckout.visibility = View.VISIBLE

            if (discount > 0.0) {
                binding.tvDiscountInfo.visibility = View.VISIBLE
                binding.tvDiscountInfo.text = String.format(
                    turkishLocale,
                    "%s uygulandı: -%.2f ₺ indirim",
                    appliedCouponCode,
                    discount
                )
            } else {
                binding.tvDiscountInfo.visibility = View.GONE
            }

            binding.tvTotalAmount.text = if (finalTotal <= 0.0) {
                "Ücretsiz"
            } else {
                String.format(turkishLocale, "%.2f ₺", finalTotal)
            }
            updatePaymentChipsUi()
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

        val subtotal = CartManager.getTotalAmount()
        val discount = calculateDiscount(subtotal)
        val finalTotalAmount = (subtotal - discount).coerceAtLeast(0.0)
        val usedCoupon = if (discount > 0.0) appliedCouponCode else ""
        val payWithWallet = useWalletPayment
        val itemsByEvent = cartItems.groupBy { it.eventId }

        setLoading(true)

        // Atomik Firestore Transaction: Cüzdan bakiye kontrolü + Katman stoğu + Koltuk kilidi + Sipariş
        db.runTransaction { transaction ->
            val userRef = db.collection("users").document(currentUser.uid)
            val userSnap = transaction.get(userRef)
            val walletBalance = userSnap.getDouble("walletBalance") ?: User.DEFAULT_DEMO_BALANCE

            if (payWithWallet && finalTotalAmount > 0.0 && walletBalance < finalTotalAmount) {
                throw FirebaseFirestoreException(
                    String.format(
                        turkishLocale,
                        "Yetersiz EventTix Cüzdan bakiyesi! Mevcut: %.2f ₺, Gerekli: %.2f ₺ (Profil'den bakiye yükleyebilirsiniz)",
                        walletBalance,
                        finalTotalAmount
                    ),
                    FirebaseFirestoreException.Code.ABORTED
                )
            }

            val pendingEventUpdates = mutableListOf<Pair<DocumentReference, Map<String, Any>>>()
            val resolvedOrderItems = mutableListOf<OrderItem>()

            // 1) Tüm etkinlik dokümanlarını oku, stok ve koltuk çakışmasını doğrula
            for ((eventId, tierItems) in itemsByEvent) {
                val eventRef = db.collection("events").document(eventId)
                val snapshot = transaction.get(eventRef)
                val event = snapshot.toObject(Event::class.java)

                if (!snapshot.exists() || event == null || !event.available) {
                    val name = tierItems.first().title
                    throw FirebaseFirestoreException(
                        "Etkinlik artık satışta değil: $name",
                        FirebaseFirestoreException.Code.ABORTED
                    )
                }

                var stuStock = event.stockForTier(Event.TIER_STUDENT)
                var stdStock = event.stockForTier(Event.TIER_STANDARD)
                var vipStock = event.stockForTier(Event.TIER_VIP)
                val existingReservedSeats = event.reservedSeats.toMutableSet()
                val requestedSeatsForEvent = mutableListOf<String>()

                for (item in tierItems) {
                    for (seat in item.seats) {
                        if (seat in existingReservedSeats || seat in requestedSeatsForEvent) {
                            throw FirebaseFirestoreException(
                                "Seçtiğiniz $seat koltuğu az önce başka bir kullanıcı tarafından satın alındı (${item.title}).",
                                FirebaseFirestoreException.Code.ABORTED
                            )
                        }
                        requestedSeatsForEvent.add(seat)
                    }

                    when (item.tier) {
                        Event.TIER_STUDENT -> {
                            if (stuStock < item.quantity) {
                                throw FirebaseFirestoreException(
                                    "Yetersiz Öğrenci stoğu: ${item.title} (Kalan: $stuStock)",
                                    FirebaseFirestoreException.Code.ABORTED
                                )
                            }
                            stuStock -= item.quantity
                        }
                        Event.TIER_VIP -> {
                            if (vipStock < item.quantity) {
                                throw FirebaseFirestoreException(
                                    "Yetersiz VIP stoğu: ${item.title} (Kalan: $vipStock)",
                                    FirebaseFirestoreException.Code.ABORTED
                                )
                            }
                            vipStock -= item.quantity
                        }
                        else -> {
                            if (stdStock < item.quantity) {
                                throw FirebaseFirestoreException(
                                    "Yetersiz Standart stoğu: ${item.title} (Kalan: $stdStock)",
                                    FirebaseFirestoreException.Code.ABORTED
                                )
                            }
                            stdStock -= item.quantity
                        }
                    }

                    resolvedOrderItems.add(
                        OrderItem(
                            eventId = item.eventId,
                            title = item.title,
                            category = event.category.ifBlank { item.category },
                            tier = item.tier,
                            unitPrice = item.price,
                            quantity = item.quantity,
                            seats = item.seats,
                            eventDate = event.eventDate,
                            venueName = event.venueName
                        )
                    )
                }

                existingReservedSeats.addAll(requestedSeatsForEvent)
                val newTotalStock = (stuStock + stdStock + vipStock).coerceAtLeast(0)
                pendingEventUpdates.add(
                    eventRef to mapOf(
                        "studentStock" to stuStock,
                        "standardStock" to stdStock,
                        "vipStock" to vipStock,
                        "stock" to newTotalStock,
                        "reservedSeats" to existingReservedSeats.sorted()
                    )
                )
            }

            // 2) Tüm okumalar bittikten sonra yazma işlemlerini atomik uygula
            if (payWithWallet && finalTotalAmount > 0.0) {
                val remainingBalance = (walletBalance - finalTotalAmount).coerceAtLeast(0.0)
                transaction.update(userRef, "walletBalance", remainingBalance)
            }

            for ((eventRef, updates) in pendingEventUpdates) {
                transaction.update(eventRef, updates)
            }

            // 3) Yeni siparişi kaydet
            val orderDocRef = db.collection("orders").document()
            val generatedTicketCode = Order.generateTicketCode()
            val order = Order(
                orderId = orderDocRef.id,
                userId = currentUser.uid,
                userEmail = currentUser.email.orEmpty(),
                items = resolvedOrderItems,
                totalAmount = finalTotalAmount,
                status = if (payWithWallet) "Onaylandı" else "Beklemede",
                orderDate = System.currentTimeMillis(),
                ticketCode = generatedTicketCode,
                couponCode = usedCoupon,
                discountAmount = discount,
                paymentMethod = if (payWithWallet) "EventTix Cüzdan" else "Standart"
            )
            transaction.set(orderDocRef, order)
            Triple(orderDocRef.id, generatedTicketCode, if (payWithWallet) "Onaylandı (EventTix Cüzdan)" else "Beklemede")
        }.addOnSuccessListener { (createdOrderId, ticketCode, statusSummary) ->
            if (!isAdded || _binding == null) return@addOnSuccessListener
            setLoading(false)
            appliedCouponCode = ""
            binding.etCouponCode.setText("")
            CartManager.clearCart()
            refreshCartUi()

            Toast.makeText(
                requireContext(),
                "Siparişiniz başarıyla oluşturuldu!",
                Toast.LENGTH_SHORT
            ).show()

            MaterialAlertDialogBuilder(requireContext())
                .setTitle("Biletiniz Hazır!")
                .setMessage(
                    "Siparişiniz atomik stok, koltuk ve cüzdan kontrolüyle kaydedildi.\n\n" +
                        "Bilet Kodu: $ticketCode\n" +
                        "Durum: $statusSummary"
                )
                .setNegativeButton("Kapat", null)
                .setPositiveButton("Dijital Bileti Aç") { _, _ ->
                    startActivity(DigitalTicketActivity.createIntent(requireContext(), createdOrderId))
                }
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
        walletListener?.remove()
        walletListener = null
        _binding = null
    }

    companion object {
        private val VALID_COUPONS = setOf("EVENTTIX20", "KOCAELI50", "OGRENCI10")
    }
}
