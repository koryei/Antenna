package com.koryei.antenna.portal

import com.koryei.antenna.settings.PortalSettings
import java.net.URLEncoder

/**
 * Defaults for how the app presents itself. NONE of these were captured from StbEmu: they are
 * the values commonly seen for a MAG250 box, and every one can be changed in Settings.
 */
object IdentityDefaults {
    const val MODEL = "MAG250"
    const val USER_AGENT =
        "Mozilla/5.0 (QtEmbedded; U; Linux; C) AppleWebKit/533.3 (KHTML, like Gecko) " +
            "MAG200 stbapp ver: 2 rev: 250 Safari/533.3"
    const val X_USER_AGENT = "Model: {model}; Link: WiFi"
    const val COOKIE = "mac={mac}; stb_lang={language}; timezone={timezone}"
    const val COMMON_PARAMS = "JsHttpRequest=1-xml"
    const val HANDSHAKE_PARAMS = "token=&prehash=0"
    const val PROFILE_PARAMS =
        "hd=1&ver=ImageDescription: 0.2.18-r14-pub-250; ImageDate: Fri Jan 15 15:20:44 EET 2016; " +
            "PORTAL version: 5.3.0; API Version: JS API version: 343; STB API version: 146; " +
            "Player Engine version: 0x58c&num_banks=2&sn={serial}&stb_type={model}&client_type=STB" +
            "&image_version=218&video_out=hdmi&device_id={device_id}&device_id2={device_id2}" +
            "&signature={signature}&auth_second_step=1&hw_version=1.7-BD-00&not_valid_token=0" +
            "&timestamp={timestamp}&api_signature=262"
    const val CREATE_LINK_PARAMS =
        "series=&forced_storage=0&disable_ad=0&download=0&force_ch_link_check=0"
}

/** Fills `{placeholder}`s in the configurable header and query templates. */
class Template(private val settings: PortalSettings, private val clock: () -> Long) {
    private fun values(): Map<String, String> = mapOf(
        "mac" to settings.mac,
        "model" to settings.model,
        "serial" to settings.serialNumber,
        "device_id" to settings.deviceId,
        "device_id2" to settings.deviceId2,
        "signature" to settings.signature,
        "language" to settings.language,
        "timezone" to settings.timezone,
        "timestamp" to (clock() / 1000).toString(),
    )

    private val placeholder = Regex("""\{([a-z0-9_]+)\}""")

    fun fill(template: String, encode: Boolean = false): String {
        val values = values()
        return placeholder.replace(template) { match ->
            val value = values[match.groupValues[1]] ?: return@replace match.value
            if (encode) URLEncoder.encode(value, "UTF-8").replace("+", "%20") else value
        }
    }

    /** `a=1&b={mac}` to name/value pairs. Splitting happens before filling, so values may hold `&`. */
    fun params(template: String): List<Pair<String, String>> =
        template.split('&').filter { it.isNotBlank() }.map { part ->
            part.substringBefore('=').trim() to fill(part.substringAfter('=', ""))
        }
}
