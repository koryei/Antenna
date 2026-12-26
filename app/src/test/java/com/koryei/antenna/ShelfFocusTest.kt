package com.koryei.antenna

import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.media3.common.util.UnstableApi
import com.koryei.antenna.log.AppLog
import com.koryei.antenna.screens.Stage
import java.util.concurrent.CountDownLatch
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Waiting on a loading row, then using what arrives there. */
@UnstableApi
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi")
class ShelfFocusTest {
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
    fun focusOnALoadingTileStaysInTheRowWhenTheFilmsArrive() {
        val lists = CountDownLatch(1)
        stage.portal.holdLists = lists
        stage.signIn(lived = false)
        stage.open()
        stage.choose("Movies")
        stage.press(Stage.DOWN) // Onto the first row, still loading.

        lists.countDown()
        stage.settle(30)
        stage.press(Stage.OK)

        // The first film's own page.
        rule.onNodeWithText("Night Ferry to Orsa").assertExists()
        rule.onNodeWithText("Play").assertExists()
    }
}
