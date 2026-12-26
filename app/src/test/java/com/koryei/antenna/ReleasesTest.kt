package com.koryei.antenna

import com.koryei.antenna.update.Release
import com.koryei.antenna.update.Releases
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleasesTest {
    private val digest = "ab".repeat(32)

    private fun listing(url: String = "https://github.com/a/b/antenna.apk", hash: String = "sha256:${digest.uppercase()}") = """
        {"tag_name":"v0.4.0","body":"Fixes\n","draft":false,"assets":[
          {"name":"notes.txt","browser_download_url":"https://github.com/a/b/notes.txt","size":3},
          {"name":"antenna.apk","browser_download_url":"$url","size":5,"digest":"$hash"}]}
    """

    @Test
    fun readsTheApkFromARelease() {
        assertEquals(
            Release("0.4.0", "Fixes", "https://github.com/a/b/antenna.apk", 5, digest),
            Releases.parse(listing()),
        )
        assertNull(Releases.parse(listing("http://github.com/a/b/antenna.apk")))
        assertNull(Releases.parse(listing("https://github.com.example.invalid/antenna.apk")))
        // Without a whole SHA-256 there is nothing to check the download against.
        assertNull(Releases.parse(listing(hash = "")))
        assertNull(Releases.parse(listing(hash = "sha256:abcdef")))
        assertNull(Releases.parse("""{"tag_name":"v1","assets":[]}"""))
        assertNull(Releases.parse("<html>rate limited</html>"))
    }

    @Test
    fun comparesVersionsByNumber() {
        assertTrue(Releases.isNewer("0.10.0", "0.9.9"))
        assertTrue(Releases.isNewer("v1.0", "0.3.0"))
        assertTrue(Releases.isNewer("0.3.1", "0.3"))
        assertFalse(Releases.isNewer("0.3.0", "0.3"))
        assertFalse(Releases.isNewer("0.2.0", "0.3.0"))
        assertFalse(Releases.isNewer("nightly", "0.3.0"))
    }

    private fun serving(bytes: ByteArray) = OkHttpClient.Builder().addInterceptor(
        Interceptor { chain ->
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(bytes.toResponseBody("application/octet-stream".toMediaType())).build()
        },
    ).build()

    @Test
    fun cancellingAStalledDownloadEndsItAndLeavesOtherFilesAlone() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(MockResponse.Builder().body("late").bodyDelay(30, TimeUnit.SECONDS).build())
            val folder = Files.createTempDirectory("updates").toFile()
            // What a second attempt has already written under the name they share.
            val newer = File(folder, "antenna.apk").apply { writeText("newer") }
            val release = Release("1", "", server.url("/a.apk").toString(), 4, digest)
            val job = launch(Dispatchers.Default) { Releases.download(OkHttpClient(), release, newer) {} }
            server.takeRequest()

            withTimeout(5_000) { job.cancelAndJoin() }

            assertEquals("newer", newer.readText())
            assertEquals(listOf("antenna.apk"), folder.list()!!.toList())
        }
    }

    @Test
    fun aRedirectToAnotherProtocolIsNotFollowed() {
        // Plain HTTP to HTTPS here; the same switch refuses the way down, which matters.
        MockWebServer().use { server ->
            server.start()
            server.enqueue(MockResponse.Builder().code(302).addHeader("Location", "https://example.invalid/a.apk").build())
            val release = Release("1", "", server.url("/a.apk").toString(), 1, digest)
            val http = OkHttpClient.Builder().followSslRedirects(true).build()
            val error = runCatching { runBlocking { Releases.download(http, release, File.createTempFile("update", ".apk")) {} } }
            assertEquals("HTTP 302", error.exceptionOrNull()?.message)
        }
    }

    @Test
    fun aDownloadIsKeptOnlyIfItIsWhatWasListed() = runBlocking {
        val bytes = "the new app".encodeToByteArray()
        val hash = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        val release = Release("1", "", "https://example.invalid/a.apk", bytes.size.toLong(), hash)
        val file = File.createTempFile("update", ".apk")

        Releases.download(serving(bytes), release, file) {}
        assertEquals("the new app", file.readText())

        for (wrong in listOf(release.copy(sha256 = digest), release.copy(size = 3), release.copy(size = 99))) {
            file.delete()
            assertTrue(runCatching { Releases.download(serving(bytes), wrong, file) {} }.isFailure)
            assertFalse(file.exists())
        }
    }
}
