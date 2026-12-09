package com.nxiwnetwork.client

import android.content.Context
import android.provider.Settings
import android.webkit.WebSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLEncoder
import java.util.UUID

object VkApiJoin {
    private const val API_VERSION = "5.275"
    private const val OK_APP_KEY = "CGMMEJLGDIHBABABA"
    private const val DEFAULT_OK_BASE = "https://calls.okcdn.ru/"
    private const val TIMEOUT_MS = 10_000

    suspend fun join(context: Context, hash: String): Result<VkTurnCreds> = withContext(Dispatchers.IO) {
        runCatching {
            val appContext = context.applicationContext
            val token = VkCalls.token(appContext) ?: error("нет токена VK")
            val ua = WebSettings.getDefaultUserAgent(appContext)

            val callTokenReply = post(
                "https://api.vk.ru/method/messages.getCallToken?v=$API_VERSION",
                form("access_token" to token),
                ua
            )
            apiError(callTokenReply)?.let { error("getCallToken: $it") }
            val callReply = callTokenReply.optJSONObject("response") ?: error("getCallToken: нет response")
            val callToken = callReply.optString("token").ifBlank { error("getCallToken: нет token") }
            val endpoint = okEndpoint(callReply.optString("api_base_url"))

            val sessionData = JSONObject()
                .put("version", 3)
                .put("device_id", deviceId(appContext, hash))
                .put("client_version", 1.1)
                .put("client_type", "SDK_JS")
                .put("auth_token", callToken)
                .toString()
            val login = post(
                endpoint,
                form(
                    "session_data" to sessionData,
                    "method" to "auth.anonymLogin",
                    "format" to "JSON",
                    "application_key" to OK_APP_KEY
                ),
                ua
            )
            apiError(login)?.let { error("anonymLogin: $it") }
            val sessionKey = login.optString("session_key").ifBlank { error("anonymLogin: нет session_key") }

            val joined = post(
                endpoint,
                form(
                    "joinLink" to hash,
                    "isVideo" to "false",
                    "protocolVersion" to "5",
                    "capabilities" to "2F7F",
                    "method" to "vchat.joinConversationByLink",
                    "format" to "JSON",
                    "application_key" to OK_APP_KEY,
                    "session_key" to sessionKey
                ),
                ua
            )
            apiError(joined)?.let { message ->
                if (message.contains("not found", true) || message.contains("finished", true) || message.contains("ended", true)) {
                    throw VkCallNotFoundException()
                }
                error("join: $message")
            }
            parseTurn(joined.optJSONObject("turn_server")) ?: error("join: нет turn_server")
        }
    }

    fun parseTurn(turn: JSONObject?): VkTurnCreds? {
        turn ?: return null
        val user = turn.optString("username")
        val pass = turn.optString("credential").ifBlank { turn.optString("password") }
        val urls = buildList {
            turn.optJSONArray("urls")?.let { arr ->
                for (i in 0 until arr.length()) arr.optString(i).takeIf { it.isNotBlank() }?.let(::add)
            }
            turn.optString("url").takeIf { it.isNotBlank() }?.let(::add)
        }
        if (user.isBlank() || pass.isBlank() || urls.isEmpty()) return null
        return VkTurnCreds(user, pass, urls, turn.optInt("lifetime", 0))
    }

    private val longToken = Regex("""[A-Za-z0-9_$-]{32,}""")

    fun scrub(text: String): String = longToken.replace(text, "<…>")

    private fun deviceId(context: Context, hash: String): String {
        val androidId = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID) ?: "unknown"
        return UUID.nameUUIDFromBytes("nxiw:$androidId:$hash".toByteArray()).toString()
    }

    private fun okEndpoint(apiBaseUrl: String): String {
        val host = runCatching { URI(apiBaseUrl).host }.getOrNull().orEmpty()
        val trusted = host.endsWith(".okcdn.ru") || host.endsWith(".ok.ru") || host == "ok.ru"
        val base = if (apiBaseUrl.startsWith("https://") && trusted) apiBaseUrl else DEFAULT_OK_BASE
        return base.trimEnd('/') + "/fb.do"
    }

    private fun apiError(json: JSONObject): String? {
        val raw = json.optJSONObject("error")?.let { "${it.optInt("error_code")} ${it.optString("error_msg")}" }
            ?: if (json.has("error_code")) "${json.optInt("error_code")} ${json.optString("error_msg")}" else null
        return raw?.let { scrub(it).take(120) }
    }

    private fun form(vararg pairs: Pair<String, String>): String =
        pairs.joinToString("&") { (k, v) -> "$k=${URLEncoder.encode(v, "UTF-8")}" }

    private fun post(url: String, body: String, ua: String): JSONObject {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            requestMethod = "POST"
            doOutput = true
            setRequestProperty("User-Agent", ua)
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            setRequestProperty("Origin", "https://vk.ru")
            setRequestProperty("Referer", "https://vk.ru/")
        }
        try {
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val stream = if (code < 400) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            return runCatching { JSONObject(text) }.getOrElse { error("HTTP $code, ответ не JSON") }
        } finally {
            connection.disconnect()
        }
    }
}
