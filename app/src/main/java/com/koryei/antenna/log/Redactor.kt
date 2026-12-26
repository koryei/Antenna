package com.koryei.antenna.log

import java.net.URLEncoder
import java.util.concurrent.CopyOnWriteArraySet

/**
 * Masks device identity, tokens, addresses and stream URLs. Everything logged goes through [redact],
 * so a log or a photo of an error says neither which provider this is nor which box.
 */
object Redactor {
    private const val MASK = "***"

    /** Exact values (MAC, token, serial, IDs) to hide wherever they appear. */
    private val secrets = CopyOnWriteArraySet<String>()

    private val url = Regex("""(?i)\b(https?|rtsp|rtmp|rtp|udp)://([^\s"'<>\\/?#]+)([/?#][^\s"'<>\\]*)?""")
    private val mac = Regex("""(?i)(?:[0-9a-f]{2}(?::|-|%3a)){5}[0-9a-f]{2}""")
    private val bearer = Regex("""(?i)\bbearer\s+[^\s,;"']+""")
    private val ipv4 = Regex("""\b\d{1,3}(?:\.\d{1,3}){3}(?::\d+)?\b""")
    private val ipv6 = Regex(
        """(?i)\[[0-9a-f]*:[0-9a-f:.%a-z]*](?::\d+)?|\b(?:[0-9a-f]{1,4}:){3,7}[0-9a-f]{0,4}|""" +
            """\b[0-9a-f]{1,4}(?::[0-9a-f]{1,4})*::(?:[0-9a-f]{1,4}(?::[0-9a-f]{1,4})*)?""",
    )

    /** Where network errors name a server that has no scheme in front of it to recognise it by. */
    private val namedHosts = listOf(
        Regex("""(?i)(unable to resolve host\s+")[^"]*"""),
        Regex("""(?i)(failed to connect to\s+)[^\s(]+"""),
        Regex("""(?i)(cleartext communication to\s+)\S+"""),
        // The rest of this one lists the certificate's own names.
        Regex("""(?is)(hostname\s+)\S+\s+not verified.*"""),
    )
    private val hostName = Regex("""(?i)\b(?:[a-z0-9-]+\.)+(?!php\b)[a-z]{2,}(?::\d+)?\b""")
    private val keyValue = Regex(
        """(?i)(["']?\b(?:mac|token|play_token|sn|serial|serial_number|device_id2?|signature|api_signature|""" +
            """random|prehash|password|passwd|login|auth|key|sid)\b["']?\s*[=:]\s*["']?)([^"'&;,\s}\]]+)""",
    )

    fun register(vararg values: String?) {
        for (value in values) {
            if (value == null || value.length < 4) continue
            secrets.add(value)
            val encoded = URLEncoder.encode(value, "UTF-8")
            if (encoded != value) secrets.add(encoded)
        }
    }

    fun clear() = secrets.clear()

    /** Anything shaped like a host name. Too eager for ordinary messages, right for a stranger's error page. */
    fun maskHostNames(input: String): String = hostName.replace(input, MASK)

    fun redact(input: String): String {
        // JSON escapes slashes, which would otherwise hide a URL from the pattern below.
        var out = input.replace("\\/", "/")
        for (secret in secrets.sortedByDescending { it.length }) {
            out = out.replace(secret, MASK, ignoreCase = true)
        }
        // The host goes too: it names the provider.
        out = url.replace(out) { match ->
            val (scheme, _, rest) = match.destructured
            if (rest.isEmpty() || rest == "/") "$scheme://$MASK$rest" else "$scheme://$MASK/$MASK"
        }
        for (pattern in namedHosts) out = pattern.replace(out) { it.groupValues[1] + MASK }
        out = mac.replace(out, "**:**:**:**:**:**")
        out = bearer.replace(out, "Bearer $MASK")
        out = keyValue.replace(out) { it.groupValues[1] + MASK }
        // After the MAC, whose colons would otherwise read as an IPv6 address.
        out = ipv4.replace(out, MASK)
        out = ipv6.replace(out, MASK)
        return out
    }
}
