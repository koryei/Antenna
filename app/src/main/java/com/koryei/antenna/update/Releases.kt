package com.koryei.antenna.update

import com.koryei.antenna.log.AppLog
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

data class Release(val version: String, val notes: String, val apkUrl: String, val size: Long, val sha256: String)

@Serializable
private data class Listing(val tag_name: String = "", val body: String? = null, val assets: List<Asset> = emptyList())

@Serializable
private data class Asset(
    val name: String = "",
    val browser_download_url: String = "",
    val size: Long = 0,
    val digest: String? = null,
)

/** The app's GitHub releases. Only the public release list is read: nothing about the viewer is sent. */
object Releases {
    const val LATEST = "https://api.github.com/repos/koryei/Antenna/releases/latest"
    private const val MAX_BYTES = 100L * 1024 * 1024
    private val SHA256 = Regex("[0-9a-f]{64}")
    private val json = Json { ignoreUnknownKeys = true }

    fun parse(text: String): Release? {
        val listing = runCatching { json.decodeFromString(Listing.serializer(), text) }.getOrNull() ?: return null
        val apk = listing.assets.firstOrNull { it.name.endsWith(".apk") && onGitHub(it.browser_download_url) }
            ?: return null
        if (apk.size !in 1..MAX_BYTES) return null
        // A download that cannot be checked is not offered.
        val sha256 = apk.digest.orEmpty().substringAfter("sha256:", "").lowercase()
        if (!SHA256.matches(sha256)) return null
        return Release(
            version = listing.tag_name.removePrefix("v"),
            notes = listing.body.orEmpty().trim(),
            apkUrl = apk.browser_download_url,
            size = apk.size,
            sha256 = sha256,
        )
    }

    private fun onGitHub(address: String): Boolean {
        val url = address.toHttpUrlOrNull() ?: return false
        return url.isHttps && url.host == "github.com"
    }

    /** GitHub redirects downloads to another of its hosts. A redirect to plain HTTP is not followed. */
    private fun OkHttpClient.httpsOnly() = newBuilder().followSslRedirects(false).build()

    /** Compares dotted numbers, so 0.10 is newer than 0.9. Anything else is never newer. */
    fun isNewer(candidate: String, installed: String): Boolean {
        fun numbers(version: String): List<Int>? =
            version.removePrefix("v").split('.').map { it.toIntOrNull() ?: -1 }.takeIf { parts -> parts.all { it >= 0 } }
        val new = numbers(candidate) ?: return false
        val old = numbers(installed) ?: return false
        for (index in 0 until maxOf(new.size, old.size)) {
            val difference = new.getOrElse(index) { 0 } - old.getOrElse(index) { 0 }
            if (difference != 0) return difference > 0
        }
        return false
    }

    /** The newest release, or null if none has been published. */
    suspend fun latest(http: OkHttpClient): Release? = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(LATEST)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "Antenna")
            .build()
        http.httpsOnly().newCall(request).execute().use { response ->
            AppLog.i("update check: HTTP ${response.code}")
            if (response.code == 404) return@use null
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            parse(response.body.string()) ?: throw IOException("unreadable release")
        }
    }

    /**
     * Fetches the APK into [into], which appears only if it is exactly what was listed. Each attempt
     * writes a file of its own, so one that was cancelled cannot spoil the next.
     */
    suspend fun download(http: OkHttpClient, release: Release, into: File, progress: (Int) -> Unit) =
        withContext(Dispatchers.IO) {
            val request = Request.Builder().url(release.apkUrl).header("User-Agent", "Antenna").build()
            val call = http.httpsOnly().newCall(request)
            val part = File.createTempFile("download", ".part", into.parentFile)
            // A read that is waiting for bytes does not notice a cancel; closing the connection ends it.
            // Started here and now, so that an immediate cancel cannot skip it.
            val closer = launch(start = CoroutineStart.UNDISPATCHED) {
                try {
                    awaitCancellation()
                } finally {
                    call.cancel()
                }
            }
            try {
                call.execute().use { response ->
                    if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                    val digest = MessageDigest.getInstance("SHA-256")
                    var total = 0L
                    part.outputStream().use { out ->
                        val input = response.body.byteStream()
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            ensureActive()
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            if (total > release.size) throw IOException("longer than listed")
                            digest.update(buffer, 0, count)
                            out.write(buffer, 0, count)
                            progress((total * 100 / release.size).toInt())
                        }
                    }
                    if (total != release.size) throw IOException("incomplete")
                    val found = digest.digest().joinToString("") { "%02x".format(it) }
                    if (found != release.sha256) throw IOException("damaged")
                    if (!part.renameTo(into)) throw IOException("could not be saved")
                }
            } catch (e: IOException) {
                // Closing the connection to cancel is not a failed download.
                ensureActive()
                throw e
            } finally {
                part.delete()
                closer.cancel()
            }
        }
}
