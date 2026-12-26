package com.koryei.antenna

import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.media3.common.util.UnstableApi
import com.koryei.antenna.log.AppLog
import com.koryei.antenna.screens.Stage
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** When what had focus goes away, focus must land on the screen's main thing, not on the bar. */
@UnstableApi
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi")
class FocusAfterChangeTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val previousSink = AppLog.sink
    private lateinit var stage: Stage

    @Before
    fun setUp() {
        AppLog.sink = { _, _ -> }
        stage = Stage(rule)
    }

    @After
    fun tearDown() {
        stage.close()
        AppLog.sink = previousSink
    }

    @Test
    fun focusFollowsTheContentAfterARetryAndIntoACategory() {
        stage.portal.refuse = true
        stage.signIn(lived = false)
        stage.open()
        stage.portal.refuse = false

        stage.press(Stage.OK) // "Try again"
        stage.settle(30)
        rule.onNode(hasText("Watch live") and isFocused()).assertExists()

        // A category from the home page: OK must play its first channel.
        stage.choose("News")
        stage.press(Stage.OK)
        rule.onNodeWithText("Change channel").assertExists()
    }
}
