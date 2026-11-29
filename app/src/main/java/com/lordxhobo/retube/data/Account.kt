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
        Prefs.putString("tokenClientId", null)
        Prefs.putString("tokenClientSecret", null)
        saveAccess(null, 0)
        load()
    }

    private fun deviceId(): String =
        Prefs.getString("deviceId") ?: UUID.randomUUID().toString().also { Prefs.putString("deviceId", it) }

    /**
     * The YouTube TV app's client id/secret. Tokens only work with the pair they were issued
     * for, so once signed in that pair is always used. Otherwise: the saved one, else the
     * well-known pair, and only if that's rejected the (slow) fresh read from youtube.com/tv.
     */
    private fun clientCreds(): Pair<String, String> {
        val tokenId = Prefs.getString("tokenClientId")
        val tokenSecret = Prefs.getString("tokenClientSecret")
        if (tokenId != null && tokenSecret != null) return tokenId to tokenSecret
        val cachedId = Prefs.getString("clientId")
        val cachedSecret = Prefs.getString("clientSecret")
        if (cachedId != null && cachedSecret != null) return cachedId to cachedSecret
        return FALLBACK_ID to FALLBACK_SECRET
    }

    /** Reads the current pair from the YouTube TV web app. Slow; only used if the others fail. */
    private fun freshClientCreds(): Pair<String, String>? = runCatching {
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
        pair
    }.getOrNull()

    /** The pair used for the sign-in in progress. */
    private var signInCreds: Pair<String, String>? = null

    suspend fun requestDeviceCode(): DeviceCode = withContext(Dispatchers.IO) {
        fun ask(creds: Pair<String, String>): Pair<Int, JSONObject?> {
            val body = JSONObject()
                .put("client_id", creds.first)
                .put("device_id", deviceId())
                .put("model_name", "ytlr::")
                .put("scope", SCOPE)
            val (code, text) = Http.postJson(CODE_URL, body.toString())
            return code to runCatching { JSONObject(text) }.getOrNull()
        }
        var creds = clientCreds()
        var (code, json) = ask(creds)
        if (code !in 200..299 || json?.has("user_code") != true) {
            // The quick pair was rejected: read the current one from YouTube and try once more.
            val fresh = freshClientCreds()
            if (fresh != null && fresh != creds) {
                creds = fresh
                val retry = ask(creds)
                code = retry.first
                json = retry.second
            }
        }
        if (code !in 200..299 || json?.has("user_code") != true) {
            throw IllegalStateException("Couldn't get a sign-in code (HTTP $code)")
        }
        signInCreds = creds
        val j = json!!
        DeviceCode(
            deviceCode = j.getString("device_code"),
            userCode = j.getString("user_code"),
            verificationUrl = j.optString("verification_url", "https://www.youtube.com/activate"),
            intervalSec = j.optInt("interval", 5).coerceAtLeast(2),
            expiresInSec = j.optInt("expires_in", 1800)
        )
    }

    /** Polls until the code is entered on the phone. Returns false if the code expired. */
    suspend fun waitForSignIn(code: DeviceCode): Boolean = withContext(Dispatchers.IO) {
        val (id, secret) = signInCreds ?: clientCreds()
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
                Prefs.putString("tokenClientId", id)
                Prefs.putString("tokenClientSecret", secret)
                saveAccess(json.optString("access_token", "").ifEmpty { null },
                    System.currentTimeMillis() + json.optLong("expires_in", 3600) * 1000 - 60_000)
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
        if (accessToken == null) {
            // Reuse the token from last time if it's still valid: saves a request on every launch.
            accessToken = Prefs.getString("accessToken")
            expiresAt = Prefs.getLong("accessExpires")
        }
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
            saveAccess(token, System.currentTimeMillis() + json.optLong("expires_in", 3600) * 1000 - 60_000)
            return token
        }
        if (json?.optString("error") == "invalid_grant") {
            // Access was revoked from the Google account.
            signOut()
        }
        return null
    }

    private fun saveAccess(token: String?, expires: Long) {
        accessToken = token
        expiresAt = expires
        Prefs.putString("accessToken", token)
        Prefs.putLong("accessExpires", expires)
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
