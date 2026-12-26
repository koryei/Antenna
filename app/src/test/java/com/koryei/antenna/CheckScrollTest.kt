package com.koryei.antenna

import android.content.ComponentName
import android.os.Looper
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.koryei.antenna.data.CheckLine
import com.koryei.antenna.ui.AntennaTheme
import com.koryei.antenna.ui.CheckScreen
import com.koryei.antenna.ui.CheckState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
class CheckScrollTest {
    @get:Rule val rule = createEmptyComposeRule()

    private fun settle() {
        shadowOf(Looper.getMainLooper()).idle()
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
    }

    @Test
    fun aLongReportCanBeReadToItsEndWithTheArrows() {
        val app = RuntimeEnvironment.getApplication()
        shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app, ComponentActivity::class.java))
        val lines = (1..30).map { CheckLine(true, "Step $it", "finding $it") }
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        activity.setContent { AntennaTheme { CheckScreen(CheckState(lines), onRun = {}) } }
        settle()
        rule.onNodeWithText("finding 30").assertIsNotDisplayed()

        repeat(8) {
            rule.runOnUiThread {
                for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
                    activity.window.decorView.dispatchKeyEvent(KeyEvent(action, KeyEvent.KEYCODE_DPAD_DOWN))
                }
            }
            settle()
        }

        rule.onNodeWithText("finding 30").assertIsDisplayed()
    }
}
