package com.example.flixora20

import android.app.Activity
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings

/**
 * Uses a battery-friendly 60Hz UI default where supported, then follows
 * changes made by the user in Android's display refresh-rate settings.
 */
internal class FlixoraRefreshRateController(
    private val activity: Activity
) {
    private val handler = Handler(Looper.getMainLooper())
    private val preferences by lazy {
        activity.getSharedPreferences("flixora_display_refresh", Activity.MODE_PRIVATE)
    }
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
            Settings.Global.getFloat(activity.contentResolver, "peak_refresh_rate", 0f)
        }.getOrDefault(0f)

        val hasPreviousSystemRate = preferences.contains("last_system_peak_rate")
        val previousSystemRate = preferences.getFloat("last_system_peak_rate", -1f)
        val hasUserOverride = preferences.contains("user_selected_refresh_rate")

        // On first launch, use a battery-friendly 60Hz default. If Android's selected
        // refresh-rate setting changes later (even while the app is closed),
        // remember and follow that new system choice.
        if (!hasPreviousSystemRate) {
            preferences.edit().putFloat("last_system_peak_rate", systemRate).apply()
        } else if (systemRate > 0f &&
            previousSystemRate > 0f &&
            kotlin.math.abs(systemRate - previousSystemRate) >= 0.5f
        ) {
            preferences.edit()
                .putFloat("last_system_peak_rate", systemRate)
                .putFloat("user_selected_refresh_rate", systemRate)
                .apply()
        }

        val requestedRate = if (hasUserOverride ||
            (hasPreviousSystemRate && systemRate > 0f &&
                kotlin.math.abs(systemRate - previousSystemRate) >= 0.5f)
        ) {
            preferences.getFloat("user_selected_refresh_rate", systemRate)
        } else {
            60f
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
