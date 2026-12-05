package com.eventtix.app.adapter

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.eventtix.app.R
import com.eventtix.app.databinding.ItemCartBinding
import com.eventtix.app.model.CartItem
import java.util.Locale

class CartAdapter(
    private val onIncrease: (CartItem) -> Unit,
    private val onDecrease: (CartItem) -> Unit,
    private val onRemove: (CartItem) -> Unit
) : ListAdapter<CartItem, CartAdapter.CartViewHolder>(CartDiffCallback) {

    private val turkishLocale: Locale = Locale.forLanguageTag("tr-TR")

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): CartViewHolder {
        val binding = ItemCartBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return CartViewHolder(binding)
    }

    override fun onBindViewHolder(holder: CartViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class CartViewHolder(
        private val binding: ItemCartBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(item: CartItem) {
            binding.tvTitle.text = "${item.title} (${item.tier})"
            binding.tvQuantity.text = item.quantity.toString()

            val unitPriceText = if (item.price <= 0.0) {
                "Ücretsiz"
            } else {
                String.format(turkishLocale, "%.2f ₺", item.price)
            }
            val seatText = if (item.seats.isNotEmpty()) {
                " • Koltuk: ${item.seats.joinToString(", ")}"
            } else {
                ""
            }
            binding.tvUnitPrice.text = "Katman: ${item.tier}$seatText • Birim: $unitPriceText"

            val subtotal = item.price * item.quantity
            binding.tvSubtotal.text = if (subtotal <= 0.0) {
                "Ücretsiz"
            } else {
                String.format(turkishLocale, "%.2f ₺", subtotal)
            }

            binding.btnIncrease.isEnabled = item.seats.isEmpty() && item.quantity < item.maxStock

            binding.ivEventPoster.load(item.imageUrl.ifBlank { null }) {
                crossfade(true)
                placeholder(R.drawable.ic_event_placeholder)
                error(R.drawable.ic_event_placeholder)
                fallback(R.drawable.ic_event_placeholder)
            }

            binding.btnIncrease.setOnClickListener { onIncrease(item) }
            binding.btnDecrease.setOnClickListener { onDecrease(item) }
            binding.btnDelete.setOnClickListener { onRemove(item) }
        }
    }

    private object CartDiffCallback : DiffUtil.ItemCallback<CartItem>() {
        override fun areItemsTheSame(oldItem: CartItem, newItem: CartItem): Boolean {
            return oldItem.cartKey() == newItem.cartKey()
        }

        override fun areContentsTheSame(oldItem: CartItem, newItem: CartItem): Boolean {
            return oldItem == newItem
        }
    }
}
