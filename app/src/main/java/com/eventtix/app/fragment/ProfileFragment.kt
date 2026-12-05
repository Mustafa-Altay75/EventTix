package com.eventtix.app.fragment

import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.fragment.app.Fragment
import com.eventtix.app.LoginActivity
import com.eventtix.app.R
import com.eventtix.app.data.CartManager
import com.eventtix.app.databinding.FragmentProfileBinding
import com.eventtix.app.model.User
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ProfileFragment : Fragment() {

    private var _binding: FragmentProfileBinding? = null
    private val binding get() = _binding!!

    private lateinit var auth: FirebaseAuth
    private lateinit var db: FirebaseFirestore

    private val turkishLocale: Locale = Locale.forLanguageTag("tr-TR")
    private val dateFormatter = SimpleDateFormat("d MMMM yyyy", turkishLocale)

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentProfileBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        auth = FirebaseAuth.getInstance()
        db = FirebaseFirestore.getInstance()

        setupButtons()
        loadUserProfile()
    }

    private fun setupButtons() {
        binding.btnSignOut.setOnClickListener {
            signOutAndRedirect("Oturumunuz kapatıldı.")
        }

        binding.btnDeactivateAccount.setOnClickListener {
            showDeactivateConfirmDialog()
        }
    }

    private fun loadUserProfile() {
        val currentUser = auth.currentUser
        if (currentUser == null) {
            navigateToLogin()
            return
        }

        setLoading(true)
        db.collection("users").document(currentUser.uid).get()
            .addOnSuccessListener { document ->
                if (!isAdded || _binding == null) return@addOnSuccessListener
                setLoading(false)

                val user = document.toObject(User::class.java)
                if (user != null) {
                    bindUser(user)
                } else {
                    bindUser(
                        User(
                            uid = currentUser.uid,
                            fullName = currentUser.displayName.orEmpty().ifBlank { "Kullanıcı" },
                            email = currentUser.email.orEmpty(),
                            role = "user"
                        )
                    )
                }
            }
            .addOnFailureListener { e ->
                if (!isAdded || _binding == null) return@addOnFailureListener
                setLoading(false)
                Toast.makeText(
                    requireContext(),
                    "Profil bilgileri yüklenemedi: ${e.localizedMessage}",
                    Toast.LENGTH_LONG
                ).show()
            }
    }

    private fun bindUser(user: User) {
        val displayName = user.fullName.ifBlank { "İsimsiz Kullanıcı" }
        binding.tvHeaderName.text = displayName
        binding.tvFullName.text = displayName
        binding.tvEmail.text = user.email.ifBlank { "-" }
        binding.tvAvatarInitials.text = extractInitials(displayName)

        val isAdmin = user.role.equals("admin", ignoreCase = true)
        binding.tvRoleBadge.text = if (isAdmin) "Yönetici" else "Kullanıcı"
        binding.tvRoleValue.text = if (isAdmin) "Yönetici (admin)" else "Kullanıcı (user)"

        val badgeColorRes = if (isAdmin) R.color.status_approved else R.color.status_pending
        val badgeColor = ContextCompat.getColor(requireContext(), badgeColorRes)
        ViewCompat.setBackgroundTintList(
            binding.tvRoleBadge,
            ColorStateList.valueOf(badgeColor)
        )

        binding.tvCreatedAt.text = if (user.createdAt > 0L) {
            dateFormatter.format(Date(user.createdAt))
        } else {
            "-"
        }
    }

    private fun extractInitials(fullName: String): String {
        val parts = fullName.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        return when {
            parts.size >= 2 -> "${parts.first().first()}${parts.last().first()}".uppercase(turkishLocale)
            parts.size == 1 -> parts.first().take(2).uppercase(turkishLocale)
            else -> "ET"
        }
    }

    private fun showDeactivateConfirmDialog() {
        if (!isAdded) return

        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Hesabı Pasifleştir")
            .setMessage(
                "Hesabınızı pasifleştirmek istediğinize emin misiniz?\n\n" +
                    "Onayladığınızda hesabınız pasif duruma alınır, oturumunuz kapatılır ve bir yönetici tekrar aktif edene kadar giriş yapamazsınız."
            )
            .setNegativeButton("Vazgeç", null)
            .setPositiveButton("Pasifleştir") { _, _ ->
                deactivateAccount()
            }
            .show()
    }

    private fun deactivateAccount() {
        val uid = auth.currentUser?.uid
        if (uid == null) {
            navigateToLogin()
            return
        }

        setLoading(true)
        db.collection("users").document(uid)
            .update("active", false)
            .addOnSuccessListener {
                if (!isAdded || _binding == null) return@addOnSuccessListener
                setLoading(false)
                signOutAndRedirect("Hesabınız pasifleştirildi.")
            }
            .addOnFailureListener { e ->
                if (!isAdded || _binding == null) return@addOnFailureListener
                setLoading(false)
                Toast.makeText(
                    requireContext(),
                    "Hesap pasifleştirilemedi: ${e.localizedMessage}",
                    Toast.LENGTH_LONG
                ).show()
            }
    }

    private fun signOutAndRedirect(message: String) {
        CartManager.clearCart()
        auth.signOut()
        Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show()
        navigateToLogin()
    }

    private fun navigateToLogin() {
        val context = context ?: return
        val intent = Intent(context, LoginActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        startActivity(intent)
        activity?.finish()
    }

    private fun setLoading(isLoading: Boolean) {
        if (_binding == null) return
        binding.progressBarProfile.visibility = if (isLoading) View.VISIBLE else View.GONE
        binding.btnSignOut.isEnabled = !isLoading
        binding.btnDeactivateAccount.isEnabled = !isLoading
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
