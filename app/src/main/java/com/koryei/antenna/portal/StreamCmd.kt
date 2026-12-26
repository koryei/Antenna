package com.koryei.antenna.portal

object StreamCmd {
    private val prefix = Regex("""^(?:(?:ffmpeg|ffrt\d*|auto|solution|ext)\s+)+""", RegexOption.IGNORE_CASE)

    /** `ffmpeg http://…`, `ffrt3 http://…` and the like name a set-top player; only the URL is wanted. */
    fun stripPrefix(cmd: String): String = cmd.trim().replace(prefix, "").trim()
}
