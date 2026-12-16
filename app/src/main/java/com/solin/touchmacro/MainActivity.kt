package com.solin.touchmacro

import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import rikka.shizuku.Shizuku

class MainActivity : AppCompatActivity() {
    private lateinit var status: TextView
    private lateinit var list: LinearLayout

    private fun shizukuOn() = try { Shizuku.pingBinder() } catch (e: Exception) { false }
    private fun shizukuOk() = shizukuOn() && try {
        Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    } catch (e: Exception) { false }
    private fun overlayOk() = Settings.canDrawOverlays(this)
    private fun mark(b: Boolean) = if (b) "[OK]" else "[BELUM]"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        status = TextView(this).apply { textSize = 15f }
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        fun btn(t: String, f: () -> Unit) = Button(this).apply {
            text = t; isAllCaps = false
            setOnClickListener { f() }
        }
        fun title(t: String) = TextView(this).apply {
            text = t; textSize = 18f
            setTextColor(Color.parseColor("#FFA000"))
            setPadding(0, 32, 0, 8)
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 48, 48, 48)
        }
        root.addView(title("Aktivasi"))
        root.addView(status)
        root.addView(btn("Buka Shizuku") {
            val i = packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")
            if (i != null) startActivity(i)
            else Toast.makeText(this, "Shizuku belum terpasang", Toast.LENGTH_SHORT).show()
        })
        root.addView(btn("Developer Options (Wireless Debugging)") {
            startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
        })
        root.addView(btn("Izinkan Shizuku untuk aplikasi ini") {
            if (shizukuOn()) Shizuku.requestPermission(1)
            else Toast.makeText(this, "Jalankan Shizuku dulu", Toast.LENGTH_SHORT).show()
        })
        root.addView(btn("Izin tampil di atas aplikasi lain") {
            startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            )
        })
        root.addView(btn("Nonaktifkan penghematan baterai") {
            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        })
        root.addView(title("Game Saya"))
        root.addView(list)
        root.addView(btn("+ Tambah Game") { pickGame() })

        setContentView(ScrollView(this).apply { addView(root) })
    }

    override fun onResume() {
        super.onResume()
        status.text = "Shizuku berjalan  ${mark(shizukuOn())}\n" +
            "Izin Shizuku  ${mark(shizukuOk())}\n" +
            "Izin overlay  ${mark(overlayOk())}"
        refreshGames()
    }

    private fun label(pkg: String): String = try {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
    } catch (e: Exception) { pkg }

    private fun refreshGames() {
        list.removeAllViews()
        val games = Store.games(this)
        if (games.isEmpty()) {
            list.addView(TextView(this).apply { text = "Belum ada game. Tekan + Tambah Game." })
        }
        games.forEach { pkg ->
            list.addView(Button(this).apply {
                text = label(pkg); isAllCaps = false
                setOnClickListener { launch(pkg) }
                setOnLongClickListener {
                    AlertDialog.Builder(this@MainActivity)
                        .setMessage("Hapus ${label(pkg)} dari daftar?")
                        .setPositiveButton("Hapus") { _, _ ->
                            Store.saveGames(this@MainActivity, games.filter { it != pkg })
                            refreshGames()
                        }
                        .setNegativeButton("Batal", null)
                        .show()
                    true
                }
            })
        }
    }

    private fun pickGame() {
        val q = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = packageManager.queryIntentActivities(q, 0)
            .map { it.activityInfo.packageName to it.loadLabel(packageManager).toString() }
            .filter { it.first != packageName }
            .distinctBy { it.first }
            .sortedBy { it.second.lowercase() }
        AlertDialog.Builder(this)
            .setTitle("Tambah Game")
            .setItems(apps.map { it.second }.toTypedArray()) { _, w ->
                val g = Store.games(this)
                if (apps[w].first !in g) g.add(apps[w].first)
                Store.saveGames(this, g)
                refreshGames()
            }
            .show()
    }

    private fun launch(pkg: String) {
        if (!shizukuOk() || !overlayOk()) {
            Toast.makeText(this, "Lengkapi aktivasi dulu", Toast.LENGTH_SHORT).show()
            return
        }
        startService(Intent(this, FloatingService::class.java).putExtra("pkg", pkg))
        packageManager.getLaunchIntentForPackage(pkg)?.let { startActivity(it) }
    }
}
