package com.eventtix.app.adapter

import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.eventtix.app.R
import com.eventtix.app.databinding.ItemAdminOrderBinding
import com.eventtix.app.model.Order
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class AdminOrderAdapter(
    private val onApproveOrder: (Order) -> Unit
) : ListAdapter<Order, AdminOrderAdapter.AdminOrderViewHolder>(OrderDiffCallback) {

    private val turkishLocale: Locale = Locale.forLanguageTag("tr-TR")
    private val dateFormatter = SimpleDateFormat("d MMMM yyyy • HH:mm", turkishLocale)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): AdminOrderViewHolder {
        val binding = ItemAdminOrderBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return AdminOrderViewHolder(binding)
    }

    override fun onBindViewHolder(holder: AdminOrderViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class AdminOrderViewHolder(
        private val binding: ItemAdminOrderBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(order: Order) {
            val context = binding.root.context
            binding.tvOrderId.text = "Bilet #${order.resolvedTicketCode()}"

            val isCancelled = order.status.equals("İptal Edildi", ignoreCase = true)
            val isApproved = order.status.equals("Onaylandı", ignoreCase = true) || order.checkedIn
            binding.tvOrderStatus.text = when {
                isCancelled -> "İptal Edildi"
                order.checkedIn -> "Giriş Yapıldı"
                else -> order.status
            }
            val badgeColorRes = when {
                isCancelled -> R.color.stock_empty
                isApproved -> R.color.status_approved
                else -> R.color.status_pending
            }
            val badgeColor = ContextCompat.getColor(context, badgeColorRes)
            ViewCompat.setBackgroundTintList(
                binding.tvOrderStatus,
                ColorStateList.valueOf(badgeColor)
            )

            binding.tvUserEmail.text = "Kullanıcı: ${order.userEmail.ifBlank { order.userId }}"
            binding.tvOrderDate.text = if (order.orderDate > 0L) {
                dateFormatter.format(Date(order.orderDate))
            } else {
                "Tarih belirtilmedi"
            }

            binding.tvOrderItems.text = if (order.items.isEmpty()) {
                "Bilet kalemi bulunmuyor"
            } else {
                order.items.joinToString(separator = "\n") { item ->
                    val lineTotal = item.unitPrice * item.quantity
                    val priceText = if (lineTotal <= 0.0) {
                        "Ücretsiz"
                    } else {
                        String.format(turkishLocale, "%.2f ₺", lineTotal)
                    }
                    val tierSuffix = if (item.tier.isNotBlank()) " [${item.tier}]" else ""
                    val seatSuffix = if (item.seats.isNotEmpty()) {
                        " • Koltuk: ${item.seats.joinToString(", ")}"
                    } else {
                        ""
                    }
                    "• ${item.quantity}x ${item.title}$tierSuffix$seatSuffix ($priceText)"
                }
            }

            binding.tvTotalAmount.text = if (order.totalAmount <= 0.0) {
                "Ücretsiz"
            } else {
                String.format(turkishLocale, "%.2f ₺", order.totalAmount)
            }

            binding.btnApproveOrder.visibility = if (isApproved || isCancelled) View.GONE else View.VISIBLE
            binding.btnApproveOrder.setOnClickListener {
                onApproveOrder(order)
            }
        }
    }

    private object OrderDiffCallback : DiffUtil.ItemCallback<Order>() {
        override fun areItemsTheSame(oldItem: Order, newItem: Order): Boolean {
            return oldItem.orderId == newItem.orderId
        }

        override fun areContentsTheSame(oldItem: Order, newItem: Order): Boolean {
            return oldItem == newItem
        }
    }
}
