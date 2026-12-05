package com.eventtix.app.fragment

import android.os.Bundle
import android.util.Patterns
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import com.eventtix.app.adapter.AdminUserAdapter
import com.eventtix.app.databinding.DialogAdminEditUserBinding
import com.eventtix.app.databinding.FragmentAdminUsersBinding
import com.eventtix.app.model.User
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import java.util.Locale

class AdminUsersFragment : Fragment() {

    private var _binding: FragmentAdminUsersBinding? = null
    private val binding get() = _binding!!

    private lateinit var auth: FirebaseAuth
    private lateinit var db: FirebaseFirestore
    private lateinit var adapter: AdminUserAdapter
    private var usersListener: ListenerRegistration? = null

    private val roles = listOf("user", "admin")

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentAdminUsersBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        auth = FirebaseAuth.getInstance()
        db = FirebaseFirestore.getInstance()

        setupRecyclerView()
        observeAllUsers()
    }

    private fun setupRecyclerView() {
        adapter = AdminUserAdapter(
            currentAdminUid = auth.currentUser?.uid,
            onEditUser = { user -> showEditUserDialog(user) },
            onToggleUserActive = { user -> toggleUserActiveStatus(user) },
            onDeleteUser = { user -> confirmDeleteUser(user) }
        )

        binding.rvAdminUsers.apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = this@AdminUsersFragment.adapter
        }
    }

    private fun observeAllUsers() {
        binding.progressBar.visibility = View.VISIBLE
        usersListener?.remove()
        usersListener = db.collection("users")
            .addSnapshotListener { snapshots, error ->
                if (!isAdded || _binding == null) return@addSnapshotListener
                binding.progressBar.visibility = View.GONE

                if (error != null) {
                    Toast.makeText(
                        requireContext(),
                        "Kullanıcılar yüklenemedi: ${error.localizedMessage}",
                        Toast.LENGTH_LONG
                    ).show()
                    return@addSnapshotListener
                }

                val users = snapshots?.documents
                    ?.mapNotNull { doc ->
                        val user = doc.toObject(User::class.java) ?: return@mapNotNull null
                        if (user.uid.isBlank()) user.copy(uid = doc.id) else user
                    }
                    ?.sortedByDescending { it.createdAt }
                    ?: emptyList()

                adapter.submitList(users)
                binding.tvEmptyState.visibility = if (users.isEmpty()) View.VISIBLE else View.GONE
            }
    }

    private fun showEditUserDialog(user: User) {
        if (!isAdded) return
        val isSelf = user.uid == auth.currentUser?.uid

        val dialogBinding = DialogAdminEditUserBinding.inflate(layoutInflater)
        val roleAdapter = ArrayAdapter(
            requireContext(),
            android.R.layout.simple_dropdown_item_1line,
            roles
        )
        dialogBinding.actvRole.setAdapter(roleAdapter)

        dialogBinding.etFullName.setText(user.fullName)
        dialogBinding.etEmail.setText(user.email)
        dialogBinding.actvRole.setText(
            if (user.role.equals("admin", ignoreCase = true)) "admin" else "user",
            false
        )
        val balanceText = if (user.walletBalance % 1.0 == 0.0) {
            user.walletBalance.toLong().toString()
        } else {
            String.format(Locale.US, "%.2f", user.walletBalance)
        }
        dialogBinding.etWalletBalance.setText(balanceText)
        dialogBinding.switchActive.isChecked = user.active

        if (isSelf) {
            dialogBinding.tilRole.isEnabled = false
            dialogBinding.actvRole.isEnabled = false
            dialogBinding.switchActive.isEnabled = false
        }

        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle("Kullanıcı Bilgilerini Güncelle")
            .setView(dialogBinding.root)
            .setNegativeButton("İptal", null)
            .setPositiveButton("Kaydet", null)
            .create()

        dialog.setOnShowListener {
            val saveButton = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            saveButton.setOnClickListener {
                val fullName = dialogBinding.etFullName.text?.toString()?.trim().orEmpty()
                val email = dialogBinding.etEmail.text?.toString()?.trim().orEmpty()
                val role = dialogBinding.actvRole.text?.toString()?.trim()?.lowercase(Locale.ROOT).orEmpty()
                val walletStr = dialogBinding.etWalletBalance.text?.toString()?.trim().orEmpty()
                val active = if (isSelf) user.active else dialogBinding.switchActive.isChecked

                if (fullName.length < 2) {
                    dialogBinding.etFullName.error = "Geçerli bir ad soyad girin"
                    return@setOnClickListener
                }
                if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
                    dialogBinding.etEmail.error = "Geçerli bir e-posta girin"
                    return@setOnClickListener
                }
                if (role !in roles) {
                    dialogBinding.actvRole.error = "Rol 'user' veya 'admin' olmalıdır"
                    return@setOnClickListener
                }
                val walletBalance = walletStr.replace(',', '.').toDoubleOrNull()
                if (walletBalance == null || walletBalance < 0.0) {
                    dialogBinding.etWalletBalance.error = "Geçerli bir bakiye girin"
                    return@setOnClickListener
                }

                saveButton.isEnabled = false
                val updates = mapOf(
                    "fullName" to fullName,
                    "email" to email,
                    "role" to if (isSelf) user.role else role,
                    "walletBalance" to walletBalance,
                    "active" to active
                )

                db.collection("users").document(user.uid)
                    .update(updates)
                    .addOnSuccessListener {
                        if (isAdded) {
                            Toast.makeText(
                                requireContext(),
                                "$fullName bilgileri güncellendi.",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                        dialog.dismiss()
                    }
                    .addOnFailureListener { e ->
                        saveButton.isEnabled = true
                        if (isAdded) {
                            Toast.makeText(
                                requireContext(),
                                "Kullanıcı güncellenemedi: ${e.localizedMessage}",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
            }
        }

        dialog.show()
    }

    private fun toggleUserActiveStatus(user: User) {
        val newActive = !user.active
        db.collection("users").document(user.uid)
            .update("active", newActive)
            .addOnSuccessListener {
                if (isAdded) {
                    val statusText = if (newActive) "aktif" else "pasif"
                    Toast.makeText(
                        requireContext(),
                        "${user.fullName.ifBlank { user.email }} $statusText duruma getirildi.",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
            .addOnFailureListener { e ->
                if (isAdded) {
                    Toast.makeText(
                        requireContext(),
                        "Kullanıcı durumu güncellenemedi: ${e.localizedMessage}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
    }

    private fun confirmDeleteUser(user: User) {
        if (!isAdded) return
        if (user.uid == auth.currentUser?.uid) {
            Toast.makeText(requireContext(), "Kendi yönetici hesabınızı silemezsiniz.", Toast.LENGTH_SHORT).show()
            return
        }

        val displayName = user.fullName.ifBlank { user.email }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Kullanıcı Hesabını Sil")
            .setMessage(
                "\"$displayName\" (${user.email}) kullanıcı kaydını kalıcı olarak silmek istediğinize emin misiniz?\n\n" +
                    "Silinen kullanıcı sisteme tekrar giriş yapamaz."
            )
            .setNegativeButton("Vazgeç", null)
            .setPositiveButton("Sil") { _, _ ->
                db.collection("users").document(user.uid)
                    .delete()
                    .addOnSuccessListener {
                        if (isAdded) {
                            Toast.makeText(
                                requireContext(),
                                "$displayName hesabı silindi.",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                    .addOnFailureListener { e ->
                        if (isAdded) {
                            Toast.makeText(
                                requireContext(),
                                "Kullanıcı silinemedi: ${e.localizedMessage}",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
            }
            .show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        usersListener?.remove()
        usersListener = null
        _binding = null
    }
}
