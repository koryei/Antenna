package com.koryei.antenna

import android.app.Application
import androidx.media3.common.util.UnstableApi
import com.koryei.antenna.player.routeMedia3Logs
import com.koryei.antenna.settings.createSettingsStore
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient

@UnstableApi
class AntennaApp : Application() {
    val settingsStore by lazy { createSettingsStore(this) }

    val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .followSslRedirects(true)
            .build()
    }

    override fun onCreate() {
        super.onCreate()
        routeMedia3Logs()
    }
}
