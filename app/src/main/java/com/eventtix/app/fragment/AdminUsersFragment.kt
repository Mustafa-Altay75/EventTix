package com.eventtix.app.fragment

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import com.eventtix.app.adapter.AdminUserAdapter
import com.eventtix.app.databinding.FragmentAdminUsersBinding
import com.eventtix.app.model.User
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration

class AdminUsersFragment : Fragment() {

    private var _binding: FragmentAdminUsersBinding? = null
    private val binding get() = _binding!!

    private lateinit var auth: FirebaseAuth
    private lateinit var db: FirebaseFirestore
    private lateinit var adapter: AdminUserAdapter
    private var usersListener: ListenerRegistration? = null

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
            onToggleUserActive = { user -> toggleUserActiveStatus(user) }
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

    override fun onDestroyView() {
        super.onDestroyView()
        usersListener?.remove()
        usersListener = null
        _binding = null
    }
}
