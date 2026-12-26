package com.koryei.antenna

import androidx.media3.common.util.UnstableApi
import java.util.concurrent.TimeUnit
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Request
import okhttp3.Response
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Logos come from the portal's own server, and some never arrive. */
@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ImageRequestsTest {
    @Test
    fun picturesThatNeverArriveDoNotHoldUpThePortal() {
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) =
                if (request.url.encodedPath == "/logo") {
                    MockResponse.Builder().headersDelay(30, TimeUnit.SECONDS).build()
                } else {
                    MockResponse(body = "answer")
                }
        }
        server.start()
        val app = RuntimeEnvironment.getApplication() as AntennaApp
        val images = app.imageClient()
        val ignored = object : Callback {
            override fun onFailure(call: Call, e: java.io.IOException) = Unit
            override fun onResponse(call: Call, response: Response) = response.close()
        }
        val logos = (1..10).map { images.newCall(Request.Builder().url(server.url("/logo")).build()).also { it.enqueue(ignored) } }

        // Queued behind other requests, as the portal's are.
        val answered = java.util.concurrent.CountDownLatch(1)
        app.http.newCall(Request.Builder().url(server.url("/load.php")).build()).enqueue(
            object : Callback {
                override fun onFailure(call: Call, e: java.io.IOException) = Unit
                override fun onResponse(call: Call, response: Response) = response.use { answered.countDown() }
            },
        )
        assertTrue("the portal request waited behind the pictures", answered.await(5, TimeUnit.SECONDS))
        logos.forEach { it.cancel() }
        server.close()
    }
}
