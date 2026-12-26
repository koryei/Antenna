package com.koryei.antenna.ui

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.koryei.antenna.R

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

/** The fixed top navigation: settings on the left, sections in the middle, the name on the right. */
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
        PillButton(
            "", { onOpen(Route.Settings) },
            Modifier.align(Alignment.CenterStart).restorable("tab:settings"),
            icon = R.drawable.ic_settings,
        )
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
                )
            }
        }
        }
        }
        Text(
            "ANTENNA",
            Modifier.align(Alignment.CenterEnd),
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 4.sp,
        )
    }
}
