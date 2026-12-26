package com.koryei.antenna.portal

object StreamCmd {
    private val prefix = Regex("""^(?:(?:ffmpeg|auto)\s+)+""", RegexOption.IGNORE_CASE)

    /** `ffmpeg http://…` and `auto http://…` become the bare URL. */
    fun stripPrefix(cmd: String): String = cmd.trim().replace(prefix, "").trim()
}
