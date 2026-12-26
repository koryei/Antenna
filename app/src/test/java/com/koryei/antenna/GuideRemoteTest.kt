package com.koryei.antenna

import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.media3.common.util.UnstableApi
import com.koryei.antenna.log.AppLog
import com.koryei.antenna.screens.Stage
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The guide's My List must not depend on a Menu button. The whole app, against an invented portal. */
@UnstableApi
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi")
class GuideRemoteTest {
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

    private fun saved() = runBlocking { stage.app.library.saved.first().size }

    @Test
    fun holdingOkOnAChannelAddsItToMyListAndTakesItOutAgain() {
        stage.signIn(lived = false)
        stage.open()
        stage.choose("Guide")
        // Past the category filters into the grid.
        stage.press(Stage.DOWN, Stage.DOWN)
        assertEquals(0, saved())

        stage.hold(Stage.OK)
        assertEquals(1, saved())
        stage.hold(Stage.OK)
        assertEquals(0, saved())
    }
}
