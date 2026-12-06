package com.example.flixora20

import android.content.Context
import android.net.Uri
import android.util.Log
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal data class FlixoraAuthState(
    val mode: String,
    val email: String = "",
    val username: String = ""
)

internal object FlixoraAuthRepository {
    private const val BASE_URL = "https://vxqqmilgmfrdcndorhvz.supabase.co"
    private const val API_KEY = "sb_publishable_tHcvf0zW4xXg3YaklK2rwg_9FePm6MN"

    private data class Session(
        val accessToken: String,
        val refreshToken: String,
        val email: String,
        val username: String,
        val expiresAt: Long,
        val userId: String
    )

    fun currentState(context: Context): FlixoraAuthState? {
        val stored = FlixoraSecureStore.read(context) ?: return null
        return when (stored.optString("mode")) {
            "guest" -> FlixoraAuthState("guest")
            "signed_in" -> FlixoraAuthState(
                "signed_in",
                stored.optString("email"),
                stored.optString("username")
            )
            else -> null
        }
    }

    fun continueAsGuest(context: Context): FlixoraAuthState {
        FlixoraSecureStore.write(context, JSONObject().put("mode", "guest"))
        return FlixoraAuthState("guest")
    }

    fun logout(context: Context) {
        FlixoraSecureStore.clear(context)
        context.getSharedPreferences("flixora_me_preferences", Context.MODE_PRIVATE)
            .edit().remove("avatar_uri").apply()
    }

    suspend fun approveTvPairing(
        context: Context,
        sessionId: String,
        secret: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val stored = FlixoraSecureStore.read(context)
                ?: throw IllegalStateException("Sign in to your FLIXORA account first.")
            if (stored.optString("mode") != "signed_in") {
                throw IllegalStateException("Sign in to your FLIXORA account first.")
            }

            var accessToken = stored.optString("access_token")
            val expiresAt = stored.optLong("expires_at")
            if (accessToken.isBlank() || expiresAt <= System.currentTimeMillis() / 1000L + 60L) {
                val refreshToken = stored.optString("refresh_token")
                if (refreshToken.isBlank()) {
                    throw IllegalStateException("Your sign-in session expired. Please sign in again.")
                }
                val refreshed = request(
                    "/auth/v1/token?grant_type=refresh_token",
                    JSONObject().put("refresh_token", refreshToken)
                )
                val session = parseSession(refreshed, stored.optString("username"))
                FlixoraSecureStore.write(context, session.toJson())
                accessToken = session.accessToken
            }

            val connection = (URL("$BASE_URL/functions/v1/tv-pairing").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15_000
                readTimeout = 20_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("apikey", API_KEY)
                setRequestProperty("Authorization", "Bearer $accessToken")
            }
            try {
                val body = JSONObject()
                    .put("action", "approve")
                    .put("session_id", sessionId)
                    .put("secret", secret)
                connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                val status = connection.responseCode
                val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                val raw = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                val response = runCatching { JSONObject(raw) }.getOrElse { JSONObject() }
                if (status !in 200..299 || response.optString("status") != "approved") {
                    val message = response.optString("error")
                        .ifBlank { response.optString("message") }
                        .ifBlank { "Could not approve this TV sign-in." }
                    throw IllegalStateException(message)
                }
            } finally {
                connection.disconnect()
            }
        }
    }

    suspend fun signUp(
        context: Context,
        username: String,
        email: String,
        password: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject()
                .put("email", email.trim().lowercase())
                .put("password", password)
                .put("data", JSONObject().put("username", username.trim()))
            val response = request("/auth/v1/signup", body)
            val user = response.optJSONObject("user") ?: response
            if (user.optString("id").isBlank()) {
                throw IllegalStateException("Signup could not be completed. Please try again.")
            }
            Unit
        }
    }

    suspend fun resendSignupOtp(email: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            request(
                "/auth/v1/resend",
                JSONObject()
                    .put("type", "signup")
                    .put("email", email.trim().lowercase())
            )
            Unit
        }
    }

    suspend fun verifySignupOtp(
        context: Context,
        email: String,
        username: String,
        otp: String
    ): Result<FlixoraAuthState> = withContext(Dispatchers.IO) {
        runCatching {
            val response = request(
                "/auth/v1/verify",
                JSONObject()
                    .put("type", "signup")
                    .put("email", email.trim().lowercase())
                    .put("token", otp.trim())
            )
            val session = parseSession(response, username.trim())
            FlixoraSecureStore.write(context, session.toJson())
            FlixoraAuthState("signed_in", session.email, session.username)
        }
    }

    suspend fun sendPasswordResetOtp(email: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            request("/auth/v1/recover", JSONObject().put("email", email.trim()))
            Unit
        }
    }

    suspend fun verifyPasswordResetOtpAndUpdate(
        context: Context,
        email: String,
        otp: String,
        newPassword: String
    ): Result<FlixoraAuthState> = withContext(Dispatchers.IO) {
        runCatching {
            val verified = request(
                "/auth/v1/verify",
                JSONObject()
                    .put("type", "recovery")
                    .put("email", email.trim())
                    .put("token", otp.trim())
            )
            val session = parseSession(verified, "")
            updatePassword(session.accessToken, newPassword)
            FlixoraSecureStore.write(context, session.toJson())
            FlixoraAuthState("signed_in", session.email, session.username)
        }
    }



    suspend fun syncUsageTelemetry(context: Context) = withContext(Dispatchers.IO) {
        runCatching {
            val stored = FlixoraSecureStore.read(context) ?: return@runCatching
            if (stored.optString("mode") != "signed_in") return@runCatching

            val token = validAccessToken(context, stored)
            val preferences = context.getSharedPreferences("flixora_telemetry", Context.MODE_PRIVATE)
            val installationId = preferences.getString("installation_id", null)
                ?: UUID.randomUUID().toString().also {
                    preferences.edit().putString("installation_id", it).apply()
                }
            val appVersion = runCatching {
                context.packageManager.getPackageInfo(context.packageName, 0).versionName
            }.getOrNull() ?: "2.0.0"

            fun event(action: String) = JSONObject()
                .put("action", action)
                .put("installation_id", installationId)
                .put("platform", "android")
                .put("app_version", appVersion)

            runCatching {
                authorizedRequest("POST", "/functions/v1/flixora-telemetry", token, event("install"))
            }.onFailure { Log.w("FlixoraTelemetry", "Install analytics could not be synced", it) }

            runCatching {
                authorizedRequest("POST", "/functions/v1/flixora-telemetry", token, event("activity"))
            }.onFailure { Log.w("FlixoraTelemetry", "Activity analytics could not be synced", it) }
        }.onFailure {
            Log.w("FlixoraTelemetry", "Usage analytics could not be synced", it)
        }
    }


    suspend fun updateUsername(context: Context, username: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val normalized = username.trim().lowercase()
            if (!normalized.matches(Regex("^[a-z0-9_]{3,24}$"))) {
                throw IllegalStateException("Username must be 3-24 characters and use only letters, numbers, or underscores.")
            }
            val stored = FlixoraSecureStore.read(context)
                ?: throw IllegalStateException("Please sign in again to change your username.")
            if (stored.optString("mode") != "signed_in") {
                throw IllegalStateException("Please sign in to change your username.")
            }
            val token = validAccessToken(context, stored)
            val result = authorizedRawRequest(
                "POST",
                "/rest/v1/rpc/update_flixora_username",
                token,
                JSONObject().put("p_username", normalized)
            )
            val updated = (org.json.JSONTokener(result).nextValue() as? String).orEmpty()
            if (updated != normalized) throw IllegalStateException("Could not verify the updated username.")
            val latest = FlixoraSecureStore.read(context) ?: stored
            latest.put("username", updated)
            FlixoraSecureStore.write(context, latest)
            updated
        }
    }

    private fun authorizedRawRequest(method: String, path: String, accessToken: String, body: JSONObject? = null): String {
        val connection = (URL(BASE_URL + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 15_000
            readTimeout = 20_000
            setRequestProperty("apikey", API_KEY)
            setRequestProperty("Authorization", "Bearer " + accessToken)
            if (body != null) { doOutput = true; setRequestProperty("Content-Type", "application/json") }
        }
        try {
            if (body != null) connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val raw = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (status !in 200..299) {
                val json = runCatching { JSONObject(raw) }.getOrElse { JSONObject() }
                val message = json.optString("message").ifBlank { json.optString("hint") }
                    .ifBlank { json.optString("details") }
                    .ifBlank { "Could not update your username. Please try again." }
                throw IllegalStateException(message)
            }
            return raw
        } finally { connection.disconnect() }
    }

    suspend fun loadProfileAvatar(context: Context): String? = withContext(Dispatchers.IO) {
        runCatching {
            val stored = FlixoraSecureStore.read(context) ?: return@runCatching null
            if (stored.optString("mode") != "signed_in") return@runCatching null
            val token = validAccessToken(context, stored)
            authorizedRequest("GET", "/auth/v1/user", token)
                .optJSONObject("user_metadata")?.optString("avatar_url")
                ?.takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    suspend fun uploadProfileAvatar(context: Context, uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val stored = FlixoraSecureStore.read(context)
                ?: throw IllegalStateException("Sign in to save your profile picture.")
            if (stored.optString("mode") != "signed_in") throw IllegalStateException("Sign in to save your profile picture.")
            val token = validAccessToken(context, stored)
            val user = authorizedRequest("GET", "/auth/v1/user", token)
            val userId = user.optString("id")
            if (userId.isBlank()) throw IllegalStateException("Could not identify your FLIXORA account.")
            val mime = context.contentResolver.getType(uri)?.lowercase() ?: "image/jpeg"
            val extension = when (mime) { "image/png" -> "png"; "image/webp" -> "webp"; else -> "jpg" }
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: throw IllegalStateException("Could not read the selected image.")
            if (bytes.isEmpty() || bytes.size > 5 * 1024 * 1024) throw IllegalStateException("Choose an image smaller than 5 MB.")
            val path = userId + "/avatar-" + System.currentTimeMillis() + "." + extension
            val connection = (URL(BASE_URL + "/storage/v1/object/profile-avatars/" + path).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 20_000
                readTimeout = 30_000
                doOutput = true
                setRequestProperty("apikey", API_KEY)
                setRequestProperty("Authorization", "Bearer " + token)
                setRequestProperty("Content-Type", mime)
                setRequestProperty("x-upsert", "false")
            }
            try {
                connection.outputStream.use { it.write(bytes) }
                val status = connection.responseCode
                if (status !in 200..299) {
                    val raw = connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                    val message = runCatching { JSONObject(raw) }.getOrNull()?.optString("message").orEmpty()
                    throw IllegalStateException(message.ifBlank { "Could not upload profile picture (" + status + ")." })
                }
            } finally { connection.disconnect() }
            val publicUrl = BASE_URL + "/storage/v1/object/public/profile-avatars/" + path
            authorizedRequest("PUT", "/auth/v1/user", token,
                JSONObject().put("data", JSONObject().put("avatar_url", publicUrl)))
            publicUrl
        }
    }

    private fun validAccessToken(context: Context, stored: JSONObject): String {
        var accessToken = stored.optString("access_token")
        if (accessToken.isBlank() || stored.optLong("expires_at") <= System.currentTimeMillis() / 1000L + 60L) {
            val refreshToken = stored.optString("refresh_token")
            if (refreshToken.isBlank()) throw IllegalStateException("Your sign-in session expired. Please sign in again.")
            val refreshed = request("/auth/v1/token?grant_type=refresh_token", JSONObject().put("refresh_token", refreshToken))
            val session = parseSession(refreshed, stored.optString("username"))
            FlixoraSecureStore.write(context, session.toJson())
            accessToken = session.accessToken
        }
        return accessToken
    }

    private fun authorizedRequest(method: String, path: String, accessToken: String, body: JSONObject? = null): JSONObject {
        val connection = (URL(BASE_URL + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 15_000
            readTimeout = 20_000
            setRequestProperty("apikey", API_KEY)
            setRequestProperty("Authorization", "Bearer " + accessToken)
            if (body != null) { doOutput = true; setRequestProperty("Content-Type", "application/json") }
        }
        try {
            if (body != null) connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val raw = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            val json = runCatching { JSONObject(raw) }.getOrElse { JSONObject() }
            if (status !in 200..299) throw IllegalStateException(
                json.optString("message").ifBlank { json.optString("msg") }.ifBlank { "Could not update your profile picture." })
            return json
        } finally { connection.disconnect() }
    }

    private fun updatePassword(accessToken: String, newPassword: String) {
        val connection = (URL("$BASE_URL/auth/v1/user").openConnection() as HttpURLConnection).apply {
            requestMethod = "PUT"
            connectTimeout = 15_000
            readTimeout = 20_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("apikey", API_KEY)
            setRequestProperty("Authorization", "Bearer $accessToken")
        }
        try {
            connection.outputStream.use {
                it.write(JSONObject().put("password", newPassword).toString().toByteArray(Charsets.UTF_8))
            }
            val status = connection.responseCode
            if (status !in 200..299) {
                val stream = connection.errorStream
                val raw = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                val json = runCatching { JSONObject(raw) }.getOrElse { JSONObject() }
                throw IllegalStateException(
                    json.optString("msg")
                        .ifBlank { json.optString("message") }
                        .ifBlank { "Could not update password. Request a new code and try again." }
                )
            }
        } finally {
            connection.disconnect()
        }
    }

    suspend fun login(
        context: Context,
        identifier: String,
        password: String
    ): Result<FlixoraAuthState> = withContext(Dispatchers.IO) {
        runCatching {
            val response = request(
                "/functions/v1/flixora-username-login",
                JSONObject()
                    .put("identifier", identifier.trim())
                    .put("password", password)
            )
            val session = parseSession(response, response.optJSONObject("user")
                ?.optJSONObject("user_metadata")?.optString("username").orEmpty())
            FlixoraSecureStore.write(context, session.toJson())
            FlixoraAuthState("signed_in", session.email, session.username)
        }
    }

    suspend fun restore(context: Context): FlixoraAuthState? = withContext(Dispatchers.IO) {
        val stored = FlixoraSecureStore.read(context) ?: return@withContext null
        if (stored.optString("mode") == "guest") return@withContext FlixoraAuthState("guest")
        if (stored.optString("mode") != "signed_in") return@withContext null

        val expiresAt = stored.optLong("expires_at")
        if (stored.optString("access_token").isNotBlank() &&
            expiresAt > System.currentTimeMillis() / 1000L + 60L
        ) {
            return@withContext FlixoraAuthState(
                "signed_in", stored.optString("email"), stored.optString("username")
            )
        }

        val refreshToken = stored.optString("refresh_token")
        if (refreshToken.isBlank()) {
            FlixoraSecureStore.clear(context)
            return@withContext null
        }
        runCatching {
            val refreshed = request(
                "/auth/v1/token?grant_type=refresh_token",
                JSONObject().put("refresh_token", refreshToken)
            )
            val session = parseSession(refreshed, stored.optString("username"))
            FlixoraSecureStore.write(context, session.toJson())
            FlixoraAuthState("signed_in", session.email, session.username)
        }.getOrElse {
            // Keep the local account session when the device is temporarily offline.
            FlixoraAuthState("signed_in", stored.optString("email"), stored.optString("username"))
        }
    }

    private fun parseSession(json: JSONObject, fallbackUsername: String): Session {
        val user = json.optJSONObject("user") ?: JSONObject()
        val metadata = user.optJSONObject("user_metadata") ?: JSONObject()
        val access = json.optString("access_token")
        val refresh = json.optString("refresh_token")
        if (access.isBlank() || refresh.isBlank()) {
            throw IllegalStateException("The server did not return a valid session.")
        }
        val expiresAt = json.optLong(
            "expires_at",
            System.currentTimeMillis() / 1000L + json.optLong("expires_in", 3600L)
        )
        return Session(
            accessToken = access,
            refreshToken = refresh,
            email = user.optString("email"),
            username = metadata.optString("username", fallbackUsername),
            expiresAt = expiresAt,
            userId = user.optString("id")
        )
    }

    private fun Session.toJson() = JSONObject()
        .put("mode", "signed_in")
        .put("access_token", accessToken)
        .put("refresh_token", refreshToken)
        .put("email", email)
        .put("username", username)
        .put("expires_at", expiresAt)
        .put("user_id", userId)

    private fun request(path: String, body: JSONObject): JSONObject {
        val connection = (URL(BASE_URL + path).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 20_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("apikey", API_KEY)
        }
        try {
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val raw = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            val json = runCatching { JSONObject(raw) }.getOrElse { JSONObject() }
            if (status !in 200..299) {
                val message = json.optString("msg")
                    .ifBlank { json.optString("message") }
                    .ifBlank { json.optString("error_description") }
                    .ifBlank { json.optString("error") }
                    .ifBlank { "Request failed. Please check your details and try again." }
                throw IllegalStateException(message)
            }
            return json
        } finally {
            connection.disconnect()
        }
    }
}

private object FlixoraSecureStore {
    private const val PREFS = "flixora_secure_auth"
    private const val VALUE = "session"
    private const val KEY_ALIAS = "flixora_auth_aes_key"

    @Synchronized
    fun write(context: Context, json: JSONObject) {
        val encrypted = encrypt(json.toString().toByteArray(Charsets.UTF_8))
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(VALUE, Base64.encodeToString(encrypted, Base64.NO_WRAP)).apply()
    }

    @Synchronized
    fun read(context: Context): JSONObject? {
        val encoded = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(VALUE, null) ?: return null
        return runCatching {
            val decoded = Base64.decode(encoded, Base64.NO_WRAP)
            JSONObject(String(decrypt(decoded), Charsets.UTF_8))
        }.getOrNull()
    }

    @Synchronized
    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
    }

    private fun secretKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    private fun encrypt(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val encrypted = cipher.doFinal(plain)
        return cipher.iv + encrypted
    }

    private fun decrypt(data: ByteArray): ByteArray {
        require(data.size > 12) { "Invalid encrypted session" }
        val iv = data.copyOfRange(0, 12)
        val encrypted = data.copyOfRange(12, data.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, iv))
        return cipher.doFinal(encrypted)
    }
}
