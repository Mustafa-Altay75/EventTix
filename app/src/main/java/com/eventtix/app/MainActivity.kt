package com.eventtix.app

import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import com.eventtix.app.data.CartManager
import com.eventtix.app.databinding.ActivityMainBinding
import com.eventtix.app.fragment.CartFragment
import com.eventtix.app.fragment.EventsFragment
import com.eventtix.app.fragment.OrdersFragment
import com.eventtix.app.fragment.ProfileFragment
import com.eventtix.app.util.WaitlistHelper
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private var waitlistListeners: List<ListenerRegistration> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.main) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            WindowInsetsCompat.CONSUMED
        }

        setupBottomNavigation()

        if (savedInstanceState == null) {
            binding.bottomNav.selectedItemId = R.id.nav_events
        }
        updateCartBadge()
        startWaitlistObserver()
    }

    private fun startWaitlistObserver() {
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return
        waitlistListeners.forEach { it.remove() }
        waitlistListeners = WaitlistHelper.observeForUser(
            context = this,
            db = FirebaseFirestore.getInstance(),
            uid = uid
        )
    }

    override fun onResume() {
        super.onResume()
        updateCartBadge()
    }

    fun updateCartBadge() {
        val count = CartManager.getTotalItemCount()
        if (count > 0) {
            val badge = binding.bottomNav.getOrCreateBadge(R.id.nav_cart)
            badge.isVisible = true
            badge.number = count
        } else {
            binding.bottomNav.removeBadge(R.id.nav_cart)
        }
    }

    private fun setupBottomNavigation() {
        binding.bottomNav.setOnItemSelectedListener { item ->
            val fragment: Fragment = when (item.itemId) {
                R.id.nav_events -> EventsFragment()
                R.id.nav_cart -> CartFragment()
                R.id.nav_orders -> OrdersFragment()
                R.id.nav_profile -> ProfileFragment()
                else -> return@setOnItemSelectedListener false
            }

            replaceFragment(fragment)
            true
        }
    }

    private fun replaceFragment(fragment: Fragment) {
        supportFragmentManager.beginTransaction()
            .replace(R.id.fragmentContainer, fragment)
            .commit()
    }

    override fun onDestroy() {
        super.onDestroy()
        waitlistListeners.forEach { it.remove() }
        waitlistListeners = emptyList()
    }
}
