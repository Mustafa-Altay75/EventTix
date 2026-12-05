package com.eventtix.app.adapter

import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.eventtix.app.R
import com.eventtix.app.databinding.ItemAdminUserBinding
import com.eventtix.app.model.User
import java.util.Locale

class AdminUserAdapter(
    private val currentAdminUid: String?,
    private val onEditUser: (User) -> Unit,
    private val onToggleUserActive: (User) -> Unit,
    private val onDeleteUser: (User) -> Unit
) : ListAdapter<User, AdminUserAdapter.AdminUserViewHolder>(UserDiffCallback) {

    private val turkishLocale: Locale = Locale.forLanguageTag("tr-TR")

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): AdminUserViewHolder {
        val binding = ItemAdminUserBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return AdminUserViewHolder(binding)
    }

    override fun onBindViewHolder(holder: AdminUserViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class AdminUserViewHolder(
        private val binding: ItemAdminUserBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(user: User) {
            val context = binding.root.context
            val isSelf = !currentAdminUid.isNullOrBlank() && user.uid == currentAdminUid

            binding.tvFullName.text = user.fullName.ifBlank { "İsimsiz Kullanıcı" }
            binding.tvEmail.text = user.email.ifBlank { "-" }
            binding.tvWalletText.text = String.format(turkishLocale, "Cüzdan: %,.0f ₺", user.walletBalance)

            val isAdmin = user.role.equals("admin", ignoreCase = true)
            binding.tvRoleBadge.text = if (isAdmin) "Admin" else "Kullanıcı"
            val roleColorRes = if (isAdmin) R.color.status_approved else R.color.status_pending
            ViewCompat.setBackgroundTintList(
                binding.tvRoleBadge,
                ColorStateList.valueOf(ContextCompat.getColor(context, roleColorRes))
            )

            if (user.active) {
                binding.tvStatusText.text = "Durum: Aktif"
                binding.tvStatusText.setTextColor(
                    ContextCompat.getColor(context, R.color.status_approved)
                )
            } else {
                binding.tvStatusText.text = "Durum: Pasif"
                binding.tvStatusText.setTextColor(
                    ContextCompat.getColor(context, R.color.stock_empty)
                )
            }

            binding.btnEditUser.setOnClickListener {
                onEditUser(user)
            }

            if (isSelf) {
                binding.btnToggleActive.isEnabled = false
                binding.btnToggleActive.text = "Siz"
                val disabledColor = ContextCompat.getColor(context, R.color.text_secondary)
                binding.btnToggleActive.setTextColor(disabledColor)
                binding.btnToggleActive.strokeColor = ColorStateList.valueOf(disabledColor)

                binding.btnDeleteUser.isEnabled = false
                binding.btnDeleteUser.alpha = 0.4f
                binding.btnDeleteUser.setOnClickListener(null)
            } else {
                binding.btnToggleActive.isEnabled = true
                if (user.active) {
                    binding.btnToggleActive.text = "Pasif Yap"
                    val color = ContextCompat.getColor(context, R.color.stock_empty)
                    binding.btnToggleActive.setTextColor(color)
                    binding.btnToggleActive.strokeColor = ColorStateList.valueOf(color)
                } else {
                    binding.btnToggleActive.text = "Aktif Yap"
                    val color = ContextCompat.getColor(context, R.color.status_approved)
                    binding.btnToggleActive.setTextColor(color)
                    binding.btnToggleActive.strokeColor = ColorStateList.valueOf(color)
                }
                binding.btnToggleActive.setOnClickListener {
                    onToggleUserActive(user)
                }

                binding.btnDeleteUser.isEnabled = true
                binding.btnDeleteUser.alpha = 1f
                binding.btnDeleteUser.setOnClickListener {
                    onDeleteUser(user)
                }
            }
        }
    }

    private object UserDiffCallback : DiffUtil.ItemCallback<User>() {
        override fun areItemsTheSame(oldItem: User, newItem: User): Boolean {
            return oldItem.uid == newItem.uid
        }

        override fun areContentsTheSame(oldItem: User, newItem: User): Boolean {
            return oldItem == newItem
        }
    }
}
