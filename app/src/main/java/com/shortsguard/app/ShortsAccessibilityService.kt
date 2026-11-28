package com.shortsguard.app

import android.accessibilityservice.AccessibilityService
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.LinearLayout
import android.widget.TextView
import java.util.concurrent.TimeUnit

/**
 * Local-only heuristic detector for Shorts in the official YouTube Android app.
 * It reads visible accessibility text only; no screen content leaves the device.
 */
class ShortsAccessibilityService : AccessibilityService() {
    private val prefs by lazy { getSharedPreferences(PREFS, MODE_PRIVATE) }
    private val handler = Handler(Looper.getMainLooper())
    private var overlay: View? = null
    private var lastSignature: String? = null
    private var lastCountedAt = 0L
    private var lastScanAt = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        // A lock survives process/service restarts. The overlay is shown once Shorts is foregrounded.
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val packageName = event.packageName?.toString()
        if (packageName != YOUTUBE_PACKAGE) {
            // The restriction is for Shorts, not the entire phone or other apps.
            removeBlocker()
            lastSignature = null
            return
        }

        val now = System.currentTimeMillis()
        if (now - lastScanAt < SCAN_INTERVAL_MS) return
        lastScanAt = now

        val root = rootInActiveWindow ?: return
        val visibleText = collectVisibleText(root)
        val isShortsScreen = looksLikeShorts(visibleText)

        if (isLocked()) {
            if (isShortsScreen) showBlocker() else removeBlocker()
            return
        } else if (overlay != null) {
            removeBlocker()
        }

        if (!isShortsScreen) {
            lastSignature = null
            return
        }

        val signature = makeSignature(visibleText)
        // Count a new video only when the identifying visible content changes.
        // The debounce protects against repeated accessibility events for the same frame.
        if (signature.isNotBlank() && signature != lastSignature && now - lastCountedAt >= COUNT_DEBOUNCE_MS) {
            lastSignature = signature
            lastCountedAt = now
            val count = prefs.getInt(KEY_COUNT, 0) + 1
            if (count >= SHORT_LIMIT) {
                prefs.edit()
                    .putInt(KEY_COUNT, SHORT_LIMIT)
                    .putLong(KEY_LOCK_UNTIL, now + LOCK_MS)
                    .apply()
                showBlocker()
            } else {
                prefs.edit().putInt(KEY_COUNT, count).apply()
            }
        }
    }

    override fun onInterrupt() { }

    private fun collectVisibleText(root: AccessibilityNodeInfo): List<String> {
        val out = ArrayList<String>(64)
        fun walk(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > MAX_TREE_DEPTH || out.size >= MAX_TEXT_ITEMS) return
            val text = node.text?.toString()?.trim().orEmpty()
            val description = node.contentDescription?.toString()?.trim().orEmpty()
            if (text.isNotBlank()) out.add(text)
            if (description.isNotBlank() && description != text) out.add(description)
            for (i in 0 until node.childCount) walk(node.getChild(i), depth + 1)
        }
        walk(root, 0)
        return out
    }

    private fun looksLikeShorts(items: List<String>): Boolean {
        val normalized = items.map { it.lowercase().replace(Regex("\\s+"), " ").trim() }
        val hasShortsMarker = normalized.any {
            it == "shorts" || it.contains("youtube shorts") || it.contains("shorts tab")
        }
        val hasPlayerActions = normalized.any { it == "like" || it.contains("like video") || it.contains("likes") } &&
            normalized.any { it.contains("comment") } &&
            normalized.any { it == "share" || it.contains("share video") }
        return hasShortsMarker && hasPlayerActions
    }

    private fun makeSignature(items: List<String>): String {
        val ignored = setOf(
            "shorts", "like", "dislike", "comments", "comment", "share", "remix",
            "subscribe", "subscribed", "more", "more options", "home", "subscriptions", "you"
        )
        val candidates = items.asSequence()
            .map { it.trim() }
            .filter { it.length in 4..160 }
            .filterNot { it.lowercase() in ignored }
            .filterNot { it.startsWith("http", true) }
            .filterNot { it.matches(Regex("[\\d,.\\sKMB]+", RegexOption.IGNORE_CASE)) }
            .distinct()
            .take(10)
            .toList()
        return candidates.joinToString("|").hashCode().toString()
    }

    private fun isLocked(): Boolean = prefs.getLong(KEY_LOCK_UNTIL, 0L) > System.currentTimeMillis()

    private fun showBlocker() {
        if (overlay != null) return
        val windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val density = resources.displayMetrics.density
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(28), dp(36), dp(28), dp(36))
            setBackgroundColor(Color.rgb(20, 19, 24))
            isClickable = true
            isFocusable = true
            setOnTouchListener { _, _ -> true }
        }
        panel.addView(TextView(this).apply {
            text = "Take a break"
            textSize = 32f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        })
        panel.addView(TextView(this).apply {
            text = "You've watched 5 Shorts. Take 30 minutes away from the Shorts feed."
            textSize = 18f
            setTextColor(Color.LTGRAY)
            gravity = Gravity.CENTER
            setPadding(0, dp(18), 0, dp(20))
        })
        val timer = TextView(this).apply {
            textSize = 30f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.rgb(190, 170, 255))
            gravity = Gravity.CENTER
        }
        panel.addView(timer)
        overlay = panel
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START }

        try {
            windowManager.addView(panel, params)
        } catch (_: Exception) {
            overlay = null
            return
        }

        val tick = object : Runnable {
            override fun run() {
                val remaining = (prefs.getLong(KEY_LOCK_UNTIL, 0L) - System.currentTimeMillis()).coerceAtLeast(0L)
                val minutes = TimeUnit.MILLISECONDS.toMinutes(remaining)
                val seconds = TimeUnit.MILLISECONDS.toSeconds(remaining) % 60
                timer.text = String.format("%02d:%02d", minutes, seconds)
                if (remaining <= 0L) {
                    prefs.edit().putLong(KEY_LOCK_UNTIL, 0L).putInt(KEY_COUNT, 0).apply()
                    removeBlocker()
                } else {
                    handler.postDelayed(this, 1000L)
                }
            }
        }
        handler.post(tick)
    }

    private fun removeBlocker() {
        val view = overlay ?: return
        handler.removeCallbacksAndMessages(null)
        try {
            (getSystemService(WINDOW_SERVICE) as WindowManager).removeView(view)
        } catch (_: Exception) { }
        overlay = null
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val PREFS = "shorts_guard"
        private const val YOUTUBE_PACKAGE = "com.google.android.youtube"
        private const val KEY_COUNT = "short_count"
        private const val KEY_LOCK_UNTIL = "lock_until"
        private const val SHORT_LIMIT = 5
        private const val LOCK_MS = 30L * 60L * 1000L
        private const val SCAN_INTERVAL_MS = 300L
        private const val COUNT_DEBOUNCE_MS = 1200L
        private const val MAX_TREE_DEPTH = 20
        private const val MAX_TEXT_ITEMS = 220
    }
}
