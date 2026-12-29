package lb.kiral.qayd.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** The real server calls: plain HttpURLConnection and org.json, no extra library to carry. */
object SyncHttp : SyncTransport {

    private const val TIMEOUT_MS = 15_000

    override suspend fun login(baseUrl: String, email: String, password: String, deviceName: String): JSONObject {
        val body = JSONObject().apply {
            put("email", email.trim())
            put("password", password)
            put("device_name", deviceName)
            put("platform", "android")
        }
        return call(baseUrl, "POST", "api/v1/login", body, null)
    }

    override suspend fun me(baseUrl: String, token: String): JSONObject =
        call(baseUrl, "GET", "api/v1/me", null, token)

    override suspend fun pull(baseUrl: String, token: String, since: Long): JSONObject =
        call(baseUrl, "GET", "api/v1/sync?since=$since", null, token)

    override suspend fun push(baseUrl: String, token: String, mutations: JSONArray): JSONObject {
        val body = JSONObject().apply { put("mutations", mutations) }
        return call(baseUrl, "POST", "api/v1/sync", body, token)
    }

    /** The server answers 204 with no body; the token is dead from that moment on. */
    override suspend fun logout(baseUrl: String, token: String) {
        call(baseUrl, "POST", "api/v1/logout", JSONObject(), token)
    }

    private suspend fun call(
        baseUrl: String,
        method: String,
        path: String,
        body: JSONObject?,
        token: String?
    ): JSONObject = withContext(Dispatchers.IO) {
        val base = baseUrl.trim().trimEnd('/')
        val url = runCatching { URL("$base/$path") }.getOrElse {
            throw SyncHttpException(0, "عنوان السيرفر غير صحيح")
        }
        val conn = url.openConnection() as HttpURLConnection
        try {
            conn.requestMethod = method
            conn.connectTimeout = TIMEOUT_MS
            conn.readTimeout = TIMEOUT_MS
            conn.setRequestProperty("Accept", "application/json")
            if (token != null) conn.setRequestProperty("Authorization", "Bearer $token")
            if (body != null) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }

            if (body != null) {
                conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            val json = runCatching { if (text.isBlank()) JSONObject() else JSONObject(text) }.getOrElse { JSONObject() }
            if (code !in 200..299) {
                throw SyncHttpException(code, json.optString("message", "خطأ من السيرفر ($code)"))
            }
            json
        } finally {
            conn.disconnect()
        }
    }
}
