package com.koryei.antenna.data

import com.koryei.antenna.log.Redactor
import com.koryei.antenna.portal.Kind
import com.koryei.antenna.portal.PortalClient
import com.koryei.antenna.portal.PortalException
import com.koryei.antenna.portal.PortalUrl
import com.koryei.antenna.settings.PortalSettings
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** One finding. [ok] is null for information that is neither good nor bad. */
data class CheckLine(val ok: Boolean?, val label: String, val detail: String) {
    override fun toString(): String {
        val mark = when (ok) {
            true -> "OK  "
            false -> "FAIL"
            null -> "-   "
        }
        return "$mark $label: $detail"
    }
}

/**
 * Makes a report safe to send to someone else. The report holds only facts chosen by the app, but the
 * portal's own messages and network errors are free text that may name the portal or the device.
 */
class Scrub(settings: PortalSettings) {
    private val hosts = listOfNotNull(
        PortalUrl.normalize(settings.portalUrl)?.load?.host,
        settings.portalUrl.substringAfter("://").substringBefore('/').substringBefore(':'),
    ).filter { it.length >= 3 }

    private val secrets = listOf(
        settings.mac, settings.mac.replace(":", ""), settings.serialNumber, settings.deviceId,
        settings.deviceId2, settings.signature,
    ).filter { it.length >= 4 }

    fun text(input: String): String {
        var out = Redactor.redact(input)
        for (secret in secrets.sortedByDescending { it.length }) out = out.replace(secret, "***", ignoreCase = true)
        out = URL.replace(out, "<address>")
        for (host in hosts) out = out.replace(host, "<portal>", ignoreCase = true)
        out = IPV4.replace(out, "<address>")
        out = IPV6.replace(out, "<address>")
        out = HOST_NAME.replace(out, "<address>")
        return LONG_CODE.replace(out, "***")
    }

    /** The shape of the portal address: enough to spot a wrong path, nothing that says whose it is. */
    fun address(typed: String): String {
        val url = (if ("://" in typed) typed.trim() else "http://${typed.trim()}").toHttpUrlOrNull()
            ?: return "not a valid address"
        val path = url.pathSegments.filter { it.isNotEmpty() }
            .joinToString("") { if (it.lowercase() in KNOWN_PATHS) "/$it" else "/<other>" }
        val port = if (url.port == if (url.isHttps) 443 else 80) "" else ":<port>"
        return "${url.scheme}://<portal>$port$path${if (typed.trim().endsWith("/")) "/" else ""}"
    }

    private companion object {
        val URL = Regex("""(?i)\b[a-z][a-z0-9+.-]*://[^\s"'<>]+""")
        val IPV4 = Regex("""\b\d{1,3}(\.\d{1,3}){3}(:\d+)?""")
        val IPV6 = Regex("""(?i)\b([0-9a-f]{1,4}:){3,7}[0-9a-f]{0,4}|\[[0-9a-f:]+]""")
        val HOST_NAME = Regex("""(?i)\b([a-z0-9-]+\.)+(?!php\b)[a-z]{2,}(:\d+)?\b""")
        val LONG_CODE = Regex("""\b(?=[A-Za-z0-9+/=_-]*\d)[A-Za-z0-9+/=_-]{16,}""")
        val KNOWN_PATHS = setOf("c", "server", "stalker_portal", "ministra", "portal", "load.php", "portal.php")
    }
}

/**
 * Tries the portal one small request at a time. It never calls create_link, so it takes no stream
 * from the account, and it does not download the channel list.
 */
class ConnectionCheck(
    private val settings: PortalSettings,
    private val http: OkHttpClient,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val scrub = Scrub(settings)

    suspend fun run(online: Boolean, channelIds: List<String>, emit: (CheckLine) -> Unit) {
        fun line(ok: Boolean?, label: String, detail: String) = emit(CheckLine(ok, label, scrub.text(detail)))

        emit(CheckLine(PortalUrl.normalize(settings.portalUrl) != null, "Portal address", scrub.address(settings.portalUrl)))
        line(null, "Box", "model=${settings.model} timezone=${settings.timezone} language=${settings.language}")
        line(null, "Optional IDs", optionalIds())
        line(online, "Network", if (online) "connected" else "none")

        /** Runs one request and reports how long it took. A failure is reported, not thrown. */
        suspend fun <T> step(label: String, block: suspend () -> T, describe: (T) -> String): T? {
            val started = clock()
            return try {
                val result = block()
                line(true, label, "${describe(result)} (${clock() - started} ms)")
                result
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val why = if (e is PortalException) e.message.orEmpty() else e.javaClass.simpleName
                line(false, label, "$why (${clock() - started} ms)")
                null
            }
        }

        var portal: PortalClient? = null
        step("Sign in", { PortalClient(settings, http, clock).also { portal = it; it.connect() } }) {
            "accepted, ${it.profileNote}"
        } ?: return
        val signedIn = portal!!

        step("Channel categories", { signedIn.categories(Kind.LIVE) }) { "${it.size} listed" }
        line(null, "Channels stored here", "${channelIds.size}")
        step("Movie categories", { signedIn.categories(Kind.MOVIE) }) { "${it.size} listed" }

        var channel = channelIds.firstOrNull()
        if (channel == null) {
            line(null, "Guide", "not checked: no channels stored yet")
            return
        }
        step(
            "Guide, coming up",
            {
                // The first channel is often a promotional one with no guide, so a few are tried.
                var answer: JsonElement = JsonArray(emptyList())
                for (id in channelIds.take(3)) {
                    channel = id
                    answer = signedIn.rawGuide("get_short_epg", listOf("ch_id" to id, "size" to "10"))
                    if (programmes(answer)?.isNotEmpty() == true) break
                }
                answer
            },
            ::describeGuide,
        )
        val day = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            .apply { timeZone = TimeZone.getTimeZone(settings.timezone) }
            .format(Date(clock()))
        step(
            "Guide, by day",
            {
                signedIn.rawGuide(
                    "get_simple_data_table", listOf("ch_id" to channel.orEmpty(), "date" to day, "p" to "1"),
                )
            },
            ::describeGuide,
        )
    }

    /** Worded without "name=value", which the redacting rules would mask. */
    private fun optionalIds(): String = listOf(
        "serial number" to settings.serialNumber,
        "device ID" to settings.deviceId,
        "device ID 2" to settings.deviceId2,
        "signature" to settings.signature,
    ).joinToString(", ") { (name, value) -> "$name ${if (value.isEmpty()) "not set" else "set"}" }

    private fun programmes(js: JsonElement): List<JsonObject>? =
        (js as? JsonArray ?: (js as? JsonObject)?.get("data") as? JsonArray)?.filterIsInstance<JsonObject>()

    /** Counts and field names only; no programme titles. */
    private fun describeGuide(js: JsonElement): String {
        val wrapper = js as? JsonObject
        val items = programmes(js) ?: return "unexpected shape"
        val paging = wrapper?.let {
            " total=${it.value("total_items")} per_page=${it.value("max_page_items")}"
        }.orEmpty()
        if (items.isEmpty()) return "no programmes$paging"
        val fields = items.first().keys.filter { FIELD.matches(it) }.joinToString(",")
        val starts = items.mapNotNull { it.value("start_timestamp").toLongOrNull() }
        val now = clock() / 1000
        val span = if (starts.isEmpty()) {
            "no timestamps"
        } else {
            "first starts %+.1f h, last %+.1f h from now".format(
                Locale.US, (starts.min() - now) / 3600.0, (starts.max() - now) / 3600.0,
            )
        }
        return "${items.size} programmes$paging, $span, fields=$fields"
    }

    private fun JsonObject.value(key: String): String = (this[key] as? JsonPrimitive)?.content.orEmpty()

    private companion object {
        val FIELD = Regex("[a-z0-9_]{1,30}")
    }
}
