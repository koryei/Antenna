package com.koryei.antenna

import android.provider.Settings
import com.koryei.antenna.settings.Opening
import com.koryei.antenna.settings.WelcomePreference
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class WelcomePreferenceTest {
    private val app = RuntimeEnvironment.getApplication()
    private var now = 1_900_000_000_000L
    private val welcome = WelcomePreference(app) { now }

    @Test
    fun theWholeIntroPlaysOnceADay() {
        assertEquals(Opening.Full, welcome.opening())
        assertEquals("one that never appeared does not count", Opening.Full, welcome.opening())
        welcome.fullIntroShown()
        assertEquals(Opening.Short, welcome.opening())
        now += 24 * 3600_000L
        assertEquals(Opening.Full, welcome.opening())
    }

    @Test
    fun aTelevisionWithAnimationsOffGetsTheStillLogo() {
        Settings.Global.putFloat(app.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        assertEquals(Opening.Still, welcome.opening())
    }
}
