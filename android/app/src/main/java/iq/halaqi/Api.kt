package iq.halaqi

import android.content.Context
import org.json.JSONObject
import org.json.JSONTokener
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

class ApiError(val status: Int, message: String) : Exception(message)

class Api(context: Context, private val base: String = BuildConfig.SUPABASE_URL, private val key: String = BuildConfig.SUPABASE_KEY) {
    private val prefs = context.getSharedPreferences("session", Context.MODE_PRIVATE)
    var session: JSONObject? = prefs.getString("s", null)?.let { JSONObject(it) }
        private set
    var onSignedOut: () -> Unit = {}
    val userId get() = session?.optJSONObject("user")?.optString("id") ?: ""

    private fun save(s: JSONObject?) { session = s; prefs.edit().putString("s", s?.toString()).apply() }

    private val http = OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(25, TimeUnit.SECONDS).build()

    fun raw(path: String, method: String = "GET", body: JSONObject? = null, prefer: String? = null, token: String? = null): Any? {
        val json = "application/json".toMediaType()
        val payload = body?.toString()?.toRequestBody(json) ?: if (method == "POST") "{}".toRequestBody(json) else null
        val req = Request.Builder().url(base + path).method(method, payload)
            .header("apikey", key).header("Authorization", "Bearer ${token ?: key}")
        if (prefer != null) req.header("Prefer", prefer)
        http.newCall(req.build()).execute().use { res ->
            val text = res.body?.string() ?: ""
            val data = if (text.isBlank()) null else runCatching { JSONTokener(text).nextValue() }.getOrNull()
            if (res.code >= 400) {
                val o = data as? JSONObject
                throw ApiError(res.code, o?.str("error")?.ifBlank { null } ?: o?.str("message")?.ifBlank { null } ?: "تعذر الاتصال")
            }
            return data
        }
    }

    @Synchronized
    fun token(): String? {
        val s = session ?: return null
        if (s.optLong("expires_at") * 1000 - System.currentTimeMillis() > 60_000) return s.getString("access_token")
        try {
            save(raw("/auth/v1/token?grant_type=refresh_token", "POST", obj("refresh_token" to s.getString("refresh_token"))) as JSONObject)
        } catch (e: ApiError) {
            if (e.status in listOf(400, 401, 403)) { save(null); onSignedOut() }
            throw e
        }
        return session?.getString("access_token")
    }

    fun call(path: String, method: String = "GET", body: JSONObject? = null, prefer: String? = null) = raw(path, method, body, prefer, token())
    fun rpc(name: String, args: JSONObject = JSONObject()) = call("/rest/v1/rpc/$name", "POST", args)

    fun signIn(login: String, password: String) {
        val l = login.trim().lowercase()
        val email = if ("@" in l) l else intlPhone(l) + "@phone.halaqi.app"
        try { save(raw("/auth/v1/token?grant_type=password", "POST", obj("email" to email, "password" to password)) as JSONObject) }
        catch (e: ApiError) { throw if (e.status == 400) ApiError(400, "الرقم أو كلمة المرور غير صحيحة") else e }
    }
    fun signUp(login: String, password: String, shop: String, owner: String) {
        raw("/functions/v1/account", "POST", obj("action" to "signup", "login" to login, "password" to password, "shop_name" to shop, "owner_name" to owner))
        signIn(login, password)
    }
    fun signOut() {
        runCatching { call("/auth/v1/logout?scope=local", "POST") }
        save(null)
    }
    fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")
}
