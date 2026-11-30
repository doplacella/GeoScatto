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

private val GeoLightColorScheme = lightColorScheme(
    primary = CartoTeal,
    onPrimary = Color.White,
    primaryContainer = CartoTealContainer,
    onPrimaryContainer = OnCartoTealContainer,
    secondary = RealGpsSapphire,
    onSecondary = Color.White,
    secondaryContainer = RealGpsContainer,
    onSecondaryContainer = OnRealGpsContainer,
    tertiary = MockGpsAmber,
    onTertiary = Color.White,
    tertiaryContainer = MockGpsContainer,
    onTertiaryContainer = OnMockGpsContainer,
    background = MapPaperLight,
    onBackground = InkDark,
    surface = CardSurfaceLight,
    onSurface = InkDark,
    surfaceVariant = SandVariantLight,
    onSurfaceVariant = InkMuted,
    outline = OutlineLight,
    error = DangerRed,
    onError = Color.White
)

private val GeoDarkColorScheme = darkColorScheme(
    primary = CartoTealDark,
    onPrimary = Color(0xFF042629),
    primaryContainer = CartoTealContainerDark,
    onPrimaryContainer = Color(0xFFCDEAED),
    secondary = RealGpsSapphireDark,
    onSecondary = Color(0xFF0B2358),
    secondaryContainer = RealGpsContainerDark,
    onSecondaryContainer = Color(0xFFDBEAFE),
    tertiary = MockGpsAmberDark,
    onTertiary = Color(0xFF421706),
    tertiaryContainer = MockGpsContainerDark,
    onTertiaryContainer = Color(0xFFFFEDD5),
    background = AtlasDarkBg,
    onBackground = InkLight,
    surface = AtlasDarkSurface,
    onSurface = InkLight,
    surfaceVariant = AtlasDarkVariant,
    onSurfaceVariant = InkMutedLight,
    outline = AtlasOutlineDark,
    error = DangerRedDark,
    onError = Color(0xFF450A0A)
)

val GeoScattoShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun GeoScattoTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) GeoDarkColorScheme else GeoLightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = GeoScattoTypography,
        shapes = GeoScattoShapes,
        content = content
    )
}
