package com.example.uts

import android.Manifest
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private val CHANNEL_ID = "jadwal_sampah_rt26"
    private val dbRef = FirebaseDatabase.getInstance("https://banksampah-rt26-winongo-default-rtdb.asia-southeast1.firebasedatabase.app").reference

    data class JadwalItem(
        val id: String = "",
        val tanggal: String = "",
        val jam: String = "",
        val status: String = "",
        val timestamp: Long = 0L
    )

    private var editingJadwalId: String? = null
    private val selectedCalendar: Calendar = Calendar.getInstance()
    private val currentJadwalList = mutableListOf<JadwalItem>()

    private val statusOptions = listOf(
        "Terjadwal (Pengingat H-1 Aktif)",
        "Menunggu Pengumpulan di Gudang Pak RT",
        "Sedang Dilakukan Pemilahan Sampah",
        "Selesai Dipilah & Sudah Dijual ke Pengepul"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        createNotificationChannel()
        requestNotificationPermission()

        val sharedPref = getSharedPreferences("BankSampahPrefs", Context.MODE_PRIVATE)
        val userName = sharedPref.getString("userName", "Warga RT 26") ?: "Warga RT 26"
        val userRole = sharedPref.getString("userRole", "Warga") ?: "Warga"

        val tvWelcome = findViewById<TextView>(R.id.tvWelcome)
        val tvRoleBadge = findViewById<TextView>(R.id.tvRoleBadge)
        val containerJadwalList = findViewById<LinearLayout>(R.id.containerJadwalList)
        val tvEmptyJadwal = findViewById<TextView>(R.id.tvEmptyJadwal)
        val layoutAdminPanel = findViewById<LinearLayout>(R.id.layoutAdminPanel)

        val containerPendingWarga = findViewById<LinearLayout>(R.id.containerPendingWarga)
        val tvNoPending = findViewById<TextView>(R.id.tvNoPending)
        val tvDaftarTerverifikasi = findViewById<TextView>(R.id.tvDaftarTerverifikasi)

        val tvFormJadwalTitle = findViewById<TextView>(R.id.tvFormJadwalTitle)
        val etInputTanggal = findViewById<EditText>(R.id.etInputTanggal)
        val etInputJam = findViewById<EditText>(R.id.etInputJam)
        val spStatusJadwal = findViewById<Spinner>(R.id.spStatusJadwal)
        val btnSimpanJadwal = findViewById<Button>(R.id.btnSimpanJadwal)
        val btnBatalEdit = findViewById<Button>(R.id.btnBatalEdit)
        val btnTestNotifWarga = findViewById<Button>(R.id.btnTestNotifWarga)
        val btnLogout = findViewById<Button>(R.id.btnLogout)

        tvWelcome.text = "Halo, $userName"
        tvRoleBadge.text = "Role: $userRole • RT 26 RW 08 Kel. Winongo"

        val spinnerAdapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, statusOptions)
        spStatusJadwal.adapter = spinnerAdapter

        // POPUP KALENDER (DatePickerDialog)
        etInputTanggal.setOnClickListener {
            val year = selectedCalendar.get(Calendar.YEAR)
            val month = selectedCalendar.get(Calendar.MONTH)
            val day = selectedCalendar.get(Calendar.DAY_OF_MONTH)

            DatePickerDialog(
                this,
                { _, selectedYear, selectedMonth, selectedDay ->
                    selectedCalendar.set(selectedYear, selectedMonth, selectedDay)
                    val indoLocale = Locale("id", "ID")
                    val sdf = SimpleDateFormat("EEEE, dd MMMM yyyy", indoLocale)
                    etInputTanggal.setText(sdf.format(selectedCalendar.time))
                },
                year,
                month,
                day
            ).show()
        }

        // POPUP JAM MULAI & SELESAI (TimePickerDialog)
        etInputJam.setOnClickListener {
            val startPicker = TimePickerDialog(
                this,
                { _, startHour, startMinute ->
                    val jamMulai = String.format(Locale.getDefault(), "%02d.%02d", startHour, startMinute)
                    val endPicker = TimePickerDialog(
                        this,
                        { _, endHour, endMinute ->
                            val jamSelesai = String.format(Locale.getDefault(), "%02d.%02d", endHour, endMinute)
                            etInputJam.setText("$jamMulai - $jamSelesai WIB")
                        },
                        (startHour + 2) % 24,
                        startMinute,
                        true
                    )
                    endPicker.setTitle("Pilih Jam Selesai Pengumpulan")
                    endPicker.show()
                },
                8,
                0,
                true
            )
            startPicker.setTitle("Pilih Jam Mulai Pengumpulan")
            startPicker.show()
        }

        fun resetFormJadwal() {
            editingJadwalId = null
            tvFormJadwalTitle.text = "TAMBAH JADWAL PENGUMPULAN BARU"
            btnSimpanJadwal.text = "Tambah Jadwal & Kirim Notif H-1"
            btnBatalEdit.visibility = View.GONE
            etInputTanggal.text.clear()
            etInputJam.text.clear()
            spStatusJadwal.setSelection(0)
        }

        // READ REAL-TIME DARI FIREBASE: Node "jadwal_rt26"
        dbRef.child("jadwal_rt26").addValueEventListener(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                currentJadwalList.clear()
                containerJadwalList.removeAllViews()

                for (child in snapshot.children) {
                    val item = child.getValue(JadwalItem::class.java)
                    if (item != null) {
                        currentJadwalList.add(item)
                    }
                }
                currentJadwalList.sortByDescending { it.timestamp }

                if (currentJadwalList.isEmpty()) {
                    tvEmptyJadwal.visibility = View.VISIBLE
                    return
                } else {
                    tvEmptyJadwal.visibility = View.GONE
                }

                for (item in currentJadwalList) {
                    val card = LinearLayout(this@MainActivity).apply {
                        orientation = LinearLayout.VERTICAL
                        setBackgroundColor(0xFF18181B.toInt())
                        setPadding(36, 32, 36, 32)
                        val params = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        )
                        params.setMargins(0, 0, 0, 24)
                        layoutParams = params
                    }

                    val tvTgl = TextView(this@MainActivity).apply {
                        text = item.tanggal
                        textSize = 16.sp
                                setTextColor(0xFFFFFFFF.toInt())
                        setTypeface(null, android.graphics.Typeface.BOLD)
                    }

                    val tvJam = TextView(this@MainActivity).apply {
                        text = "Pukul ${item.jam}"
                        textSize = 13.sp
                                setTextColor(0xFFE4E4E7.toInt())
                        setPadding(0, 6, 0, 0)
                    }

                    val tvStatus = TextView(this@MainActivity).apply {
                        text = "Status: ${item.status}"
                        textSize = 11.sp
                                setTextColor(0xFFFFFFFF.toInt())
                        setBackgroundColor(0xFF27272A.toInt())
                        setPadding(20, 10, 20, 10)
                        val p = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        )
                        p.setMargins(0, 16, 0, 0)
                        layoutParams = p
                    }

                    card.addView(tvTgl)
                    card.addView(tvJam)
                    card.addView(tvStatus)

                    if (userRole == "Admin") {
                        val actionRow = LinearLayout(this@MainActivity).apply {
                            orientation = LinearLayout.HORIZONTAL
                            val p = LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.MATCH_PARENT,
                                LinearLayout.LayoutParams.WRAP_CONTENT
                            )
                            p.setMargins(0, 20, 0, 0)
                            layoutParams = p
                        }

                        val btnEdit = Button(this@MainActivity).apply {
                            text = "Edit"
                            textSize = 11.sp
                                    setBackgroundColor(0xFF3F3F46.toInt())
                            setTextColor(0xFFFFFFFF.toInt())
                            val p = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                            p.setMargins(0, 0, 12, 0)
                            layoutParams = p
                            setOnClickListener {
                                editingJadwalId = item.id
                                tvFormJadwalTitle.text = "EDIT JADWAL PENGUMPULAN"
                                btnSimpanJadwal.text = "Simpan Perubahan"
                                btnBatalEdit.visibility = View.VISIBLE
                                etInputTanggal.setText(item.tanggal)
                                etInputJam.setText(item.jam)
                                val idx = statusOptions.indexOf(item.status)
                                if (idx >= 0) spStatusJadwal.setSelection(idx)
                                Toast.makeText(this@MainActivity, "Mode edit aktif di Panel Admin", Toast.LENGTH_SHORT).show()
                            }
                        }

                        val btnDelete = Button(this@MainActivity).apply {
                            text = "Hapus"
                            textSize = 11.sp
                                    setBackgroundColor(0xFFDC2626.toInt())
                            setTextColor(0xFFFFFFFF.toInt())
                            val p = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                            layoutParams = p
                            setOnClickListener {
                                AlertDialog.Builder(this@MainActivity)
                                    .setTitle("Hapus Jadwal")
                                    .setMessage("Yakin ingin menghapus jadwal ${item.tanggal} dari database?")
                                    .setPositiveButton("Hapus") { _, _ ->
                                        dbRef.child("jadwal_rt26").child(item.id).removeValue()
                                            .addOnSuccessListener {
                                                if (editingJadwalId == item.id) resetFormJadwal()
                                                Toast.makeText(this@MainActivity, "Jadwal dihapus dari database", Toast.LENGTH_SHORT).show()
                                            }
                                    }
                                    .setNegativeButton("Batal", null)
                                    .show()
                            }
                        }

                        actionRow.addView(btnEdit)
                        actionRow.addView(btnDelete)
                        card.addView(actionRow)
                    }

                    containerJadwalList.addView(card)
                }
            }

            override fun onCancelled(error: DatabaseError) {
                Toast.makeText(this@MainActivity, "Gagal memuat jadwal: ${error.message}", Toast.LENGTH_SHORT).show()
            }
        })

        // READ & VERIFIKASI REAL-TIME DARI FIREBASE: Node "users_rt26" (Khusus Admin)
        if (userRole == "Admin") {
            layoutAdminPanel.visibility = View.VISIBLE

            dbRef.child("users_rt26").addValueEventListener(object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    containerPendingWarga.removeAllViews()
                    var pendingCount = 0
                    var verifiedCount = 0

                    for (child in snapshot.children) {
                        val houseKey = child.child("houseKey").getValue(String::class.java) ?: ""
                        val rawPass = child.child("rawPassword").getValue(String::class.java) ?: houseKey
                        val wargaName = child.child("nama").getValue(String::class.java) ?: "Warga"
                        val isVerified = child.child("verified").getValue(Boolean::class.java) ?: false

                        if (isVerified) {
                            verifiedCount++
                        } else {
                            pendingCount++
                            val maskedHouse = "•".repeat(rawPass.length.coerceAtLeast(6))

                            val rowLayout = LinearLayout(this@MainActivity).apply {
                                orientation = LinearLayout.HORIZONTAL
                                gravity = Gravity.CENTER_VERTICAL
                                setPadding(0, 8, 0, 8)
                            }

                            val tvInfo = TextView(this@MainActivity).apply {
                                text = "$wargaName\nPassword: $maskedHouse"
                                textSize = 12.sp
                                        setTextColor(0xFF18181B.toInt())
                                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                            }

                            val cbLihatPass = CheckBox(this@MainActivity).apply {
                                text = "Lihat"
                                textSize = 11.sp
                                        setTextColor(0xFF3F3F46.toInt())
                                setOnCheckedChangeListener { _, isChecked ->
                                    val shown = if (isChecked) rawPass else maskedHouse
                                    tvInfo.text = "$wargaName\nPassword: $shown"
                                }
                            }

                            val btnApprove = Button(this@MainActivity).apply {
                                text = "Verifikasi"
                                textSize = 11.sp
                                        setBackgroundColor(0xFF16A34A.toInt())
                                setTextColor(0xFFFFFFFF.toInt())
                                setOnClickListener {
                                    dbRef.child("users_rt26").child(houseKey).child("verified").setValue(true)
                                        .addOnSuccessListener {
                                            Toast.makeText(
                                                this@MainActivity,
                                                "Akun $wargaName berhasil diverifikasi di database!",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                }
                            }

                            rowLayout.addView(tvInfo)
                            rowLayout.addView(cbLihatPass)
                            rowLayout.addView(btnApprove)
                            containerPendingWarga.addView(rowLayout)
                        }
                    }

                    tvDaftarTerverifikasi.text = "Total Akun Terverifikasi di Database: $verifiedCount rumah"
                    tvNoPending.visibility = if (pendingCount == 0) View.VISIBLE else View.GONE
                }

                override fun onCancelled(error: DatabaseError) {}
            })
        } else {
            layoutAdminPanel.visibility = View.GONE
        }

        // CREATE & UPDATE KE FIREBASE: Node "jadwal_rt26"
        btnSimpanJadwal.setOnClickListener {
            val tanggalInput = etInputTanggal.text.toString().trim()
            val jamInput = etInputJam.text.toString().trim()
            val statusInput = spStatusJadwal.selectedItem.toString()

            if (tanggalInput.isEmpty() || jamInput.isEmpty()) {
                Toast.makeText(this, "Silakan pilih tanggal dari kalender dan jam terlebih dahulu", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            btnSimpanJadwal.isEnabled = false
            btnSimpanJadwal.text = "Menyimpan ke Database..."

            if (editingJadwalId == null) {
                val newId = dbRef.child("jadwal_rt26").push().key ?: System.currentTimeMillis().toString()
                val newItem = JadwalItem(
                    id = newId,
                    tanggal = tanggalInput,
                    jam = jamInput,
                    status = statusInput,
                    timestamp = System.currentTimeMillis()
                )
                dbRef.child("jadwal_rt26").child(newId).setValue(newItem)
                    .addOnSuccessListener {
                        btnSimpanJadwal.isEnabled = true
                        kirimNotifikasiH1(tanggalInput, jamInput)
                        Toast.makeText(this, "Jadwal tersimpan di database!", Toast.LENGTH_SHORT).show()
                        resetFormJadwal()
                    }
                    .addOnFailureListener { e ->
                        btnSimpanJadwal.isEnabled = true
                        btnSimpanJadwal.text = "Tambah Jadwal & Kirim Notif H-1"
                        Toast.makeText(this, "Gagal: ${e.message}", Toast.LENGTH_LONG).show()
                    }
            } else {
                val updates = mapOf<String, Any>(
                    "tanggal" to tanggalInput,
                    "jam" to jamInput,
                    "status" to statusInput
                )
                dbRef.child("jadwal_rt26").child(editingJadwalId!!).updateChildren(updates)
                    .addOnSuccessListener {
                        btnSimpanJadwal.isEnabled = true
                        Toast.makeText(this, "Perubahan jadwal diperbarui!", Toast.LENGTH_SHORT).show()
                        resetFormJadwal()
                    }
                    .addOnFailureListener { e ->
                        btnSimpanJadwal.isEnabled = true
                        btnSimpanJadwal.text = "Simpan Perubahan"
                        Toast.makeText(this, "Gagal update: ${e.message}", Toast.LENGTH_LONG).show()
                    }
            }
        }

        btnBatalEdit.setOnClickListener {
            resetFormJadwal()
        }

        btnTestNotifWarga.setOnClickListener {
            if (currentJadwalList.isNotEmpty()) {
                kirimNotifikasiH1(currentJadwalList[0].tanggal, currentJadwalList[0].jam)
            } else {
                Toast.makeText(this, "Belum ada jadwal di database untuk disimulasikan", Toast.LENGTH_SHORT).show()
            }
        }

        btnLogout.setOnClickListener {
            sharedPref.edit().putBoolean("isLoggedIn", false).apply()
            startActivity(Intent(this, LoginActivity::class.java))
            finish()
        }
    }

    private fun kirimNotifikasiH1(tanggal: String, jam: String) {
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Pengingat H-1 Pengumpulan Sampah RT 26")
            .setContentText("Besok ($tanggal, $jam) bawa sampah anorganik terpilah ke Gudang Rumah Pak RT.")
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    "Besok ($tanggal pukul $jam) jadwal pengumpulan sampah anorganik RT 26 RW 08 Winongo. Pastikan plastik, kardus, dan kaleng sudah dipilah dari sampah organik sebelum dibawa ke Gudang Sementara Rumah Pak RT."
                )
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)

        if (ActivityCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            NotificationManagerCompat.from(this).notify(101, builder.build())
        } else {
            Toast.makeText(this, "Izinkan notifikasi pada pengaturan aplikasi", Toast.LENGTH_SHORT).show()
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val name = "Jadwal Sampah RT 26 Winongo"
            val descriptionText = "Notifikasi pengingat H-1 pengumpulan sampah anorganik"
            val importance = NotificationManager.IMPORTANCE_HIGH
            val channel = NotificationChannel(CHANNEL_ID, name, importance).apply {
                description = descriptionText
            }
            val notificationManager: NotificationManager =
                getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            notificationManager.createNotificationChannel(channel)
        }
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ActivityCompat.checkSelfPermission(
                    this,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                ActivityCompat.requestPermissions(
                    this,
                    arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                    100
                )
            }
        }
    }
}

private val Int.sp: Float
    get() = this.toFloat()