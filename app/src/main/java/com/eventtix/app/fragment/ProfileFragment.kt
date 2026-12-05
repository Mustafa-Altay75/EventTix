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
import com.eventtix.app.util.ThemePreferences
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ProfileFragment : Fragment() {

    private var _binding: FragmentProfileBinding? = null
    private val binding get() = _binding!!

    private lateinit var auth: FirebaseAuth
    private lateinit var db: FirebaseFirestore
    private var profileListener: ListenerRegistration? = null
    private var currentWalletBalance: Double = User.DEFAULT_DEMO_BALANCE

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

        setupDarkModeSwitch()
        setupButtons()
        observeUserProfile()
    }

    private fun setupDarkModeSwitch() {
        binding.switchDarkMode.setOnCheckedChangeListener(null)
        binding.switchDarkMode.isChecked = ThemePreferences.isDarkModeEnabled(requireContext())
        binding.switchDarkMode.setOnCheckedChangeListener { _, isChecked ->
            ThemePreferences.setDarkModeEnabled(requireContext(), isChecked)
        }
    }

    private fun setupButtons() {
        binding.btnTopUpWallet.setOnClickListener {
            showTopUpWalletDialog()
        }

        binding.btnSignOut.setOnClickListener {
            signOutAndRedirect("Oturumunuz kapatıldı.")
        }

        binding.btnDeactivateAccount.setOnClickListener {
            showDeactivateConfirmDialog()
        }
    }

    private fun observeUserProfile() {
        val currentUser = auth.currentUser
        if (currentUser == null) {
            navigateToLogin()
            return
        }

        setLoading(true)
        profileListener?.remove()
        profileListener = db.collection("users").document(currentUser.uid)
            .addSnapshotListener { document, error ->
                if (!isAdded || _binding == null) return@addSnapshotListener
                setLoading(false)

                if (error != null) {
                    Toast.makeText(
                        requireContext(),
                        "Profil bilgileri yüklenemedi: ${error.localizedMessage}",
                        Toast.LENGTH_LONG
                    ).show()
                    return@addSnapshotListener
                }

                if (document != null && document.exists()) {
                    // Eski demo hesaplarında walletBalance alanı yoksa 1500 TL olarak başlat
                    if (!document.contains("walletBalance")) {
                        document.reference.update("walletBalance", User.DEFAULT_DEMO_BALANCE)
                    }
                    val user = document.toObject(User::class.java)
                    if (user != null) {
                        val resolvedBalance = document.getDouble("walletBalance") ?: User.DEFAULT_DEMO_BALANCE
                        currentWalletBalance = resolvedBalance
                        bindUser(user.copy(walletBalance = resolvedBalance))
                    }
                } else {
                    currentWalletBalance = User.DEFAULT_DEMO_BALANCE
                    bindUser(
                        User(
                            uid = currentUser.uid,
                            fullName = currentUser.displayName.orEmpty().ifBlank { "Kullanıcı" },
                            email = currentUser.email.orEmpty(),
                            role = "user",
                            walletBalance = User.DEFAULT_DEMO_BALANCE
                        )
                    )
                }
            }
    }

    private fun showTopUpWalletDialog() {
        if (!isAdded) return
        val uid = auth.currentUser?.uid ?: return

        val amounts = listOf(250.0, 500.0, 1000.0, 2500.0)
        val labels = arrayOf("+250 ₺ Yükle", "+500 ₺ Yükle", "+1.000 ₺ Yükle", "+2.500 ₺ Yükle")

        MaterialAlertDialogBuilder(requireContext())
            .setTitle("EventTix Cüzdan Bakiye Yükle")
            .setItems(labels) { _, which ->
                val addAmount = amounts[which]
                val userRef = db.collection("users").document(uid)
                db.runTransaction { transaction ->
                    val snap = transaction.get(userRef)
                    val existing = snap.getDouble("walletBalance") ?: User.DEFAULT_DEMO_BALANCE
                    val updated = existing + addAmount
                    transaction.update(userRef, "walletBalance", updated)
                    updated
                }.addOnSuccessListener { newBalance ->
                    if (isAdded) {
                        Toast.makeText(
                            requireContext(),
                            String.format(
                                turkishLocale,
                                "%.0f ₺ yüklendi! Güncel bakiye: %.2f ₺",
                                addAmount,
                                newBalance
                            ),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }.addOnFailureListener { e ->
                    if (isAdded) {
                        Toast.makeText(
                            requireContext(),
                            "Bakiye yüklenemedi: ${e.localizedMessage}",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
            .setNegativeButton("İptal", null)
            .show()
    }

    private fun bindUser(user: User) {
        val displayName = user.fullName.ifBlank { "İsimsiz Kullanıcı" }
        binding.tvHeaderName.text = displayName
        binding.tvFullName.text = displayName
        binding.tvEmail.text = user.email.ifBlank { "-" }
        binding.tvAvatarInitials.text = extractInitials(displayName)
        binding.tvWalletBalance.text = String.format(turkishLocale, "%,.2f ₺", user.walletBalance)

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
        profileListener?.remove()
        profileListener = null
        _binding = null
    }
}
