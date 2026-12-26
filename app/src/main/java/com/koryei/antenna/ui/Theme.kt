package com.koryei.antenna.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.LocalTextStyle
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme
import com.koryei.antenna.R

// A night sky, so artwork carries the colour. The accent is one warm light, and it means one thing:
// what is on now, or how far you have got.
val Accent = Color(0xFFFFC46B)
val Backdrop = Color(0xFF080C15)
/** Something went wrong. Kept apart from the accent, which is good news. */
val Trouble = Color(0xFFFF9C8C)
// Content that sits on the artwork is a light veil over it, not a grey box.
val Panel = Color(0x17E3ECFF)
val PanelFocused = Color(0x38E3ECFF)
val Solid = Color(0xFF18223A)
val Muted = Color(0xFFBCC6DA)
val Translucent = Color(0x33E3ECFF)

/** TV overscan margins. */
val SideMargin = 48.dp
val TopMargin = 18.dp

private val Archivo = FontFamily(
    Font(R.font.archivo_regular, FontWeight.Normal),
    Font(R.font.archivo_medium, FontWeight.Medium),
    Font(R.font.archivo_semibold, FontWeight.SemiBold),
    Font(R.font.archivo_semibold, FontWeight.Bold),
)

/** A slightly wider cut, for the names of things only. */
private val ArchivoWide = FontFamily(Font(R.font.archivo_display, FontWeight.SemiBold))

// The whole scale. Nothing is smaller than 13, which is 26 lines on a 1080-line picture.
val HeroType = TextStyle(fontFamily = ArchivoWide, fontWeight = FontWeight.SemiBold, fontSize = 40.sp, lineHeight = 44.sp, letterSpacing = (-0.02).em)
/** Home as it opens, when the name has the page to itself. */
val BillboardType = HeroType.copy(fontSize = 54.sp, lineHeight = 57.sp, letterSpacing = (-0.03).em)
val TitleType = TextStyle(fontFamily = ArchivoWide, fontWeight = FontWeight.SemiBold, fontSize = 28.sp, lineHeight = 33.sp, letterSpacing = (-0.015).em)
val HeadingType = TextStyle(fontFamily = Archivo, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, lineHeight = 23.sp)
val BodyType = TextStyle(fontFamily = Archivo, fontSize = 15.sp, lineHeight = 21.sp)
/** Clock times and counts keep one width per digit, so they do not jitter as they change. */
val SmallType = TextStyle(fontFamily = Archivo, fontSize = 13.sp, lineHeight = 17.sp, fontFeatureSettings = "tnum")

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
            LocalTextStyle provides BodyType,
            content = content,
        )
    }
}
