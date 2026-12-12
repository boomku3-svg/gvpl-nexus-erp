package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val GvplLightColorScheme = lightColorScheme(
    primary = GvplRoyalBlue,
    onPrimary = Color.White,
    primaryContainer = GvplBlueContainer,
    onPrimaryContainer = GvplRoyalBlueDark,
    secondary = MutedSlateInk,
    onSecondary = Color.White,
    secondaryContainer = TableHeaderSurface,
    onSecondaryContainer = DeepCharcoalInk,
    tertiary = ForestGreen,
    onTertiary = Color.White,
    tertiaryContainer = ForestGreenBg,
    onTertiaryContainer = ForestGreen,
    error = MutedCrimson,
    onError = Color.White,
    errorContainer = MutedCrimsonBg,
    onErrorContainer = MutedCrimson,
    background = SlatePaperBg,
    onBackground = DeepCharcoalInk,
    surface = CrispCardSurface,
    onSurface = DeepCharcoalInk,
    surfaceVariant = TableHeaderSurface,
    onSurfaceVariant = MutedSlateInk,
    outline = StrongBorder,
    outlineVariant = StructuralBorder,
    surfaceContainerLowest = CrispCardSurface,
    surfaceContainerLow = SubtleRowStripe,
    surfaceContainer = SlatePaperBg,
    surfaceContainerHigh = TableHeaderSurface,
    surfaceContainerHighest = StructuralBorder
)

val GvplShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(8.dp),
    large = RoundedCornerShape(10.dp),
    extraLarge = RoundedCornerShape(12.dp)
)

@Composable
fun GvplNexusTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = GvplLightColorScheme,
        typography = GvplTypography,
        shapes = GvplShapes,
        content = content
    )
}
