package com.example.uts

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.database.FirebaseDatabase

class LoginActivity : AppCompatActivity() {

    private val dbRef = FirebaseDatabase.getInstance("https://banksampah-rt26-winongo-default-rtdb.asia-southeast1.firebasedatabase.app").reference

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val sharedPref = getSharedPreferences("BankSampahPrefs", Context.MODE_PRIVATE)
        if (sharedPref.getBoolean("isLoggedIn", false)) {
            startActivity(Intent(this, MainActivity::class.java))
            finish()
            return
        }

        setContentView(R.layout.activity_login)

        val rgRole = findViewById<RadioGroup>(R.id.rgRole)
        val rbAdmin = findViewById<RadioButton>(R.id.rbAdmin)
        val etNama = findViewById<EditText>(R.id.etNama)
        val etPassword = findViewById<EditText>(R.id.etPassword)
        val cbShowPassword = findViewById<CheckBox>(R.id.cbShowPassword)
        val tvLabelPassword = findViewById<TextView>(R.id.tvLabelPassword)
        val tvInfoPassword = findViewById<TextView>(R.id.tvInfoPassword)
        val btnLogin = findViewById<Button>(R.id.btnLogin)

        cbShowPassword.setOnCheckedChangeListener { _, isChecked ->
            if (isChecked) {
                etPassword.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            } else {
                etPassword.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            }
            etPassword.setSelection(etPassword.text.length)
        }

        rgRole.setOnCheckedChangeListener { _, checkedId ->
            if (checkedId == R.id.rbAdmin) {
                tvLabelPassword.text = "Password Pengurus RT / Admin"
                etPassword.hint = "Masukkan password pengurus"
                tvInfoPassword.visibility = View.GONE
            } else {
                tvLabelPassword.text = "Password (Masukkan Nomor Rumah)"
                etPassword.hint = "Contoh: No. 12"
                tvInfoPassword.visibility = View.VISIBLE
            }
        }

        btnLogin.setOnClickListener {
            val nama = etNama.text.toString().trim()
            val password = etPassword.text.toString().trim()

            if (nama.isEmpty()) {
                Toast.makeText(this, "Silakan isi nama lengkap Anda", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            if (password.isEmpty()) {
                Toast.makeText(this, "Silakan isi password terlebih dahulu", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            if (rbAdmin.isChecked) {
                if (password == "Pengurus RT26 RW08") {
                    sharedPref.edit().apply {
                        putBoolean("isLoggedIn", true)
                        putString("userName", nama)
                        putString("userRole", "Admin")
                        apply()
                    }
                    startActivity(Intent(this, MainActivity::class.java))
                    finish()
                } else {
                    Toast.makeText(this, "Password Pengurus RT / Admin salah!", Toast.LENGTH_SHORT).show()
                }
            } else {
                val houseKey = password.uppercase().replace(".", "").replace(" ", "_")
                btnLogin.isEnabled = false
                btnLogin.text = "Menghubungkan ke Database..."

                dbRef.child("users_rt26").child(houseKey).get()
                    .addOnSuccessListener { snapshot ->
                        btnLogin.isEnabled = true
                        btnLogin.text = "Masuk Aplikasi"

                        val isVerified = snapshot.child("verified").getValue(Boolean::class.java) ?: false

                        if (isVerified) {
                            sharedPref.edit().apply {
                                putBoolean("isLoggedIn", true)
                                putString("userName", nama)
                                putString("userRole", "Warga")
                                apply()
                            }
                            startActivity(Intent(this, MainActivity::class.java))
                            finish()
                        } else {
                            val userData = mapOf(
                                "houseKey" to houseKey,
                                "rawPassword" to password,
                                "nama" to nama,
                                "verified" to false
                            )
                            dbRef.child("users_rt26").child(houseKey).setValue(userData)
                                .addOnSuccessListener {
                                    sharedPref.edit().apply {
                                        putString("pendingCurrentName", nama)
                                        putString("pendingCurrentHouse", houseKey)
                                        putString("pendingRawPassword", password)
                                        apply()
                                    }
                                    startActivity(Intent(this, PendingVerificationActivity::class.java))
                                }
                                .addOnFailureListener { e ->
                                    Toast.makeText(this, "Gagal menyimpan ke database: ${e.message}", Toast.LENGTH_LONG).show()
                                }
                        }
                    }
                    .addOnFailureListener { e ->
                        btnLogin.isEnabled = true
                        btnLogin.text = "Masuk Aplikasi"
                        Toast.makeText(this, "Koneksi Firebase gagal: ${e.message}", Toast.LENGTH_LONG).show()
                    }
            }
        }
    }
}