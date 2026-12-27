package com.koryei.antenna

import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.media3.common.util.UnstableApi
import com.koryei.antenna.screens.Stage
import com.koryei.antenna.screens.Stage.Companion.BACK
import com.koryei.antenna.screens.Stage.Companion.OK
import com.koryei.antenna.settings.Opening
import com.koryei.antenna.settings.WelcomePreference
import com.koryei.antenna.ui.Route
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The intro and the walkthrough in the whole app. */
@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi")
class WelcomeTest {
    @get:Rule val rule = createEmptyComposeRule()
    private lateinit var stage: Stage

    @After fun strike() = stage.close()

    private val stack get() = stage.viewModel.state.value.stack
    private val opening get() = stage.viewModel.state.value.opening

    @Test
    fun aNewInstallIsShownRoundOnceAndCanAskAgain() {
        stage = Stage(rule)
        WelcomePreference(stage.app).walkthroughSeen = false
        stage.open()
        assertEquals(listOf(Route.Settings, Route.Walkthrough), stack)

        stage.press(BACK)
        stage.settle()
        assertEquals("Back goes straight to setup", listOf(Route.Settings), stack)
        assertTrue(WelcomePreference(stage.app).walkthroughSeen)

        stage.choose("How to use Antenna")
        assertEquals(listOf(Route.Settings, Route.Walkthrough), stack)
        stage.press(BACK)
        stage.settle()
        assertEquals(listOf(Route.Settings), stack)
    }

    @Test
    fun someoneAlreadySetUpIsNotShownRound() {
        stage = Stage(rule)
        WelcomePreference(stage.app).walkthroughSeen = false
        stage.signIn(lived = false)
        stage.open()
        assertEquals(listOf(Route.Home), stack)
    }

    @Test
    fun thePressThatSkipsTheIntroDoesNothingElse() {
        stage = Stage(rule, welcomed = false)
        WelcomePreference(stage.app).walkthroughSeen = true
        // The clock is held, so the intro cannot give up by itself before the key arrives.
        rule.mainClock.autoAdvance = false
        stage.open(settled = false)
        // Long enough for the app to load underneath, too short for the intro to give up.
        stage.settle(6)
        assertEquals(Opening.Full, opening)

        // Under the intro, focus is on "Set up with your phone": a press that got through would open it.
        stage.press(OK)
        rule.mainClock.autoAdvance = true
        stage.settle()
        assertNull(opening)
        assertEquals(listOf(Route.Settings), stack)

        stage.press(OK)
        stage.settle()
        assertEquals("the next press is an ordinary one", listOf(Route.Settings, Route.Phone), stack)
    }

    @Test
    fun anIntroThatDoesNotAppearGivesWayAndDoesNotComeBack() {
        stage = Stage(rule, welcomed = false)
        // No picture can be drawn here, which is how a television that is too slow looks to the app.
        stage.open()
        stage.settle(30)
        assertNull(opening)
        stage.leaveAndReturn()
        assertNull(opening)
    }
}
