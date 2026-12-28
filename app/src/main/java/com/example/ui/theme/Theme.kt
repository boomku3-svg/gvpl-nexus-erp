package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.data.AccentPalette
import com.example.data.DensityMode
import com.example.data.ThemeMode

data class GvplThemeExtras(
    val isDark: Boolean = false,
    val accentPrimary: Color = GvplRoyalBlue,
    val accentContainer: Color = GvplBlueContainer,
    val accentBorder: Color = GvplBlueBorder,
    val cardSurface: Color = CrispCardSurface,
    val pageBackground: Color = SlatePaperBg,
    val headerSurface: Color = TableHeaderSurface,
    val rowStripe: Color = SubtleRowStripe,
    val border: Color = StructuralBorder,
    val strongBorder: Color = StrongBorder,
    val textPrimary: Color = DeepCharcoalInk,
    val textSecondary: Color = MutedSlateInk,
    val textMeta: Color = SubtleMetaInk,
    val successInk: Color = ForestGreen,
    val successBg: Color = ForestGreenBg,
    val successBorder: Color = ForestGreenBorder,
    val warningInk: Color = WarmAmber,
    val warningBg: Color = WarmAmberBg,
    val warningBorder: Color = WarmAmberBorder,
    val dangerInk: Color = MutedCrimson,
    val dangerBg: Color = MutedCrimsonBg,
    val dangerBorder: Color = MutedCrimsonBorder,
    val infoInk: Color = Color(0xFF4338CA),
    val infoBg: Color = Color(0xFFEEF2FF),
    val infoBorder: Color = Color(0xFFC7D2FE),
    val neutralInk: Color = NeutralBadgeInk,
    val neutralBg: Color = NeutralBadgeBg,
    val densityMode: DensityMode = DensityMode.COMFORTABLE,
    val isPcModeForced: Boolean = false
)

val LocalGvplTheme = staticCompositionLocalOf { GvplThemeExtras() }
val LocalShowSampleAndDefaultLoaders = staticCompositionLocalOf { false }
val LocalCompactActionMenu = staticCompositionLocalOf { false }

val GvplShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(8.dp),
    large = RoundedCornerShape(10.dp),
    extraLarge = RoundedCornerShape(12.dp)
)

private fun accentColors(palette: AccentPalette, dark: Boolean): Triple<Color, Color, Color> = when (palette) {
    AccentPalette.ROYAL_BLUE -> if (dark) {
        Triple(Color(0xFF4DA3FF), Color(0xFF102A4C), Color(0xFF234D82))
    } else {
        Triple(GvplRoyalBlue, GvplBlueContainer, GvplBlueBorder)
    }
    AccentPalette.STEEL_TEAL -> if (dark) {
        Triple(Color(0xFF2DD4BF), Color(0xFF0E2F31), Color(0xFF1F5D61))
    } else {
        Triple(Color(0xFF0F766E), Color(0xFFE6F7F5), Color(0xFF99E0D8))
    }
    AccentPalette.FORGE_INDIGO -> if (dark) {
        Triple(Color(0xFF818CF8), Color(0xFF1B1F4A), Color(0xFF39418A))
    } else {
        Triple(Color(0xFF4338CA), Color(0xFFEEF2FF), Color(0xFFC7D2FE))
    }
    AccentPalette.AMBER_FORGE -> if (dark) {
        Triple(Color(0xFFF59E0B), Color(0xFF38260A), Color(0xFF714B13))
    } else {
        Triple(Color(0xFFB45309), Color(0xFFFEF3C7), Color(0xFFFCD34D))
    }
}

@Composable
fun GvplNexusTheme(
    themeMode: ThemeMode = ThemeMode.LIGHT,
    accentPalette: AccentPalette = AccentPalette.ROYAL_BLUE,
    uiScale: Float = 1.0f,
    fontScale: Float = 1.0f,
    densityMode: DensityMode = DensityMode.COMFORTABLE,
    highContrastBorders: Boolean = false,
    isPcModeForced: Boolean = false,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val isDark = when (themeMode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.SYSTEM -> systemDark
    }

    val (accentPrimary, accentContainer, accentBorder) = accentColors(accentPalette, isDark)

    val extras = if (isDark) {
        GvplThemeExtras(
            isDark = true,
            accentPrimary = accentPrimary,
            accentContainer = accentContainer,
            accentBorder = accentBorder,
            cardSurface = Color(0xFF131C31),
            pageBackground = Color(0xFF0B1120),
            headerSurface = Color(0xFF1A2540),
            rowStripe = Color(0xFF10182B),
            border = if (highContrastBorders) Color(0xFF475A7E) else Color(0xFF26334D),
            strongBorder = Color(0xFF3D4F72),
            textPrimary = Color(0xFFF1F5F9),
            textSecondary = Color(0xFFCBD5E1),
            textMeta = Color(0xFF94A3B8),
            successInk = Color(0xFF4ADE80),
            successBg = Color(0xFF0E2F1F),
            successBorder = Color(0xFF1E6440),
            warningInk = Color(0xFFFBBF24),
            warningBg = Color(0xFF34240A),
            warningBorder = Color(0xFF6B4A14),
            dangerInk = Color(0xFFF87171),
            dangerBg = Color(0xFF3A1418),
            dangerBorder = Color(0xFF7B262E),
            infoInk = Color(0xFF818CF8),
            infoBg = Color(0xFF1B1F4A),
            infoBorder = Color(0xFF39418A),
            neutralInk = Color(0xFFCBD5E1),
            neutralBg = Color(0xFF243049),
            densityMode = densityMode,
            isPcModeForced = isPcModeForced
        )
    } else {
        GvplThemeExtras(
            isDark = false,
            accentPrimary = accentPrimary,
            accentContainer = accentContainer,
            accentBorder = accentBorder,
            cardSurface = CrispCardSurface,
            pageBackground = SlatePaperBg,
            headerSurface = TableHeaderSurface,
            rowStripe = SubtleRowStripe,
            border = if (highContrastBorders) Color(0xFF94A3B8) else StructuralBorder,
            strongBorder = StrongBorder,
            textPrimary = DeepCharcoalInk,
            textSecondary = MutedSlateInk,
            textMeta = SubtleMetaInk,
            successInk = ForestGreen,
            successBg = ForestGreenBg,
            successBorder = ForestGreenBorder,
            warningInk = WarmAmber,
            warningBg = WarmAmberBg,
            warningBorder = WarmAmberBorder,
            dangerInk = MutedCrimson,
            dangerBg = MutedCrimsonBg,
            dangerBorder = MutedCrimsonBorder,
            infoInk = Color(0xFF4338CA),
            infoBg = Color(0xFFEEF2FF),
            infoBorder = Color(0xFFC7D2FE),
            neutralInk = NeutralBadgeInk,
            neutralBg = NeutralBadgeBg,
            densityMode = densityMode,
            isPcModeForced = isPcModeForced
        )
    }

    val colorScheme = if (isDark) {
        darkColorScheme(
            primary = extras.accentPrimary,
            onPrimary = Color(0xFF061529),
            primaryContainer = extras.accentContainer,
            onPrimaryContainer = extras.accentPrimary,
            secondary = extras.textSecondary,
            onSecondary = extras.pageBackground,
            secondaryContainer = extras.headerSurface,
            onSecondaryContainer = extras.textPrimary,
            tertiary = extras.successInk,
            onTertiary = Color(0xFF042111),
            tertiaryContainer = extras.successBg,
            onTertiaryContainer = extras.successInk,
            error = extras.dangerInk,
            onError = Color(0xFF2D070A),
            errorContainer = extras.dangerBg,
            onErrorContainer = extras.dangerInk,
            background = extras.pageBackground,
            onBackground = extras.textPrimary,
            surface = extras.cardSurface,
            onSurface = extras.textPrimary,
            surfaceVariant = extras.headerSurface,
            onSurfaceVariant = extras.textSecondary,
            outline = extras.strongBorder,
            outlineVariant = extras.border,
            surfaceContainerLowest = extras.cardSurface,
            surfaceContainerLow = extras.rowStripe,
            surfaceContainer = extras.pageBackground,
            surfaceContainerHigh = extras.headerSurface,
            surfaceContainerHighest = extras.border
        )
    } else {
        lightColorScheme(
            primary = extras.accentPrimary,
            onPrimary = Color.White,
            primaryContainer = extras.accentContainer,
            onPrimaryContainer = extras.accentPrimary,
            secondary = extras.textSecondary,
            onSecondary = Color.White,
            secondaryContainer = extras.headerSurface,
            onSecondaryContainer = extras.textPrimary,
            tertiary = extras.successInk,
            onTertiary = Color.White,
            tertiaryContainer = extras.successBg,
            onTertiaryContainer = extras.successInk,
            error = extras.dangerInk,
            onError = Color.White,
            errorContainer = extras.dangerBg,
            onErrorContainer = extras.dangerInk,
            background = extras.pageBackground,
            onBackground = extras.textPrimary,
            surface = extras.cardSurface,
            onSurface = extras.textPrimary,
            surfaceVariant = extras.headerSurface,
            onSurfaceVariant = extras.textSecondary,
            outline = extras.strongBorder,
            outlineVariant = extras.border,
            surfaceContainerLowest = extras.cardSurface,
            surfaceContainerLow = extras.rowStripe,
            surfaceContainer = extras.pageBackground,
            surfaceContainerHigh = extras.headerSurface,
            surfaceContainerHighest = extras.border
        )
    }

    val baseDensity = LocalDensity.current
    val effectiveUiScale = if (isPcModeForced) (uiScale * 0.86f).coerceIn(0.68f, 1.15f) else uiScale.coerceIn(0.75f, 1.20f)
    val scaledDensity = Density(
        density = baseDensity.density * effectiveUiScale,
        fontScale = baseDensity.fontScale * fontScale.coerceIn(0.85f, 1.30f)
    )

    CompositionLocalProvider(
        LocalGvplTheme provides extras,
        LocalDensity provides scaledDensity
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = GvplTypography,
            shapes = GvplShapes,
            content = content
        )
    }
}
