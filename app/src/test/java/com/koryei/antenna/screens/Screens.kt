package com.koryei.antenna.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.koryei.antenna.data.CheckLine
import com.koryei.antenna.player.PlayerStatus
import com.koryei.antenna.portal.Category
import com.koryei.antenna.portal.Channel
import com.koryei.antenna.portal.Episode
import com.koryei.antenna.portal.Kind
import com.koryei.antenna.portal.Programme
import com.koryei.antenna.portal.Season
import com.koryei.antenna.portal.Title
import com.koryei.antenna.screens.Stage.Companion.BACK
import com.koryei.antenna.screens.Stage.Companion.DOWN
import com.koryei.antenna.screens.Stage.Companion.OK
import com.koryei.antenna.screens.Stage.Companion.RIGHT
import com.koryei.antenna.ui.AntennaTheme
import com.koryei.antenna.ui.AppState
import com.koryei.antenna.ui.CheckScreen
import com.koryei.antenna.ui.CheckState
import com.koryei.antenna.ui.LocalScenery
import com.koryei.antenna.ui.PhoneScreen
import com.koryei.antenna.ui.PhoneState
import com.koryei.antenna.ui.Playable
import com.koryei.antenna.ui.PlayerScreen
import com.koryei.antenna.ui.Route
import com.koryei.antenna.ui.Scenery
import com.koryei.antenna.ui.SceneryLayer
import com.koryei.antenna.ui.SeriesState
import com.koryei.antenna.ui.WalkthroughScreen
import com.koryei.antenna.ui.walkthroughPages
import com.koryei.antenna.settings.WelcomePreference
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

/** A few pages of the walkthrough, each held part of the way through. */
@UnstableApi
class ShownRound : Sitting() {
    @Test fun pages() {
        for ((name, at) in listOf("welcome" to 1_200, "t1" to 100, "arrows" to 100, "hold" to 2_100, "words" to 2_100, "back" to 1_100, "enjoy" to 6_000)) {
            val page = walkthroughPages.first { it.name == name }
            // The clock is held from the start, or it would run to the end of the page by itself.
            rule.mainClock.autoAdvance = false
            stage.show { AntennaTheme { WalkthroughScreen({}, pages = listOf(page)) } }
            stage.pass(at)
            stage.shootNow("walk-$name")
            rule.mainClock.autoAdvance = true
        }
    }
}

@UnstableApi
class Credited : Sitting() {
    @Test fun credits() {
        WelcomePreference(stage.app).walkthroughSeen = true
        stage.open()
        // Its row is far down the list, so the page is asked for directly.
        rule.runOnUiThread { stage.viewModel.open(Route.Credits) }
        stage.settle()
        stage.press(DOWN, DOWN, DOWN)
        stage.shoot("credits")
    }
}

/** Shown alone: the real ones would print this computer's address on the picture. */
@UnstableApi
class Helping : Sitting() {
    private fun page(content: @Composable () -> Unit) = stage.show {
        AntennaTheme {
            val scenery = remember { Scenery() }
            CompositionLocalProvider(LocalScenery provides scenery) {
                Box(Modifier.fillMaxSize()) {
                    SceneryLayer(scenery, Modifier.fillMaxSize())
                    content()
                }
            }
        }
    }

    @Test fun phone() {
        page { PhoneScreen(PhoneState("http://192.0.2.10:8080", "402817"), {}, {}, {}) }
        stage.shoot("phone")
    }

    @Test fun check() {
        page {
            CheckScreen(
                CheckState(
                    listOf(
                        CheckLine(null, "App", "Antenna 0.3.1 on Invented TV, Android 9 (SDK 28)"),
                        CheckLine(true, "Network", "online"),
                        CheckLine(true, "Sign in", "accepted in 210 ms"),
                        CheckLine(true, "Categories", "6 live, 3 movie, 3 series"),
                        CheckLine(false, "Guide", "the portal sent an empty list for 3 channels"),
                        CheckLine(true, "Movies", "14 on the first page"),
                    ),
                ),
            ) {}
        }
        stage.shoot("check")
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
        val channel = Playable.Live(Channel("3", 3, "Lumen Cinema", "2", "c", "${stage.portal.root}art/logos/lumen-cinema.png"), emptyList())
        player("player-live", AppState(playing = channel, status = PlayerStatus.Playing, nowNext = guide))
    }

    @Test fun film() = player("player-film", AppState(playing = episode, status = PlayerStatus.Playing))

    @Test fun next() =
        player("player-next", AppState(playing = episode, status = PlayerStatus.UpNext("Season 1 · 3. Points Failure", 7)))

    @Test fun episodes() = player(
        "player-episodes", AppState(playing = episode, status = PlayerStatus.Playing),
        SeriesState(
            seriesId = "1", seasons = listOf(Season("s1", "Season 1", "", emptyList())),
            episodes = listOf("The Umbrella", "Last Tram", "Points Failure", "Terminus", "A Change at Orsa Street")
                .mapIndexed { index, name -> Episode("e${index + 1}", "${index + 1}. $name", "x", "") },
        ),
    )

    private fun player(name: String, state: AppState, series: SeriesState? = null) {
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
                    series ?: SeriesState(), episodesOpen = series != null,
                )
            }
        }
        stage.shoot(name, briefly = true)
        real.release()
    }
}
