package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val CoupleDarkColorScheme = darkColorScheme(
    primary = RoseSoft,
    onPrimary = Color(0xFF420D1B),
    primaryContainer = VelvetRoseContainer,
    onPrimaryContainer = BlushContainer,
    secondary = WarmPeachDark,
    onSecondary = Color(0xFF471A0F),
    secondaryContainer = Color(0xFF4E271E),
    onSecondaryContainer = PeachContainer,
    tertiary = ChampagneGold,
    onTertiary = Color(0xFF3A240E),
    tertiaryContainer = Color(0xFF47311A),
    onTertiaryContainer = ChampagneContainer,
    background = VelvetPlumBackground,
    onBackground = WarmCreamText,
    surface = CocoaRoseSurface,
    onSurface = WarmCreamText,
    surfaceVariant = CocoaRoseSurfaceVariant,
    onSurfaceVariant = SoftMauveDarkText,
    outline = VelvetOutline
)

private val CoupleLightColorScheme = lightColorScheme(
    primary = RosePrimary,
    onPrimary = Color.White,
    primaryContainer = BlushContainer,
    onPrimaryContainer = OnBlushContainer,
    secondary = TerracottaSecondary,
    onSecondary = Color.White,
    secondaryContainer = PeachContainer,
    onSecondaryContainer = OnPeachContainer,
    tertiary = ChampagneGold,
    onTertiary = Color.White,
    tertiaryContainer = ChampagneContainer,
    onTertiaryContainer = OnChampagneContainer,
    background = SoftCreamBackground,
    onBackground = EspressoPlumText,
    surface = WarmIvorySurface,
    onSurface = EspressoPlumText,
    surfaceVariant = SoftBlushSurfaceVariant,
    onSurfaceVariant = MutedMauveText,
    outline = SoftRoseOutline
)

@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) CoupleDarkColorScheme else CoupleLightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
