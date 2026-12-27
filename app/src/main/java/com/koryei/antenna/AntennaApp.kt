package com.koryei.antenna

import android.app.Application
import androidx.media3.common.util.UnstableApi
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import com.koryei.antenna.data.AntennaDb
import com.koryei.antenna.data.Library
import com.koryei.antenna.data.Vault
import com.koryei.antenna.player.routeMedia3Logs
import com.koryei.antenna.portal.IdentityDefaults
import com.koryei.antenna.settings.createSettingsStore
import com.koryei.antenna.settings.historyKey
import java.util.concurrent.TimeUnit
import okhttp3.Dispatcher
import okhttp3.OkHttpClient

@UnstableApi
class AntennaApp : Application(), SingletonImageLoader.Factory {
    val settingsStore by lazy { createSettingsStore(this) }

    val library by lazy {
        val vault = Vault { historyKey(this) }
        Library(AntennaDb.create(this, vault), vault)
    }

    val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .followSslRedirects(true)
            .build()
    }

    /** Set once the app has opened, so that the intro plays for one start of the app only. */
    var opened = false

    /** The viewer's User-Agent, filled in once signed in. Logos and posters are asked for with it too. */
    @Volatile
    var imageUserAgent: String = IdentityDefaults.USER_AGENT

    override fun onCreate() {
        super.onCreate()
        routeMedia3Logs()
    }

    /**
     * Pictures and the portal's own answers usually come from one server. A queue of their own, and
     * less patience, stops a handful of dead logo links from holding up playback.
     */
    fun imageClient(): OkHttpClient = http.newBuilder()
        .dispatcher(Dispatcher().apply { maxRequestsPerHost = 4 })
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            chain.proceed(chain.request().newBuilder().header("User-Agent", imageUserAgent).build())
        }
        .build()

    /** Logos and posters: bounded caches, because the stick has little memory and storage. */
    override fun newImageLoader(context: PlatformContext): ImageLoader {
        val images = imageClient()
        return ImageLoader.Builder(context)
            .components { add(OkHttpNetworkFetcherFactory(callFactory = { images })) }
            .memoryCache { MemoryCache.Builder().maxSizePercent(context, 0.15).build() }
            .diskCache {
                DiskCache.Builder().directory(cacheDir.resolve("images")).maxSizeBytes(64L * 1024 * 1024).build()
            }
            .crossfade(true)
            .build()
    }
}
