package com.lordxhobo.retube.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.UUID

data class DeviceCode(
    val deviceCode: String,
    val userCode: String,
    val verificationUrl: String,
    val intervalSec: Int,
    val expiresInSec: Int
)

/**
 * Google sign-in the way the YouTube TV app does it: the TV shows a code, you enter it at
 * youtube.com/activate on your phone, and we get a refresh token for the TV client.
 */
object Account {
    private const val CODE_URL = "https://www.youtube.com/o/oauth2/device/code"
    private const val TOKEN_URL = "https://www.youtube.com/o/oauth2/token"
    private const val SCOPE = "http://gdata.youtube.com https://www.googleapis.com/auth/youtube-paid-content"

    // Fallback if the client id can't be read from the TV app's script.
    private const val FALLBACK_ID = "861556708454-d6dlm3lh05idd8npek18k6be8ba3oc68.apps.googleusercontent.com"
    private const val FALLBACK_SECRET = "SboVhoG9s0rNafixCSGGKXAT"

    var signedIn by mutableStateOf(false)
        private set
    var name by mutableStateOf<String?>(null)
        private set
    var avatar by mutableStateOf<String?>(null)
        private set

    private var accessToken: String? = null
    private var expiresAt = 0L

    fun load() {
        signedIn = Prefs.getString("refreshToken") != null
        name = Prefs.getString("accountName")
        avatar = Prefs.getString("accountAvatar")
    }

    fun signOut() {
        Prefs.putString("refreshToken", null)
        Prefs.putString("accountName", null)
        Prefs.putString("accountAvatar", null)
        accessToken = null
        expiresAt = 0
        load()
    }

    private fun deviceId(): String =
        Prefs.getString("deviceId") ?: UUID.randomUUID().toString().also { Prefs.putString("deviceId", it) }

    /** Reads the current client id/secret from the YouTube TV web app, cached for a week. */
    private fun clientCreds(): Pair<String, String> {
        val cachedId = Prefs.getString("clientId")
        val cachedSecret = Prefs.getString("clientSecret")
        val fresh = System.currentTimeMillis() - Prefs.getLong("clientCredsAt") < 7L * 24 * 3600 * 1000
        if (cachedId != null && cachedSecret != null && fresh) return cachedId to cachedSecret
        return runCatching {
            val page = Http.getText("https://www.youtube.com/tv", mapOf("User-Agent" to InnerTube.TV_UA))
            val scriptPath = listOf(
                Regex("id=\"base-js\" src=\"(.*?)\""),
                Regex("\\.src = '(.*?m=base)'"),
                Regex("\\.src = '(.*?)'; .\\.id = 'base-js'")
            ).firstNotNullOf { it.find(page)?.groupValues?.get(1) }
            val scriptUrl = if (scriptPath.startsWith("http")) scriptPath else "https://www.youtube.com$scriptPath"
            val js = Http.getText(scriptUrl, mapOf("User-Agent" to InnerTube.TV_UA))
            val m = Regex("clientId:\"([-\\w]+\\.apps\\.googleusercontent\\.com)\",\\n?[\$\\w]+:\"(\\w+)\"").find(js)!!
            val pair = m.groupValues[1] to m.groupValues[2]
            Prefs.putString("clientId", pair.first)
            Prefs.putString("clientSecret", pair.second)
            Prefs.putLong("clientCredsAt", System.currentTimeMillis())
            pair
        }.getOrElse {
            if (cachedId != null && cachedSecret != null) cachedId to cachedSecret
            else FALLBACK_ID to FALLBACK_SECRET
        }
    }

    suspend fun requestDeviceCode(): DeviceCode = withContext(Dispatchers.IO) {
        val (id, _) = clientCreds()
        val body = JSONObject()
            .put("client_id", id)
            .put("device_id", deviceId())
            .put("model_name", "ytlr::")
            .put("scope", SCOPE)
        val (code, text) = Http.postJson(CODE_URL, body.toString())
        val json = JSONObject(text)
        if (code !in 200..299 || !json.has("user_code")) {
            throw IllegalStateException("Couldn't get a sign-in code (HTTP $code)")
        }
        DeviceCode(
            deviceCode = json.getString("device_code"),
            userCode = json.getString("user_code"),
            verificationUrl = json.optString("verification_url", "https://www.youtube.com/activate"),
            intervalSec = json.optInt("interval", 5).coerceAtLeast(2),
            expiresInSec = json.optInt("expires_in", 1800)
        )
    }

    /** Polls until the code is entered on the phone. Returns false if the code expired. */
    suspend fun waitForSignIn(code: DeviceCode): Boolean = withContext(Dispatchers.IO) {
        val (id, secret) = clientCreds()
        val deadline = System.currentTimeMillis() + code.expiresInSec * 1000L
        while (System.currentTimeMillis() < deadline) {
            delay(code.intervalSec * 1000L)
            val body = JSONObject()
                .put("code", code.deviceCode)
                .put("client_id", id)
                .put("client_secret", secret)
                .put("grant_type", "http://oauth.net/grant_type/device/1.0")
            val (_, text) = runCatching { Http.postJson(TOKEN_URL, body.toString()) }.getOrNull() ?: continue
            val json = runCatching { JSONObject(text) }.getOrNull() ?: continue
            val refresh = json.optString("refresh_token", "")
            if (refresh.isNotEmpty()) {
                Prefs.putString("refreshToken", refresh)
                accessToken = json.optString("access_token", "").ifEmpty { null }
                expiresAt = System.currentTimeMillis() + json.optLong("expires_in", 3600) * 1000 - 60_000
                withContext(Dispatchers.Main) { signedIn = true }
                runCatching { loadProfile() }
                return@withContext true
            }
            val error = json.optString("error", "")
            if (error == "expired_token" || error == "access_denied") return@withContext false
        }
        false
    }

    /** A valid access token, refreshing it if needed. Blocking; call from IO. */
    @Synchronized
    fun bearer(): String? {
        val refresh = Prefs.getString("refreshToken") ?: return null
        if (accessToken != null && System.currentTimeMillis() < expiresAt) return accessToken
        val (id, secret) = clientCreds()
        val body = JSONObject()
            .put("refresh_token", refresh)
            .put("client_id", id)
            .put("client_secret", secret)
            .put("grant_type", "refresh_token")
        val (code, text) = Http.postJson(TOKEN_URL, body.toString())
        val json = runCatching { JSONObject(text) }.getOrNull()
        val token = json?.optString("access_token", "")
        if (json != null && code in 200..299 && !token.isNullOrEmpty()) {
            accessToken = token
            expiresAt = System.currentTimeMillis() + json.optLong("expires_in", 3600) * 1000 - 60_000
            return token
        }
        if (json?.optString("error") == "invalid_grant") {
            // Access was revoked from the Google account.
            signOut()
        }
        return null
    }

    /** Fetches the account's name and picture for the menu. Blocking. */
    fun loadProfile() {
        val res = InnerTube.call("account/accounts_list", JSONObject().put(
            "accountReadMask", JSONObject()
                .put("returnOwner", true)
                .put("returnBrandAccounts", true)
                .put("returnPersonaAccounts", false)
        )) ?: return
        val accountName = Json.text(Json.findFirst(res, "accountName"))
        val photo = (Json.findFirst(res, "accountPhoto") as? JSONObject)
            ?.optJSONArray("thumbnails")?.let { arr ->
                if (arr.length() > 0) arr.getJSONObject(arr.length() - 1).optString("url") else null
            }
        Prefs.putString("accountName", accountName)
        Prefs.putString("accountAvatar", photo)
        name = accountName
        avatar = photo
    }
}
