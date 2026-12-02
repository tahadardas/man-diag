package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

private val ManDarkColorScheme = darkColorScheme(
    primary = AccentBlue,
    onPrimary = DeepNavy,
    primaryContainer = AccentBlueContainerDark,
    onPrimaryContainer = AccentBlueContainer,
    secondary = TechnicalTealLight,
    onSecondary = DeepNavy,
    secondaryContainer = TechnicalTealContainerDark,
    onSecondaryContainer = TechnicalTealContainer,
    tertiary = StatusWarning,
    onTertiary = Color.White,
    background = DarkBackground,
    onBackground = TextPrimaryDark,
    surface = DarkSurface,
    onSurface = TextPrimaryDark,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = TextSecondaryDark,
    outline = DarkOutline,
    error = StatusCritical,
    onError = Color.White,
    errorContainer = StatusCriticalContainerDark,
    onErrorContainer = StatusCriticalContainer
)

private val ManLightColorScheme = lightColorScheme(
    primary = PrimaryNavy,
    onPrimary = Color.White,
    primaryContainer = AccentBlueContainer,
    onPrimaryContainer = PrimaryNavy,
    secondary = TechnicalTeal,
    onSecondary = Color.White,
    secondaryContainer = TechnicalTealContainer,
    onSecondaryContainer = DeepNavy,
    tertiary = StatusWarning,
    onTertiary = Color.White,
    background = LightBackground,
    onBackground = TextPrimaryLight,
    surface = LightSurface,
    onSurface = TextPrimaryLight,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = TextSecondaryLight,
    outline = LightOutline,
    error = StatusCritical,
    onError = Color.White,
    errorContainer = StatusCriticalContainer,
    onErrorContainer = StatusCritical
)

val ManShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun ManDiagnosticProTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    isArabicRtl: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) ManDarkColorScheme else ManLightColorScheme
    val layoutDirection = if (isArabicRtl) LayoutDirection.Rtl else LayoutDirection.Ltr

    CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = ManDiagnosticTypography,
            shapes = ManShapes,
            content = content
        )
    }
}
