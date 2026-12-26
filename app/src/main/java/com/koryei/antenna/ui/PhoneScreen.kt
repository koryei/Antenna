package com.koryei.antenna.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.tv.material3.Text
import com.koryei.antenna.R
import com.koryei.antenna.setup.qrMatrix

@Composable
fun PhoneScreen(state: PhoneState, onStart: () -> Unit, onStop: () -> Unit, onType: () -> Unit) {
    // Listening only while this screen is in front, with a new PIN each time.
    LifecycleStartEffect(Unit) {
        onStart()
        onStopOrDispose { onStop() }
    }
    val view = LocalView.current
    DisposableEffect(state.url) {
        view.keepScreenOn = state.url.isNotEmpty()
        onDispose { view.keepScreenOn = false }
    }

    Row(
        Modifier.fillMaxSize().padding(horizontal = 72.dp, vertical = 27.dp),
        horizontalArrangement = Arrangement.spacedBy(56.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (state.url.isNotEmpty()) {
            Box(Modifier.background(Color.White, RoundedCornerShape(28.dp)).padding(14.dp)) { QrCode(state.url, Modifier.size(290.dp)) }
        }
        Column(Modifier.width(420.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Set up with your phone", style = HeroType)
            if (state.url.isNotEmpty()) {
                Text("With your phone on the same Wi-Fi as this TV, scan the code and enter this PIN.", style = BodyType)
                Row(
                    Modifier.padding(vertical = 6.dp).semantics(mergeDescendants = true) { contentDescription = "PIN ${state.pin}" },
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    state.pin.forEachIndexed { index, digit ->
                        // Two groups of three are easier to carry across a room.
                        if (index == 3) Spacer(Modifier.width(8.dp))
                        Box(Modifier.size(46.dp, 58.dp).glass(12.dp), contentAlignment = Alignment.Center) {
                            Text("$digit", style = TitleType)
                        }
                    }
                }
                Text("No camera? Open ${state.url}", style = BodyType)
                Text(
                    "The details cross your Wi-Fi unencrypted. On a network you share with strangers, type them on the TV.",
                    color = Muted, style = SmallType,
                )
            }
            if (state.message.isNotEmpty()) Text(state.message, style = HeadingType)
            GlideGroup {
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (state.url.isEmpty()) {
                        PillButton("New code", onStart, Modifier.restorable("phone:again"), icon = R.drawable.ic_replay)
                    }
                    PillButton("Type on the TV instead", onType, Modifier.restorable("phone:type", true))
                }
            }
        }
    }
}

@Composable
private fun QrCode(text: String, modifier: Modifier) {
    val matrix = remember(text) { qrMatrix(text) }
    Canvas(modifier.background(Color.White)) {
        val cell = size.width / matrix.width
        for (y in 0 until matrix.height) {
            for (x in 0 until matrix.width) {
                // A hair of overlap hides seams between neighbouring squares.
                if (matrix[x, y]) drawRect(Color.Black, Offset(x * cell, y * cell), Size(cell + 0.5f, cell + 0.5f))
            }
        }
    }
}
