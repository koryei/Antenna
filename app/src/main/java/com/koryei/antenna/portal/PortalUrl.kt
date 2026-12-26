package com.koryei.antenna.portal

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

data class PortalEndpoint(val load: HttpUrl, val referer: String)

object PortalUrl {
    /**
     * Turns whatever the user typed into the API endpoint. A URL that already names a .php
     * file is used as it is; otherwise `server/load.php` is appended to the portal's base.
     */
    fun normalize(input: String): PortalEndpoint? {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return null
        val withScheme = if ("://" in trimmed) trimmed else "http://$trimmed"
        val parsed = withScheme.toHttpUrlOrNull() ?: return null

        var segments = parsed.pathSegments.filter { it.isNotEmpty() }
        if (segments.lastOrNull()?.lowercase() in setOf("index.html", "index.htm")) {
            segments = segments.dropLast(1)
        }

        val isScript = segments.lastOrNull()?.endsWith(".php", ignoreCase = true) == true
        val base: List<String>
        val load: List<String>
        if (isScript) {
            val parent = segments.dropLast(1)
            base = if (parent.lastOrNull().equals("server", ignoreCase = true)) parent.dropLast(1) else parent
            load = segments
        } else {
            val last = segments.lastOrNull()?.lowercase()
            base = if (last == "c" || last == "server") segments.dropLast(1) else segments
            load = base + listOf("server", "load.php")
        }

        val referer = build(parsed, base + "c").toString() + "/"
        return PortalEndpoint(build(parsed, load), referer)
    }

    private fun build(source: HttpUrl, segments: List<String>): HttpUrl {
        val builder = HttpUrl.Builder().scheme(source.scheme).host(source.host).port(source.port)
        segments.forEach { builder.addPathSegment(it) }
        return builder.build()
    }
}
