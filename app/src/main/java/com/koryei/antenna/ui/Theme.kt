package com.koryei.antenna.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.darkColorScheme

val Accent = Color(0xFFFF3B52)
val Backdrop = Color(0xFF0B0B0F)
val Panel = Color(0xFF17171E)
val Muted = Color(0xFF9A9AA6)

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

/** A focusable row with the one focus style used everywhere: white ring, slight lift. */
@Composable
fun FocusRow(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    content: @Composable RowScope.() -> Unit,
) {
    val shape = RoundedCornerShape(8.dp)
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = ClickableSurfaceDefaults.shape(shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
        border = ClickableSurfaceDefaults.border(
            focusedBorder = Border(BorderStroke(3.dp, Color.White), shape = shape),
        ),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) Panel else Color.Transparent,
            contentColor = if (selected) Color.White else Color(0xFFD5D5DC),
            focusedContainerColor = Color(0xFF2A2A35),
            focusedContentColor = Color.White,
            pressedContainerColor = Color(0xFF353543),
        ),
    ) {
        Box {
            Row(
                Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                content = content,
            )
        }
    }
}
