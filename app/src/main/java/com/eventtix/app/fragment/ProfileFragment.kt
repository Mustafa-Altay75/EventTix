package com.eventtix.app.fragment

import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.util.Patterns
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.fragment.app.Fragment
import com.eventtix.app.LoginActivity
import com.eventtix.app.R
import com.eventtix.app.data.CartManager
import com.eventtix.app.databinding.DialogChangeEmailBinding
import com.eventtix.app.databinding.DialogChangePasswordBinding
import com.eventtix.app.databinding.DialogEditProfileNameBinding
import com.eventtix.app.databinding.FragmentProfileBinding
import com.eventtix.app.model.User
import com.eventtix.app.util.FirestoreBackupHelper
import com.eventtix.app.util.ThemePreferences
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.UserProfileChangeRequest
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
    private var currentUserData: User? = null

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
        binding.btnEditName.setOnClickListener {
            showEditNameDialog()
        }

        binding.btnChangeEmail.setOnClickListener {
            showChangeEmailDialog()
        }

        binding.btnChangePassword.setOnClickListener {
            showChangePasswordDialog()
        }

        binding.btnExportFirestoreBackup.setOnClickListener {
            exportFirestoreBackup()
        }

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

                val authEmail = currentUser.email.orEmpty()
                if (document != null && document.exists()) {
                    // Eski demo hesaplarında walletBalance alanı yoksa 1500 TL olarak başlat
                    if (!document.contains("walletBalance")) {
                        document.reference.update("walletBalance", User.DEFAULT_DEMO_BALANCE)
                    }
                    val user = document.toObject(User::class.java)
                    if (user != null) {
                        val resolvedEmail = if (authEmail.isNotBlank() && !authEmail.equals(user.email, ignoreCase = true)) {
                            document.reference.update("email", authEmail)
                            authEmail
                        } else {
                            user.email.ifBlank { authEmail }
                        }
                        val resolvedBalance = document.getDouble("walletBalance") ?: User.DEFAULT_DEMO_BALANCE
                        currentWalletBalance = resolvedBalance
                        val resolvedUser = user.copy(
                            uid = user.uid.ifBlank { currentUser.uid },
                            email = resolvedEmail,
                            walletBalance = resolvedBalance
                        )
                        currentUserData = resolvedUser
                        bindUser(resolvedUser)
                    }
                } else {
                    currentWalletBalance = User.DEFAULT_DEMO_BALANCE
                    val fallbackUser = User(
                        uid = currentUser.uid,
                        fullName = currentUser.displayName.orEmpty().ifBlank { "Kullanıcı" },
                        email = authEmail,
                        role = "user",
                        walletBalance = User.DEFAULT_DEMO_BALANCE
                    )
                    currentUserData = fallbackUser
                    bindUser(fallbackUser)
                }
            }
    }

    private fun showEditNameDialog() {
        if (!isAdded) return
        val currentUser = auth.currentUser ?: return

        val dialogBinding = DialogEditProfileNameBinding.inflate(layoutInflater)
        dialogBinding.etFullName.setText(currentUserData?.fullName.orEmpty())

        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle("Ad Soyad Güncelle")
            .setView(dialogBinding.root)
            .setNegativeButton("İptal", null)
            .setPositiveButton("Kaydet", null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val newName = dialogBinding.etFullName.text?.toString()?.trim().orEmpty()
                if (newName.length < 2) {
                    dialogBinding.etFullName.error = "Geçerli bir ad soyad girin"
                    return@setOnClickListener
                }

                dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = false

                val profileRequest = UserProfileChangeRequest.Builder()
                    .setDisplayName(newName)
                    .build()
                currentUser.updateProfile(profileRequest)

                db.collection("users").document(currentUser.uid)
                    .update("fullName", newName)
                    .addOnSuccessListener {
                        if (isAdded) {
                            Toast.makeText(
                                requireContext(),
                                "Ad soyad bilginiz güncellendi.",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                        dialog.dismiss()
                    }
                    .addOnFailureListener { e ->
                        dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = true
                        if (isAdded) {
                            Toast.makeText(
                                requireContext(),
                                "Güncellenemedi: ${e.localizedMessage}",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
            }
        }

        dialog.show()
    }

    private fun showChangeEmailDialog() {
        if (!isAdded) return
        val currentUser = auth.currentUser ?: return
        val currentEmail = currentUser.email.orEmpty()

        val dialogBinding = DialogChangeEmailBinding.inflate(layoutInflater)
        dialogBinding.etNewEmail.setText(currentEmail)

        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle("E-posta Adresi Değiştir")
            .setView(dialogBinding.root)
            .setNegativeButton("İptal", null)
            .setPositiveButton("Doğrulama Gönder", null)
            .create()

        dialog.setOnShowListener {
            val positiveBtn = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            positiveBtn.setOnClickListener {
                val newEmail = dialogBinding.etNewEmail.text?.toString()?.trim().orEmpty()
                val password = dialogBinding.etCurrentPassword.text?.toString().orEmpty()

                if (!Patterns.EMAIL_ADDRESS.matcher(newEmail).matches()) {
                    dialogBinding.etNewEmail.error = "Geçerli bir e-posta adresi girin"
                    return@setOnClickListener
                }
                if (newEmail.equals(currentEmail, ignoreCase = true)) {
                    dialogBinding.etNewEmail.error = "Yeni e-posta mevcut adresinizden farklı olmalıdır"
                    return@setOnClickListener
                }
                if (password.isEmpty()) {
                    dialogBinding.etCurrentPassword.error = "Mevcut şifrenizi girin"
                    return@setOnClickListener
                }

                positiveBtn.isEnabled = false
                val credential = EmailAuthProvider.getCredential(currentEmail, password)
                currentUser.reauthenticate(credential)
                    .addOnSuccessListener {
                        currentUser.verifyBeforeUpdateEmail(newEmail)
                            .addOnSuccessListener {
                                dialog.dismiss()
                                if (isAdded) {
                                    MaterialAlertDialogBuilder(requireContext())
                                        .setTitle("Doğrulama E-postası Gönderildi")
                                        .setMessage(
                                            "$newEmail adresine doğrulama bağlantısı gönderildi.\n\n" +
                                                "E-postanızdaki bağlantıya tıklayıp onayladıktan sonra yeni e-posta adresinizle giriş yapabilirsiniz."
                                        )
                                        .setPositiveButton("Tamam", null)
                                        .show()
                                }
                            }
                            .addOnFailureListener { e ->
                                positiveBtn.isEnabled = true
                                if (isAdded) {
                                    Toast.makeText(
                                        requireContext(),
                                        "E-posta güncellenemedi: ${e.localizedMessage}",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            }
                    }
                    .addOnFailureListener { e ->
                        positiveBtn.isEnabled = true
                        dialogBinding.etCurrentPassword.error = "Mevcut şifre doğrulanamadı"
                        if (isAdded) {
                            Toast.makeText(
                                requireContext(),
                                "Kimlik doğrulama başarısız: ${e.localizedMessage}",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
            }
        }

        dialog.show()
    }

    private fun showChangePasswordDialog() {
        if (!isAdded) return
        val currentUser = auth.currentUser ?: return
        val currentEmail = currentUser.email.orEmpty()

        val dialogBinding = DialogChangePasswordBinding.inflate(layoutInflater)

        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle("Şifre Değiştir / Sıfırla")
            .setView(dialogBinding.root)
            .setNegativeButton("İptal", null)
            .setPositiveButton("Şifreyi Güncelle", null)
            .create()

        dialogBinding.btnSendResetEmail.setOnClickListener {
            if (currentEmail.isBlank()) {
                Toast.makeText(requireContext(), "Kayıtlı e-posta adresi bulunamadı.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            dialogBinding.btnSendResetEmail.isEnabled = false
            auth.sendPasswordResetEmail(currentEmail)
                .addOnSuccessListener {
                    dialog.dismiss()
                    if (isAdded) {
                        Toast.makeText(
                            requireContext(),
                            "Şifre sıfırlama bağlantısı $currentEmail adresine gönderildi.",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
                .addOnFailureListener { e ->
                    dialogBinding.btnSendResetEmail.isEnabled = true
                    if (isAdded) {
                        Toast.makeText(
                            requireContext(),
                            "Sıfırlama e-postası gönderilemedi: ${e.localizedMessage}",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
        }

        dialog.setOnShowListener {
            val positiveBtn = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            positiveBtn.setOnClickListener {
                val currentPassword = dialogBinding.etCurrentPassword.text?.toString().orEmpty()
                val newPassword = dialogBinding.etNewPassword.text?.toString().orEmpty()
                val confirmPassword = dialogBinding.etConfirmPassword.text?.toString().orEmpty()

                if (currentPassword.isEmpty()) {
                    dialogBinding.etCurrentPassword.error = "Mevcut şifrenizi girin"
                    return@setOnClickListener
                }
                if (newPassword.length < 6) {
                    dialogBinding.etNewPassword.error = "Yeni şifre en az 6 karakter olmalıdır"
                    return@setOnClickListener
                }
                if (newPassword != confirmPassword) {
                    dialogBinding.etConfirmPassword.error = "Yeni şifreler eşleşmiyor"
                    return@setOnClickListener
                }

                positiveBtn.isEnabled = false
                val credential = EmailAuthProvider.getCredential(currentEmail, currentPassword)
                currentUser.reauthenticate(credential)
                    .addOnSuccessListener {
                        currentUser.updatePassword(newPassword)
                            .addOnSuccessListener {
                                dialog.dismiss()
                                if (isAdded) {
                                    Toast.makeText(
                                        requireContext(),
                                        "Şifreniz başarıyla güncellendi.",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                            .addOnFailureListener { e ->
                                positiveBtn.isEnabled = true
                                if (isAdded) {
                                    Toast.makeText(
                                        requireContext(),
                                        "Şifre güncellenemedi: ${e.localizedMessage}",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            }
                    }
                    .addOnFailureListener { e ->
                        positiveBtn.isEnabled = true
                        dialogBinding.etCurrentPassword.error = "Mevcut şifre hatalı"
                        if (isAdded) {
                            Toast.makeText(
                                requireContext(),
                                "Kimlik doğrulama başarısız: ${e.localizedMessage}",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
            }
        }

        dialog.show()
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

        binding.cardAdminBackup.visibility = if (isAdmin) View.VISIBLE else View.GONE
        binding.cardWallet.visibility = if (isAdmin) View.GONE else View.VISIBLE
        binding.btnDeactivateAccount.visibility = if (isAdmin) View.GONE else View.VISIBLE
        binding.tvDeactivateHint.visibility = if (isAdmin) View.GONE else View.VISIBLE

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

    private fun exportFirestoreBackup() {
        if (!isAdded) return
        val email = auth.currentUser?.email.orEmpty()
        setLoading(true)
        binding.btnExportFirestoreBackup.isEnabled = false

        FirestoreBackupHelper.exportAllCollectionsToJson(
            context = requireContext(),
            db = db,
            exportedByEmail = email,
            onSuccess = { result ->
                if (!isAdded || _binding == null) return@exportAllCollectionsToJson
                setLoading(false)
                binding.btnExportFirestoreBackup.isEnabled = true

                val summaryLines = result.countsByCollection.entries.joinToString("\n") { (name, count) ->
                    "• $name: $count kayıt"
                }

                MaterialAlertDialogBuilder(requireContext())
                    .setTitle("Veritabanı Yedeği Kaydedildi")
                    .setMessage(
                        "Dosya: ${result.locationDescription}\n" +
                            "Toplam: ${result.totalDocuments} doküman\n\n" +
                            summaryLines
                    )
                    .setPositiveButton("Tamam", null)
                    .show()
            },
            onError = { e ->
                if (!isAdded || _binding == null) return@exportAllCollectionsToJson
                setLoading(false)
                binding.btnExportFirestoreBackup.isEnabled = true
                Toast.makeText(
                    requireContext(),
                    "Veritabanı yedeği alınamadı: ${e.localizedMessage}",
                    Toast.LENGTH_LONG
                ).show()
            }
        )
    }

    private fun setLoading(isLoading: Boolean) {
        if (_binding == null) return
        binding.progressBarProfile.visibility = if (isLoading) View.VISIBLE else View.GONE
        binding.btnEditName.isEnabled = !isLoading
        binding.btnChangeEmail.isEnabled = !isLoading
        binding.btnChangePassword.isEnabled = !isLoading
        binding.btnExportFirestoreBackup.isEnabled = !isLoading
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
