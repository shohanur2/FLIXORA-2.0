package com.example.flixora20

import android.app.Activity
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.WindowManager

/**
 * Requests a sensible default refresh rate while respecting the refresh-rate
 * ceiling selected in Android's display settings. The OS remains responsible
 * for power-saving and adaptive refresh-rate decisions.
 */
internal class FlixoraRefreshRateController(
    private val activity: Activity
) {
    private val handler = Handler(Looper.getMainLooper())
    private var observing = false

    private val settingsObserver = object : ContentObserver(handler) {
        override fun onChange(selfChange: Boolean) {
            applyPreferredRefreshRate()
        }
    }

    fun start() {
        if (!observing) {
            val resolver = activity.contentResolver
            resolver.registerContentObserver(
                Settings.Global.getUriFor("peak_refresh_rate"),
                false,
                settingsObserver
            )
            resolver.registerContentObserver(
                Settings.Global.getUriFor("min_refresh_rate"),
                false,
                settingsObserver
            )
            observing = true
        }
        applyPreferredRefreshRate()
    }

    fun stop() {
        if (observing) {
            activity.contentResolver.unregisterContentObserver(settingsObserver)
            observing = false
        }
        // Release FLIXORA's preference while it is not in the foreground.
        updateWindowPreference(0f)
    }

    private fun applyPreferredRefreshRate() {
        if (!observing) return

        val supportedRates = runCatching {
            activity.windowManager.defaultDisplay.supportedModes
                .map { it.refreshRate }
                .distinct()
        }.getOrDefault(emptyList())

        val systemRate = runCatching {
            Settings.Global.getFloat(
                activity.contentResolver,
                "peak_refresh_rate",
                0f
            )
        }.getOrDefault(0f)

        // Use Android's selected refresh-rate ceiling when available.
        // Otherwise, request 90Hz only on displays that actually support it.
        val requestedRate = if (systemRate > 0f) {
            systemRate
        } else {
            90f
        }

        val supportedRate = supportedRates.firstOrNull {
            kotlin.math.abs(it - requestedRate) < 0.5f
        }

        updateWindowPreference(supportedRate ?: 0f)
    }

    private fun updateWindowPreference(refreshRate: Float) {
        runCatching {
            val attributes = activity.window.attributes
            if (attributes.preferredRefreshRate != refreshRate) {
                attributes.preferredRefreshRate = refreshRate
                activity.window.attributes = attributes
            }
        }
    }
}
