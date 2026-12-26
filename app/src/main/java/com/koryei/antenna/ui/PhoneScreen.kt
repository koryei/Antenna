package com.koryei.antenna.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
        Modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 27.dp),
        horizontalArrangement = Arrangement.spacedBy(40.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (state.url.isNotEmpty()) QrCode(state.url, Modifier.size(280.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Set up with your phone", fontSize = 26.sp, fontWeight = FontWeight.Bold)
            if (state.url.isNotEmpty()) {
                Text("1.  Put your phone on the same Wi-Fi as this TV.", fontSize = 15.sp)
                Text("2.  Scan the code, or open ${state.url}", fontSize = 15.sp)
                Text("3.  Enter this PIN:", fontSize = 15.sp)
                Text(state.pin, fontSize = 48.sp, fontWeight = FontWeight.Black, letterSpacing = 8.sp)
                Text(
                    "The details cross your Wi-Fi unencrypted.\n" +
                        "On a network you share with strangers, type them on the TV.",
                    color = Muted,
                    fontSize = 12.sp,
                )
            }
            if (state.message.isNotEmpty()) Text(state.message, color = Accent, fontSize = 15.sp)
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (state.url.isEmpty()) {
                    PillButton("New code", onStart, Modifier.restorable("phone:again"), icon = R.drawable.ic_replay)
                }
                PillButton("Type on the TV instead", onType, Modifier.restorable("phone:type", true))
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
