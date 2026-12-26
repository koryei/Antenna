package com.koryei.antenna.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Text

/** Everything the viewer is asked about updates. Back always means "not now". */
@Composable
fun UpdateDialog(state: UpdateState, viewModel: AppViewModel) {
    if (state == UpdateState.Hidden) return
    Dialog(onDismissRequest = viewModel::updateLater, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        // Focus starts on the first button of each step.
        key(state.javaClass) {
            val first = remember { FocusRequester() }
            LaunchedEffect(Unit) {
                withFrameNanos {}
                runCatching { first.requestFocus() }
            }
            Column(
                Modifier.width(560.dp).background(Panel, RoundedCornerShape(16.dp)).padding(24.dp),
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

@Composable
private fun Title(text: String) = Text(text, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)

@Composable
private fun Body(text: String) =
    Text(text, color = Muted, fontSize = 14.sp, maxLines = 6, overflow = TextOverflow.Ellipsis)

@Composable
private fun Buttons(content: @Composable () -> Unit) =
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { content() }
