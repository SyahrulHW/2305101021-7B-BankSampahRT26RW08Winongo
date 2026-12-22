package com.example.uts

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.CheckBox
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener

class PendingVerificationActivity : AppCompatActivity() {

    private val dbRef = FirebaseDatabase.getInstance("https://banksampah-rt26-winongo-default-rtdb.asia-southeast1.firebasedatabase.app").reference
    private var verificationListener: ValueEventListener? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_pending_verification)

        val sharedPref = getSharedPreferences("BankSampahPrefs", Context.MODE_PRIVATE)
        val nama = sharedPref.getString("pendingCurrentName", "Warga") ?: "Warga"
        val houseKey = sharedPref.getString("pendingCurrentHouse", "") ?: ""
        val rawPassword = sharedPref.getString("pendingRawPassword", houseKey) ?: houseKey

        val tvPendingDetail = findViewById<TextView>(R.id.tvPendingDetail)
        val cbShowPendingPassword = findViewById<CheckBox>(R.id.cbShowPendingPassword)
        val btnCekStatus = findViewById<Button>(R.id.btnCekStatus)
        val btnKembaliLogin = findViewById<Button>(R.id.btnKembaliLogin)

        fun updateDetailText(showPass: Boolean) {
            val maskedPass = "•".repeat(rawPassword.length.coerceAtLeast(6))
            val displayedPass = if (showPass) rawPassword else maskedPass
            tvPendingDetail.text =
                "Halo $nama, password ($displayedPass) telah masuk ke database dan sedang menunggu verifikasi dari Pengurus RT 26 / Admin.\n\nHalaman ini akan masuk otomatis begitu diverifikasi."
        }

        updateDetailText(false)

        cbShowPendingPassword.setOnCheckedChangeListener { _, isChecked ->
            updateDetailText(isChecked)
        }

        if (houseKey.isNotEmpty()) {
            verificationListener = object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    val isVerified = snapshot.child("verified").getValue(Boolean::class.java) ?: false
                    if (isVerified) {
                        Toast.makeText(this@PendingVerificationActivity, "Akun diverifikasi Admin! Selamat datang.", Toast.LENGTH_SHORT).show()
                        sharedPref.edit().apply {
                            putBoolean("isLoggedIn", true)
                            putString("userName", nama)
                            putString("userRole", "Warga")
                            apply()
                        }
                        startActivity(Intent(this@PendingVerificationActivity, MainActivity::class.java))
                        finish()
                    }
                }

                override fun onCancelled(error: DatabaseError) {}
            }
            dbRef.child("users_rt26").child(houseKey).addValueEventListener(verificationListener!!)
        }

        btnCekStatus.setOnClickListener {
            dbRef.child("users_rt26").child(houseKey).get().addOnSuccessListener { snapshot ->
                val isVerified = snapshot.child("verified").getValue(Boolean::class.java) ?: false
                if (!isVerified) {
                    Toast.makeText(this, "Belum diverifikasi oleh Pengurus RT 26 / Admin.", Toast.LENGTH_SHORT).show()
                }
            }
        }

        btnKembaliLogin.setOnClickListener {
            finish()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        val sharedPref = getSharedPreferences("BankSampahPrefs", Context.MODE_PRIVATE)
        val houseKey = sharedPref.getString("pendingCurrentHouse", "") ?: ""
        if (houseKey.isNotEmpty() && verificationListener != null) {
            dbRef.child("users_rt26").child(houseKey).removeEventListener(verificationListener!!)
        }
    }
}