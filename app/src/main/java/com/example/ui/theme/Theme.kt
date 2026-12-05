package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val LightColorScheme = lightColorScheme(
    primary = EditorialCobalt,
    onPrimary = Color.White,
    primaryContainer = EditorialCobaltContainer,
    onPrimaryContainer = EditorialCobaltOnContainer,
    secondary = PdfTerracotta,
    onSecondary = Color.White,
    secondaryContainer = PdfTerracottaBg,
    onSecondaryContainer = Color(0xFF5D190C),
    tertiary = TxtSage,
    onTertiary = Color.White,
    tertiaryContainer = TxtSageBg,
    onTertiaryContainer = Color(0xFF0A3D2A),
    background = PaperAlabaster,
    onBackground = InkSlate,
    surface = PaperIvory,
    onSurface = InkSlate,
    surfaceVariant = PaperStone,
    onSurfaceVariant = InkMuted,
    outline = PaperBorder,
    outlineVariant = Color(0xFFECE8DF),
    error = ErrorCrimson,
    onError = Color.White
)

private val DarkColorScheme = darkColorScheme(
    primary = CobaltLight,
    onPrimary = Color(0xFF091A54),
    primaryContainer = CobaltDarkContainer,
    onPrimaryContainer = Color(0xFFDDE4FF),
    secondary = Color(0xFFFF8E78),
    onSecondary = Color(0xFF4C1105),
    secondaryContainer = Color(0xFF5D2115),
    onSecondaryContainer = Color(0xFFFFDAD3),
    tertiary = Color(0xFF6CD3A8),
    onTertiary = Color(0xFF063826),
    tertiaryContainer = Color(0xFF144B37),
    onTertiaryContainer = Color(0xFFC2F5DF),
    background = DeskCharcoal,
    onBackground = ParchmentText,
    surface = DeskSlate,
    onSurface = ParchmentText,
    surfaceVariant = DeskElevated,
    onSurfaceVariant = ParchmentMuted,
    outline = DeskBorder,
    outlineVariant = Color(0xFF252C3B),
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A)
)

val FolioShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun FolioDocsTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = FolioTypography,
        shapes = FolioShapes,
        content = content
    )
}
