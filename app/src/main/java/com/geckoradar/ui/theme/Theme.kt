package com.geckoradar.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val SeekerObsidianScheme = darkColorScheme(
    primary = SolanaEmerald,
    onPrimary = ObsidianBg,
    secondary = SeekerViolet,
    onSecondary = TextPrimary,
    tertiary = SignalCyan,
    background = ObsidianBg,
    onBackground = TextPrimary,
    surface = ObsidianSurface,
    onSurface = TextPrimary,
    surfaceVariant = ObsidianCard,
    onSurfaceVariant = TextSecondary,
    outline = ObsidianBorder,
    error = DangerCoral,
)

@Composable
fun GeckoradarTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = SeekerObsidianScheme,
        typography = Typography,
        content = content,
    )
}
