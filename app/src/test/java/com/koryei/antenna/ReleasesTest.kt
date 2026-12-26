package com.koryei.antenna

import com.koryei.antenna.update.Release
import com.koryei.antenna.update.Releases
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.runBlocking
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
    private fun listing(url: String = "https://github.com/a/b/antenna.apk") = """
        {"tag_name":"v0.4.0","body":"Fixes\n","draft":false,"assets":[
          {"name":"notes.txt","browser_download_url":"https://github.com/a/b/notes.txt","size":3},
          {"name":"antenna.apk","browser_download_url":"$url","size":5,"digest":"sha256:ABCDEF"}]}
    """

    @Test
    fun readsTheApkFromARelease() {
        assertEquals(
            Release("0.4.0", "Fixes", "https://github.com/a/b/antenna.apk", 5, "abcdef"),
            Releases.parse(listing()),
        )
        assertNull(Releases.parse(listing("http://github.com/a/b/antenna.apk")))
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
    fun aDownloadIsKeptOnlyIfItIsWhatWasListed() = runBlocking {
        val bytes = "the new app".encodeToByteArray()
        val hash = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        val release = Release("1", "", "https://example.invalid/a.apk", bytes.size.toLong(), hash)
        val file = File.createTempFile("update", ".apk")

        Releases.download(serving(bytes), release, file) {}
        assertEquals("the new app", file.readText())

        for (wrong in listOf(release.copy(sha256 = "00"), release.copy(size = 3), release.copy(size = 99))) {
            assertTrue(runCatching { Releases.download(serving(bytes), wrong, file) {} }.isFailure)
            assertFalse(file.exists())
        }
    }
}
