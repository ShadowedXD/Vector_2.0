package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val MonochromeDarkColorScheme = darkColorScheme(
    primary = CrispWhite,
    onPrimary = PureBlack,
    primaryContainer = HighSurfaceBlack,
    onPrimaryContainer = CrispWhite,
    secondary = SoftZinc,
    onSecondary = PureBlack,
    secondaryContainer = ElevatedCardBlack,
    onSecondaryContainer = SoftZinc,
    tertiary = MutedAsh,
    onTertiary = PureBlack,
    tertiaryContainer = ElevatedCardBlack,
    onTertiaryContainer = CrispWhite,
    error = CrispWhite,
    onError = PureBlack,
    errorContainer = HighSurfaceBlack,
    onErrorContainer = CrispWhite,
    background = PureBlack,
    onBackground = CrispWhite,
    surface = VoidSurface,
    onSurface = CrispWhite,
    surfaceVariant = ElevatedCardBlack,
    onSurfaceVariant = MutedAsh,
    surfaceContainerLow = VoidSurface,
    surfaceContainer = ElevatedCardBlack,
    surfaceContainerHigh = HighSurfaceBlack,
    outline = HairlineBorder,
    outlineVariant = HairlineBorderMuted
)

private val MonochromeLightColorScheme = lightColorScheme(
    primary = InkBlack,
    onPrimary = PaperWhite,
    primaryContainer = ElevatedPaper,
    onPrimaryContainer = InkBlack,
    secondary = CharcoalText,
    onSecondary = PaperWhite,
    secondaryContainer = OffWhiteSurface,
    onSecondaryContainer = InkBlack,
    tertiary = CharcoalText,
    onTertiary = PaperWhite,
    tertiaryContainer = ElevatedPaper,
    onTertiaryContainer = InkBlack,
    error = InkBlack,
    onError = PaperWhite,
    errorContainer = ElevatedPaper,
    onErrorContainer = InkBlack,
    background = PaperWhite,
    onBackground = InkBlack,
    surface = PaperWhite,
    onSurface = InkBlack,
    surfaceVariant = OffWhiteSurface,
    onSurfaceVariant = CharcoalText,
    surfaceContainerLow = OffWhiteSurface,
    surfaceContainer = OffWhiteSurface,
    surfaceContainerHigh = ElevatedPaper,
    outline = PaperBorder,
    outlineVariant = ElevatedPaper
)

val AnchorShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun AnchorTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) MonochromeDarkColorScheme else MonochromeLightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = AnchorTypography,
        shapes = AnchorShapes,
        content = content
    )
}
