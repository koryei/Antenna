package com.koryei.antenna.ui

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.Text
import com.koryei.antenna.R
import com.koryei.antenna.data.ProgressRow
import com.koryei.antenna.data.Rules
import com.koryei.antenna.data.savedKey
import com.koryei.antenna.portal.Title
import com.koryei.antenna.portal.hasEpisodes

@UnstableApi
@Composable
fun DetailsScreen(viewModel: AppViewModel, title: Title) {
    val saved by viewModel.saved.collectAsStateWithLifecycle()
    val progress by viewModel.progress.collectAsStateWithLifecycle()
    val loaded by viewModel.series.collectAsStateWithLifecycle()
    // Never another show's episodes, even for the moment before this one's are asked for.
    val series = loaded.takeIf { it.seriesId == title.id } ?: SeriesState(title.id)
    val isSaved = saved.any { it.key == savedKey(title.kind, title.id) }

    val scenery = LocalScenery.current
    LaunchedEffect(title.id) { scenery.art = Art(title.name, title.poster) }

    val movie = !title.hasEpisodes
    // The picture has the page; the words and what you can do sit at its foot.
    Column(
        Modifier.fillMaxSize().padding(bottom = if (movie) 52.dp else 30.dp),
        verticalArrangement = Arrangement.Bottom,
    ) {
        Column(Modifier.padding(horizontal = SideMargin).width(540.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title.name, style = HeroType, maxLines = 2, overflow = TextOverflow.Ellipsis)
            MetaLine(title.meta())
            Text(title.description, style = BodyType, maxLines = if (movie) 5 else 3, overflow = TextOverflow.Ellipsis)
            if (movie) MovieActions(viewModel, title, progress.firstOrNull { it.key == videoKey(title) }, isSaved)
            else ShowActions(viewModel, title, series, progress, isSaved)
        }
        if (!movie) Episodes(viewModel, title, series, progress)
    }
}

@UnstableApi
@Composable
private fun MovieActions(viewModel: AppViewModel, title: Title, at: ProgressRow?, isSaved: Boolean) {
    val canResume = at != null && Rules.canResume(at.positionMs, at.durationMs)
    if (at != null && canResume) {
        val left = ((at.durationMs - at.positionMs) / 60_000).toInt().coerceAtLeast(1)
        Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ProgressLine(at.positionMs.toFloat() / at.durationMs, Modifier.width(220.dp))
            MetaLine(listOf("${duration(left)} left"))
        }
    }
    GlideGroup {
        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PillButton(if (canResume) "Resume" else "Play", { viewModel.playMovie(title) }, Modifier.restorable("play", true), icon = R.drawable.ic_play)
            if (canResume) PillButton("Start over", { viewModel.playMovie(title, fromStart = true) }, Modifier.restorable("restart"), icon = R.drawable.ic_replay)
            SaveButton(viewModel, title, isSaved)
        }
    }
}

@UnstableApi
@Composable
private fun ShowActions(viewModel: AppViewModel, title: Title, series: SeriesState, progress: List<ProgressRow>, isSaved: Boolean) {
    val season = series.seasons?.getOrNull(series.selected)
    val last = progress.firstOrNull { it.titleId == title.id }
    // Only the episode that was left half-watched is resumed; in another season it is a plain "Play".
    val resumed = series.episodes?.firstOrNull { last != null && videoKey(title, season?.id.orEmpty(), it.series.ifEmpty { it.id }) == last.key }
    val episode = resumed ?: series.episodes?.firstOrNull()
    // Shown while episodes load too, so focus starts on Play rather than moving there later.
    val nothingToPlay = series.error != null || series.seasons?.isEmpty() == true
    GlideGroup {
        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!nothingToPlay) {
                val label = if (episode == null) "Play" else (if (resumed != null) "Resume " else "Play ") + episode.name
                PillButton(
                    label,
                    { if (season != null && episode != null) viewModel.playEpisode(title, season, episode) },
                    Modifier.restorable("play", true),
                    icon = R.drawable.ic_play,
                )
            }
            SaveButton(viewModel, title, isSaved)
        }
    }
}

@UnstableApi
@Composable
private fun SaveButton(viewModel: AppViewModel, title: Title, isSaved: Boolean) = PillButton(
    "My List", { viewModel.toggleSaved(title) }, Modifier.restorable("save"),
    icon = if (isSaved) R.drawable.ic_check else R.drawable.ic_add,
)

/** Seasons, and the chosen one's episodes along the foot of the page. */
@UnstableApi
@Composable
private fun Episodes(viewModel: AppViewModel, title: Title, series: SeriesState, progress: List<ProgressRow>) {
    val seasons = series.seasons
    val words = Modifier.padding(horizontal = SideMargin, vertical = 20.dp)
    when {
        series.error != null -> Text("Couldn't load the episodes. Go back and open this again.", words, color = Trouble)
        seasons == null -> Text("Loading episodes…", words, color = Muted)
        seasons.isEmpty() -> Text("No episodes listed.", words, color = Muted)
        else -> {
            GlideGroup {
                LazyRow(
                    Modifier.fillMaxWidth().padding(top = 16.dp).focusRestorer().focusGroup(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    // The first season's name lines up with the text above, not its pill.
                    contentPadding = PaddingValues(horizontal = SideMargin - 17.dp),
                ) {
                    itemsIndexed(seasons, key = { _, it -> it.id }) { index, season ->
                        PillButton(season.name, { viewModel.selectSeason(index) }, Modifier.restorable("season:${season.id}"), selected = index == series.selected, quiet = true)
                    }
                }
            }
            val season = seasons.getOrNull(series.selected)
            LazyRow(
                Modifier.fillMaxWidth().height(106.dp).focusRestorer().focusGroup(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(horizontal = SideMargin, vertical = 10.dp),
            ) {
                items(series.episodes.orEmpty(), key = { it.id }) { episode ->
                    val key = videoKey(title, season?.id.orEmpty(), episode.series.ifEmpty { episode.id })
                    EpisodeCard(episode.name, progress.firstOrNull { it.key == key }, Modifier.restorable("episode:${episode.id}")) {
                        season?.let { viewModel.playEpisode(title, it, episode) }
                    }
                }
            }
        }
    }
}

@Composable
private fun EpisodeCard(name: String, at: ProgressRow?, modifier: Modifier, onClick: () -> Unit) {
    FocusSurface(
        onClick = onClick,
        modifier = modifier.width(204.dp).fillMaxHeight(),
        container = Panel, focusedContainer = Color.White, focusedContent = Color.Black, ring = false, scale = 1.05f,
    ) {
        Column(Modifier.fillMaxSize().padding(14.dp)) {
            Text(name, Modifier.weight(1f), fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (at != null) ProgressLine(at.positionMs.toFloat() / at.durationMs, Modifier.fillMaxWidth(), track = LocalContentColor.current)
        }
    }
}
