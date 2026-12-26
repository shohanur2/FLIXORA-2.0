package com.example.flixora20

import android.content.Context
import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import java.security.MessageDigest

internal object FlixoraDeviceRegistration {
    private const val TAG = "FlixoraDeviceRegistration"

    fun register(context: Context, token: String) {
        if (token.isBlank()) return
        if (!context.getSharedPreferences("flixora_me_preferences", Context.MODE_PRIVATE)
                .getBoolean("notifications", false)
        ) return
        val auth = FirebaseAuth.getInstance()
        val currentUser = auth.currentUser
        if (currentUser != null) {
            saveToken(currentUser.uid, token)
        } else {
            auth.signInAnonymously()
                .addOnSuccessListener { result ->
                    val uid = result.user?.uid ?: return@addOnSuccessListener
                    saveToken(uid, token)
                }
                .addOnFailureListener { error ->
                    Log.w(TAG, "Anonymous sign-in failed; token will retry on next app start", error)
                }
        }
    }

    private fun saveToken(uid: String, token: String) {
        val tokenId = MessageDigest.getInstance("SHA-256")
            .digest(token.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

        val data = hashMapOf(
            "token" to token,
            "platform" to "android",
            "updatedAt" to FieldValue.serverTimestamp()
        )
        FirebaseFirestore.getInstance()
            .collection("users")
            .document(uid)
            .collection("devices")
            .document(tokenId)
            .set(data)
            .addOnFailureListener { error ->
                Log.w(TAG, "Device token registration failed; it will retry on next app start", error)
            }
    }
}
