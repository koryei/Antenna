package com.koryei.antenna.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.util.UnstableApi
import androidx.tv.material3.Text

/** Everything the viewer is asked about updates. Back means "not now". */
@UnstableApi
@Composable
fun UpdateDialog(state: UpdateState, viewModel: AppViewModel) {
    if (state == UpdateState.Hidden) return
    // Leaving a message is only closing it; anywhere else Back puts the question off.
    val dismiss = if (state is UpdateState.Message) viewModel::closeUpdate else viewModel::updateLater
    Dialog(onDismissRequest = dismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        // It grows out of the button that asked, or from the middle when it appears by itself.
        val from = remember { LastPress.recent() }
        val grow = remember { Animatable(0f) }
        LaunchedEffect(Unit) { grow.animateTo(1f, spring(dampingRatio = 0.76f, stiffness = 500f)) }
        var card by remember { mutableStateOf(Rect.Zero) }
        Box(
            Modifier
                .onGloballyPositioned { card = Rect(it.positionOnScreen(), it.size.toSize()) }
                .graphicsLayer {
                    alpha = grow.value.coerceIn(0f, 1f)
                    scaleX = 0.35f + 0.65f * grow.value
                    scaleY = 0.35f + 0.65f * grow.value
                    if (from.isSpecified && !card.isEmpty) {
                        transformOrigin = TransformOrigin((from.x - card.left) / card.width, (from.y - card.top) / card.height)
                    }
                },
        ) {
        // Focus starts on the first button of each step.
        key(state.javaClass) {
            val first = remember { FocusRequester() }
            LaunchedEffect(Unit) {
                withFrameNanos {}
                runCatching { first.requestFocus() }
            }
            Column(
                Modifier.width(560.dp).background(Solid.copy(alpha = 0.6f), RoundedCornerShape(28.dp)).glass(28.dp).padding(28.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                when (state) {
                    UpdateState.AskCheck -> {
                        Title("Check for a new version?")
                        Body("This asks GitHub for the latest release. Nothing about you or your portal is sent.")
                        Buttons {
                            PillButton("Check now", { viewModel.checkForUpdate() }, Modifier.focusRequester(first))
                            PillButton("Later", viewModel::updateLater, quiet = true)
                            PillButton("Turn off", viewModel::turnOffUpdates, quiet = true)
                        }
                    }
                    UpdateState.Checking -> {
                        Title("Checking…")
                        Buttons { PillButton("Cancel", viewModel::updateLater, Modifier.focusRequester(first)) }
                    }
                    is UpdateState.Available -> {
                        Title("Antenna ${state.release.version} is available")
                        if (state.release.notes.isNotEmpty()) Body(state.release.notes)
                        Body("Download size: ${"%.1f".format(state.release.size / 1_048_576.0)} MB")
                        Buttons {
                            PillButton("Update", viewModel::installUpdate, Modifier.focusRequester(first))
                            PillButton("Later", viewModel::updateLater, quiet = true)
                            PillButton("Skip this version", viewModel::skipUpdate, quiet = true)
                            PillButton("Turn off", viewModel::turnOffUpdates, quiet = true)
                        }
                    }
                    is UpdateState.Downloading -> {
                        Title("Downloading… ${state.percent}%")
                        Buttons { PillButton("Cancel", viewModel::updateLater, Modifier.focusRequester(first)) }
                    }
                    is UpdateState.Message -> {
                        Body(state.text)
                        Buttons { PillButton("OK", viewModel::closeUpdate, Modifier.focusRequester(first)) }
                    }
                    UpdateState.Hidden -> Unit
                }
            }
        }
        }
    }
}

@Composable
private fun Title(text: String) = Text(text, style = TitleType, fontSize = 24.sp)

@Composable
private fun Body(text: String) =
    Text(text, color = Muted, style = BodyType, maxLines = 6, overflow = TextOverflow.Ellipsis)

@Composable
private fun Buttons(content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalOnGlass provides true) {
        GlideGroup { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { content() } }
    }
