package com.eventtix.app.adapter

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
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

class EventAdapter(
    private val onEventClick: (Event) -> Unit
) : ListAdapter<Event, EventAdapter.EventViewHolder>(EventDiffCallback) {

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

        fun bind(event: Event) {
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
                String.format(turkishLocale, "%.2f ₺", event.price)
            }

            when {
                event.stock <= 0 -> {
                    binding.tvStock.text = "Tükendi"
                    binding.tvStock.setTextColor(ContextCompat.getColor(context, R.color.stock_empty))
                }
                event.stock <= 10 -> {
                    binding.tvStock.text = "Son ${event.stock} bilet"
                    binding.tvStock.setTextColor(ContextCompat.getColor(context, R.color.stock_low))
                }
                else -> {
                    binding.tvStock.text = "Kalan: ${event.stock}"
                    binding.tvStock.setTextColor(ContextCompat.getColor(context, R.color.stock_available))
                }
            }

            binding.ivEventPoster.load(event.imageUrl) {
                crossfade(true)
                placeholder(R.drawable.ic_event_placeholder)
                error(R.drawable.ic_event_placeholder)
            }

            binding.root.setOnClickListener {
                onEventClick(event)
            }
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
