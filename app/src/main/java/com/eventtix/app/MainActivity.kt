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
import com.eventtix.app.fragment.PlaceholderFragment

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding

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
                R.id.nav_orders -> PlaceholderFragment.newInstance(
                    title = getString(R.string.nav_orders),
                    message = "Biletlerim ve QR kod ekranı Aşama 4'te eklenecektir."
                )
                R.id.nav_profile -> PlaceholderFragment.newInstance(
                    title = getString(R.string.nav_profile),
                    message = "Profil ve hesap yönetimi ekranı Aşama 5'te eklenecektir."
                )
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
}
