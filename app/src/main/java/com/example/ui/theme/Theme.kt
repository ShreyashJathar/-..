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

private val AetherDarkColorScheme = darkColorScheme(
    primary = ElectricCyan,
    onPrimary = ObsidianBg,
    primaryContainer = DeepCyanContainer,
    onPrimaryContainer = TextIcePrimary,
    secondary = SapphireCobalt,
    onSecondary = Color.White,
    secondaryContainer = CobaltContainer,
    onSecondaryContainer = TextIcePrimary,
    tertiary = LuminousIris,
    onTertiary = ObsidianBg,
    tertiaryContainer = IrisContainer,
    onTertiaryContainer = TextIcePrimary,
    background = ObsidianBg,
    onBackground = TextIcePrimary,
    surface = ObsidianSurface,
    onSurface = TextIcePrimary,
    surfaceVariant = ObsidianSurfaceVariant,
    onSurfaceVariant = TextIceSecondary,
    outline = ObsidianBorder,
    error = CoralAlert,
    onError = Color.White
)

private val AetherLightColorScheme = lightColorScheme(
    primary = DeepTealPrimary,
    onPrimary = Color.White,
    primaryContainer = LightCyanContainer,
    onPrimaryContainer = TextInkPrimary,
    secondary = RoyalCobalt,
    onSecondary = Color.White,
    secondaryContainer = LightCobaltContainer,
    onSecondaryContainer = TextInkPrimary,
    tertiary = CrispIndigo,
    onTertiary = Color.White,
    tertiaryContainer = LightIndigoContainer,
    onTertiaryContainer = TextInkPrimary,
    background = AlabasterBg,
    onBackground = TextInkPrimary,
    surface = CeramicSurface,
    onSurface = TextInkPrimary,
    surfaceVariant = MistSurfaceVariant,
    onSurfaceVariant = TextInkSecondary,
    outline = MistBorder,
    error = CoralAlert,
    onError = Color.White
)

val AetherShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun AetherTheme(
    darkThemeMode: String = "dark",
    content: @Composable () -> Unit
) {
    val useDark = when (darkThemeMode) {
        "light" -> false
        "dark" -> true
        else -> isSystemInDarkTheme()
    }
    val colorScheme = if (useDark) AetherDarkColorScheme else AetherLightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = AetherTypography,
        shapes = AetherShapes,
        content = content
    )
}
