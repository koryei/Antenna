package com.koryei.antenna.screens

import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.koryei.antenna.player.PlayerStatus
import com.koryei.antenna.portal.Category
import com.koryei.antenna.portal.Channel
import com.koryei.antenna.portal.Kind
import com.koryei.antenna.portal.Programme
import com.koryei.antenna.portal.Title
import com.koryei.antenna.screens.Stage.Companion.BACK
import com.koryei.antenna.screens.Stage.Companion.DOWN
import com.koryei.antenna.screens.Stage.Companion.OK
import com.koryei.antenna.screens.Stage.Companion.RIGHT
import com.koryei.antenna.ui.AntennaTheme
import com.koryei.antenna.ui.AppState
import com.koryei.antenna.ui.Playable
import com.koryei.antenna.ui.PlayerScreen
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Proxy
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/*
 * Pictures of every screen. Run with `./gradlew testDebugUnitTest -Pscreens`; they land in
 * app/build/screens. Each class is one sitting with the app, in a process of its own.
 */

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi")
abstract class Sitting {
    @get:Rule val rule = createEmptyComposeRule()
    protected lateinit var stage: Stage

    @Before fun raise() { stage = Stage(rule) }

    @After fun strike() = stage.close()
}

@UnstableApi
class HomeAndFilms : Sitting() {
    @Test fun walk() = with(stage) {
        signIn()
        open()
        shoot("home")
        press(DOWN, RIGHT)
        shoot("home-row")
        press(DOWN)
        shoot("home-channels")
        choose("Movies")
        press(DOWN, RIGHT, RIGHT)
        shoot("movies")
        press(OK)
        shoot("details-movie")
        press(BACK)
        settle()
        choose("Shows")
        press(DOWN, OK)
        shoot("details-show")
        press(DOWN, DOWN)
        shoot("details-episode")
    }
}

@UnstableApi
class ChannelsAndSearch : Sitting() {
    @Test fun walk() = with(stage) {
        signIn()
        open()
        choose("Live TV")
        press(DOWN, RIGHT)
        shoot("live")
        choose("Guide")
        settle(20)
        press(DOWN, DOWN, DOWN)
        shoot("guide")
        choose("My List")
        press(DOWN)
        shoot("mylist")
        openSearch()
        for (letter in "ORC") choose("$letter")
        settle(10)
        shoot("search")
    }
}

@UnstableApi
class FirstRun : Sitting() {
    @Test fun settings() {
        stage.open()
        stage.shoot("settings")
        stage.press(DOWN, DOWN)
        stage.shoot("settings-row")
    }
}

@UnstableApi
class Refused : Sitting() {
    @Test fun trouble() {
        stage.signIn(lived = false)
        stage.portal.refuse = true
        stage.open()
        stage.shoot("trouble")
    }
}

@UnstableApi
class Asked : Sitting() {
    @Test fun update() {
        stage.signIn(askAboutUpdates = true)
        stage.open()
        stage.shoot("update")
    }
}

@UnstableApi
class Watching : Sitting() {
    private val episode = Playable.Video(
        Title("1", Kind.SERIES, "Meridian Line"), "Season 1 · 2. Last Tram", "x", "", "s1", "e2", 0,
    )

    @Test fun live() {
        val now = System.currentTimeMillis() / 1000
        val guide = Programme(now - 2000, now + 1600, "The Long Table", "") to Programme(now + 1600, now + 5200, "Night Desk", "")
        val channel = Playable.Live(Channel("3", 3, "Lumen Cinema", "2", "c"), emptyList())
        player("player-live", AppState(playing = channel, status = PlayerStatus.Playing, nowNext = guide))
    }

    @Test fun film() = player("player-film", AppState(playing = episode, status = PlayerStatus.Playing))

    @Test fun next() =
        player("player-next", AppState(playing = episode, status = PlayerStatus.UpNext("Season 1 · 3. Points Failure", 7)))

    private fun player(name: String, state: AppState) {
        val real = ExoPlayer.Builder(stage.app).build()
        // Nothing is loaded, so the times are made up.
        val player = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(ExoPlayer::class.java)) { _, method, args ->
            when (method.name) {
                "getCurrentPosition" -> 1_094_000L
                "getDuration" -> 3_120_000L
                else -> try {
                    method.invoke(real, *args.orEmpty())
                } catch (e: InvocationTargetException) {
                    throw e.targetException
                }
            }
        } as ExoPlayer
        stage.show {
            AntennaTheme {
                PlayerScreen(
                    state, listOf(Category("2", "Film & Drama")), player, {}, {}, {}, "Atlas Nature", {}, {}, {}, {},
                )
            }
        }
        stage.shoot(name, briefly = true)
        real.release()
    }
}
