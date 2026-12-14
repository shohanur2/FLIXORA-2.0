package com.example.flixora20

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp

/**
 * SwiftUI-inspired visual foundation for the isolated FLIXORA Android experiment.
 * This is implemented with Jetpack Compose; it does not bundle Apple's SwiftUI framework.
 */
internal object FlixoraSwiftVisuals {
    val Background = Color(0xFF050505)
    val Surface = Color(0xFF151515)
    val ElevatedSurface = Color(0xFF202020)
    val Gold = Color(0xFFD6AD45)
    val GoldHighlight = Color(0xFFFFE7A0)
    val PrimaryText = Color(0xFFF7F7F7)
    val SecondaryText = Color(0xFF9B9B9B)
    val Hairline = Color(0x24FFFFFF)
    val Glass = Color(0xB8141414)
}

@Composable
internal fun FlixoraSwiftTheme(content: @Composable () -> Unit) {
    val colors = darkColorScheme(
        primary = FlixoraSwiftVisuals.Gold,
        onPrimary = Color(0xFF17120A),
        secondary = FlixoraSwiftVisuals.GoldHighlight,
        onSecondary = Color(0xFF17120A),
        background = FlixoraSwiftVisuals.Background,
        onBackground = FlixoraSwiftVisuals.PrimaryText,
        surface = FlixoraSwiftVisuals.Surface,
        onSurface = FlixoraSwiftVisuals.PrimaryText,
        surfaceVariant = FlixoraSwiftVisuals.ElevatedSurface,
        onSurfaceVariant = FlixoraSwiftVisuals.SecondaryText,
        outline = FlixoraSwiftVisuals.Hairline
    )

    MaterialTheme(
        colorScheme = colors,
        typography = Typography(defaultFontFamily = FontFamily.SansSerif),
        shapes = Shapes(
            extraSmall = RoundedCornerShape(8.dp),
            small = RoundedCornerShape(13.dp),
            medium = RoundedCornerShape(19.dp),
            large = RoundedCornerShape(27.dp),
            extraLarge = RoundedCornerShape(32.dp)
        ),
        content = content
    )
}
