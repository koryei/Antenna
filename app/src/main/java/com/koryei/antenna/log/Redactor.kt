package com.koryei.antenna.log

import java.net.URLEncoder
import java.util.concurrent.CopyOnWriteArraySet

/** Masks device identity, tokens and stream URLs. Everything logged goes through [redact]. */
object Redactor {
    private const val MASK = "***"

    /** Exact values (MAC, token, serial, IDs) to hide wherever they appear. */
    private val secrets = CopyOnWriteArraySet<String>()

    private val url = Regex("""(?i)\b(https?|rtsp|rtmp|rtp|udp)://([^\s"'<>\\/?#]+)([/?#][^\s"'<>\\]*)?""")
    private val mac = Regex("""(?i)(?:[0-9a-f]{2}(?::|-|%3a)){5}[0-9a-f]{2}""")
    private val bearer = Regex("""(?i)\bbearer\s+[^\s,;"']+""")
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

    fun redact(input: String): String {
        // JSON escapes slashes, which would otherwise hide a URL from the pattern below.
        var out = input.replace("\\/", "/")
        for (secret in secrets.sortedByDescending { it.length }) {
            out = out.replace(secret, MASK, ignoreCase = true)
        }
        out = url.replace(out) { match ->
            val (scheme, authority, rest) = match.destructured
            val host = authority.substringAfterLast('@')
            if (rest.isEmpty() || rest == "/") "$scheme://$host$rest" else "$scheme://$host/$MASK"
        }
        out = mac.replace(out, "**:**:**:**:**:**")
        out = bearer.replace(out, "Bearer $MASK")
        out = keyValue.replace(out) { it.groupValues[1] + MASK }
        return out
    }
}
