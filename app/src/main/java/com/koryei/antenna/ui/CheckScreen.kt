package com.koryei.antenna.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.koryei.antenna.R
import kotlinx.coroutines.launch

@Composable
fun CheckScreen(state: CheckState, onRun: () -> Unit) {
    val report = rememberScrollState()
    val scope = rememberCoroutineScope()
    // "Run again" is the only thing to focus here, so Up and Down are free to move through the report.
    fun scroll(event: KeyEvent): Boolean {
        val direction = when (event.key) {
            Key.DirectionUp -> if (report.canScrollBackward) -1 else 0
            Key.DirectionDown -> if (report.canScrollForward) 1 else 0
            else -> 0
        }
        if (direction == 0) return false
        if (event.type == KeyEventType.KeyDown) scope.launch { report.animateScrollBy(direction * report.viewportSize / 2f) }
        return true
    }
    Row(
        Modifier.fillMaxSize().padding(horizontal = SideMargin).onPreviewKeyEvent(::scroll),
        horizontalArrangement = Arrangement.spacedBy(44.dp),
    ) {
        Column(Modifier.width(268.dp).padding(top = 40.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("Connection check", style = HeroType)
            Text("Safe to share: the portal address, MAC, tokens and IDs are hidden. A photo of this screen is enough.", style = BodyType)
            PillButton(
                if (state.running) "Checking…" else "Run again",
                onRun,
                Modifier.padding(top = 6.dp).restorable("check:run", true),
                icon = R.drawable.ic_replay,
            )
            Text("Also in adb logcat -s Antenna", color = Muted, style = SmallType)
        }
        Column(
            Modifier.weight(1f).fillMaxHeight().verticalScroll(report).padding(vertical = 40.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            for (line in state.lines) {
                Row(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(14.dp)).padding(horizontal = 18.dp, vertical = 11.dp)) {
                    val (icon, colour) = when (line.ok) {
                        true -> R.drawable.ic_check to Color.White
                        false -> R.drawable.ic_close to Trouble
                        null -> R.drawable.ic_info to Muted
                    }
                    Image(painterResource(icon), if (line.ok == false) "Failed" else null, Modifier.padding(top = 2.dp).size(17.dp), colorFilter = ColorFilter.tint(colour))
                    Text(line.label, Modifier.padding(start = 12.dp).width(112.dp), color = if (line.ok == false) Trouble else Color.White, fontWeight = FontWeight.SemiBold)
                    Text(line.detail, Modifier.weight(1f))
                }
            }
        }
    }
}
