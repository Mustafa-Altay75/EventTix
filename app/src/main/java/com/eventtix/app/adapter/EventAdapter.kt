package com.eventtix.app.adapter

import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.widget.ImageViewCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.eventtix.app.R
import com.eventtix.app.databinding.ItemEventBinding
import com.eventtix.app.model.Event
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class EventListItem(
    val event: Event,
    val isFavorite: Boolean = false,
    val distanceKm: Double? = null
)

class EventAdapter(
    private val onEventClick: (Event) -> Unit,
    private val onFavoriteClick: (Event) -> Unit
) : ListAdapter<EventListItem, EventAdapter.EventViewHolder>(EventDiffCallback) {

    private val turkishLocale: Locale = Locale.forLanguageTag("tr-TR")
    private val dateFormatter = SimpleDateFormat("d MMMM yyyy • HH:mm", turkishLocale)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): EventViewHolder {
        val binding = ItemEventBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return EventViewHolder(binding)
    }

    override fun onBindViewHolder(holder: EventViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class EventViewHolder(
        private val binding: ItemEventBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(item: EventListItem) {
            val event = item.event
            val context = binding.root.context

            binding.tvTitle.text = event.title
            binding.tvCategory.text = event.category
            binding.tvVenue.text = event.venueName
            binding.tvDate.text = if (event.eventDate > 0L) {
                dateFormatter.format(Date(event.eventDate))
            } else {
                "Tarih belirtilmedi"
            }

            binding.tvPrice.text = if (event.price <= 0.0) {
                "Ücretsiz"
            } else {
                val minPrice = event.resolvedStudentPrice()
                if (minPrice < event.price) {
                    String.format(turkishLocale, "%.0f ₺'den başlayan", minPrice)
                } else {
                    String.format(turkishLocale, "%.2f ₺", event.price)
                }
            }

            val totalStock = event.totalEffectiveStock()
            when {
                totalStock <= 0 -> {
                    binding.tvStock.text = "Tükendi"
                    binding.tvStock.setTextColor(ContextCompat.getColor(context, R.color.stock_empty))
                }
                totalStock <= 10 -> {
                    binding.tvStock.text = "Son $totalStock bilet"
                    binding.tvStock.setTextColor(ContextCompat.getColor(context, R.color.stock_low))
                }
                else -> {
                    binding.tvStock.text = "Kalan: $totalStock"
                    binding.tvStock.setTextColor(ContextCompat.getColor(context, R.color.stock_available))
                }
            }

            if (item.isFavorite) {
                binding.btnFavorite.setImageResource(R.drawable.ic_favorite)
                ImageViewCompat.setImageTintList(binding.btnFavorite, null)
            } else {
                binding.btnFavorite.setImageResource(R.drawable.ic_favorite_border)
                ImageViewCompat.setImageTintList(
                    binding.btnFavorite,
                    ColorStateList.valueOf(ContextCompat.getColor(context, R.color.white))
                )
            }

            if (item.distanceKm != null) {
                binding.tvDistanceBadge.visibility = View.VISIBLE
                binding.tvDistanceBadge.text = if (item.distanceKm < 1.0) {
                    String.format(turkishLocale, "%.0f m", item.distanceKm * 1000.0)
                } else {
                    String.format(turkishLocale, "%.1f km", item.distanceKm)
                }
            } else {
                binding.tvDistanceBadge.visibility = View.GONE
            }

            binding.ivEventPoster.load(event.imageUrl.ifBlank { null }) {
                crossfade(true)
                placeholder(R.drawable.ic_event_placeholder)
                error(R.drawable.ic_event_placeholder)
                fallback(R.drawable.ic_event_placeholder)
            }

            binding.root.setOnClickListener { onEventClick(event) }
            binding.btnFavorite.setOnClickListener { onFavoriteClick(event) }
        }
    }

    private object EventDiffCallback : DiffUtil.ItemCallback<EventListItem>() {
        override fun areItemsTheSame(oldItem: EventListItem, newItem: EventListItem): Boolean {
            return oldItem.event.eventId == newItem.event.eventId
        }

        override fun areContentsTheSame(oldItem: EventListItem, newItem: EventListItem): Boolean {
            return oldItem == newItem
        }
    }
}
