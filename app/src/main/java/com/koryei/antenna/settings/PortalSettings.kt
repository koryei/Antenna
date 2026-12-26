package com.koryei.antenna.settings

import com.koryei.antenna.portal.IdentityDefaults
import java.util.TimeZone
import kotlinx.serialization.Serializable

@Serializable
data class PortalSettings(
    val portalUrl: String = "",
    val mac: String = "",
    val model: String = IdentityDefaults.MODEL,
    val timezone: String = TimeZone.getDefault().id,
    val language: String = "en",
    val serialNumber: String = "",
    val deviceId: String = "",
    val deviceId2: String = "",
    val signature: String = "",
    val userAgent: String = IdentityDefaults.USER_AGENT,
    val xUserAgent: String = IdentityDefaults.X_USER_AGENT,
    val cookie: String = IdentityDefaults.COOKIE,
    val commonParams: String = IdentityDefaults.COMMON_PARAMS,
    val handshakeParams: String = IdentityDefaults.HANDSHAKE_PARAMS,
    val profileParams: String = IdentityDefaults.PROFILE_PARAMS,
    val createLinkParams: String = IdentityDefaults.CREATE_LINK_PARAMS,
    val openLastChannel: Boolean = false,
) {
    val isComplete: Boolean get() = portalUrl.isNotBlank() && mac.isNotBlank()

    fun withDefaultIdentity() = copy(
        userAgent = IdentityDefaults.USER_AGENT,
        xUserAgent = IdentityDefaults.X_USER_AGENT,
        cookie = IdentityDefaults.COOKIE,
        commonParams = IdentityDefaults.COMMON_PARAMS,
        handshakeParams = IdentityDefaults.HANDSHAKE_PARAMS,
        profileParams = IdentityDefaults.PROFILE_PARAMS,
        createLinkParams = IdentityDefaults.CREATE_LINK_PARAMS,
    )

    // A data class would otherwise print the MAC and IDs.
    override fun toString() = "PortalSettings(redacted)"
}

/**
 * Whether the TV knows this timezone. An unknown one is read as GMT without a word, which would
 * shift every time in the guide.
 */
fun isTimezone(input: String): Boolean =
    input in TimeZone.getAvailableIDs() || TimeZone.getTimeZone(input).id != "GMT"

/** Accepts `00:1a:79:…`, `00-1A-79-…` or twelve hex digits, which is easier to type on a remote. */
fun normalizeMac(input: String): String? {
    val hex = input.filterNot { it == ':' || it == '-' || it.isWhitespace() }.uppercase()
    if (hex.length != 12 || hex.any { it !in "0123456789ABCDEF" }) return null
    return hex.chunked(2).joinToString(":")
}
