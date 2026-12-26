package com.koryei.antenna.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.koryei.antenna.R

@Composable
fun CheckScreen(state: CheckState, onRun: () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 48.dp, vertical = 27.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("Connection check", fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text(
            "Safe to share: the portal address, MAC, tokens and IDs are hidden. " +
                "A photo of this screen is enough; it is also in adb logcat -s Antenna.",
            color = Muted,
            fontSize = 13.sp,
        )
        // Above the results, so it stays on screen however long they grow.
        PillButton(
            if (state.running) "Checking…" else "Run again",
            onRun,
            Modifier.padding(vertical = 4.dp).restorable("check:run", true),
            icon = R.drawable.ic_replay,
        )
        for (line in state.lines) {
            Row {
                Text(
                    when (line.ok) {
                        true -> "✓"
                        false -> "✕"
                        null -> "·"
                    },
                    color = if (line.ok == false) Accent else Muted,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.width(22.dp),
                )
                Text(line.label, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(170.dp))
                Text(line.detail, fontSize = 13.sp)
            }
        }
    }
}
