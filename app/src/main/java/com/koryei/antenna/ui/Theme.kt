package com.koryei.antenna.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme

// Dark, neutral canvas so artwork carries the colour. The accent is kept for the mark and progress.
val Accent = Color(0xFFFF3B52)
val Backdrop = Color(0xFF121214)
val Panel = Color(0xFF232327)
val PanelFocused = Color(0xFF34343A)
val Muted = Color(0xFFB0B0B8)
val Translucent = Color(0x33FFFFFF)

/** TV overscan margins. */
val SideMargin = 48.dp
val TopMargin = 18.dp

@Composable
fun AntennaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Accent,
            background = Backdrop,
            surface = Panel,
            onBackground = Color.White,
            onSurface = Color.White,
        ),
    ) {
        // Text takes this colour unless told otherwise; without it the default is black.
        CompositionLocalProvider(LocalContentColor provides Color.White, content = content)
    }
}
