package com.koryei.antenna.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.LocalTextStyle
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme

// Dark, neutral canvas so artwork carries the colour. The accent is kept for the mark and progress.
val Accent = Color(0xFFFF3B52)
val Backdrop = Color(0xFF0B0B0F)
// Content that sits on the artwork is a light veil over it, not a grey box.
val Panel = Color(0x17FFFFFF)
val PanelFocused = Color(0x38FFFFFF)
val Solid = Color(0xFF1B1B21)
val Muted = Color(0xFFC2C2CC)
val Translucent = Color(0x33FFFFFF)

/** TV overscan margins. */
val SideMargin = 48.dp
val TopMargin = 18.dp

/** The few text sizes, all readable from a couch. */
val DisplayText = 34.sp
val TitleText = 18.sp
val BodyText = 14.sp
val SmallText = 12.sp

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
        CompositionLocalProvider(
            // Text takes this colour unless told otherwise; without it the default is black.
            LocalContentColor provides Color.White,
            // The library spaces letters apart for small print held close. At this size it only looks loose.
            LocalTextStyle provides LocalTextStyle.current.copy(letterSpacing = 0.sp),
            content = content,
        )
    }
}
