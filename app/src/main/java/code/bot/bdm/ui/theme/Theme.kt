package code.bot.bdm.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import code.bot.bdm.settings.ThemePalette

data class PalettePreviewColors(
    val palette: ThemePalette,
    val primary: Color,
    val secondary: Color,
    val tertiary: Color,
)

val ThemePalettePreviews: List<PalettePreviewColors> = listOf(
    PalettePreviewColors(ThemePalette.NOIR, Color(0xFFFFFFFF), Color(0xFF9E9E9E), Color(0xFF424242)),
    PalettePreviewColors(ThemePalette.INDIGO, Color(0xFF3B82F6), Color(0xFF60A5FA), Color(0xFF1E3A8A)),
    PalettePreviewColors(ThemePalette.FOREST, Color(0xFF22C55E), Color(0xFF4ADE80), Color(0xFF14532D)),
    PalettePreviewColors(ThemePalette.TEAL, Color(0xFF14B8A6), Color(0xFF5EEAD4), Color(0xFF134E4A)),
    PalettePreviewColors(ThemePalette.OCEAN_TEAL, Color(0xFF06B6D4), Color(0xFF67E8F9), Color(0xFF164E63)),
    PalettePreviewColors(ThemePalette.ROSE, Color(0xFFF43F5E), Color(0xFFFB7185), Color(0xFF881337)),
    PalettePreviewColors(ThemePalette.AMBER, Color(0xFFF59E0B), Color(0xFFFCD34D), Color(0xFF78350F)),
    PalettePreviewColors(ThemePalette.SLATE, Color(0xFF84CC16), Color(0xFFA3E635), Color(0xFF365314)),
)

private fun colorSchemeFor(palette: ThemePalette, darkTheme: Boolean): ColorScheme {
    if (palette == ThemePalette.NOIR) {
        return if (darkTheme) {
            darkColorScheme(
                primary = Color(0xFFFFFFFF),
                onPrimary = Color(0xFF000000),
                primaryContainer = Color(0xFF2E2E2E),
                onPrimaryContainer = Color(0xFFFFFFFF),
                secondary = Color(0xFFB8B8B8),
                onSecondary = Color(0xFF000000),
                secondaryContainer = Color(0xFF242424),
                onSecondaryContainer = Color(0xFFEAEAEA),
                tertiary = Color(0xFF8A8A8A),
                onTertiary = Color(0xFF000000),
                tertiaryContainer = Color(0xFF1E1E1E),
                onTertiaryContainer = Color(0xFFE0E0E0),
                background = Color(0xFF0A0A0A),
                onBackground = Color(0xFFF5F5F5),
                surface = Color(0xFF0A0A0A),
                onSurface = Color(0xFFF5F5F5),
                surfaceVariant = Color(0xFF1F1F1F),
                onSurfaceVariant = Color(0xFF9E9E9E),
                surfaceContainerLowest = Color(0xFF050505),
                surfaceContainerLow = Color(0xFF121212),
                surfaceContainer = Color(0xFF161616),
                surfaceContainerHigh = Color(0xFF1E1E1E),
                surfaceContainerHighest = Color(0xFF282828),
                outline = Color(0xFF525252),
                outlineVariant = Color(0xFF2A2A2A),
            )
        } else {
            lightColorScheme(
                primary = Color(0xFF111111),
                onPrimary = Color(0xFFFFFFFF),
                primaryContainer = Color(0xFFC2C2C2),
                onPrimaryContainer = Color(0xFF000000),
                secondary = Color(0xFF4A4A4A),
                onSecondary = Color(0xFFFFFFFF),
                secondaryContainer = Color(0xFFCECECE),
                onSecondaryContainer = Color(0xFF000000),
                tertiary = Color(0xFF6B6B6B),
                onTertiary = Color(0xFFFFFFFF),
                tertiaryContainer = Color(0xFFEDEDED),
                onTertiaryContainer = Color(0xFF1A1A1A),
                background = Color(0xFFF2F2F2),
                onBackground = Color(0xFF111111),
                surface = Color(0xFFF2F2F2),
                onSurface = Color(0xFF111111),
                surfaceVariant = Color(0xFFE0E0E0),
                onSurfaceVariant = Color(0xFF4D4D4D),
                surfaceContainerLowest = Color(0xFFFFFFFF),
                surfaceContainerLow = Color(0xFFFFFFFF),
                surfaceContainer = Color(0xFFEBEBEB),
                surfaceContainerHigh = Color(0xFFE0E0E0),
                surfaceContainerHighest = Color(0xFFD4D4D4),
                outline = Color(0xFF666666),
                outlineVariant = Color(0xFFBFBFBF),
            )
        }
    }
    val preview = ThemePalettePreviews.firstOrNull { it.palette == palette } ?: ThemePalettePreviews.first()
    val seed = preview.primary
    return if (darkTheme) {
        darkColorScheme(
            primary = seed,
            onPrimary = Color(0xFF050505),
            primaryContainer = seed.blendWith(Color.Black, 0.55f),
            onPrimaryContainer = Color(0xFFF5F5F5),
            secondary = preview.secondary,
            onSecondary = Color(0xFF050505),
            secondaryContainer = preview.secondary.blendWith(Color.Black, 0.62f),
            onSecondaryContainer = Color(0xFFF5F5F5),
            tertiary = preview.tertiary,
            onTertiary = Color(0xFFFFFFFF),
            tertiaryContainer = preview.tertiary.blendWith(Color.Black, 0.50f),
            onTertiaryContainer = Color(0xFFF5F5F5),
            background = Color(0xFF0A0A0A),
            onBackground = Color(0xFFF5F5F5),
            surface = Color(0xFF0A0A0A),
            onSurface = Color(0xFFF5F5F5),
            surfaceVariant = Color(0xFF1F1F1F),
            onSurfaceVariant = Color(0xFF9E9E9E),
            surfaceContainerLowest = Color(0xFF050505),
            surfaceContainerLow = Color(0xFF121212),
            surfaceContainer = Color(0xFF161616),
            surfaceContainerHigh = Color(0xFF1E1E1E),
            surfaceContainerHighest = Color(0xFF282828),
            outline = Color(0xFF525252),
            outlineVariant = Color(0xFF2A2A2A),
        )
    } else {
        val bg = Color(0xFFF2F4F7).blendWith(seed, 0.04f)
        val cMid = Color(0xFFE9ECEF).blendWith(seed, 0.06f)
        val cHigh = Color(0xFFDFE3EA).blendWith(seed, 0.08f)
        val cHighest = Color(0xFFD2D7E0).blendWith(seed, 0.10f)
        val outline = Color(0xFF6B7280).blendWith(seed, 0.10f)
        val outlineVar = Color(0xFFBFC6D1).blendWith(seed, 0.12f)

        lightColorScheme(
            primary = seed,
            onPrimary = Color.White,
            primaryContainer = seed.blendWith(Color.White, 0.62f),
            onPrimaryContainer = seed.blendWith(Color.Black, 0.62f),
            secondary = preview.secondary.blendWith(Color.Black, 0.12f),
            onSecondary = Color.White,
            secondaryContainer = preview.secondary.blendWith(Color.White, 0.60f),
            onSecondaryContainer = preview.secondary.blendWith(Color.Black, 0.60f),
            tertiary = preview.tertiary.blendWith(Color.Black, 0.10f),
            onTertiary = Color.White,
            tertiaryContainer = preview.tertiary.blendWith(Color.White, 0.64f),
            onTertiaryContainer = preview.tertiary.blendWith(Color.Black, 0.56f),
            background = bg,
            onBackground = Color(0xFF171A1F),
            surface = bg,
            onSurface = Color(0xFF171A1F),
            surfaceVariant = cHighest,
            onSurfaceVariant = Color(0xFF474E59),
            surfaceContainerLowest = Color.White,
            surfaceContainerLow = Color.White,
            surfaceContainer = cMid,
            surfaceContainerHigh = cHigh,
            surfaceContainerHighest = cHighest,
            outline = outline,
            outlineVariant = outlineVar,
        )
    }
}

private fun Color.blendWith(other: Color, ratio: Float): Color {
    val r = red + (other.red - red) * ratio
    val g = green + (other.green - green) * ratio
    val b = blue + (other.blue - blue) * ratio
    return Color(r, g, b, alpha)
}

private val ExpressiveShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(8.dp),
    large = RoundedCornerShape(10.dp),
    extraLarge = RoundedCornerShape(12.dp),
)

private val ExpressiveTypography = Typography(
    headlineSmall = TextStyle(
        fontSize = 20.sp,
        lineHeight = 26.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.2).sp,
    ),
    titleLarge = TextStyle(
        fontSize = 18.sp,
        lineHeight = 24.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.2).sp,
    ),
    titleMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 19.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.sp,
    ),
    titleSmall = TextStyle(
        fontSize = 12.5.sp,
        lineHeight = 17.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    bodyLarge = TextStyle(
        fontSize = 13.5.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.Medium,
    ),
    bodyMedium = TextStyle(
        fontSize = 12.5.sp,
        lineHeight = 17.sp,
        fontWeight = FontWeight.Normal,
    ),
    bodySmall = TextStyle(
        fontSize = 11.sp,
        lineHeight = 15.sp,
        fontWeight = FontWeight.Normal,
    ),
    labelLarge = TextStyle(
        fontSize = 12.5.sp,
        lineHeight = 17.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    labelMedium = TextStyle(
        fontSize = 11.5.sp,
        lineHeight = 15.sp,
        fontWeight = FontWeight.Medium,
    ),
    labelSmall = TextStyle(
        fontSize = 10.5.sp,
        lineHeight = 14.sp,
        fontWeight = FontWeight.Medium,
    ),
)

@Composable
fun BDMTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    palette: ThemePalette = ThemePalette.INDIGO,
    content: @Composable () -> Unit,
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        else -> colorSchemeFor(palette, darkTheme)
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !darkTheme
            controller.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        shapes = ExpressiveShapes,
        typography = ExpressiveTypography,
        content = content,
    )
}
