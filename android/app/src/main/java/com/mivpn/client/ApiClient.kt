package com.mivpn.client

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLEncoder

/** Contrato de respuesta del endpoint GET /v1/link-status. */
data class LinkStatus(
    val linked: Boolean,
    val active: Boolean,
    val phone: String,
    val plan: String,
    val expiresAt: Long,
    val remainingSec: Long,
    val vpnHost: String,
    val vpnPort: Int,
)

object ApiClient {
    private const val CONNECT_TIMEOUT_MS = 9_000
    private const val READ_TIMEOUT_MS = 9_000

    @Throws(IOException::class)
    fun fetchLinkStatus(baseUrl: String, deviceCode: String): LinkStatus {
        val base = normalizeBaseUrl(baseUrl)
        val code = deviceCode.trim()
        require(code.matches(Regex("[A-Za-z0-9_-]{3,128}"))) { "El device_code no tiene un formato válido." }
        val encoded = URLEncoder.encode(code, Charsets.UTF_8.name())
        val url = URL("$base/v1/link-status?device_code=$encoded")
        val connection = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            useCaches = false
            doInput = true
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Cache-Control", "no-store")
        }
        try {
            val statusCode = connection.responseCode
            val body = (if (statusCode in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader(Charsets.UTF_8)
                ?.use { it.readText() }
                ?: throw IOException("El servidor respondió sin contenido (HTTP $statusCode).")
            if (statusCode !in 200..299) throw IOException("Error del servidor (HTTP $statusCode).")
            val json = try {
                JSONObject(body)
            } catch (_: Exception) {
                throw IOException("El servidor devolvió JSON inválido.")
            }
            return LinkStatus(
                linked = json.optBoolean("linked", false),
                active = json.optBoolean("active", false),
                phone = json.optString("phone", ""),
                plan = json.optString("plan", ""),
                expiresAt = json.optLong("expires_at", 0L),
                remainingSec = json.optLong("remaining_sec", 0L).coerceAtLeast(0L),
                vpnHost = json.optString("vpn_host", ""),
                vpnPort = json.optInt("vpn_port", 0),
            )
        } finally {
            connection.disconnect()
        }
    }

    fun normalizeBaseUrl(raw: String): String {
        val value = raw.trim().trimEnd('/')
        require(value.isNotEmpty()) { "Configura la URL del servidor." }
        val uri = try {
            URI(value)
        } catch (_: Exception) {
            throw IllegalArgumentException("La URL del servidor no es válida.")
        }
        val scheme = uri.scheme?.lowercase()
        val host = uri.host?.lowercase()
        require(host != null && uri.userInfo == null && uri.query == null && uri.fragment == null) {
            "La URL debe incluir un host y no debe incluir usuario, contraseña, consulta ni fragmento."
        }
        require(scheme == "https") {
            "Usa HTTPS con un certificado TLS válido."
        }
        return value
    }
}
