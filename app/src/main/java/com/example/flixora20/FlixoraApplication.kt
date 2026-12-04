package com.example.flixora20

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.google.firebase.messaging.FirebaseMessaging

class FlixoraApplication : Application(), ImageLoaderFactory {
    override fun onCreate() {
        super.onCreate()
        FlixoraNotifications.createChannels(this)
        FirebaseMessaging.getInstance().token
            .addOnSuccessListener { token ->
                FlixoraDeviceRegistration.register(this, token)
            }
    }

    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.20)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("flixora_artwork"))
                    .maxSizeBytes(512L * 1024L * 1024L)
                    .build()
            }
            .build()
}
