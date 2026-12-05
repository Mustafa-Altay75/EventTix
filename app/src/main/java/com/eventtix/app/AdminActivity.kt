package com.eventtix.app

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import com.eventtix.app.data.CartManager
import com.eventtix.app.databinding.ActivityAdminBinding
import com.eventtix.app.fragment.AdminAnalyticsFragment
import com.eventtix.app.fragment.AdminEventsFragment
import com.eventtix.app.fragment.AdminOrdersFragment
import com.eventtix.app.fragment.AdminUsersFragment
import com.eventtix.app.fragment.ProfileFragment
import com.eventtix.app.util.ThemePreferences
import com.google.firebase.auth.FirebaseAuth

class AdminActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAdminBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityAdminBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.adminRoot) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            WindowInsetsCompat.CONSUMED
        }

        setupToolbar()
        setupBottomNavigation()

        if (savedInstanceState == null) {
            binding.adminBottomNav.selectedItemId = R.id.admin_nav_analytics
        }
    }

    private fun setupToolbar() {
        binding.adminToolbar.setOnMenuItemClickListener { menuItem ->
            when (menuItem.itemId) {
                R.id.action_admin_theme -> {
                    val currentlyDark = ThemePreferences.isDarkModeEnabled(this)
                    ThemePreferences.setDarkModeEnabled(this, !currentlyDark)
                    true
                }
                R.id.action_admin_logout -> {
                    CartManager.clearCart()
                    FirebaseAuth.getInstance().signOut()
                    Toast.makeText(this, "Admin oturumu kapatıldı.", Toast.LENGTH_SHORT).show()
                    val intent = Intent(this, LoginActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                    }
                    startActivity(intent)
                    finish()
                    true
                }
                else -> false
            }
        }
    }

    private fun setupBottomNavigation() {
        binding.adminBottomNav.setOnItemSelectedListener { item ->
            val fragment: Fragment = when (item.itemId) {
                R.id.admin_nav_analytics -> AdminAnalyticsFragment()
                R.id.admin_nav_events -> AdminEventsFragment()
                R.id.admin_nav_orders -> AdminOrdersFragment()
                R.id.admin_nav_users -> AdminUsersFragment()
                R.id.admin_nav_profile -> ProfileFragment()
                else -> return@setOnItemSelectedListener false
            }

            supportFragmentManager.beginTransaction()
                .replace(R.id.adminFragmentContainer, fragment)
                .commit()
            true
        }
    }
}
