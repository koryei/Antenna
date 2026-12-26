package com.koryei.antenna.portal

import com.koryei.antenna.log.AppLog
import com.koryei.antenna.log.Redactor
import com.koryei.antenna.settings.PortalSettings
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

class PortalClient(
    private val settings: PortalSettings,
    private val http: OkHttpClient,
    clock: () -> Long = System::currentTimeMillis,
) {
    private val endpoint = PortalUrl.normalize(settings.portalUrl)
        ?: throw PortalException("setup", "The portal URL is not valid")
    private val template = Template(settings, clock)
    private val authLock = Mutex()

    @Volatile
    private var token: String? = null

    init {
        Redactor.register(
            settings.mac, settings.serialNumber, settings.deviceId, settings.deviceId2, settings.signature,
        )
    }

    private class TokenRejected(val detail: String) : Exception(detail)

    /** handshake followed by get_profile. */
    suspend fun connect() {
        authenticate(stale = token)
    }

    suspend fun genres(): List<Genre> {
        val js = authorized("itv", "get_genres")
        val items = js as? JsonArray ?: throw unexpected("get_genres", js)
        return items.filterIsInstance<JsonObject>()
            .map { Genre(id = it.text("id"), title = it.text("title")) }
            .filter { it.id.isNotEmpty() }
    }

    suspend fun channels(): List<Channel> {
        val js = authorized("itv", "get_all_channels")
        val items = (js as? JsonObject)?.get("data") as? JsonArray ?: throw unexpected("get_all_channels", js)
        return withContext(Dispatchers.Default) {
            items.filterIsInstance<JsonObject>()
                .map {
                    Channel(
                        id = it.text("id"),
                        number = it.text("number").toIntOrNull() ?: 0,
                        name = it.text("name"),
                        genreId = it.text("tv_genre_id"),
                        cmd = it.text("cmd"),
                    )
                }
                .sortedBy { it.number }
        }
    }

    /** Asks for one playable URL. Call only when the user has chosen to play something. */
    suspend fun createLink(cmd: String): String {
        val extra = listOf("cmd" to cmd) + template.params(settings.createLinkParams)
        val js = authorized("itv", "create_link", extra) as? JsonObject
            ?: throw PortalException("create_link", "Unexpected response")
        val error = js.text("error")
        if (error.isNotEmpty()) throw PortalException("create_link", error)

        val url = StreamCmd.stripPrefix(js.text("cmd"))
        if (!url.contains("://")) {
            val kind = if (url.isEmpty()) "no stream address returned" else "unsupported command \"${url.substringBefore(' ')}\""
            throw PortalException("create_link", kind)
        }
        return url
    }

    /** Runs a call with the current token; if the portal rejects it, signs in again and retries once. */
    private suspend fun authorized(
        type: String,
        action: String,
        params: List<Pair<String, String>> = emptyList(),
    ): JsonElement {
        val used = token ?: authenticate(stale = null)
        return try {
            request(type, action, params, used)
        } catch (rejected: TokenRejected) {
            AppLog.w("action=$action token rejected (${rejected.detail}), signing in again")
            val fresh = authenticate(stale = used)
            try {
                request(type, action, params, fresh)
            } catch (again: TokenRejected) {
                throw PortalException(action, "The portal rejected a new token (${again.detail})")
            }
        }
    }

    /** Concurrent callers share one sign-in: whoever holds a token other than [stale] just uses it. */
    private suspend fun authenticate(stale: String?): String = authLock.withLock {
        token?.takeIf { it != stale }?.let { return it }
        token = null
        val fresh = handshake()
        getProfile(fresh)
        token = fresh
        fresh
    }

    private suspend fun handshake(): String {
        val js = try {
            request("stb", "handshake", template.params(settings.handshakeParams), null)
        } catch (rejected: TokenRejected) {
            throw PortalException("handshake", rejected.detail)
        }
        val fresh = (js as? JsonObject)?.text("token").orEmpty()
        if (fresh.isEmpty()) throw unexpected("handshake", js)
        Redactor.register(fresh, (js as JsonObject).text("random"))
        return fresh
    }

    private suspend fun getProfile(fresh: String) {
        val js = try {
            request("stb", "get_profile", template.params(settings.profileParams), fresh)
        } catch (rejected: TokenRejected) {
            throw PortalException("get_profile", rejected.detail)
        }
        val profile = js as? JsonObject ?: throw unexpected("get_profile", js)
        val status = profile.text("status")
        val blocked = profile.text("block_msg")
        val message = profile.text("msg")
        AppLog.i("action=get_profile status=$status msg=$message block_msg=$blocked")
        if (blocked.isNotEmpty() && status != "0") throw PortalException("get_profile", blocked)
    }

    private suspend fun request(
        type: String,
        action: String,
        params: List<Pair<String, String>>,
        bearer: String?,
    ): JsonElement {
        val url = endpoint.load.newBuilder()
            .addQueryParameter("type", type)
            .addQueryParameter("action", action)
        (params + template.params(settings.commonParams)).forEach { (name, value) ->
            url.addQueryParameter(name, value)
        }

        val started = System.nanoTime()
        val (code, body) = try {
            val builder = Request.Builder().url(url.build())
                .header("User-Agent", template.fill(settings.userAgent))
                .header("X-User-Agent", template.fill(settings.xUserAgent))
                .header("Cookie", template.fill(settings.cookie, encode = true))
                .header("Referer", endpoint.referer)
                .header("Accept", "*/*")
            if (bearer != null) builder.header("Authorization", "Bearer $bearer")
            execute(builder.build())
        } catch (e: IOException) {
            AppLog.e("action=$action network error", e)
            throw PortalException(action, "Network error: ${Redactor.redact(e.message ?: e.javaClass.simpleName)}", e)
        } catch (e: IllegalArgumentException) {
            // OkHttp rejects header values with line breaks or non-ASCII characters.
            throw PortalException(action, "A header setting contains a character that cannot be sent", e)
        }
        AppLog.i("action=$action http=$code ms=${(System.nanoTime() - started) / 1_000_000}")

        if (code == 401 || code == 403) throw TokenRejected("HTTP $code")
        if (code !in 200..299) throw PortalException(action, "HTTP $code")

        val text = body.trim()
        if (text.startsWith("Authorization failed", ignoreCase = true) ||
            text.startsWith("Access denied", ignoreCase = true)
        ) {
            throw TokenRejected(text.take(60))
        }

        val root = try {
            withContext(Dispatchers.Default) { Json.parseToJsonElement(text) }
        } catch (e: Exception) {
            // Only non-JSON bodies are quoted (an HTML error page, a plain message).
            val snippet = if (text.startsWith("{") || text.startsWith("[")) "(truncated JSON)" else text.take(160)
            AppLog.e("action=$action parse error, length=${text.length} body=$snippet")
            throw PortalException(action, "The portal did not return JSON")
        }
        val js = (root as? JsonObject)?.get("js") ?: run {
            AppLog.e("action=$action parse error, no \"js\" field")
            throw PortalException(action, "Unexpected response")
        }
        val error = (js as? JsonObject)?.text("error").orEmpty()
        if (error.startsWith("Authorization failed", ignoreCase = true)) throw TokenRejected(error)
        return js
    }

    private fun unexpected(action: String, js: JsonElement): PortalException {
        val shape = when (js) {
            is JsonObject -> "object with ${js.keys.joinToString(",")}"
            is JsonArray -> "array of ${js.size}"
            else -> js.toString().take(20)
        }
        AppLog.e("action=$action parse error, unexpected js: $shape")
        val message = (js as? JsonObject)?.text("msg").orEmpty()
        return PortalException(action, message.ifEmpty { "Unexpected response" })
    }

    private fun JsonObject.text(key: String): String {
        val value = this[key]
        return if (value is JsonPrimitive && value !is JsonNull) value.content else ""
    }

    private suspend fun execute(request: Request): Pair<Int, String> = suspendCancellableCoroutine { cont ->
        val call = http.newCall(request)
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = cont.resumeWithException(e)

            override fun onResponse(call: Call, response: Response) {
                try {
                    response.use { cont.resume(it.code to it.body.string()) }
                } catch (e: IOException) {
                    cont.resumeWithException(e)
                }
            }
        })
    }
}
