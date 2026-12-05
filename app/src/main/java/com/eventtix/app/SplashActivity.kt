package com.eventtix.app

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.animation.OvershootInterpolator
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import com.eventtix.app.databinding.ActivitySplashBinding
import com.eventtix.app.model.User
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore

class SplashActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySplashBinding
    private val handler = Handler(Looper.getMainLooper())
    private var navigated = false

    private val navigateRunnable = Runnable {
        proceedAfterSplash()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivitySplashBinding.inflate(layoutInflater)
        setContentView(binding.root)

        runIntroAnimation()
        handler.postDelayed(navigateRunnable, 1500L)
    }

    private fun runIntroAnimation() {
        binding.ivSplashLogo.apply {
            alpha = 0f
            scaleX = 0.65f
            scaleY = 0.65f
            animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(700L)
                .setInterpolator(OvershootInterpolator(1.3f))
                .start()
        }

        binding.tvSplashTitle.apply {
            alpha = 0f
            translationY = 24f
            animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(220L)
                .setDuration(550L)
                .start()
        }

        binding.tvSplashSubtitle.apply {
            alpha = 0f
            translationY = 18f
            animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(380L)
                .setDuration(500L)
                .start()
        }
    }

    private fun proceedAfterSplash() {
        if (navigated || isFinishing || isDestroyed) return

        val auth = FirebaseAuth.getInstance()
        val currentUser = auth.currentUser
        if (currentUser == null) {
            goTo(LoginActivity::class.java)
            return
        }

        FirebaseFirestore.getInstance()
            .collection("users")
            .document(currentUser.uid)
            .get()
            .addOnSuccessListener { doc ->
                if (isFinishing || isDestroyed) return@addOnSuccessListener
                val user = doc.toObject(User::class.java)
                if (user == null || !user.active) {
                    auth.signOut()
                    goTo(LoginActivity::class.java)
                } else if (user.role == "admin") {
                    goTo(AdminActivity::class.java)
                } else {
                    goTo(MainActivity::class.java)
                }
            }
            .addOnFailureListener {
                if (!isFinishing && !isDestroyed) {
                    goTo(LoginActivity::class.java)
                }
            }
    }

    private fun goTo(target: Class<*>) {
        if (navigated) return
        navigated = true
        startActivity(Intent(this, target))
        finish()
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacks(navigateRunnable)
    }
}
