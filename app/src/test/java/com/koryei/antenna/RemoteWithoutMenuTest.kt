package com.koryei.antenna

import android.content.ComponentName
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.koryei.antenna.player.PlayerStatus
import com.koryei.antenna.portal.Channel
import com.koryei.antenna.ui.AntennaTheme
import com.koryei.antenna.ui.AppState
import com.koryei.antenna.ui.Playable
import com.koryei.antenna.ui.PlayerScreen
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** A Google TV remote has arrows, OK and Back, and no Menu button. */
@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
class RemoteWithoutMenuTest {
    @get:Rule val rule = createEmptyComposeRule()

    private var captions = 0
    private var audio = 0
    private var zaps = 0

    private fun press(activity: ComponentActivity, code: Int, held: Boolean = false) {
        rule.runOnUiThread {
            val start = SystemClock.uptimeMillis()
            fun send(action: Int, repeat: Int) {
                activity.window.decorView.dispatchKeyEvent(KeyEvent(start, start, action, code, repeat))
            }
            send(KeyEvent.ACTION_DOWN, 0)
            if (held) repeat(3) { send(KeyEvent.ACTION_DOWN, it + 1) }
            send(KeyEvent.ACTION_UP, 0)
        }
        settle()
    }

    private fun settle() {
        shadowOf(Looper.getMainLooper()).idle()
        rule.mainClock.advanceTimeBy(200)
        rule.waitForIdle()
    }

    @Test
    fun holdingOkReachesCaptionsAndAudio() {
        val app = RuntimeEnvironment.getApplication()
        shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app, ComponentActivity::class.java))
        val player = ExoPlayer.Builder(app).build()
        val channel = Channel("1", 1, "One", "", "", "")
        val state = AppState(ready = true, playing = Playable.Live(channel, listOf(channel)), status = PlayerStatus.Playing)
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        activity.setContent {
            AntennaTheme {
                PlayerScreen(state, emptyList(), player, {}, { zaps++ }, { captions++ }, null, {}, { audio++ }, {}, {})
            }
        }
        settle()

        // Holding OK only opens the card: nothing changes until the next press.
        press(activity, KeyEvent.KEYCODE_DPAD_CENTER, held = true)
        assertEquals(0 to 0, captions to audio)
        press(activity, KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(1 to 0, captions to audio)
        press(activity, KeyEvent.KEYCODE_DPAD_DOWN)
        press(activity, KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(1 to 1, captions to audio)
        assertEquals("the arrows must not change channel while choosing", 0, zaps)

        rule.runOnUiThread { activity.onBackPressedDispatcher.onBackPressed() }
        settle()
        press(activity, KeyEvent.KEYCODE_DPAD_DOWN)
        assertEquals(1, zaps)
        player.release()
    }
}
