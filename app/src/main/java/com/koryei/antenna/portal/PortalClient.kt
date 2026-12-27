package com.koryei.antenna.portal

import com.koryei.antenna.log.AppLog
import com.koryei.antenna.log.Redactor
import com.koryei.antenna.settings.PortalSettings
import java.io.IOException
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromStream
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okio.BufferedSource
import okio.ByteString.Companion.decodeHex

class PortalClient(
    private val settings: PortalSettings,
    private val http: OkHttpClient,
    clock: () -> Long = System::currentTimeMillis,
) {
    private val endpoint = PortalUrl.normalize(settings.portalUrl)
        ?: throw PortalException("setup", "The portal address is not valid")
    private val template = Template(settings, clock)
    private val authLock = Mutex()
    private val zone: TimeZone = TimeZone.getTimeZone(settings.timezone)

    @Volatile
    private var token: String? = null

    /** What get_profile said about the account at the last sign-in. */
    @Volatile
    var profileNote: String = ""
        private set

    init {
        Redactor.register(
            settings.mac, settings.mac.replace(":", ""), settings.serialNumber, settings.deviceId,
            settings.deviceId2, settings.signature,
            // Errors name the portal without a URL around it, both as typed and as sent.
            endpoint.load.host, settings.portalUrl.trim().substringAfter("://").substringBefore('/').substringBefore(':'),
        )
    }

    private class TokenRejected(val detail: String) : Exception(detail)

    private companion object {
        const val MAX_PAGES = 20
        val SEASON_NUMBER = Regex("""(?i)(?:season|\bs)\s*(\d+)""")
        val FIRST_NUMBER = Regex("""\d+""")
        val BOM = "efbbbf".decodeHex()
        /** Bytes. Far more than any reply read whole; the channel list is decoded as it arrives. */
        const val LARGEST_REPLY = 8L * 1024 * 1024
        /** Bytes. A channel list is far longer than this. */
        const val SHORT_REPLY = 4_096L
        /** Actions that always answer with data while the token is good. */
        val ALWAYS_DATA = setOf("create_link", "get_all_channels", "get_genres", "get_categories", "get_ordered_list")
        val wire = Json { ignoreUnknownKeys = true }
        val PLAIN_WORD = Regex("[A-Za-z0-9_]{1,20}")
        /** A scheme at the very start, so an unknown player word is reported instead of played. */
        val ADDRESS = Regex("^[a-z][a-z0-9+.-]*://", RegexOption.IGNORE_CASE)
    }

    /** handshake followed by get_profile. */
    suspend fun connect() {
        authenticate(stale = token)
    }

    /** Live genres, or movie and series categories. */
    suspend fun categories(kind: Kind): List<Category> {
        val action = if (kind == Kind.LIVE) "get_genres" else "get_categories"
        val js = authorized(kind.api, action)
        val items = js as? JsonArray ?: throw unexpected(action, js)
        return items.filterIsInstance<JsonObject>()
            .map { Category(id = it.text("id"), title = it.text("title")) }
            .distinctById { it.id }
    }

    /**
     * By far the largest reply: tens of megabytes for a long list, most of it fields the app has no
     * use for. It is decoded as it arrives, keeping only what is shown, so it never sits whole in memory.
     */
    suspend fun channels(): List<Channel> {
        val items = authorized("itv", "get_all_channels", read = ::readChannels)
        return withContext(Dispatchers.Default) {
            items.distinctById { it.id }.map {
                Channel(
                    id = it.id,
                    number = it.number.toIntOrNull() ?: 0,
                    name = it.name,
                    genreId = it.genre,
                    cmd = it.cmd,
                    logo = logoUrl(it.logo),
                )
            }.sortedBy { it.number }
        }
    }

    /** The current programme and the ones after it. */
    suspend fun shortEpg(channelId: String, size: Int = 4): List<Programme> {
        val js = authorized("itv", "get_short_epg", listOf("ch_id" to channelId, "size" to "$size"))
        val items = js as? JsonArray ?: return emptyList()
        // Some portals send zero for the timestamps and give the times in words only.
        fun JsonObject.time(stamp: String, words: String) =
            text(stamp).toLongOrNull()?.takeIf { it > 0 } ?: parseTime(text(words))
        return items.filterIsInstance<JsonObject>().mapNotNull {
            val start = it.time("start_timestamp", "time")
            val stop = it.time("stop_timestamp", "time_to")
            if (start == null || stop == null || stop <= start) return@mapNotNull null
            Programme(start, stop, it.text("name"), it.text("descr"))
        }.sortedBy { it.start }
    }

    /** A guide request returned as the portal sent it, so the connection check can describe its shape. */
    suspend fun rawGuide(action: String, params: List<Pair<String, String>>): JsonElement =
        authorized("itv", action, params)

    /** One page of a movie or series list. Pages start at 1. */
    suspend fun titles(kind: Kind, categoryId: String, page: Int, search: String = ""): TitlePage {
        val params = buildList {
            add("category" to categoryId.ifEmpty { "*" })
            add("movie_id" to "0")
            add("season_id" to "0")
            add("episode_id" to "0")
            add("p" to page.toString())
            add("sortby" to "added")
            if (search.isNotEmpty()) add("search" to search)
        }
        val (items, js) = orderedList(kind, params)
        return TitlePage(
            items = items.map { title(kind, it) }.distinctById { it.id },
            page = page,
            total = js.text("total_items").toIntOrNull() ?: items.size,
            pageSize = js.text("max_page_items").toIntOrNull()?.takeIf { it > 0 } ?: items.size.coerceAtLeast(1),
        )
    }

    suspend fun seasons(seriesId: String): List<Season> {
        val items = everyPage(listOf("movie_id" to seriesId, "season_id" to "0", "episode_id" to "0"))
        return items.map {
            Season(
                id = it.text("id"),
                name = it.text("name"),
                cmd = it.text("cmd"),
                episodeNumbers = it.numbers("series"),
            )
        }.sortedBy { seasonNumber(it.name) }
    }

    /** "Season 2 (2021)" is season 2. */
    private fun seasonNumber(name: String): Int =
        (SEASON_NUMBER.find(name)?.groupValues?.get(1) ?: FIRST_NUMBER.find(name)?.value)?.toIntOrNull() ?: 0

    /** Episodes of a season, paging through the portal's list only as far as that one season. */
    suspend fun episodes(seriesId: String, season: Season): List<Episode> {
        if (season.episodeNumbers.isNotEmpty()) {
            return season.episodeNumbers.distinct().sorted().map {
                Episode(id = "${season.id}:$it", name = "Episode $it", cmd = season.cmd, series = it.toString())
            }
        }
        val items = everyPage(listOf("movie_id" to seriesId, "season_id" to season.id, "episode_id" to "0"))
        return items.map { Episode(it.text("id"), it.text("name"), it.text("cmd"), series = "") }
    }

    /**
     * Every page of a show's seasons or episodes, each ID once. A portal may leave out the total, so
     * the end is also a short page, or one with nothing new on it.
     */
    private suspend fun everyPage(params: List<Pair<String, String>>): List<JsonObject> {
        val found = LinkedHashMap<String, JsonObject>()
        for (page in 1..MAX_PAGES) {
            val (items, js) = orderedList(Kind.SERIES, params + ("p" to page.toString()))
            val before = found.size
            for (item in items) item.text("id").takeIf { it.isNotEmpty() }?.let { found.putIfAbsent(it, item) }
            val total = js.text("total_items").toIntOrNull() ?: 0
            val last = if (total > 0) found.size >= total else items.size < (js.text("max_page_items").toIntOrNull() ?: 0)
            if (last || found.size == before) break
        }
        return found.values.toList()
    }

    /** For portals that keep the playable command on a file list under a movie or episode. */
    suspend fun fileCmd(kind: Kind, movieId: String, seasonId: String = "0", episodeId: String = "0"): String {
        val (items, _) = orderedList(kind, listOf("movie_id" to movieId, "season_id" to seasonId, "episode_id" to episodeId, "p" to "1"))
        return items.firstNotNullOfOrNull { it.text("cmd").ifEmpty { null } }
            ?: throw PortalException("get_ordered_list", "No playable file for this title")
    }

    /**
     * Asks for one playable URL. Call only when the user has chosen to play something.
     * Series episodes are linked through `vod`, with the episode number in `series`.
     */
    suspend fun createLink(cmd: String, kind: Kind = Kind.LIVE, series: String = ""): String {
        val type = if (kind == Kind.LIVE) "itv" else "vod"
        val own = buildList {
            add("cmd" to cmd)
            if (series.isNotEmpty()) add("series" to series)
        }
        val taken = own.map { it.first }.toSet()
        val extra = own + template.params(settings.createLinkParams).filter { it.first !in taken }
        val js = authorized(type, "create_link", extra) as? JsonObject
            ?: throw PortalException("create_link", "Unexpected response")
        val error = js.text("error")
        if (error.isNotEmpty()) throw PortalException("create_link", error)

        val url = StreamCmd.stripPrefix(js.text("cmd"))
        if (!ADDRESS.containsMatchIn(url)) {
            // Only a plain word is repeated back: anything else may be an address.
            val word = url.substringBefore(' ')
            val problem = when {
                url.isEmpty() -> "no stream address returned"
                PLAIN_WORD.matches(word) -> "unsupported command \"$word\""
                else -> "unsupported command"
            }
            throw PortalException("create_link", problem)
        }
        // The stream server is often not the portal, and its errors must not name it either.
        Redactor.register(url.toHttpUrlOrNull()?.host)
        return url
    }

    private suspend fun orderedList(kind: Kind, params: List<Pair<String, String>>): Pair<List<JsonObject>, JsonObject> {
        val js = authorized(kind.api, "get_ordered_list", params) as? JsonObject
            ?: throw PortalException("get_ordered_list", "Unexpected response")
        val data = js["data"] as? JsonArray ?: throw unexpected("get_ordered_list", js)
        return data.filterIsInstance<JsonObject>() to js
    }

    private fun title(kind: Kind, item: JsonObject) = Title(
        id = item.text("id"),
        kind = kind,
        name = item.text("name").ifEmpty { item.text("o_name") },
        poster = posterUrl(item.text("screenshot_uri")),
        description = item.text("description"),
        year = item.text("year").take(4),
        rating = item.text("rating_imdb").takeIf { (it.toFloatOrNull() ?: 0f) > 0f }.orEmpty(),
        genres = item.text("genres_str"),
        minutes = item.text("time").toIntOrNull() ?: 0,
        cmd = item.text("cmd"),
        episodeNumbers = item.numbers("series"),
    )

    /** Assumption: bare logo names live under the portal's `misc/logos/320/`. */
    private fun logoUrl(logo: String): String = when {
        logo.isEmpty() -> ""
        "://" in logo -> logo
        logo.startsWith("/") -> endpoint.load.resolve(logo)?.toString().orEmpty()
        else -> endpoint.referer.removeSuffix("c/") + "misc/logos/320/" + logo
    }

    private fun posterUrl(path: String): String = when {
        path.isEmpty() -> ""
        "://" in path -> path
        // A bare path belongs under the portal's own folder, as logos do, not beside load.php.
        else -> endpoint.referer.removeSuffix("c/").toHttpUrlOrNull()?.resolve(path)?.toString().orEmpty()
    }

    /** `yyyy-MM-dd HH:mm:ss` in the configured timezone, to epoch seconds. */
    private fun parseTime(value: String): Long? {
        val format = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).apply { timeZone = zone }
        return format.parse(value, ParsePosition(0))?.let { it.time / 1000 }
    }

    private fun JsonObject.numbers(key: String): List<Int> =
        (this[key] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content?.toIntOrNull() }.orEmpty()

    /** Runs a call with the current token; if the portal rejects it, signs in again and retries once. */
    private suspend fun authorized(
        type: String,
        action: String,
        params: List<Pair<String, String>> = emptyList(),
    ): JsonElement = authorized(type, action, params, ::readJson)

    private suspend fun <T> authorized(
        type: String,
        action: String,
        params: List<Pair<String, String>> = emptyList(),
        read: (action: String, body: BufferedSource) -> T,
    ): T {
        val used = token ?: authenticate(stale = null)
        return try {
            request(type, action, params, used, read)
        } catch (rejected: TokenRejected) {
            AppLog.w("action=$action token rejected (${rejected.detail}), signing in again")
            val fresh = authenticate(stale = used)
            try {
                request(type, action, params, fresh, read)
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
            request("stb", "handshake", template.params(settings.handshakeParams), null, ::readJson)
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
            request("stb", "get_profile", template.params(settings.profileParams), fresh, ::readJson)
        } catch (rejected: TokenRejected) {
            throw PortalException("get_profile", rejected.detail)
        }
        val profile = js as? JsonObject ?: throw unexpected("get_profile", js)
        val status = profile.text("status")
        val blocked = profile.text("block_msg")
        val message = profile.text("msg")
        profileNote = "status=$status msg=$message block_msg=$blocked"
        AppLog.i("action=get_profile $profileNote")
        // 1 is a blocked box and 2 one asked to log in; either may explain itself only in `msg`.
        val reason = when {
            blocked.isNotEmpty() && status != "0" -> blocked
            status == "1" || status == "2" -> message
            else -> ""
        }
        if (reason.isNotEmpty()) throw PortalException("get_profile", reason)
    }

    private suspend fun <T> request(
        type: String,
        action: String,
        params: List<Pair<String, String>>,
        bearer: String?,
        read: (action: String, body: BufferedSource) -> T,
    ): T {
        val url = endpoint.load.newBuilder()
            .addQueryParameter("type", type)
            .addQueryParameter("action", action)
        (params + template.params(settings.commonParams)).forEach { (name, value) ->
            url.addQueryParameter(name, value)
        }

        val started = System.nanoTime()
        val answer = try {
            val builder = Request.Builder().url(url.build())
                .header("User-Agent", template.fill(settings.userAgent))
                .header("X-User-Agent", template.fill(settings.xUserAgent))
                .header("Cookie", template.fill(settings.cookie, encode = true))
                .header("Referer", endpoint.referer)
                .header("Accept", "*/*")
            if (bearer != null) builder.header("Authorization", "Bearer $bearer")
            execute(builder.build()) { body -> read(action, body) }
        } catch (e: IOException) {
            AppLog.e("action=$action network error", e)
            throw PortalException(action, "Network error: ${Redactor.redact(e.message ?: e.javaClass.simpleName)}", e)
        } catch (e: IllegalArgumentException) {
            // OkHttp rejects header values with line breaks or non-ASCII characters.
            throw PortalException(action, "A header setting contains a character that cannot be sent", e)
        }
        val code = answer.code
        AppLog.i("action=$action http=$code ms=${(System.nanoTime() - started) / 1_000_000}")

        if (code == 401 || code == 403) throw TokenRejected("HTTP $code")
        if (code !in 200..299) throw PortalException(action, "HTTP $code", http = code)
        return answer.value()
    }

    /** A whole reply at once, for the small ones. */
    private fun readJson(action: String, body: BufferedSource): JsonElement {
        skipPadding(body)
        // A wrong address can answer with a video or a download, which would not fit in memory.
        if (body.request(LARGEST_REPLY + 1)) throw PortalException(action, "The reply is too large")
        val text = body.readUtf8().trim()
        refusal(text)
        val root = try {
            Json.parseToJsonElement(text)
        } catch (e: Exception) {
            // Only non-JSON bodies are quoted (an HTML error page, a plain message).
            val snippet = if (text.startsWith("{") || text.startsWith("[")) "(truncated JSON)" else snippet(text)
            AppLog.e("action=$action parse error, length=${text.length} body=$snippet")
            throw PortalException(action, "The portal did not return JSON")
        }
        val js = (root as? JsonObject)?.get("js") ?: run {
            AppLog.e("action=$action parse error, no \"js\" field")
            throw PortalException(action, "Unexpected response")
        }
        // An expired token is also reported inside the usual wrapper: as words, or as a bare `false`
        // where data belongs. Other actions may honestly answer `false`, for a channel with no guide say.
        val words = when (js) {
            is JsonObject -> js.text("error")
            is JsonPrimitive -> if (js.isString) js.content else ""
            else -> ""
        }
        if (words.startsWith("Authorization failed", ignoreCase = true)) throw TokenRejected(words)
        if (action in ALWAYS_DATA && js is JsonPrimitive && !js.isString && js.content == "false") {
            throw TokenRejected("an empty reply")
        }
        return js
    }

    /** Blank lines and a byte order mark, which careless PHP puts ahead of the reply. */
    private fun skipPadding(body: BufferedSource) {
        while (body.request(1)) {
            when {
                body.rangeEquals(0, BOM) -> body.skip(BOM.size.toLong())
                body.buffer[0].toInt().toChar().isWhitespace() -> body.skip(1)
                else -> return
            }
        }
    }

    /** The start of an error page. Redacted before cutting, so a cut cannot leave half an address. */
    private fun snippet(text: String): String =
        Redactor.maskHostNames(Redactor.redact(text.take(2_000))).take(160)

    private fun refusal(text: String) {
        if (text.startsWith("Authorization failed", ignoreCase = true) ||
            text.startsWith("Access denied", ignoreCase = true)
        ) {
            throw TokenRejected(text.take(60))
        }
    }

    /** The channel list, one value at a time. */
    @OptIn(ExperimentalSerializationApi::class)
    private fun readChannels(action: String, body: BufferedSource): List<WireChannel> {
        skipPadding(body)
        // A short reply is a refusal, an expired token or an error, so it gets the same checks as any other.
        if (!body.request(SHORT_REPLY)) readJson(action, body.peek())
        if (!body.request(1) || body.buffer[0] != '{'.code.toByte()) {
            // Only the start is read: whatever this is, it may be far too large to hold.
            body.request(SHORT_REPLY)
            val text = body.buffer.readUtf8(minOf(body.buffer.size, SHORT_REPLY))
            refusal(text)
            AppLog.e("action=$action parse error, body=${snippet(text)}")
            throw PortalException(action, "The portal did not return JSON")
        }
        val page = try {
            wire.decodeFromStream<ChannelReply>(body.inputStream()).js
        } catch (e: SerializationException) {
            // The exception's message quotes the body, which holds stream addresses.
            AppLog.e("action=$action parse error (${e.javaClass.simpleName})")
            throw PortalException(action, "Unexpected response")
        }
        if (page?.error?.startsWith("Authorization failed", ignoreCase = true) == true) {
            throw TokenRejected(page.error)
        }
        return page?.data?.filterNotNull() ?: run {
            AppLog.e("action=$action parse error, no channel list")
            throw PortalException(action, "Unexpected response")
        }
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

    /** A reply's status and what was read from it. A failure to read counts only for a good status. */
    private class Answer<T>(val code: Int, private val result: Result<T>?) {
        fun value(): T = result!!.getOrThrow()
    }

    private suspend fun <T> execute(request: Request, read: (BufferedSource) -> T): Answer<T> =
        suspendCancellableCoroutine { cont ->
            val call = http.newCall(request)
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) = cont.resumeWithException(e)

                override fun onResponse(call: Call, response: Response) {
                    try {
                        val answer = response.use {
                            val result = if (it.isSuccessful) {
                                try {
                                    Result.success(read(it.body.source()))
                                } catch (e: IOException) {
                                    throw e
                                } catch (e: Exception) {
                                    Result.failure(e)
                                }
                            } else {
                                null
                            }
                            Answer(it.code, result)
                        }
                        cont.resume(answer)
                    } catch (e: IOException) {
                        cont.resumeWithException(e)
                    }
                }
            })
        }

    @Serializable
    private class ChannelReply(val js: ChannelPage? = null)

    @Serializable
    private class ChannelPage(
        val data: List<WireChannel?>? = null,
        @Serializable(Loose::class) val error: String = "",
    )

    @Serializable
    private class WireChannel(
        @Serializable(Loose::class) val id: String = "",
        @Serializable(Loose::class) val number: String = "",
        @Serializable(Loose::class) val name: String = "",
        @SerialName("tv_genre_id") @Serializable(Loose::class) val genre: String = "",
        @Serializable(Loose::class) val cmd: String = "",
        @Serializable(Loose::class) val logo: String = "",
    )

    /** Portals send the same field as text on one system and a number on another. */
    private object Loose : KSerializer<String> {
        override val descriptor = PrimitiveSerialDescriptor("Loose", PrimitiveKind.STRING)

        override fun deserialize(decoder: Decoder): String {
            val value = (decoder as JsonDecoder).decodeJsonElement()
            return if (value is JsonPrimitive && value !is JsonNull) value.content else ""
        }

        override fun serialize(encoder: Encoder, value: String) = encoder.encodeString(value)
    }
}
