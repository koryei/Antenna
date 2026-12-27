package com.koryei.antenna

import android.annotation.SuppressLint
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.media3.common.util.UnstableApi
import com.koryei.antenna.ui.AntennaRoot
import com.koryei.antenna.ui.AppViewModel

private val volumeKeys = setOf(KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_VOLUME_MUTE)

@UnstableApi
class MainActivity : ComponentActivity() {
    private val viewModel: AppViewModel by viewModels()

    /** The key that skipped the intro, until it is let go: no part of that press may reach the app. */
    private var skippedWith = KeyEvent.KEYCODE_UNKNOWN

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Brought back after the system closed it, which to the viewer is carrying on.
        if (savedInstanceState != null) viewModel.endOpening()
        setContent { AntennaRoot(viewModel) }
    }

    // Here rather than on a screen, so that Back and every other key skip the intro too.
    // The lint is wrong: this is Activity's own method, which AndroidX also happens to override.
    @SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode in volumeKeys) return super.dispatchKeyEvent(event)
        val opening = viewModel.state.value.opening != null
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            skippedWith = if (opening) event.keyCode else KeyEvent.KEYCODE_UNKNOWN
            if (opening) viewModel.leaveOpening()
        }
        val skipping = event.keyCode == skippedWith
        if (skipping && event.action == KeyEvent.ACTION_UP) skippedWith = KeyEvent.KEYCODE_UNKNOWN
        return opening || skipping || super.dispatchKeyEvent(event)
    }

    override fun onStop() {
        // Never hold a portal connection while the app is in the background.
        if (!isChangingConfigurations) {
            viewModel.endOpening()
            viewModel.stopPlayback()
        }
        super.onStop()
    }
}
