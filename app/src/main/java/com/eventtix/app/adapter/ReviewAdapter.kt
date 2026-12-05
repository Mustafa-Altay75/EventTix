package com.eventtix.app.adapter

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.eventtix.app.databinding.ItemReviewBinding
import com.eventtix.app.model.Review
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ReviewAdapter : ListAdapter<Review, ReviewAdapter.ReviewViewHolder>(ReviewDiffCallback) {

    private val turkishLocale: Locale = Locale.forLanguageTag("tr-TR")
    private val dateFormatter = SimpleDateFormat("d MMMM yyyy", turkishLocale)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ReviewViewHolder {
        val binding = ItemReviewBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return ReviewViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ReviewViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class ReviewViewHolder(
        private val binding: ItemReviewBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(review: Review) {
            binding.tvReviewerName.text = review.userName.ifBlank { "EventTix Kullanıcısı" }
            binding.tvReviewRating.text = String.format(turkishLocale, "%.1f / 5", review.rating)
            binding.tvReviewDate.text = if (review.createdAt > 0L) {
                dateFormatter.format(Date(review.createdAt))
            } else {
                ""
            }
            binding.tvReviewComment.text = review.comment
        }
    }

    private object ReviewDiffCallback : DiffUtil.ItemCallback<Review>() {
        override fun areItemsTheSame(oldItem: Review, newItem: Review): Boolean {
            return oldItem.reviewId == newItem.reviewId
        }

        override fun areContentsTheSame(oldItem: Review, newItem: Review): Boolean {
            return oldItem == newItem
        }
    }
}
