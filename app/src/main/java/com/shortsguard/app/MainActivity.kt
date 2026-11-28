package com.shortsguard.app

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import java.util.concurrent.TimeUnit

class MainActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var status: TextView
    private lateinit var progress: TextView
    private lateinit var enableButton: Button
    private val prefs by lazy { getSharedPreferences("shorts_guard", MODE_PRIVATE) }

    private fun serviceEnabled(): Boolean {
        val expected = "$packageName/${ShortsAccessibilityService::class.java.name}"
        val enabled = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        return enabled.split(':').any { it.equals(expected, ignoreCase = true) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (24 * resources.displayMetrics.density).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(pad, pad * 2, pad, pad)
            setBackgroundColor(0xFFF7F5FC.toInt())
        }
        root.addView(TextView(this).apply {
            text = "ShortsGuard"
            textSize = 30f
            setTextColor(0xFF241B35.toInt())
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(TextView(this).apply {
            text = "Build a healthier Shorts habit. Five videos, then a 30-minute break."
            textSize = 16f
            gravity = Gravity.CENTER
            setPadding(0, pad, 0, pad)
            setTextColor(0xFF49454F.toInt())
        })
        status = TextView(this).apply {
            textSize = 18f
            gravity = Gravity.CENTER
            setPadding(0, pad, 0, pad / 2)
            setTextColor(0xFF241B35.toInt())
        }
        root.addView(status)
        progress = TextView(this).apply {
            textSize = 16f
            gravity = Gravity.CENTER
            setPadding(0, pad / 2, 0, pad)
            setTextColor(0xFF49454F.toInt())
        }
        root.addView(progress)
        enableButton = Button(this).apply {
            text = "Enable ShortsGuard"
            setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        }
        root.addView(enableButton)
        root.addView(TextView(this).apply {
            text = "Setup: Enable ShortsGuard in Android Accessibility settings. The service checks visible YouTube interface labels locally to recognize Shorts. No screen text is uploaded or shared."
            textSize = 14f
            setTextColor(0xFF49454F.toInt())
            setPadding(0, pad, 0, 0)
        })
        root.addView(TextView(this).apply {
            text = "Strict mode · YouTube app only · No bypass"
            textSize = 13f
            gravity = Gravity.CENTER
            setTextColor(0xFF6750A4.toInt())
            setPadding(0, pad * 2, 0, 0)
        })
        setContentView(root)
        refreshStatus()
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
        handler.post(statusTicker)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(statusTicker)
    }

    private val statusTicker = object : Runnable {
        override fun run() {
            refreshStatus()
            handler.postDelayed(this, 1000L)
        }
    }

    private fun refreshStatus() {
        if (!::status.isInitialized) return
        val enabled = serviceEnabled()
        val count = prefs.getInt("short_count", 0).coerceIn(0, 5)
        val remaining = (prefs.getLong("lock_until", 0L) - System.currentTimeMillis()).coerceAtLeast(0L)
        status.text = when {
            !enabled -> "Protection is not enabled"
            remaining > 0L -> "Break in progress · ${formatTime(remaining)} remaining"
            else -> "Protection is active"
        }
        progress.text = if (remaining > 0L) "Shorts are locked in the YouTube app" else "Shorts watched: $count / 5"
        enableButton.text = if (enabled) "Open Accessibility settings" else "Enable ShortsGuard"
    }

    private fun formatTime(milliseconds: Long): String {
        val minutes = TimeUnit.MILLISECONDS.toMinutes(milliseconds)
        val seconds = TimeUnit.MILLISECONDS.toSeconds(milliseconds) % 60
        return String.format("%02d:%02d", minutes, seconds)
    }
}
