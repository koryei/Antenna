package com.koryei.antenna

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.media3.common.util.UnstableApi
import com.koryei.antenna.ui.AntennaRoot
import com.koryei.antenna.ui.AppViewModel

@UnstableApi
class MainActivity : ComponentActivity() {
    private val viewModel: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { AntennaRoot(viewModel) }
    }

    override fun onStop() {
        // Never hold a portal connection while the app is in the background.
        if (!isChangingConfigurations) viewModel.stopPlayback()
        super.onStop()
    }
}
