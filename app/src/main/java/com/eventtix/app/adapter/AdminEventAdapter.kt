package com.eventtix.app.adapter

import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.eventtix.app.R
import com.eventtix.app.databinding.ItemAdminEventBinding
import com.eventtix.app.model.Event
import java.util.Locale

class AdminEventAdapter(
    private val onEdit: (Event) -> Unit,
    private val onToggleAvailable: (Event) -> Unit,
    private val onDelete: (Event) -> Unit
) : ListAdapter<Event, AdminEventAdapter.AdminEventViewHolder>(EventDiffCallback) {

    private val turkishLocale: Locale = Locale.forLanguageTag("tr-TR")

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): AdminEventViewHolder {
        val binding = ItemAdminEventBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return AdminEventViewHolder(binding)
    }

    override fun onBindViewHolder(holder: AdminEventViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class AdminEventViewHolder(
        private val binding: ItemAdminEventBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(event: Event) {
            val context = binding.root.context

            binding.tvCategory.text = event.category
            binding.tvTitle.text = event.title

            val stuPrice = formatCompactPrice(event.resolvedStudentPrice())
            val stdPrice = formatCompactPrice(event.resolvedStandardPrice())
            val vipPrice = formatCompactPrice(event.resolvedVipPrice())
            val stuStock = event.stockForTier(Event.TIER_STUDENT)
            val stdStock = event.stockForTier(Event.TIER_STANDARD)
            val vipStock = event.stockForTier(Event.TIER_VIP)

            binding.tvMeta.text =
                "Öğr: $stuPrice ($stuStock) • Std: $stdPrice ($stdStock) • VIP: $vipPrice ($vipStock)"

            if (event.available) {
                binding.tvAvailabilityBadge.text = "Satışta"
                val color = ContextCompat.getColor(context, R.color.status_approved)
                ViewCompat.setBackgroundTintList(
                    binding.tvAvailabilityBadge,
                    ColorStateList.valueOf(color)
                )
                binding.btnToggleAvailable.text = "Satıştan Kaldır"
            } else {
                binding.tvAvailabilityBadge.text = "Satış Dışı"
                val color = ContextCompat.getColor(context, R.color.stock_empty)
                ViewCompat.setBackgroundTintList(
                    binding.tvAvailabilityBadge,
                    ColorStateList.valueOf(color)
                )
                binding.btnToggleAvailable.text = "Satışa Al"
            }

            binding.ivPoster.load(event.imageUrl.ifBlank { null }) {
                crossfade(true)
                placeholder(R.drawable.ic_event_placeholder)
                error(R.drawable.ic_event_placeholder)
                fallback(R.drawable.ic_event_placeholder)
            }

            binding.btnEdit.setOnClickListener { onEdit(event) }
            binding.btnToggleAvailable.setOnClickListener { onToggleAvailable(event) }
            binding.btnDelete.setOnClickListener { onDelete(event) }
        }
    }

    private fun formatCompactPrice(price: Double): String {
        if (price <= 0.0) return "Ücretsiz"
        return if (price % 1.0 == 0.0) {
            String.format(turkishLocale, "%.0f₺", price)
        } else {
            String.format(turkishLocale, "%.2f₺", price)
        }
    }

    private object EventDiffCallback : DiffUtil.ItemCallback<Event>() {
        override fun areItemsTheSame(oldItem: Event, newItem: Event): Boolean {
            return oldItem.eventId == newItem.eventId
        }

        override fun areContentsTheSame(oldItem: Event, newItem: Event): Boolean {
            return oldItem == newItem
        }
    }
}
