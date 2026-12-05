package com.eventtix.app

import android.content.Intent
import android.os.Bundle
import android.util.Patterns
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.eventtix.app.databinding.ActivityLoginBinding
import com.eventtix.app.model.User
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore

class LoginActivity : AppCompatActivity() {

    private lateinit var binding: ActivityLoginBinding
    private lateinit var auth: FirebaseAuth
    private lateinit var db: FirebaseFirestore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityLoginBinding.inflate(layoutInflater)
        setContentView(binding.root)

        auth = FirebaseAuth.getInstance()
        db = FirebaseFirestore.getInstance()

        binding.btnLogin.setOnClickListener {
            loginUser()
        }

        binding.tvForgotPassword.setOnClickListener {
            sendPasswordReset()
        }

        binding.tvGoToRegister.setOnClickListener {
            startActivity(Intent(this, RegisterActivity::class.java))
        }
    }

    private fun loginUser() {
        val email = binding.etEmail.text.toString().trim()
        val password = binding.etPassword.text.toString().trim()

        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            binding.etEmail.error = "Geçerli bir e-posta girin"
            return
        }
        if (password.isEmpty()) {
            binding.etPassword.error = "Şifre boş bırakılamaz"
            return
        }

        setLoading(true)

        auth.signInWithEmailAndPassword(email, password)
            .addOnSuccessListener { result ->
                val uid = result.user?.uid ?: return@addOnSuccessListener
                checkUserRoleAndStatus(uid)
            }
            .addOnFailureListener { e ->
                setLoading(false)
                Toast.makeText(this, "Giriş başarısız: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
            }
    }

    private fun checkUserRoleAndStatus(uid: String) {
        db.collection("users").document(uid).get()
            .addOnSuccessListener { document ->
                setLoading(false)
                val user = document.toObject(User::class.java)

                if (user == null) {
                    auth.signOut()
                    Toast.makeText(this, "Kullanıcı kaydı veritabanında bulunamadı.", Toast.LENGTH_LONG).show()
                    return@addOnSuccessListener
                }

                if (!user.active) {
                    auth.signOut()
                    Toast.makeText(this, "Hesabınız pasifleştirilmiştir. Yöneticiyle iletişime geçin.", Toast.LENGTH_LONG).show()
                    return@addOnSuccessListener
                }

                // E-posta değişikliği doğrulandıysa Firestore kaydını güncel tut
                val verifiedAuthEmail = auth.currentUser?.email.orEmpty()
                if (verifiedAuthEmail.isNotBlank() && !verifiedAuthEmail.equals(user.email, ignoreCase = true)) {
                    document.reference.update("email", verifiedAuthEmail)
                }

                if (user.role == "admin") {
                    Toast.makeText(this, "Hoş geldin Admin (${user.fullName})", Toast.LENGTH_SHORT).show()
                    startActivity(Intent(this, AdminActivity::class.java))
                } else {
                    Toast.makeText(this, "Hoş geldin ${user.fullName}", Toast.LENGTH_SHORT).show()
                    startActivity(Intent(this, MainActivity::class.java))
                }
                finish()
            }
            .addOnFailureListener { e ->
                setLoading(false)
                Toast.makeText(this, "Kullanıcı bilgisi okunamadı: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
            }
    }

    private fun sendPasswordReset() {
        val email = binding.etEmail.text.toString().trim()
        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            Toast.makeText(this, "Şifre sıfırlamak için önce geçerli e-posta adresinizi yazın", Toast.LENGTH_LONG).show()
            return
        }

        auth.sendPasswordResetEmail(email)
            .addOnSuccessListener {
                Toast.makeText(this, "Şifre sıfırlama bağlantısı $email adresine gönderildi.", Toast.LENGTH_LONG).show()
            }
            .addOnFailureListener { e ->
                Toast.makeText(this, "Gönderilemedi: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
            }
    }

    private fun setLoading(isLoading: Boolean) {
        binding.progressBar.visibility = if (isLoading) View.VISIBLE else View.GONE
        binding.btnLogin.isEnabled = !isLoading
    }
}