package com.example.data.remote

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

data class BridgeResponse(
    val success: Boolean,
    val message: String,
    val payload: String? = null
)

class OmniLinkBridgeService {

    private val client = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .writeTimeout(8, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private fun deriveAes256Key(sessionKey: String): SecretKeySpec {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(sessionKey.toByteArray(Charsets.UTF_8))
        return SecretKeySpec(digest, "AES")
    }

    fun encryptAes256Cbc(plaintext: String, sessionKey: String): String {
        require(sessionKey.isNotBlank()) { "Session key is required for AES-256-CBC encryption." }
        val keySpec = deriveAes256Key(sessionKey)
        val iv = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, keySpec, IvParameterSpec(iv))
        val encrypted = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        val combined = iv + encrypted
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    fun decryptAes256Cbc(encodedPayload: String, sessionKey: String): String {
        require(sessionKey.isNotBlank()) { "Session key is required for AES-256-CBC decryption." }
        val decoded = Base64.decode(encodedPayload, Base64.DEFAULT)
        require(decoded.size > 16) { "Invalid encrypted payload." }
        val iv = decoded.copyOfRange(0, 16)
        val ciphertext = decoded.copyOfRange(16, decoded.size)
        val keySpec = deriveAes256Key(sessionKey)
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, keySpec, IvParameterSpec(iv))
        val decrypted = cipher.doFinal(ciphertext)
        return String(decrypted, Charsets.UTF_8)
    }

    private fun cleanBaseUrl(url: String): String =
        url.trim().trimEnd('/').let {
            if (it.startsWith("http://") || it.startsWith("https://")) it else "http://$it"
        }

    suspend fun pingServer(baseUrl: String): BridgeResponse = withContext(Dispatchers.IO) {
        val url = "${cleanBaseUrl(baseUrl)}/api/ping"
        val start = System.nanoTime()
        try {
            val req = Request.Builder().url(url).get().build()
            client.newCall(req).execute().use { res ->
                val ms = (System.nanoTime() - start) / 1_000_000L
                val body = res.body?.string().orEmpty()
                if (res.isSuccessful) {
                    BridgeResponse(true, "Bridge online (${res.code}) in ${ms}ms", body)
                } else {
                    BridgeResponse(false, "Bridge responded HTTP ${res.code}", body)
                }
            }
        } catch (e: Exception) {
            BridgeResponse(false, "Bridge unreachable: ${e.localizedMessage ?: "Timeout"}")
        }
    }

    suspend fun sendEncryptedAction(
        baseUrl: String,
        sessionKey: String,
        endpoint: String,
        actionJson: JSONObject
    ): BridgeResponse = withContext(Dispatchers.IO) {
        if (sessionKey.isBlank()) {
            return@withContext BridgeResponse(false, "Set a Bridge Session Key first.")
        }
        try {
            val encryptedBlob = encryptAes256Cbc(actionJson.toString(), sessionKey)
            val envelope = JSONObject().apply {
                put("cipher", "AES-256-CBC")
                put("payload", encryptedBlob)
                put("timestamp", System.currentTimeMillis())
            }
            val url = "${cleanBaseUrl(baseUrl)}$endpoint"
            val req = Request.Builder()
                .url(url)
                .post(envelope.toString().toRequestBody(jsonMediaType))
                .build()
            client.newCall(req).execute().use { res ->
                val body = res.body?.string().orEmpty()
                if (res.isSuccessful) {
                    BridgeResponse(true, "Dispatched to $endpoint (HTTP ${res.code})", body)
                } else {
                    BridgeResponse(false, "Bridge rejected $endpoint (HTTP ${res.code})", body)
                }
            }
        } catch (e: Exception) {
            BridgeResponse(false, "Bridge dispatch error: ${e.localizedMessage ?: "Connection failed"}")
        }
    }

    suspend fun wakeWorkstation(baseUrl: String, sessionKey: String, macAddress: String = ""): BridgeResponse {
        val body = JSONObject().apply {
            put("action", "WAKE_WORKSTATION")
            if (macAddress.isNotBlank()) put("mac", macAddress.trim())
        }
        return sendEncryptedAction(baseUrl, sessionKey, "/api/wake", body)
    }

    suspend fun sendSystemControl(baseUrl: String, sessionKey: String, controlCommand: String): BridgeResponse {
        val body = JSONObject().apply {
            put("action", "SYSTEM_CONTROL")
            put("command", controlCommand)
        }
        return sendEncryptedAction(baseUrl, sessionKey, "/api/control", body)
    }

    suspend fun relayCommand(baseUrl: String, sessionKey: String, commandText: String): BridgeResponse {
        val body = JSONObject().apply {
            put("action", "RELAY_COMMAND")
            put("text", commandText)
        }
        return sendEncryptedAction(baseUrl, sessionKey, "/api/relay", body)
    }

    suspend fun pushEncryptedClipboard(baseUrl: String, sessionKey: String, clipboardText: String): BridgeResponse {
        val body = JSONObject().apply {
            put("action", "CLIPBOARD_PUSH")
            put("content", clipboardText)
        }
        return sendEncryptedAction(baseUrl, sessionKey, "/api/clipboard", body)
    }

    suspend fun fetchEncryptedClipboard(baseUrl: String, sessionKey: String): BridgeResponse =
        withContext(Dispatchers.IO) {
            if (sessionKey.isBlank()) {
                return@withContext BridgeResponse(false, "Set a Bridge Session Key first.")
            }
            try {
                val url = "${cleanBaseUrl(baseUrl)}/api/clipboard"
                val req = Request.Builder().url(url).get().build()
                client.newCall(req).execute().use { res ->
                    val raw = res.body?.string().orEmpty()
                    if (!res.isSuccessful) {
                        return@withContext BridgeResponse(false, "Fetch failed (HTTP ${res.code})")
                    }
                    val json = JSONObject(raw)
                    val encryptedPayload = json.optString("payload", "")
                    if (encryptedPayload.isBlank()) {
                        BridgeResponse(true, "Clipboard empty on server", "")
                    } else {
                        val plain = decryptAes256Cbc(encryptedPayload, sessionKey)
                        BridgeResponse(true, "Decrypted clipboard payload", plain)
                    }
                }
            } catch (e: Exception) {
                BridgeResponse(false, "Clipboard fetch error: ${e.localizedMessage ?: "Failed"}")
            }
        }
}
