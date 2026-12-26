package com.koryei.antenna.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.koryei.antenna.R
import kotlinx.coroutines.delay

private val tabs = listOf(
    Route.Search to "",
    Route.Home to "Home",
    Route.Live() to "Live TV",
    Route.Guide to "Guide",
    Route.Movies to "Movies",
    Route.Shows to "Shows",
    Route.MyList to "My List",
)

private fun Route.tabName() = key.substringBefore(':')

/** The fixed top navigation: the logo on the left, sections in the middle, the time and settings on the right. */
@Composable
fun TopBar(current: Route, onOpen: (Route) -> Unit) {
    val memory = LocalFocusMemory.current
    fun go(route: Route) {
        memory.record(route.key, "tab:${route.tabName()}") // Focus stays on the tab just chosen.
        onOpen(route)
    }

    // Moving up from the page lands on the current section.
    val selectedTab = remember { FocusRequester() }
    Box(
        Modifier.fillMaxWidth().padding(horizontal = SideMargin, vertical = TopMargin)
            .focusRestorer(selectedTab).focusGroup(),
    ) {
        Image(painterResource(R.drawable.logo), "Antenna", Modifier.align(Alignment.CenterStart).height(20.dp))
        GlassBox(Modifier.align(Alignment.Center), radius = 50.dp) {
            GlideGroup {
                Row(Modifier.padding(4.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    tabs.forEach { (route, label) ->
                        PillButton(
                            label,
                            { go(route) },
                            Modifier
                                .then(if (route.tabName() == current.tabName()) Modifier.focusRequester(selectedTab) else Modifier)
                                .restorable("tab:${route.tabName()}"),
                            icon = if (route == Route.Search) R.drawable.ic_search else null,
                            selected = route.tabName() == current.tabName(),
                            quiet = true,
                            name = label.ifEmpty { "Search" },
                        )
                    }
                }
            }
        }
        Row(
            Modifier.align(Alignment.CenterEnd),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(clock(), style = BodyType.copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.Medium)
            PillButton(
                "", { onOpen(Route.Settings) }, Modifier.restorable("tab:settings"),
                icon = R.drawable.ic_settings, name = "Settings",
            )
        }
    }
}

/** The time of day, changing on the minute. */
@Composable
private fun clock(): String {
    val time by produceState(clockTime(System.currentTimeMillis() / 1000)) {
        while (true) {
            delay(60_000 - System.currentTimeMillis() % 60_000)
            value = clockTime(System.currentTimeMillis() / 1000)
        }
    }
    return time
}
