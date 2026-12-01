package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

private val DarkColorScheme = darkColorScheme(
    primary = CivicCyanDark,
    onPrimary = OnCivicCyanDark,
    primaryContainer = CivicCobaltContainerDark,
    onPrimaryContainer = OnCivicCobaltContainerDark,
    secondary = SignalAmberDark,
    onSecondary = OnSignalAmberDark,
    secondaryContainer = SignalAmberContainerDark,
    onSecondaryContainer = OnSignalAmberContainerDark,
    tertiary = CivicEmeraldDark,
    onTertiary = OnCivicEmeraldDark,
    tertiaryContainer = CivicEmeraldContainerDark,
    onTertiaryContainer = OnCivicEmeraldContainerDark,
    error = AlertCrimsonDark,
    onError = OnAlertCrimsonDark,
    errorContainer = AlertCrimsonContainerDark,
    onErrorContainer = OnAlertCrimsonContainerDark,
    background = DeepAsphaltDark,
    onBackground = OnSurfaceDark,
    surface = CharcoalCardDark,
    onSurface = OnSurfaceDark,
    surfaceVariant = SurfaceVariantDark,
    onSurfaceVariant = OnSurfaceVariantDark,
    outline = OutlineDark
)

private val LightColorScheme = lightColorScheme(
    primary = CivicCobaltLight,
    onPrimary = OnCivicCobaltLight,
    primaryContainer = CivicCobaltContainerLight,
    onPrimaryContainer = OnCivicCobaltContainerLight,
    secondary = SignalAmberLight,
    onSecondary = OnSignalAmberLight,
    secondaryContainer = SignalAmberContainerLight,
    onSecondaryContainer = OnSignalAmberContainerLight,
    tertiary = CivicEmeraldLight,
    onTertiary = OnCivicEmeraldLight,
    tertiaryContainer = CivicEmeraldContainerLight,
    onTertiaryContainer = OnCivicEmeraldContainerLight,
    error = AlertCrimsonLight,
    onError = OnAlertCrimsonLight,
    errorContainer = AlertCrimsonContainerLight,
    onErrorContainer = OnAlertCrimsonContainerLight,
    background = AlabasterBgLight,
    onBackground = OnSurfaceLight,
    surface = ElevatedSlateLight,
    onSurface = OnSurfaceLight,
    surfaceVariant = SurfaceVariantLight,
    onSurfaceVariant = OnSurfaceVariantLight,
    outline = OutlineLight
)

val CivicShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun CommunityEyeTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        shapes = CivicShapes,
        content = content
    )
}
