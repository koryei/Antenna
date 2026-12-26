package com.koryei.antenna.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.tv.material3.Text
import com.koryei.antenna.R
import com.koryei.antenna.data.Rules
import com.koryei.antenna.data.savedKey
import com.koryei.antenna.portal.Kind
import com.koryei.antenna.portal.Title

@UnstableApi
@Composable
fun DetailsScreen(viewModel: AppViewModel, title: Title) {
    val saved by viewModel.saved.collectAsStateWithLifecycle()
    val progress by viewModel.progress.collectAsStateWithLifecycle()
    val series by viewModel.series.collectAsStateWithLifecycle()
    val isSaved = saved.any { it.key == savedKey(title.kind, title.id) }

    Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Backdrop, tint(title.name, 0.16f))))) {
        PosterArt(title.name, title.poster, Modifier.align(Alignment.CenterEnd).width(340.dp).fillMaxHeight())
        Box(
            Modifier.align(Alignment.CenterEnd).width(342.dp).fillMaxHeight()
                .background(Brush.horizontalGradient(0f to tint(title.name, 0.14f), 0.55f to Color.Transparent)),
        )

        Column(
            Modifier.padding(start = SideMargin, top = 36.dp).width(540.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(title.name, fontSize = 36.sp, lineHeight = 40.sp, fontWeight = FontWeight.Black, maxLines = 2, overflow = TextOverflow.Ellipsis)
            MetaLine(title.meta())
            Text(title.description, fontSize = 13.sp, lineHeight = 19.sp, maxLines = 4, overflow = TextOverflow.Ellipsis)

            val movie = title.kind == Kind.MOVIE && title.episodeNumbers.isEmpty()
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (movie) {
                    val at = progress.firstOrNull { it.key == videoKey(title) }
                    val canResume = at != null && Rules.canResume(at.positionMs, at.durationMs)
                    PillButton(if (canResume) "Resume" else "Play", { viewModel.playMovie(title) }, Modifier.restorable("play", true), icon = R.drawable.ic_play)
                    if (canResume) PillButton("Start over", { viewModel.playMovie(title, fromStart = true) }, Modifier.restorable("restart"), icon = R.drawable.ic_replay)
                } else {
                    val season = series.seasons?.getOrNull(series.selected)
                    val last = progress.firstOrNull { it.titleId == title.id }
                    val episode = series.episodes?.firstOrNull { last != null && videoKey(title, season?.id.orEmpty(), it.series.ifEmpty { it.id }) == last.key }
                        ?: series.episodes?.firstOrNull()
                    // Shown while episodes load too, so focus starts on Play rather than moving there later.
                    val nothingToPlay = series.error != null || series.seasons?.isEmpty() == true
                    if (!nothingToPlay) {
                        val label = if (episode == null) "Play" else (if (last != null) "Resume " else "Play ") + episode.name
                        PillButton(
                            label,
                            { if (season != null && episode != null) viewModel.playEpisode(title, season, episode) },
                            Modifier.restorable("play", true),
                            icon = R.drawable.ic_play,
                        )
                    }
                }
                PillButton(
                    "My List", { viewModel.toggleSaved(title) }, Modifier.restorable("save"),
                    icon = if (isSaved) R.drawable.ic_check else R.drawable.ic_add,
                )
            }

            if (!movie) {
                val seasons = series.seasons
                when {
                    series.error != null -> Text(series.error.orEmpty(), color = Accent, fontSize = 13.sp)
                    seasons == null -> Text("Loading episodes…", color = Muted, fontSize = 13.sp)
                    seasons.isEmpty() -> Text("No episodes listed.", color = Muted, fontSize = 13.sp)
                    else -> {
                        LazyRow(
                            Modifier.fillMaxWidth().focusRestorer().focusGroup(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            contentPadding = PaddingValues(4.dp),
                        ) {
                            itemsIndexed(seasons, key = { _, it -> it.id }) { index, season ->
                                PillButton(season.name, { viewModel.selectSeason(index) }, Modifier.restorable("season:${season.id}"), selected = index == series.selected, quiet = true)
                            }
                        }
                        val season = seasons.getOrNull(series.selected)
                        LazyColumn(
                            Modifier.fillMaxWidth().focusRestorer().focusGroup(),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            contentPadding = PaddingValues(start = 4.dp, end = 4.dp, top = 2.dp, bottom = 24.dp),
                        ) {
                            itemsIndexed(series.episodes.orEmpty(), key = { _, it -> it.id }) { _, episode ->
                                val key = videoKey(title, season?.id.orEmpty(), episode.series.ifEmpty { episode.id })
                                val at = progress.firstOrNull { it.key == key }
                                FocusSurface(
                                    onClick = { season?.let { viewModel.playEpisode(title, it, episode) } },
                                    modifier = Modifier.fillMaxWidth().restorable("episode:${episode.id}"),
                                    container = Color(0x33000000),
                                ) {
                                    Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(episode.name, Modifier.weight(1f), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        if (at != null) ProgressLine(at.positionMs.toFloat() / at.durationMs, Modifier.width(90.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
